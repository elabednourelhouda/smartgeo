// ===== Missions page: one agent at a time =====
// Left: agents + progress. Center: map. Right: overview, or the selected agent's day
// (route of the day, current position, numbered missions, timeline).

const STATUS = {
    TODO:       { label: 'À faire',   cls: 'st-todo',   color: '#7048E8' },
    ON_THE_WAY: { label: 'En route',  cls: 'st-way',    color: '#8FA4EE' },
    ON_SITE:    { label: 'Sur place', cls: 'st-site',   color: '#5271DE' },
    DONE:       { label: 'Terminée',  cls: 'st-done',   color: '#2F49B0' },
    CANCELLED:  { label: 'Annulée',   cls: 'st-cancel', color: '#ADB5BD' }
};
const SHARING = {
    SHARING: { label: 'Partage actif',     css: 'status-active', dot: '#5271DE' },
    PAUSED:  { label: 'En pause',          css: 'status-paused', dot: '#7048E8' },
    STALE:   { label: 'Position ancienne', css: 'status-stale',  dot: '#868E96' }
};
const REFRESH_MS = 15000;

const el = id => document.getElementById(id);

let users = [];           // active agents
let missions = [];        // missions of the chosen day (all agents)
let latest = new Map();   // userId -> latest position
let selectedId = null;    // agent shown on the right, null = overview
let needFit = true;       // zoom on the content after a selection change
let popupOpen = false;
let tripKey = '';         // to avoid redrawing the same route every refresh
let tripMeters = null;
let unplannedStops = [];  // stops of 5 min+ far from any mission

let editingId = null;     // mission being edited in the panel
let draft = null;         // { lat, lng } of the mission being placed
let draftMarker = null;
let draftCircle = null;

// ---------- helpers ----------
function escapeHtml(text) {
    return String(text ?? '')
        .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
        .replaceAll('"', '&quot;').replaceAll("'", '&#39;');
}

/** Puts HTML in an element after cleaning it with DOMPurify (protection against XSS). */
function setHtml(element, html) {
    element.innerHTML = DOMPurify.sanitize(html);
}

function jsonHeaders() {
    const headers = { 'Content-Type': 'application/json' };
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    if (token && header) headers[header] = token;
    return headers;
}

async function api(url, options = {}) {
    const res = await fetch(url, options);
    if (!res.ok) {
        let message = res.status === 403 ? 'Action non autorisée (session expirée ?)' : `Erreur ${res.status}`;
        try {
            const body = await res.json();
            if (body.message) message = body.message;
        } catch {
            // the error body was not JSON: keep the generic message
        }
        throw new Error(message);
    }
    return res.status === 204 ? null : res.json();
}

const todayIso = () => new Date().toLocaleDateString('sv-SE'); // yyyy-MM-dd, local time
const fmtTime = iso => (iso ? new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' }) : '');
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
const firstName = name => name.split(' ')[0];
const km = meters => (meters < 1000 ? `${Math.round(meters)} m` : `${(meters / 1000).toFixed(1)} km`);

function ago(iso) {
    const minutes = Math.round((Date.now() - new Date(iso)) / 60000);
    if (minutes < 1) return "à l'instant";
    if (minutes < 60) return `il y a ${minutes} min`;
    const hours = Math.floor(minutes / 60);
    return `il y a ${hours} h ${String(minutes % 60).padStart(2, '0')}`;
}

function toast(text) {
    const box = el('ms-toast');
    box.textContent = text;
    box.classList.remove('d-none');
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => box.classList.add('d-none'), 3500);
}

function badge(m) {
    const s = STATUS[m.status] || STATUS.TODO;
    let html = `<span class="ms-badge ${s.cls}">${s.label}</span>`;
    if (m.late) html += ' <span class="ms-badge ms-late">En retard</span>';
    return html;
}

function pinIcon(m, number, small) {
    const s = STATUS[m.status] || STATUS.TODO;
    const classes = ['ms-pin', small ? 'small' : '', m.late ? 'late' : '', m.status === 'CANCELLED' ? 'cancelled' : ''].join(' ');
    const size = small ? 16 : 28;
    return L.divIcon({
        className: '',
        html: `<div class="${classes}" style="background:${s.color}">${small ? '' : number}</div>`,
        iconSize: [size, size],
        iconAnchor: [size / 2, size / 2]
    });
}

const missionsOf = userId => missions.filter(m => m.userId === userId);
const activeOf = list => list.filter(m => m.status !== 'CANCELLED');

/** Next mission of an agent: the one he is going to, else the first one to do. */
function nextMission(list) {
    return list.find(m => m.status === 'ON_THE_WAY') || list.find(m => m.status === 'TODO');
}

// ---------- map ----------
const map = L.map('ms-map', { zoomControl: true }).setView([33.5899, -7.62], 13);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap'
}).addTo(map);
map.createPane('routes');
map.getPane('routes').style.zIndex = 390;

const tripLayer = L.layerGroup().addTo(map);     // route of the day + GPS dots
const missionLayer = L.layerGroup().addTo(map);  // mission pins + zones
const agentLayer = L.layerGroup().addTo(map);    // agents' current positions
const markerByMission = {};

map.on('popupopen', () => { popupOpen = true; });
map.on('popupclose', () => { popupOpen = false; });
map.on('click', e => {
    if (!el('ms-panel').classList.contains('d-none')) setDraft(e.latlng.lat, e.latlng.lng);
});

function renderMap(force) {
    if (popupOpen && !force) return;
    missionLayer.clearLayers();
    agentLayer.clearLayers();
    Object.keys(markerByMission).forEach(k => delete markerByMission[k]);
    const bounds = [];

    if (selectedId === null) {
        renderOverviewMap(bounds);
    } else {
        renderAgentMap(bounds);
    }

    if (needFit && bounds.length > 0) {
        map.fitBounds(bounds, { padding: [60, 60], maxZoom: 16 });
        needFit = false;
    }
}

function renderOverviewMap(bounds) {
    // All missions as small pins
    missions.forEach(m => {
        const marker = L.marker([m.latitude, m.longitude], { icon: pinIcon(m, 0, true) })
            .bindPopup(missionPopup(m))
            .addTo(missionLayer);
        markerByMission[m.id] = marker;
        bounds.push([m.latitude, m.longitude]);
    });
    // All agents, click = select
    latest.forEach(p => {
        const status = SHARING[p.sharingStatus] || SHARING.STALE;
        L.circleMarker([p.latitude, p.longitude], { radius: 10, color: '#fff', weight: 3, fillColor: status.dot, fillOpacity: 1 })
            .bindTooltip(escapeHtml(firstName(p.userName)), { permanent: true, direction: 'top', offset: [0, -12], className: 'sg-label' })
            .on('click', () => select(p.userId))
            .addTo(agentLayer);
        bounds.push([p.latitude, p.longitude]);
    });
}

function renderAgentMap(bounds) {
    const list = missionsOf(selectedId);

    // Other agents: small grey dots (optional)
    if (el('ms-others').checked) {
        latest.forEach(p => {
            if (p.userId === selectedId) return;
            L.circleMarker([p.latitude, p.longitude], { radius: 6, color: '#fff', weight: 2, fillColor: '#ADB5BD', fillOpacity: 0.9 })
                .bindTooltip(escapeHtml(p.userName))
                .on('click', () => select(p.userId))
                .addTo(agentLayer);
        });
    }

    // Missions: numbered pins + check-in zone
    list.forEach((m, i) => {
        const s = STATUS[m.status] || STATUS.TODO;
        if (m.status !== 'CANCELLED') {
            L.circle([m.latitude, m.longitude], {
                radius: m.radiusMeters, color: s.color, weight: 1, dashArray: '4 4', fillColor: s.color, fillOpacity: 0.07, interactive: false
            }).addTo(missionLayer);
        }
        const marker = L.marker([m.latitude, m.longitude], { icon: pinIcon(m, i + 1, false), zIndexOffset: 500 })
            .bindPopup(missionPopup(m))
            .addTo(missionLayer);
        markerByMission[m.id] = marker;
        bounds.push([m.latitude, m.longitude]);
    });

    // Current position of the agent + dashed line to his next mission
    const me = latest.get(selectedId);
    if (me) {
        const status = SHARING[me.sharingStatus] || SHARING.STALE;
        const here = [me.latitude, me.longitude];
        const next = nextMission(list);
        if (next) drawNextLeg(here, next);
        L.circleMarker(here, { radius: 12, color: '#fff', weight: 4, fillColor: status.dot, fillOpacity: 1 })
            .bindTooltip(`${escapeHtml(firstName(me.userName))} · ${fmtTime(me.recordedAt)}`,
                { permanent: true, direction: 'right', offset: [14, 0], className: 'sg-label' })
            .addTo(agentLayer);
        bounds.push(here);
    }
}

// ---------- next leg: road route from the agent to his next mission (OSRM) ----------
let leg = { key: '', path: null, meters: null, seconds: null };

function legKey(here, next) {
    return `${here[0].toFixed(5)},${here[1].toFixed(5)}>${next.id}`;
}

function drawNextLeg(here, next) {
    const key = legKey(here, next);
    const color = next.late ? '#C42B6B' : '#2F49B0';
    if (leg.key !== key) {
        fetchLeg(key, here, next);
        return; // drawn when OSRM answers
    }
    const path = leg.path || [here, [next.latitude, next.longitude]];
    const eta = leg.seconds == null ? '' : ` · ~${Math.max(1, Math.round(leg.seconds / 60))} min`;
    L.polyline(path, { color, weight: 4, dashArray: '2 9', lineCap: 'round', opacity: 0.95 })
        .bindTooltip(`Prochaine mission · ${km(leg.meters)}${eta}`, { permanent: true, direction: 'center', className: 'sg-label' })
        .addTo(agentLayer);
}

function fetchLeg(key, here, next) {
    leg = { key, path: null, meters: map.distance(here, [next.latitude, next.longitude]), seconds: null };
    const url = `https://router.project-osrm.org/route/v1/driving/${here[1]},${here[0]};${next.longitude},${next.latitude}?overview=full&geometries=geojson`;
    fetch(url)
        .then(r => r.json())
        .then(data => {
            if (leg.key !== key || data.code !== 'Ok' || !data.routes?.length) return;
            const route = data.routes[0];
            leg.path = route.geometry.coordinates.map(([lng, lat]) => [lat, lng]);
            leg.meters = route.distance;
            leg.seconds = route.duration;
        })
        .catch(() => { /* no internet: straight line */ })
        .finally(() => {
            if (leg.key !== key) return;
            renderMap(true);
            const stat = el('ms-stat-next');
            if (stat) stat.textContent = nextLegText();
        });
}

function nextLegText() {
    if (leg.meters == null) return '—';
    return leg.seconds == null ? km(leg.meters) : `${km(leg.meters)} · ${Math.max(1, Math.round(leg.seconds / 60))} min`;
}

/** Battery of the phone: grey, or raspberry under 20 %. */
function batteryBadge(battery) {
    if (battery == null) return '';
    const low = battery < 20;
    return ` <span class="ms-muted" style="${low ? 'color:#C42B6B;font-weight:700' : ''}">`
        + `· <i class="bi ${low ? 'bi-battery' : 'bi-battery-half'}"></i> ${battery} %</span>`;
}

function missionPopup(m) {
    return `<strong>${escapeHtml(m.title)}</strong><br>
        ${escapeHtml(m.userName)} · ${escapeHtml(m.plannedTime || 'sans heure')}<br>
        ${badge(m)}<br>
        <small>${escapeHtml(m.address || '')}</small>`;
}

// ---------- route of the day (same drawing as the Trajets page) ----------
async function loadTrip() {
    if (selectedId === null) return;
    const day = el('ms-date').value;
    const from = new Date(`${day}T00:00:00`);
    const end = new Date(`${day}T23:59:59`);
    const to = end < new Date() ? end : new Date();
    const params = new URLSearchParams({ userId: selectedId, from: from.toISOString(), to: to.toISOString() });
    const forUser = selectedId;
    try {
        const points = await api(`/api/positions/history?${params}`);
        if (forUser !== selectedId) return; // the admin clicked another agent meanwhile
        points.sort((a, b) => new Date(a.recordedAt) - new Date(b.recordedAt));
        const key = `${forUser}|${day}|${points.length}`;
        if (key === tripKey) return;
        tripKey = key;
        drawTrip(points);
    } catch (e) {
        console.warn('Trajet indisponible :', e);
    }
}

function drawTrip(points) {
    tripLayer.clearLayers();
    tripMeters = null;
    unplannedStops = [];
    updateDistance();
    if (points.length === 0) {
        renderDetail();
        return;
    }

    const latlngs = points.map(p => [p.latitude, p.longitude]);
    let meters = 0;
    for (let i = 1; i < latlngs.length; i++) meters += map.distance(latlngs[i - 1], latlngs[i]);
    tripMeters = meters;

    // Stops at a mission are already shown by the mission pin; the others are "non prévus"
    const stops = SmartGeoJourney.findStops(points);
    const mine = activeOf(missionsOf(selectedId));
    const atMission = s => mine.some(m =>
        SmartGeoJourney.meters(s.lat, s.lng, m.latitude, m.longitude) <= Math.max(m.radiusMeters * 1.5, 80));
    unplannedStops = stops.filter(s => !atMission(s));
    SmartGeoJourney.drawPoints(tripLayer, points, stops, unplannedStops.map(stop => ({ stop, unplanned: true })));

    // Start of the day
    L.circleMarker(latlngs[0], { radius: 8, color: '#5271DE', weight: 4, fillColor: '#fff', fillOpacity: 1 })
        .bindTooltip(`Départ · ${fmtTime(points[0].recordedAt)}`)
        .addTo(tripLayer);

    drawRoute(latlngs);
    renderDetail();
}

function drawRoute(latlngs) {
    if (latlngs.length < 2) return;
    const step = Math.ceil(latlngs.length / 100); // public OSRM server: 100 points max
    const sample = latlngs.filter((p, i) => i % step === 0 || i === latlngs.length - 1);
    const coords = sample.map(([lat, lng]) => `${lng},${lat}`).join(';');
    fetch(`https://router.project-osrm.org/route/v1/driving/${coords}?overview=full&geometries=geojson`)
        .then(r => r.json())
        .then(data => {
            if (data.code !== 'Ok' || !data.routes?.length) throw new Error('No route');
            addRouteLine(data.routes[0].geometry.coordinates.map(([lng, lat]) => [lat, lng]));
            tripMeters = data.routes[0].distance;
            updateDistance();
        })
        .catch(() => addRouteLine(latlngs));
}

function addRouteLine(path) {
    L.polyline(path, { pane: 'routes', color: '#fff', weight: 9, opacity: 1 }).addTo(tripLayer);
    L.polyline(path, { pane: 'routes', color: '#5271DE', weight: 4.5, opacity: 0.9 }).addTo(tripLayer);
}

function updateDistance() {
    const box = el('ms-stat-dist');
    if (box) box.textContent = tripMeters == null ? '—' : km(tripMeters);
}

// ---------- left column ----------
function renderAgents() {
    const all = activeOf(missions);
    const doneAll = all.filter(m => m.status === 'DONE').length;
    const lateAll = all.filter(m => m.late).length;
    el('ms-overview-sub').textContent = `${doneAll}/${all.length} missions${lateAll ? ` · ${lateAll} en retard` : ''}`;
    document.querySelector('.ms-overview').classList.toggle('active', selectedId === null);

    setHtml(el('ms-agent-list'), users.map(u => {
        const list = activeOf(missionsOf(u.id));
        const done = list.filter(m => m.status === 'DONE').length;
        const late = list.filter(m => m.late).length;
        const percent = list.length ? Math.round((done / list.length) * 100) : 0;
        const position = latest.get(u.id);
        const dot = position ? (SHARING[position.sharingStatus] || SHARING.STALE).dot : '#D4D4D8';
        let sub = 'Aucune mission';
        if (late) sub = `<span style="color:#9E1F55">${late} en retard</span>`;
        else if (list.length && done === list.length) sub = 'Journée terminée ✓';
        else if (list.length) sub = `${list.length - done} restante${list.length - done > 1 ? 's' : ''}`;
        const classes = ['ms-agent-item', u.id === selectedId ? 'active' : '', late ? 'is-late' : ''].join(' ');
        return `
            <button type="button" class="${classes}" data-user="${u.id}">
                <span class="ms-avatar">${escapeHtml(initials(u.name))}<span class="dot" style="background:${dot}"></span></span>
                <span class="ms-agent-main">
                    <span class="d-flex justify-content-between gap-2">
                        <span class="ms-agent-name">${escapeHtml(u.name)}</span>
                        <span class="ms-agent-count">${done}/${list.length}</span>
                    </span>
                    <span class="ms-agent-sub">${sub}</span>
                    <span class="ms-bar"><span style="display:block;height:100%;width:${percent}%;background:#5271DE;border-radius:3px"></span></span>
                </span>
            </button>`;
    }).join('') || '<div class="ms-muted">Aucun agent actif.</div>');
}

document.querySelector('.ms-agents').addEventListener('click', e => {
    const item = e.target.closest('.ms-agent-item');
    if (!item) return;
    select(item.dataset.user ? Number(item.dataset.user) : null);
});

// ---------- right column ----------
function renderDetail() {
    setHtml(el('ms-detail'), selectedId === null ? overviewHtml() : agentHtml());
    updateDistance();
}

function overviewHtml() {
    const all = activeOf(missions);
    const done = all.filter(m => m.status === 'DONE').length;
    const late = all.filter(m => m.late);
    const current = all.filter(m => m.status === 'ON_THE_WAY' || m.status === 'ON_SITE');
    const alertItem = (m, cls) => `
        <button type="button" class="ms-alert ${cls}" data-action="select" data-user="${m.userId}">
            <strong>${escapeHtml(m.userName)} · ${escapeHtml(m.title)}</strong>
            <span>${escapeHtml(m.plannedTime || '')} · ${STATUS[m.status].label}${m.address ? ' · ' + escapeHtml(m.address) : ''}</span>
        </button>`;
    return `
        <h2 class="ms-detail-name mb-1">Vue d'ensemble</h2>
        <div class="ms-muted mb-3">Choisissez un agent à gauche (ou sur la carte) pour suivre sa journée.</div>
        <div class="ms-stats">
            <div class="ms-stat"><span class="label">Agents</span><span class="value">${users.length}</span></div>
            <div class="ms-stat"><span class="label">Missions faites</span><span class="value">${done}/${all.length}</span></div>
            <div class="ms-stat ${late.length ? 'alert' : ''}"><span class="label">En retard</span><span class="value">${late.length}</span></div>
        </div>
        <button type="button" class="btn-sg-primary w-100" data-action="new"><i class="bi bi-plus-lg me-1"></i>Nouvelle mission</button>
        <div class="ms-section">⚠️ En retard</div>
        ${late.map(m => alertItem(m, 'late')).join('') || '<div class="ms-muted">Aucun retard 👍</div>'}
        <div class="ms-section">En cours</div>
        ${current.map(m => alertItem(m, '')).join('') || '<div class="ms-muted">Aucune mission en cours.</div>'}`;
}

function agentHtml() {
    const user = users.find(u => u.id === selectedId);
    if (!user) return '<div class="ms-muted">Agent introuvable.</div>';
    const list = missionsOf(selectedId);
    const active = activeOf(list);
    const done = active.filter(m => m.status === 'DONE').length;
    const late = active.filter(m => m.late).length;
    const me = latest.get(selectedId);
    const status = me ? (SHARING[me.sharingStatus] || SHARING.STALE) : null;
    const next = nextMission(list);
    const nextText = me && next && leg.key === legKey([me.latitude, me.longitude], next) ? nextLegText() : '—';

    const positionLine = me
        ? `<span class="status ${status.css}">${status.label}</span> <span class="ms-muted">· vu ${ago(me.recordedAt)}</span>${batteryBadge(me.battery)}`
        : '<span class="ms-muted">Aucune position reçue</span>';

    return `
        <div class="ms-detail-head">
            <span class="ms-avatar">${escapeHtml(initials(user.name))}</span>
            <div>
                <h2 class="ms-detail-name">${escapeHtml(user.name)}</h2>
                <div>${positionLine}</div>
            </div>
        </div>
        <div class="ms-detail-actions">
            <button type="button" class="btn-sg-primary" data-action="new"><i class="bi bi-plus-lg me-1"></i>Mission</button>
            <button type="button" class="btn-sg-secondary" data-action="request"><i class="bi bi-crosshair me-1"></i>Position</button>
            <a class="btn-sg-secondary text-center text-decoration-none" href="/messages" title="Messagerie"><i class="bi bi-chat-dots"></i></a>
        </div>
        <div class="ms-stats">
            <div class="ms-stat ${late ? 'alert' : ''}"><span class="label">Missions</span><span class="value">${done}/${active.length}</span></div>
            <div class="ms-stat"><span class="label">Parcouru</span><span class="value" id="ms-stat-dist">—</span></div>
            <div class="ms-stat"><span class="label">Prochaine</span><span class="value ms-small" id="ms-stat-next">${nextText}</span></div>
        </div>
        ${unplannedStops.length ? `
            <div class="ms-section" style="color:#9E1F55">⚠️ Arrêts non prévus</div>
            <ul class="jr-list">${unplannedStops.map((s, i) => `
                <li class="unplanned" data-action="stop" data-index="${i}">
                    <span class="when">${fmtTime(s.from)} → ${fmtTime(s.to)}</span>
                    <span class="what">${SmartGeoJourney.duration(s.minutes)}</span>
                </li>`).join('')}
            </ul>` : ''}
        <div class="ms-section">Journée de ${escapeHtml(firstName(user.name))}</div>
        ${list.length ? `<ul class="ms-tl">${list.map((m, i) => timelineItem(m, i + 1)).join('')}</ul>`
                      : '<div class="ms-muted">Aucune mission ce jour-là. Cliquez sur « Mission » pour en ajouter une.</div>'}`;
}

function timelineItem(m, number) {
    const s = STATUS[m.status] || STATUS.TODO;
    const pinClasses = ['ms-pin', m.late ? 'late' : '', m.status === 'CANCELLED' ? 'cancelled' : ''].join(' ');
    const meta = [];
    if (m.startedAt && !m.arrivedAt) meta.push(`Parti à ${fmtTime(m.startedAt)}`);
    if (m.arrivedAt) meta.push(`Arrivé à ${fmtTime(m.arrivedAt)} · ${m.autoCheckIn ? '📍 pointage auto' : 'pointage manuel'}`);
    if (m.completedAt) meta.push(`Terminé à ${fmtTime(m.completedAt)}`);
    const canEdit = m.status !== 'DONE';
    const canCancel = m.status !== 'DONE' && m.status !== 'CANCELLED';
    return `
        <li class="${m.status === 'CANCELLED' ? 'is-cancelled' : ''}">
            <div class="${pinClasses}" style="background:${s.color}">${number}</div>
            <div class="ms-tl-body">
                <div class="ms-tl-top">
                    <span class="ms-tl-time">${escapeHtml(m.plannedTime || 'Sans heure')}</span>
                    <span>${badge(m)}</span>
                </div>
                <div class="ms-tl-title">${escapeHtml(m.title)}</div>
                <div class="ms-tl-meta">${escapeHtml(m.address || '')}</div>
                ${meta.length ? `<div class="ms-tl-meta">${meta.join('<br>')}</div>` : ''}
                ${m.report ? `<div class="ms-tl-report">📝 ${escapeHtml(m.report)}</div>` : ''}
                ${m.proofUrl ? `<a href="${escapeHtml(m.proofUrl)}" class="ms-proof-link" title="Photo de preuve (cliquer pour agrandir)"><img src="${escapeHtml(m.proofUrl)}" alt="Photo de preuve" class="ms-proof"><span>📷 Photo de preuve</span></a>` : ''}
                <div class="ms-tl-actions">
                    <button type="button" data-action="focus" data-id="${m.id}" title="Voir sur la carte"><i class="bi bi-geo-alt"></i></button>
                    ${canEdit ? `<button type="button" data-action="edit" data-id="${m.id}" title="Modifier"><i class="bi bi-pencil"></i></button>` : ''}
                    ${canCancel ? `<button type="button" data-action="cancel" data-id="${m.id}" title="Annuler la mission"><i class="bi bi-x-circle"></i></button>` : ''}
                    ${m.status === 'CANCELLED' ? `<button type="button" data-action="restore" data-id="${m.id}" title="Rétablir"><i class="bi bi-arrow-counterclockwise"></i></button>` : ''}
                    <button type="button" data-action="delete" data-id="${m.id}" class="danger" title="Supprimer"><i class="bi bi-trash"></i></button>
                </div>
            </div>
        </li>`;
}

el('ms-detail').addEventListener('click', async e => {
    const button = e.target.closest('[data-action]');
    if (!button) return;
    const action = button.dataset.action;
    const m = missions.find(x => String(x.id) === button.dataset.id);
    try {
        switch (action) {
            case 'select':
                select(Number(button.dataset.user));
                return;
            case 'new':
                openPanel(null);
                return;
            case 'request':
                await api('/api/location-requests', { method: 'POST', headers: jsonHeaders(), body: JSON.stringify({ userId: selectedId }) });
                toast('Demande de position envoyée ✓ (suivi dans « Demandes »)');
                return;
            case 'stop': {
                const stop = unplannedStops[Number(button.dataset.index)];
                if (stop) map.setView([stop.lat, stop.lng], 17);
                return;
            }
            case 'focus':
                map.setView([m.latitude, m.longitude], 17);
                markerByMission[m.id]?.openPopup();
                return;
            case 'edit':
                openPanel(m);
                return;
            case 'cancel':
                if (!confirm(`Annuler la mission « ${m.title} » ?`)) return;
                await changeStatus(m, 'CANCELLED');
                toast('Mission annulée');
                break;
            case 'restore':
                await changeStatus(m, 'TODO');
                toast('Mission rétablie');
                break;
            case 'delete':
                if (!confirm(`Supprimer définitivement la mission « ${m.title} » ?`)) return;
                await api(`/api/missions/${m.id}`, { method: 'DELETE', headers: jsonHeaders() });
                toast('Mission supprimée');
                break;
            default:
                return;
        }
        await refresh(true);
    } catch (err) {
        toast(err.message);
    }
});

function changeStatus(m, status) {
    return api(`/api/missions/${m.id}/status`, { method: 'PUT', headers: jsonHeaders(), body: JSON.stringify({ status }) });
}

// ---------- selection ----------
function select(userId) {
    selectedId = userId;
    needFit = true;
    tripKey = '';
    tripMeters = null;
    unplannedStops = [];
    tripLayer.clearLayers();
    const url = new URL(location.href);
    if (userId === null) url.searchParams.delete('userId');
    else url.searchParams.set('userId', userId);
    history.replaceState(null, '', url);
    el('ms-others-tool').classList.toggle('d-none', userId === null);
    renderAgents();
    renderDetail();
    renderMap(true);
    void loadTrip();
}

el('ms-others').addEventListener('change', () => renderMap(true));

// ---------- data ----------
async function loadUsers() {
    const all = await api('/api/admin/users');
    users = all.filter(u => u.status === 'ACTIVE');
    const agentSelect = el('ms-user');
    agentSelect.replaceChildren(new Option('Choisir un agent…', ''));
    users.forEach(u => agentSelect.add(new Option(u.name, u.id)));
}

async function refresh(force) {
    try {
        const [list, positions] = await Promise.all([
            api('/api/missions?date=' + encodeURIComponent(el('ms-date').value)),
            api('/api/positions/latest')
        ]);
        missions = list;
        latest = new Map(positions.map(p => [p.userId, p]));
        renderAgents();
        renderDetail();
        renderMap(force);
        void loadTrip();
    } catch (e) {
        const box = document.createElement('div');
        box.className = 'trip-message';
        box.textContent = `Impossible de charger les missions : ${e.message}`;
        el('ms-detail').replaceChildren(box);
    }
}

// ---------- panel: new / edit mission ----------
function setDraft(lat, lng) {
    draft = { lat, lng };
    const radius = Number(el('ms-radius').value) || 100;
    if (draftMarker) {
        draftMarker.setLatLng([lat, lng]);
        draftCircle.setLatLng([lat, lng]).setRadius(radius);
    } else {
        draftMarker = L.marker([lat, lng], { draggable: true, zIndexOffset: 1000 }).addTo(map);
        draftCircle = L.circle([lat, lng], { radius, color: '#C42B6B', weight: 2, fillColor: '#C42B6B', fillOpacity: 0.12 }).addTo(map);
        draftMarker.on('dragend', () => {
            const p = draftMarker.getLatLng();
            setDraft(p.lat, p.lng);
        });
    }
    el('ms-coords').textContent = `📍 Lieu placé (${lat.toFixed(5)}, ${lng.toFixed(5)}). Vous pouvez déplacer l'épingle.`;
}

function clearDraft() {
    draft = null;
    if (draftMarker) { map.removeLayer(draftMarker); draftMarker = null; }
    if (draftCircle) { map.removeLayer(draftCircle); draftCircle = null; }
}

el('ms-radius').addEventListener('change', () => { if (draft) setDraft(draft.lat, draft.lng); });

function openPanel(m) {
    editingId = m ? m.id : null;
    el('ms-form').reset();
    el('ms-feedback').classList.add('d-none');
    clearDraft();
    el('ms-coords').textContent = "📍 Recherchez l'adresse ou cliquez sur la carte.";
    el('ms-panel-title').textContent = m ? 'Modifier la mission' : 'Nouvelle mission';
    el('ms-submit').textContent = m ? 'Enregistrer' : 'Créer la mission';
    el('ms-user').value = m ? m.userId : (selectedId ?? '');
    if (m) {
        el('ms-title').value = m.title;
        el('ms-desc').value = m.description || '';
        el('ms-address').value = m.address || '';
        el('ms-time').value = m.plannedTime || '';
        el('ms-radius').value = String(m.radiusMeters);
        if (!el('ms-radius').value) el('ms-radius').value = '100';
        setDraft(m.latitude, m.longitude);
        map.setView([m.latitude, m.longitude], 16);
    }
    el('ms-panel').classList.remove('d-none');
    el('ms-pick-hint').classList.remove('d-none');
    el('ms-title').focus();
}

function closePanel() {
    el('ms-panel').classList.add('d-none');
    el('ms-pick-hint').classList.add('d-none');
    clearDraft();
    editingId = null;
}

el('ms-panel-close').addEventListener('click', closePanel);
el('ms-panel-cancel').addEventListener('click', closePanel);

function panelError(text) {
    const box = el('ms-feedback');
    box.textContent = text;
    box.classList.remove('d-none');
}

// Address search with Nominatim (OpenStreetMap), limited to Morocco
el('ms-search').addEventListener('click', async () => {
    const query = el('ms-address').value.trim();
    if (!query) { panelError('Tapez une adresse à rechercher.'); return; }
    try {
        const url = 'https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=ma&accept-language=fr&q='
            + encodeURIComponent(query);
        const results = await (await fetch(url)).json();
        if (!results.length) { panelError('Adresse introuvable : cliquez directement sur la carte.'); return; }
        const lat = Number(results[0].lat);
        const lng = Number(results[0].lon);
        setDraft(lat, lng);
        map.setView([lat, lng], 16);
        el('ms-feedback').classList.add('d-none');
    } catch {
        panelError("Recherche impossible (pas d'internet ?) : cliquez directement sur la carte.");
    }
});
el('ms-address').addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); el('ms-search').click(); }
});

el('ms-form').addEventListener('submit', async e => {
    e.preventDefault();
    const body = {
        userId: el('ms-user').value ? Number(el('ms-user').value) : null,
        title: el('ms-title').value,
        description: el('ms-desc').value,
        address: el('ms-address').value,
        latitude: draft ? draft.lat : null,
        longitude: draft ? draft.lng : null,
        radiusMeters: Number(el('ms-radius').value) || 100,
        scheduledDate: el('ms-date').value,
        plannedTime: el('ms-time').value
    };
    try {
        const editing = editingId !== null;
        const saved = await api(editing ? `/api/missions/${editingId}` : '/api/missions', {
            method: editing ? 'PUT' : 'POST',
            headers: jsonHeaders(),
            body: JSON.stringify(body)
        });
        closePanel();
        toast(editing ? 'Mission modifiée ✓' : `Mission créée ✓ ${firstName(saved.userName)} la voit dans son appli.`);
        if (selectedId !== saved.userId) select(saved.userId);
        await refresh(true);
    } catch (err) {
        panelError(err.message);
    }
});

// ---------- start ----------
el('ms-date').value = todayIso();
el('ms-date').addEventListener('change', () => {
    needFit = true;
    tripKey = '';
    void refresh(true);
});

const fromUrl = Number(new URLSearchParams(location.search).get('userId'));
void loadUsers()
    .catch(() => toast('Impossible de charger la liste des agents.'))
    .finally(async () => {
        await refresh(true);
        select(users.some(u => u.id === fromUrl) ? fromUrl : null);
    });

setInterval(() => { void refresh(false); }, REFRESH_MS);

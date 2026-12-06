// ===== Dashboard =====
// One idea: the admin sees at a glance which agents need attention (they come first),
// what each agent is doing, and what just happened. Refreshed every 20 s.

const REFRESH_MS = 20000;
const SHARING = {
    SHARING: { label: 'en partage',        dot: '#5271DE' },
    PAUSED:  { label: 'partage en pause',  dot: '#7048E8' },
    STALE:   { label: 'position ancienne', dot: '#ADB5BD' }
};
const MISSION_LABEL = { TODO: 'À faire', ON_THE_WAY: 'En route', ON_SITE: 'Sur place', DONE: 'Terminée', CANCELLED: 'Annulée' };
const MISSION_ICON = { TODO: 'bi-circle', ON_THE_WAY: 'bi-car-front', ON_SITE: 'bi-geo-alt', DONE: 'bi-check2-circle' };

const el = id => document.getElementById(id);
const time = iso => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
const firstName = name => name.split(' ')[0];

function escapeHtml(text) {
    return String(text ?? '')
        .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
        .replaceAll('"', '&quot;').replaceAll("'", '&#39;');
}

/** HTML is always cleaned with DOMPurify before being shown (protection against XSS). */
function setHtml(element, html) {
    element.innerHTML = DOMPurify.sanitize(html);
}

async function getJson(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`Erreur ${response.status}`);
    return response.json();
}

function ago(iso) {
    const minutes = Math.round((Date.now() - new Date(iso)) / 60000);
    if (minutes < 1) return "à l'instant";
    if (minutes < 60) return `il y a ${minutes} min`;
    return `il y a ${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
}

// ===== Header =====
el('db-date').textContent = new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
const hour = new Date().getHours();
el('db-title').textContent = hour < 18 ? 'Bonjour 👋 Voici votre journée.' : 'Bonsoir 👋 Voici le bilan de la journée.';

// ===== Live map of the agents =====
const map = L.map('db-map', { zoomControl: false, attributionControl: false }).setView([33.5899, -7.62], 12);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
const agentLayer = L.layerGroup().addTo(map);
let mapFitted = false;

function renderMap(latest, needsAttention) {
    agentLayer.clearLayers();
    const bounds = [];
    latest.forEach(p => {
        const status = SHARING[p.sharingStatus] || SHARING.STALE;
        const alert = needsAttention.has(p.userId);
        L.circleMarker([p.latitude, p.longitude], {
            radius: 9, color: alert ? '#C42B6B' : '#fff', weight: alert ? 4 : 3, fillColor: status.dot, fillOpacity: 1
        })
            .bindTooltip(escapeHtml(firstName(p.userName)), { permanent: true, direction: 'top', offset: [0, -10], className: 'sg-label' })
            .on('click', () => { location.href = `/missions?userId=${p.userId}`; })
            .addTo(agentLayer);
        bounds.push([p.latitude, p.longitude]);
    });
    if (!mapFitted && bounds.length > 0) {
        map.fitBounds(bounds, { padding: [40, 40], maxZoom: 15 });
        mapFitted = true;
    }
}

// ===== Today's GPS points of an agent → distance + unplanned stops =====
async function dayOf(user, missionsOfUser) {
    const from = new Date();
    from.setHours(0, 0, 0, 0);
    const params = new URLSearchParams({ userId: user.id, from: from.toISOString(), to: new Date().toISOString() });
    try {
        const points = await getJson(`/api/positions/history?${params}`);
        points.sort((a, b) => new Date(a.recordedAt) - new Date(b.recordedAt));
        let meters = 0;
        for (let i = 1; i < points.length; i++) {
            meters += SmartGeoJourney.meters(points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude);
        }
        const active = missionsOfUser.filter(m => m.status !== 'CANCELLED');
        const unplanned = SmartGeoJourney.findStops(points).filter(s => !active.some(m =>
            SmartGeoJourney.meters(s.lat, s.lng, m.latitude, m.longitude) <= Math.max(m.radiusMeters * 1.5, 80)));
        return { meters, unplanned };
    } catch {
        return { meters: 0, unplanned: [] };
    }
}

// ===== Load everything =====
async function refresh() {
    try {
        const [users, missions, latestList, conversations, requests] = await Promise.all([
            getJson('/api/admin/users'),
            getJson('/api/missions'),
            getJson('/api/positions/latest'),
            getJson('/api/conversations'),
            getJson('/api/location-requests').catch(() => [])
        ]);
        const latest = new Map(latestList.map(p => [p.userId, p]));
        const unreadBy = new Map(conversations.map(c => [c.userId, c.unreadCount]));
        const activeUsers = users.filter(u => u.status === 'ACTIVE');
        const days = await Promise.all(activeUsers.map(u => dayOf(u, missions.filter(m => m.userId === u.id))));

        const agents = activeUsers.map((u, i) => buildAgent(u, missions, latest.get(u.id), days[i], unreadBy.get(u.id) || 0));
        // Agents that need attention first, then by name
        const urgent = a => a.issues.filter(i => !i.soft).length;
        agents.sort((a, b) => urgent(b) - urgent(a) || a.user.name.localeCompare(b.user.name));

        renderNumbers(agents, missions, conversations);
        renderAgents(agents);
        renderActivity(missions, requests);
        renderMap(latestList, new Set(agents.filter(a => a.issues.some(i => !i.soft)).map(a => a.user.id)));
        el('db-updated').textContent = `Mis à jour à ${time(new Date().toISOString())}`;
    } catch (e) {
        setHtml(el('db-agents'), `<div class="db-empty">Impossible de charger le tableau de bord (${escapeHtml(e.message)}).</div>`);
    }
}

/** Everything about one agent, including the problems to show as small chips. */
function buildAgent(user, missions, position, day, unread) {
    const list = missions.filter(m => m.userId === user.id && m.status !== 'CANCELLED');
    const done = list.filter(m => m.status === 'DONE').length;
    const late = list.filter(m => m.late);
    const current = list.find(m => m.status === 'ON_SITE') || list.find(m => m.status === 'ON_THE_WAY') || list.find(m => m.status === 'TODO');
    const waiting = list.some(m => m.status === 'TODO' || m.status === 'ON_THE_WAY');
    const issues = [
        ...missionIssues(late, day),
        ...positionIssues(position, waiting),
        ...messageIssues(unread)
    ];
    return { user, list, done, late, current, position, day, issues };
}

/** Late missions + unplanned stops (need attention). */
function missionIssues(late, day) {
    const issues = [];
    if (late.length === 1) issues.push({ text: `En retard : ${late[0].title}` });
    if (late.length > 1) issues.push({ text: `${late.length} missions en retard` });
    day.unplanned.forEach(s => issues.push({ text: `Arrêt non prévu · ${SmartGeoJourney.duration(s.minutes)} (${time(s.from)})` }));
    return issues;
}

/** No position / stopped sending / paused / low battery. */
function positionIssues(position, waiting) {
    if (!position) return waiting ? [{ text: 'Aucune position aujourd\'hui' }] : [];
    const issues = [];
    if (position.sharingStatus === 'STALE' && waiting) {
        issues.push({ text: `Ne transmet plus depuis ${ago(position.recordedAt).replace('il y a ', '')}` });
    }
    if (position.sharingStatus === 'PAUSED') issues.push({ text: 'Partage en pause', soft: true });
    if (position.battery != null && position.battery < 20) {
        const where = position.sharingStatus === 'STALE' ? ' à sa dernière position' : '';
        issues.push({ text: `Batterie faible · ${position.battery} %${where}` });
    }
    return issues;
}

function messageIssues(unread) {
    if (!unread) return [];
    return [{ text: `${unread} message${unread > 1 ? 's' : ''} non lu${unread > 1 ? 's' : ''}`, soft: true }];
}

// ===== 1. The day in 5 numbers =====
function renderNumbers(agents, missions, conversations) {
    const active = missions.filter(m => m.status !== 'CANCELLED');
    const done = active.filter(m => m.status === 'DONE').length;
    const late = active.filter(m => m.late).length;
    const sharing = agents.filter(a => a.position?.sharingStatus === 'SHARING').length;
    const unread = conversations.reduce((sum, c) => sum + c.unreadCount, 0);
    const km = agents.reduce((sum, a) => sum + a.day.meters, 0) / 1000;

    el('kpi-missions').textContent = `${done} / ${active.length}`;
    el('kpi-missions-bar').style.width = active.length ? `${Math.round((done / active.length) * 100)}%` : '0';
    el('kpi-late').textContent = late;
    el('kpi-late').classList.toggle('attention', late > 0);
    el('kpi-field').textContent = `${sharing} / ${agents.length}`;
    el('kpi-km').textContent = `${km.toFixed(1)} km`;
    el('kpi-unread').textContent = unread;
    el('kpi-unread').classList.toggle('attention', unread > 0);
}

// ===== 2. Agents (problems first) =====
function renderAgents(agents) {
    const needing = agents.filter(a => a.issues.some(i => !i.soft)).length;
    setHtml(el('db-agents-sub'), needing
        ? `<span class="attention">${needing} agent${needing > 1 ? 's' : ''} demande${needing > 1 ? 'nt' : ''} votre attention</span>`
        : 'Tout va bien 👍 aucun retard, aucun arrêt suspect.');

    if (agents.length === 0) {
        setHtml(el('db-agents'), '<div class="db-empty">Aucun agent actif.</div>');
        return;
    }
    setHtml(el('db-agents'), agents.map(a => {
        const status = a.position ? (SHARING[a.position.sharingStatus] || SHARING.STALE) : null;
        const state = a.position ? `${status.label} · ${ago(a.position.recordedAt)}` : 'aucune position';
        let now = '<i class="bi bi-dash-circle"></i>Aucune mission aujourd\'hui';
        if (a.current) now = `<i class="bi ${MISSION_ICON[a.current.status]}"></i>${MISSION_LABEL[a.current.status]} · ${escapeHtml(a.current.title)}`;
        else if (a.list.length) now = '<i class="bi bi-check2-circle"></i>Journée terminée';
        const percent = a.list.length ? Math.round((a.done / a.list.length) * 100) : 0;
        const issues = a.issues.length
            ? `<div class="db-issues">${a.issues.map(i => `<span class="db-issue ${i.soft ? 'soft' : ''}">${escapeHtml(i.text)}</span>`).join('')}</div>`
            : '';
        return `
            <a class="db-agent" href="/missions?userId=${a.user.id}">
                <span class="db-avatar">${escapeHtml(initials(a.user.name))}<span class="dot" style="background:${status ? status.dot : '#D4D4D8'}"></span></span>
                <span style="min-width:0">
                    <span class="name">${escapeHtml(a.user.name)}</span><span class="state">${state}</span>
                    <div class="now">${now}</div>
                    ${issues}
                </span>
                <span class="db-progress">
                    <span class="count">${a.done}/${a.list.length} <small>missions</small></span>
                    <span class="db-bar"><span style="width:${percent}%"></span></span>
                </span>
                <i class="bi bi-chevron-right db-chev"></i>
            </a>`;
    }).join(''));
}

// ===== 3. Recent activity (newest first, today only) =====
function renderActivity(missions, requests) {
    const events = [];
    missions.forEach(m => {
        const who = escapeHtml(firstName(m.userName));
        const what = escapeHtml(m.title);
        if (m.startedAt) events.push({ at: m.startedAt, html: `<span class="who">${who}</span> part vers ${what}` });
        if (m.arrivedAt) events.push({ at: m.arrivedAt, html: `<span class="who">${who}</span> arrive · ${what}${m.autoCheckIn ? ' <span title="Pointage automatique">📍</span>' : ''}` });
        if (m.completedAt) events.push({ at: m.completedAt, html: `<span class="who">${who}</span> termine ${what}${m.proofUrl ? ' 📷' : ''}` });
    });
    requests.filter(r => r.respondedAt).forEach(r => events.push({
        at: r.respondedAt,
        html: `<span class="who">${escapeHtml(firstName(r.userName))}</span> ${r.status === 'TRANSMITTED' ? 'transmet sa position' : '<span class="attention">refuse la demande de position</span>'}`
    }));

    const today = new Date().toDateString();
    const recent = events
        .filter(e => new Date(e.at).toDateString() === today)
        .sort((a, b) => new Date(b.at) - new Date(a.at))
        .slice(0, 8);

    setHtml(el('db-activity'), recent.length
        ? recent.map(e => `<li><span class="t">${time(e.at)}</span><span>${e.html}</span></li>`).join('')
        : '<li class="db-empty">Pas encore d\'activité aujourd\'hui.</li>');
}

// ===== Start =====
void refresh();
setInterval(() => { void refresh(); }, REFRESH_MS);

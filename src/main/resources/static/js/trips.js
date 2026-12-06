// ===== Map =====
const map = L.map('map').setView([33.57, -7.59], 12);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap'
}).addTo(map);

// Routes go in their own layer UNDER the dots, so the dots stay clickable on top
map.createPane('routes');
map.getPane('routes').style.zIndex = 390;

// Everything we draw for a trip goes in this layer, so we can clear it easily
const tripLayer = L.layerGroup().addTo(map);
const replayLayer = L.layerGroup().addTo(map);   // moving agent + trail + missions during the replay
SmartGeoJourney.addLegend(map, ['start', 'move', 'stop', 'end'], 'topright');   // bottom = replay bar

// ===== Small helpers =====
const fmtTime = iso => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
const kmh = speed => Math.round((speed || 0) * 3.6);   // Android gives speed in m/s
const setText = (id, value) => document.getElementById(id).textContent = value;

function showMessage(text) {
    const box = document.getElementById('trip-message');
    box.textContent = text;
    box.classList.remove('d-none');
}
function hideMessage() { document.getElementById('trip-message').classList.add('d-none'); }

function resetSummary() {
    ['sum-start', 'sum-end', 'sum-duration', 'sum-distance', 'sum-points', 'sum-speed']
        .forEach(id => setText(id, '–'));
    showStops([]);
}

// A date as the "datetime-local" field wants it: "2026-12-03T08:00" (local time)
function toInputValue(date) {
    const pad = n => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

// ===== 1. Default period: today 00:00 → now =====
const now = new Date();
const startOfDay = new Date(now.getFullYear(), now.getMonth(), now.getDate());
document.getElementById('from').value = toInputValue(startOfDay);
document.getElementById('to').value = toInputValue(now);

// ===== 2. Fill the user list (real users) =====
fetch('/api/admin/users')
    .then(response => {
        if (!response.ok) throw new Error(`Erreur ${response.status}`);
        return response.json();
    })
    .then(users => {
        const select = document.getElementById('user');
        users
            .filter(u => u.status === 'ACTIVE')
            .forEach(u => select.add(new Option(`${u.name} (ID ${u.id})`, u.id)));
    })
    // Plan B: if loading fails, say it clearly
    .catch(() => showMessage('Impossible de charger la liste des utilisateurs.'));

// ===== 3. When the admin clicks "Afficher le trajet" =====
document.getElementById('trip-form').addEventListener('submit', event => {
    event.preventDefault();   // don't reload the page

    const userId = Number(document.getElementById('user').value);
    const from = new Date(document.getElementById('from').value);
    const to = new Date(document.getElementById('to').value);

    if (!userId) { showMessage('Choisissez un utilisateur.'); return; }
    if (!(from < to)) { showMessage('La date de fin doit être après la date de début.'); return; }

    // Real positions of this user between the 2 dates (sent in UTC, ISO format)
    const params = new URLSearchParams({ userId, from: from.toISOString(), to: to.toISOString() });
    fetch(`/api/positions/history?${params}`)
        .then(response => {
            if (!response.ok) throw new Error(`Erreur ${response.status}`);
            return response.json();
        })
        .then(points => {
            points.sort((a, b) => new Date(a.recordedAt) - new Date(b.recordedAt));
            drawTrip(points);
            // Same day → also show that day's missions during the replay
            if (from.toDateString() === to.toDateString()) void loadReplayMissions(userId, from);
        })
        // Plan B: if loading fails, say it clearly
        .catch(() => showMessage('Impossible de charger les trajets.'));
});

// ===== 4. Draw the trip + fill the summary =====
function drawTrip(points) {
    tripLayer.clearLayers();
    prepareReplay(points, points.map(p => [p.latitude, p.longitude]));

    if (points.length === 0) {
        resetSummary();
        showMessage('Aucune position enregistrée pour cette période.');
        return;
    }
    hideMessage();

    const latlngs = points.map(p => [p.latitude, p.longitude]);
    const first = points[0];
    const last = points[points.length - 1];

    // Route: follows the roads if possible (see drawRoute below)
    drawRoute(latlngs);

    // Stops (5 min or more at the same place) as pills, moving points as small dots
    const stops = SmartGeoJourney.findStops(points);
    SmartGeoJourney.drawPoints(tripLayer, points, stops, stops.map(stop => ({ stop, unplanned: false })));
    showStops(stops);

    // Start: white circle with a cornflower ring
    L.circleMarker(latlngs[0], { radius: 9, color: '#5271DE', weight: 4, fillColor: '#ffffff', fillOpacity: 1 })
        .bindTooltip(`Départ · ${fmtTime(first.recordedAt)}`, { permanent: true, direction: 'left', offset: [-12, 0], className: 'sg-label' })
        .addTo(tripLayer);

    // Arrival: raspberry dot
    L.circleMarker(latlngs[latlngs.length - 1], { radius: 10, color: '#ffffff', weight: 3, fillColor: '#C42B6B', fillOpacity: 1 })
        .bindTooltip(`Arrivée · ${fmtTime(last.recordedAt)}`, { permanent: true, direction: 'right', offset: [12, 0], className: 'sg-label' })
        .addTo(tripLayer);

    map.fitBounds(latlngs, { padding: [70, 70] });

    // Straight-line distance first (replaced by the road distance if OSRM answers)
    let meters = 0;
    for (let i = 1; i < latlngs.length; i++) {
        meters += map.distance(latlngs[i - 1], latlngs[i]);
    }

    // Duration
    const minutes = Math.round((new Date(last.recordedAt) - new Date(first.recordedAt)) / 60000);
    const duration = minutes >= 60
        ? `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`
        : `${minutes} min`;

    setText('sum-start', fmtTime(first.recordedAt));
    setText('sum-end', fmtTime(last.recordedAt));
    setText('sum-duration', duration);
    setText('sum-distance', `${(meters / 1000).toFixed(1)} km`);
    const stopped = stops.reduce((sum, s) => sum + s.minutes, 0);
    setText('sum-points', stops.length ? `${stops.length} · ${SmartGeoJourney.duration(stopped)}` : '0');
    setText('sum-speed', `${Math.max(...points.map(p => kmh(p.speed)))} km/h`);
}

// ===== 5. Follow the roads with OSRM (fallback: straight lines) =====
function drawRoute(latlngs) {
    // Keep at most 100 points (limit of the public OSRM server)
    const step = Math.ceil(latlngs.length / 100);
    const sample = latlngs.filter((p, i) => i % step === 0 || i === latlngs.length - 1);

    // OSRM wants "longitude,latitude" pairs separated by ";"
    const coords = sample.map(([lat, lng]) => `${lng},${lat}`).join(';');
    // "route" = road path passing through each GPS point, in order
    const url = `https://router.project-osrm.org/route/v1/driving/${coords}?overview=full&geometries=geojson`;

    fetch(url)
        .then(response => response.json())
        .then(data => {
            if (data.code !== 'Ok' || !data.routes || data.routes.length === 0) {
                throw new Error('No route');
            }
            // GeoJSON gives [lng, lat]: flip to [lat, lng] for Leaflet
            const road = data.routes[0].geometry.coordinates.map(([lng, lat]) => [lat, lng]);
            addRouteLine(road);
            setReplayRoad(road);   // the replay follows the roads too

            // Road distance is more accurate than the straight-line one
            setText('sum-distance', `${(data.routes[0].distance / 1000).toFixed(1)} km`);
        })
        .catch(error => {
            console.warn('OSRM unavailable, straight lines instead:', error);
            addRouteLine(latlngs);
        });
}

let routeLine = null;   // the blue route (lighter while the replay draws the dark trail on top)

function addRouteLine(path) {
    L.polyline(path, { pane: 'routes', color: '#ffffff', weight: 10, opacity: 1 }).addTo(tripLayer);
    routeLine = L.polyline(path, { pane: 'routes', color: '#5271DE', weight: 5, opacity: 1 }).addTo(tripLayer);
}

function fadeRoute(faded) {
    routeLine?.setStyle(faded ? { color: '#B9C6F2', weight: 5 } : { color: '#5271DE', weight: 5 });
}
// ===== 6. List of stops (click = zoom on it) =====
let lastStops = [];

/** "À la mission ② Relevé des compteurs" or "Arrêt non prévu" (when the day's missions are known). */
function stopLabel(stop) {
    const missions = replay.missions || [];
    if (missions.length === 0) return { text: 'Arrêt', unplanned: false };
    const index = missions.findIndex(m =>
        SmartGeoJourney.meters(stop.lat, stop.lng, m.latitude, m.longitude) <= Math.max(m.radiusMeters * 1.5, 80));
    return index >= 0
        ? { text: `À la mission ${index + 1} · ${missions[index].title}`, unplanned: false }
        : { text: 'Arrêt non prévu (loin des missions)', unplanned: true };
}

function showStops(stops) {
    lastStops = stops;
    const list = document.getElementById('trip-stops');
    list.replaceChildren();
    if (stops.length === 0) {
        const empty = document.createElement('li');
        empty.className = 'when';
        empty.textContent = 'Aucun arrêt de 5 minutes ou plus.';
        list.append(empty);
        return;
    }
    stops.forEach(stop => {
        const item = document.createElement('li');
        const when = document.createElement('span');
        when.className = 'when';
        when.textContent = `${fmtTime(stop.from)} → ${fmtTime(stop.to)}`;
        const what = document.createElement('span');
        what.className = 'what';
        what.textContent = SmartGeoJourney.duration(stop.minutes);
        const top = document.createElement('div');
        top.className = 'd-flex justify-content-between w-100';
        top.append(when, what);
        const where = document.createElement('div');
        where.className = 'jr-where';
        const label = stopLabel(stop);
        where.textContent = label.text;
        if (label.unplanned) item.classList.add('unplanned');
        item.style.flexDirection = 'column';
        item.style.alignItems = 'flex-start';
        item.append(top, where);
        item.addEventListener('click', () => map.setView([stop.lat, stop.lng], 17));
        list.append(item);
    });
}

// ===== 7. Replay ▶: the agent's day played like a little movie =====
const MISSION_COLORS = { TODO: '#7048E8', ON_THE_WAY: '#8FA4EE', ON_SITE: '#5271DE', DONE: '#2F49B0' };
const replay = {
    points: [], times: [], road: [], cum: [], pointOnRoad: [],
    t: 0, playing: false, speed: 300, lastFrame: 0,
    agent: null, trail: null, missions: [], pins: [], stops: [], lastEvent: ''
};
const bar = document.getElementById('replay-bar');
const slider = document.getElementById('rp-slider');

function prepareReplay(points, road) {
    pauseReplay();
    replayLayer.clearLayers();
    replay.missions = [];
    replay.pins = [];
    replay.lastEvent = '';
    replay.points = points;
    replay.times = points.map(p => new Date(p.recordedAt).getTime());
    replay.stops = SmartGeoJourney.findStops(points);
    bar.classList.toggle('d-none', points.length < 2);
    if (points.length < 2) return;
    replay.t = replay.times[0];
    slider.max = String(replay.times.at(-1) - replay.times[0]);
    slider.value = '0';
    replay.trail = L.polyline([], { pane: 'routes', color: '#2F49B0', weight: 7, opacity: 1 }).addTo(replayLayer);
    replay.agent = L.marker(road[0], {
        zIndexOffset: 1000,
        icon: L.divIcon({ className: '', html: '<div class="rp-agent"></div>', iconSize: [22, 22], iconAnchor: [11, 11] })
    }).bindTooltip('', { permanent: true, direction: 'top', offset: [0, -14], className: 'sg-label' }).addTo(replayLayer);
    setReplayRoad(road);
}

/** Road path for the replay; each GPS point gets its place on the road (searching forward). */
function setReplayRoad(road) {
    replay.road = road;
    replay.cum = [0];
    for (let i = 1; i < road.length; i++) replay.cum.push(replay.cum[i - 1] + map.distance(road[i - 1], road[i]));
    let from = 0;
    replay.pointOnRoad = replay.points.map(p => {
        let best = from;
        let bestDistance = Infinity;
        for (let i = from; i < road.length; i++) {
            const d = map.distance([p.latitude, p.longitude], road[i]);
            if (d < bestDistance) { bestDistance = d; best = i; }
        }
        from = best;
        return best;
    });
    replay.trail?.bringToFront();   // the dark trail stays above the (later loaded) road route
    renderReplay();
}

async function loadReplayMissions(userId, day) {
    try {
        const date = day.toLocaleDateString('sv-SE');
        const response = await fetch(`/api/missions?date=${date}&userId=${userId}`);
        if (!response.ok) return;
        replay.missions = (await response.json()).filter(m => m.status !== 'CANCELLED');
        replay.pins = replay.missions.map((m, i) => L.marker([m.latitude, m.longitude], {
            zIndexOffset: 500,
            icon: L.divIcon({ className: '', html: `<div class="rp-pin" style="background:${MISSION_COLORS.TODO}">${i + 1}</div>`, iconSize: [26, 26], iconAnchor: [13, 13] })
        }).bindTooltip(m.title).addTo(replayLayer));
        showStops(lastStops);   // now each stop can say at which mission it was
        renderReplay();
    } catch {
        // missions are a bonus: the replay works without them
    }
}

/** Where the agent is at time t: between 2 GPS points, along the road. */
function placeAt(t) {
    const { times, cum, road, pointOnRoad } = replay;
    let k = 0;
    while (k < times.length - 2 && times[k + 1] <= t) k++;
    const span = times[k + 1] - times[k];
    const f = span > 0 ? Math.min(1, Math.max(0, (t - times[k]) / span)) : 1;
    const distance = cum[pointOnRoad[k]] + (cum[pointOnRoad[k + 1]] - cum[pointOnRoad[k]]) * f;
    let i = 0;
    while (i < cum.length - 2 && cum[i + 1] <= distance) i++;
    const segment = (cum[i + 1] ?? cum[i]) - cum[i];
    const g = segment > 0 ? (distance - cum[i]) / segment : 0;
    const a = road[i];
    const b = road[Math.min(i + 1, road.length - 1)];
    return { latlng: [a[0] + (b[0] - a[0]) * g, a[1] + (b[1] - a[1]) * g], index: i, point: replay.points[k] };
}

function missionStatusAt(m, t) {
    const reached = iso => iso && new Date(iso).getTime() <= t;
    if (reached(m.completedAt)) return 'DONE';
    if (reached(m.arrivedAt)) return 'ON_SITE';
    if (reached(m.startedAt)) return 'ON_THE_WAY';
    return 'TODO';
}

/** Missions change color as the day goes by; returns the last event reached ("📍 Arrivé : …"). */
function updateMissionPins(t) {
    let event = '';
    replay.missions.forEach((m, i) => {
        const pin = replay.pins[i]?.getElement()?.querySelector('.rp-pin');
        if (pin) pin.style.background = MISSION_COLORS[missionStatusAt(m, t)];
        if (m.arrivedAt && new Date(m.arrivedAt).getTime() <= t) event = `📍 Arrivé : ${m.title}`;
        if (m.completedAt && new Date(m.completedAt).getTime() <= t) event = `✓ Terminé : ${m.title}`;
    });
    return event;
}

function updateState(t, place, event) {
    const state = document.getElementById('rp-state');
    const stop = replay.stops.find(s => new Date(s.from).getTime() <= t && t <= new Date(s.to).getTime());
    const fresh = event && event !== replay.lastEvent;
    if (stop) state.textContent = `⏸ Arrêt de ${SmartGeoJourney.duration(stop.minutes)}`;
    else if (fresh) state.textContent = event;
    else if (!replay.playing) state.textContent = pausedHint();
    else state.textContent = `En déplacement · ${kmh(place.point.speed)} km/h`;
    state.classList.toggle('event', !stop && Boolean(fresh));
    replay.lastEvent = event;
}

function renderReplay() {
    if (!replay.agent || replay.road.length === 0) return;
    const t = replay.t;
    const place = placeAt(t);
    replay.agent.setLatLng(place.latlng);
    replay.trail.setLatLngs([...replay.road.slice(0, place.index + 1), place.latlng]);
    const clock = fmtTime(new Date(t).toISOString());
    replay.agent.setTooltipContent(clock);
    document.getElementById('rp-clock').textContent = clock;
    slider.value = String(t - replay.times[0]);
    updateState(t, place, updateMissionPins(t));
    // Keep the agent in view
    if (replay.playing && !map.getBounds().pad(-0.15).contains(place.latlng)) map.panTo(place.latlng);
}

function frame(now) {
    if (!replay.playing) return;
    const elapsed = replay.lastFrame ? now - replay.lastFrame : 0;
    replay.lastFrame = now;
    replay.t = Math.min(replay.times.at(-1), replay.t + elapsed * replay.speed);
    renderReplay();
    if (replay.t >= replay.times.at(-1)) {
        pauseReplay();
        return;
    }
    requestAnimationFrame(frame);
}

function playReplay() {
    if (replay.times.length < 2) return;
    if (replay.t >= replay.times.at(-1)) replay.t = replay.times[0];   // ended: start again
    replay.playing = true;
    replay.lastFrame = 0;
    fadeRoute(true);
    document.getElementById('rp-play').innerHTML = '<i class="bi bi-pause-fill"></i>';
    requestAnimationFrame(frame);
}

function pauseReplay() {
    replay.playing = false;
    document.getElementById('rp-play').innerHTML = '<i class="bi bi-play-fill"></i>';
    renderReplay();
}

document.getElementById('rp-play').addEventListener('click', () => {
    if (replay.playing) pauseReplay(); else playReplay();
});
slider.addEventListener('input', () => {
    replay.t = replay.times[0] + Number(slider.value);
    renderReplay();
});
document.querySelectorAll('.rp-speed button').forEach(button => button.addEventListener('click', () => {
    document.querySelectorAll('.rp-speed button').forEach(b => b.classList.toggle('active', b === button));
    replay.speed = Number(button.dataset.speed);
    if (replay.playing) return;
    playReplay();   // choosing a speed also starts the replay
}));

/** "Appuyez sur ▶ · le trajet est rejoué en 49 s" (shown while paused). */
function pausedHint() {
    const seconds = Math.round((replay.times.at(-1) - replay.t) / replay.speed / 1000);
    const length = seconds >= 60 ? `${Math.floor(seconds / 60)} min ${String(seconds % 60).padStart(2, '0')} s` : `${seconds} s`;
    return `Appuyez sur ▶ · rejoué en ${length} à cette vitesse`;
}

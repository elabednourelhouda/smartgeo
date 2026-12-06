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
SmartGeoJourney.addLegend(map, ['start', 'move', 'stop', 'end']);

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
        })
        // Plan B: if loading fails, say it clearly
        .catch(() => showMessage('Impossible de charger les trajets.'));
});

// ===== 4. Draw the trip + fill the summary =====
function drawTrip(points) {
    tripLayer.clearLayers();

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

            // Road distance is more accurate than the straight-line one
            setText('sum-distance', `${(data.routes[0].distance / 1000).toFixed(1)} km`);
        })
        .catch(error => {
            console.warn('OSRM unavailable, straight lines instead:', error);
            addRouteLine(latlngs);
        });
}

function addRouteLine(path) {
    L.polyline(path, { pane: 'routes', color: '#ffffff', weight: 10, opacity: 1 }).addTo(tripLayer);
    L.polyline(path, { pane: 'routes', color: '#5271DE', weight: 5,  opacity: 1 }).addTo(tripLayer);
}
// ===== 6. List of stops (click = zoom on it) =====
function showStops(stops) {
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
        item.append(when, what);
        item.addEventListener('click', () => map.setView([stop.lat, stop.lng], 17));
        list.append(item);
    });
}

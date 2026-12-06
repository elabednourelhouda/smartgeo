// 1. Create the map, centered on Casablanca
const map = L.map('map').setView([33.57, -7.59], 12);

// 2. OpenStreetMap background
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap'
}).addTo(map);

// 3. Sharing status: French label, pill style, dot color
const STATUS = {
    SHARING: { label: 'Partage actif',     css: 'status-active', dot: '#5271DE' },
    PAUSED:  { label: 'En pause',          css: 'status-paused', dot: '#7048E8' },
    STALE:   { label: 'Position ancienne', css: 'status-stale',  dot: '#868E96' }
};

const REFRESH_MS = 10000;   // update the map every 10 s (until the WebSocket is plugged in)
const markers = {};         // one marker per user: { userId: marker }
let firstLoad = true;

// Never insert text as HTML (protects against code injection)
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}

// CSRF security code, required by the server for POST
function jsonHeaders() {
    const headers = { 'Content-Type': 'application/json' };
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    if (token && header) headers[header] = token;
    return headers;
}

/** " · Batterie 23 %" (in raspberry under 20 %), or nothing if unknown. */
function batteryText(battery) {
    if (battery == null) return '';
    const low = battery < 20;
    return ` · <span style="color:${low ? '#C42B6B' : 'inherit'};font-weight:${low ? 700 : 400}">`
        + `<i class="bi ${low ? 'bi-battery' : 'bi-battery-half'}"></i> ${battery} %</span>`;
}

function popupHtml(p, status) {
    const date = new Date(p.recordedAt).toLocaleString('fr-FR');
    const accuracy = p.accuracy == null ? '—' : `${Math.round(p.accuracy)} m`;
    return `
        <strong>${escapeHtml(p.userName)}</strong> · ID ${p.userId}<br>
        <span class="status ${status.css}">${status.label}</span><br>
        Dernière transmission : ${date}<br>
        Précision : ${accuracy}${batteryText(p.battery)}<br>
        <button type="button" class="btn btn-sm w-100 mt-2 popup-request" data-user="${p.userId}"
                style="background:#2F49B0;color:#fff;border-radius:8px;">
            <i class="bi bi-crosshair me-1"></i>Demander la position
        </button>`;
}

// 4. "Demander la position" from a popup (scenario 2 of the cahier des charges)
map.on('popupopen', event => {
    const button = event.popup.getElement().querySelector('.popup-request');
    if (button) button.addEventListener('click', () => requestPosition(Number(button.dataset.user), button));
});

async function requestPosition(userId, button) {
    button.disabled = true;
    button.textContent = 'Envoi…';
    try {
        const response = await fetch('/api/location-requests', {
            method: 'POST', headers: jsonHeaders(), body: JSON.stringify({ userId })
        });
        if (!response.ok) {
            let message = response.status === 403 ? 'Session expirée : reconnectez-vous.' : `Erreur ${response.status}`;
            try {
                const data = await response.json();
                if (data.message) message = data.message;
            } catch {
                // the answer was not JSON: keep the generic message
            }
            throw new Error(message);
        }
        button.textContent = 'Demande envoyée ✓ (suivi dans « Demandes »)';
    } catch (error) {
        button.textContent = error.message;
        button.disabled = false;
    }
}

// 5. Load the latest positions and update the markers (without moving the map)
function refresh() {
    fetch('/api/positions/latest')
        .then(response => {
            if (!response.ok) throw new Error(`Erreur ${response.status}`);
            return response.json();
        })
        .then(positions => {
            const seen = new Set();

            positions.forEach(p => {
                const status = STATUS[p.sharingStatus] || STATUS.STALE;
                const latlng = [p.latitude, p.longitude];
                seen.add(p.userId);

                let marker = markers[p.userId];
                if (!marker) {
                    // New user on the map: create the marker
                    marker = L.circleMarker(latlng, {
                        radius: 10,
                        color: '#ffffff',       // white outline
                        weight: 3,
                        fillOpacity: 1
                    })
                        .addTo(map)
                        // White label with the first name, always visible
                        .bindTooltip(escapeHtml(p.userName.split(' ')[0]),
                            { permanent: true, direction: 'top', offset: [0, -12], className: 'sg-label' })
                        .bindPopup('');
                    markers[p.userId] = marker;
                }

                // Update position + color (status); details only if the popup is closed (keeps the button state)
                marker.setLatLng(latlng);
                marker.setStyle({ fillColor: status.dot });
                if (!marker.isPopupOpen()) marker.setPopupContent(popupHtml(p, status));
            });

            // Users who disappeared (account disabled): remove their marker
            Object.keys(markers).forEach(id => {
                if (!seen.has(Number(id))) {
                    map.removeLayer(markers[id]);
                    delete markers[id];
                }
            });

            // Coming from "Voir sur la carte" (?userId=…): zoom on that user and open their popup
            const focusId = Number(new URLSearchParams(location.search).get('userId'));
            if (firstLoad && markers[focusId]) {
                map.setView(markers[focusId].getLatLng(), 16);
                markers[focusId].bringToFront().openPopup();
                firstLoad = false;
            }

            // Zoom so that all users are visible, only the first time
            if (firstLoad && positions.length > 0) {
                map.fitBounds(positions.map(p => [p.latitude, p.longitude]), { padding: [60, 60] });
                firstLoad = false;
            }
        })
        // Plan B: if loading fails, keep the last markers and try again later
        .catch(error => console.error('Positions indisponibles :', error));
}

void refresh();
setInterval(() => { void refresh(); }, REFRESH_MS);
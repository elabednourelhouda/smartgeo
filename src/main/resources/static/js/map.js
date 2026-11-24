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

// 4. Load the latest positions (fake file for now, Malak's API later)
fetch('/mock/positions-latest.json')
    .then(response => response.json())
    .then(positions => {
        const points = [];

        positions.forEach(p => {
            const status = STATUS[p.sharingStatus] || STATUS.STALE;
            const date = new Date(p.recordedAt).toLocaleString('fr-FR');
            const firstName = p.userName.split(' ')[0];

            L.circleMarker([p.latitude, p.longitude], {
                radius: 10,
                color: '#ffffff',       // white outline
                weight: 3,
                fillColor: status.dot,  // color = status
                fillOpacity: 1
            })
                .addTo(map)
                // White label with the first name, always visible
                .bindTooltip(firstName, { permanent: true, direction: 'top', offset: [0, -12], className: 'sg-label' })
                // Details when clicked
                .bindPopup(`
                <strong>${p.userName}</strong> · ID ${p.userId}<br>
                <span class="status ${status.css}">${status.label}</span><br>
                Dernière transmission : ${date}<br>
                Précision : ${p.accuracy} m
            `);

            points.push([p.latitude, p.longitude]);
        });

        // Zoom so that all users are visible
        if (points.length > 0) {
            map.fitBounds(points, { padding: [60, 60] });
        }
    })
    // Plan B: if loading fails, say it instead of showing nothing
    .catch(error => console.error('Positions indisponibles :', error));
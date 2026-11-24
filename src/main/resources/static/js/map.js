// 1. Create the map, centered on Casablanca
const map = L.map('map').setView([33.57, -7.59], 12);

// 2. Add the OpenStreetMap background
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap'
}).addTo(map);

// 3. Sharing status labels (in French) and badge colors
const STATUS = {
    SHARING: { label: 'Partage actif',      color: 'success'   },
    PAUSED:  { label: 'En pause',           color: 'warning'   },
    STALE:   { label: 'Position ancienne',  color: 'secondary' }
};

// 4. Load the latest positions (fake file for now, Malak's API later)
fetch('/mock/positions-latest.json')
    .then(response => response.json())
    .then(positions => {
        const points = [];

        positions.forEach(p => {
            const status = STATUS[p.sharingStatus] || STATUS.STALE;
            const date = new Date(p.recordedAt).toLocaleString('fr-FR');

            // One marker per user, with an info popup when clicked
            L.marker([p.latitude, p.longitude]).addTo(map).bindPopup(`
                <strong>${p.userName}</strong> (ID ${p.userId})<br>
                <span class="badge bg-${status.color}">${status.label}</span><br>
                Dernière transmission : ${date}<br>
                Précision : ${p.accuracy} m
            `);

            points.push([p.latitude, p.longitude]);
        });

        // Zoom so that all users are visible
        if (points.length > 0) {
            map.fitBounds(points, { padding: [40, 40] });
        }
    });
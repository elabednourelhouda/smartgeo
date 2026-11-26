// Sharing status: French label + pill style (same as the map)
const STATUS = {
    SHARING: { label: 'Partage actif',     css: 'status-active' },
    PAUSED:  { label: 'En pause',          css: 'status-paused' },
    STALE:   { label: 'Position ancienne', css: 'status-stale'  }
};

// 1. Fill the 5 counters (fake file for now, Malak's API later)
fetch('/api/admin/dashboard')
    .then(response => response.json())
    .then(d => {
        document.getElementById('stat-total').textContent   = d.totalUsers;
        document.getElementById('stat-sharing').textContent = d.sharing;
        document.getElementById('stat-paused').textContent  = d.paused;
        document.getElementById('stat-stale').textContent   = d.stale;
        document.getElementById('stat-unread').textContent  = d.unreadMessages;
    })
    // Plan B: if loading fails, note it (the counters keep showing "–")
    .catch(error => console.error('Compteurs indisponibles :', error));

// 2. Fill the "Dernières positions" table (same data as the map)
fetch('/mock/positions-latest.json')
    .then(response => response.json())
    .then(positions => {
        // Most recent first
        positions.sort((a, b) => new Date(b.recordedAt) - new Date(a.recordedAt));

        const rows = positions.map(p => {
            const status = STATUS[p.sharingStatus] || STATUS.STALE;
            const date = new Date(p.recordedAt).toLocaleString('fr-FR', {
                day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit'
            });
            // Initials for the avatar: "Ali Benali" -> "AB"
            const initials = p.userName.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();

            return `
                <tr>
                    <td>
                        <div class="user-cell">
                            <span class="user-avatar">${initials}</span>
                            <div>${p.userName}<div class="user-id">ID ${p.userId}</div></div>
                        </div>
                    </td>
                    <td><span class="status ${status.css}">${status.label}</span></td>
                    <td>${date}</td>
                    <td>${p.accuracy} m</td>
                </tr>`;
        });

        document.getElementById('latest-positions').innerHTML = rows.join('');
    })
    // Plan B: if loading fails, show a message in the table instead of "Chargement…"
    .catch(() => {
        document.getElementById('latest-positions').innerHTML =
            '<tr><td colspan="4" class="text-center py-4">Impossible de charger les positions.</td></tr>';
    });
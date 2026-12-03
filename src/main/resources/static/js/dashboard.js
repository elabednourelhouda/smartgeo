// Sharing status: French label + pill style (same as the map)
const STATUS = {
    SHARING: { label: 'Partage actif',     css: 'status-active' },
    PAUSED:  { label: 'En pause',          css: 'status-paused' },
    STALE:   { label: 'Position ancienne', css: 'status-stale'  }
};

const REFRESH_MS = 10000;   // update the dashboard every 10 s

// Never insert text as HTML (protects against code injection)
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}

async function getJson(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`Erreur ${response.status}`);
    return response.json();
}

// 1. The 5 counters
function refreshCounters() {
    getJson('/api/admin/dashboard')
        .then(d => {
            document.getElementById('stat-total').textContent   = d.totalUsers;
            document.getElementById('stat-sharing').textContent = d.sharing;
            document.getElementById('stat-paused').textContent  = d.paused;
            document.getElementById('stat-stale').textContent   = d.stale;
            document.getElementById('stat-unread').textContent  = d.unreadMessages;
        })
        // Plan B: if loading fails, keep the last values
        .catch(error => console.error('Compteurs indisponibles :', error));
}

// 2. The "Dernières positions" table (same data as the map)
let tableLoaded = false;

function refreshTable() {
    getJson('/api/positions/latest')
        .then(positions => {
            // Most recent first
            positions.sort((a, b) => new Date(b.recordedAt) - new Date(a.recordedAt));

            if (positions.length === 0) {
                document.getElementById('latest-positions').innerHTML =
                    '<tr><td colspan="4" class="text-center py-4">Aucune position pour l\'instant.</td></tr>';
                tableLoaded = true;
                return;
            }

            const rows = positions.map(p => {
                const status = STATUS[p.sharingStatus] || STATUS.STALE;
                const date = new Date(p.recordedAt).toLocaleString('fr-FR', {
                    day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit'
                });
                // Initials for the avatar: "Ali Benali" -> "AB"
                const initials = p.userName.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
                const accuracy = p.accuracy == null ? '—' : `${Math.round(p.accuracy)} m`;

                return `
                    <tr>
                        <td>
                            <div class="user-cell">
                                <span class="user-avatar">${escapeHtml(initials)}</span>
                                <div>${escapeHtml(p.userName)}<div class="user-id">ID ${p.userId}</div></div>
                            </div>
                        </td>
                        <td><span class="status ${status.css}">${status.label}</span></td>
                        <td>${date}</td>
                        <td>${accuracy}</td>
                    </tr>`;
            });

            document.getElementById('latest-positions').innerHTML = rows.join('');
            tableLoaded = true;
        })
        // Plan B: show a message only if the table never loaded (otherwise keep the last rows)
        .catch(() => {
            if (!tableLoaded) {
                document.getElementById('latest-positions').innerHTML =
                    '<tr><td colspan="4" class="text-center py-4">Impossible de charger les positions.</td></tr>';
            }
        });
}

function refreshAll() {
    refreshCounters();
    refreshTable();
}

refreshAll();
setInterval(refreshAll, REFRESH_MS);
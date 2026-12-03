// Request statuses: French label, pill style, icon
const REQ_STATUS = {
    PENDING:     { label: 'En attente',             css: 'req-pending',     icon: 'bi-hourglass-split' },
    DELIVERED:   { label: 'Reçue par le téléphone', css: 'req-delivered',   icon: 'bi-phone' },
    TRANSMITTED: { label: 'Position transmise',     css: 'req-transmitted', icon: 'bi-check2-circle' },
    REFUSED:     { label: 'Refusée',                css: 'req-refused',     icon: 'bi-x-circle' },
    EXPIRED:     { label: 'Expirée',                css: 'req-expired',     icon: 'bi-clock' }
};

const REFRESH_MS = 5000;   // check the answers every 5 s (until the WebSocket is plugged in)

let users = [];      // active users (for the dropdown)
let requests = [];   // request history

const $ = id => document.getElementById(id);
const fmt = iso => new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' });
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();

// Never insert text as HTML (protects against code injection)
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}

function showFeedback(text, isError) {
    const box = $('req-feedback');
    box.textContent = text;
    box.className = 'req-feedback ' + (isError ? 'req-feedback-error' : 'req-feedback-ok');
}

// ===== Talking to the server =====
function jsonHeaders() {
    const headers = { 'Content-Type': 'application/json' };
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    if (token && header) headers[header] = token;
    return headers;
}

async function getJson(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`Erreur ${response.status}`);
    return response.json();
}

async function errorMessage(response) {
    if (response.status === 403) return 'Session expirée : reconnectez-vous.';
    try {
        const data = await response.json();
        if (data.message) return data.message;
    } catch {
        // the answer was not JSON: use the generic message below
    }
    return `Erreur ${response.status}`;
}

// ===== 1. Load users + history =====
Promise.all([
    getJson('/api/admin/users'),
    getJson('/api/location-requests')
]).then(([u, r]) => {
    users = u.filter(user => user.status === 'ACTIVE');
    requests = r;
    const select = $('req-user');
    users.forEach(user => select.add(new Option(`${user.name} (ID ${user.id})`, user.id)));
    render();
    setInterval(refresh, REFRESH_MS);
})
    // Plan B: if loading fails, say it clearly
    .catch(() => {
        $('req-rows').innerHTML = '<tr><td colspan="5" class="text-center py-4">Impossible de charger les demandes.</td></tr>';
    });

// Every 5 s: the phone's answers (Reçue, Transmise, Refusée) and expired requests
async function refresh() {
    try {
        requests = await getJson('/api/location-requests');
        render();
    } catch {
        // network hiccup: we simply try again at the next refresh
    }
}

// ===== 2. Draw the table =====
function render() {
    if (requests.length === 0) {
        $('req-rows').innerHTML = '<tr><td colspan="5" class="text-center py-4">Aucune demande pour l\'instant.</td></tr>';
        return;
    }
    const sorted = [...requests].sort((a, b) => new Date(b.requestedAt) - new Date(a.requestedAt));
    $('req-rows').innerHTML = sorted.map(r => {
        const s = REQ_STATUS[r.status];
        const action = r.status === 'TRANSMITTED'
            ? `<a href="/map?userId=${r.userId}" class="link-sg"><i class="bi bi-map me-1"></i>Voir sur la carte</a>`
            : '';
        return `
            <tr>
                <td><div class="user-cell"><span class="user-avatar">${initials(r.userName)}</span>
                    <div>${escapeHtml(r.userName)}<div class="user-id">ID ${r.userId}</div></div></div></td>
                <td>${fmt(r.requestedAt)}</td>
                <td><span class="status ${s.css}"><i class="bi ${s.icon} me-1"></i>${s.label}</span></td>
                <td>${r.respondedAt ? fmt(r.respondedAt) : '—'}</td>
                <td class="text-end">${action}</td>
            </tr>`;
    }).join('');
}

// ===== 3. "Demander la position" (saved on the server) =====
$('req-form').addEventListener('submit', async event => {
    event.preventDefault();
    const userId = Number($('req-user').value);
    const user = users.find(u => u.id === userId);

    if (!user) { showFeedback('Choisissez un utilisateur.', true); return; }

    const alreadyOpen = requests.some(r => r.userId === userId && (r.status === 'PENDING' || r.status === 'DELIVERED'));
    if (alreadyOpen) { showFeedback('Une demande est déjà en cours pour cet utilisateur.', true); return; }

    try {
        const response = await fetch('/api/location-requests', {
            method: 'POST', headers: jsonHeaders(), body: JSON.stringify({ userId })
        });
        if (!response.ok) throw new Error(await errorMessage(response));
        requests.push(await response.json());
        render();
        showFeedback(`Demande envoyée à ${user.name}. En attente de la réponse du téléphone…`, false);
    } catch (error) {
        showFeedback(error.message, true);
    }
});
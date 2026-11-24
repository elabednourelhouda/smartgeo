// Request statuses: French label, pill style, icon
const REQ_STATUS = {
    PENDING:     { label: 'En attente',             css: 'req-pending',     icon: 'bi-hourglass-split' },
    DELIVERED:   { label: 'Reçue par le téléphone', css: 'req-delivered',   icon: 'bi-phone' },
    TRANSMITTED: { label: 'Position transmise',     css: 'req-transmitted', icon: 'bi-check2-circle' },
    REFUSED:     { label: 'Refusée',                css: 'req-refused',     icon: 'bi-x-circle' },
    EXPIRED:     { label: 'Expirée',                css: 'req-expired',     icon: 'bi-clock' }
};

let users = [];      // from positions-latest (name + sharing status)
let requests = [];   // request history

const fmt = iso => new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' });
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();

function showFeedback(text, isError) {
    const box = document.getElementById('req-feedback');
    box.textContent = text;
    box.className = 'req-feedback ' + (isError ? 'req-feedback-error' : 'req-feedback-ok');
}

// ===== 1. Load users + history (fake files for now) =====
Promise.all([
    fetch('/mock/positions-latest.json').then(r => r.json()),
    fetch('/mock/location-requests.json').then(r => r.json())   // later: GET /api/location-requests
]).then(([u, r]) => {
    users = u;
    requests = r;
    const select = document.getElementById('req-user');
    users.forEach(user => select.add(new Option(`${user.userName} (ID ${user.userId})`, user.userId)));
    render();
})
    // Plan B: if loading fails, say it clearly
    .catch(() => {
        document.getElementById('req-rows').innerHTML =
            '<tr><td colspan="5" class="text-center py-4">Impossible de charger les demandes.</td></tr>';
    });

// ===== 2. Draw the table =====
function render() {
    const sorted = [...requests].sort((a, b) => new Date(b.requestedAt) - new Date(a.requestedAt));
    document.getElementById('req-rows').innerHTML = sorted.map(r => {
        const s = REQ_STATUS[r.status];
        const action = r.status === 'TRANSMITTED'
            ? `<a href="/map" class="link-sg"><i class="bi bi-map me-1"></i>Voir sur la carte</a>`
            : '';
        return `
            <tr>
                <td><div class="user-cell"><span class="user-avatar">${initials(r.userName)}</span>
                    <div>${r.userName}<div class="user-id">ID ${r.userId}</div></div></div></td>
                <td>${fmt(r.requestedAt)}</td>
                <td><span class="status ${s.css}"><i class="bi ${s.icon} me-1"></i>${s.label}</span></td>
                <td>${r.respondedAt ? fmt(r.respondedAt) : '—'}</td>
                <td class="text-end">${action}</td>
            </tr>`;
    }).join('');
}

// ===== 3. "Demander la position" =====
document.getElementById('req-form').addEventListener('submit', event => {
    event.preventDefault();
    const userId = Number(document.getElementById('req-user').value);
    const user = users.find(u => u.userId === userId);

    if (!user) { showFeedback('Choisissez un utilisateur.', true); return; }

    const alreadyOpen = requests.some(r => r.userId === userId && (r.status === 'PENDING' || r.status === 'DELIVERED'));
    if (alreadyOpen) { showFeedback('Une demande est déjà en cours pour cet utilisateur.', true); return; }

    // Later: POST /api/location-requests  { userId }
    const req = {
        id: Date.now(), adminId: 1, userId, userName: user.userName,
        requestedAt: new Date().toISOString(), status: 'PENDING', respondedAt: null, positionId: null
    };
    requests.push(req);
    render();
    showFeedback(`Demande envoyée à ${user.userName}.`, false);

    simulatePhone(req, user.sharingStatus);
});

// ===== 4. SIMULATION of the phone's answer (until Malak's backend + WebSocket exist) =====
// Rules from the cahier des charges: a request never bypasses the user's choice.
function simulatePhone(req, sharingStatus) {
    const update = (status, responded) => {
        req.status = status;
        if (responded) req.respondedAt = new Date().toISOString();
        render();
    };

    if (sharingStatus === 'STALE') {
        // Phone unreachable: the request is never received, then expires
        setTimeout(() => update('EXPIRED', false), 6000);
        return;
    }
    setTimeout(() => {
        update('DELIVERED', false);   // the phone got the notification
        setTimeout(() => {
            // Sharing paused by the user -> refused, otherwise the position is sent
            update(sharingStatus === 'PAUSED' ? 'REFUSED' : 'TRANSMITTED', true);
        }, 2000);
    }, 1500);
}
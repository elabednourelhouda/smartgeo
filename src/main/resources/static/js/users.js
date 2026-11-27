// Days of the week: code stored in the database + French label
const DAYS = [['MON', 'Lun'], ['TUE', 'Mar'], ['WED', 'Mer'], ['THU', 'Jeu'], ['FRI', 'Ven'], ['SAT', 'Sam'], ['SUN', 'Dim']];

// Sharing status (same as the map)
const SHARING = {
    SHARING: { label: 'Partage actif',     css: 'status-active' },
    PAUSED:  { label: 'En pause',          css: 'status-paused' },
    STALE:   { label: 'Position ancienne', css: 'status-stale'  }
};

let users = [];
let schedules = [];
let positions = [];
let editingId = null;   // null = adding a new user, otherwise the id being edited

// ===== Helpers =====
const $ = id => document.getElementById(id);
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
const fmtShort = iso => new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });

// Never insert typed text as HTML (protects against code injection)
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}

// Small confirmation message at the bottom right, disappears after 2.5 s
let toastTimer = null;
function showToast(text) {
    const toast = $('toast');
    toast.textContent = text;
    toast.classList.remove('d-none');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toast.classList.add('d-none'), 2500);
}

// ===== Sending data to the server (with the CSRF security code) =====
function jsonHeaders() {
    const headers = { 'Content-Type': 'application/json' };
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    if (token && header) headers[header] = token;
    return headers;
}

async function sendJson(method, url, body) {
    const response = await fetch(url, { method, headers: jsonHeaders(), body: JSON.stringify(body) });
    if (!response.ok) {
        let message = `Erreur ${response.status}`;
        if (response.status === 403) {
            message = 'Session expirée : reconnectez-vous.';
        } else {
            try {
                const data = await response.json();
                if (data.message) message = data.message;
            } catch {
                // the answer was not JSON: keep the generic message
            }
        }
        throw new Error(message);
    }
    return response.status === 204 ? null : response.json();
}

// ===== 1. Load users + schedules + positions =====
Promise.all([
    fetch('/api/admin/users').then(r => r.json()),
    fetch('/api/schedules').then(r => r.json()),
    fetch('/mock/positions-latest.json').then(r => r.json())   // later: GET /api/positions/latest (Malak)
]).then(([u, s, p]) => {
    users = u;
    schedules = s;
    positions = p;
    render();
})
    // Plan B: if loading fails, say it clearly
    .catch(() => {
        $('user-rows').innerHTML = '<tr><td colspan="6" class="text-center py-4">Impossible de charger les utilisateurs.</td></tr>';
    });

// ===== 2. Draw the table =====
function scheduleText(s) {
    if (!s) return '<span class="sched-sub">Non défini</span>';
    const days = s.days.split(',')
        .map(code => (DAYS.find(d => d[0] === code) || [])[1])
        .filter(Boolean)
        .join(' ');
    const freq = s.frequency >= 60 ? `${s.frequency / 60} min` : `${s.frequency} s`;
    return `<div class="sched-text">${s.startTime} – ${s.endTime} · ${freq}</div>
            <div class="sched-sub">${s.enabled ? days : 'Désactivé'}</div>`;
}

function render() {
    const search = $('user-search').value.trim().toLowerCase();
    const filter = $('user-filter').value;

    const list = users
        .filter(u => filter === 'ALL' || u.status === filter)
        .filter(u => u.name.toLowerCase().includes(search) || u.username.toLowerCase().includes(search))
        .sort((a, b) => a.name.localeCompare(b.name, 'fr'));

    if (list.length === 0) {
        $('user-rows').innerHTML = '<tr><td colspan="6" class="text-center py-4">Aucun utilisateur trouvé.</td></tr>';
        return;
    }

    $('user-rows').innerHTML = list.map(u => {
        const active = u.status === 'ACTIVE';
        const pos = positions.find(p => p.userId === u.id);
        const share = pos
            ? `<span class="status ${SHARING[pos.sharingStatus].css}">${SHARING[pos.sharingStatus].label}</span>
               <div class="sched-sub mt-1">${fmtShort(pos.recordedAt)}</div>`
            : '<span class="sched-sub">Aucune position</span>';
        const sched = schedules.find(s => s.userId === u.id);

        return `
            <tr class="${active ? '' : 'row-disabled'}">
                <td>
                    <div class="user-cell">
                        <span class="user-avatar">${initials(u.name)}</span>
                        <div>${escapeHtml(u.name)}<div class="user-id">@${escapeHtml(u.username)} · ID ${u.id}</div></div>
                    </div>
                </td>
                <td>${escapeHtml(u.phone || '—')}</td>
                <td><span class="status ${active ? 'acc-active' : 'acc-disabled'}">${active ? 'Actif' : 'Désactivé'}</span></td>
                <td>${share}</td>
                <td>${scheduleText(sched)}</td>
                <td class="text-end">
                    <div class="row-actions">
                        <button type="button" class="btn-icon" onclick="openPanel(${u.id})">
                            <i class="bi bi-pencil"></i>Modifier
                        </button>
                        <button type="button" class="btn-icon ${active ? 'danger' : ''}" onclick="toggleStatus(${u.id})">
                            <i class="bi ${active ? 'bi-person-dash' : 'bi-person-check'}"></i>${active ? 'Désactiver' : 'Réactiver'}
                        </button>
                    </div>
                </td>
            </tr>`;
    }).join('');
}
$('user-search').addEventListener('input', render);
$('user-filter').addEventListener('change', render);

// ===== 3. Enable / disable an account (saved on the server) =====
async function toggleStatus(id) {
    const u = users.find(x => x.id === id);
    const newStatus = u.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
    try {
        const saved = await sendJson('PUT', `/api/admin/users/${id}`, {
            name: u.name, username: u.username, phone: u.phone, password: '', status: newStatus
        });
        Object.assign(u, saved);
        render();
        showToast(u.status === 'ACTIVE' ? `Compte de ${u.name} réactivé.` : `Compte de ${u.name} désactivé.`);
    } catch (error) {
        showToast(error.message);
    }
}

// ===== 4. Side panel (add / edit) =====
function openPanel(id) {
    editingId = id;
    const u = users.find(x => x.id === id);
    const s = schedules.find(x => x.userId === id);

    $('panel-title').textContent = u ? `Modifier ${u.name}` : 'Ajouter un utilisateur';
    $('f-name').value = u ? u.name : '';
    $('f-username').value = u ? u.username : '';
    $('f-phone').value = u ? (u.phone || '') : '';
    $('f-password').value = '';
    $('password-hint').textContent = u
        ? 'Laissez vide pour garder le mot de passe actuel.'
        : 'Obligatoire pour un nouvel utilisateur.';
    $('f-active').checked = u ? u.status === 'ACTIVE' : true;

    // Tracking settings (default: weekdays 08:00 – 18:00, every 30 s)
    $('f-schedule-enabled').checked = s ? s.enabled : false;
    $('f-start').value = s ? s.startTime : '08:00';
    $('f-end').value = s ? s.endTime : '18:00';
    const days = s ? s.days.split(',') : ['MON', 'TUE', 'WED', 'THU', 'FRI'];
    document.querySelectorAll('#f-days input').forEach(cb => cb.checked = days.includes(cb.value));
    $('f-frequency').value = String(s ? s.frequency : 30);

    hideError();
    $('panel-backdrop').classList.remove('d-none');
    $('user-panel').classList.remove('d-none');
    $('f-name').focus();
}

function closePanel() {
    $('panel-backdrop').classList.add('d-none');
    $('user-panel').classList.add('d-none');
}

$('btn-add-user').addEventListener('click', () => openPanel(null));
$('btn-close-panel').addEventListener('click', closePanel);
$('btn-cancel').addEventListener('click', closePanel);
$('panel-backdrop').addEventListener('click', closePanel);
document.addEventListener('keydown', event => { if (event.key === 'Escape') closePanel(); });

function showError(text) {
    $('form-error').textContent = text;
    $('form-error').classList.remove('d-none');
}
function hideError() { $('form-error').classList.add('d-none'); }

// ===== 5. Save the form (user + tracking settings saved on the server) =====
$('user-form').addEventListener('submit', async event => {
    event.preventDefault();

    const name = $('f-name').value.trim();
    const username = $('f-username').value.trim().toLowerCase();
    const phone = $('f-phone').value.trim();
    const password = $('f-password').value;
    const active = $('f-active').checked;
    const scheduleOn = $('f-schedule-enabled').checked;
    const start = $('f-start').value;
    const end = $('f-end').value;
    const frequency = Number($('f-frequency').value);
    const days = [...document.querySelectorAll('#f-days input:checked')].map(cb => cb.value);
    const isNew = editingId === null;

    // Checks (with a clear message for each problem); the server checks again
    if (!name) { showError('Le nom complet est obligatoire.'); return; }
    if (!/^[a-z0-9._-]{3,}$/.test(username)) {
        showError("L'identifiant doit contenir au moins 3 caractères (lettres minuscules, chiffres, point, tiret).");
        return;
    }
    if (users.some(u => u.username === username && u.id !== editingId)) { showError('Cet identifiant est déjà utilisé.'); return; }
    if (phone && !/^\+?[0-9 ]{8,}$/.test(phone)) { showError("Le numéro de téléphone n'est pas valide."); return; }
    if ((isNew || password) && password.length < 8) { showError('Le mot de passe doit contenir au moins 8 caractères.'); return; }
    if (scheduleOn && start >= end) { showError("L'heure de fin doit être après l'heure de début."); return; }
    if (scheduleOn && days.length === 0) { showError('Choisissez au moins un jour.'); return; }

    // 1) Save the user (the password is sent once, stored encrypted, never sent back)
    const body = { name, username, phone, password, status: active ? 'ACTIVE' : 'DISABLED' };
    let user;
    try {
        if (isNew) {
            user = await sendJson('POST', '/api/admin/users', body);
            users.push(user);
        } else {
            const saved = await sendJson('PUT', `/api/admin/users/${editingId}`, body);
            user = users.find(u => u.id === editingId);
            Object.assign(user, saved);
        }
    } catch (error) {
        showError(error.message);
        return;
    }

    // 2) Save the tracking settings
    const data = { userId: user.id, startTime: start, endTime: end, days: days.join(','), frequency, enabled: scheduleOn };
    const existing = schedules.find(s => s.userId === user.id);
    try {
        if (existing) {
            Object.assign(existing, await sendJson('PUT', `/api/schedules/${existing.id}`, data));
        } else {
            schedules.push(await sendJson('POST', '/api/schedules', data));
        }
    } catch (error) {
        render();
        showError(`Utilisateur enregistré, mais pas les paramètres de suivi : ${error.message}`);
        return;
    }

    closePanel();
    render();
    showToast(isNew ? `${name} a été ajouté.` : `Modifications enregistrées pour ${name}.`);
});
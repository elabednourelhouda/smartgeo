let ADMIN_ID = null;       // the logged-in admin (read from /api/auth/me)

let conversations = [];
let messages = [];         // messages of the open conversation
let activeUserId = null;
let pendingFile = null;    // file chosen with the paperclip, not sent yet

const REFRESH_MS = 10000;  // check for new messages every 10 s (until the WebSocket is plugged in)

// ===== Helpers =====
const $ = id => document.getElementById(id);
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
const time = iso => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
const sameDay = (a, b) => a.toDateString() === b.toDateString();

function shortDate(iso) {
    if (!iso) return '';
    return sameDay(new Date(iso), new Date())
        ? time(iso)
        : new Date(iso).toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit' });
}
function dayLabel(iso) {
    const d = new Date(iso);
    const yesterday = new Date(); yesterday.setDate(yesterday.getDate() - 1);
    if (sameDay(d, new Date())) return "Aujourd'hui";
    if (sameDay(d, yesterday)) return 'Hier';
    return d.toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
}
// Never insert typed text as HTML: this protects the page against code injection
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}
const fileNameOf = msg => msg.fileName || decodeURIComponent(msg.fileUrl.split('/').pop());
const isImage = name => /\.(png|jpe?g|gif|webp)$/i.test(name);
const isAudio = name => /\.(m4a|aac|mp3|ogg|webm)$/i.test(name);
let phones = {};           // userId -> phone number (for the "call" button)

// ===== Talking to the server =====
// CSRF security code, required by the server for PUT / POST
function csrfHeaders() {
    const headers = {};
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
    if (response.status === 413) return 'Fichier trop volumineux (8 Mo maximum).';
    try {
        const data = await response.json();
        if (data.message) return data.message;
    } catch {
        // the answer was not JSON: use the generic message below
    }
    return `Erreur ${response.status}`;
}

// ===== 1. Load who I am + the conversations =====
Promise.all([
    getJson('/api/auth/me'),
    getJson('/api/conversations'),
    getJson('/api/admin/users').catch(() => [])
]).then(([me, c, users]) => {
    ADMIN_ID = me.id;
    conversations = c;
    users.forEach(u => { if (u.phone) phones[u.id] = u.phone; });
    renderList();
    setInterval(refresh, REFRESH_MS);
})
    // Plan B: if loading fails, say it instead of staying on "Chargement…"
    .catch(() => {
        $('conv-list').innerHTML = '<p class="conv-empty">Impossible de charger les conversations.</p>';
    });

// Every 10 s: new messages, read receipts (✓✓), unread counters
async function refresh() {
    try {
        conversations = await getJson('/api/conversations');
        if (activeUserId !== null) {
            const fresh = await getJson(`/api/messages?userId=${activeUserId}`);
            const changed = fresh.length !== messages.length
                || fresh.some((m, i) => m.readAt !== messages[i]?.readAt);
            messages = fresh;
            if (messages.some(m => m.senderId === activeUserId && !m.readAt)) {
                await markRead(activeUserId);   // the conversation is open on screen
            }
            if (changed) renderChat();
        }
        renderList();
    } catch {
        // network hiccup: we simply try again at the next refresh
    }
}

// ===== 2. Conversation list (left) =====
function renderList() {
    const filter = $('conv-search').value.trim().toLowerCase();
    const items = conversations
        .filter(c => c.userName.toLowerCase().includes(filter))
        .sort((a, b) => (b.lastSentAt ? new Date(b.lastSentAt) : 0) - (a.lastSentAt ? new Date(a.lastSentAt) : 0));

    $('conv-list').innerHTML = items.length === 0
        ? '<p class="conv-empty">Aucune conversation trouvée.</p>'
        : items.map(c => `
            <button type="button" class="conv-item ${c.userId === activeUserId ? 'active' : ''}" onclick="openConversation(${c.userId})">
                <span class="user-avatar">${initials(c.userName)}</span>
                <span class="conv-text">
                    <span class="conv-top">
                        <span class="conv-name">${escapeHtml(c.userName)}</span>
                        <span class="conv-time">${shortDate(c.lastSentAt)}</span>
                    </span>
                    <span class="conv-bottom">
                        <span class="conv-preview">${c.lastMessage ? escapeHtml(c.lastMessage) : 'Nouvelle conversation'}</span>
                        ${c.unreadCount > 0 ? `<span class="notif">${c.unreadCount}</span>` : ''}
                    </span>
                </span>
            </button>`).join('');
}
$('conv-search').addEventListener('input', renderList);

// ===== 3. Open a conversation =====
async function openConversation(userId) {
    activeUserId = userId;
    const conv = conversations.find(c => c.userId === userId);

    $('chat-empty').classList.add('d-none');
    $('chat').classList.remove('d-none');
    $('chat-avatar').textContent = initials(conv.userName);
    $('chat-name').textContent = conv.userName;
    const phone = phones[conv.userId];
    $('chat-sub').textContent = phone ? `ID ${conv.userId} · ${phone}` : `ID ${conv.userId}`;
    const call = $('chat-call');
    call.classList.toggle('d-none', !phone);
    if (phone) call.href = `tel:${phone.replace(/[^0-9+]/g, '')}`;
    $('chat-body').innerHTML = '<p class="conv-empty">Chargement…</p>';
    removeAttachment();
    renderList();

    try {
        messages = await getJson(`/api/messages?userId=${userId}`);
        if (conv.unreadCount > 0) await markRead(userId);   // opening = reading
        renderList();
        renderChat();
    } catch {
        $('chat-body').innerHTML = '<p class="conv-empty">Impossible de charger les messages.</p>';
    }
    $('chat-input').focus();
}

async function markRead(userId) {
    const response = await fetch(`/api/messages/read?userId=${userId}`, { method: 'PUT', headers: csrfHeaders() });
    if (!response.ok) return;
    const conv = conversations.find(c => c.userId === userId);
    if (conv) conv.unreadCount = 0;
    void window.refreshUnreadBadge?.();   // update the sidebar badge right away // update the sidebar badge right away
    const now = new Date().toISOString();
    messages.filter(m => m.senderId === userId && !m.readAt).forEach(m => m.readAt = now);
}

// ===== 4. Messages (right) =====
function renderChat() {
    const thread = [...messages].sort((a, b) => new Date(a.sentAt) - new Date(b.sentAt));

    if (thread.length === 0) {
        $('chat-body').innerHTML = '<p class="conv-empty">Aucun message pour l\'instant. Écrivez le premier !</p>';
        return;
    }

    let html = '';
    let lastDay = '';
    thread.forEach(m => {
        // Day separator ("Aujourd'hui", "Hier", …)
        const day = new Date(m.sentAt).toDateString();
        if (day !== lastDay) {
            html += `<div class="chat-day"><span>${dayLabel(m.sentAt)}</span></div>`;
            lastDay = day;
        }

        const mine = m.senderId === ADMIN_ID;

        // Attachment: image preview or a file chip
        let file = '';
        if (m.fileUrl) {
            const name = fileNameOf(m);
            if (isAudio(name)) {
                file = `<div class="chat-voice"><i class="bi bi-mic-fill"></i><audio controls preload="none" src="${m.fileUrl}"></audio></div>`;
            } else file = isImage(name)
                ? `<a href="${m.fileUrl}" target="_blank"><img src="${m.fileUrl}" class="chat-img" alt="${escapeHtml(name)}"></a>`
                : `<a href="${m.fileUrl}" target="_blank" class="chat-file">
                       <i class="bi bi-file-earmark-text"></i><span>${escapeHtml(name)}</span>
                   </a>`;
        }

        // ✓ sent, ✓✓ read (only on the admin's messages)
        const ticks = mine ? `<i class="bi ${m.readAt ? 'bi-check2-all read' : 'bi-check2'}"></i>` : '';

        html += `
            <div class="bubble-row ${mine ? 'mine' : 'theirs'}">
                <div class="bubble">
                    ${file}
                    ${m.content ? `<div class="bubble-text">${escapeHtml(m.content)}</div>` : ''}
                    <div class="bubble-meta">${time(m.sentAt)} ${ticks}</div>
                </div>
            </div>`;
    });

    $('chat-body').innerHTML = html;
    $('chat-body').scrollTop = $('chat-body').scrollHeight;   // scroll to the latest message
}

// ===== 5. Attachments (paperclip) =====
$('chat-file').addEventListener('change', event => {
    pendingFile = event.target.files[0] || null;
    renderAttachment();
});
function renderAttachment() {
    const box = $('chat-attachment');
    if (!pendingFile) { box.classList.add('d-none'); box.innerHTML = ''; return; }
    box.classList.remove('d-none');
    box.innerHTML = `
        <i class="bi bi-paperclip"></i><span>${escapeHtml(pendingFile.name)}</span>
        <button type="button" class="chat-attachment-remove" onclick="removeAttachment()" aria-label="Retirer le fichier">
            <i class="bi bi-x"></i>
        </button>`;
}
function removeAttachment() {
    pendingFile = null;
    $('chat-file').value = '';
    renderAttachment();
}
// Show an error just above the message box
function showSendError(text) {
    const box = $('chat-attachment');
    box.classList.remove('d-none');
    box.innerHTML = `<i class="bi bi-exclamation-circle"></i><span>${escapeHtml(text)}</span>`;
}

// ===== 6. Send a message =====
// Enter = send, Shift + Enter = new line
$('chat-input').addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        $('chat-form').requestSubmit();
    }
});

$('chat-form').addEventListener('submit', async event => {
    event.preventDefault();
    const text = $('chat-input').value.trim();
    if (!text && !pendingFile) return;   // nothing to send

    // Form data: text and/or file (the file is uploaded to the server)
    const form = new FormData();
    form.append('receiverId', activeUserId);
    if (text) form.append('content', text);
    if (pendingFile) form.append('file', pendingFile);

    try {
        const response = await fetch('/api/messages', { method: 'POST', headers: csrfHeaders(), body: form });
        if (!response.ok) throw new Error(await errorMessage(response));
        const msg = await response.json();

        messages.push(msg);
        updateConversation(activeUserId, text || (isAudio(msg.fileName || '') ? 'Message vocal' : `Pièce jointe : ${msg.fileName}`), msg.sentAt);
        $('chat-input').value = '';
        removeAttachment();
        renderList();
        renderChat();
    } catch (error) {
        showSendError(error.message);
    }
});

function updateConversation(userId, preview, sentAt) {
    const conv = conversations.find(c => c.userId === userId);
    conv.lastMessage = preview;
    conv.lastSentAt = sentAt;
}
// ===== 7. Voice messages: click 🎙 to record, click again to send =====
let recorder = null;
let recordTimer = null;

$('chat-mic').addEventListener('click', async () => {
    if (recorder) {          // second click: stop → the message is sent
        recorder.stop();
        return;
    }
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
        showSendError("Ce navigateur ne peut pas enregistrer l'audio.");
        return;
    }
    try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        const chunks = [];
        recorder = new MediaRecorder(stream);
        recorder.ondataavailable = e => { if (e.data.size > 0) chunks.push(e.data); };
        recorder.onstop = () => {
            stream.getTracks().forEach(track => track.stop());
            clearInterval(recordTimer);
            $('chat-mic').classList.remove('recording');
            $('chat-mic').innerHTML = '<i class="bi bi-mic"></i>';
            recorder = null;
            const blob = new Blob(chunks, { type: chunks[0]?.type || 'audio/webm' });
            if (blob.size < 2000) {
                showSendError('Message vocal trop court.');
                return;
            }
            pendingFile = new File([blob], 'message-vocal.webm', { type: blob.type });
            $('chat-form').requestSubmit();   // sent like an attachment
        };
        recorder.start();
        const started = Date.now();
        $('chat-mic').classList.add('recording');
        const tick = () => {
            const s = Math.floor((Date.now() - started) / 1000);
            $('chat-mic').innerHTML = `<i class="bi bi-stop-fill"></i> ${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
            if (s >= 120) recorder?.stop();   // 2 minutes max
        };
        tick();
        recordTimer = setInterval(tick, 500);
    } catch {
        showSendError('Autorisez le micro dans le navigateur pour envoyer un message vocal.');
    }
});

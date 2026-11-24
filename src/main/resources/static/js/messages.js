const ADMIN_ID = 1;   // the logged-in admin (will come from the session later)

let conversations = [];
let messages = [];
let activeUserId = null;
let pendingFile = null;    // file chosen with the paperclip, not sent yet
let typingUserId = null;   // who is "typing…" right now

// ===== Helpers =====
const $ = id => document.getElementById(id);
const initials = name => name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
const time = iso => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
const sameDay = (a, b) => a.toDateString() === b.toDateString();

function shortDate(iso) {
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

// ===== 1. Load conversations + messages (fake files for now) =====
Promise.all([
    fetch('/mock/conversations.json').then(r => r.json()),   // later: GET /api/conversations
    fetch('/mock/messages.json').then(r => r.json())         // later: GET /api/messages?userId=...
]).then(([c, m]) => {
    conversations = c;
    messages = m;
    renderList();
})
    // Plan B: if loading fails, say it instead of staying on "Chargement…"
    .catch(() => {
        $('conv-list').innerHTML = '<p class="conv-empty">Impossible de charger les conversations.</p>';
    });

// ===== 2. Conversation list (left) =====
function renderList() {
    const filter = $('conv-search').value.trim().toLowerCase();
    const items = conversations
        .filter(c => c.userName.toLowerCase().includes(filter))
        .sort((a, b) => new Date(b.lastSentAt) - new Date(a.lastSentAt));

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
                        <span class="conv-preview">${escapeHtml(c.lastMessage)}</span>
                        ${c.unreadCount > 0 ? `<span class="notif">${c.unreadCount}</span>` : ''}
                    </span>
                </span>
            </button>`).join('');
}
$('conv-search').addEventListener('input', renderList);

// ===== 3. Open a conversation =====
function openConversation(userId) {
    activeUserId = userId;
    const conv = conversations.find(c => c.userId === userId);

    // Opening = reading: reset the unread counter (later: tell the server)
    conv.unreadCount = 0;
    messages.filter(m => m.senderId === userId && !m.readAt)
        .forEach(m => m.readAt = new Date().toISOString());

    $('chat-empty').classList.add('d-none');
    $('chat').classList.remove('d-none');
    $('chat-avatar').textContent = initials(conv.userName);
    $('chat-name').textContent = conv.userName;
    $('chat-sub').textContent = `ID ${conv.userId}`;

    renderList();
    renderChat();
    $('chat-input').focus();
}

// ===== 4. Messages (right) =====
function renderChat() {
    const thread = messages
        .filter(m => m.senderId === activeUserId || m.receiverId === activeUserId)
        .sort((a, b) => new Date(a.sentAt) - new Date(b.sentAt));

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

        // Attachment: image preview (for files just picked) or a file chip
        let file = '';
        if (m.fileUrl) {
            const name = fileNameOf(m);
            file = isImage(name) && m.fileUrl.startsWith('blob:')
                ? `<a href="${m.fileUrl}" target="_blank"><img src="${m.fileUrl}" class="chat-img" alt="${escapeHtml(name)}"></a>`
                : `<a href="${m.fileUrl}" target="_blank" class="chat-file">
                       <i class="bi ${isImage(name) ? 'bi-image' : 'bi-file-earmark-text'}"></i><span>${escapeHtml(name)}</span>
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

    // "…" bubble while the user is typing
    if (typingUserId === activeUserId) {
        html += '<div class="bubble-row theirs"><div class="bubble typing"><span></span><span></span><span></span></div></div>';
    }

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

// ===== 6. Send a message =====
// Enter = send, Shift + Enter = new line
$('chat-input').addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        $('chat-form').requestSubmit();
    }
});

$('chat-form').addEventListener('submit', event => {
    event.preventDefault();
    const text = $('chat-input').value.trim();
    if (!text && !pendingFile) return;   // nothing to send

    // Later: POST /api/messages (multipart if there is a file)
    const msg = {
        id: Date.now(), senderId: ADMIN_ID, receiverId: activeUserId, content: text,
        fileUrl: pendingFile ? URL.createObjectURL(pendingFile) : null,
        fileName: pendingFile ? pendingFile.name : null,
        sentAt: new Date().toISOString(), readAt: null
    };
    messages.push(msg);
    updateConversation(activeUserId, text || `Pièce jointe : ${msg.fileName}`, msg.sentAt);

    $('chat-input').value = '';
    removeAttachment();
    renderList();
    renderChat();

    simulateReply(activeUserId, msg);
});

function updateConversation(userId, preview, sentAt) {
    const conv = conversations.find(c => c.userId === userId);
    conv.lastMessage = preview;
    conv.lastSentAt = sentAt;
}

// ===== 7. SIMULATION of the user's reply (until Malak's backend + WebSocket exist) =====
const REPLIES = ['Bien reçu, merci.', "D'accord, je m'en occupe.", 'Je vous tiens au courant.', 'Parfait, merci !'];

function simulateReply(userId, sentMsg) {
    // 1.2 s: the user reads the message (✓✓) and starts typing (…)
    setTimeout(() => {
        sentMsg.readAt = new Date().toISOString();
        typingUserId = userId;
        if (userId === activeUserId) renderChat();
    }, 1200);

    // 3.2 s: the reply arrives
    setTimeout(() => {
        typingUserId = null;
        const isOpen = userId === activeUserId;
        const reply = {
            id: Date.now(), senderId: userId, receiverId: ADMIN_ID,
            content: REPLIES[Math.floor(Math.random() * REPLIES.length)],
            fileUrl: null, sentAt: new Date().toISOString(),
            readAt: isOpen ? new Date().toISOString() : null
        };
        messages.push(reply);
        updateConversation(userId, reply.content, reply.sentAt);
        if (!isOpen) conversations.find(c => c.userId === userId).unreadCount++;

        renderList();
        if (isOpen) renderChat();
    }, 3200);
}
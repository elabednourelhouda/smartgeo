// Red badge on "Messagerie" in the sidebar: the real number of unread messages
(function () {
    const badge = document.getElementById('sidebar-unread');
    if (!badge) return;   // page without a sidebar (login)

    async function refreshUnreadBadge() {
        try {
            const response = await fetch('/api/admin/dashboard');
            if (!response.ok) return;
            const data = await response.json();
            badge.textContent = data.unreadMessages;
            badge.classList.toggle('d-none', data.unreadMessages === 0);   // hidden when 0
        } catch {
            // network hiccup: keep the last value, try again later
        }
    }

    window.refreshUnreadBadge = refreshUnreadBadge;   // so the Messagerie page can update it right away
    void refreshUnreadBadge();   // runs in the background, no need to wait
    setInterval(refreshUnreadBadge, 15000);
})();
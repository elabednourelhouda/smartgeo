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

// "Réduire le menu": narrow sidebar (icons only) to give more room to the pages
(function () {
    const toggle = document.getElementById('sidebar-toggle');
    if (!toggle) return;
    toggle.addEventListener('click', () => {
        const collapsed = document.documentElement.classList.toggle('sidebar-collapsed');
        try {
            localStorage.setItem('smartgeo.sidebar', collapsed ? 'collapsed' : 'wide');
        } catch {
            // storage not available: the choice is only kept on this page
        }
        // Maps (Leaflet) must re-measure their new width once the menu has moved
        setTimeout(() => window.dispatchEvent(new Event('resize')), 250);
    });
})();

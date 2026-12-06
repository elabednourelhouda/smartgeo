// Runs before the page is drawn: reopens the menu as the admin left it (wide or narrow), without flicker.
try {
    if (localStorage.getItem('smartgeo.sidebar') === 'collapsed') {
        document.documentElement.classList.add('sidebar-collapsed');
    }
} catch {
    // storage not available: wide menu by default
}

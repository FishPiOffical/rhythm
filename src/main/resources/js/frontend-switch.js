document.addEventListener('submit', function (event) {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.classList.contains('frontend-switch')) return;
    const {pathname, search, hash} = window.location;
    const article = /^\/article\/[1-9][0-9]{0,18}$/.test(pathname);
    const names = article ? ['p', 'm', 'sort', 'author', 'comment']
        : pathname === '/search' ? ['key'] : pathname === '/cr' ? ['oId'] : [];
    const allowed = new URLSearchParams();
    for (const [name, value] of new URLSearchParams(search)) {
        if (names.includes(name)) allowed.append(name, value);
    }
    const serialized = allowed.toString();
    const fragment = article || pathname === '/cr' && /^#chatroom\d{1,32}$/.test(hash) ? hash : '';
    form.elements.namedItem('next').value = pathname + (serialized ? '?' + serialized : '') + fragment;
});

const frontendSwitchNoticeCookie = 'fishpi_frontend_switch_notice_v1';

document.addEventListener('click', function (event) {
    const cancel = event.target instanceof Element && event.target.closest('.frontend-switch__cancel');
    if (cancel) cancel.closest('.frontend-switch__dialog').close();
});

document.addEventListener('submit', function (event) {
    const form = event.target;
    if (event.defaultPrevented || !(form instanceof HTMLFormElement) || !form.classList.contains('frontend-switch')) return;
    const dialog = form.querySelector('.frontend-switch__dialog');
    const confirmed = dialog?.open && event.submitter === dialog.querySelector('.frontend-switch__confirm');
    const seen = document.cookie.split(';').some(cookie => cookie.trim() === `${frontendSwitchNoticeCookie}=1`);
    if (!seen && !confirmed && typeof dialog?.showModal === 'function') {
        event.preventDefault();
        if (!dialog.open) dialog.showModal();
        return;
    }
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
    if (confirmed) {
        const secure = window.location.protocol === 'https:' ? '; Secure' : '';
        document.cookie = `${frontendSwitchNoticeCookie}=1; Max-Age=31536000; Path=/; SameSite=Lax${secure}`;
    }
});

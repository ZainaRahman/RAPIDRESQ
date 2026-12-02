/*
 * RAPIDRESQ browser app: routing, session handling and the signed-in application shell.
 * Real authorization is enforced by the backend on every request; hiding a page here is a
 * usability feature, not a security control.
 */
import { authApi, notificationApi, onSessionInvalid, tokenStore } from './api.js';
import { icon } from './icons.js';
import {
    ROLE_LABEL, buttonClasses, emptyState, esc, logo, spinner, timeAgo, toast,
} from './ui.js';
import { landingPage, loginPage, registerPage } from './pages/public.js';
import { dashboardPage } from './pages/dashboard.js';
import { incidentDetailPage, incidentListPage, reportIncidentPage } from './pages/incidents.js';
import { assignmentsPage, myTeamPage, teamsPage } from './pages/operations.js';
import { auditLogPage, notificationsPage, profilePage, usersPage } from './pages/account.js';

const root = document.getElementById('root');

const SESSION_MESSAGES = {
    TOKEN_EXPIRED: 'Your session expired. Please sign in again.',
    TOKEN_REVOKED: 'You were signed out (session revoked). Please sign in again.',
    TOKEN_INVALID: 'Your session is no longer valid. Please sign in again.',
};

const state = {
    user: null,
    sessionMessage: null,
    returnTo: null,
    shell: null,
    cleanups: [],
};

/* ----------------------------------------------------------- Navigation */

/** Role-specific navigation. Every entry maps to an implemented route. */
const NAV = {
    CITIZEN: [
        ['/app/dashboard', 'Dashboard', 'layout-dashboard'],
        ['/app/report', 'Report emergency', 'siren'],
        ['/app/incidents', 'My reports', 'clipboard-list'],
        ['/app/notifications', 'Notifications', 'bell'],
    ],
    OPERATOR: [
        ['/app/dashboard', 'Command center', 'layout-dashboard'],
        ['/app/incidents', 'Incident queue', 'list-checks'],
        ['/app/assignments', 'Dispatch board', 'radio'],
        ['/app/teams', 'Rescue teams', 'truck'],
        ['/app/report', 'Log incident', 'file-warning'],
        ['/app/notifications', 'Notifications', 'bell'],
    ],
    RESCUE_TEAM: [
        ['/app/dashboard', 'Dashboard', 'layout-dashboard'],
        ['/app/assignments', 'Assignments', 'radio'],
        ['/app/my-team', 'Team status', 'truck'],
        ['/app/notifications', 'Notifications', 'bell'],
    ],
    ADMIN: [
        ['/app/incidents', 'Incidents', 'list-checks'],
        ['/app/assignments', 'Dispatch board', 'radio'],
        ['/app/teams', 'Rescue teams', 'truck'],
        ['/app/users', 'Users & roles', 'users'],
        ['/app/audit', 'Audit log', 'scroll-text'],
        ['/app/notifications', 'Notifications', 'bell'],
    ],
};

const CRUMB_LABELS = {
    dashboard: 'Dashboard',
    report: 'Report emergency',
    incidents: 'Incidents',
    assignments: 'Assignments',
    teams: 'Rescue teams',
    'my-team': 'Team status',
    users: 'Users',
    audit: 'Audit log',
    notifications: 'Notifications',
    profile: 'Profile',
};

const APP_ROUTES = [
    { path: 'dashboard', page: dashboardPage },
    { path: 'report', page: reportIncidentPage, roles: ['CITIZEN', 'OPERATOR', 'ADMIN'] },
    { path: 'incidents', page: incidentListPage },
    { path: /^incidents\/(\d+)$/, page: incidentDetailPage },
    { path: 'assignments', page: assignmentsPage, roles: ['OPERATOR', 'ADMIN', 'RESCUE_TEAM'] },
    { path: 'teams', page: teamsPage, roles: ['OPERATOR', 'ADMIN'] },
    { path: 'my-team', page: myTeamPage, roles: ['RESCUE_TEAM'] },
    { path: 'users', page: usersPage, roles: ['ADMIN'] },
    { path: 'audit', page: auditLogPage, roles: ['ADMIN'] },
    { path: 'notifications', page: notificationsPage },
    { path: 'profile', page: profilePage },
];

export function navigate(path, { replace = false } = {}) {
    if (replace) history.replaceState(null, '', path);
    else history.pushState(null, '', path);
    render();
}

/** Updates the address bar without re-rendering (used by pages that keep filters in the URL). */
function replaceQuery(params) {
    const search = params.toString();
    history.replaceState(null, '', location.pathname + (search ? `?${search}` : ''));
}

function runCleanups() {
    state.cleanups.splice(0).forEach((fn) => { try { fn(); } catch { /* ignore */ } });
    document.querySelectorAll('dialog.modal').forEach((d) => d.closeModal?.());
}

function context(container, params = []) {
    return {
        root: container,
        user: state.user,
        params,
        search: new URLSearchParams(location.search),
        navigate,
        replaceQuery,
        onCleanup: (fn) => state.cleanups.push(fn),
        poll(fn, ms) {
            const id = setInterval(() => { if (!document.hidden) fn(); }, ms);
            state.cleanups.push(() => clearInterval(id));
        },
        setUser(user) {
            state.user = user;
            refreshShellUser();
        },
        applyAuth(response) {
            tokenStore.set(response.accessToken);
            state.user = response.user;
            state.sessionMessage = null;
            refreshShellUser();
        },
        login: async (email, password, role) => {
            const response = await authApi.login(email, password, role);
            context(container).applyAuth(response);
            return response.user;
        },
        register: async (body) => {
            const response = await authApi.register(body);
            context(container).applyAuth(response);
            return response.user;
        },
        sessionMessage: () => state.sessionMessage,
        clearSessionMessage: () => { state.sessionMessage = null; },
        takeReturnTo: () => { const to = state.returnTo; state.returnTo = null; return to; },
    };
}

/* ---------------------------------------------------------------- Render */

function render() {
    runCleanups();
    const path = location.pathname.replace(/\/+$/, '') || '/';

    if (path === '/' || path === '/login' || path === '/register') {
        state.shell = null;
        const container = document.createElement('div');
        root.replaceChildren(container);
        const page = path === '/' ? landingPage : path === '/login' ? loginPage : registerPage;
        page(context(container));
        window.scrollTo(0, 0);
        return;
    }

    if (path === '/app' || path.startsWith('/app/')) {
        if (!state.user) {
            state.returnTo = location.pathname + location.search;
            navigate('/login', { replace: true });
            return;
        }
        const sub = path.replace(/^\/app\/?/, '');
        if (!sub) {
            navigate('/app/dashboard', { replace: true });
            return;
        }
        mountShell();
        updateShell(path);
        const main = state.shell.querySelector('#main');
        const container = document.createElement('div');
        main.replaceChildren(container);
        window.scrollTo(0, 0);

        for (const route of APP_ROUTES) {
            const match = typeof route.path === 'string' ? (sub === route.path ? [] : null) : sub.match(route.path)?.slice(1);
            if (!match) continue;
            if (route.roles && !route.roles.includes(state.user.role)) {
                container.innerHTML = emptyState({
                    title: 'This area is not available for your role',
                    description: 'Your account does not have permission to view this page.',
                    iconName: 'shield-off',
                    action: `<a href="/app/dashboard" class="${buttonClasses('secondary')}">Back to dashboard</a>`,
                });
                return;
            }
            route.page(context(container, match));
            return;
        }
        container.innerHTML = notFound();
        return;
    }

    state.shell = null;
    root.innerHTML = `<div class="center-page">${notFound()}</div>`;
}

function notFound() {
    return emptyState({
        title: 'Page not found',
        description: 'The page you are looking for does not exist.',
        action: `<a href="/" class="${buttonClasses('secondary')}">Go home</a>`,
    });
}

/* ------------------------------------------------------------- App shell */

function initials(name) {
    return name.split(' ').map((p) => p[0]).slice(0, 2).join('').toUpperCase();
}

function navLinks() {
    return `<nav aria-label="Main" class="nav">${NAV[state.user.role].map(([to, label, iconName]) => `<a href="${to}" class="nav-link" data-nav="${to}">${icon(iconName, 18)}<span class="flex-1">${esc(label)}</span></a>`).join('')}</nav>`;
}

function roleChip() {
    return `<div class="role-chip"><span class="live-led" aria-hidden="true"></span>${esc(ROLE_LABEL[state.user.role])} console</div>`;
}

const sidebarNote = '<div class="sidebar-note"><strong>Demo platform</strong>Not connected to emergency services. Call your local emergency number in a real emergency.</div>';

function mountShell() {
    if (state.shell && state.shell.dataset.role === state.user.role && root.contains(state.shell)) return;
    const shell = document.createElement('div');
    shell.className = 'shell';
    shell.dataset.role = state.user.role;
    shell.innerHTML = `<a href="#main" class="skip-link" data-skip>Skip to content</a>
    <aside class="sidebar"><div class="sidebar-brand"><a href="/app/dashboard" aria-label="RAPIDRESQ dashboard">${logo()}</a></div>${roleChip()}<div class="sidebar-scroll scrollbar-thin">${navLinks()}</div>${sidebarNote}</aside>
    <div data-drawer hidden></div>
    <div class="with-sidebar">
      <header class="topbar">
        <button type="button" class="icon-btn menu-toggle" data-open-drawer aria-label="Open navigation">${icon('menu', 20)}</button>
        <nav aria-label="Breadcrumb" class="crumbs" data-crumbs></nav>
        <div class="topbar-right">
          <div class="menu" data-menu="notifications"><button type="button" class="icon-btn" data-menu-button aria-label="Notifications" aria-expanded="false" aria-haspopup="true">${icon('bell', 20)}</button></div>
          <div class="menu" data-menu="profile"><button type="button" class="account-btn" data-menu-button aria-expanded="false" aria-haspopup="true" aria-label="Account menu"><span class="avatar" data-initials></span><span class="account-text"><span class="name" data-name></span><span class="role" data-role-label></span></span>${icon('chevron-down', 16, 'account-chevron')}</button></div>
        </div>
      </header>
      <main id="main" class="main" tabindex="-1"></main>
    </div>`;
    root.replaceChildren(shell);
    state.shell = shell;
    refreshShellUser();

    shell.querySelector('[data-skip]').addEventListener('click', (e) => {
        e.preventDefault();
        shell.querySelector('#main').focus();
    });
    shell.querySelector('[data-open-drawer]').addEventListener('click', openDrawer);
    shell.querySelectorAll('[data-menu]').forEach((menu) => {
        menu.querySelector('[data-menu-button]').addEventListener('click', () => toggleMenu(menu));
    });
}

function refreshShellUser() {
    if (!state.shell || !state.user) return;
    state.shell.querySelector('[data-initials]').textContent = initials(state.user.fullName);
    state.shell.querySelector('[data-name]').textContent = state.user.fullName;
    state.shell.querySelector('[data-role-label]').textContent = ROLE_LABEL[state.user.role];
}

function updateShell(path) {
    state.shell.querySelectorAll('[data-nav]').forEach((a) => {
        const active = path === a.dataset.nav || path.startsWith(`${a.dataset.nav}/`);
        a.classList.toggle('active', active);
        if (active) a.setAttribute('aria-current', 'page');
        else a.removeAttribute('aria-current');
    });
    closeDrawer();
    closeMenus();

    const parts = path.replace(/^\/app\/?/, '').split('/').filter(Boolean);
    const crumbs = parts.map((part, i) => {
        const href = `/app/${parts.slice(0, i + 1).join('/')}`;
        const label = CRUMB_LABELS[part] ?? (/^\d+$/.test(part) ? `RR-${part.padStart(6, '0')}` : part);
        const last = i === parts.length - 1;
        return `<li>${icon('chevron-right', 14)}${last ? `<span aria-current="page" class="current">${esc(label)}</span>` : `<a href="${esc(href)}">${esc(label)}</a>`}</li>`;
    }).join('');
    state.shell.querySelector('[data-crumbs]').innerHTML = `<ol><li><a href="/app/dashboard">Console</a></li>${crumbs}</ol>`;
}

function openDrawer() {
    const holder = state.shell.querySelector('[data-drawer]');
    holder.hidden = false;
    holder.innerHTML = `<div class="drawer" role="dialog" aria-modal="true" aria-label="Navigation"><button type="button" class="drawer-backdrop" data-close-drawer aria-label="Close navigation"></button><aside class="drawer-panel"><div class="drawer-head">${logo()}<button type="button" class="icon-btn" data-close-drawer aria-label="Close navigation">${icon('x', 20)}</button></div>${roleChip()}<div class="sidebar-scroll">${navLinks()}</div>${sidebarNote}</aside></div>`;
    const path = location.pathname;
    holder.querySelectorAll('[data-nav]').forEach((a) => a.classList.toggle('active', path === a.dataset.nav || path.startsWith(`${a.dataset.nav}/`)));
    holder.querySelectorAll('[data-close-drawer]').forEach((b) => b.addEventListener('click', closeDrawer));
}

function closeDrawer() {
    const holder = state.shell?.querySelector('[data-drawer]');
    if (holder) { holder.hidden = true; holder.innerHTML = ''; }
}

function closeMenus() {
    state.shell?.querySelectorAll('[data-menu]').forEach((menu) => {
        menu.querySelector('.popover')?.remove();
        menu.querySelector('[data-menu-button]').setAttribute('aria-expanded', 'false');
    });
}

function toggleMenu(menu) {
    const open = menu.querySelector('.popover');
    closeMenus();
    if (open) return;
    menu.querySelector('[data-menu-button]').setAttribute('aria-expanded', 'true');
    if (menu.dataset.menu === 'profile') openProfileMenu(menu);
    else openNotificationMenu(menu);
}

function openProfileMenu(menu) {
    const pop = document.createElement('div');
    pop.className = 'popover popover-profile';
    pop.innerHTML = `<div class="popover-head"><p class="name">${esc(state.user.fullName)}</p><p class="email">${esc(state.user.email)}</p></div>
    <a href="/app/profile" class="menu-item">${icon('user-circle-2', 16)} Profile &amp; security</a>
    <button type="button" class="menu-item danger" data-logout>${icon('log-out', 16)} Sign out</button>`;
    pop.querySelector('[data-logout]').addEventListener('click', async () => {
        closeMenus();
        try { await authApi.logout(); } catch { /* token may already be invalid */ }
        tokenStore.clear();
        state.user = null;
        navigate('/login', { replace: true });
    });
    menu.appendChild(pop);
}

async function openNotificationMenu(menu) {
    const pop = document.createElement('div');
    pop.className = 'popover popover-notifications';
    pop.innerHTML = `<div class="popover-head"><p class="display strong text-sm text-white">Notifications</p></div><ul class="popover-list divide scrollbar-thin"><li class="popover-empty" style="padding:24px 16px">Loading…</li></ul><a href="/app/notifications" class="popover-foot">View all notifications</a>`;
    menu.appendChild(pop);
    const list = pop.querySelector('ul');
    try {
        const data = await notificationApi.list({ page: 0, size: 6 });
        if (!pop.isConnected) return;
        list.innerHTML = data.content.length === 0
            ? '<li class="popover-empty">You are all caught up.</li>'
            : data.content.map((n) => `<li><button type="button" class="popover-item" data-id="${Number(n.id)}" data-incident="${n.incidentId ? Number(n.incidentId) : ''}" data-read="${n.read}"><span class="unread-dot ${n.read ? 'read' : ''}" aria-hidden="true"></span><span class="min-w-0"><span class="n-title ${n.read ? '' : 'unread'}">${esc(n.title)}${n.read ? '' : '<span class="sr-only"> (unread)</span>'}</span><span class="n-text">${esc(n.message)}</span><span class="n-time">${esc(timeAgo(n.createdAt))}</span></span></button></li>`).join('');
    } catch (e) {
        list.innerHTML = `<li class="popover-empty">${esc(e.message)}</li>`;
    }
    list.addEventListener('click', async (e) => {
        const item = e.target.closest('[data-id]');
        if (!item) return;
        if (item.dataset.read !== 'true') await notificationApi.markRead(Number(item.dataset.id)).catch(() => undefined);
        closeMenus();
        if (item.dataset.incident) navigate(`/app/incidents/${item.dataset.incident}`);
    });
}

/* ------------------------------------------------------------ Global wiring */

document.addEventListener('click', (e) => {
    if (state.shell) {
        const inMenu = e.target.closest('[data-menu]');
        if (!inMenu) closeMenus();
    }
    const a = e.target.closest('a[href]');
    if (!a || e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    if (a.target || a.hasAttribute('download')) return;
    const href = a.getAttribute('href');
    if (!href.startsWith('/') || href.startsWith('//') || href.startsWith('/api')) return;
    e.preventDefault();
    if (href !== location.pathname + location.search) navigate(href);
    else closeMenus();
});

document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { closeMenus(); closeDrawer(); }
});

window.addEventListener('popstate', render);

onSessionInvalid((code) => {
    state.user = null;
    state.sessionMessage = SESSION_MESSAGES[code] ?? 'Please sign in again.';
    if (location.pathname.startsWith('/app')) {
        state.returnTo = location.pathname + location.search;
        navigate('/login', { replace: true });
    }
});

async function start() {
    root.innerHTML = spinner('Restoring session');
    if (tokenStore.get()) {
        try {
            state.user = await authApi.me();
        } catch {
            tokenStore.clear();
        }
    }
    render();
}

window.addEventListener('unhandledrejection', (e) => {
    if (e.reason?.message) toast.error(e.reason.message);
});

start();

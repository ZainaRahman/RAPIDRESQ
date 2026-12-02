/* Users & roles, audit log, notifications and profile & security. */
import { auditApi, errorMessage, notificationApi, profileApi, teamApi, userApi } from '../api.js';
import { icon } from '../icons.js';
import {
    EMAIL_RE, PHONE_RE, ROLES, ROLE_LABEL, badge, button, cardHeader, emptyState, errorState, esc, field,
    formatDateTime, humanize, inlineAlert, openModal, options, pageHeader, pagination, passwordInput, passwordProblem,
    setBusy, showErrors, spinner, timeAgo, toast, wirePasswordToggles,
} from '../ui.js';

/* ------------------------------------------------------------------ Users */

const ROLE_TONE = { ADMIN: 'red', OPERATOR: 'teal', RESCUE_TEAM: 'amber', CITIZEN: 'neutral' };

export function usersPage(ctx) {
    let query = '';
    let role = '';
    let page = 0;
    let users = [];

    ctx.root.innerHTML = `${pageHeader({
        title: 'Users &amp; roles',
        subtitle: 'Privileged accounts (operator, rescue team, administrator) can only be created here.',
        actions: button('New user', { iconName: 'user-plus', attrs: 'data-new-user' }),
    })}
  <section class="card card-pad-sm mb-4 users-filter">
    <div class="with-icon flex-1">${icon('search', 16)}<input class="input" data-q aria-label="Search users" placeholder="Search name or email"></div>
    <select class="select" data-role aria-label="Filter by role"><option value="">All roles</option>${options(ROLES, ROLE_LABEL)}</select>
  </section>
  <section class="card" data-results>${spinner('Loading users')}</section>`;
    const results = ctx.root.querySelector('[data-results]');

    const load = async () => {
        try {
            const data = await userApi.search({ q: query || undefined, role: role || undefined, page, size: 15 });
            if (!results.isConnected) return;
            users = data.content;
            if (users.length === 0) {
                results.innerHTML = emptyState({ title: 'No users found' });
                return;
            }
            results.innerHTML = `<div class="table-scroll"><table class="table table-wide" style="min-width:760px"><thead><tr><th>User</th><th>Role</th><th>Team</th><th>Last sign-in</th><th>Status</th><th class="right">Actions</th></tr></thead><tbody>${users.map((u) => `<tr>
        <td><p class="user-name">${esc(u.fullName)}</p><p class="user-email">${esc(u.email)}</p></td>
        <td>${badge(ROLE_TONE[u.role] ?? 'neutral', esc(ROLE_LABEL[u.role] ?? u.role))}</td>
        <td style="color:var(--ink-300)">${esc(u.teamName ?? '—')}</td>
        <td class="muted" title="${esc(formatDateTime(u.lastLoginAt))}">${esc(u.lastLoginAt ? timeAgo(u.lastLoginAt) : 'Never')}</td>
        <td>${badge(u.active ? 'green' : 'neutral', u.active ? 'Active' : 'Disabled')}</td>
        <td class="right nowrap">${button('Edit', { variant: 'ghost', size: 'sm', iconName: 'pencil', attrs: `data-edit="${Number(u.id)}"` })}${button(u.active ? 'Deactivate' : 'Activate', { variant: 'ghost', size: 'sm', disabled: u.id === ctx.user.id, attrs: `data-toggle="${Number(u.id)}"${u.id === ctx.user.id ? ' title="You cannot deactivate your own account"' : ''}` })}</td>
      </tr>`).join('')}</tbody></table></div>${pagination(data.page, data.totalPages, data.totalElements)}`;
        } catch (e) {
            if (results.isConnected) results.innerHTML = errorState(e.message);
        }
    };

    let debounce;
    ctx.root.querySelector('[data-q]').addEventListener('input', (e) => {
        clearTimeout(debounce);
        debounce = setTimeout(() => { query = e.target.value; page = 0; load(); }, 350);
    });
    ctx.onCleanup(() => clearTimeout(debounce));
    ctx.root.querySelector('[data-role]').addEventListener('change', (e) => { role = e.target.value; page = 0; load(); });

    ctx.root.addEventListener('click', async (e) => {
        if (e.target.closest('[data-new-user]')) { userEditor('new', load); return; }
        const edit = e.target.closest('[data-edit]');
        if (edit) { userEditor(users.find((u) => u.id === Number(edit.dataset.edit)), load); return; }
        const toggle = e.target.closest('[data-toggle]');
        if (toggle) {
            const u = users.find((x) => x.id === Number(toggle.dataset.toggle));
            try {
                await userApi.setActive(u.id, !u.active);
                toast.success(`${u.fullName} ${u.active ? 'deactivated' : 'activated'}`);
                load();
            } catch (err) {
                toast.error(errorMessage(err));
            }
            return;
        }
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) { page = Number(pageBtn.dataset.page); load(); }
        if (e.target.closest('[data-retry]')) load();
    });

    load();
}

function userEditor(user, onSaved) {
    const isNew = user === 'new';
    const u = isNew ? { fullName: '', email: '', phone: '', role: 'OPERATOR', teamId: null } : user;
    const dialog = openModal({
        title: isNew ? 'Create user' : 'Edit user',
        description: isNew ? 'Share the initial password securely and ask the user to change it.' : u.email,
        body: `<form class="space-y-4" novalidate data-form>
      <div data-error></div>
      <div data-role-warning></div>
      ${field({ label: 'Full name', id: 'u-name', required: true, control: `<input id="u-name" class="input" value="${esc(u.fullName)}">` })}
      ${isNew ? field({ label: 'Email', id: 'u-email', required: true, control: '<input id="u-email" type="email" class="input">' })
            + field({ label: 'Initial password', id: 'u-pw', required: true, control: passwordInput('u-pw', 'password', 'new-password') }) : ''}
      ${field({ label: 'Phone', id: 'u-phone', control: `<input id="u-phone" class="input" value="${esc(u.phone ?? '')}">` })}
      <div class="two-col-sm">
        ${field({ label: 'Role', id: 'u-role', required: true, control: `<select id="u-role" class="select">${options(ROLES, ROLE_LABEL, u.role)}</select>` })}
        <div data-team-field></div>
      </div>
    </form>`,
        footer: button('Cancel', { variant: 'secondary', attrs: 'data-close' }) + button(isNew ? 'Create user' : 'Save changes', { attrs: 'data-save' }),
    });
    const form = dialog.querySelector('[data-form]');
    const roleSelect = form.querySelector('#u-role');
    let teams = [];
    let teamValue = u.teamId ? String(u.teamId) : '';

    const renderTeamField = () => {
        const holder = form.querySelector('[data-team-field]');
        const current = form.querySelector('#u-team');
        if (current) teamValue = current.value;
        holder.innerHTML = roleSelect.value === 'RESCUE_TEAM'
            ? field({ label: 'Team', id: 'u-team', required: true, control: `<select id="u-team" class="select"><option value="">Select a team</option>${teams.map((t) => `<option value="${Number(t.id)}"${String(t.id) === teamValue ? ' selected' : ''}>${esc(t.name)}</option>`).join('')}</select>` })
            : '';
        form.querySelector('[data-role-warning]').innerHTML = !isNew && roleSelect.value !== u.role
            ? inlineAlert('amber', 'Changing the role signs this user out of all sessions.') : '';
    };
    roleSelect.addEventListener('change', renderTeamField);
    teamApi.list().then((list) => { teams = list; renderTeamField(); }).catch(() => renderTeamField());
    renderTeamField();

    const save = async () => {
        const v = {
            fullName: form.querySelector('#u-name').value.trim(),
            email: form.querySelector('#u-email')?.value.trim() ?? '',
            password: form.querySelector('#u-pw')?.value ?? '',
            phone: form.querySelector('#u-phone').value,
            role: roleSelect.value,
            teamId: form.querySelector('#u-team')?.value ?? '',
        };
        const ok = showErrors(form, {
            'u-name': v.fullName.length < 2 ? 'At least 2 characters' : v.fullName.length > 100 ? 'At most 100 characters' : '',
            'u-email': isNew && !EMAIL_RE.test(v.email) ? 'Enter a valid email' : '',
            'u-pw': isNew ? passwordProblem(v.password) : '',
            'u-phone': PHONE_RE.test(v.phone) ? '' : 'Enter a valid phone number',
            'u-team': v.role === 'RESCUE_TEAM' && !v.teamId ? 'Rescue team accounts need a team' : '',
        });
        if (!ok) return;
        const teamId = v.role === 'RESCUE_TEAM' && v.teamId ? Number(v.teamId) : null;
        const restore = setBusy(dialog.querySelector('[data-save]'));
        try {
            if (isNew) await userApi.create({ fullName: v.fullName, email: v.email, password: v.password, phone: v.phone || undefined, role: v.role, teamId });
            else await userApi.update(user.id, { fullName: v.fullName, phone: v.phone || undefined, role: v.role, teamId });
            toast.success(isNew ? 'User created' : 'User updated');
            dialog.closeModal();
            onSaved();
        } catch (e) {
            restore();
            form.querySelector('[data-error]').innerHTML = inlineAlert('red', esc(e.message));
        }
    };
    dialog.querySelector('[data-save]').addEventListener('click', save);
    form.addEventListener('submit', (e) => { e.preventDefault(); save(); });
}

/* -------------------------------------------------------------- Audit log */

const ACTIONS = [
    'USER_REGISTERED', 'LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'LOGOUT', 'PASSWORD_CHANGED', 'PROFILE_UPDATED',
    'USER_CREATED', 'USER_UPDATED', 'USER_ROLE_CHANGED', 'USER_ACTIVATED', 'USER_DEACTIVATED',
    'INCIDENT_CREATED', 'INCIDENT_STATUS_CHANGED', 'INCIDENT_NOTE_ADDED',
    'ASSIGNMENT_CREATED', 'ASSIGNMENT_REASSIGNED', 'ASSIGNMENT_ACKNOWLEDGED', 'ASSIGNMENT_STARTED',
    'ASSIGNMENT_COMPLETED', 'ASSIGNMENT_RELEASED', 'TEAM_CREATED', 'TEAM_UPDATED', 'TEAM_AVAILABILITY_CHANGED',
    'TEAM_DEACTIVATED',
];
const ENTITIES = ['AUTH', 'USER', 'INCIDENT', 'ASSIGNMENT', 'RESCUE_TEAM'];

function formatDetails(details) {
    if (!details) return '—';
    try {
        return Object.entries(JSON.parse(details)).map(([k, v]) => `${k}: ${String(v)}`).join(' · ');
    } catch {
        return details;
    }
}

export function auditLogPage(ctx) {
    const filters = { action: '', entityType: '', entityId: '' };
    let page = 0;

    ctx.root.innerHTML = `${pageHeader({
        title: 'Audit log',
        subtitle: 'Append-only record of security-relevant and operational actions. Entries cannot be edited or deleted.',
    })}
  <section class="card card-pad-sm mb-4 audit-filter">
    <select class="select" data-f="action" aria-label="Filter by action"><option value="">All actions</option>${options(ACTIONS)}</select>
    <select class="select" data-f="entityType" aria-label="Filter by entity type"><option value="">All entities</option>${options(ENTITIES)}</select>
    <input class="input" data-f="entityId" aria-label="Entity ID" placeholder="Entity ID (e.g. 12)">
  </section>
  <section class="card" data-results>${spinner('Loading audit trail')}</section>`;
    const results = ctx.root.querySelector('[data-results]');

    const load = async () => {
        try {
            const data = await auditApi.search({ action: filters.action || undefined, entityType: filters.entityType || undefined, entityId: filters.entityId || undefined, page, size: 25 });
            if (!results.isConnected) return;
            if (data.content.length === 0) {
                results.innerHTML = emptyState({ iconName: 'scroll-text', title: 'No audit entries match' });
                return;
            }
            results.innerHTML = `<div class="table-scroll"><table class="table table-wide" style="min-width:900px"><thead><tr><th>Time</th><th>Action</th><th>Actor</th><th>Entity</th><th>Details</th><th>IP</th></tr></thead><tbody>${data.content.map((a) => `<tr style="vertical-align:top">
        <td class="nowrap muted">${esc(formatDateTime(a.createdAt))}</td>
        <td class="audit-action">${esc(a.action)}</td>
        <td style="color:var(--ink-200)">${esc(a.actorEmail ?? 'anonymous')}</td>
        <td class="nowrap" style="color:var(--ink-300)">${esc(humanize(a.entityType))} ${a.entityId ? `<span class="mono text-xs">#${esc(a.entityId)}</span>` : ''}</td>
        <td class="audit-details">${esc(formatDetails(a.details))}</td>
        <td class="mono text-xs faint">${esc(a.ipAddress ?? '—')}</td>
      </tr>`).join('')}</tbody></table></div>${pagination(data.page, data.totalPages, data.totalElements)}`;
        } catch (e) {
            if (results.isConnected) results.innerHTML = errorState(e.message);
        }
    };

    ctx.root.addEventListener('input', (e) => {
        const key = e.target.dataset.f;
        if (!key) return;
        filters[key] = key === 'entityId' ? e.target.value.trim() : e.target.value;
        page = 0;
        load();
    });
    ctx.root.addEventListener('click', (e) => {
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) { page = Number(pageBtn.dataset.page); load(); }
        if (e.target.closest('[data-retry]')) load();
    });
    load();
}

/* ---------------------------------------------------------- Notifications */

export function notificationsPage(ctx) {
    let unreadOnly = false;
    let page = 0;

    ctx.root.innerHTML = `${pageHeader({
        title: 'Notifications',
        subtitle: 'Updates are stored on the server and refreshed every 20 seconds.',
        actions: button('Unread only', { variant: 'secondary', attrs: 'data-unread aria-pressed="false"' }),
    })}
  <section class="card" data-results>${spinner('Loading notifications')}</section>`;
    const results = ctx.root.querySelector('[data-results]');

    const load = async () => {
        try {
            const data = await notificationApi.list({ unreadOnly, page, size: 20 });
            if (!results.isConnected) return;
            if (data.content.length === 0) {
                results.innerHTML = emptyState({ iconName: 'bell', title: unreadOnly ? 'No unread notifications' : 'No notifications yet' });
                return;
            }
            results.innerHTML = `<ul class="divide">${data.content.map((n) => `<li><button type="button" class="notif" data-id="${Number(n.id)}" data-incident="${n.incidentId ? Number(n.incidentId) : ''}" data-read="${n.read}"><span class="unread-dot ${n.read ? 'read' : ''}" aria-hidden="true"></span><span class="min-w-0 flex-1"><span class="n-title ${n.read ? '' : 'unread'}">${esc(n.title)}${n.read ? '' : '<span class="sr-only"> (unread)</span>'}</span><span class="n-text">${esc(n.message)}</span></span><time datetime="${esc(n.createdAt)}" title="${esc(formatDateTime(n.createdAt))}">${esc(timeAgo(n.createdAt))}</time></button></li>`).join('')}</ul>${pagination(data.page, data.totalPages, data.totalElements)}`;
        } catch (e) {
            if (results.isConnected) results.innerHTML = errorState(e.message);
        }
    };

    ctx.root.addEventListener('click', async (e) => {
        const toggle = e.target.closest('[data-unread]');
        if (toggle) {
            unreadOnly = !unreadOnly;
            page = 0;
            toggle.textContent = unreadOnly ? 'Show all' : 'Unread only';
            toggle.setAttribute('aria-pressed', String(unreadOnly));
            load();
            return;
        }
        const item = e.target.closest('[data-id]');
        if (item) {
            if (item.dataset.read !== 'true') await notificationApi.markRead(Number(item.dataset.id)).catch(() => undefined);
            if (item.dataset.incident) ctx.navigate(`/app/incidents/${item.dataset.incident}`);
            else load();
            return;
        }
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) { page = Number(pageBtn.dataset.page); load(); }
        if (e.target.closest('[data-retry]')) load();
    });

    ctx.poll(load, 20000);
    load();
}

/* ----------------------------------------------------- Profile & security */

export function profilePage(ctx) {
    const user = ctx.user;
    ctx.root.innerHTML = `${pageHeader({ title: 'Profile &amp; security', subtitle: 'Manage your contact details and password.' })}
  <div class="two-col">
    <section class="card">${cardHeader({ title: 'Account' })}
      <form class="card-pad space-y-4" novalidate data-profile>
        <div data-error></div>
        <div class="row-wrap text-sm" style="color:var(--ink-300)"><span>${esc(user.email)}</span>${badge('teal', esc(ROLE_LABEL[user.role]))}${user.teamName ? badge('neutral', esc(user.teamName)) : ''}</div>
        <p class="text-xs faint">Member since ${esc(formatDateTime(user.createdAt))}. Your role can only be changed by an administrator.</p>
        ${field({ label: 'Full name', id: 'p-name', required: true, control: `<input id="p-name" class="input" value="${esc(user.fullName)}">` })}
        ${field({ label: 'Phone', id: 'p-phone', control: `<input id="p-phone" type="tel" class="input" value="${esc(user.phone ?? '')}">` })}
        ${button('Save profile', { type: 'submit', iconName: 'save' })}
      </form>
    </section>
    <section class="card">${cardHeader({ title: 'Change password', subtitle: 'Other signed-in sessions will be signed out.', iconName: 'key-round' })}
      <form class="card-pad space-y-4" novalidate data-password>
        <div data-error></div>
        ${field({ label: 'Current password', id: 'pw-current', required: true, control: passwordInput('pw-current', 'currentPassword', 'current-password') })}
        ${field({ label: 'New password', id: 'pw-new', required: true, control: passwordInput('pw-new', 'newPassword', 'new-password') })}
        ${field({ label: 'Confirm new password', id: 'pw-confirm', required: true, control: passwordInput('pw-confirm', 'confirm', 'new-password') })}
        ${button('Change password', { type: 'submit', iconName: 'key-round' })}
      </form>
    </section>
  </div>`;
    wirePasswordToggles(ctx.root);

    const profileForm = ctx.root.querySelector('[data-profile]');
    profileForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const fullName = profileForm.querySelector('#p-name').value.trim();
        const phone = profileForm.querySelector('#p-phone').value.trim();
        const ok = showErrors(profileForm, {
            'p-name': fullName.length < 2 ? 'At least 2 characters' : fullName.length > 100 ? 'At most 100 characters' : '',
            'p-phone': PHONE_RE.test(phone) ? '' : 'Enter a valid phone number',
        });
        if (!ok) return;
        profileForm.querySelector('[data-error]').innerHTML = '';
        const restore = setBusy(profileForm.querySelector('[type=submit]'));
        try {
            const updated = await profileApi.update({ fullName, phone: phone || undefined });
            ctx.setUser(updated);
            toast.success('Profile updated');
        } catch (err) {
            profileForm.querySelector('[data-error]').innerHTML = inlineAlert('red', esc(err.message));
        } finally {
            restore();
        }
    });

    const pwForm = ctx.root.querySelector('[data-password]');
    pwForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const currentPassword = pwForm.querySelector('#pw-current').value;
        const newPassword = pwForm.querySelector('#pw-new').value;
        const confirm = pwForm.querySelector('#pw-confirm').value;
        const ok = showErrors(pwForm, {
            'pw-current': currentPassword ? '' : 'Required',
            'pw-new': passwordProblem(newPassword),
            'pw-confirm': newPassword === confirm ? '' : 'Passwords do not match',
        });
        if (!ok) return;
        pwForm.querySelector('[data-error]').innerHTML = '';
        const restore = setBusy(pwForm.querySelector('[type=submit]'));
        try {
            const response = await profileApi.changePassword({ currentPassword, newPassword });
            ctx.applyAuth(response);
            pwForm.reset();
            toast.success('Password changed');
        } catch (err) {
            pwForm.querySelector('[data-error]').innerHTML = inlineAlert('red', esc(err.message));
        } finally {
            restore();
        }
    });
}

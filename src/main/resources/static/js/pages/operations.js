/* Dispatch board / assignments, rescue teams and the rescue team's own status page. */
import { assignmentApi, errorMessage, teamApi } from '../api.js';
import { icon } from '../icons.js';
import {
    AVAILABILITY_LABEL, PHONE_RE, TEAM_TYPES, TEAM_TYPE_LABEL, assignmentBadge, availabilityBadge, button, cardHeader,
    categoryIcon, displayReference, emptyState, errorState, esc, field, formatDateTime, inlineAlert, openModal, options, pageHeader,
    pagination, priorityBadge, rail, reference, setBusy, showErrors, spinner, timeAgo, toast,
} from '../ui.js';

/* ------------------------------------------------------------ Assignments */

export function assignmentsPage(ctx) {
    const team = ctx.user.role === 'RESCUE_TEAM';
    let tab = 'active';
    let page = 0;
    let loaded = false;

    ctx.root.innerHTML = `${pageHeader({
        title: team ? 'My assignments' : 'Dispatch board',
        subtitle: team ? 'Incidents dispatched to your team. Open an assignment to acknowledge, start or resolve it.' : 'Every dispatched team and the state of its response.',
    })}
  <div role="tablist" aria-label="Assignment filter" class="tabs"><button type="button" role="tab" class="tab active" aria-selected="true" data-tab="active">Active</button><button type="button" role="tab" class="tab" aria-selected="false" data-tab="all">All history</button></div>
  <section class="card" data-results>${spinner('Loading assignments')}</section>`;
    const results = ctx.root.querySelector('[data-results]');

    const load = async () => {
        try {
            const data = await assignmentApi.list({ active: tab === 'active', page, size: 15 });
            if (!results.isConnected) return;
            loaded = true;
            if (data.content.length === 0) {
                results.innerHTML = emptyState({
                    iconName: 'radio',
                    title: tab === 'active' ? 'No active assignments' : 'No assignments yet',
                    description: team ? 'You will be notified when an operator dispatches your team.' : '',
                });
                return;
            }
            results.innerHTML = `<ul class="divide">${data.content.map((a) => `<li><a href="/app/incidents/${Number(a.incidentId)}" class="assign-row hover-row">${rail(a.incidentPriority)}${categoryIcon(a.incidentCategory)}
        <div class="min-w-0 flex-1"><div class="row-wrap">${reference(a.incidentReference)}<span class="title truncate">${esc(a.incidentTitle)}</span></div>
          <p class="mt-1 text-xs muted">${team ? '' : `<span class="text-signal">${esc(a.teamName)} · </span>`}${esc(a.incidentAddress)} · dispatched ${esc(timeAgo(a.assignedAt))} by ${esc(a.assignedByName)}</p>
          ${a.releaseReason ? `<p class="mt-1 text-xs text-warn">${esc(a.releaseReason)}</p>` : ''}</div>
        <div class="assign-side">${priorityBadge(a.incidentPriority)}${assignmentBadge(a.status)}<span class="assign-date">${esc(formatDateTime(a.assignedAt))}</span></div></a></li>`).join('')}</ul>${pagination(data.page, data.totalPages, data.totalElements)}`;
        } catch (e) {
            if (results.isConnected) results.innerHTML = errorState(e.message);
        }
    };

    ctx.root.addEventListener('click', (e) => {
        const tabBtn = e.target.closest('[data-tab]');
        if (tabBtn) {
            tab = tabBtn.dataset.tab;
            page = 0;
            ctx.root.querySelectorAll('[data-tab]').forEach((b) => {
                b.classList.toggle('active', b === tabBtn);
                b.setAttribute('aria-selected', String(b === tabBtn));
            });
            if (!loaded) results.innerHTML = spinner('Loading assignments');
            load();
            return;
        }
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) { page = Number(pageBtn.dataset.page); load(); }
        if (e.target.closest('[data-retry]')) load();
    });

    ctx.poll(load, 20000);
    load();
}

/* ------------------------------------------------------------------ Teams */

const FILTERS = ['', 'AVAILABLE', 'DISPATCHED', 'OFF_DUTY', 'OUT_OF_SERVICE'];
const MANUAL_STATES = ['AVAILABLE', 'OFF_DUTY', 'OUT_OF_SERVICE'];

export function teamsPage(ctx) {
    const admin = ctx.user.role === 'ADMIN';
    let filter = '';
    let teams = [];

    ctx.root.innerHTML = `${pageHeader({
        title: 'Rescue teams',
        subtitle: 'Availability is updated automatically when teams are dispatched or complete an incident.',
        actions: admin ? button('New team', { iconName: 'plus', attrs: 'data-new-team' }) : '',
    })}
  <div class="pills" role="group" aria-label="Filter by availability">${FILTERS.map((f) => `<button type="button" class="pill-btn ${f === '' ? 'active' : ''}" aria-pressed="${f === ''}" data-filter="${f}">${esc(f ? AVAILABILITY_LABEL[f] : 'All teams')}</button>`).join('')}</div>
  <div data-results>${spinner('Loading teams')}</div>`;
    const results = ctx.root.querySelector('[data-results]');

    const card = (t) => `<article class="card team-card ${t.active ? '' : 'inactive'}">
    <div class="row" style="justify-content:space-between;align-items:flex-start;gap:12px"><div class="min-w-0"><h2 class="truncate">${esc(t.name)}</h2><p class="text-xs muted">${esc(TEAM_TYPE_LABEL[t.type] ?? t.type)}${t.active ? '' : ' · inactive'}</p></div>${availabilityBadge(t.availability)}</div>
    ${t.description ? `<p class="desc">${esc(t.description)}</p>` : ''}
    <dl class="team-facts">
      <div>${icon('map-pin', 14)} <dt class="sr-only">Base</dt><dd>${esc(t.baseLocation ?? 'No base location')}</dd></div>
      <div>${icon('phone', 14)} <dt class="sr-only">Contact</dt><dd>${esc(t.contactName ?? 'No contact')} ${t.contactPhone ? `· ${esc(t.contactPhone)}` : ''}</dd></div>
      <div>${icon('users', 14)} <dt class="sr-only">Members</dt><dd>${esc(t.memberCount)} active member${t.memberCount === 1 ? '' : 's'}</dd></div>
    </dl>
    ${t.activeAssignment ? `<a href="/app/incidents/${Number(t.activeAssignment.incidentId)}" class="responding"><span class="k">Responding to</span>${reference(t.activeAssignment.incidentReference)} <span style="color:var(--ink-100)">${esc(t.activeAssignment.incidentTitle)}</span></a>` : ''}
    ${admin ? `<div class="team-admin"><select class="select input-xs" aria-label="Set availability of ${esc(t.name)}" data-availability="${Number(t.id)}"${t.availability === 'DISPATCHED' ? ' disabled' : ''}>${t.availability === 'DISPATCHED' ? '<option value="">Dispatched (locked)</option>' : ''}${options(MANUAL_STATES, AVAILABILITY_LABEL, t.availability === 'DISPATCHED' ? '' : t.availability)}</select>${button('Edit', { variant: 'ghost', size: 'sm', iconName: 'pencil', attrs: `data-edit="${Number(t.id)}"` })}</div>` : ''}
  </article>`;

    const load = async () => {
        try {
            teams = await teamApi.list({ availability: filter || undefined });
            if (!results.isConnected) return;
            results.innerHTML = teams.length === 0
                ? `<section class="card">${emptyState({ iconName: 'truck', title: 'No teams match this filter' })}</section>`
                : `<div class="cards-grid">${teams.map(card).join('')}</div>`;
        } catch (e) {
            if (results.isConnected) results.innerHTML = `<section class="card">${errorState(e.message)}</section>`;
        }
    };

    ctx.root.addEventListener('click', (e) => {
        const f = e.target.closest('[data-filter]');
        if (f) {
            filter = f.dataset.filter;
            ctx.root.querySelectorAll('[data-filter]').forEach((b) => {
                b.classList.toggle('active', b === f);
                b.setAttribute('aria-pressed', String(b === f));
            });
            load();
            return;
        }
        if (e.target.closest('[data-new-team]')) teamEditor('new', load);
        const edit = e.target.closest('[data-edit]');
        if (edit) teamEditor(teams.find((t) => t.id === Number(edit.dataset.edit)), load);
        if (e.target.closest('[data-retry]')) load();
    });

    ctx.root.addEventListener('change', async (e) => {
        const sel = e.target.closest('[data-availability]');
        if (!sel || !sel.value) return;
        const t = teams.find((x) => x.id === Number(sel.dataset.availability));
        try {
            await teamApi.setAvailability(t.id, sel.value);
            toast.success(`${t.name} is now ${AVAILABILITY_LABEL[sel.value].toLowerCase()}`);
            load();
        } catch (err) {
            toast.error(errorMessage(err));
            load();
        }
    });

    ctx.poll(() => { if (!document.querySelector('dialog.modal')) load(); }, 20000);
    load();
}

function teamEditor(team, onSaved) {
    const isNew = team === 'new';
    const t = isNew ? { name: '', type: 'GENERAL', description: '', contactName: '', contactPhone: '', baseLocation: '', active: true } : team;
    const dialog = openModal({
        title: isNew ? 'Create rescue team' : 'Edit rescue team',
        body: `<form class="space-y-4" novalidate data-form>
      <div data-error></div>
      ${field({ label: 'Name', id: 't-name', required: true, control: `<input id="t-name" class="input" value="${esc(t.name)}">` })}
      ${field({ label: 'Type', id: 't-type', required: true, control: `<select id="t-type" class="select">${options(TEAM_TYPES, TEAM_TYPE_LABEL, t.type)}</select>` })}
      ${field({ label: 'Description', id: 't-desc', control: `<textarea id="t-desc" rows="2" class="textarea">${esc(t.description ?? '')}</textarea>` })}
      <div class="two-col-sm">
        ${field({ label: 'Contact name', id: 't-cname', control: `<input id="t-cname" class="input" value="${esc(t.contactName ?? '')}">` })}
        ${field({ label: 'Contact phone', id: 't-cphone', control: `<input id="t-cphone" class="input" value="${esc(t.contactPhone ?? '')}">` })}
      </div>
      ${field({ label: 'Base location', id: 't-base', control: `<input id="t-base" class="input" value="${esc(t.baseLocation ?? '')}">` })}
      <label class="checkbox-row"><input type="checkbox" id="t-active"${t.active ? ' checked' : ''}> Team is active</label>
    </form>`,
        footer: button('Cancel', { variant: 'secondary', attrs: 'data-close' }) + button(isNew ? 'Create team' : 'Save changes', { attrs: 'data-save' }),
    });
    const form = dialog.querySelector('[data-form]');
    const save = async () => {
        const v = {
            name: form.querySelector('#t-name').value.trim(),
            type: form.querySelector('#t-type').value,
            description: form.querySelector('#t-desc').value,
            contactName: form.querySelector('#t-cname').value,
            contactPhone: form.querySelector('#t-cphone').value,
            baseLocation: form.querySelector('#t-base').value,
            active: form.querySelector('#t-active').checked,
        };
        const ok = showErrors(form, {
            't-name': v.name.length < 3 ? 'At least 3 characters' : v.name.length > 100 ? 'At most 100 characters' : '',
            't-desc': v.description.length > 500 ? 'At most 500 characters' : '',
            't-cname': v.contactName.length > 100 ? 'At most 100 characters' : '',
            't-cphone': PHONE_RE.test(v.contactPhone) ? '' : 'Enter a valid phone number',
            't-base': v.baseLocation.length > 200 ? 'At most 200 characters' : '',
        });
        if (!ok) return;
        const restore = setBusy(dialog.querySelector('[data-save]'));
        try {
            if (isNew) await teamApi.create(v);
            else await teamApi.update(team.id, v);
            toast.success(isNew ? 'Team created' : 'Team updated');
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

/* ---------------------------------------------------------------- My team */

const AVAILABILITY_OPTIONS = [
    ['AVAILABLE', 'Available', 'Ready to be dispatched', 'shield-check'],
    ['OFF_DUTY', 'Off duty', 'Shift ended or on a break', 'coffee'],
    ['OUT_OF_SERVICE', 'Out of service', 'Vehicle or equipment unavailable', 'wrench'],
];

export function myTeamPage(ctx) {
    let team = null;
    let members = [];
    let history = null;
    let page = 0;
    let saving = null;

    const draw = () => {
        const t = team;
        const dispatched = t.availability === 'DISPATCHED';
        const historyHtml = history === null ? spinner()
            : history.content.length === 0 ? '<p class="empty-line">No assignments yet.</p>'
                : `<div class="table-scroll"><table class="table table-dense" style="min-width:640px"><thead><tr><th>Incident</th><th>Status</th><th>Dispatched</th><th>Completed</th></tr></thead><tbody>${history.content.map((a) => `<tr><td><a href="/app/incidents/${Number(a.incidentId)}" class="link-plain">${reference(a.incidentReference)} <span style="color:var(--ink-100)">${esc(a.incidentTitle)}</span></a></td><td>${assignmentBadge(a.status)}</td><td class="muted">${esc(formatDateTime(a.assignedAt))}</td><td class="muted">${esc(formatDateTime(a.completedAt ?? a.releasedAt))}</td></tr>`).join('')}</tbody></table></div>${pagination(history.page, history.totalPages, history.totalElements)}`;

        ctx.root.innerHTML = `${pageHeader({ eyebrow: availabilityBadge(t.availability), title: esc(t.name), subtitle: `${esc(TEAM_TYPE_LABEL[t.type] ?? t.type)} · ${esc(t.description ?? '')}` })}
    <div class="split-12">
      <section class="card">${cardHeader({ title: 'Availability', subtitle: 'Operators can only dispatch available teams', iconName: 'power-off' })}<div class="card-pad space-y-3">
        ${dispatched ? inlineAlert('amber', `Your team is dispatched${t.activeAssignment ? ` to <a href="/app/incidents/${Number(t.activeAssignment.incidentId)}">${esc(displayReference(t.activeAssignment.incidentReference))}</a>` : ''}. Availability can be changed once the assignment is resolved or released.`) : ''}
        <div class="avail-grid" role="radiogroup" aria-label="Team availability">${AVAILABILITY_OPTIONS.map(([value, label, text, iconName]) => {
            const selected = t.availability === value;
            return `<button type="button" role="radio" aria-checked="${selected}" class="avail-option ${selected ? 'selected' : ''}" data-set="${value}"${dispatched || selected || saving !== null ? ' disabled' : ''}>${icon(iconName, 20)}<span class="t">${esc(label)}</span><span class="s">${saving === value ? 'Saving…' : esc(text)}</span></button>`;
        }).join('')}</div>
      </div></section>
      <section class="card">${cardHeader({ title: 'Team details', iconName: 'users' })}<div class="card-pad team-details">
        <p class="row">${icon('map-pin', 16)} ${esc(t.baseLocation ?? 'No base location')}</p>
        <p class="row">${icon('phone', 16)} ${esc(t.contactName ?? '—')} ${t.contactPhone ? `· ${esc(t.contactPhone)}` : ''}</p>
        <h3>Members</h3>
        <ul>${members.map((m) => `<li class="member"><span style="color:var(--ink-100)">${esc(m.fullName)}</span><span class="truncate text-xs muted">${esc(m.email)}</span></li>`).join('')}</ul>
      </div></section>
    </div>
    <section class="card mt-6">${cardHeader({ title: 'Assignment history', iconName: 'shield-check' })}${historyHtml}</section>`;
    };

    const loadHistory = async () => {
        history = await teamApi.history(team.id, page, 10).catch(() => ({ content: [], page: 0, totalPages: 0, totalElements: 0 }));
        if (ctx.root.isConnected) draw();
    };

    const load = async (first = false) => {
        try {
            team = await teamApi.mine();
            if (!ctx.root.isConnected) return;
            if (first) {
                members = await teamApi.members(team.id).catch(() => []);
                draw();
                loadHistory();
            } else {
                draw();
            }
        } catch (e) {
            if (!team && ctx.root.isConnected) ctx.root.innerHTML = errorState(e.message ?? 'Team not found');
        }
    };

    ctx.root.addEventListener('click', async (e) => {
        if (e.target.closest('[data-retry]')) { load(true); return; }
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) { page = Number(pageBtn.dataset.page); loadHistory(); return; }
        const set = e.target.closest('[data-set]');
        if (!set) return;
        saving = set.dataset.set;
        draw();
        try {
            team = await teamApi.setAvailability(team.id, saving);
            toast.success(`Team status: ${AVAILABILITY_LABEL[saving]}`);
        } catch (err) {
            toast.error(errorMessage(err));
        } finally {
            saving = null;
            if (ctx.root.isConnected) draw();
        }
    });

    ctx.root.innerHTML = spinner('Loading team');
    ctx.poll(() => load(false), 20000);
    load(true);
}

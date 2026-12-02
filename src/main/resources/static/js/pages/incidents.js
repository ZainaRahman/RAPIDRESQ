/* Incidents: report an emergency, the incident queue and the incident detail page with its action dialogs. */
import { assignmentApi, errorMessage, incidentApi, teamApi } from '../api.js';
import { icon } from '../icons.js';
import {
    CATEGORIES, CATEGORY_ICON, CATEGORY_LABEL, PRIORITIES, RECOMMENDED_TEAM_TYPES, ROLE_LABEL, SEVERITIES, STATUSES,
    STATUS_LABEL, TEAM_TYPE_LABEL, URGENCIES, assignmentBadge, availabilityBadge, button, buttonClasses, cardHeader,
    categoryIcon, errorState, esc, field, formatDateTime, humanize, incidentList, inlineAlert, linkButton,
    openModal, options, pageHeader, pagination, priorityBadge, rail, reference, safetyNotice, setBusy, showErrors,
    spinner, statusBadge, statusTimeline, timeAgo, toast,
} from '../ui.js';

/* ------------------------------------------------------------ Report page */

const SEVERITY_HELP = { LOW: 'Minor, no injuries', MODERATE: 'Injuries or damage, stable', HIGH: 'Serious injuries or major damage', CRITICAL: 'Life-threatening' };
const URGENCY_HELP = { LOW: 'Can wait hours', MEDIUM: 'Within the hour', HIGH: 'Within minutes', IMMEDIATE: 'Right now' };

function choiceGroup(name, legend, values, help) {
    return `<fieldset><legend class="legend">${esc(legend)} <span class="req">*</span></legend><div class="grid-2c">${values.map((v) => `<label class="choice choice-small" data-choice="${name}"><input type="radio" name="${name}" value="${v}" class="sr-only"><span class="choice-title">${esc(humanize(v))}</span><span class="choice-text">${esc(help[v])}</span></label>`).join('')}</div><p class="group-error" data-group-error="${name}" role="alert" hidden></p></fieldset>`;
}

function optionalNumber(value, min, max, label) {
    const v = value.trim();
    if (v === '') return '';
    const n = Number(v);
    return Number.isNaN(n) || n < min || n > max ? `${label} must be between ${min} and ${max}` : '';
}

const toNumberOrNull = (value) => (value.trim() === '' ? null : Number(value));

export function reportIncidentPage(ctx) {
    const citizen = ctx.user.role === 'CITIZEN';
    ctx.root.innerHTML = `${pageHeader({
        title: citizen ? 'Report an emergency' : 'Log an incident',
        subtitle: 'Provide as much detail as you can. Priority is calculated automatically and reviewed by an operator.',
    })}
  <div class="split-report">
    <section class="card card-pad report-card">
      <form novalidate class="space-y-6" data-form>
        <div data-error></div>
        <fieldset><legend class="legend">Category <span class="req">*</span></legend>
          <div class="grid-cats">${CATEGORIES.map((c) => `<label class="choice choice-category" data-choice="category"><input type="radio" name="category" value="${c}" class="sr-only">${icon(CATEGORY_ICON[c], 24, 'choice-icon')}${esc(CATEGORY_LABEL[c])}</label>`).join('')}</div>
          <p class="group-error" data-group-error="category" role="alert" hidden></p></fieldset>
        ${field({ label: 'Short title', id: 'title', required: true, control: '<input id="title" name="title" class="input" placeholder="e.g. Smoke from third-floor window">' })}
        ${field({ label: 'What is happening?', id: 'description', required: true, control: '<textarea id="description" name="description" rows="4" class="textarea" placeholder="Describe what you see, any injuries, hazards and access details."></textarea>' })}
        <div class="two-col-sm">${choiceGroup('severity', 'Severity', SEVERITIES, SEVERITY_HELP)}${choiceGroup('urgency', 'Urgency', URGENCIES, URGENCY_HELP)}</div>
        ${field({ label: 'Location / address', id: 'address', required: true, control: '<input id="address" name="address" class="input" placeholder="Street, landmark, building, floor">' })}
        <div class="coords">
          ${field({ label: 'Latitude', id: 'latitude', hint: 'Optional', control: '<input id="latitude" name="latitude" inputmode="decimal" class="input">' })}
          ${field({ label: 'Longitude', id: 'longitude', hint: 'Optional', control: '<input id="longitude" name="longitude" inputmode="decimal" class="input">' })}
          ${button('Use my location', { variant: 'secondary', iconName: 'crosshair', attrs: 'data-locate' })}
        </div>
        <div class="people">${field({ label: 'People affected', id: 'peopleAffected', hint: 'Leave empty if unknown', control: '<input id="peopleAffected" name="peopleAffected" inputmode="numeric" class="input">' })}</div>
        <div class="report-foot">${safetyNotice()}${button('Submit report', { type: 'submit', variant: 'danger', size: 'lg', iconName: 'send' })}</div>
      </form>
    </section>
    <aside class="space-y-4">
      <section class="card card-pad"><h2 class="card-title">What happens next</h2>
        <ol class="aside-steps">
          <li><span class="n">1.</span> Your report receives a reference number and a priority score.</li>
          <li><span class="n">2.</span> An operator verifies it, usually by calling you back.</li>
          <li><span class="n">3.</span> The nearest suitable rescue team is dispatched.</li>
          <li><span class="n">4.</span> You receive a notification at every step.</li>
        </ol></section>
      <section class="card card-pad warn-card"><h2 class="card-title">Life in danger?</h2><p class="mt-2 text-sm" style="color:var(--ink-300)">This is a demonstration system. Always call your local emergency number first when lives are at risk.</p></section>
    </aside>
  </div>`;

    const form = ctx.root.querySelector('[data-form]');
    form.addEventListener('change', (e) => {
        const group = e.target.name;
        if (!['category', 'severity', 'urgency'].includes(group)) return;
        form.querySelectorAll(`[data-choice="${group}"]`).forEach((l) => l.classList.toggle('selected', l.querySelector('input').checked));
    });

    form.querySelector('[data-locate]').addEventListener('click', (e) => {
        if (!navigator.geolocation) {
            toast.error('Location is not available in this browser.');
            return;
        }
        const restore = setBusy(e.currentTarget);
        navigator.geolocation.getCurrentPosition((pos) => {
            form.latitude.value = pos.coords.latitude.toFixed(6);
            form.longitude.value = pos.coords.longitude.toFixed(6);
            restore();
        }, () => {
            toast.error('Could not read your location. Enter the address manually.');
            restore();
        }, { timeout: 10000 });
    });

    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        const v = Object.fromEntries(new FormData(form).entries());
        const title = (v.title ?? '').trim();
        const description = (v.description ?? '').trim();
        const address = (v.address ?? '').trim();
        const ok = showErrors(form, {
            category: v.category ? '' : 'Choose a category',
            title: title.length < 5 ? 'At least 5 characters' : title.length > 120 ? 'At most 120 characters' : '',
            description: description.length < 10 ? 'Describe the situation (at least 10 characters)' : description.length > 4000 ? 'At most 4000 characters' : '',
            severity: v.severity ? '' : 'Choose a severity',
            urgency: v.urgency ? '' : 'Choose an urgency',
            address: address.length < 5 ? 'Enter the location (at least 5 characters)' : address.length > 255 ? 'At most 255 characters' : '',
            latitude: optionalNumber(v.latitude ?? '', -90, 90, 'Latitude'),
            longitude: optionalNumber(v.longitude ?? '', -180, 180, 'Longitude'),
            peopleAffected: optionalNumber(v.peopleAffected ?? '', 0, 100000, 'People affected'),
        });
        if (!ok) return;
        form.querySelector('[data-error]').innerHTML = '';
        const restore = setBusy(form.querySelector('[type=submit]'));
        try {
            const created = await incidentApi.create({
                category: v.category,
                title,
                description,
                address,
                latitude: toNumberOrNull(v.latitude ?? ''),
                longitude: toNumberOrNull(v.longitude ?? ''),
                severity: v.severity,
                urgency: v.urgency,
                peopleAffected: toNumberOrNull(v.peopleAffected ?? ''),
            });
            toast.success(`Report ${created.reference} submitted — priority ${created.priority}.`);
            ctx.navigate(`/app/incidents/${Number(created.id)}`);
        } catch (err) {
            restore();
            showErrors(form, Object.fromEntries((err.fieldErrors ?? []).map((f) => [f.field, f.message])));
            form.querySelector('[data-error]').innerHTML = inlineAlert('red', esc(err.message));
        }
    });
}

/* ---------------------------------------------------------- Incident list */

const SORTS = [
    ['createdAt,desc', 'Newest first'],
    ['createdAt,asc', 'Oldest first'],
    ['priorityScore,desc', 'Highest priority'],
    ['updatedAt,desc', 'Recently updated'],
];

/** Filters live in the URL, so views are shareable and survive reloads. Filtering runs in the database. */
export function incidentListPage(ctx) {
    const role = ctx.user.role;
    const staff = role === 'OPERATOR' || role === 'ADMIN';
    const params = new URLSearchParams(ctx.search);
    const get = (k, d = '') => params.get(k) ?? d;
    const title = role === 'CITIZEN' ? 'My reports' : role === 'RESCUE_TEAM' ? 'Team incidents' : 'Incident queue';

    ctx.root.innerHTML = `${pageHeader({
        title,
        subtitle: role === 'CITIZEN' ? 'Every emergency you have reported, with its current status.' : 'Search, filter and open incidents. Results refresh automatically.',
        actions: role !== 'RESCUE_TEAM' ? linkButton('/app/report', role === 'CITIZEN' ? 'Report emergency' : 'Log incident', 'danger', 'md', 'siren') : '',
    })}
  <section class="card card-pad-sm mb-4">
    <div class="filter-grid">
      <div class="with-icon">${icon('search', 16)}<input class="input" data-q aria-label="Search incidents" placeholder="Search title, address or RR-000123" value="${esc(get('q'))}"></div>
      <select class="select" data-filter="status" aria-label="Filter by status"><option value="">All statuses</option>${options(STATUSES, STATUS_LABEL, get('status'))}</select>
      <select class="select" data-filter="category" aria-label="Filter by category"><option value="">All categories</option>${options(CATEGORIES, CATEGORY_LABEL, get('category'))}</select>
      <select class="select" data-filter="priority" aria-label="Filter by priority"><option value="">All priorities</option>${options(PRIORITIES, null, get('priority'))}</select>
      <select class="select" data-filter="sort" aria-label="Sort order">${SORTS.map(([v, l]) => `<option value="${v}"${get('sort', 'createdAt,desc') === v ? ' selected' : ''}>${l}</option>`).join('')}</select>
    </div>
    <div class="filter-row">
      <label class="label-inline">From<input type="date" class="input w-40" data-filter="from" value="${esc(get('from'))}"></label>
      <label class="label-inline">To<input type="date" class="input w-40" data-filter="to" value="${esc(get('to'))}"></label>
      ${staff ? `<label class="label-inline">Assigned team<select class="select w-52" data-filter="team"><option value="">Any team</option></select></label>` : ''}
      <span data-clear></span>
      <span class="filter-note">${icon('filter', 14)} Filtering and pagination are performed by the server</span>
    </div>
  </section>
  <section class="card" data-results>${spinner('Loading incidents')}</section>`;

    const results = ctx.root.querySelector('[data-results]');
    const qInput = ctx.root.querySelector('[data-q]');
    let loaded = false;

    if (staff) {
        teamApi.list().then((teams) => {
            const sel = ctx.root.querySelector('[data-filter="team"]');
            if (sel) sel.insertAdjacentHTML('beforeend', teams.map((t) => `<option value="${Number(t.id)}"${String(t.id) === get('team') ? ' selected' : ''}>${esc(t.name)}</option>`).join(''));
        }).catch(() => undefined);
    }

    const hasFilters = () => ['q', 'status', 'category', 'priority', 'team', 'from', 'to'].some((k) => params.get(k));

    const renderClear = () => {
        ctx.root.querySelector('[data-clear]').innerHTML = hasFilters() ? button('Clear filters', { variant: 'ghost', size: 'sm', iconName: 'x', attrs: 'data-clear-filters' }) : '';
    };

    const load = async () => {
        const from = get('from');
        const to = get('to');
        try {
            const data = await incidentApi.search({
                q: get('q') || undefined,
                status: get('status') ? [get('status')] : undefined,
                category: get('category') ? [get('category')] : undefined,
                priority: get('priority') ? [get('priority')] : undefined,
                teamId: get('team') ? Number(get('team')) : undefined,
                from: from ? new Date(`${from}T00:00:00`).toISOString() : undefined,
                to: to ? new Date(`${to}T23:59:59`).toISOString() : undefined,
                sort: get('sort', 'createdAt,desc'),
                page: Number(get('page', '0')),
                size: 15,
            });
            if (!results.isConnected) return;
            const filtered = hasFilters();
            results.innerHTML = incidentList(data.content, {
                showReporter: staff,
                emptyTitle: filtered ? 'No incidents match these filters' : 'No incidents yet',
                emptyDescription: filtered ? 'Try widening the search or clearing filters.' : 'New reports will appear here.',
            }) + pagination(data.page, data.totalPages, data.totalElements);
            loaded = true;
        } catch (e) {
            if (results.isConnected) results.innerHTML = errorState(e.message);
        }
    };

    const update = (changes) => {
        Object.entries(changes).forEach(([k, v]) => (v ? params.set(k, v) : params.delete(k)));
        if (!('page' in changes)) params.delete('page');
        ctx.replaceQuery(params);
        renderClear();
        if (!loaded) results.innerHTML = spinner('Loading incidents');
        load();
    };

    ctx.root.addEventListener('change', (e) => {
        const key = e.target.dataset.filter;
        if (key) update({ [key]: e.target.value });
    });

    let debounce;
    qInput.addEventListener('input', () => {
        clearTimeout(debounce);
        debounce = setTimeout(() => { if (qInput.value !== get('q')) update({ q: qInput.value }); }, 350);
    });
    ctx.onCleanup(() => clearTimeout(debounce));

    ctx.root.addEventListener('click', (e) => {
        if (e.target.closest('[data-clear-filters]')) {
            const sort = get('sort', 'createdAt,desc');
            [...params.keys()].forEach((k) => params.delete(k));
            params.set('sort', sort);
            ctx.root.querySelectorAll('[data-filter]').forEach((el) => { if (el.dataset.filter !== 'sort') el.value = ''; });
            qInput.value = '';
            ctx.replaceQuery(params);
            renderClear();
            load();
            return;
        }
        const pageBtn = e.target.closest('[data-page]');
        if (pageBtn) update({ page: pageBtn.dataset.page });
        if (e.target.closest('[data-retry]')) load();
    });

    renderClear();
    ctx.poll(load, 30000);
    load();
}

/* -------------------------------------------------------- Incident detail */

function detail(label, iconName, inner) {
    return `<div class="detail"><dt><span aria-hidden="true">${icon(iconName, 14)}</span>${esc(label)}</dt><dd>${inner}</dd></div>`;
}

export function incidentDetailPage(ctx) {
    const id = Number(ctx.params[0]);
    let data = null;
    let noteDraft = '';

    const fail = (error) => {
        const msg = error.status === 403 ? 'You do not have access to this incident.'
            : error.status === 404 ? 'This incident does not exist.' : error.message;
        ctx.root.innerHTML = `<section class="card">${errorState(msg, error.status >= 500 || error.status === 0)}<div style="padding-bottom:32px;text-align:center"><a href="/app/incidents" class="${buttonClasses('secondary', 'sm')}">Back to incidents</a></div></section>`;
    };

    const load = async () => {
        try {
            const fresh = await incidentApi.get(id);
            if (!ctx.root.isConnected) return;
            data = fresh;
            draw();
        } catch (e) {
            if (!data && ctx.root.isConnected) fail(e);
        }
    };

    /** Runs an action, shows feedback and refreshes the incident from the server. */
    const run = async (btn, action, success) => {
        const restore = setBusy(btn);
        try {
            const result = await action();
            toast.success(success);
            document.querySelectorAll('dialog.modal').forEach((d) => d.closeModal());
            if (result && typeof result === 'object' && 'allowedActions' in result) {
                data = result;
                draw();
            } else {
                await load();
            }
            return true;
        } catch (e) {
            restore();
            toast.error(errorMessage(e));
            load();
            return false;
        }
    };

    function draw() {
        const can = (a) => data.allowedActions.includes(a);
        const active = data.activeAssignment;
        const hasActions = data.allowedActions.some((a) => a !== 'ADD_NOTE');
        const actions = [
            can('VERIFY') && button('Verify', { iconName: 'shield-check', attrs: 'data-act="verify"' }),
            can('ASSIGN') && button('Assign team', { variant: 'danger', iconName: 'radio', attrs: 'data-act="assign"' }),
            can('REASSIGN') && button('Reassign', { variant: 'secondary', iconName: 'radio', attrs: 'data-act="reassign"' }),
            can('ACKNOWLEDGE') && active && button('Acknowledge assignment', { iconName: 'hand', attrs: 'data-act="ack"' }),
            can('START') && active && button('Start response', { variant: 'danger', iconName: 'play', attrs: 'data-act="start"' }),
            can('RESOLVE') && button('Resolve incident', { variant: 'success', iconName: 'check-circle-2', attrs: 'data-act="resolve"' }),
            can('REJECT') && button('Reject', { variant: 'ghost', iconName: 'x-circle', attrs: 'data-act="reject"' }),
            can('CANCEL') && button('Cancel report', { variant: 'ghost', iconName: 'ban', attrs: 'data-act="cancel"' }),
        ].filter(Boolean).join('');

        const coords = data.latitude != null && data.longitude != null
            ? `<a href="https://www.openstreetmap.org/?mlat=${Number(data.latitude)}&mlon=${Number(data.longitude)}#map=17/${Number(data.latitude)}/${Number(data.longitude)}" target="_blank" rel="noreferrer noopener">${Number(data.latitude).toFixed(5)}, ${Number(data.longitude).toFixed(5)} ${icon('external-link', 12)}<span class="sr-only">(opens map in new tab)</span></a>` : '';

        const notes = data.notes;
        const notesCard = notes === null ? '' : `<section class="card">${cardHeader({ title: 'Operational notes', subtitle: 'Visible to operators and the assigned team only', iconName: 'sticky-note' })}
      <ul class="divide">${notes.length === 0 ? '<li class="empty-line-left">No notes yet.</li>' : notes.map((n) => `<li class="note-item"><div class="note-meta"><span class="who">${esc(n.authorName)}</span><span>${esc(ROLE_LABEL[n.authorRole] ?? humanize(n.authorRole))}</span><span class="tag">${esc(humanize(n.type))}</span><time datetime="${esc(n.createdAt)}">${esc(timeAgo(n.createdAt))}</time></div><p>${esc(n.content)}</p></li>`).join('')}</ul>
      ${can('ADD_NOTE') ? `<div class="note-form"><label for="note" class="sr-only">New note</label><textarea id="note" rows="2" maxlength="2000" class="textarea" placeholder="Add an operational note or progress update…">${esc(noteDraft)}</textarea><div class="note-actions">${button('Add note', { variant: 'secondary', size: 'sm', iconName: 'message-square-plus', attrs: 'data-add-note', disabled: noteDraft.trim().length < 2 })}</div></div>` : ''}</section>`;

        const dispatch = data.assignments === null ? '' : `<section class="card">${cardHeader({ title: 'Dispatch history', iconName: 'radio' })}${data.assignments.length === 0 ? '<p class="empty-line-left">No team has been dispatched yet.</p>' : `<ul class="divide">${data.assignments.map((a) => `<li class="dispatch-item"><div class="row-wrap"><span class="team">${esc(a.teamName)}</span>${assignmentBadge(a.status)}</div><p class="meta">Dispatched ${esc(formatDateTime(a.assignedAt))} by ${esc(a.assignedByName)}${a.acknowledgedAt ? ` · acknowledged ${esc(timeAgo(a.acknowledgedAt))}` : ''}${a.startedAt ? ` · on scene ${esc(timeAgo(a.startedAt))}` : ''}${a.completedAt ? ` · completed ${esc(timeAgo(a.completedAt))}` : ''}</p>${a.dispatchNote ? `<p class="note">Note: ${esc(a.dispatchNote)}</p>` : ''}${a.releaseReason ? `<p class="warn">${esc(a.releaseReason)}</p>` : ''}</li>`).join('')}</ul>`}</section>`;

        const pa = data.priorityAssessment;
        const priorityCard = !pa ? '' : `<section class="card">${cardHeader({ title: 'Priority breakdown', subtitle: `Calculated by ${esc(pa.strategy)}`, iconName: 'gauge' })}<div class="card-pad">
      <div class="row" style="justify-content:space-between;align-items:flex-end;margin-bottom:16px"><div><p class="score">${esc(pa.score)}<span>/100</span></p><p class="text-xs muted">Calculated level: ${esc(humanize(pa.level))}</p></div>${priorityBadge(data.priority)}</div>
      <div class="meter" aria-hidden="true"><div class="rail-${esc(pa.level)}" style="width:${Math.max(0, Math.min(100, Number(pa.score)))}%"></div></div>
      <table class="table"><caption class="sr-only">Priority score factors</caption><tbody>${pa.factors.map((f) => `<tr class="factor"><td><span class="name">${esc(f.factor)}</span><span class="why">${esc(f.explanation)}</span></td><td class="pts">+${esc(f.points)}</td></tr>`).join('')}</tbody></table></div></section>`;

        ctx.root.innerHTML = `${pageHeader({
            eyebrow: `<div class="row-wrap">${reference(data.reference)}${statusBadge(data.status)}${priorityBadge(data.priority, data.priorityScore)}</div>`,
            title: esc(data.title),
            subtitle: `${esc(CATEGORY_LABEL[data.category] ?? humanize(data.category))} · reported ${esc(timeAgo(data.createdAt))} · last update ${esc(timeAgo(data.updatedAt))}`,
            actions: button('Refresh', { variant: 'ghost', size: 'sm', iconName: 'refresh-ccw', attrs: 'data-refresh' }),
        })}
    ${hasActions ? `<section class="card actions-bar">${rail(data.priority, true)}<div class="inner"><span class="actions-label">Actions</span>${actions}</div></section>` : ''}
    <div class="split-15">
      <div class="space-y-6">
        <section class="card">${cardHeader({ title: 'Incident details', iconName: 'clipboard-check' })}<div class="card-pad space-y-5">
          <div class="desc-row">${categoryIcon(data.category, 'md')}<p>${esc(data.description)}</p></div>
          <dl class="detail-grid">
            ${detail('Location', 'map-pin', `${esc(data.address)}${coords}`)}
            ${detail('People affected', 'users', esc(data.peopleAffected ?? 'Unknown'))}
            ${detail('Severity / urgency', 'gauge', `${esc(humanize(data.severity))} severity · ${esc(humanize(data.urgency))} urgency`)}
            ${detail('Assigned team', 'radio', esc(data.assignedTeamName ?? 'Not yet assigned'))}
            ${data.reporter ? detail('Reporter', 'phone', `${esc(data.reporter.fullName)}<span class="sub">${esc(data.reporter.phone ?? 'No phone')} · ${esc(data.reporter.email)}</span>`) : ''}
            ${detail('Reported', 'clock', esc(formatDateTime(data.createdAt)))}
          </dl>
          ${data.statusReason && (data.status === 'REJECTED' || data.status === 'CANCELLED') ? inlineAlert('amber', `<strong>${esc(humanize(data.status))}:</strong> ${esc(data.statusReason)}`) : ''}
          ${data.resolutionNotes ? inlineAlert('green', `<strong>Resolution:</strong> ${esc(data.resolutionNotes)}`) : ''}
        </div></section>
        ${notesCard}
        ${dispatch}
      </div>
      <div class="space-y-6">
        <section class="card">${cardHeader({ title: 'Status timeline', subtitle: 'Append-only lifecycle history', iconName: 'clock' })}<div class="card-pad">${statusTimeline(data.statusHistory)}</div></section>
        ${priorityCard}
      </div>
    </div>`;
    }

    ctx.root.addEventListener('input', (e) => {
        if (e.target.id !== 'note') return;
        noteDraft = e.target.value;
        const btn = ctx.root.querySelector('[data-add-note]');
        if (btn) btn.disabled = noteDraft.trim().length < 2;
    });

    ctx.root.addEventListener('click', async (e) => {
        if (e.target.closest('[data-retry]')) { load(); return; }
        if (e.target.closest('[data-refresh]')) { load(); return; }
        const addNote = e.target.closest('[data-add-note]');
        if (addNote) {
            if (noteDraft.trim().length < 2) return;
            const restore = setBusy(addNote);
            try {
                await incidentApi.addNote(id, noteDraft.trim());
                noteDraft = '';
                toast.success('Note added');
                await load();
            } catch (err) {
                restore();
                toast.error(errorMessage(err));
            }
            return;
        }
        const btn = e.target.closest('[data-act]');
        if (!btn || !data) return;
        const active = data.activeAssignment;
        switch (btn.dataset.act) {
            case 'verify':
                run(btn, () => incidentApi.changeStatus(id, 'VERIFIED', 'Verified by operator'), 'Incident verified');
                break;
            case 'ack':
                run(btn, () => assignmentApi.acknowledge(active.id), 'Assignment acknowledged');
                break;
            case 'start':
                run(btn, () => assignmentApi.start(active.id), 'Response started — incident is in progress');
                break;
            case 'reject':
                reasonDialog({
                    title: 'Reject report',
                    description: 'Rejected reports are closed permanently. The reporter will see this reason.',
                    confirmLabel: 'Reject report',
                    onConfirm: (reason, b) => run(b, () => incidentApi.changeStatus(id, 'REJECTED', reason), 'Report rejected'),
                });
                break;
            case 'cancel':
                reasonDialog({
                    title: 'Cancel report',
                    description: 'Cancelling closes the incident and releases any dispatched team.',
                    confirmLabel: 'Cancel report',
                    onConfirm: (reason, b) => run(b, () => incidentApi.changeStatus(id, 'CANCELLED', reason), 'Report cancelled'),
                });
                break;
            case 'assign':
            case 'reassign': {
                const reassign = btn.dataset.act === 'reassign';
                assignTeamDialog(data, reassign, (teamId, note, reason, b) => run(
                    b,
                    () => assignmentApi.assign({ incidentId: id, teamId, note: note || undefined, reassignReason: reason || undefined }),
                    reassign ? 'Incident reassigned' : 'Team dispatched',
                ));
                break;
            }
            case 'resolve':
                resolveDialog((notes, b) => (active
                    ? run(b, () => assignmentApi.resolve(active.id, notes), 'Incident resolved — team is available again')
                    : Promise.resolve(false)));
                break;
            default:
        }
    });

    ctx.root.innerHTML = spinner('Loading incident');
    ctx.poll(() => { if (!document.querySelector('dialog.modal')) load(); }, 20000);
    load();
}

/* ---------------------------------------------------------------- Dialogs */

function reasonDialog({ title, description, confirmLabel, onConfirm }) {
    const dialog = openModal({
        title,
        description,
        tone: 'danger',
        body: field({ label: 'Reason', id: 'reason', required: true, hint: 'At least 5 characters. This is recorded in the audit history.', control: '<textarea id="reason" rows="3" maxlength="500" class="textarea"></textarea>' }),
        footer: button('Keep open', { variant: 'secondary', attrs: 'data-close' }) + button(esc(confirmLabel), { variant: 'danger', attrs: 'data-confirm', disabled: true }),
    });
    const reason = dialog.querySelector('#reason');
    const confirm = dialog.querySelector('[data-confirm]');
    reason.addEventListener('input', () => { confirm.disabled = reason.value.trim().length < 5; });
    confirm.addEventListener('click', () => onConfirm(reason.value.trim(), confirm));
}

function resolveDialog(onConfirm) {
    const dialog = openModal({
        title: 'Resolve incident',
        description: 'Summarise the outcome. The incident will close and your team becomes available.',
        body: field({ label: 'Resolution notes', id: 'resolution', required: true, hint: 'At least 10 characters; visible to the reporter.', control: '<textarea id="resolution" rows="4" maxlength="4000" class="textarea"></textarea>' }),
        footer: button('Cancel', { variant: 'secondary', attrs: 'data-close' }) + button('Mark resolved', { variant: 'success', attrs: 'data-confirm', disabled: true }),
    });
    const notes = dialog.querySelector('#resolution');
    const confirm = dialog.querySelector('[data-confirm]');
    notes.addEventListener('input', () => { confirm.disabled = notes.value.trim().length < 10; });
    confirm.addEventListener('click', () => onConfirm(notes.value.trim(), confirm));
}

function assignTeamDialog(incident, reassign, onConfirm) {
    const dialog = openModal({
        title: reassign ? 'Reassign incident' : 'Dispatch a rescue team',
        description: `${incident.reference} · ${incident.title}`,
        body: `<div data-teams>${spinner('Loading teams')}</div>`,
        footer: button('Cancel', { variant: 'secondary', attrs: 'data-close' }) + button(reassign ? 'Reassign' : 'Dispatch team', { variant: 'danger', attrs: 'data-confirm', disabled: true }),
    });
    const confirm = dialog.querySelector('[data-confirm]');
    const holder = dialog.querySelector('[data-teams]');
    let teamId = null;

    const validate = () => {
        const reason = dialog.querySelector('#reassignReason')?.value.trim() ?? '';
        confirm.disabled = teamId === null || (reassign && reason.length < 5);
    };

    teamApi.list({ active: true }).then((teams) => {
        const recommended = RECOMMENDED_TEAM_TYPES[incident.category] ?? [];
        const rank = (t) => (t.availability === 'AVAILABLE' ? 0 : 10) + (recommended.includes(t.type) ? 0 : 1);
        const sorted = teams.filter((t) => t.id !== incident.assignedTeamId || !reassign)
            .sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name));
        holder.innerHTML = `<div class="space-y-4"><fieldset><legend class="legend">Team</legend>
      <ul class="team-list" role="radiogroup">${sorted.map((t) => {
            const available = t.availability === 'AVAILABLE';
            const suggested = recommended.includes(t.type) && available;
            return `<li><label class="team-pick ${available ? '' : 'disabled'}" data-team="${Number(t.id)}"><input type="radio" name="team" value="${Number(t.id)}"${available ? '' : ' disabled'}>
          <span class="min-w-0 flex-1"><span class="n">${esc(t.name)}${suggested ? `<span class="suggested">${icon('star', 12)} Suggested</span>` : ''}</span><span class="s">${esc(TEAM_TYPE_LABEL[t.type] ?? humanize(t.type))} · ${esc(t.baseLocation ?? 'No base')} · ${esc(t.memberCount)} member${t.memberCount === 1 ? '' : 's'}</span></span>${availabilityBadge(t.availability)}</label></li>`;
        }).join('')}</ul>
      ${sorted.length === 0 ? '<p class="text-sm muted">No active teams exist yet.</p>' : ''}
      <p class="mt-2 text-xs faint">Only available teams can be dispatched; the server rejects busy or off-duty teams.</p></fieldset>
      ${reassign ? field({ label: 'Reason for reassignment', id: 'reassignReason', required: true, hint: 'Recorded in the history and audit log.', control: '<textarea id="reassignReason" rows="2" maxlength="500" class="textarea"></textarea>' }) : ''}
      ${field({ label: 'Dispatch note', id: 'dispatchNote', hint: 'Optional briefing for the team', control: '<textarea id="dispatchNote" rows="2" maxlength="500" class="textarea"></textarea>' })}</div>`;
        holder.addEventListener('change', (e) => {
            if (e.target.name !== 'team') return;
            teamId = Number(e.target.value);
            holder.querySelectorAll('[data-team]').forEach((l) => l.classList.toggle('selected', Number(l.dataset.team) === teamId));
            validate();
        });
        holder.addEventListener('input', validate);
    }).catch((e) => {
        holder.innerHTML = inlineAlert('red', esc(e.message));
    });

    confirm.addEventListener('click', () => {
        if (teamId === null) return;
        onConfirm(teamId, dialog.querySelector('#dispatchNote')?.value ?? '', dialog.querySelector('#reassignReason')?.value ?? '', confirm);
    });
}

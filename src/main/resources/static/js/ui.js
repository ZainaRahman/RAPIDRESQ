/*
 * Shared view helpers. Every helper returns an HTML string; all server data passes through esc().
 */
import { icon } from './icons.js';

/* ------------------------------------------------------------- Formatting */

export function esc(value) {
    return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
}

export function cn(...classes) {
    return classes.filter(Boolean).join(' ');
}

export function humanize(value) {
    if (!value) return '';
    const lower = String(value).replace(/_/g, ' ').toLowerCase();
    return lower.charAt(0).toUpperCase() + lower.slice(1);
}

export const CATEGORY_LABEL = {
    FIRE: 'Fire',
    ROAD_ACCIDENT: 'Road accident',
    MEDICAL_EMERGENCY: 'Medical emergency',
    NATURAL_DISASTER: 'Natural disaster',
    OTHER: 'Other emergency',
};

export const STATUS_LABEL = {
    REPORTED: 'Reported',
    VERIFIED: 'Verified',
    ASSIGNED: 'Team assigned',
    IN_PROGRESS: 'In progress',
    RESOLVED: 'Resolved',
    REJECTED: 'Rejected',
    CANCELLED: 'Cancelled',
};

export const ROLE_LABEL = {
    CITIZEN: 'Citizen',
    OPERATOR: 'Operator',
    RESCUE_TEAM: 'Rescue team',
    ADMIN: 'Administrator',
};

export const TEAM_TYPE_LABEL = {
    FIRE_RESCUE: 'Fire & rescue',
    MEDICAL: 'Medical',
    SEARCH_AND_RESCUE: 'Search & rescue',
    ROAD_RESPONSE: 'Road response',
    DISASTER_RESPONSE: 'Disaster response',
    GENERAL: 'General',
};

export const AVAILABILITY_LABEL = {
    AVAILABLE: 'Available',
    DISPATCHED: 'Dispatched',
    OFF_DUTY: 'Off duty',
    OUT_OF_SERVICE: 'Out of service',
};

export const ASSIGNMENT_LABEL = {
    PENDING: 'Awaiting acknowledgement',
    ACKNOWLEDGED: 'Acknowledged',
    IN_PROGRESS: 'On scene',
    COMPLETED: 'Completed',
    RELEASED: 'Released',
};

export const CATEGORIES = ['FIRE', 'ROAD_ACCIDENT', 'MEDICAL_EMERGENCY', 'NATURAL_DISASTER', 'OTHER'];
export const STATUSES = ['REPORTED', 'VERIFIED', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'REJECTED', 'CANCELLED'];
export const PRIORITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
export const SEVERITIES = ['LOW', 'MODERATE', 'HIGH', 'CRITICAL'];
export const URGENCIES = ['LOW', 'MEDIUM', 'HIGH', 'IMMEDIATE'];
export const TEAM_TYPES = ['FIRE_RESCUE', 'MEDICAL', 'SEARCH_AND_RESCUE', 'ROAD_RESPONSE', 'DISASTER_RESPONSE', 'GENERAL'];
export const ROLES = ['CITIZEN', 'OPERATOR', 'RESCUE_TEAM', 'ADMIN'];

/** Team types best suited to each category - used only to sort suggestions in the dispatch dialog. */
export const RECOMMENDED_TEAM_TYPES = {
    FIRE: ['FIRE_RESCUE', 'SEARCH_AND_RESCUE'],
    ROAD_ACCIDENT: ['ROAD_RESPONSE', 'MEDICAL'],
    MEDICAL_EMERGENCY: ['MEDICAL'],
    NATURAL_DISASTER: ['DISASTER_RESPONSE', 'SEARCH_AND_RESCUE'],
    OTHER: ['GENERAL'],
};

export const CATEGORY_ICON = {
    FIRE: 'flame',
    ROAD_ACCIDENT: 'car-front',
    MEDICAL_EMERGENCY: 'ambulance',
    NATURAL_DISASTER: 'cloud-lightning',
    OTHER: 'shield-alert',
};

const PRIORITY_STYLE = {
    CRITICAL: { tone: 'red', bars: 4 },
    HIGH: { tone: 'amber', bars: 3 },
    MEDIUM: { tone: 'blue', bars: 2 },
    LOW: { tone: 'neutral', bars: 1 },
};

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const shortDate = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' });

export function formatDateTime(iso) {
    return iso ? dateTime.format(new Date(iso)) : '—';
}

export function formatShortDate(isoDate) {
    return shortDate.format(new Date(isoDate + (isoDate.length === 10 ? 'T00:00:00Z' : '')));
}

export function timeAgo(iso) {
    if (!iso) return '—';
    const seconds = Math.round((Date.now() - new Date(iso).getTime()) / 1000);
    if (seconds < 45) return 'just now';
    const minutes = Math.round(seconds / 60);
    if (minutes < 60) return `${minutes} min ago`;
    const hours = Math.round(minutes / 60);
    if (hours < 24) return `${hours} h ago`;
    const days = Math.round(hours / 24);
    if (days < 30) return `${days} d ago`;
    return formatDateTime(iso);
}

export function options(values, labels, selected = '') {
    return values.map((v) => `<option value="${esc(v)}"${String(v) === String(selected) ? ' selected' : ''}>${esc(labels ? labels[v] ?? humanize(v) : humanize(v))}</option>`).join('');
}

/* --------------------------------------------------------------- Buttons */

export function buttonClasses(variant = 'primary', size = 'md', extra = '') {
    return cn('btn', `btn-${variant}`, size !== 'md' && `btn-${size}`, extra);
}

/** <button>. `attrs` is a raw attribute string the caller builds from trusted values. */
export function button(label, { variant = 'primary', size = 'md', iconName, type = 'button', attrs = '', cls = '', disabled = false } = {}) {
    const iconSize = size === 'lg' ? 20 : size === 'sm' ? 14 : 16;
    return `<button type="${type}" class="${buttonClasses(variant, size, cls)}"${disabled ? ' disabled' : ''} ${attrs}>${iconName ? icon(iconName, iconSize) : ''}${label}</button>`;
}

export function linkButton(href, label, variant = 'primary', size = 'md', iconName = '') {
    const iconSize = size === 'lg' ? 20 : 16;
    return `<a href="${esc(href)}" class="${buttonClasses(variant, size)}">${iconName ? icon(iconName, iconSize) : ''}${label}</a>`;
}

/** Puts a button in its busy state (spinner + disabled) and returns a function that restores it. */
export function setBusy(btn) {
    if (!btn) return () => {};
    const html = btn.innerHTML;
    const wasDisabled = btn.disabled;
    btn.disabled = true;
    btn.setAttribute('aria-busy', 'true');
    const existing = btn.querySelector('svg');
    const spinner = icon('loader-2', existing ? Number(existing.getAttribute('width')) : 16, 'animate-spin');
    if (existing) existing.outerHTML = spinner;
    else btn.insertAdjacentHTML('afterbegin', spinner);
    return () => {
        btn.innerHTML = html;
        btn.disabled = wasDisabled;
        btn.removeAttribute('aria-busy');
    };
}

/* ----------------------------------------------------------------- Cards */

export function cardHeader({ title, subtitle = '', iconName = '', action = '' }) {
    return `<div class="card-header"><div class="card-header-main">${iconName ? `<div class="card-header-icon">${icon(iconName, 16)}</div>` : ''}<div class="min-w-0"><h2>${title}</h2>${subtitle ? `<p class="card-subtitle">${subtitle}</p>` : ''}</div></div>${action}</div>`;
}

export function pageHeader({ title, subtitle = '', actions = '', eyebrow = '' }) {
    return `<header class="page-header"><div class="min-w-0">${eyebrow ? `<div class="eyebrow">${eyebrow}</div>` : ''}<h1>${title}</h1>${subtitle ? `<p class="page-subtitle">${subtitle}</p>` : ''}</div>${actions ? `<div class="page-actions">${actions}</div>` : ''}</header>`;
}

/* ---------------------------------------------------------------- Badges */

export function badge(tone, inner, extra = '') {
    return `<span class="badge tone-${tone} ${extra}">${inner}</span>`;
}

/** Priority is encoded by label + signal bars + color, never by color alone. */
export function priorityBadge(priority, score) {
    const style = PRIORITY_STYLE[priority] ?? PRIORITY_STYLE.LOW;
    const bars = [1, 2, 3, 4].map((i) => `<span class="${i <= style.bars ? '' : 'off'}" style="height:${3 + i * 2}px"></span>`).join('');
    const scoreText = score !== undefined && score !== null ? `<span class="badge-score">· ${esc(score)}</span>` : '';
    return badge(style.tone, `<span class="bars" aria-hidden="true">${bars}</span>${esc(priority)}${scoreText}`);
}

const STATUS_TONE = {
    REPORTED: 'amber', VERIFIED: 'teal', ASSIGNED: 'blue', IN_PROGRESS: 'violet', RESOLVED: 'green', REJECTED: 'neutral', CANCELLED: 'neutral',
};

export function statusBadge(status) {
    const pulse = status === 'IN_PROGRESS' ? '<span class="dot animate-pulse" aria-hidden="true"></span>' : '';
    return badge(STATUS_TONE[status] ?? 'neutral', `${pulse}${esc(STATUS_LABEL[status] ?? humanize(status))}`);
}

const AVAILABILITY_TONE = { AVAILABLE: 'green', DISPATCHED: 'red', OFF_DUTY: 'neutral', OUT_OF_SERVICE: 'amber' };

export function availabilityBadge(availability) {
    return badge(AVAILABILITY_TONE[availability] ?? 'neutral', `<span class="dot" aria-hidden="true"></span>${esc(AVAILABILITY_LABEL[availability] ?? humanize(availability))}`);
}

const ASSIGNMENT_TONE = { PENDING: 'amber', ACKNOWLEDGED: 'teal', IN_PROGRESS: 'violet', COMPLETED: 'green', RELEASED: 'neutral' };

export function assignmentBadge(status) {
    return badge(ASSIGNMENT_TONE[status] ?? 'neutral', esc(ASSIGNMENT_LABEL[status] ?? humanize(status)));
}

export function reference(text) {
    return `<span class="ref">${esc(text)}</span>`;
}

export function categoryIcon(category, size = '') {
    const label = CATEGORY_LABEL[category] ?? humanize(category);
    return `<span class="cat-icon ${size}" title="${esc(label)}">${icon(CATEGORY_ICON[category] ?? 'shield-alert', 18)}<span class="sr-only">${esc(label)}</span></span>`;
}

export function rail(priority, full = false) {
    return `<span class="${full ? 'rail-full' : 'rail'} rail-${esc(priority)}" aria-hidden="true"></span>`;
}

/* ------------------------------------------------------------------ Logo */

export function logo(compact = false, extra = '') {
    return `<span class="logo ${extra}"><svg viewBox="0 0 32 32" aria-hidden="true"><path d="M16 2 4 7v8.5C4 23 9.2 28.6 16 30c6.8-1.4 12-7 12-14.5V7L16 2Z" fill="#0e1627" stroke="#ef3b42" stroke-width="2"/><path d="M7.5 17h5l2-5 3 9 2-4h5" fill="none" stroke="#ff5a5f" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></svg>${compact ? '' : '<span class="logo-word">RAPID<span>RESQ</span></span>'}</span>`;
}

/** Persistent, honest disclaimer: this is not a real emergency service. */
export function safetyNotice(extra = '') {
    return `<p class="safety ${extra}"><strong>Demonstration platform.</strong> RAPIDRESQ is not connected to real emergency services. In a real emergency, call your local emergency number immediately.</p>`;
}

/* --------------------------------------------------------- Form controls */

export function field({ label, id, control, required = false, hint = '' }) {
    return `<div class="field"><label for="${id}" class="field-label">${esc(label)}${required ? '<span class="req" aria-hidden="true">*</span>' : ''}</label>${control}<p id="${id}-error" class="field-error" role="alert" hidden></p>${hint ? `<p class="field-hint" data-hint-for="${id}">${esc(hint)}</p>` : ''}</div>`;
}

export function passwordInput(id, name, autocomplete) {
    return `<div class="password-wrap"><input id="${id}" name="${name}" type="password" class="input" autocomplete="${autocomplete}"><button type="button" class="password-toggle" data-toggle-password="${id}" aria-label="Show password" aria-pressed="false">${icon('eye', 16)}</button></div>`;
}

/** Shows field errors (keyed by input id); returns true when there are none. */
export function showErrors(form, errors) {
    form.querySelectorAll('.field-error').forEach((p) => { p.hidden = true; p.textContent = ''; });
    form.querySelectorAll('.invalid').forEach((el) => { el.classList.remove('invalid'); el.removeAttribute('aria-invalid'); });
    form.querySelectorAll('[data-hint-for]').forEach((h) => { h.hidden = false; });
    form.querySelectorAll('[data-group-error]').forEach((p) => { p.hidden = true; p.textContent = ''; });
    Object.entries(errors).forEach(([id, message]) => {
        if (!message) return;
        const group = form.querySelector(`[data-group-error="${id}"]`);
        if (group) { group.textContent = message; group.hidden = false; return; }
        const target = form.querySelector(`#${CSS.escape(id)}-error`);
        const input = form.querySelector(`#${CSS.escape(id)}`);
        const hint = form.querySelector(`[data-hint-for="${CSS.escape(id)}"]`);
        if (target) { target.textContent = message; target.hidden = false; }
        if (hint) hint.hidden = true;
        if (input) { input.classList.add('invalid'); input.setAttribute('aria-invalid', 'true'); }
    });
    return Object.values(errors).every((m) => !m);
}

export const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
export const PHONE_RE = /^$|^[+0-9 ()-]{6,30}$/;

/** Mirrors the backend password rule for fast feedback; the server re-validates everything. */
export function passwordProblem(value) {
    if (value.length < 8) return 'At least 8 characters';
    if (value.length > 72) return 'At most 72 characters';
    if (!/[A-Za-z]/.test(value)) return 'Include at least one letter';
    if (!/\d/.test(value)) return 'Include at least one digit';
    return '';
}

/* ------------------------------------------------------- Feedback states */

export function spinner(label = 'Loading') {
    return `<div role="status" class="spinner">${icon('loader-2', 20, 'animate-spin')}<span>${esc(label)}…</span></div>`;
}

export function emptyState({ title, description = '', iconName = 'inbox', action = '' }) {
    return `<div class="empty-state"><div class="state-icon">${icon(iconName, 20)}</div><p class="state-title">${esc(title)}</p>${description ? `<p class="state-text">${esc(description)}</p>` : ''}${action ? `<div class="state-action">${action}</div>` : ''}</div>`;
}

export function errorState(message, retry = true) {
    return `<div role="alert" class="error-state"><div class="state-icon">${icon('alert-triangle', 20)}</div><p class="state-title">Something went wrong</p><p class="state-text">${esc(message)}</p>${retry ? button('Try again', { variant: 'secondary', size: 'sm', iconName: 'refresh-cw', cls: 'mt-4', attrs: 'data-retry' }) : ''}</div>`;
}

export function inlineAlert(tone, html) {
    return `<div role="${tone === 'red' ? 'alert' : 'status'}" class="alert alert-${tone}">${html}</div>`;
}

export function pagination(page, totalPages, totalElements) {
    if (!totalElements) return '';
    return `<nav aria-label="Pagination" class="pagination"><span>${esc(totalElements)} result${totalElements === 1 ? '' : 's'} · page ${page + 1} of ${Math.max(totalPages, 1)}</span><div class="pagination-buttons">${button(icon('chevron-left', 16), { variant: 'secondary', size: 'sm', disabled: page <= 0, attrs: `data-page="${page - 1}" aria-label="Previous page"` })}${button(icon('chevron-right', 16), { variant: 'secondary', size: 'sm', disabled: page + 1 >= totalPages, attrs: `data-page="${page + 1}" aria-label="Next page"` })}</div></nav>`;
}

/* ------------------------------------------------------------------ Lists */

/** Compact incident row with a priority rail on the left edge. */
export function incidentRow(incident, showReporter = false) {
    const people = incident.peopleAffected != null ? `<span>${icon('users', 12)} ${esc(incident.peopleAffected)}</span>` : '';
    return `<li><a href="/app/incidents/${Number(incident.id)}" class="incident-row">${rail(incident.priority)}${categoryIcon(incident.category)}
    <div class="min-w-0 flex-1"><div class="row-wrap" style="gap:4px 8px">${reference(incident.reference)}<span class="title truncate">${esc(incident.title)}</span></div>
      <div class="incident-meta"><span class="min-w-0">${icon('map-pin', 12)}<span class="truncate">${esc(incident.address)}</span></span>${people}${showReporter ? `<span>by ${esc(incident.reporterName)}</span>` : ''}${incident.assignedTeamName ? `<span class="text-signal">${esc(incident.assignedTeamName)}</span>` : ''}<time datetime="${esc(incident.createdAt)}" title="${esc(formatDateTime(incident.createdAt))}">${esc(timeAgo(incident.createdAt))}</time></div></div>
    <div class="incident-badges">${priorityBadge(incident.priority, incident.priorityScore)}${statusBadge(incident.status)}</div>${icon('arrow-right', 16, 'arrow')}</a></li>`;
}

export function incidentList(incidents, { emptyTitle, emptyDescription = '', showReporter = false }) {
    if (!incidents.length) return emptyState({ title: emptyTitle, description: emptyDescription });
    return `<ul class="divide">${incidents.map((i) => incidentRow(i, showReporter)).join('')}</ul>`;
}

export function activityFeed(items) {
    if (!items.length) return emptyState({ title: 'No activity yet' });
    return `<ul class="divide">${items.map((a) => `<li class="activity"><span class="activity-dot" aria-hidden="true"></span><div class="activity-main"><p><a href="/app/incidents/${Number(a.incidentId)}" class="ref">${esc(a.incidentReference)}</a> <span class="muted">→</span> <span class="to">${esc(STATUS_LABEL[a.toStatus] ?? humanize(a.toStatus))}</span></p><p class="activity-sub">${esc(a.reason ?? a.incidentTitle)} · ${esc(a.actorName)} · ${esc(timeAgo(a.at))}</p></div></li>`).join('')}</ul>`;
}

export function statusTimeline(history) {
    return `<ol class="timeline"><span class="timeline-line" aria-hidden="true"></span>${history.map((entry, index) => {
        const last = index === history.length - 1;
        const done = entry.toStatus === 'RESOLVED';
        const node = last ? (done ? 'done' : 'current') : '';
        return `<li><span class="timeline-node ${node}" aria-hidden="true">${done ? icon('check-circle-2', 12) : icon('circle-dot', 10)}</span><div class="row-wrap">${statusBadge(entry.toStatus)}<time datetime="${esc(entry.changedAt)}" title="${esc(formatDateTime(entry.changedAt))}">${esc(timeAgo(entry.changedAt))}</time></div><p>${esc(entry.reason ?? 'Status updated')} <span class="muted">— ${esc(entry.changedByName)}</span></p></li>`;
    }).join('')}</ol>`;
}

/* ------------------------------------------------------------- Stat tiles */

/** KPI tile: a headline number is clearer than a chart for single values. */
export function statTile({ label, value, iconName, tone = 'neutral', hint = '' }) {
    return `<div class="card stat"><div class="stat-top"><p class="stat-label">${esc(label)}</p><span class="stat-icon accent-${tone}" aria-hidden="true">${icon(iconName, 16)}</span></div><p class="stat-value">${esc(value)}</p>${hint ? `<p class="stat-hint">${esc(hint)}</p>` : ''}</div>`;
}

/* ----------------------------------------------------------------- Charts */

function niceTicks(max) {
    if (max <= 0) return [0, 1];
    const raw = max / 4;
    const mag = 10 ** Math.floor(Math.log10(raw));
    const step = Math.max(1, Math.ceil(raw / mag) * mag);
    const ticks = [];
    for (let v = 0; v <= max + step * 0.001; v += step) ticks.push(v);
    if (ticks[ticks.length - 1] < max) ticks.push(ticks[ticks.length - 1] + step);
    return ticks;
}

function chartTable(title, data, labelFor) {
    const total = data.reduce((sum, d) => sum + d.count, 0);
    return `<table class="table table-compact"><caption class="sr-only">${esc(title)}</caption><thead><tr><th>Category</th><th class="right">Count</th></tr></thead><tbody>${data.map((d) => `<tr><td>${esc(labelFor(d.key))}</td><td class="num">${esc(d.count)}</td></tr>`).join('')}<tr class="total"><td>Total</td><td class="num text-white">${total}</td></tr></tbody></table>`;
}

function chartCard({ title, subtitle = '', iconName, data, labelFor, chart }) {
    const total = data.reduce((sum, d) => sum + d.count, 0);
    const toggle = `<button type="button" class="chart-toggle" data-chart-toggle aria-pressed="false"><span data-when="chart">${icon('table-2', 14)}Table</span><span data-when="table" hidden>${icon('bar-chart-3', 14)}Chart</span></button>`;
    return `<section class="card" data-chart-card>${cardHeader({ title: esc(title), subtitle: esc(subtitle), iconName, action: toggle })}<div class="chart-body"><div data-pane="chart">${total === 0 ? '<p class="chart-empty">No data recorded yet.</p>' : chart}</div><div data-pane="table" hidden>${chartTable(title, data, labelFor)}</div></div></section>`;
}

/** Horizontal bar chart for categorical distributions (category, status, priority). */
export function distributionChart({ title, subtitle = '', data, labelFor, unit = 'incident', color = 'var(--series-1)', iconName = 'bar-chart-3' }) {
    const max = Math.max(0, ...data.map((d) => d.count));
    const ticks = niceTicks(max);
    const top = ticks[ticks.length - 1] || 1;
    const grid = ticks.map((t) => `<span style="left:${(t / top) * 100}%"></span>`).join('');
    const rows = data.map((d) => {
        const tip = `${labelFor(d.key)}|${d.count} ${unit}${d.count === 1 ? '' : 's'}`;
        return `<div class="bar-row" data-tip="${esc(tip)}"><span class="bar-label">${esc(labelFor(d.key))}</span><span class="bar-track"><span class="bar" style="width:${(d.count / top) * 100}%;background:${color}"></span><span class="bar-value">${esc(d.count)}</span></span></div>`;
    }).join('');
    const axis = ticks.map((t) => `<span style="left:${(t / top) * 100}%">${t}</span>`).join('');
    const aria = `${title}: ${data.map((d) => `${labelFor(d.key)} ${d.count}`).join(', ')}`;
    const chart = `<div class="bar-chart" role="img" aria-label="${esc(aria)}"><div class="bar-rows"><div class="bar-grid" aria-hidden="true">${grid}</div>${rows}</div><div class="bar-axis" aria-hidden="true">${axis}</div></div>`;
    return chartCard({ title, subtitle, iconName, data, labelFor, chart });
}

/** Daily incident volume; drawn to the container's real width by drawTrendCharts(). */
export function trendChart({ title, data, iconName = 'trending-up' }) {
    const total = data.reduce((s, d) => s + d.count, 0);
    const subtitle = `${total} incident${total === 1 ? '' : 's'} in the last ${data.length} days (UTC)`;
    const chart = `<div class="trend" role="img" aria-label="${esc(`${title}. Total ${total}.`)}" data-trend="${esc(JSON.stringify(data))}"></div>`;
    return chartCard({ title, subtitle, iconName, data, labelFor: formatShortDate, chart });
}

export function drawTrendCharts(root) {
    root.querySelectorAll('[data-trend]').forEach((box) => {
        const data = JSON.parse(box.dataset.trend);
        const width = Math.max(240, box.clientWidth);
        const height = box.clientHeight || 224;
        const pad = { top: 8, right: 12, bottom: 22, left: 30 };
        const w = width - pad.left - pad.right;
        const h = height - pad.top - pad.bottom;
        const ticks = niceTicks(Math.max(0, ...data.map((d) => d.count)));
        const top = ticks[ticks.length - 1] || 1;
        const x = (i) => pad.left + (data.length <= 1 ? w / 2 : (i / (data.length - 1)) * w);
        const y = (v) => pad.top + h - (v / top) * h;
        const points = data.map((d, i) => `${x(i)},${y(d.count)}`).join(' ');
        const area = `${pad.left},${pad.top + h} ${points} ${x(data.length - 1)},${pad.top + h}`;
        const gridLines = ticks.map((t) => `<line x1="${pad.left}" x2="${pad.left + w}" y1="${y(t)}" y2="${y(t)}" stroke="var(--ink-700)" stroke-dasharray="2 4"/><text x="${pad.left - 8}" y="${y(t) + 4}" text-anchor="end">${t}</text>`).join('');
        const step = Math.max(1, Math.ceil(data.length / Math.max(2, Math.floor(w / 56))));
        const last = data.length - 1;
        // Regular ticks every `step` points, plus the final day; a regular tick too close to the final one is dropped.
        const labels = data.map((d, i) => (i === last || (i % step === 0 && last - i >= Math.max(2, step)))
            ? `<text x="${x(i)}" y="${height - 4}" text-anchor="middle">${esc(formatShortDate(d.key))}</text>` : '').join('');
        box.innerHTML = `<svg viewBox="0 0 ${width} ${height}" width="${width}" height="${height}" aria-hidden="true"><defs><linearGradient id="trendFill" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="var(--series-1)" stop-opacity="0.35"/><stop offset="100%" stop-color="var(--series-1)" stop-opacity="0"/></linearGradient></defs>${gridLines}<polygon points="${area}" fill="url(#trendFill)"/><polyline points="${points}" fill="none" stroke="var(--series-1)" stroke-width="2"/>${labels}<line data-cursor x1="0" x2="0" y1="${pad.top}" y2="${pad.top + h}" stroke="var(--ink-500)" stroke-width="1" visibility="hidden"/><circle data-dot r="5" fill="var(--series-1)" stroke="var(--ink-800)" stroke-width="2" visibility="hidden"/></svg>`;
        const svg = box.querySelector('svg');
        const cursor = svg.querySelector('[data-cursor]');
        const dot = svg.querySelector('[data-dot]');
        svg.addEventListener('mousemove', (e) => {
            const rect = svg.getBoundingClientRect();
            const px = e.clientX - rect.left;
            const i = Math.max(0, Math.min(data.length - 1, Math.round(((px - pad.left) / w) * (data.length - 1))));
            const d = data[i];
            if (!d) return;
            cursor.setAttribute('x1', x(i)); cursor.setAttribute('x2', x(i)); cursor.setAttribute('visibility', 'visible');
            dot.setAttribute('cx', x(i)); dot.setAttribute('cy', y(d.count)); dot.setAttribute('visibility', 'visible');
            showTip(box, x(i) + 12, y(d.count) - 10, formatShortDate(d.key), `${d.count} incident${d.count === 1 ? '' : 's'}`);
        });
        svg.addEventListener('mouseleave', () => {
            cursor.setAttribute('visibility', 'hidden');
            dot.setAttribute('visibility', 'hidden');
            hideTip(box);
        });
    });
}

function showTip(container, left, top, label, value) {
    let tip = container.querySelector('.chart-tip');
    if (!tip) {
        tip = document.createElement('div');
        tip.className = 'chart-tip';
        tip.innerHTML = '<p class="tip-label"></p><p class="tip-value"></p>';
        container.appendChild(tip);
    }
    tip.querySelector('.tip-label').textContent = label;
    tip.querySelector('.tip-value').textContent = value;
    const maxLeft = container.clientWidth - tip.offsetWidth - 4;
    tip.style.left = `${Math.max(0, Math.min(left, maxLeft))}px`;
    tip.style.top = `${Math.max(0, top)}px`;
}

function hideTip(container) {
    container.querySelector('.chart-tip')?.remove();
}

/** Chart card toggles and bar tooltips, wired once per page root. */
export function wireCharts(root) {
    root.addEventListener('click', (e) => {
        const toggle = e.target.closest('[data-chart-toggle]');
        if (!toggle) return;
        const card = toggle.closest('[data-chart-card]');
        const showTable = toggle.getAttribute('aria-pressed') !== 'true';
        toggle.setAttribute('aria-pressed', String(showTable));
        card.querySelector('[data-pane="chart"]').hidden = showTable;
        card.querySelector('[data-pane="table"]').hidden = !showTable;
        toggle.querySelector('[data-when="chart"]').hidden = showTable;
        toggle.querySelector('[data-when="table"]').hidden = !showTable;
        if (!showTable) drawTrendCharts(card);
    });
    root.addEventListener('mousemove', (e) => {
        const row = e.target.closest('.bar-row');
        const chart = e.target.closest('.bar-chart');
        if (!chart) return;
        if (!row) { hideTip(chart); return; }
        const [label, value] = row.dataset.tip.split('|');
        const rect = chart.getBoundingClientRect();
        showTip(chart, e.clientX - rect.left + 14, e.clientY - rect.top - 44, label, value);
    });
    root.addEventListener('mouseleave', (e) => {
        if (e.target.classList?.contains('bar-chart')) hideTip(e.target);
    }, true);
}

/* ------------------------------------------------------------------ Toast */

let toastBox = null;

function pushToast(kind, message) {
    if (!toastBox) {
        toastBox = document.createElement('div');
        toastBox.className = 'toasts';
        toastBox.setAttribute('aria-live', 'polite');
        document.body.appendChild(toastBox);
    }
    while (toastBox.children.length > 3) toastBox.firstElementChild.remove();
    const item = document.createElement('div');
    item.className = `toast toast-${kind}`;
    item.setAttribute('role', kind === 'error' ? 'alert' : 'status');
    const iconName = kind === 'success' ? 'check-circle-2' : kind === 'error' ? 'alert-triangle' : 'info';
    item.innerHTML = `${icon(iconName, 16)}<p>${esc(message)}</p><button type="button" aria-label="Dismiss">${icon('x', 16)}</button>`;
    item.querySelector('button').addEventListener('click', () => item.remove());
    toastBox.appendChild(item);
    setTimeout(() => item.remove(), kind === 'error' ? 7000 : 4500);
}

export const toast = {
    success: (m) => pushToast('success', m),
    error: (m) => pushToast('error', m),
    info: (m) => pushToast('info', m),
};

/* ------------------------------------------------------------------ Modal */

/**
 * Accessible modal built on the native <dialog> element (focus trapping and Esc handled by the browser).
 * Returns the dialog; `close()` removes it.
 */
export function openModal({ title, description = '', body, footer = '', tone = 'default', onClose }) {
    const dialog = document.createElement('dialog');
    dialog.className = 'modal';
    const titleId = `modal-${Math.random().toString(36).slice(2)}`;
    dialog.setAttribute('aria-labelledby', titleId);
    dialog.innerHTML = `<div><div class="modal-head ${tone === 'danger' ? 'danger' : ''}"><div><h2 id="${titleId}">${esc(title)}</h2>${description ? `<p>${esc(description)}</p>` : ''}</div><button type="button" class="modal-close" data-close aria-label="Close dialog">${icon('x', 20)}</button></div><div class="modal-body scrollbar-thin">${body}</div>${footer ? `<div class="modal-foot">${footer}</div>` : ''}</div>`;
    const close = () => {
        if (dialog.open) dialog.close();
        dialog.remove();
        onClose?.();
    };
    dialog.addEventListener('cancel', (e) => { e.preventDefault(); close(); });
    dialog.addEventListener('click', (e) => { if (e.target.closest('[data-close]')) close(); });
    wirePasswordToggles(dialog);
    document.body.appendChild(dialog);
    dialog.showModal();
    dialog.closeModal = close;
    return dialog;
}

/** Show/hide buttons for password inputs. */
export function wirePasswordToggles(root) {
    root.addEventListener('click', (e) => {
        const btn = e.target.closest('[data-toggle-password]');
        if (!btn) return;
        const input = root.querySelector(`#${CSS.escape(btn.dataset.togglePassword)}`);
        const visible = input.type === 'password';
        input.type = visible ? 'text' : 'password';
        btn.setAttribute('aria-label', visible ? 'Hide password' : 'Show password');
        btn.setAttribute('aria-pressed', String(visible));
        btn.innerHTML = icon(visible ? 'eye-off' : 'eye', 16);
    });
}

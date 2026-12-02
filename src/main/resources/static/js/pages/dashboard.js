/* Role dashboards: citizen, operator command center and rescue team. Administrators start on Users & roles. */
import { dashboardApi } from '../api.js';
import {
    CATEGORY_LABEL, STATUS_LABEL, activityFeed, assignmentBadge, availabilityBadge, cardHeader, categoryIcon,
    distributionChart, drawTrendCharts, errorState, esc, formatDateTime, humanize, incidentList, linkButton,
    pageHeader, priorityBadge, reference, spinner, statTile, timeAgo, trendChart, wireCharts,
} from '../ui.js';

const POLL = 30000;

const greeting = () => {
    const h = new Date().getHours();
    return h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening';
};

export function dashboardPage(ctx) {
    const { user } = ctx;
    if (user.role === 'ADMIN') {
        ctx.navigate('/app/users', { replace: true });
        return;
    }
    const views = {
        CITIZEN: { load: dashboardApi.citizen, view: (d) => citizenView(d, user.fullName), label: 'Loading dashboard' },
        OPERATOR: { load: dashboardApi.operator, view: operatorView, label: 'Loading command center' },
        RESCUE_TEAM: { load: dashboardApi.rescueTeam, view: rescueView, label: 'Loading team dashboard' },
    };
    const { load, view, label } = views[user.role];
    let loaded = false;
    wireCharts(ctx.root);

    const refresh = async () => {
        if (!loaded) ctx.root.innerHTML = spinner(label);
        try {
            const data = await load();
            if (!ctx.root.isConnected) return;
            // Keep any chart the user switched to table view while auto-refreshing.
            const tables = [...ctx.root.querySelectorAll('[data-chart-toggle][aria-pressed="true"]')].map((t) => t.closest('[data-chart-card]').querySelector('h2').textContent);
            ctx.root.innerHTML = view(data);
            tables.forEach((title) => [...ctx.root.querySelectorAll('[data-chart-card]')].find((c) => c.querySelector('h2').textContent === title)?.querySelector('[data-chart-toggle]').click());
            drawTrendCharts(ctx.root);
            loaded = true;
        } catch (e) {
            if (!loaded && ctx.root.isConnected) ctx.root.innerHTML = errorState(e.message);
        }
    };

    ctx.root.addEventListener('click', (e) => { if (e.target.closest('[data-retry]')) refresh(); });
    const onResize = () => drawTrendCharts(ctx.root);
    window.addEventListener('resize', onResize);
    ctx.onCleanup(() => window.removeEventListener('resize', onResize));
    ctx.poll(refresh, POLL);
    refresh();
}

/* ------------------------------------------------------------------ Citizen */

function citizenView(data, name) {
    return `${pageHeader({
        title: `${greeting()}, ${esc(name.split(' ')[0])}`,
        subtitle: 'Track your emergency reports and follow the response in real time.',
        actions: linkButton('/app/report', 'Report emergency', 'danger', 'md', 'siren'),
    })}
  <div class="stats-4">
    ${statTile({ label: 'Reports submitted', value: data.totalReports, iconName: 'clipboard-list' })}
    ${statTile({ label: 'Active', value: data.activeReports, tone: 'amber', iconName: 'activity' })}
    ${statTile({ label: 'Resolved', value: data.resolvedReports, tone: 'green', iconName: 'check-circle-2' })}
    ${statTile({ label: 'Unread updates', value: data.unreadNotifications, tone: 'teal', iconName: 'radio' })}
  </div>
  <div class="split mt-6">
    <section class="card">${cardHeader({ title: 'Recent reports', iconName: 'clipboard-list', action: '<a href="/app/incidents" class="card-link">View all</a>' })}
      ${incidentList(data.recentReports, { emptyTitle: 'You have not reported any incidents', emptyDescription: 'If you witness an emergency, use “Report emergency” to alert the operators.' })}</section>
    <section class="card">${cardHeader({ title: 'Status timeline', subtitle: 'Latest updates on your reports', iconName: 'clock' })}${activityFeed(data.recentActivity)}</section>
  </div>
  <div class="mt-6">${distributionChart({ title: 'My reports by status', data: data.byStatus, labelFor: (k) => STATUS_LABEL[k] ?? humanize(k) })}</div>`;
}

/* ----------------------------------------------------------------- Operator */

function liveIndicator() {
    return '<span class="live"><span class="live-dot"></span>Auto-refreshing every 30 s</span>';
}

function operatorView(data) {
    return `${pageHeader({
        eyebrow: liveIndicator(),
        title: 'Command center',
        subtitle: 'Triage incoming reports, dispatch teams and monitor active responses.',
        actions: linkButton('/app/incidents?status=REPORTED', 'Verify queue', 'secondary', 'md', 'list-checks') + linkButton('/app/incidents?status=VERIFIED', 'Dispatch', 'primary', 'md', 'radio'),
    })}
  <div class="stats-6">
    ${statTile({ label: 'Total incidents', value: data.totalIncidents, iconName: 'clipboard-list' })}
    ${statTile({ label: 'Unverified', value: data.unverified, tone: 'amber', iconName: 'hourglass' })}
    ${statTile({ label: 'Critical / high open', value: data.criticalOrHighOpen, tone: 'red', iconName: 'alert-octagon' })}
    ${statTile({ label: 'Awaiting team', value: data.awaitingAssignment, tone: 'teal', iconName: 'radio' })}
    ${statTile({ label: 'Active responses', value: data.activeResponses, iconName: 'activity' })}
    ${statTile({ label: 'Teams available', value: `${data.availableTeams}/${data.activeTeams}`, tone: 'green', iconName: 'truck' })}
  </div>
  <div class="split mt-6">
    <section class="card">${cardHeader({ title: 'Priority queue', subtitle: 'Open reports awaiting verification or dispatch, highest score first', iconName: 'shield-alert', action: '<a href="/app/incidents" class="card-link">Full queue</a>' })}
      ${incidentList(data.priorityQueue, { showReporter: true, emptyTitle: 'Queue is clear', emptyDescription: 'No reports are waiting for verification or dispatch.' })}</section>
    <section class="card">${cardHeader({ title: 'Recent activity', iconName: 'clock' })}${activityFeed(data.recentActivity)}</section>
  </div>
  <div class="two-col mt-6">
    ${trendChart({ title: 'Incident volume', data: data.dailyTrend })}
    ${distributionChart({ title: 'Incidents by category', subtitle: 'All time', data: data.byCategory, labelFor: (k) => CATEGORY_LABEL[k] ?? humanize(k) })}
    ${distributionChart({ title: 'Incidents by status', subtitle: 'All time', data: data.byStatus, labelFor: (k) => STATUS_LABEL[k] ?? humanize(k), color: 'var(--series-2)' })}
    ${distributionChart({ title: 'Open incidents by priority', data: data.openByPriority, labelFor: humanize, color: 'var(--series-3)', iconName: 'alert-octagon' })}
  </div>`;
}

/* ------------------------------------------------------------- Rescue team */

function rescueView(data) {
    if (!data.team) {
        return errorState('Your account is not linked to a rescue team. Ask an administrator to assign you.', false);
    }
    const current = data.currentAssignment;
    const currentHtml = current
        ? `<div class="current-assignment">${categoryIcon(current.incidentCategory, 'lg')}
        <div class="min-w-0 flex-1"><div class="row-wrap">${reference(current.incidentReference)}${priorityBadge(current.incidentPriority)}${assignmentBadge(current.status)}</div>
          <p class="current-title">${esc(current.incidentTitle)}</p>
          <p class="text-sm muted">${esc(current.incidentAddress)} · dispatched ${esc(timeAgo(current.assignedAt))} by ${esc(current.assignedByName)}</p>
          ${current.dispatchNote ? `<p class="mt-2 text-sm" style="color:var(--ink-200)">“${esc(current.dispatchNote)}”</p>` : ''}</div>
        ${linkButton(`/app/incidents/${Number(current.incidentId)}`, 'Open incident', 'danger')}</div>`
        : '<p class="empty-line">No active assignment. Your team will be notified as soon as an operator dispatches you.</p>';
    const history = data.recentAssignments.length === 0
        ? '<li class="empty-line">No assignments yet.</li>'
        : data.recentAssignments.map((a) => `<li><a href="/app/incidents/${Number(a.incidentId)}" class="history-row hover-row">${reference(a.incidentReference)}<span class="min-w-0 flex-1 truncate text-sm text-white">${esc(a.incidentTitle)}</span>${assignmentBadge(a.status)}<span class="text-xs muted">${esc(formatDateTime(a.assignedAt))}</span></a></li>`).join('');

    return `${pageHeader({
        eyebrow: availabilityBadge(data.team.availability),
        title: esc(data.team.name),
        subtitle: `${esc(humanize(data.team.type))} team · ${esc(data.team.baseLocation ?? 'No base location set')}`,
        actions: linkButton('/app/my-team', 'Team status', 'secondary', 'md', 'truck'),
    })}
  <div class="stats-4">
    ${statTile({ label: 'Awaiting acknowledgement', value: data.pendingAcknowledgement, tone: 'amber', iconName: 'hourglass' })}
    ${statTile({ label: 'On scene', value: data.inProgress, tone: 'red', iconName: 'activity' })}
    ${statTile({ label: 'Completed', value: data.completed, tone: 'green', iconName: 'check-circle-2' })}
    ${statTile({ label: 'Released / reassigned', value: data.released, iconName: 'radio' })}
  </div>
  <section class="card card-clip mt-6">${cardHeader({ title: 'Current assignment', iconName: 'siren' })}${currentHtml}</section>
  <section class="card mt-6">${cardHeader({ title: 'Assignment history', iconName: 'scroll-text' })}<ul class="divide">${history}</ul></section>`;
}

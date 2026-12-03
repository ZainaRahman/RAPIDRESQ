/* Landing page, sign-in and sign-up (public pages). */
import { authApi, csrf } from '../api.js';
import { icon } from '../icons.js';
import {
    CATEGORY_ICON, CATEGORY_LABEL, EMAIL_RE, PHONE_RE, ROLES, ROLE_LABEL, button, buttonClasses, esc, field,
    inlineAlert, logo, passwordInput, passwordProblem, priorityBadge, safetyNotice, setBusy, showErrors,
    wirePasswordToggles,
} from '../ui.js';

const WORKFLOW = [
    ['siren', '01', 'Report', 'Citizens submit the category, location, severity, urgency and people affected in under a minute.'],
    ['clipboard-check', '02', 'Verify & prioritise', 'A transparent scoring engine ranks the report, and an operator verifies it before any team is sent.'],
    ['radio', '03', 'Dispatch', 'Operators assign an available rescue team. Conflicting or double dispatches are blocked by the server.'],
    ['check-circle-2', '04', 'Respond & resolve', 'The team acknowledges, reports progress from the field and closes the incident with resolution notes.'],
];

const CATEGORY_TEXT = {
    FIRE: 'Building, vehicle and wildland fires',
    ROAD_ACCIDENT: 'Collisions, overturned vehicles, injured road users',
    MEDICAL_EMERGENCY: 'Collapse, injury, breathing difficulty, allergic reaction',
    NATURAL_DISASTER: 'Floods, storms, landslides, earthquakes',
    OTHER: 'Gas leaks, hazardous materials and other dangers',
};

const CAPABILITIES = [
    ['gauge', 'Explainable priority engine', 'Every score is broken down factor by factor - no black box.'],
    ['shield-check', 'Role-based access', 'Citizens, operators, rescue teams and admins each see only what they need.'],
    ['bell-ring', 'In-app notifications', 'Reporters and teams are informed at each lifecycle step.'],
    ['history', 'Complete audit trail', 'Append-only history of status changes, dispatches and admin actions.'],
    ['truck', 'Team availability', 'Live availability prevents assigning teams that are busy or off duty.'],
    ['lock', 'Secure by design', 'Session sign-in, BCrypt hashing, CSRF protection and server-side authorization.'],
];

const PREVIEW = [
    ['FIRE', 'Kitchen fire, residents evacuating', 'CRITICAL', 99],
    ['MEDICAL_EMERGENCY', 'Person collapsed at bus stop', 'CRITICAL', 76],
    ['ROAD_ACCIDENT', 'Two-car collision at junction', 'HIGH', 70],
    ['OTHER', 'Gas smell near school gate', 'MEDIUM', 40],
];

export function landingPage(ctx) {
    ctx.root.innerHTML = `<div class="landing">
    <div class="demo-banner"><strong>Demonstration platform.</strong> Not connected to real emergency services — in a real emergency, call your local emergency number.</div>
    <header class="wrap landing-head">${logo()}
      <nav aria-label="Primary" class="landing-nav">
        <a href="#workflow" class="anchor">How it works</a>
        <a href="#capabilities" class="anchor">Capabilities</a>
        <a href="/login" class="${buttonClasses('ghost', 'sm')}">Sign in</a>
        <a href="/register" class="${buttonClasses('secondary', 'sm')}">Create account</a>
      </nav>
    </header>

    <section class="hero">
      <div class="bg-grid hero-grid" aria-hidden="true"></div>
      <div class="wrap hero-inner">
        <div class="animate-rise">
          <p class="pill">${icon('activity', 14)}Emergency response coordination</p>
          <h1>From first report <br>to <span class="hl">rescue</span>, every second accounted for.</h1>
          <p class="hero-text">RAPIDRESQ connects citizens, dispatch operators and rescue teams on one platform — prioritising incidents transparently, dispatching available teams safely, and keeping a complete record of every response.</p>
          <div class="hero-actions">
            <a href="/register" class="${buttonClasses('danger', 'lg')}">${icon('siren', 20)} Report an emergency</a>
            <a href="/login?role=OPERATOR" class="${buttonClasses('secondary', 'lg')}">Operator sign in ${icon('arrow-right', 16)}</a>
          </div>
          <p class="hero-note">Reporting requires a free citizen account so you can follow updates.</p>
        </div>
        <figure class="preview" aria-label="Illustrative preview of the incident queue">
          <div class="preview-card">
            <div class="preview-head"><p>Incident queue</p><span>Illustration</span></div>
            ${PREVIEW.map(([c, t, p, s]) => `<div class="preview-row">${icon(CATEGORY_ICON[c], 16)}<span class="t">${esc(t)}</span>${priorityBadge(p, s)}</div>`).join('')}
          </div>
          <figcaption>Example rows for illustration — not live data.</figcaption>
        </figure>
      </div>
    </section>

    <section id="workflow" class="band">
      <div class="wrap section">
        <h2>How a response unfolds</h2>
        <p class="section-lead">Every incident follows a validated lifecycle: Reported → Verified → Assigned → In progress → Resolved. Each transition is recorded with who made it and why.</p>
        <ol class="steps">${WORKFLOW.map(([i, step, title, text]) => `<li class="step"><div class="step-top">${icon(i, 24)}<span>${step}</span></div><h3>${esc(title)}</h3><p>${esc(text)}</p></li>`).join('')}</ol>
      </div>
    </section>

    <section class="wrap section">
      <h2>Incident categories</h2>
      <p class="section-lead">Each category has its own prioritisation policy tuned to how it escalates.</p>
      <div class="cats">${Object.keys(CATEGORY_TEXT).map((c) => `<div class="cat-card"><div class="badge-icon">${icon(CATEGORY_ICON[c], 20)}</div><h3>${esc(CATEGORY_LABEL[c])}</h3><p>${esc(CATEGORY_TEXT[c])}</p></div>`).join('')}</div>
    </section>

    <section id="capabilities" class="band">
      <div class="wrap section">
        <h2>Platform capabilities</h2>
        <div class="caps">${CAPABILITIES.map(([i, title, text]) => `<div class="cap">${icon(i, 20)}<div><h3>${esc(title)}</h3><p>${esc(text)}</p></div></div>`).join('')}</div>
      </div>
    </section>

    <section class="wrap section">
      <div class="cta">
        <div><h2>Ready to explore the platform?</h2><p>Create a citizen account, or sign in with a demo operator account.</p></div>
        <div class="hero-actions" style="margin-top:0"><a href="/register" class="${buttonClasses('danger')}">Create citizen account</a><a href="/login" class="${buttonClasses('secondary')}">Sign in</a></div>
      </div>
    </section>

    <footer class="landing-foot"><div class="wrap">${logo()}
      <p>RAPIDRESQ is an academic demonstration (CSE 3220 Software Engineering &amp; Project Management). It does not contact police, fire, ambulance or any other emergency service. Seeded accounts and incidents are fictional demo data. In an emergency, call your local emergency number.</p>
    </div></footer>
  </div>`;
}

/* ------------------------------------------------------------- Auth layout */

function authLayout(title, subtitle, body) {
    return `<div class="auth"><div class="bg-grid auth-grid" aria-hidden="true"></div>
    <main class="auth-main"><a href="/" class="auth-logo" aria-label="RAPIDRESQ home">${logo()}</a>
      <div class="auth-card"><h1 data-title>${title}</h1><p class="auth-sub">${subtitle}</p>${body}</div>
      ${safetyNotice()}
    </main></div>`;
}

const ROLE_OPTIONS = [
    ['CITIZEN', 'Citizen', 'Report emergencies and follow updates', 'heart-handshake'],
    ['OPERATOR', 'Operator', 'Verify incidents and dispatch teams', 'radio'],
    ['RESCUE_TEAM', 'Rescue team', 'Respond to assigned incidents', 'truck'],
    ['ADMIN', 'Administrator', 'Manage users, teams and audit logs', 'shield-check'],
];

/**
 * Account-type picker for the sign-in and sign-up pages. It only tells the user which portal they are using;
 * the backend always decides the real role.
 */
function roleSelector(legend, value, lockedRoles = [], lockedHint = '') {
    return `<fieldset><legend class="legend">${esc(legend)}</legend><div class="grid-2c">${ROLE_OPTIONS.map(([role, label, text, iconName]) => {
        const locked = lockedRoles.includes(role);
        const selected = value === role;
        return `<label class="choice ${locked ? 'locked' : ''} ${selected && !locked ? 'selected' : ''}" data-role-option="${role}"${locked ? ` title="${esc(lockedHint)}"` : ''}>
      <input type="radio" name="role" value="${role}" class="sr-only"${selected ? ' checked' : ''}${locked ? ' disabled' : ''}>
      ${icon(iconName, 20, 'choice-icon')}
      <span class="min-w-0"><span class="choice-title">${esc(label)}${locked ? `<span aria-label="Issued by an administrator" style="color:var(--ink-400)">${icon('lock', 12)}</span>` : ''}</span><span class="choice-text">${esc(text)}</span></span>
    </label>`;
    }).join('')}</div>${lockedRoles.length && lockedHint ? `<p class="locked-hint">${esc(lockedHint)}</p>` : ''}</fieldset>`;
}

/** The message to show after Spring Security sends the browser back to /login. */
function loginMessage(search) {
    const actual = ROLE_LABEL[search.get('actual')];
    if (search.get('error') === 'role' && actual) {
        return inlineAlert('red', esc(`This account is registered as ${actual}. Select "${actual}" to sign in.`));
    }
    if (search.get('error') === 'locked') {
        return inlineAlert('red', 'Too many sign-in attempts. Please wait a few minutes.');
    }
    if (search.has('error')) return inlineAlert('red', 'Invalid email or password.');
    if (search.has('logout')) return inlineAlert('green', 'You have been signed out.');
    if (search.has('expired')) return inlineAlert('amber', 'Your session ended. Please sign in again.');
    return '';
}

/**
 * The sign-in form is a normal HTML form posted to /login. Spring Security checks the password,
 * starts the session and redirects to the dashboard (or back here with ?error).
 */
export function loginPage(ctx) {
    if (ctx.user) {
        ctx.navigate('/app/dashboard', { replace: true });
        return;
    }
    const roleParam = ctx.search.get('role');
    let role = ROLES.includes(roleParam) ? roleParam : 'CITIZEN';

    ctx.root.innerHTML = authLayout(`Sign in as ${esc(ROLE_LABEL[role])}`, 'Choose your account type, then enter your credentials.', `
    <form method="post" action="/login" novalidate class="space-y-4" data-form>
      <input type="hidden" name="_csrf" value="${esc(csrf().token)}">
      <div data-error>${loginMessage(ctx.search)}</div>
      ${roleSelector('I am signing in as', role)}
      ${field({ label: 'Email', id: 'email', required: true, control: '<input id="email" name="email" type="email" class="input" autocomplete="email">' })}
      ${field({ label: 'Password', id: 'password', required: true, control: passwordInput('password', 'password', 'current-password') })}
      ${button(`<span data-submit-label>Sign in as ${esc(ROLE_LABEL[role])}</span>`, { type: 'submit', iconName: 'log-in', cls: 'btn-block' })}
    </form>
    <p class="auth-foot" data-foot></p>`);

    const form = ctx.root.querySelector('[data-form]');
    wirePasswordToggles(ctx.root);

    const updateRole = () => {
        ctx.root.querySelector('[data-title]').textContent = `Sign in as ${ROLE_LABEL[role]}`;
        ctx.root.querySelector('[data-submit-label]').textContent = `Sign in as ${ROLE_LABEL[role]}`;
        ctx.root.querySelectorAll('[data-role-option]').forEach((l) => l.classList.toggle('selected', l.dataset.roleOption === role));
        ctx.root.querySelector('[data-foot]').innerHTML = role === 'CITIZEN'
            ? 'New to RAPIDRESQ? <a href="/register" class="link">Create a citizen account</a>'
            : `${esc(ROLE_LABEL[role])} accounts are issued by an administrator.`;
    };
    updateRole();

    form.addEventListener('change', (e) => {
        if (e.target.name !== 'role') return;
        role = e.target.value;
        form.querySelector('[data-error]').innerHTML = '';
        ctx.replaceQuery(new URLSearchParams({ role }));
        updateRole();
    });

    form.addEventListener('submit', (e) => {
        const ok = showErrors(form, {
            email: EMAIL_RE.test(form.email.value.trim()) ? '' : 'Enter a valid email address',
            password: form.password.value ? '' : 'Password is required',
        });
        if (!ok) {
            e.preventDefault(); // stay on the page and show the field errors
            return;
        }
        setBusy(form.querySelector('[type=submit]')); // the browser now posts the form to /login
    });
}

export function registerPage(ctx) {
    if (ctx.user) {
        ctx.navigate('/app/dashboard', { replace: true });
        return;
    }
    ctx.root.innerHTML = authLayout('Create a citizen account', 'Report emergencies and follow their progress.', `
    <form novalidate class="space-y-4" data-form>
      <div data-error></div>
      ${roleSelector('I am signing up as', 'CITIZEN', ['OPERATOR', 'RESCUE_TEAM', 'ADMIN'], 'Operator, rescue team and administrator accounts are created by an administrator under Users & roles. Ask your administrator for access, then sign in with that account type.')}
      ${field({ label: 'Full name', id: 'fullName', required: true, control: '<input id="fullName" name="fullName" class="input" autocomplete="name">' })}
      ${field({ label: 'Email', id: 'email', required: true, control: '<input id="email" name="email" type="email" class="input" autocomplete="email">' })}
      ${field({ label: 'Phone', id: 'phone', hint: 'Optional — helps operators call back.', control: '<input id="phone" name="phone" type="tel" class="input" autocomplete="tel">' })}
      ${field({ label: 'Password', id: 'password', required: true, hint: 'At least 8 characters with a letter and a digit.', control: passwordInput('password', 'password', 'new-password') })}
      ${field({ label: 'Confirm password', id: 'confirmPassword', required: true, control: passwordInput('confirmPassword', 'confirmPassword', 'new-password') })}
      ${button('Create account', { type: 'submit', iconName: 'user-plus', cls: 'btn-block' })}
    </form>
    <p class="auth-foot">Already registered? <a href="/login" class="link">Sign in</a></p>`);

    const form = ctx.root.querySelector('[data-form]');
    wirePasswordToggles(ctx.root);

    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        const v = {
            fullName: form.fullName.value.trim(),
            email: form.email.value.trim(),
            phone: form.phone.value.trim(),
            password: form.password.value,
            confirmPassword: form.confirmPassword.value,
        };
        const ok = showErrors(form, {
            fullName: v.fullName.length < 2 ? 'Enter your full name' : v.fullName.length > 100 ? 'At most 100 characters' : '',
            email: !EMAIL_RE.test(v.email) ? 'Enter a valid email address' : v.email.length > 160 ? 'At most 160 characters' : '',
            phone: PHONE_RE.test(v.phone) ? '' : 'Enter a valid phone number',
            password: passwordProblem(v.password),
            confirmPassword: v.password === v.confirmPassword ? '' : 'Passwords do not match',
        });
        if (!ok) return;
        form.querySelector('[data-error]').innerHTML = '';
        const restore = setBusy(form.querySelector('[type=submit]'));
        try {
            await authApi.register({ fullName: v.fullName, email: v.email, password: v.password, phone: v.phone || undefined });
            authApi.login(v.email, v.password, 'CITIZEN'); // sign the new citizen in straight away
        } catch (err) {
            restore();
            if (err.code === 'EMAIL_IN_USE') {
                showErrors(form, { email: err.message });
            } else {
                const fieldErrors = Object.fromEntries((err.fieldErrors ?? []).map((f) => [f.field, f.message]));
                showErrors(form, fieldErrors);
                form.querySelector('[data-error]').innerHTML = inlineAlert('red', esc(err.message));
            }
        }
    });
}

/*
 * Single HTTP client for the whole app. The browser is signed in through a session cookie, which it sends
 * automatically; every request that changes data also carries the page's CSRF token.
 */
const API_BASE = '/api/v1';

/** The CSRF token Spring printed into the page (see index.html). */
export function csrf() {
    const meta = (name) => document.querySelector(`meta[name="${name}"]`)?.getAttribute('content') ?? '';
    return { header: meta('_csrf_header') || 'X-CSRF-TOKEN', token: meta('_csrf') };
}

/** Posts a real HTML form (used for sign-in and sign-out, which Spring Security handles itself). */
export function submitForm(action, fields) {
    const form = document.createElement('form');
    form.method = 'post';
    form.action = action;
    Object.entries({ ...fields, _csrf: csrf().token }).forEach(([name, value]) => {
        const input = document.createElement('input');
        input.type = 'hidden';
        input.name = name;
        input.value = value;
        form.appendChild(input);
    });
    document.body.appendChild(form);
    form.submit();
}

export class ApiError extends Error {
    constructor(status, code, message, fieldErrors = []) {
        super(message);
        this.status = status;
        this.code = code;
        this.fieldErrors = fieldErrors;
    }
}

let sessionListener = null;

/** The app shell registers here to be told when the server rejects the session. */
export function onSessionInvalid(listener) {
    sessionListener = listener;
}

function queryString(params = {}) {
    const search = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
        if (value === undefined || value === null || value === '') return;
        // Spring expects repeated params (status=A&status=B) for lists.
        if (Array.isArray(value)) value.forEach((v) => search.append(key, String(v)));
        else search.append(key, String(value));
    });
    const text = search.toString();
    return text ? `?${text}` : '';
}

async function request(method, path, { body, params } = {}) {
    const headers = { Accept: 'application/json' };
    if (method !== 'GET') {
        const { header, token } = csrf();
        headers[header] = token;
    }
    if (body !== undefined) headers['Content-Type'] = 'application/json';

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15000);
    let response;
    try {
        response = await fetch(API_BASE + path + queryString(params), {
            method,
            headers,
            body: body === undefined ? undefined : JSON.stringify(body),
            signal: controller.signal,
        });
    } catch {
        throw new ApiError(0, 'NETWORK_ERROR', 'Cannot reach the RAPIDRESQ server. Check your connection and try again.');
    } finally {
        clearTimeout(timer);
    }

    const data = response.status === 204 ? null : await response.json().catch(() => null);
    if (!response.ok) {
        const code = data?.code ?? `HTTP_${response.status}`;
        if (response.status === 401) {
            sessionListener?.();
        }
        throw new ApiError(response.status, code, data?.message ?? 'The request failed. Please try again.', data?.fieldErrors ?? []);
    }
    return data;
}

const get = (path, params) => request('GET', path, { params });
const post = (path, body) => request('POST', path, { body });
const put = (path, body) => request('PUT', path, { body });
const patch = (path, body) => request('PATCH', path, { body });

/** Human-readable message, including the field errors when validation failed. */
export function errorMessage(error) {
    if (!(error instanceof ApiError)) return 'An unexpected error occurred.';
    if (error.fieldErrors.length > 0) {
        return `${error.message}: ${error.fieldErrors.map((f) => `${f.field} ${f.message}`).join('; ')}`;
    }
    return error.message;
}

export const authApi = {
    register: (body) => post('/auth/register', body),
    me: () => get('/auth/me'),
    /** `role` is the account type picked on the sign-in page; the server checks it against the account. */
    login: (email, password, role) => submitForm('/login', { email, password, role }),
    logout: () => submitForm('/logout', {}),
};

export const profileApi = {
    update: (body) => put('/users/me', body),
    changePassword: (body) => put('/users/me/password', body),
};

export const incidentApi = {
    search: (query) => get('/incidents', query),
    get: (id) => get(`/incidents/${id}`),
    create: (body) => post('/incidents', body),
    changeStatus: (id, status, reason) => post(`/incidents/${id}/status`, { status, reason }),
};

export const assignmentApi = {
    list: (params) => get('/assignments', params),
    assign: (body) => post('/assignments', body),
    acknowledge: (id) => post(`/assignments/${id}/acknowledge`),
    start: (id) => post(`/assignments/${id}/start`),
    resolve: (id, resolutionNotes) => post(`/assignments/${id}/resolve`, { resolutionNotes }),
};

export const teamApi = {
    list: (params = {}) => get('/rescue-teams', params),
    mine: () => get('/rescue-teams/mine'),
    create: (body) => post('/rescue-teams', body),
    update: (id, body) => put(`/rescue-teams/${id}`, body),
    setAvailability: (id, availability) => patch(`/rescue-teams/${id}/availability`, { availability }),
    members: (id) => get(`/rescue-teams/${id}/members`),
    history: (id, page = 0, size = 10) => get(`/rescue-teams/${id}/assignments`, { page, size }),
};

export const userApi = {
    search: (params) => get('/users', params),
    create: (body) => post('/users', body),
    update: (id, body) => put(`/users/${id}`, body),
    setActive: (id, active) => patch(`/users/${id}/status`, { active }),
};

export const notificationApi = {
    list: (params) => get('/notifications', params),
    markRead: (id) => patch(`/notifications/${id}/read`),
};

export const dashboardApi = {
    citizen: () => get('/dashboard/citizen'),
    operator: () => get('/dashboard/operator'),
    rescueTeam: () => get('/dashboard/rescue-team'),
};

export const monitoringApi = {
    heartbeat: () => post('/monitoring/heartbeat'),
};

export const auditApi = {
    search: (params) => get('/audit-logs', params),
};

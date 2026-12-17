// SpendSense AI - Core API, Formatting, Auth & Theme Utilities
const STORAGE_KEYS = {
  TOKEN: 'spendsense_token',
  USER: 'spendsense_user',
  THEME: 'spendsense_theme',
  API_BASE: 'spendsense_api_base'
};

const API_BASE = (() => {
  const params = new URLSearchParams(window.location.search);
  const queryApi = params.get('api');
  if (queryApi && /^https?:\/\//i.test(queryApi.trim())) {
    const cleaned = queryApi.trim().replace(/\/+$/, '');
    localStorage.setItem(STORAGE_KEYS.API_BASE, cleaned);
    return cleaned;
  }

  const metaApi = document.querySelector('meta[name="spendsense-api-base"]')?.content?.trim();
  if (metaApi) return metaApi.replace(/\/+$/, '');

  const savedApi = localStorage.getItem(STORAGE_KEYS.API_BASE);
  if (savedApi && /^https?:\/\//i.test(savedApi)) {
    return savedApi.replace(/\/+$/, '');
  }

  if (window.location.port === '8080' || window.location.protocol === 'https:') {
    return '/api';
  }
  return 'http://localhost:8080/api';
})();

function getToken() {
  return localStorage.getItem(STORAGE_KEYS.TOKEN);
}

function setAuthSession(token, user) {
  localStorage.setItem(STORAGE_KEYS.TOKEN, token);
  localStorage.setItem(STORAGE_KEYS.USER, JSON.stringify(user));
}

function getCurrentUser() {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS.USER);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function clearAuthSession() {
  localStorage.removeItem(STORAGE_KEYS.TOKEN);
  localStorage.removeItem(STORAGE_KEYS.USER);
}

function requireAuth() {
  if (!getToken()) {
    window.location.href = 'login.html';
    return false;
  }
  return true;
}

function applySavedTheme() {
  const saved = localStorage.getItem(STORAGE_KEYS.THEME) || 'dark';
  document.documentElement.setAttribute('data-theme', saved);
  return saved;
}

function toggleTheme() {
  const current = document.documentElement.getAttribute('data-theme') || 'dark';
  const next = current === 'dark' ? 'light' : 'dark';
  document.documentElement.setAttribute('data-theme', next);
  localStorage.setItem(STORAGE_KEYS.THEME, next);
  return next;
}

function formatINR(value) {
  const num = Number(value || 0);
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    maximumFractionDigits: 2
  }).format(num);
}

function formatDate(dateStr) {
  if (!dateStr) return '—';
  const d = new Date(dateStr);
  if (Number.isNaN(d.getTime())) return dateStr;
  return d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
}

function escapeHtml(str) {
  if (str === null || str === undefined) return '';
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function ensureToastContainer() {
  let container = document.getElementById('toastContainer');
  if (!container) {
    container = document.createElement('div');
    container.id = 'toastContainer';
    container.className = 'toast-container';
    document.body.appendChild(container);
  }
  return container;
}

function showToast(message, type = 'info', duration = 3800) {
  const container = ensureToastContainer();
  const toast = document.createElement('div');
  toast.className = `toast ${type}`;
  toast.innerHTML = `<span>${escapeHtml(message)}</span><button type="button" style="background:none;border:none;color:var(--text-muted);cursor:pointer;font-size:1.1rem;" aria-label="Close">&times;</button>`;
  toast.querySelector('button').onclick = () => toast.remove();
  container.appendChild(toast);
  setTimeout(() => {
    if (toast.parentNode) toast.remove();
  }, duration);
}

async function apiRequest(path, options = {}) {
  const token = getToken();
  const headers = new Headers(options.headers || {});
  const isFormData = options.body instanceof FormData;

  if (!isFormData && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers
  });

  if (response.status === 401 && !options.skipAuthRedirect) {
    clearAuthSession();
    window.location.href = 'login.html';
    throw new Error('Session expired. Please sign in again.');
  }

  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = { message: text };
    }
  }

  if (!response.ok) {
    let msg = data?.message || `Request failed (${response.status})`;
    if (response.status === 404 && API_BASE === '/api' && !['localhost', '127.0.0.1'].includes(window.location.hostname)) {
      msg = 'Backend API not connected. Deploy the Spring Boot backend (Render/Railway) and open this site once with ?api=https://your-backend-url/api.';
    }
    if (data?.validationErrors) {
      const firstErr = Object.values(data.validationErrors)[0];
      if (firstErr) msg = firstErr;
    }
    const err = new Error(msg);
    err.status = response.status;
    err.payload = data;
    throw err;
  }

  return data;
}

applySavedTheme();

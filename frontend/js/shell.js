// SpendSense AI - Shared Responsive App Shell (Sidebar, Topbar, Notifications, Theme)
const NAV_ITEMS = [
  { href: 'dashboard.html', label: 'Dashboard', section: 'OVERVIEW', icon: '<rect x="3" y="3" width="7" height="9" rx="2"/><rect x="14" y="3" width="7" height="5" rx="2"/><rect x="14" y="12" width="7" height="9" rx="2"/><rect x="3" y="16" width="7" height="5" rx="2"/>' },
  { href: 'transactions.html', label: 'Transactions', section: 'OVERVIEW', icon: '<path d="M3 7h18M6 12h12M9 17h6"/>' },
  { href: 'receipt-scanner.html', label: 'Receipt Scanner', section: 'AI TOOLS', icon: '<path d="M4 7V5a2 2 0 0 1 2-2h2M16 3h2a2 2 0 0 1 2 2v2M4 17v2a2 2 0 0 0 2 2h2M16 21h2a2 2 0 0 0 2-2v-2"/><rect x="7" y="7" width="10" height="10" rx="2"/>' },
  { href: 'chatbot.html', label: 'AI Assistant', section: 'AI TOOLS', icon: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>' },
  { href: 'savings.html', label: 'Savings & Budgets', section: 'PLANNING', icon: '<path d="M12 2v20M17 5H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6"/>' },
  { href: 'groups.html', label: 'Group Splitter', section: 'PLANNING', icon: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>' },
  { href: 'profile.html', label: 'Profile & Alerts', section: 'ACCOUNT', icon: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>' }
];

function svgIcon(inner) {
  return `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${inner}</svg>`;
}

function initAppShell(pageTitle) {
  if (!requireAuth()) return false;

  const user = getCurrentUser() || { fullName: 'User', email: '' };
  const currentFile = window.location.pathname.split('/').pop() || 'dashboard.html';
  const initials = (user.fullName || 'U').split(' ').map(s => s[0]).join('').slice(0, 2).toUpperCase();

  let navHtml = '';
  let lastSection = '';
  for (const item of NAV_ITEMS) {
    if (item.section !== lastSection) {
      navHtml += `<div class="nav-section-label">${item.section}</div>`;
      lastSection = item.section;
    }
    const activeClass = currentFile === item.href ? 'active' : '';
    navHtml += `<a class="nav-link ${activeClass}" href="${item.href}">${svgIcon(item.icon)}<span>${item.label}</span></a>`;
  }

  const sidebarEl = document.getElementById('appSidebar');
  if (sidebarEl) {
    sidebarEl.innerHTML = `
      <div class="sidebar-brand">
        <img src="assets/logo.svg" alt="SpendSense AI"/>
        <div>
          <div class="brand-title">SpendSense AI</div>
          <div class="brand-sub">Smart Money Intelligence</div>
        </div>
      </div>
      <nav class="sidebar-nav">${navHtml}</nav>
      <div class="sidebar-footer">
        <div class="user-mini-card">
          <div class="avatar-circle">${escapeHtml(initials)}</div>
          <div style="min-width:0;flex:1;">
            <div style="font-weight:700;font-size:0.86rem;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(user.fullName || 'Member')}</div>
            <div style="font-size:0.74rem;color:var(--text-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(user.email || '')}</div>
          </div>
        </div>
        <button id="logoutBtn" class="btn btn-secondary btn-sm" style="width:100%;">Sign Out</button>
      </div>
    `;
  }

  const topbarEl = document.getElementById('appTopbar');
  if (topbarEl) {
    const theme = document.documentElement.getAttribute('data-theme') || 'dark';
    topbarEl.innerHTML = `
      <div class="topbar-left">
        <button id="mobileMenuBtn" class="icon-btn mobile-menu-btn" aria-label="Open menu">
          ${svgIcon('<line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/>')}
        </button>
        <h1 class="topbar-title">${escapeHtml(pageTitle)}</h1>
      </div>
      <div class="topbar-actions">
        <button id="themeToggleBtn" class="icon-btn" title="Toggle Dark/Light Theme" aria-label="Toggle theme">
          <span id="themeIcon">${theme === 'dark' ? '☀️' : '🌙'}</span>
        </button>
        <div class="notif-wrapper">
          <button id="notifBellBtn" class="icon-btn" title="Notifications" aria-label="Notifications">
            ${svgIcon('<path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/>')}
            <span id="notifBadge" class="notif-badge">0</span>
          </button>
          <div id="notifDropdown" class="notif-dropdown">
            <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;">
              <strong style="font-size:0.92rem;">Alerts &amp; Insights</strong>
              <button id="markAllReadBtn" class="btn btn-secondary btn-sm">Mark all read</button>
            </div>
            <div id="notifList" style="display:flex;flex-direction:column;gap:8px;">
              <div style="color:var(--text-muted);font-size:0.84rem;">Loading alerts...</div>
            </div>
          </div>
        </div>
      </div>
    `;
  }

  const overlay = document.getElementById('sidebarOverlay');
  const mobileBtn = document.getElementById('mobileMenuBtn');
  if (mobileBtn && sidebarEl && overlay) {
    mobileBtn.onclick = () => {
      sidebarEl.classList.add('open');
      overlay.classList.add('open');
    };
    overlay.onclick = () => {
      sidebarEl.classList.remove('open');
      overlay.classList.remove('open');
    };
  }

  const themeBtn = document.getElementById('themeToggleBtn');
  if (themeBtn) {
    themeBtn.onclick = () => {
      const next = toggleTheme();
      const icon = document.getElementById('themeIcon');
      if (icon) icon.textContent = next === 'dark' ? '☀️' : '🌙';
      window.dispatchEvent(new CustomEvent('themechange', { detail: next }));
    };
  }

  const logoutBtn = document.getElementById('logoutBtn');
  if (logoutBtn) {
    logoutBtn.onclick = async () => {
      try {
        await apiRequest('/auth/logout', { method: 'POST', skipAuthRedirect: true });
      } catch {
        // ignore network error on stateless logout
      }
      clearAuthSession();
      window.location.href = 'login.html';
    };
  }

  const bellBtn = document.getElementById('notifBellBtn');
  const dropdown = document.getElementById('notifDropdown');
  if (bellBtn && dropdown) {
    bellBtn.onclick = (e) => {
      e.stopPropagation();
      dropdown.classList.toggle('open');
      if (dropdown.classList.contains('open')) loadShellNotifications();
    };
    document.addEventListener('click', (e) => {
      if (!dropdown.contains(e.target) && e.target !== bellBtn) {
        dropdown.classList.remove('open');
      }
    });
  }

  const markAllBtn = document.getElementById('markAllReadBtn');
  if (markAllBtn) {
    markAllBtn.onclick = async () => {
      try {
        await apiRequest('/notifications/read-all', { method: 'PUT' });
        loadShellNotifications();
        showToast('All notifications marked as read', 'success');
      } catch (err) {
        showToast(err.message, 'error');
      }
    };
  }

  loadShellNotifications();
  return true;
}

async function loadShellNotifications() {
  const badge = document.getElementById('notifBadge');
  const list = document.getElementById('notifList');
  if (!badge && !list) return;
  try {
    const data = await apiRequest('/notifications');
    const items = data?.notifications || [];
    const unread = data?.unreadCount || 0;
    if (badge) {
      badge.textContent = unread > 9 ? '9+' : String(unread);
      badge.classList.toggle('visible', unread > 0);
    }
    if (list) {
      if (!items.length) {
        list.innerHTML = `<div style="color:var(--text-muted);font-size:0.84rem;padding:12px 0;text-align:center;">No alerts yet. Your spending looks calm!</div>`;
      } else {
        list.innerHTML = items.slice(0, 8).map(n => `
          <div style="padding:10px;border-radius:10px;background:${n.read ? 'transparent' : 'var(--bg-hover)'};border:1px solid var(--border);cursor:pointer;" onclick="markNotifRead(${n.id})">
            <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;">
              <strong style="font-size:0.82rem;">${escapeHtml(n.title)}</strong>
              <span class="badge ${n.severity === 'ALERT' ? 'badge-danger' : n.severity === 'WARNING' ? 'badge-warning' : n.severity === 'SUCCESS' ? 'badge-success' : 'badge-info'}">${escapeHtml(n.severity)}</span>
            </div>
            <p style="margin:4px 0 0;font-size:0.79rem;color:var(--text-secondary);line-height:1.4;">${escapeHtml(n.message)}</p>
          </div>
        `).join('');
      }
    }
  } catch {
    // Silent before notifications endpoint or if offline
  }
}

async function markNotifRead(id) {
  try {
    await apiRequest(`/notifications/${id}/read`, { method: 'PUT' });
    loadShellNotifications();
  } catch {
    // ignore
  }
}

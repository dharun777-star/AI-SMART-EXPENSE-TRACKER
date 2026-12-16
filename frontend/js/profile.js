// SpendSense AI - Profile, Password Update, Financial Health Breakdown & Notification Center
(function () {
  if (!initAppShell('Profile & Alerts')) return;

  async function loadProfile() {
    try {
      const p = await apiRequest('/profile');
      document.getElementById('pFullName').value = p.fullName || '';
      document.getElementById('pEmail').value = p.email || '';
      document.getElementById('pRole').value = p.userRole || 'STUDENT';
      document.getElementById('pIncomeGoal').value = p.monthlyIncomeGoal ?? 0;
      document.getElementById('pBudgetLimit').value = p.monthlyBudgetLimit ?? 0;
      document.getElementById('profileRoleBadge').textContent = p.userRole || 'STUDENT';
      localStorage.setItem(STORAGE_KEYS.USER, JSON.stringify(p));
    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  async function loadHealthBreakdown() {
    const box = document.getElementById('profileHealthBreakdown');
    const badge = document.getElementById('profileScoreBadge');
    try {
      const h = await apiRequest('/insights/health-score');
      badge.textContent = `${h.score} / 100 · ${h.grade}`;
      box.innerHTML = `
        <div style="padding:10px 12px;border-radius:10px;background:var(--info-bg);color:var(--info);font-size:0.82rem;">
          ${escapeHtml(h.disclaimer)}
        </div>
        ${(h.factors || []).map(f => {
          const pct = Math.round((f.score / f.maxScore) * 100);
          return `
            <div style="padding:10px 12px;border-radius:10px;background:var(--bg-hover);border:1px solid var(--border);">
              <div style="display:flex;justify-content:space-between;margin-bottom:6px;">
                <strong style="color:var(--text-primary);">${escapeHtml(f.name)}</strong>
                <span>${f.score} / ${f.maxScore}</span>
              </div>
              <div class="progress-track" style="height:8px;margin-bottom:6px;">
                <div class="progress-fill" style="width:${pct}%;"></div>
              </div>
              <div style="font-size:0.8rem;">${escapeHtml(f.explanation)}</div>
            </div>
          `;
        }).join('')}
      `;
    } catch (err) {
      box.textContent = err.message;
    }
  }

  async function loadAlerts() {
    const box = document.getElementById('profileNotifList');
    try {
      const data = await apiRequest('/notifications');
      const items = data.notifications || [];
      if (!items.length) {
        box.innerHTML = `<div class="empty-state" style="padding:20px;"><h4>No alerts</h4><p>You're all caught up.</p></div>`;
        return;
      }
      box.innerHTML = items.map(n => `
        <div style="padding:12px;border-radius:12px;background:${n.read ? 'transparent' : 'var(--bg-hover)'};border:1px solid var(--border);">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
            <strong>${escapeHtml(n.title)}</strong>
            <span class="badge ${n.severity === 'ALERT' ? 'badge-danger' : n.severity === 'WARNING' ? 'badge-warning' : n.severity === 'SUCCESS' ? 'badge-success' : 'badge-info'}">${escapeHtml(n.severity)}</span>
          </div>
          <p style="margin:6px 0;font-size:0.84rem;color:var(--text-secondary);">${escapeHtml(n.message)}</p>
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:0.75rem;color:var(--text-muted);">
            <span>${formatDate(n.createdAt)}</span>
            ${n.read ? '<span>Read</span>' : `<button class="btn btn-secondary btn-sm" data-read-id="${n.id}">Mark Read</button>`}
          </div>
        </div>
      `).join('');

      box.querySelectorAll('[data-read-id]').forEach(btn => {
        btn.onclick = async () => {
          await apiRequest(`/notifications/${btn.dataset.readId}/read`, { method: 'PUT' });
          loadAlerts();
          loadShellNotifications();
        };
      });
    } catch (err) {
      box.textContent = err.message;
    }
  }

  document.getElementById('profileForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const updated = await apiRequest('/profile', {
        method: 'PUT',
        body: JSON.stringify({
          fullName: document.getElementById('pFullName').value.trim(),
          userRole: document.getElementById('pRole').value,
          monthlyIncomeGoal: Number(document.getElementById('pIncomeGoal').value || 0),
          monthlyBudgetLimit: Number(document.getElementById('pBudgetLimit').value || 0)
        })
      });
      localStorage.setItem(STORAGE_KEYS.USER, JSON.stringify(updated));
      document.getElementById('profileRoleBadge').textContent = updated.userRole;
      showToast('Profile saved!', 'success');
      loadHealthBreakdown();
      loadAlerts();
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('changePasswordForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const res = await apiRequest('/profile/password', {
        method: 'PUT',
        body: JSON.stringify({
          currentPassword: document.getElementById('curPassword').value,
          newPassword: document.getElementById('nxtPassword').value
        })
      });
      document.getElementById('changePasswordForm').reset();
      showToast(res.message || 'Password updated', 'success');
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('refreshNotifsBtn').onclick = loadAlerts;

  loadProfile();
  loadHealthBreakdown();
  loadAlerts();
})();

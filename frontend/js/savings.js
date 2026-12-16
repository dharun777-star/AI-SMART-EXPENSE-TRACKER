// SpendSense AI - Savings Challenges, Monthly Budgets & Subscription Leak Detector
(function () {
  if (!initAppShell('Savings & Budgets')) return;

  const goalModal = document.getElementById('goalModal');
  const contribModal = document.getElementById('contribModal');
  const budgetModal = document.getElementById('budgetModal');

  document.getElementById('openGoalModalBtn').onclick = () => {
    document.getElementById('goalForm').reset();
    const nextMonth = new Date();
    nextMonth.setMonth(nextMonth.getMonth() + 2);
    document.getElementById('gDate').value = nextMonth.toISOString().slice(0, 10);
    goalModal.classList.add('open');
  };
  document.getElementById('closeGoalModalBtn').onclick = () => goalModal.classList.remove('open');
  document.getElementById('closeContribModalBtn').onclick = () => contribModal.classList.remove('open');
  document.getElementById('openBudgetModalBtn').onclick = () => budgetModal.classList.add('open');
  document.getElementById('closeBudgetModalBtn').onclick = () => budgetModal.classList.remove('open');

  async function loadGoals() {
    const grid = document.getElementById('savingsGoalsGrid');
    try {
      const goals = await apiRequest('/savings');
      if (!goals.length) {
        grid.innerHTML = `<div class="card" style="grid-column:1/-1;"><div class="empty-state"><h4>No savings goals yet</h4><p>Create your first savings challenge (e.g. Save ₹5,000) to track progress with animated bars.</p></div></div>`;
        return;
      }
      grid.innerHTML = goals.map(g => {
        const completed = g.status === 'COMPLETED';
        return `
          <div class="card card-hover">
            <div class="card-header" style="margin-bottom:10px;">
              <div>
                <h4 style="margin:0;font-size:1.05rem;">${escapeHtml(g.title)}</h4>
                <div style="font-size:0.78rem;color:var(--text-secondary);">Target: ${formatDate(g.targetDate)}</div>
              </div>
              <span class="badge ${completed ? 'badge-success' : 'badge-purple'}">${escapeHtml(g.status)}</span>
            </div>
            <div style="display:flex;justify-content:space-between;font-size:0.86rem;margin-bottom:8px;">
              <span>Saved: <strong>${formatINR(g.currentAmount)}</strong></span>
              <span>Goal: <strong>${formatINR(g.targetAmount)}</strong></span>
            </div>
            <div class="progress-track" style="height:12px;">
              <div class="progress-fill ${completed ? 'success' : ''}" style="width:${g.percentageCompleted}%;"></div>
            </div>
            <div style="display:flex;justify-content:space-between;margin-top:8px;font-size:0.78rem;color:var(--text-secondary);">
              <span>Remaining: ${formatINR(g.remainingAmount)}</span>
              <span>${g.percentageCompleted}% · ${formatINR(g.dailyRequiredAmount)}/day</span>
            </div>
            <div style="display:flex;gap:8px;margin-top:14px;">
              <button class="btn btn-primary btn-sm" style="flex:1;" data-contrib="${g.id}" data-title="${escapeHtml(g.title)}">+ Add Savings</button>
              <button class="btn btn-danger btn-sm" data-del-goal="${g.id}">Delete</button>
            </div>
          </div>
        `;
      }).join('');

      grid.querySelectorAll('[data-contrib]').forEach(btn => {
        btn.onclick = () => {
          document.getElementById('contribGoalId').value = btn.dataset.contrib;
          document.getElementById('contribTitle').textContent = `Add to ${btn.dataset.title}`;
          document.getElementById('contribAmount').value = '';
          contribModal.classList.add('open');
        };
      });

      grid.querySelectorAll('[data-del-goal]').forEach(btn => {
        btn.onclick = async () => {
          if (!confirm('Delete this savings goal?')) return;
          try {
            await apiRequest(`/savings/${btn.dataset.delGoal}`, { method: 'DELETE' });
            showToast('Savings goal deleted', 'success');
            loadAll();
          } catch (err) {
            showToast(err.message, 'error');
          }
        };
      });
    } catch (err) {
      grid.innerHTML = `<div class="card"><div class="empty-state"><p>${escapeHtml(err.message)}</p></div></div>`;
    }
  }

  async function loadSuggestions() {
    const box = document.getElementById('savingsSuggestionsBox');
    try {
      const res = await apiRequest('/savings/suggestions');
      const challenges = (res.dailyChallenges || []).map(c =>
        `<div style="padding:10px 12px;border-radius:10px;background:var(--bg-hover);border:1px solid var(--border);">🔥 ${escapeHtml(c)}</div>`
      ).join('');
      const tips = (res.personalizedSuggestions || []).map(s =>
        `<div style="padding:10px 12px;border-radius:10px;background:var(--bg-hover);border:1px solid var(--border);">💡 ${escapeHtml(s)}</div>`
      ).join('');
      box.innerHTML = challenges + tips;
    } catch (err) {
      box.textContent = err.message;
    }
  }

  async function loadBudgets() {
    const box = document.getElementById('budgetsList');
    try {
      const budgets = await apiRequest('/budgets');
      if (!budgets.length) {
        box.innerHTML = `<div class="empty-state" style="grid-column:1/-1;"><h4>No monthly budgets configured</h4><p>Click "+ Set Budget" to cap overall or category spending.</p></div>`;
        return;
      }
      box.innerHTML = budgets.map(b => `
        <div style="padding:14px;border-radius:14px;background:var(--bg-hover);border:1px solid var(--border);">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
            <strong>${escapeHtml(b.categoryName)}</strong>
            <span class="badge ${b.exceeded ? 'badge-danger' : b.percentageUsed >= 80 ? 'badge-warning' : 'badge-success'}">${b.percentageUsed}%</span>
          </div>
          <div style="font-size:0.84rem;color:var(--text-secondary);margin-bottom:8px;">
            ${formatINR(b.spentAmount)} of ${formatINR(b.amountLimit)}
          </div>
          <div class="progress-track">
            <div class="progress-fill ${b.exceeded ? 'danger' : b.percentageUsed >= 80 ? 'warning' : 'success'}" style="width:${Math.min(100, b.percentageUsed)}%;"></div>
          </div>
          <div style="display:flex;justify-content:space-between;align-items:center;margin-top:8px;font-size:0.78rem;color:var(--text-muted);">
            <span>${b.remainingAmount >= 0 ? 'Left: ' + formatINR(b.remainingAmount) : 'Over by ' + formatINR(Math.abs(b.remainingAmount))}</span>
            <button class="btn btn-danger btn-sm" data-del-budget="${b.id}">Remove</button>
          </div>
        </div>
      `).join('');

      box.querySelectorAll('[data-del-budget]').forEach(btn => {
        btn.onclick = async () => {
          try {
            await apiRequest(`/budgets/${btn.dataset.delBudget}`, { method: 'DELETE' });
            showToast('Budget removed', 'success');
            loadBudgets();
          } catch (err) {
            showToast(err.message, 'error');
          }
        };
      });
    } catch (err) {
      box.innerHTML = `<div class="empty-state"><p>${escapeHtml(err.message)}</p></div>`;
    }
  }

  async function loadSubscriptions() {
    const listEl = document.getElementById('subscriptionsList');
    const costBadge = document.getElementById('monthlySubCostBadge');
    try {
      const res = await apiRequest('/subscriptions');
      costBadge.textContent = `Est. ${formatINR(res.totalEstimatedMonthlyCost)} / mo`;
      const items = res.subscriptions || [];
      if (!items.length) {
        listEl.innerHTML = `<div class="empty-state" style="padding:20px;"><h4>No recurring subscriptions detected yet</h4><p>Mark recurring charges or log repeated merchant payments to detect potential subscription leaks.</p></div>`;
        return;
      }
      listEl.innerHTML = items.map(s => `
        <div style="display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:12px;padding:12px 14px;border-radius:12px;background:var(--bg-hover);border:1px solid var(--border);">
          <div>
            <div style="font-weight:700;">${escapeHtml(s.name)}
              <span class="badge ${s.status === 'CONFIRMED' ? 'badge-success' : s.status === 'DISMISSED' ? 'badge-danger' : 'badge-warning'}" style="margin-left:6px;">${escapeHtml(s.status)}</span>
            </div>
            <div style="font-size:0.82rem;color:var(--text-secondary);margin-top:3px;">
              ${formatINR(s.amount)} (${escapeHtml(s.billingFrequency)}) · Est. ${formatINR(s.estimatedMonthlyCost)}/mo · Last seen ${formatDate(s.lastDetectedDate)}
            </div>
          </div>
          <div style="display:flex;gap:8px;">
            <button class="btn btn-secondary btn-sm" data-sub-id="${s.id}" data-sub-status="CONFIRMED">Confirm</button>
            <button class="btn btn-danger btn-sm" data-sub-id="${s.id}" data-sub-status="DISMISSED">Dismiss</button>
          </div>
        </div>
      `).join('');

      listEl.querySelectorAll('[data-sub-id]').forEach(btn => {
        btn.onclick = async () => {
          try {
            await apiRequest(`/subscriptions/${btn.dataset.subId}/status`, {
              method: 'PUT',
              body: JSON.stringify({ status: btn.dataset.subStatus })
            });
            showToast(`Subscription marked ${btn.dataset.subStatus.toLowerCase()}`, 'success');
            loadSubscriptions();
          } catch (err) {
            showToast(err.message, 'error');
          }
        };
      });
    } catch (err) {
      listEl.innerHTML = `<div class="empty-state"><p>${escapeHtml(err.message)}</p></div>`;
    }
  }

  document.getElementById('goalForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      await apiRequest('/savings', {
        method: 'POST',
        body: JSON.stringify({
          title: document.getElementById('gTitle').value.trim(),
          targetAmount: Number(document.getElementById('gTarget').value),
          currentAmount: Number(document.getElementById('gCurrent').value || 0),
          targetDate: document.getElementById('gDate').value
        })
      });
      goalModal.classList.remove('open');
      showToast('Savings challenge created!', 'success');
      loadAll();
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('contribForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const id = document.getElementById('contribGoalId').value;
    try {
      await apiRequest(`/savings/${id}/contribute`, {
        method: 'POST',
        body: JSON.stringify({ amount: Number(document.getElementById('contribAmount').value) })
      });
      contribModal.classList.remove('open');
      showToast('Savings updated!', 'success');
      loadAll();
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('budgetForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      await apiRequest('/budgets', {
        method: 'POST',
        body: JSON.stringify({
          categoryName: document.getElementById('bCategory').value,
          amountLimit: Number(document.getElementById('bLimit').value)
        })
      });
      budgetModal.classList.remove('open');
      showToast('Monthly budget saved!', 'success');
      loadBudgets();
      loadShellNotifications();
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('refreshChallengeBtn').onclick = loadSuggestions;
  document.getElementById('scanSubsBtn').onclick = loadSubscriptions;

  function loadAll() {
    loadGoals();
    loadSuggestions();
    loadBudgets();
    loadSubscriptions();
    loadShellNotifications();
  }

  loadAll();
})();

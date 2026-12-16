// SpendSense AI - Dashboard Analytics, Charts, Predictor, Health Score & Quick Add
(function () {
  if (!initAppShell('Dashboard')) return;

  const user = getCurrentUser();
  if (user?.fullName) {
    document.getElementById('welcomeHeading').textContent = `Welcome back, ${user.fullName.split(' ')[0]}`;
  }

  let trendChartInstance = null;
  let categoryChartInstance = null;
  let predictionChartInstance = null;
  let activeTrendRange = 'weekly';
  let latestOverview = null;

  const quickModal = document.getElementById('quickTxModal');
  const quickForm = document.getElementById('quickTxForm');
  const txTypeEl = document.getElementById('txType');
  const emotionGroup = document.getElementById('emotionGroup');

  function syncQuickEmotion() {
    emotionGroup.style.display = txTypeEl.value === 'EXPENSE' ? 'flex' : 'none';
  }
  txTypeEl.addEventListener('change', syncQuickEmotion);

  document.getElementById('quickAddBtn').onclick = () => {
    quickForm.reset();
    document.getElementById('txDate').value = new Date().toISOString().slice(0, 10);
    syncQuickEmotion();
    quickModal.classList.add('open');
  };
  document.getElementById('closeQuickTxBtn').onclick = () => quickModal.classList.remove('open');

  quickForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const btn = document.getElementById('saveQuickTxBtn');
    btn.disabled = true;
    try {
      await apiRequest('/transactions', {
        method: 'POST',
        body: JSON.stringify({
          type: txTypeEl.value,
          amount: Number(document.getElementById('txAmount').value),
          categoryName: document.getElementById('txCategory').value,
          transactionDate: document.getElementById('txDate').value,
          merchant: document.getElementById('txMerchant').value.trim() || null,
          description: document.getElementById('txDescription').value.trim() || null,
          emotionTag: txTypeEl.value === 'EXPENSE' ? (document.getElementById('txEmotion').value || null) : null,
          recurring: document.getElementById('txRecurring').checked,
          receiptScanned: false
        })
      });
      quickModal.classList.remove('open');
      showToast('Transaction saved!', 'success');
      await refreshDashboard();
    } catch (err) {
      showToast(err.message, 'error');
    } finally {
      btn.disabled = false;
    }
  });

  document.querySelectorAll('.trend-toggle').forEach(btn => {
    btn.onclick = () => {
      document.querySelectorAll('.trend-toggle').forEach(b => b.classList.remove('active', 'btn-primary'));
      btn.classList.add('active', 'btn-primary');
      activeTrendRange = btn.dataset.range;
      if (latestOverview) renderTrendChart(latestOverview);
    };
  });

  function getChartTextColor() {
    return document.documentElement.getAttribute('data-theme') === 'light' ? '#334155' : '#94a3b8';
  }
  function getGridColor() {
    return document.documentElement.getAttribute('data-theme') === 'light' ? 'rgba(15,23,42,0.08)' : 'rgba(148,163,184,0.12)';
  }

  function renderTrendChart(overview) {
    const ctx = document.getElementById('trendChart');
    if (!ctx) return;
    const points = activeTrendRange === 'monthly' ? (overview.monthlyTrend || []) : (overview.weeklyTrend || []);
    if (trendChartInstance) trendChartInstance.destroy();
    trendChartInstance = new Chart(ctx, {
      type: 'bar',
      data: {
        labels: points.map(p => p.label),
        datasets: [
          {
            label: 'Expenses (₹)',
            data: points.map(p => Number(p.expense || 0)),
            backgroundColor: 'rgba(139, 92, 246, 0.78)',
            borderRadius: 8
          },
          {
            label: 'Income (₹)',
            data: points.map(p => Number(p.income || 0)),
            backgroundColor: 'rgba(16, 185, 129, 0.65)',
            borderRadius: 8
          }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: { legend: { labels: { color: getChartTextColor() } } },
        scales: {
          x: { ticks: { color: getChartTextColor() }, grid: { display: false } },
          y: { ticks: { color: getChartTextColor() }, grid: { color: getGridColor() } }
        }
      }
    });
  }

  function renderCategoryChart(overview) {
    const ctx = document.getElementById('categoryChart');
    if (!ctx) return;
    const items = overview.categoryBreakdown || [];
    if (categoryChartInstance) categoryChartInstance.destroy();
    if (!items.length) {
      categoryChartInstance = new Chart(ctx, {
        type: 'doughnut',
        data: { labels: ['No Expenses Yet'], datasets: [{ data: [1], backgroundColor: ['rgba(148,163,184,0.2)'] }] },
        options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { labels: { color: getChartTextColor() } } } }
      });
      return;
    }
    const palette = ['#8b5cf6', '#06b6d4', '#f97316', '#ec4899', '#10b981', '#3b82f6', '#f59e0b', '#64748b'];
    categoryChartInstance = new Chart(ctx, {
      type: 'doughnut',
      data: {
        labels: items.map(i => `${i.category} (${i.percentage}%)`),
        datasets: [{
          data: items.map(i => Number(i.amount)),
          backgroundColor: items.map((_, idx) => palette[idx % palette.length]),
          borderWidth: 0
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        cutout: '65%',
        plugins: { legend: { position: 'bottom', labels: { color: getChartTextColor(), boxWidth: 12 } } }
      }
    });
  }

  function renderPredictionChart(pred) {
    const ctx = document.getElementById('predictionChart');
    if (!ctx) return;
    if (predictionChartInstance) predictionChartInstance.destroy();
    const series = pred?.comparisonSeries || [];
    predictionChartInstance = new Chart(ctx, {
      type: 'line',
      data: {
        labels: series.map(s => s.label),
        datasets: [
          {
            label: 'Actual Spending (₹)',
            data: series.map(s => s.actual !== null ? Number(s.actual) : null),
            borderColor: '#8b5cf6',
            backgroundColor: 'rgba(139, 92, 246, 0.18)',
            fill: true,
            tension: 0.35
          },
          {
            label: 'Estimated Trajectory (₹)',
            data: series.map(s => s.predicted !== null ? Number(s.predicted) : null),
            borderColor: '#06b6d4',
            borderDash: [6, 5],
            tension: 0.35
          }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: { legend: { labels: { color: getChartTextColor() } } },
        scales: {
          x: { ticks: { color: getChartTextColor() }, grid: { display: false } },
          y: { ticks: { color: getChartTextColor() }, grid: { color: getGridColor() } }
        }
      }
    });
  }

  function renderOverview(data) {
    latestOverview = data;
    const monthName = new Date(data.year, data.month - 1, 1).toLocaleString('en-IN', { month: 'long', year: 'numeric' });
    document.getElementById('currentPeriodLabel').textContent = `Showing live MySQL records for ${monthName}`;

    document.getElementById('kpiIncome').textContent = formatINR(data.monthlyIncome);
    document.getElementById('kpiExpense').textContent = formatINR(data.monthlyExpenses);
    const balEl = document.getElementById('kpiBalance');
    balEl.textContent = formatINR(data.remainingBalance);
    balEl.style.color = Number(data.remainingBalance) >= 0 ? 'var(--success)' : 'var(--danger)';
    document.getElementById('kpiSavings').textContent = formatINR(data.totalSavings);

    const bp = data.budgetProgress;
    const limit = Number(bp?.limit || 0);
    const spent = Number(bp?.spent || 0);
    const pct = Number(bp?.percentageUsed || 0);
    document.getElementById('budgetUsedText').textContent = `${formatINR(spent)} spent`;
    document.getElementById('budgetLimitText').textContent = limit > 0 ? `Limit: ${formatINR(limit)}` : 'No monthly limit set';
    document.getElementById('budgetRemainingText').textContent = limit > 0 ? `Remaining: ${formatINR(bp.remaining)}` : 'Set a budget to track progress';
    document.getElementById('budgetSubtitle').textContent = limit > 0
      ? (bp.exceeded ? 'Monthly budget exceeded — review discretionary spending' : 'Tracking smoothly against your monthly target')
      : 'Go to Savings & Budgets or Profile to set a monthly budget';

    const pctBadge = document.getElementById('budgetPctBadge');
    pctBadge.textContent = limit > 0 ? `${pct}%` : 'Not set';
    pctBadge.className = `badge ${pct >= 100 ? 'badge-danger' : pct >= 80 ? 'badge-warning' : 'badge-success'}`;

    const bar = document.getElementById('budgetProgressBar');
    bar.style.width = `${Math.min(100, Math.max(0, pct))}%`;
    bar.className = `progress-fill ${pct >= 100 ? 'danger' : pct >= 80 ? 'warning' : 'success'}`;

    renderTrendChart(data);
    renderCategoryChart(data);

    const recentBox = document.getElementById('recentTxList');
    const recent = data.recentTransactions || [];
    if (!recent.length) {
      recentBox.innerHTML = `<div class="empty-state" style="padding:24px 10px;"><h4>No transactions yet</h4><p>Click "+ Add Transaction" or scan a receipt to get started.</p></div>`;
    } else {
      recentBox.innerHTML = recent.map(t => `
        <div style="display:flex;justify-content:space-between;align-items:center;padding:10px 12px;border-radius:12px;background:var(--bg-hover);border:1px solid var(--border);">
          <div style="min-width:0;">
            <div style="font-weight:700;font-size:0.9rem;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(t.merchant || t.description || t.categoryName)}</div>
            <div style="font-size:0.76rem;color:var(--text-secondary);">${escapeHtml(t.categoryName)} · ${formatDate(t.transactionDate)}</div>
          </div>
          <div style="font-weight:800;font-size:0.94rem;color:${t.type === 'INCOME' ? 'var(--success)' : 'var(--text-primary)'};">
            ${t.type === 'INCOME' ? '+' : '-'}${formatINR(t.amount)}
          </div>
        </div>
      `).join('');
    }
  }

  async function loadPredictionAndHealth() {
    try {
      const pred = await apiRequest('/ai/predict');
      document.getElementById('predMonthEnd').textContent = formatINR(pred.predictedMonthEndExpenses);
      document.getElementById('predBalance').textContent = formatINR(pred.expectedRemainingBalance);
      document.getElementById('predTopCat').textContent = pred.highestSpendingCategory || '—';
      const badge = document.getElementById('predictorTrendBadge');
      badge.textContent = pred.spendingTrend || 'Stable';
      badge.className = `badge ${pred.overspendingAlert ? 'badge-warning' : 'badge-success'}`;
      document.getElementById('predictorAlertBox').innerHTML = `
        <strong>Estimate Note:</strong> ${escapeHtml(pred.summary || '')}
        ${pred.overspendingAlert ? `<div style="margin-top:6px;color:var(--warning);font-weight:600;">⚠️ ${escapeHtml(pred.overspendingAlert)}</div>` : ''}
      `;
      renderPredictionChart(pred);
    } catch {
      document.getElementById('predictorAlertBox').textContent = 'Add transactions to generate spending projections (estimates only).';
    }

    try {
      const health = await apiRequest('/insights/health-score');
      document.getElementById('healthScoreCircle').textContent = health.score;
      document.getElementById('healthScoreBadge').textContent = `${health.score} / 100 · ${health.grade}`;
      document.getElementById('healthFactorsList').innerHTML = (health.factors || []).slice(0, 4).map(f =>
        `<div><strong>${escapeHtml(f.name)}:</strong> ${f.score}/${f.maxScore} — ${escapeHtml(f.explanation)}</div>`
      ).join('');
    } catch {
      document.getElementById('healthFactorsList').textContent = 'Health score updates automatically as you log activity.';
    }
  }

  async function refreshDashboard() {
    try {
      const overview = await apiRequest('/dashboard/overview');
      renderOverview(overview);
      await Promise.all([loadPredictionAndHealth(), loadShellNotifications()]);
    } catch (err) {
      showToast(err.message || 'Failed to load dashboard', 'error');
    }
  }

  window.addEventListener('themechange', () => {
    if (latestOverview) {
      renderTrendChart(latestOverview);
      renderCategoryChart(latestOverview);
    }
  });

  refreshDashboard();
})();

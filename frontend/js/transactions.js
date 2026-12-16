// SpendSense AI - Smart Expense & Income Management
(function () {
  if (!initAppShell('Transactions')) return;

  const modal = document.getElementById('txModal');
  const form = document.getElementById('txForm');
  const tbody = document.getElementById('txTableBody');
  const mType = document.getElementById('mType');
  const mEmotionWrap = document.getElementById('mEmotionWrap');

  let cachedTransactions = [];

  function syncEmotionVisibility() {
    mEmotionWrap.style.display = mType.value === 'EXPENSE' ? 'flex' : 'none';
  }
  mType.addEventListener('change', syncEmotionVisibility);

  function openModal(tx = null) {
    document.getElementById('editTxId').value = tx ? tx.id : '';
    document.getElementById('txModalTitle').textContent = tx ? 'Edit Transaction' : 'Add Transaction';
    mType.value = tx ? tx.type : 'EXPENSE';
    document.getElementById('mAmount').value = tx ? tx.amount : '';
    document.getElementById('mCategory').value = tx ? tx.categoryName : 'Food';
    document.getElementById('mDate').value = tx ? tx.transactionDate : new Date().toISOString().slice(0, 10);
    document.getElementById('mMerchant').value = tx?.merchant || '';
    document.getElementById('mDescription').value = tx?.description || '';
    document.getElementById('mEmotion').value = tx?.emotionTag || '';
    document.getElementById('mRecurring').checked = Boolean(tx?.recurring);
    syncEmotionVisibility();
    modal.classList.add('open');
  }

  document.getElementById('addTxBtn').onclick = () => openModal(null);
  document.getElementById('closeTxModalBtn').onclick = () => modal.classList.remove('open');

  async function loadTransactions() {
    const params = new URLSearchParams();
    const type = document.getElementById('filterType').value;
    const category = document.getElementById('filterCategory').value;
    const startDate = document.getElementById('filterStartDate').value;
    const endDate = document.getElementById('filterEndDate').value;
    const keyword = document.getElementById('filterKeyword').value.trim();

    if (type) params.set('type', type);
    if (category) params.set('category', category);
    if (startDate) params.set('startDate', startDate);
    if (endDate) params.set('endDate', endDate);
    if (keyword) params.set('keyword', keyword);

    try {
      const list = await apiRequest(`/transactions?${params.toString()}`);
      cachedTransactions = list || [];
      renderTransactions(cachedTransactions);
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7"><div class="empty-state"><h4>Could not load transactions</h4><p>${escapeHtml(err.message)}</p></div></td></tr>`;
    }
  }

  function renderTransactions(list) {
    const summaryEl = document.getElementById('txCountSummary');
    const totalExpense = list.filter(t => t.type === 'EXPENSE').reduce((s, t) => s + Number(t.amount), 0);
    const totalIncome = list.filter(t => t.type === 'INCOME').reduce((s, t) => s + Number(t.amount), 0);
    summaryEl.textContent = `${list.length} records · Income: ${formatINR(totalIncome)} · Expenses: ${formatINR(totalExpense)}`;

    if (!list.length) {
      tbody.innerHTML = `<tr><td colspan="7"><div class="empty-state"><h4>No transactions match your filters</h4><p>Add a new expense or income record to start tracking.</p></div></td></tr>`;
      return;
    }

    const emotionBadge = (tag) => {
      if (!tag) return '<span style="color:var(--text-muted);">—</span>';
      const cls = tag === 'IMPULSE' ? 'badge-warning' : tag === 'NEED' ? 'badge-success' : tag === 'EMERGENCY' ? 'badge-danger' : 'badge-purple';
      return `<span class="badge ${cls}">${escapeHtml(tag)}</span>`;
    };

    tbody.innerHTML = list.map(t => `
      <tr>
        <td>${formatDate(t.transactionDate)}</td>
        <td><span class="badge badge-info">${escapeHtml(t.categoryName)}</span></td>
        <td>
          <div style="font-weight:600;">${escapeHtml(t.merchant || t.description || t.categoryName)}</div>
          ${t.description && t.merchant ? `<div style="font-size:0.78rem;color:var(--text-secondary);">${escapeHtml(t.description)}</div>` : ''}
          ${t.receiptScanned ? '<span class="badge badge-purple" style="margin-top:4px;">OCR Receipt</span>' : ''}
        </td>
        <td>${emotionBadge(t.emotionTag)}</td>
        <td><span class="badge ${t.type === 'INCOME' ? 'badge-success' : 'badge-danger'}">${escapeHtml(t.type)}</span></td>
        <td style="text-align:right;font-weight:700;color:${t.type === 'INCOME' ? 'var(--success)' : 'var(--text-primary)'};">
          ${t.type === 'INCOME' ? '+' : '-'}${formatINR(t.amount)}
        </td>
        <td style="text-align:right;">
          <button class="btn btn-secondary btn-sm" data-edit="${t.id}">Edit</button>
          <button class="btn btn-danger btn-sm" data-del="${t.id}">Delete</button>
        </td>
      </tr>
    `).join('');

    tbody.querySelectorAll('[data-edit]').forEach(btn => {
      btn.onclick = () => {
        const tx = cachedTransactions.find(x => x.id === Number(btn.dataset.edit));
        if (tx) openModal(tx);
      };
    });

    tbody.querySelectorAll('[data-del]').forEach(btn => {
      btn.onclick = async () => {
        if (!confirm('Delete this transaction?')) return;
        try {
          await apiRequest(`/transactions/${btn.dataset.del}`, { method: 'DELETE' });
          showToast('Transaction deleted', 'success');
          await Promise.all([loadTransactions(), loadEmotionalInsights(), loadShellNotifications()]);
        } catch (err) {
          showToast(err.message, 'error');
        }
      };
    });
  }

  async function loadEmotionalInsights() {
    const box = document.getElementById('emotionInsightsBody');
    const badge = document.getElementById('emotionHighlightBadge');
    try {
      const res = await apiRequest('/insights/emotional');
      if (badge) badge.textContent = res.dominantEmotion || 'Balanced';
      const breakdown = (res.breakdown || []).map(b =>
        `<span class="badge badge-purple" style="margin-right:6px;">${escapeHtml(b.emotion)}: ${formatINR(b.total)} (${b.count})</span>`
      ).join('');
      box.innerHTML = `
        <div style="margin-bottom:8px;">${breakdown || '<span style="color:var(--text-muted);">No tagged emotional purchases yet.</span>'}</div>
        <p style="margin:0;line-height:1.55;">${escapeHtml(res.supportiveMessage || '')}</p>
      `;
    } catch {
      box.textContent = 'Tag your purchases with Need, Want, Emergency, or Impulse when adding expenses to see supportive pattern insights.';
    }
  }

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const btn = document.getElementById('saveTxBtn');
    btn.disabled = true;
    const id = document.getElementById('editTxId').value;
    const payload = {
      type: mType.value,
      amount: Number(document.getElementById('mAmount').value),
      categoryName: document.getElementById('mCategory').value,
      transactionDate: document.getElementById('mDate').value,
      merchant: document.getElementById('mMerchant').value.trim() || null,
      description: document.getElementById('mDescription').value.trim() || null,
      emotionTag: mType.value === 'EXPENSE' ? (document.getElementById('mEmotion').value || null) : null,
      recurring: document.getElementById('mRecurring').checked,
      receiptScanned: false
    };

    try {
      await apiRequest(id ? `/transactions/${id}` : '/transactions', {
        method: id ? 'PUT' : 'POST',
        body: JSON.stringify(payload)
      });
      modal.classList.remove('open');
      showToast(id ? 'Transaction updated' : 'Transaction added', 'success');
      await Promise.all([loadTransactions(), loadEmotionalInsights(), loadShellNotifications()]);
    } catch (err) {
      showToast(err.message, 'error');
    } finally {
      btn.disabled = false;
    }
  });

  let searchTimer = null;
  document.getElementById('filterKeyword').addEventListener('input', () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(loadTransactions, 280);
  });
  ['filterCategory', 'filterStartDate', 'filterEndDate', 'filterType'].forEach(id => {
    document.getElementById(id).addEventListener('change', loadTransactions);
  });
  document.getElementById('clearFiltersBtn').onclick = () => {
    document.getElementById('filterKeyword').value = '';
    document.getElementById('filterCategory').value = '';
    document.getElementById('filterStartDate').value = '';
    document.getElementById('filterEndDate').value = '';
    document.getElementById('filterType').value = '';
    loadTransactions();
  };

  loadTransactions();
  loadEmotionalInsights();
})();

// SpendSense AI - Group Expense Splitter Client
(function () {
  if (!initAppShell('Group Splitter')) return;

  const groupModal = document.getElementById('groupModal');
  const memberModal = document.getElementById('memberModal');
  const expenseModal = document.getElementById('groupExpenseModal');

  let activeGroupId = null;
  let activeGroupDetail = null;

  document.getElementById('openGroupModalBtn').onclick = () => {
    document.getElementById('groupForm').reset();
    groupModal.classList.add('open');
  };
  document.getElementById('closeGroupModalBtn').onclick = () => groupModal.classList.remove('open');
  document.getElementById('openMemberModalBtn').onclick = () => {
    document.getElementById('memberForm').reset();
    memberModal.classList.add('open');
  };
  document.getElementById('closeMemberModalBtn').onclick = () => memberModal.classList.remove('open');
  document.getElementById('closeGroupExpenseBtn').onclick = () => expenseModal.classList.remove('open');

  document.getElementById('openGroupExpenseBtn').onclick = () => {
    if (!activeGroupDetail) return;
    document.getElementById('groupExpenseForm').reset();
    document.getElementById('geDate').value = new Date().toISOString().slice(0, 10);
    const paidBySel = document.getElementById('gePaidBy');
    paidBySel.innerHTML = activeGroupDetail.members.map(m =>
      `<option value="${m.id}">${escapeHtml(m.memberName)}</option>`
    ).join('');
    document.getElementById('geParticipantsList').innerHTML = activeGroupDetail.members.map(m => `
      <label style="display:flex;align-items:center;gap:6px;font-size:0.86rem;">
        <input type="checkbox" name="geParticipants" value="${m.id}" checked/> ${escapeHtml(m.memberName)}
      </label>
    `).join('');
    expenseModal.classList.add('open');
  };

  async function loadGroups(selectId = null) {
    const listEl = document.getElementById('groupsList');
    const badge = document.getElementById('groupCountBadge');
    try {
      const groups = await apiRequest('/groups');
      badge.textContent = `${groups.length} group${groups.length === 1 ? '' : 's'}`;
      if (!groups.length) {
        listEl.innerHTML = `<div style="color:var(--text-secondary);font-size:0.88rem;">No groups yet. Click "+ Create Group" to split bills with friends or roommates.</div>`;
        document.getElementById('groupDetailCard').style.display = 'none';
        return;
      }

      if (!activeGroupId || (selectId && selectId !== activeGroupId)) {
        activeGroupId = selectId || groups[0].id;
      } else if (!groups.some(g => g.id === activeGroupId)) {
        activeGroupId = groups[0].id;
      }

      listEl.innerHTML = groups.map(g => `
        <button type="button" class="btn ${g.id === activeGroupId ? 'btn-primary' : 'btn-secondary'} btn-sm" data-group-id="${g.id}">
          ${escapeHtml(g.name)} (${g.memberCount})
        </button>
      `).join('');

      listEl.querySelectorAll('[data-group-id]').forEach(btn => {
        btn.onclick = () => {
          activeGroupId = Number(btn.dataset.groupId);
          loadGroups(activeGroupId);
        };
      });

      await loadGroupDetail(activeGroupId);
    } catch (err) {
      listEl.innerHTML = `<div style="color:var(--danger);">${escapeHtml(err.message)}</div>`;
    }
  }

  async function loadGroupDetail(groupId) {
    try {
      const detail = await apiRequest(`/groups/${groupId}`);
      activeGroupDetail = detail;
      document.getElementById('groupDetailCard').style.display = 'block';
      document.getElementById('selectedGroupName').textContent = detail.name;
      document.getElementById('selectedGroupDesc').textContent = detail.description || 'Shared expense group';

      document.getElementById('groupMembersChips').innerHTML = detail.members.map(m => {
        const bal = detail.balances.find(b => b.memberId === m.id);
        const net = Number(bal?.netBalance || 0);
        const cls = net > 0 ? 'badge-success' : net < 0 ? 'badge-danger' : 'badge-info';
        const label = net > 0 ? `+${formatINR(net)}` : net < 0 ? `${formatINR(net)}` : 'Settled';
        return `<span class="badge ${cls}">${escapeHtml(m.memberName)} (${label})</span>`;
      }).join('');

      const tbody = document.getElementById('groupExpensesBody');
      if (!detail.expenses.length) {
        tbody.innerHTML = `<tr><td colspan="5"><div class="empty-state" style="padding:20px;">No shared expenses recorded yet.</div></td></tr>`;
      } else {
        tbody.innerHTML = detail.expenses.map(ex => `
          <tr>
            <td>${formatDate(ex.expenseDate)}</td>
            <td><strong>${escapeHtml(ex.title)}</strong> ${ex.settlement ? '<span class="badge badge-success">Settlement</span>' : ''}</td>
            <td>${escapeHtml(ex.paidByName)}</td>
            <td style="font-size:0.82rem;color:var(--text-secondary);">${ex.participantNames.map(escapeHtml).join(', ')}</td>
            <td style="text-align:right;">
              <strong>${formatINR(ex.amount)}</strong>
              <div style="font-size:0.75rem;color:var(--text-muted);">${formatINR(ex.perPersonShare)} / person</div>
            </td>
          </tr>
        `).join('');
      }

      const settlementsBox = document.getElementById('settlementsBox');
      if (!detail.settlements.length) {
        settlementsBox.innerHTML = `<div class="empty-state" style="padding:20px 10px;"><h4>All Settled!</h4><p>No pending balances in this group.</p></div>`;
      } else {
        settlementsBox.innerHTML = detail.settlements.map((s, idx) => `
          <div style="padding:12px;border-radius:12px;background:var(--bg-hover);border:1px solid var(--border);">
            <div style="font-weight:700;font-size:0.92rem;">
              ${escapeHtml(s.fromMemberName)} <span style="color:var(--text-muted);">owes</span> ${escapeHtml(s.toMemberName)}
            </div>
            <div style="display:flex;justify-content:space-between;align-items:center;margin-top:8px;">
              <strong style="color:var(--accent-cyan);font-size:1.05rem;">${formatINR(s.amount)}</strong>
              <button class="btn btn-secondary btn-sm" data-settle-idx="${idx}">Mark Settled</button>
            </div>
          </div>
        `).join('');

        settlementsBox.querySelectorAll('[data-settle-idx]').forEach(btn => {
          btn.onclick = async () => {
            const s = detail.settlements[Number(btn.dataset.settleIdx)];
            if (!s) return;
            try {
              await apiRequest(`/groups/${groupId}/expenses`, {
                method: 'POST',
                body: JSON.stringify({
                  title: `Settlement: ${s.fromMemberName} to ${s.toMemberName}`,
                  amount: Number(s.amount),
                  expenseDate: new Date().toISOString().slice(0, 10),
                  paidByMemberId: s.fromMemberId,
                  participantMemberIds: [s.toMemberId],
                  settlement: true
                })
              });
              showToast('Settlement recorded!', 'success');
              await loadGroups(groupId);
            } catch (err) {
              showToast(err.message, 'error');
            }
          };
        });
      }
    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  document.getElementById('groupForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const rawMembers = document.getElementById('grpInitialMembers').value
      .split(',').map(s => s.trim()).filter(Boolean);
    try {
      const created = await apiRequest('/groups', {
        method: 'POST',
        body: JSON.stringify({
          name: document.getElementById('grpName').value.trim(),
          description: document.getElementById('grpDesc').value.trim() || null,
          initialMembers: rawMembers
        })
      });
      groupModal.classList.remove('open');
      showToast('Group created!', 'success');
      await loadGroups(created.id);
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('memberForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!activeGroupId) return;
    try {
      await apiRequest(`/groups/${activeGroupId}/members`, {
        method: 'POST',
        body: JSON.stringify({
          memberName: document.getElementById('memName').value.trim(),
          memberEmail: document.getElementById('memEmail').value.trim() || null
        })
      });
      memberModal.classList.remove('open');
      showToast('Member added!', 'success');
      await loadGroups(activeGroupId);
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  document.getElementById('groupExpenseForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!activeGroupId) return;
    const checked = Array.from(document.querySelectorAll('input[name="geParticipants"]:checked'))
      .map(el => Number(el.value));
    if (!checked.length) {
      showToast('Select at least one participant', 'warning');
      return;
    }
    try {
      await apiRequest(`/groups/${activeGroupId}/expenses`, {
        method: 'POST',
        body: JSON.stringify({
          title: document.getElementById('geTitle').value.trim(),
          amount: Number(document.getElementById('geAmount').value),
          expenseDate: document.getElementById('geDate').value,
          paidByMemberId: Number(document.getElementById('gePaidBy').value),
          participantMemberIds: checked,
          settlement: false
        })
      });
      expenseModal.classList.remove('open');
      showToast('Shared expense added!', 'success');
      await loadGroups(activeGroupId);
    } catch (err) {
      showToast(err.message, 'error');
    }
  });

  loadGroups();
})();

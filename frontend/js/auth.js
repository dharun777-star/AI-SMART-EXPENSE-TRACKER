// SpendSense AI - Login, Registration & Forgot Password Client Logic
(function () {
  const themeBtn = document.getElementById('authThemeBtn');
  if (themeBtn) {
    const syncIcon = () => {
      themeBtn.textContent = document.documentElement.getAttribute('data-theme') === 'dark' ? '☀️' : '🌙';
    };
    syncIcon();
    themeBtn.onclick = () => { toggleTheme(); syncIcon(); };
  }

  if (getToken()) {
    window.location.href = 'dashboard.html';
    return;
  }

  const loginForm = document.getElementById('loginForm');
  if (loginForm) {
    loginForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = document.getElementById('loginSubmitBtn');
      btn.disabled = true;
      btn.innerHTML = '<span class="spinner"></span> Signing in...';
      try {
        const res = await apiRequest('/auth/login', {
          method: 'POST',
          skipAuthRedirect: true,
          body: JSON.stringify({
            email: document.getElementById('email').value.trim(),
            password: document.getElementById('password').value
          })
        });
        setAuthSession(res.token, res.user);
        showToast('Signed in! Redirecting to dashboard...', 'success');
        setTimeout(() => { window.location.href = 'dashboard.html'; }, 350);
      } catch (err) {
        showToast(err.message || 'Sign in failed', 'error');
        btn.disabled = false;
        btn.textContent = 'Sign In';
      }
    });
  }

  const registerForm = document.getElementById('registerForm');
  if (registerForm) {
    registerForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = document.getElementById('registerSubmitBtn');
      btn.disabled = true;
      btn.innerHTML = '<span class="spinner"></span> Creating account...';
      try {
        const res = await apiRequest('/auth/register', {
          method: 'POST',
          skipAuthRedirect: true,
          body: JSON.stringify({
            fullName: document.getElementById('fullName').value.trim(),
            email: document.getElementById('email').value.trim(),
            password: document.getElementById('password').value,
            userRole: document.getElementById('userRole').value,
            monthlyIncomeGoal: Number(document.getElementById('monthlyIncomeGoal').value || 0),
            monthlyBudgetLimit: Number(document.getElementById('monthlyBudgetLimit').value || 0)
          })
        });
        setAuthSession(res.token, res.user);
        showToast('Account created! Welcome to SpendSense AI.', 'success');
        setTimeout(() => { window.location.href = 'dashboard.html'; }, 400);
      } catch (err) {
        showToast(err.message || 'Registration failed', 'error');
        btn.disabled = false;
        btn.textContent = 'Create Account';
      }
    });
  }

  // Forgot & Reset Password Modal
  const forgotModal = document.getElementById('forgotModal');
  const openForgotBtn = document.getElementById('openForgotBtn');
  const closeForgotBtn = document.getElementById('closeForgotBtn');
  const forgotRequestForm = document.getElementById('forgotRequestForm');
  const resetPasswordForm = document.getElementById('resetPasswordForm');

  if (openForgotBtn && forgotModal) {
    openForgotBtn.onclick = () => {
      document.getElementById('forgotStep1').style.display = 'block';
      document.getElementById('forgotStep2').style.display = 'none';
      forgotModal.classList.add('open');
    };
    closeForgotBtn.onclick = () => forgotModal.classList.remove('open');

    forgotRequestForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        const res = await apiRequest('/auth/forgot-password', {
          method: 'POST',
          skipAuthRedirect: true,
          body: JSON.stringify({ email: document.getElementById('forgotEmail').value.trim() })
        });
        const tokenBox = document.getElementById('devTokenBox');
        if (res.resetTokenAvailable && res.resetToken) {
          tokenBox.innerHTML = `<strong>Reset Token Generated:</strong> <code>${escapeHtml(res.resetToken)}</code><br/><span style="color:var(--text-secondary);">In production this is emailed; prefilled below for local testing.</span>`;
          document.getElementById('resetToken').value = res.resetToken;
        } else {
          tokenBox.textContent = res.message;
        }
        document.getElementById('forgotStep1').style.display = 'none';
        document.getElementById('forgotStep2').style.display = 'block';
      } catch (err) {
        showToast(err.message, 'error');
      }
    });

    resetPasswordForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        const res = await apiRequest('/auth/reset-password', {
          method: 'POST',
          skipAuthRedirect: true,
          body: JSON.stringify({
            token: document.getElementById('resetToken').value.trim(),
            newPassword: document.getElementById('newPassword').value
          })
        });
        showToast(res.message || 'Password updated!', 'success');
        forgotModal.classList.remove('open');
      } catch (err) {
        showToast(err.message, 'error');
      }
    });
  }
})();

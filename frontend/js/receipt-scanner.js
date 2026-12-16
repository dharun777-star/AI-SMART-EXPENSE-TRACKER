// SpendSense AI - OCR + AI Receipt Scanner (Requires Explicit User Confirmation)
(function () {
  if (!initAppShell('AI Receipt Scanner')) return;

  const fileInput = document.getElementById('receiptFileInput');
  const chooseBtn = document.getElementById('chooseReceiptBtn');
  const scanBtn = document.getElementById('scanReceiptBtn');
  const previewWrap = document.getElementById('previewContainer');
  const previewImg = document.getElementById('receiptPreviewImg');
  const rawOcrEl = document.getElementById('rawOcrText');
  const progressWrap = document.getElementById('ocrProgressWrap');
  const progressBar = document.getElementById('ocrProgressBar');
  const progressLabel = document.getElementById('ocrProgressLabel');
  const progressPct = document.getElementById('ocrProgressPct');
  const statusBadge = document.getElementById('ocrStatusBadge');
  const confidenceBadge = document.getElementById('confidenceBadge');
  const alertBox = document.getElementById('ocrUncertaintyAlert');

  let selectedFile = null;
  document.getElementById('recDate').value = new Date().toISOString().slice(0, 10);

  chooseBtn.onclick = () => fileInput.click();

  fileInput.addEventListener('change', () => {
    const file = fileInput.files?.[0];
    if (!file) return;
    selectedFile = file;
    scanBtn.disabled = false;
    statusBadge.textContent = 'Image Selected';
    statusBadge.className = 'badge badge-info';
    const reader = new FileReader();
    reader.onload = (e) => {
      previewImg.src = e.target.result;
      previewWrap.style.display = 'block';
    };
    reader.readAsDataURL(file);
  });

  rawOcrEl.addEventListener('input', () => {
    if (rawOcrEl.value.trim().length > 0) {
      scanBtn.disabled = false;
    }
  });

  scanBtn.onclick = async () => {
    scanBtn.disabled = true;
    scanBtn.innerHTML = '<span class="spinner"></span> Scanning...';
    statusBadge.textContent = 'Running OCR';
    statusBadge.className = 'badge badge-warning';

    let extractedText = rawOcrEl.value.trim();

    if (selectedFile && window.Tesseract) {
      try {
        progressWrap.style.display = 'block';
        const result = await Tesseract.recognize(selectedFile, 'eng', {
          logger: (m) => {
            if (m.status) progressLabel.textContent = m.status;
            if (typeof m.progress === 'number') {
              const pct = Math.round(m.progress * 100);
              progressBar.style.width = `${pct}%`;
              progressPct.textContent = `${pct}%`;
            }
          }
        });
        extractedText = (result?.data?.text || '').trim();
        rawOcrEl.value = extractedText;
      } catch (err) {
        showToast('Browser OCR encountered an issue; sending image directly to backend AI.', 'warning');
      }
    }

    try {
      progressLabel.textContent = 'Analyzing fields with SpendSense AI...';
      const formData = new FormData();
      if (selectedFile) formData.append('file', selectedFile);
      formData.append('ocrText', extractedText);

      const res = await apiRequest('/receipts/scan', {
        method: 'POST',
        body: formData
      });

      document.getElementById('recMerchant').value = res.merchant || '';
      document.getElementById('recAmount').value = res.amount !== null && res.amount !== undefined ? res.amount : '';
      document.getElementById('recDate').value = res.date || new Date().toISOString().slice(0, 10);
      document.getElementById('recCategory').value = res.category || 'Other';
      document.getElementById('recDescription').value = res.merchant ? `Receipt from ${res.merchant}` : 'Scanned receipt expense';

      statusBadge.textContent = res.source === 'GEMINI_AI' ? 'AI Extracted' : 'OCR Extracted';
      statusBadge.className = 'badge badge-success';

      confidenceBadge.textContent = `Confidence: ${res.confidence || 'MEDIUM'}`;
      confidenceBadge.className = `badge ${res.uncertain ? 'badge-warning' : 'badge-success'}`;

      if (res.uncertain || res.uncertaintyReason) {
        alertBox.style.display = 'block';
        alertBox.textContent = res.uncertaintyReason || 'Please verify extracted fields before confirming.';
      } else {
        alertBox.style.display = 'none';
      }

      showToast('Receipt analyzed! Please review and confirm before saving.', 'info');
    } catch (err) {
      statusBadge.textContent = 'Scan Failed';
      statusBadge.className = 'badge badge-danger';
      showToast(err.message, 'error');
    } finally {
      scanBtn.disabled = false;
      scanBtn.textContent = 'Extract & Analyze';
    }
  };

  document.getElementById('confirmReceiptForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const btn = document.getElementById('confirmSaveReceiptBtn');
    btn.disabled = true;
    btn.innerHTML = '<span class="spinner"></span> Saving...';
    try {
      await apiRequest('/receipts/confirm', {
        method: 'POST',
        body: JSON.stringify({
          merchant: document.getElementById('recMerchant').value.trim(),
          amount: Number(document.getElementById('recAmount').value),
          transactionDate: document.getElementById('recDate').value,
          categoryName: document.getElementById('recCategory').value,
          description: document.getElementById('recDescription').value.trim() || null,
          emotionTag: document.getElementById('recEmotion').value || null
        })
      });
      showToast('Confirmed! Receipt transaction saved to MySQL.', 'success');
      await loadShellNotifications();
      setTimeout(() => { window.location.href = 'transactions.html'; }, 700);
    } catch (err) {
      showToast(err.message, 'error');
    } finally {
      btn.disabled = false;
      btn.textContent = 'Confirm & Save Transaction';
    }
  });
})();

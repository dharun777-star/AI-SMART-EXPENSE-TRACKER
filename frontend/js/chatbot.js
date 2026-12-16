// SpendSense AI - Interactive Chatbot Client
(function () {
  if (!initAppShell('AI Assistant')) return;

  const messagesEl = document.getElementById('chatMessages');
  const form = document.getElementById('chatForm');
  const input = document.getElementById('chatInput');
  const sendBtn = document.getElementById('chatSendBtn');
  const modeBadge = document.getElementById('aiModeBadge');

  function appendBubble(text, role) {
    const div = document.createElement('div');
    div.className = `chat-bubble ${role}`;
    div.textContent = text;
    messagesEl.appendChild(div);
    messagesEl.scrollTop = messagesEl.scrollHeight;
    return div;
  }

  async function sendQuestion(text) {
    const q = text.trim();
    if (!q) return;
    appendBubble(q, 'user');
    input.value = '';
    sendBtn.disabled = true;

    const thinking = appendBubble('Analyzing your verified financial records...', 'assistant');
    try {
      const res = await apiRequest('/ai/chat', {
        method: 'POST',
        body: JSON.stringify({ message: q })
      });
      thinking.textContent = res.reply;
      modeBadge.textContent = res.source === 'GEMINI_AI' ? 'Gemini AI · Data-Grounded' : 'Verified Data Engine';
    } catch (err) {
      thinking.textContent = `Sorry, I couldn't process that right now: ${err.message}`;
    } finally {
      sendBtn.disabled = false;
      messagesEl.scrollTop = messagesEl.scrollHeight;
    }
  }

  form.addEventListener('submit', (e) => {
    e.preventDefault();
    sendQuestion(input.value);
  });

  document.querySelectorAll('.chip-btn').forEach(btn => {
    btn.onclick = () => sendQuestion(btn.textContent);
  });
})();

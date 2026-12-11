document.addEventListener('submit', (event) => {
  const form = event.target;
  const question = form.dataset.confirm;
  if (question && !window.confirm(question)) {
    event.preventDefault();
    return;
  }
  const button = event.submitter;
  if (!button?.dataset.busy) return;
  button.dataset.normal = button.textContent.trim();
  button.textContent = button.dataset.busy;
  button.setAttribute('aria-busy', 'true');
  button.disabled = true;
});

window.addEventListener('pageshow', () => {
  document.querySelectorAll('button[data-normal]').forEach((button) => {
    button.textContent = button.dataset.normal;
    button.removeAttribute('aria-busy');
    button.disabled = false;
    delete button.dataset.normal;
  });
});

const seatForm = document.querySelector('[data-seat-form]');
if (seatForm) {
  const update = () => {
    const selected = seatForm.querySelector('input[type=radio]:checked');
    seatForm.querySelector('[data-seat-label]').textContent = selected?.dataset.number ?? 'Sin seleccionar';
  };
  seatForm.addEventListener('change', update);
  update();
}

document.querySelectorAll('[data-print]').forEach((button) => {
  button.addEventListener('click', () => window.print());
});

document.querySelectorAll('[data-back]').forEach((link) => {
  link.addEventListener('click', (event) => {
    if (document.referrer && new URL(document.referrer).origin === window.location.origin) {
      event.preventDefault();
      window.history.back();
    }
  });
});

document.querySelectorAll('[data-search]').forEach((form) => {
  const origin = form.elements.origen;
  const destination = form.elements.destino;
  const update = () => {
    for (const option of destination.options) {
      option.disabled = option.value !== '' && option.value === origin.value;
    }
    if (destination.value === origin.value) destination.value = '';
  };
  origin.addEventListener('change', update);
  update();
});

const liveRegion = document.querySelector('[data-demo-live]');
if (liveRegion) {
  const feedback = document.querySelector('[data-demo-feedback]');
  const defaultFeedback = feedback.textContent;
  const feedbackWasHidden = feedback.hidden;
  let checking = false;
  let submitting = false;

  const showFeedback = (message) => {
    const text = message ?? defaultFeedback;
    if (feedback.textContent !== text) feedback.textContent = text;
    feedback.hidden = !message && feedbackWasHidden;
  };

  const check = async (manual = false) => {
    if (checking || submitting) return;
    checking = true;
    try {
      const response = await fetch(window.location.href, {
        cache: 'no-store',
        signal: AbortSignal.timeout(8000)
      });
      if (submitting) return;
      if (response.redirected || response.status === 401 || response.status === 403) {
        showFeedback('Vuelve a iniciar sesión para seguir recibiendo cambios.');
        return;
      }
      if (!response.ok) throw new Error('refresh');
      const html = new DOMParser().parseFromString(await response.text(), 'text/html');
      const updated = html.querySelector('[data-demo-live]');
      if (submitting || !updated) return;
      const changed = liveRegion.hasAttribute('data-version')
        ? liveRegion.dataset.version !== updated.dataset.version
        : liveRegion.innerHTML !== updated.innerHTML;
      if (changed) {
        const focused = document.activeElement;
        if (liveRegion.contains(focused) && focused.matches('input, select, textarea')) return;
        const focusedLink = liveRegion.contains(focused) ? focused.getAttribute('href') : null;
        liveRegion.replaceChildren(...updated.childNodes);
        if (updated.hasAttribute('data-version')) liveRegion.dataset.version = updated.dataset.version;
        if (focusedLink) {
          [...liveRegion.querySelectorAll('a')].find((link) => link.getAttribute('href') === focusedLink)
            ?.focus({ preventScroll: true });
        }
      }
      showFeedback(manual ? 'Reservas actualizadas.' : null);
    } catch {
      if (!submitting) showFeedback('No se pudo actualizar. La conexión se volverá a intentar.');
    } finally {
      checking = false;
    }
  };

  const refresh = document.querySelector('[data-demo-refresh]');
  refresh?.addEventListener('click', () => check(true));
  document.addEventListener('submit', (event) => {
    if (liveRegion.contains(event.target) && !event.defaultPrevented) submitting = true;
  });
  window.addEventListener('pageshow', (event) => {
    submitting = false;
    if (event.persisted) check();
  });
  window.addEventListener('focus', () => check());
  window.setInterval(check, 4000);
}

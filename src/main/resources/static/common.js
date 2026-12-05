/* Utilita' condivise. Nessun innerHTML con dati: tutto passa da textContent (anti-XSS). */
(function () {
  const TZ = "Europe/Rome";

  function h(tag, props, ...kids) {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props || {})) {
      if (v == null || v === false) continue;
      if (k === "class") e.className = v;
      else if (k === "text") e.textContent = v;
      else if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
      else if (v === true) e.setAttribute(k, "");
      else e.setAttribute(k, v);
    }
    for (const c of kids.flat()) {
      if (c == null || c === false) continue;
      e.append(c.nodeType ? c : document.createTextNode(String(c)));
    }
    return e;
  }

  const fmtTime = (iso) => new Intl.DateTimeFormat("it-IT", { hour: "2-digit", minute: "2-digit", timeZone: TZ }).format(new Date(iso));
  const fmtDay = (iso) => new Intl.DateTimeFormat("it-IT", { weekday: "long", day: "numeric", month: "long", timeZone: TZ }).format(new Date(iso));
  const fmtDateTime = (iso) => new Intl.DateTimeFormat("it-IT", { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", timeZone: TZ }).format(new Date(iso));
  const dayKey = (iso) => new Intl.DateTimeFormat("sv-SE", { timeZone: TZ }).format(new Date(iso)); // YYYY-MM-DD in ora di Roma

  // Giorni di calendario (non "+24 ore"): corretto anche nei giorni del cambio d'ora
  const shiftDay = (key, n) => new Date(Date.parse(key + "T12:00:00Z") + n * 864e5).toISOString().slice(0, 10);

  function relDay(iso) {
    const k = dayKey(iso), today = dayKey(new Date().toISOString());
    if (k === today) return "oggi";
    if (k === shiftDay(today, 1)) return "domani";
    if (k === shiftDay(today, -1)) return "ieri";
    return fmtDay(iso);
  }

  class ApiError extends Error {
    constructor(status, code, message) { super(message); this.status = status; this.code = code; }
  }

  function makeApi(tokenKey, storage, onUnauthorized) {
    return {
      get token() { try { return storage.getItem(tokenKey); } catch (e) { return null; } },
      set token(v) { try { v ? storage.setItem(tokenKey, v) : storage.removeItem(tokenKey); } catch (e) { /* ignore */ } },
      async call(method, path, body) {
        const headers = { Accept: "application/json" };
        if (body !== undefined) headers["Content-Type"] = "application/json";
        const t = this.token;
        if (t) headers.Authorization = "Bearer " + t;
        let res;
        try {
          res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
        } catch (e) {
          throw new ApiError(0, "NETWORK", "Connessione assente o server non raggiungibile. Riprova.");
        }
        if (res.status === 204) return null;
        let data = null;
        try { data = await res.json(); } catch (e) { /* corpo vuoto */ }
        if (!res.ok) {
          // Solo se il token rifiutato e' ancora quello attuale (risposte vecchie non fanno uscire)
          if (res.status === 401 && t && this.token === t && onUnauthorized) onUnauthorized();
          throw new ApiError(res.status, (data && data.error) || "ERROR", (data && data.message) || "Errore imprevisto.");
        }
        return data;
      },
      get: function (p) { return this.call("GET", p); },
      post: function (p, b) { return this.call("POST", p, b === undefined ? {} : b); },
      put: function (p, b) { return this.call("PUT", p, b); },
      del: function (p) { return this.call("DELETE", p); },
    };
  }

  let toastTimer = null;
  function toast(text) {
    document.querySelectorAll(".toast").forEach((n) => n.remove());
    const t = h("div", { class: "toast", role: "status", text });
    document.body.append(t);
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.remove(), 3500);
  }

  function msg(kind, text) { return h("div", { class: "msg " + kind, role: kind === "err" ? "alert" : "status", text }); }

  // Valori presi dal server, cosi' i testi seguono sempre la configurazione
  const config = { opensHour: 18, cancelMinutes: 120, capacity: 18, noShowWindowDays: 30 };
  fetch("/api/config").then((r) => (r.ok ? r.json() : null)).then((c) => c && Object.assign(config, c)).catch(() => {});
  const duration = (min) => (min % 60 ? min + " minuti" : min === 60 ? "1 ora" : min / 60 + " ore");

  /** Modulo "cambia password", usato da allievi e admin. */
  function passwordForm(api, onDone) {
    const mk = (id, label, ac) => {
      const input = h("input", { type: "password", id, autocomplete: ac, maxlength: 72 });
      return { input, wrap: h("div", {}, h("label", { for: id, text: label }), input) };
    };
    const cur = mk("pc", "Password attuale (o provvisoria)", "current-password");
    const next = mk("pn", "Nuova password (almeno 10 caratteri)", "new-password");
    const again = mk("pr", "Ripeti la nuova password", "new-password");
    const out = h("div");
    const btn = h("button", { class: "btn block", type: "submit", text: "Salva password" });
    return h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren();
      if (next.input.value.length < 10) return out.append(msg("err", "La password deve avere almeno 10 caratteri."));
      if (next.input.value !== again.input.value) return out.append(msg("err", "Le due password non coincidono."));
      btn.disabled = true;
      try {
        const r = await api.post("/api/me/password", { current: cur.input.value, next: next.input.value });
        api.token = r.token; toast("Password aggiornata"); onDone(r.user);
      } catch (e) { out.append(msg("err", e.message)); btn.disabled = false; }
    } }, cur.wrap, next.wrap, again.wrap, btn, out);
  }

  window.B = { h, TZ, fmtTime, fmtDay, fmtDateTime, dayKey, shiftDay, relDay, ApiError, makeApi, toast, msg, config, duration, passwordForm };
})();

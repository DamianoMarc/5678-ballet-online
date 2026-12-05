(function () {
  "use strict";
  const { h, fmtTime, fmtDay, fmtDateTime, relDay, dayKey, makeApi, toast, msg, config, duration, passwordForm } = window.B;
  const root = document.getElementById("app");

  let me = null, lessons = [], mine = [], tab = "lezioni", pollTimer = null, openTimer = null, busy = new Set();
  let refreshing = false, again = false, session = 0;
  const api = makeApi("b_token", window.localStorage, () => logout(true));

  const clear = () => { while (root.firstChild) root.removeChild(root.firstChild); };
  const show = (...nodes) => { clear(); root.append(...nodes); window.scrollTo(0, 0); };

  // ------------------------------------------------------------------ AUTH
  function authShell(title, subtitle, ...content) {
    return h("main", { class: "auth" },
      h("img", { class: "logo", src: "logo.png", alt: "A.S.D. 5.6.7.8 Ballet" }),
      h("h1", { text: title }),
      h("p", { class: "sub", text: subtitle }),
      h("div", { class: "panel" }, ...content));
  }

  function field(label, attrs) {
    const id = "f_" + Math.random().toString(36).slice(2, 8);
    const input = h("input", Object.assign({ id }, attrs));
    return { wrap: h("div", {}, h("label", { for: id, text: label }), input), input };
  }

  const backLink = (text) => h("div", { class: "links" }, h("button", { class: "link", type: "button", text, onclick: () => loginView() }));

  function loginView(note) {
    const email = field("Email", { type: "email", autocomplete: "username", required: true, maxlength: 254 });
    const pwd = field("Password", { type: "password", autocomplete: "current-password", required: true, maxlength: 72 });
    const out = h("div");
    const btn = h("button", { class: "btn block", type: "submit", text: "Accedi" });
    const form = h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren();
      if (!email.input.value || !pwd.input.value) { out.append(msg("err", "Inserisci email e password.")); return; }
      btn.disabled = true;
      try {
        const r = await api.post("/api/auth/login", { email: email.input.value, password: pwd.input.value });
        api.token = r.token; await start();
      } catch (e) { out.append(msg("err", e.message)); btn.disabled = false; }
    } }, email.wrap, pwd.wrap, btn, out);
    show(authShell("Prenota la tua lezione", "Accedi per vedere le lezioni della settimana.",
      note ? msg("ok", note) : null, form,
      h("div", { class: "links" },
        h("button", { class: "link", type: "button", text: "Password dimenticata?", onclick: () => forgotView() }),
        h("button", { class: "link", type: "button", text: "Crea un account", onclick: () => registerView() }))));
  }

  function registerView() {
    const nome = field("Nome", { type: "text", required: true, maxlength: 80, autocomplete: "given-name" });
    const cognome = field("Cognome", { type: "text", required: true, maxlength: 80, autocomplete: "family-name" });
    const email = field("Email", { type: "email", required: true, maxlength: 254, autocomplete: "email" });
    const tel = field("Telefono (consigliato, per gli avvisi)", { type: "tel", maxlength: 30, autocomplete: "tel" });
    const pwd = field("Password (almeno 10 caratteri)", { type: "password", required: true, minlength: 10, maxlength: 72, autocomplete: "new-password" });
    const consent = h("input", { type: "checkbox", id: "consent" });
    const out = h("div");
    const btn = h("button", { class: "btn block", type: "submit", text: "Registrati" });
    const form = h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren();
      if (!nome.input.value.trim() || !cognome.input.value.trim() || !email.input.value.trim()) { out.append(msg("err", "Compila nome, cognome ed email.")); return; }
      if (pwd.input.value.length < 10) { out.append(msg("err", "La password deve avere almeno 10 caratteri.")); return; }
      if (!consent.checked) { out.append(msg("err", "Devi accettare l'informativa privacy.")); return; }
      btn.disabled = true;
      try {
        const r = await api.post("/api/auth/register", {
          nome: nome.input.value, cognome: cognome.input.value, email: email.input.value.trim(),
          telefono: tel.input.value, password: pwd.input.value, consenso: true });
        show(authShell("Richiesta inviata", "Ci siamo quasi.", msg("ok", r.message), backLink("Torna all'accesso")));
      } catch (e) { out.append(msg("err", e.message)); btn.disabled = false; }
    } }, nome.wrap, cognome.wrap, email.wrap, tel.wrap, pwd.wrap,
      h("label", { class: "check", for: "consent" }, consent,
        h("span", {}, "Ho letto l'", h("a", { href: "privacy.html", target: "_blank", rel: "noopener", text: "informativa privacy" }),
          " e acconsento al trattamento dei miei dati per la gestione delle prenotazioni.")),
      btn, out);
    show(authShell("Crea il tuo account", "La scuola approverà il tuo accesso alle prenotazioni.", form, backLink("Ho già un account")));
  }

  function forgotView() {
    show(authShell("Password dimenticata", "Nessun problema.",
      msg("info", "Chiedi alla segreteria della scuola: ti darà una password provvisoria da cambiare al primo accesso."),
      backLink("Torna all'accesso")));
  }

  function passwordView(forced) {
    clearTimeout(pollTimer); clearTimeout(openTimer); closeModal(); session++; listBox = null;
    show(authShell(forced ? "Scegli una nuova password" : "Cambia password",
      forced ? "Stai usando una password provvisoria." : "Gli altri dispositivi dovranno accedere di nuovo.",
      passwordForm(api, () => start()),
      h("div", { class: "links" }, h("button", { class: "link", type: "button", text: forced ? "Esci" : "Annulla", onclick: () => (forced ? logout(false) : start()) }))));
  }

  // ------------------------------------------------------------------ APP
  const closeModal = () => document.querySelectorAll(".modal-back").forEach((n) => n.remove());

  function logout(expired) {
    clearTimeout(pollTimer); clearTimeout(openTimer); closeModal(); session++;
    api.token = null; me = null; lessons = []; mine = []; listBox = null;
    loginView(expired ? "Sessione scaduta: accedi di nuovo." : null);
  }

  async function start() {
    try { me = await api.get("/api/me"); }
    catch (e) {
      if (e.status === 401) return; // gestito da logout()
      // Wi-Fi assente: non si cancella l'accesso, si riprova
      return show(authShell("Non riesco a collegarmi", "Controlla la connessione a internet.", msg("err", e.message),
        h("button", { class: "btn block", type: "button", text: "Riprova", onclick: () => start() })));
    }
    if (me.mustChangePassword) return passwordView(true);
    tab = "lezioni"; session++;
    drawShell();
    await refresh();
  }

  let listBox, bannerBox, tabsBox;

  function drawShell() {
    listBox = h("div", { id: "list" });
    bannerBox = h("div");
    tabsBox = h("div", { class: "tabs", role: "tablist" });
    show(
      h("header", { class: "top" },
        h("img", { src: "logo.png", alt: "5.6.7.8 Ballet" }),
        h("div", { class: "who" }, h("strong", { text: me.nome + " " + me.cognome }),
          h("button", { class: "link", type: "button", text: "Password", onclick: () => passwordView(false) }),
          h("button", { class: "link", type: "button", text: "Esci", onclick: () => logout(false) }))),
      h("main", { class: "wrap" }, bannerBox, tabsBox, listBox));
    drawTabs();
  }

  function drawTabs() {
    const mk = (id, label) => h("button", { class: "tab", role: "tab", "aria-selected": String(tab === id), type: "button", text: label, onclick: () => { tab = id; drawTabs(); drawList(); } });
    tabsBox.replaceChildren(mk("lezioni", "Lezioni"), mk("mie", "Le mie prenotazioni" + (mine.length ? " (" + mine.length + ")" : "")));
  }

  /** Un solo aggiornamento alla volta e un solo timer; le richieste arrivate nel frattempo ne accodano un altro. */
  async function refresh() {
    if (!api.token || !listBox) return;
    if (refreshing) { again = true; return; }
    refreshing = true; clearTimeout(pollTimer);
    const s = session;
    try {
      const data = await Promise.all([api.get("/api/me"), api.get("/api/lessons"), api.get("/api/bookings/mine")]);
      if (s === session) {
        [me, lessons, mine] = data;
        if (me.mustChangePassword) passwordView(true);
        else { drawBanner(); drawTabs(); drawList(); scheduleOpenRefresh(); notifyScarcity(); }
      }
    } catch (e) {
      if (s === session && e.status === 403) { try { me = await api.get("/api/me"); if (me.mustChangePassword) passwordView(true); } catch (x) { /* al prossimo giro */ } }
      else if (s === session && listBox && e.status !== 401) listBox.replaceChildren(msg("err", e.message));
    } finally {
      refreshing = false;
      const rerun = again || s !== session; again = false;
      clearTimeout(pollTimer);
      if (api.token && listBox && !(me && me.mustChangePassword)) pollTimer = setTimeout(tick, rerun ? 0 : 15000);
    }
  }

  function tick() {
    if (document.hidden) pollTimer = setTimeout(tick, 15000);
    else refresh();
  }
  document.addEventListener("visibilitychange", () => { if (!document.hidden) refresh(); });

  // Aggiorna esattamente quando scatta la prossima apertura (18:00 del giorno prima).
  function scheduleOpenRefresh() {
    clearTimeout(openTimer);
    const now = Date.now();
    const next = lessons.filter((l) => l.status === "ACTIVE" && !l.open && new Date(l.opensAt).getTime() > now)
      .map((l) => new Date(l.opensAt).getTime()).sort((a, b) => a - b)[0];
    if (next && next - now < 2 ** 31 - 1) openTimer = setTimeout(refresh, next - now + 800);
  }

  // Popup "posti quasi esauriti": compare solo quando restano 2 o 1 posti, una volta per lezione e per valore in questa sessione.
  const SEEN_KEY = "b_seen_scarcity";
  function loadSeen() { try { return new Set(JSON.parse(sessionStorage.getItem(SEEN_KEY) || "[]")); } catch (e) { return new Set(); } }
  function saveSeen(s) { try { sessionStorage.setItem(SEEN_KEY, JSON.stringify([...s])); } catch (e) { /* ignore */ } }

  function notifyScarcity() {
    if (document.querySelector(".modal-back")) return;
    const seen = loadSeen();
    const fresh = lessons.filter((l) => l.status === "ACTIVE" && l.open && l.myBookingStatus !== "BOOKED" && !l.full
      && l.seatsLeft && !seen.has(l.id + ":" + l.seatsLeft));
    if (!fresh.length) return;
    fresh.forEach((l) => seen.add(l.id + ":" + l.seatsLeft));
    saveSeen(seen);
    const close = () => back.remove();
    const back = h("div", { class: "modal-back", role: "dialog", "aria-modal": "true", "aria-label": "Posti quasi esauriti",
      onclick: (e) => { if (e.target === back) close(); } },
      h("div", { class: "modal" },
        h("h3", { text: "Posti quasi esauriti" }),
        h("ul", {}, fresh.map((l) => h("li", { text: l.courseName + " · " + relDay(l.startAt) + " alle " + fmtTime(l.startAt) + ": "
          + (l.seatsLeft === 1 ? "resta solo 1 posto" : "restano solo 2 posti") }))),
        h("button", { class: "btn block", type: "button", text: "Ho capito", onclick: close })));
    document.body.append(back);
  }

  function drawBanner() {
    const nodes = [];
    if (!me.approved) nodes.push(msg("warn", "Il tuo account è in attesa di approvazione da parte della scuola. Puoi vedere le lezioni, ma potrai prenotare solo dopo l'approvazione."));
    if (me.blockedUntil && new Date(me.blockedUntil) > new Date()) nodes.push(msg("err", "Prenotazioni sospese fino a " + fmtDateTime(me.blockedUntil) + " per assenze ripetute senza disdetta."));
    for (const l of lessons) {
      if (l.status === "CANCELLED" && l.myBookingId) nodes.push(msg("err", "La lezione di " + l.courseName + " di " + relDay(l.startAt) + " alle " + fmtTime(l.startAt) + " è stata annullata dalla scuola."));
    }
    nodes.push(msg("info", "Le lezioni di domani si prenotano da oggi alle " + config.opensHour + ":00. Puoi annullare fino a " + duration(config.cancelMinutes) + " prima dell'inizio."));
    bannerBox.replaceChildren(...nodes);
  }

  function drawList() {
    if (!listBox) return;
    if (tab === "mie") return drawMine();
    if (!lessons.length) { listBox.replaceChildren(h("p", { class: "empty", text: "Non ci sono lezioni in programma nei prossimi giorni per i tuoi corsi. Se non risulti iscritto a nessun corso, contatta la scuola." })); return; }
    const nodes = []; let lastDay = null;
    for (const l of lessons) {
      const k = dayKey(l.startAt);
      if (k !== lastDay) { nodes.push(h("h2", { class: "day" }, fmtDay(l.startAt), h("small", { text: relDay(l.startAt) === fmtDay(l.startAt) ? "" : relDay(l.startAt) }))); lastDay = k; }
      nodes.push(lessonCard(l));
    }
    listBox.replaceChildren(...nodes);
  }

  function lessonCard(l) {
    const started = new Date(l.startAt) <= new Date();
    const mineActive = l.myBookingStatus === "BOOKED";
    const full = l.full; // il server NON invia i posti liberi: solo "completa" oppure seatsLeft (1 o 2)
    const act = h("div", { class: "action" });

    if (l.status === "CANCELLED") act.append(h("span", { class: "pill dark", text: "Annullata dalla scuola" }));
    else if (mineActive) {
      act.append(h("span", { class: "pill ok", text: "Prenotata ✓" }));
      if (l.canCancel) act.append(h("button", { class: "btn ghost small", type: "button", text: "Annulla", disabled: busy.has("c" + l.myBookingId), onclick: () => cancel(l.myBookingId) }));
      else act.append(h("span", { class: "hint", text: "Non più annullabile (meno di " + duration(config.cancelMinutes) + "): contatta la scuola." }));
    } else if (started) act.append(h("span", { class: "pill dark", text: "In corso" }));
    else if (!l.open) act.append(h("span", { class: "pill warn", text: "Apre " + relDay(l.opensAt) + " alle " + fmtTime(l.opensAt) }));
    else if (full) act.append(h("span", { class: "pill dark", text: "Completa" }));
    else {
      act.append(h("button", { class: "btn small", type: "button", text: "Prenota", disabled: !me.approved || busy.has("b" + l.id), onclick: () => book(l) }));
      if (!me.approved) act.append(h("span", { class: "hint", text: "In attesa di approvazione" }));
    }

    return h("article", { class: "lesson" + (mineActive ? " mine" : "") + (l.status === "CANCELLED" ? " off" : "") },
      h("div", { class: "time" }, fmtTime(l.startAt), h("small", { text: "fino alle " + fmtTime(l.endAt) })),
      h("div", {}, h("div", { class: "name", text: l.courseName }), l.courseDescription ? h("div", { class: "desc", text: l.courseDescription }) : null),
      h("div", { class: "seats" },
        l.status === "ACTIVE" && l.open && !mineActive && !full && l.seatsLeft
          ? h("span", { class: "pill warn", text: l.seatsLeft === 1 ? "Ultimo posto!" : "Ultimi 2 posti" })
          : null),
      act);
  }

  function drawMine() {
    if (!mine.length) { listBox.replaceChildren(h("p", { class: "empty", text: "Non hai prenotazioni attive." })); return; }
    listBox.replaceChildren(...mine.map((b) => h("article", { class: "lesson mine" },
      h("div", { class: "time" }, fmtTime(b.startAt), h("small", { text: relDay(b.startAt) })),
      h("div", {}, h("div", { class: "name", text: b.courseName }), h("div", { class: "desc", text: fmtDay(b.startAt) })),
      h("div", { class: "action" },
        b.canCancel ? h("button", { class: "btn ghost small", type: "button", text: "Annulla", disabled: busy.has("c" + b.id), onclick: () => cancel(b.id) })
          : h("span", { class: "hint", text: "Non più annullabile (meno di " + duration(config.cancelMinutes) + "): contatta la scuola." })))));
  }

  async function book(l) {
    const key = "b" + l.id;
    if (busy.has(key)) return; // anti doppio click
    busy.add(key); drawList();
    try { await api.post("/api/lessons/" + l.id + "/book"); toast("Prenotazione confermata ✓"); }
    catch (e) { toast(e.message); }
    finally { busy.delete(key); await refresh(); }
  }

  async function cancel(bookingId) {
    const key = "c" + bookingId;
    if (busy.has(key)) return;
    if (!window.confirm("Vuoi annullare questa prenotazione?")) return;
    busy.add(key); drawList();
    try { await api.del("/api/bookings/" + bookingId); toast("Prenotazione annullata"); }
    catch (e) { toast(e.message); }
    finally { busy.delete(key); await refresh(); }
  }

  // ------------------------------------------------------------------ BOOT
  (async function boot() {
    if (api.token) return start();
    loginView();
  })();
})();

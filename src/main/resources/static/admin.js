(function () {
  "use strict";
  const { h, fmtTime, fmtDay, fmtDateTime, dayKey, shiftDay, makeApi, toast, msg, config, passwordForm } = window.B;
  const root = document.getElementById("app");
  // sessionStorage: il token admin sparisce alla chiusura della scheda
  const api = makeApi("a_token", window.sessionStorage, () => logout(true));

  let me = null, tab = "live", courses = [], sse = null, sseRetry = null;
  let selDay = dayKey(new Date().toISOString()), dayLessons = [], selLesson = null, attendees = null;
  let content, liveDot, render = 0, sseGen = 0, helloSeen = false;

  const show = (...n) => { root.replaceChildren(...n); };

  // ---------------------------------------------------------------- login
  function authPage(title, subtitle, ...nodes) {
    show(h("main", { class: "auth" },
      h("img", { class: "logo", src: "logo.png", alt: "5.6.7.8 Ballet" }),
      h("h1", { text: title }), h("p", { class: "sub", text: subtitle }), ...nodes));
  }

  function loginView(note) {
    const email = h("input", { type: "email", required: true, autocomplete: "username", id: "ae" });
    const pwd = h("input", { type: "password", required: true, autocomplete: "current-password", id: "ap" });
    const out = h("div");
    const btn = h("button", { class: "btn block dark", type: "submit", text: "Accedi" });
    const form = h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren(); btn.disabled = true;
      try {
        const r = await api.post("/api/auth/login", { email: email.value, password: pwd.value });
        if (r.user.role !== "ADMIN") { out.append(msg("err", "Questo accesso è riservato alla gestione della scuola.")); btn.disabled = false; return; }
        api.token = r.token; await start();
      } catch (e) { out.append(msg("err", e.message)); btn.disabled = false; }
    } }, h("label", { for: "ae", text: "Email" }), email, h("label", { for: "ap", text: "Password" }), pwd, btn, out);
    authPage("Area gestione", "Solo per lo staff della scuola.", note ? msg("warn", note) : null, h("div", { class: "panel" }, form));
  }

  function passwordView(forced) {
    closeSse(); render++;
    authPage(forced ? "Scegli una nuova password" : "Cambia password",
      forced ? "Stai usando una password provvisoria." : "Gli altri dispositivi dovranno accedere di nuovo.",
      h("div", { class: "panel" }, passwordForm(api, () => start()),
        h("div", { class: "links" }, h("button", { class: "link", type: "button", text: forced ? "Esci" : "Annulla", onclick: () => (forced ? logout(false) : start()) }))));
  }

  function logout(expired) {
    closeSse(); render++; api.token = null; me = null; selLesson = null; attendees = null; dayLessons = [];
    loginView(expired ? "Sessione scaduta: accedi di nuovo." : null);
  }

  // ---------------------------------------------------------------- shell
  async function start() {
    try { me = await api.get("/api/me"); }
    catch (e) {
      if (e.status === 401) return;
      return authPage("Non riesco a collegarmi", "Controlla la connessione.", msg("err", e.message),
        h("button", { class: "btn block dark", type: "button", text: "Riprova", onclick: () => start() }));
    }
    if (me.role !== "ADMIN") return logout(false);
    if (me.mustChangePassword) return passwordView(true);
    liveDot = h("span", { class: "live-dot", title: "Aggiornamento in tempo reale" });
    content = h("div");
    show(
      h("header", { class: "top" }, h("img", { src: "logo.png", alt: "5.6.7.8 Ballet" }),
        h("div", { class: "who" }, h("strong", { text: "Gestione" }), liveDot,
          h("button", { class: "link", type: "button", text: "Password", onclick: () => passwordView(false) }),
          h("button", { class: "link", type: "button", text: "Esci", onclick: () => logout(false) }))),
      h("main", { class: "wrap wide" }, h("div", { class: "tabs", id: "tabs", role: "tablist" }), content));
    drawTabs();
    openSse();
    await go("live");
  }

  function drawTabs() {
    const mk = (id, label) => h("button", { class: "tab", role: "tab", type: "button", "aria-selected": String(tab === id), text: label, onclick: () => go(id) });
    document.getElementById("tabs").replaceChildren(mk("live", "In diretta"), mk("lezioni", "Lezioni"), mk("corsi", "Corsi"), mk("utenti", "Utenti"));
  }

  // Ogni cambio scheda disegna in un contenitore nuovo: una risposta lenta della scheda precedente non lo sovrascrive
  async function go(id) {
    tab = id; drawTabs();
    const mine = ++render;
    const box = h("div", {}, h("p", { class: "empty", text: "Caricamento…" }));
    content.replaceChildren(box);
    try {
      if (id === "live") await drawLive(box);
      else if (id === "lezioni") await drawLezioni(box);
      else if (id === "corsi") await drawCorsi(box);
      else await drawUtenti(box);
    } catch (e) { if (mine === render) box.replaceChildren(msg("err", e.message)); }
  }

  // ---------------------------------------------------------------- tempo reale (SSE con ticket monouso)
  async function openSse() {
    closeSse();
    const gen = sseGen;
    const retry = (ms) => { if (gen !== sseGen || !api.token) return; liveDot && liveDot.classList.remove("on"); closeSse(); sseRetry = setTimeout(openSse, ms); };
    try {
      const { ticket } = await api.post("/api/admin/stream-ticket");
      if (gen !== sseGen) return; // nel frattempo sono uscito o ho riaperto
      sse = new EventSource("/api/stream?ticket=" + encodeURIComponent(ticket));
      sse.addEventListener("hello", () => {
        liveDot && liveDot.classList.add("on");
        if (helloSeen) reloadLive(); // dopo una riconnessione recupero gli eventi persi
        helloSeen = true;
      });
      sse.addEventListener("lesson", (ev) => reloadLive(JSON.parse(ev.data).lessonId));
      sse.onerror = () => retry(3000);
    } catch (e) { retry(5000); }
  }
  function closeSse() { sseGen++; clearTimeout(sseRetry); if (sse) { sse.close(); sse = null; } }

  async function reloadLive(lessonId) {
    if (tab !== "live" || !api.token) return;
    try {
      if (!(await loadDay())) return;
      drawLiveList();
      if (selLesson && (!lessonId || selLesson === lessonId)) await loadAttendees(selLesson);
    } catch (e) { toast(e.message); }
  }

  // ---------------------------------------------------------------- LIVE
  let loadSeq = 0;
  /** Restituisce false se nel frattempo e' partita una richiesta piu' recente. */
  async function loadDay() {
    const mine = ++loadSeq, day = selDay;
    const from = shiftDay(day, -1) + "T12:00:00Z", to = shiftDay(day, 1) + "T12:00:00Z";
    const all = await api.get("/api/admin/lessons?from=" + encodeURIComponent(from) + "&to=" + encodeURIComponent(to));
    if (mine !== loadSeq) return false;
    dayLessons = all.filter((l) => dayKey(l.startAt) === day);
    return true;
  }

  let liveList, liveDetail;
  async function drawLive(box) {
    liveList = h("div"); liveDetail = h("div");
    const date = h("input", { type: "date", value: selDay, "aria-label": "Giorno", onchange: async (e) => {
      selDay = e.target.value || selDay; selLesson = null; attendees = null;
      try { if (await loadDay()) { drawLiveList(); drawLiveDetail(); } } catch (x) { toast(x.message); }
    } });
    const today = () => { selDay = dayKey(new Date().toISOString()); selLesson = null; attendees = null; go("live"); };
    box.replaceChildren(
      h("div", { class: "row" }, h("div", {}, h("label", { text: "Giorno" }), date), h("div", {}, h("button", { class: "btn ghost", type: "button", text: "Oggi", onclick: today }))),
      h("div", { class: "grid2" }, liveList, liveDetail));
    await loadDay(); drawLiveList(); drawLiveDetail();
  }

  function drawLiveList() {
    if (!liveList) return;
    if (!dayLessons.length) { liveList.replaceChildren(h("p", { class: "empty", text: "Nessuna lezione in questo giorno." })); return; }
    liveList.replaceChildren(h("h2", { class: "day", text: fmtDay(dayLessons[0].startAt) }), ...dayLessons.map((l) => {
      const full = l.booked >= l.capacity;
      return h("article", { class: "lesson" + (selLesson === l.id ? " sel" : "") + (l.status === "CANCELLED" ? " off" : "") },
        h("div", { class: "time" }, fmtTime(l.startAt), h("small", { text: "fino alle " + fmtTime(l.endAt) })),
        h("div", { class: "name", text: l.courseName + (l.status === "CANCELLED" ? " (annullata)" : "") }),
        h("div", { class: "seats" }, h("div", { class: "bar" + (full ? " full" : "") }, h("i", { style: "width:" + Math.min(100, Math.round((l.booked / l.capacity) * 100)) + "%" })),
          h("span", { text: l.booked + " / " + l.capacity + " prenotati" })),
        h("div", { class: "action" }, h("button", { class: "btn small" + (selLesson === l.id ? " dark" : " ghost"), type: "button", text: "Vedi prenotati", onclick: () => selectLesson(l.id) })));
    }));
  }

  async function selectLesson(id) { selLesson = id; drawLiveList(); drawLiveDetail(); await loadAttendees(id); }

  async function loadAttendees(id) {
    let data;
    try { data = await api.get("/api/admin/lessons/" + id + "/attendees"); } catch (e) { toast(e.message); return; }
    if (id !== selLesson) return; // nel frattempo ho scelto un'altra lezione
    attendees = data;
    const l = dayLessons.find((x) => x.id === id); if (l) l.booked = data.attendees.length;
    drawLiveList(); drawLiveDetail();
  }

  function drawLiveDetail() {
    if (!liveDetail) return;
    if (!attendees || selLesson !== attendees.lesson.id) { liveDetail.replaceChildren(h("p", { class: "empty", text: "Scegli una lezione per vedere chi ha prenotato." })); return; }
    const L = attendees.lesson, started = new Date(L.startAt) <= new Date();
    const rows = attendees.attendees.map((a) => h("tr", {},
      h("td", {}, h("strong", { text: a.cognome + " " + a.nome }), h("div", { class: "hint", text: a.telefono || a.email })),
      h("td", {}, h("span", { class: "pill" + (a.status === "ATTENDED" ? " ok" : a.status === "NO_SHOW" ? " warn" : ""), text: { BOOKED: "Prenotato", ATTENDED: "Presente", NO_SHOW: "Assente" }[a.status] }),
        a.noShowStrikes ? h("div", { class: "hint", text: a.noShowStrikes + " assenze/" + config.noShowWindowDays + "gg" }) : null),
      h("td", {}, started ? h("span", {}, h("button", { class: "btn small ghost", type: "button", text: "Presente", onclick: () => mark(a.bookingId, "ATTENDED") }), " ",
        h("button", { class: "btn small ghost", type: "button", text: "Assente", onclick: () => mark(a.bookingId, "NO_SHOW") })) : h("span", { class: "hint", text: "dopo l'inizio" }))));
    liveDetail.replaceChildren(h("div", { class: "panel" },
      h("h3", { text: L.courseName + " · " + fmtTime(L.startAt) }),
      h("p", { class: "hint", text: attendees.attendees.length + " prenotati su " + L.capacity + (L.status === "CANCELLED" ? " · lezione annullata" : "") }),
      attendees.attendees.length ? h("div", { class: "scroll" }, h("table", {}, h("thead", {}, h("tr", {}, h("th", { text: "Allieva/o" }), h("th", { text: "Stato" }), h("th", { text: "Presenza" }))), h("tbody", {}, rows)))
        : h("p", { class: "empty", text: "Ancora nessuna prenotazione." })));
  }

  async function mark(bookingId, status) {
    try { await api.post("/api/admin/bookings/" + bookingId + "/attendance", { status }); toast("Salvato"); await loadAttendees(selLesson); }
    catch (e) { toast(e.message); }
  }

  // ---------------------------------------------------------------- LEZIONI
  async function drawLezioni(page) {
    courses = await api.get("/api/admin/courses");
    const active = courses.filter((c) => c.active);
    const course = h("select", { id: "lc" }, active.map((c) => h("option", { value: c.id, text: c.nome })));
    const start = h("input", { type: "datetime-local", id: "ls", step: 300 });
    const dur = h("input", { type: "number", id: "ld", min: 30, max: 180, step: 5, value: 60 });
    const rep = h("input", { type: "number", id: "lr", min: 1, max: 52, value: 1 });
    const cap = h("input", { type: "number", id: "lp", min: 1, max: 100, placeholder: String(config.capacity) });
    const out = h("div");
    const form = h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren();
      if (!course.value || !start.value) { out.append(msg("err", "Scegli corso e data/ora di inizio.")); return; }
      try {
        const r = await api.post("/api/admin/lessons", { courseId: Number(course.value), startLocal: start.value.length === 16 ? start.value + ":00" : start.value,
          durationMinutes: Number(dur.value), repeatWeeks: Number(rep.value), capacity: cap.value ? Number(cap.value) : null });
        out.append(msg("ok", r.length + (r.length === 1 ? " lezione creata." : " lezioni create.")));
        await refreshLezioni(listBox);
      } catch (e) { out.append(msg("err", e.message)); }
    } },
      h("div", { class: "row" },
        h("div", {}, h("label", { for: "lc", text: "Corso" }), course),
        h("div", {}, h("label", { for: "ls", text: "Inizio (ora di Roma)" }), start),
        h("div", {}, h("label", { for: "ld", text: "Durata (min)" }), dur),
        h("div", {}, h("label", { for: "lr", text: "Ripeti per N settimane" }), rep),
        h("div", {}, h("label", { for: "lp", text: "Posti (vuoto = " + config.capacity + ")" }), cap)),
      h("button", { class: "btn", type: "submit", style: "margin-top:14px", text: "Crea lezione" }), out);
    const listBox = h("div", { class: "scroll" });
    page.replaceChildren(
      active.length ? h("div", { class: "panel" }, h("h3", { text: "Nuova lezione" }), h("p", { class: "hint", text: "Orari consentiti dalle 08:00 alle 22:00. Una sola lezione per fascia oraria." }), form)
        : msg("warn", "Crea prima almeno un corso attivo (scheda Corsi)."),
      h("h2", { class: "day", text: "Lezioni in corso e prossime" }), listBox);
    await refreshLezioni(listBox);
  }

  async function refreshLezioni(box) {
    const from = new Date(Date.now() - 3 * 36e5).toISOString(), to = new Date(Date.now() + 28 * 864e5).toISOString();
    const ls = await api.get("/api/admin/lessons?from=" + encodeURIComponent(from) + "&to=" + encodeURIComponent(to));
    if (!ls.length) { box.replaceChildren(h("p", { class: "empty", text: "Nessuna lezione nei prossimi 28 giorni." })); return; }
    box.replaceChildren(h("table", {}, h("thead", {}, h("tr", {}, h("th", { text: "Quando" }), h("th", { text: "Corso" }), h("th", { text: "Prenotati" }), h("th", { text: "" }))),
      h("tbody", {}, ls.filter((l) => new Date(l.endAt) > new Date()).map((l) => h("tr", {},
        h("td", { text: fmtDateTime(l.startAt) + " – " + fmtTime(l.endAt) }), h("td", { text: l.courseName + (l.status === "CANCELLED" ? " (annullata)" : "") }),
        h("td", { text: l.booked + " / " + l.capacity }),
        h("td", {}, l.status === "ACTIVE" && new Date(l.startAt) > new Date() ? h("button", { class: "btn small ghost", type: "button", text: "Annulla lezione", onclick: async () => {
          if (!window.confirm("Annullare la lezione? Le " + l.booked + " prenotazioni verranno cancellate.")) return;
          try { const people = await api.del("/api/admin/lessons/" + l.id); toast("Lezione annullata"); if (people.length) warnList(l, people); await refreshLezioni(box); } catch (e) { toast(e.message); }
        } }) : null))))));
  }

  function modal(title, ...nodes) {
    const back = h("div", { class: "modal-back", role: "dialog", "aria-modal": "true", "aria-label": title },
      h("div", { class: "modal" }, h("h3", { text: title }), ...nodes,
        h("button", { class: "btn block dark", type: "button", text: "Chiudi", onclick: () => back.remove() })));
    document.body.append(back);
  }

  function warnList(l, people) {
    modal("Persone da avvisare",
      h("p", { class: "hint", text: l.courseName + " · " + fmtDateTime(l.startAt) + ". L'app lo mostra a chi la apre, ma conviene chiamare o scrivere." }),
      h("ul", {}, people.map((p) => h("li", { text: p.cognome + " " + p.nome + " · " + (p.telefono || p.email) }))));
  }

  // ---------------------------------------------------------------- CORSI
  async function drawCorsi(page) {
    courses = await api.get("/api/admin/courses");
    const nome = h("input", { type: "text", id: "cn", maxlength: 100, required: true });
    const desc = h("input", { type: "text", id: "cd", maxlength: 500 });
    const out = h("div");
    const form = h("form", { novalidate: true, onsubmit: async (ev) => {
      ev.preventDefault(); out.replaceChildren();
      if (!nome.value.trim()) { out.append(msg("err", "Inserisci il nome del corso.")); return; }
      try { await api.post("/api/admin/courses", { nome: nome.value, descrizione: desc.value, active: true }); await drawCorsi(page); toast("Corso creato"); }
      catch (e) { out.append(msg("err", e.message)); }
    } }, h("div", { class: "row" }, h("div", {}, h("label", { for: "cn", text: "Nome corso" }), nome), h("div", {}, h("label", { for: "cd", text: "Descrizione breve" }), desc)),
      h("button", { class: "btn", type: "submit", style: "margin-top:14px", text: "Aggiungi corso" }), out);
    const rows = courses.map((c) => {
      const n = h("input", { type: "text", value: c.nome, maxlength: 100, "aria-label": "Nome" });
      const d = h("input", { type: "text", value: c.descrizione || "", maxlength: 500, "aria-label": "Descrizione" });
      const a = h("input", { type: "checkbox", checked: c.active, "aria-label": "Attivo" });
      return h("tr", {}, h("td", {}, n), h("td", {}, d), h("td", {}, a), h("td", {}, h("button", { class: "btn small ghost", type: "button", text: "Salva", onclick: async () => {
        try { await api.put("/api/admin/courses/" + c.id, { nome: n.value, descrizione: d.value, active: a.checked }); toast("Salvato"); } catch (e) { toast(e.message); }
      } })));
    });
    page.replaceChildren(h("div", { class: "panel" }, h("h3", { text: "Nuovo corso" }), form),
      h("h2", { class: "day", text: "Corsi" }),
      h("div", { class: "scroll" }, h("table", {}, h("thead", {}, h("tr", {}, h("th", { text: "Nome" }), h("th", { text: "Descrizione" }), h("th", { text: "Attivo" }), h("th", { text: "" }))), h("tbody", {}, rows))));
  }

  // ---------------------------------------------------------------- UTENTI
  async function drawUtenti(page) {
    let users = await api.get("/api/admin/users");
    courses = await api.get("/api/admin/courses");
    const pairs = await api.get("/api/admin/enrollments");
    const enr = new Map(); // userId -> Set(courseId)
    for (const p of pairs) { if (!enr.has(p.userId)) enr.set(p.userId, new Set()); enr.get(p.userId).add(p.courseId); }
    const cname = new Map(courses.map((c) => [c.id, c.nome]));
    const editing = new Set(); // utenti con il pannello "Corsi" aperto
    users.sort((a, b) => (a.approved === b.approved ? 0 : a.approved ? 1 : -1));
    const q = h("input", { type: "text", placeholder: "Cerca nome o email", "aria-label": "Cerca" });
    const body = h("tbody");

    const editor = (u) => {
      const mine = enr.get(u.id) || new Set();
      const boxes = courses.filter((c) => c.active || mine.has(c.id)).map((c) => {
        const cb = h("input", { type: "checkbox", checked: mine.has(c.id), "data-course": String(c.id) });
        return { cb, id: c.id, node: h("label", { class: "check inline" }, cb, h("span", { text: c.nome + (c.active ? "" : " (disattivato)") })) };
      });
      const save = h("button", { class: "btn small", type: "button", text: "Salva corsi", onclick: async () => {
        const ids = boxes.filter((b) => b.cb.checked).map((b) => b.id);
        try {
          const r = await api.put("/api/admin/users/" + u.id + "/courses", { courseIds: ids });
          enr.set(u.id, new Set(r)); editing.delete(u.id); toast("Corsi aggiornati"); draw();
        } catch (e) { toast(e.message); }
      } });
      return h("tr", {}, h("td", { colspan: 4 }, h("div", { class: "panel" },
        h("strong", { text: "Corsi di " + u.nome + " " + u.cognome }),
        h("p", { class: "hint", text: "L'utente vede e prenota solo le lezioni dei corsi selezionati. Se togli un corso, le sue prenotazioni future per quel corso vengono annullate." }),
        h("div", { class: "checks" }, boxes.length ? boxes.map((b) => b.node) : h("span", { class: "hint", text: "Crea prima almeno un corso." })),
        h("div", { style: "margin-top:10px" }, save, " ",
          h("button", { class: "btn small ghost", type: "button", text: "Chiudi", onclick: () => { editing.delete(u.id); draw(); } })))));
    };

    const draw = () => {
      const t = q.value.trim().toLowerCase();
      body.replaceChildren(...users.filter((u) => !t || (u.nome + " " + u.cognome + " " + u.email).toLowerCase().includes(t)).flatMap((u) => {
        const blocked = u.blockedUntil && new Date(u.blockedUntil) > new Date();
        const ids = [...(enr.get(u.id) || [])];
        const row = h("tr", {},
          h("td", {}, h("strong", { text: u.cognome + " " + u.nome }), h("div", { class: "hint", text: u.email + (u.telefono ? " · " + u.telefono : "") })),
          h("td", {}, u.role === "ADMIN" ? h("span", { class: "pill dark", text: "Admin" }) : null,
            h("span", { class: "pill" + (u.approved ? " ok" : " warn"), text: u.approved ? "Abilitato" : "In attesa" }),
            blocked ? h("div", { class: "hint", text: "Bloccato fino a " + fmtDateTime(u.blockedUntil) }) : null),
          h("td", {}, u.role === "ADMIN" ? h("span", { class: "hint", text: "Tutti" })
            : ids.length ? h("div", {}, ids.map((id) => h("span", { class: "pill", style: "margin:0 4px 4px 0", text: cname.get(id) || "?" })))
            : h("span", { class: "hint", text: "Nessun corso" })),
          h("td", {}, u.role === "ADMIN" ? null : h("span", {},
            h("button", { class: "btn small ghost", type: "button", text: "Corsi", onclick: () => { editing.has(u.id) ? editing.delete(u.id) : editing.add(u.id); draw(); } }), " ",
            h("button", { class: "btn small" + (u.approved ? " ghost" : ""), type: "button", text: u.approved ? "Revoca" : "Abilita", onclick: async () => {
              try { const r = await api.post("/api/admin/users/" + u.id + "/approval", { approved: !u.approved }); Object.assign(u, r); draw(); } catch (e) { toast(e.message); } } }), " ",
            h("button", { class: "btn small ghost", type: "button", text: blocked ? "Sblocca" : "Blocca 7 gg", onclick: async () => {
              try { const r = await api.post("/api/admin/users/" + u.id + "/block", { days: blocked ? 0 : 7 }); Object.assign(u, r); draw(); } catch (e) { toast(e.message); } } }), " ",
            h("button", { class: "btn small ghost", type: "button", text: "Nuova password", onclick: async () => {
              if (!window.confirm("Generare una password provvisoria per " + u.nome + " " + u.cognome + "? Quella attuale smette di funzionare.")) return;
              try { const r = await api.post("/api/admin/users/" + u.id + "/password");
                modal("Password provvisoria", h("p", { text: "Comunicala a " + u.nome + ". Non sarà più visibile." }), h("p", { class: "secret", text: r.password }));
              } catch (e) { toast(e.message); } } }),
            u.approved ? null : h("button", { class: "btn small ghost", type: "button", text: "Elimina", onclick: async () => {
              if (!window.confirm("Eliminare la richiesta di " + u.nome + " " + u.cognome + "?")) return;
              try { await api.del("/api/admin/users/" + u.id); users = users.filter((x) => x !== u); draw(); } catch (e) { toast(e.message); } } }))));
        return editing.has(u.id) ? [row, editor(u)] : [row];
      }));
    };
    q.addEventListener("input", draw);
    const links = h("p", { class: "hint" });
    if (location.protocol === "https:") links.textContent = "Indirizzo da dare agli allievi: " + location.origin;
    else api.get("/api/admin/network").then((a) => { links.textContent = a.length ? "Indirizzo da aprire sui telefoni (stesso Wi-Fi): " + a.join("  oppure  ") : "Il PC non risulta collegato a una rete."; }).catch(() => {});
    page.replaceChildren(links, h("div", { class: "row" }, h("div", {}, h("label", { text: "Cerca" }), q)),
      h("div", { class: "scroll" }, h("table", {}, h("thead", {}, h("tr", {}, h("th", { text: "Utente" }), h("th", { text: "Stato" }), h("th", { text: "Corsi" }), h("th", { text: "Azioni" }))), body)));
    draw();
  }

  // ---------------------------------------------------------------- boot
  if (api.token) start(); else loginView();
})();

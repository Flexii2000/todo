// Das Brett: Bereiche als Kacheln, Aufgaben mit Unteraufgaben - und daneben
// „Heute", die geholten Aufgaben in eigener Reihenfolge. Jede Antwort des
// Dienstes ist das ganze Brett - hier wird nur gezeichnet, nie gerechnet.
// Einzige Ausnahme ist die Timeline in „Heute": wo ein Block steht, rechnet
// der Browser selbst (wie Fokus), der Dienst kennt nur Beginn und Dauer.
(function () {
  "use strict";

  const boardEl = document.getElementById("board");
  const todayEl = document.getElementById("today");
  const banner = document.getElementById("banner");
  const archive = document.getElementById("archive");
  let showAll = false;

  async function call(method, path, body) {
    const res = await fetch("api/" + path, {
      method,
      headers: body ? { "Content-Type": "application/json" } : {},
      body: body ? JSON.stringify(body) : undefined,
      credentials: "same-origin",
    });
    if (!res.ok) {
      // Fehler kommen als Klartext ("Eine Aufgabe braucht einen Text.").
      throw new Error((await res.text()) || "HTTP " + res.status);
    }
    return res.json();
  }

  function fail(err) {
    banner.textContent = err.message;
    banner.hidden = false;
  }

  // true, wenn der Dienst die Aenderung angenommen hat - sonst kann der Aufrufer
  // zuruecknehmen, was der Browser schon angezeigt hat (Haken, geleertes Feld).
  async function run(method, path, body) {
    try {
      banner.hidden = true;
      render(await call(method, path, body));
      return true;
    } catch (err) {
      fail(err);
      return false;
    }
  }

  const load = () => run("GET", "board" + (showAll ? "?all=true" : ""));

  function fmtDate(iso) {
    const d = new Date(iso);
    return d.toLocaleDateString("de-DE", { day: "2-digit", month: "2-digit" });
  }

  // Die Faelligkeit in der Zeile: eine Woche um heute herum in Tagen, weiter
  // weg als Datum. "in 5 Tagen" sagt mehr als der 9., bei "in 23 Tagen"
  // rechnet man doch wieder ins Datum um. Wie in der App.
  function dueLabel(iso) {
    const [y, m, d] = iso.split("-").map(Number);
    const [ty, tm, td] = today().split("-").map(Number);
    const days = Math.round((Date.UTC(y, m - 1, d) - Date.UTC(ty, tm - 1, td)) / 86400000);
    if (days === 0) return "heute";
    if (days === 1) return "morgen";
    if (days === -1) return "seit gestern";
    if (days >= 2 && days <= 7) return "in " + days + " Tagen";
    if (days <= -2 && days >= -7) return "seit " + (-days) + " Tagen";
    return (days < 0 ? "seit " : "bis ") + fmtDate(iso);
  }

  function fmtDateTime(iso) {
    const d = new Date(iso);
    return d.toLocaleDateString("de-DE", { day: "2-digit", month: "2-digit" }) + " "
      + d.toLocaleTimeString("de-DE", { hour: "2-digit", minute: "2-digit" });
  }

  // Heute in Berlin als yyyy-mm-dd, fuer "ueberfaellig".
  function today() {
    const d = new Date();
    return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-"
      + String(d.getDate()).padStart(2, "0");
  }

  // datetime-local liefert Ortszeit ohne Zone; der Dienst will einen Zeitpunkt.
  function toInstant(local) {
    return new Date(local).toISOString();
  }

  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function addForm(placeholder, onSubmit, cls) {
    const form = el("form", "add" + (cls ? " " + cls : ""));
    const input = el("input");
    input.placeholder = placeholder;
    input.maxLength = 200;
    const button = el("button", null, "+");
    form.append(input, button);
    form.addEventListener("submit", async (ev) => {
      ev.preventDefault();
      const value = input.value.trim();
      if (!value) return;
      input.value = "";
      // Scheitert der Aufruf, steht der Text wieder da - sonst waere er weg.
      if (!(await onSubmit(value)) && !input.value) input.value = value;
    });
    return form;
  }

  // Der Link einer Aufgabe, etwa auf die Wunsch-Seite, von der sie stammt: ein
  // eigenes kleines Ziel neben dem Text, damit der Klick auf den Text weiter
  // die Details aufklappt. Nur http(s) - der Dienst laesst nichts anderes
  // durch, aber ein href mit javascript: waere hier ausfuehrbarer Code.
  function linkTo(url) {
    if (!url || !/^https?:\/\//i.test(url)) return null;
    const a = el("a", "link", "↗");
    a.href = url;
    a.target = "_blank";
    a.rel = "noopener noreferrer";
    a.title = "Link öffnen";
    a.setAttribute("aria-label", "Link öffnen");
    // Sonst klappt derselbe Klick auch noch die Details auf.
    a.addEventListener("click", (ev) => ev.stopPropagation());
    return a;
  }

  // Die Sonne fuer „Heute": ausgefuellt, wenn die Aufgabe dort steht.
  function sun(filled) {
    const ns = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(ns, "svg");
    svg.setAttribute("viewBox", "0 0 16 16");
    svg.setAttribute("aria-hidden", "true");
    const core = document.createElementNS(ns, "circle");
    core.setAttribute("cx", "8"); core.setAttribute("cy", "8"); core.setAttribute("r", "3");
    core.setAttribute("fill", filled ? "currentColor" : "none");
    core.setAttribute("stroke", "currentColor"); core.setAttribute("stroke-width", "1.5");
    const rays = document.createElementNS(ns, "path");
    rays.setAttribute("d", "M8 1.2v1.6M8 13.2v1.6M1.2 8h1.6M13.2 8h1.6M3.2 3.2l1.1 1.1M11.7 11.7l1.1 1.1"
      + "M3.2 12.8l1.1-1.1M11.7 4.3l1.1-1.1");
    rays.setAttribute("stroke", "currentColor"); rays.setAttribute("stroke-width", "1.5");
    rays.setAttribute("stroke-linecap", "round");
    svg.append(core, rays);
    return svg;
  }

  // Die Uhr fuer „einplanen", im Stil der Sonne.
  function clock() {
    const ns = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(ns, "svg");
    svg.setAttribute("viewBox", "0 0 16 16");
    svg.setAttribute("aria-hidden", "true");
    const face = document.createElementNS(ns, "circle");
    face.setAttribute("cx", "8"); face.setAttribute("cy", "8"); face.setAttribute("r", "6.2");
    face.setAttribute("fill", "none"); face.setAttribute("stroke", "currentColor");
    face.setAttribute("stroke-width", "1.5");
    const hands = document.createElementNS(ns, "path");
    hands.setAttribute("d", "M8 4.6V8l2.4 1.5");
    hands.setAttribute("fill", "none"); hands.setAttribute("stroke", "currentColor");
    hands.setAttribute("stroke-width", "1.5"); hands.setAttribute("stroke-linecap", "round");
    svg.append(face, hands);
    return svg;
  }

  // opts.pin: der Knopf „Heute" (holen oder wieder rausnehmen), opts.unpin:
  // „Raus" in „Heute" selbst, opts.del: „Löschen" - ohne Angabe da.
  // opts.context: was in „Heute" vor bzw. hinter dem Text steht.
  // opts.plan: der Eintrag aus „Heute", den die Uhr auf die naechste Viertelstunde legt.
  function todoItem(todo, opts) {
    opts = opts || {};
    const li = el("li", "todo" + (todo.doneAt ? " done" : ""));
    const box = el("input");
    box.type = "checkbox";
    box.checked = !!todo.doneAt;
    box.title = todo.doneAt ? "Wieder öffnen" : "Erledigt";
    box.addEventListener("change", async () => {
      const wanted = box.checked;
      // Der Browser hat den Haken schon gesetzt; nimmt der Dienst ihn nicht an,
      // stuende sonst ein Haken da, den es nicht gibt.
      if (!(await run(wanted ? "POST" : "DELETE", "todos/" + todo.id + "/done"))) box.checked = !wanted;
    });
    const title = el("span", "title");
    // „Hausarbeit ›" vor einer einzeln geholten Unteraufgabe.
    if (opts.parentTitle) title.append(el("span", "crumb", opts.parentTitle + " ›"));
    title.append(todo.title);
    if (opts.areaName) title.append(el("span", "where", opts.areaName));
    const link = linkTo(todo.link);
    if (link) title.append(link);
    if (todo.dueAt) {
      const due = el("span", "due" + (!todo.doneAt && todo.dueAt < today() ? " overdue" : ""),
        dueLabel(todo.dueAt));
      title.append(due);
    }
    if (todo.reminders && todo.reminders.length) {
      title.append(el("span", "bell", "⏰ " + todo.reminders.length));
    }
    // Eingeplant auf der Timeline (seit 15.12.) - in der Liste nur zu sehen.
    if (todo.slot) {
      const hm = (iso) => new Date(iso).toLocaleTimeString("de-DE", { hour: "2-digit", minute: "2-digit" });
      title.append(el("span", "bell", "🕒 " + hm(todo.slot.start) + "–" + hm(todo.slot.end)));
    }
    li.append(box, title);
    // Aufklappen: Faelligkeit und Erinnerungen. Ein Klick auf den Text.
    title.style.cursor = "pointer";
    title.title = "Fälligkeit und Erinnerungen";
    title.addEventListener("click", () => {
      // Das click-Event nach einem Ziehen auf die Timeline gehoert noch dazu.
      if (Date.now() < suppressClickUntil) return;
      toggleDetails(li, todo);
    });
    // Die Knoepfe in einer eigenen Gruppe: bei langen Texten rutschen sie
    // unter den Titel, statt ihn in eine schmale Spalte zu quetschen.
    const actions = el("span", "actions");
    li.append(actions);
    // Erledigtes holt man nicht mehr nach „Heute" - steht es schon dort, laesst
    // es sich trotzdem wieder rausnehmen.
    if (opts.pin && (!todo.doneAt || todo.today)) {
      // Eine Sonne statt des Worts: mit „Heute" neben „Löschen" rutschten die
      // Knoepfe jeder Zeile unter den Text, und die Kacheln wurden doppelt so hoch.
      const pin = el("button", "x pin" + (todo.today ? " on" : ""));
      pin.append(sun(todo.today));
      pin.type = "button";
      pin.title = todo.today ? "Aus Heute nehmen" : "Nach Heute holen";
      pin.setAttribute("aria-label", pin.title);
      pin.setAttribute("aria-pressed", todo.today ? "true" : "false");
      pin.addEventListener("click", () =>
        run(todo.today ? "DELETE" : "POST", "todos/" + todo.id + "/today"));
      actions.append(pin);
    }
    // In „Heute": auf die naechste Viertelstunde legen, ohne zu ziehen.
    if (opts.plan) {
      const plan = el("button", "x plan");
      plan.append(clock());
      plan.type = "button";
      plan.title = "Ab der nächsten Viertelstunde einplanen (30 min)";
      plan.setAttribute("aria-label", plan.title);
      plan.addEventListener("click", () => planNext(opts.plan));
      actions.append(plan);
    }
    if (opts.unpin) {
      const out = el("button", "x", "Raus");
      out.type = "button";
      out.title = "Aus Heute nehmen - im Bereich bleibt sie";
      out.addEventListener("click", () => run("DELETE", "todos/" + todo.id + "/today"));
      actions.append(out);
    }
    if (opts.del !== false) {
      const x = el("button", "x del", "Löschen");
      x.type = "button";
      x.title = "Wirklich löschen, nicht nur ausblenden";
      x.addEventListener("click", () => run("DELETE", "todos/" + todo.id));
      actions.append(x);
    }
    return li;
  }

  // Die leere Zeile unter den Unteraufgaben: gestrichelter Kreis und ein
  // Feld, das man einfach befuellt. Vorher war das ein Knopf "+ Unteraufgabe"
  // in der Zeile - den fand niemand. Kein Platzhaltertext: der Kreis allein
  // sagt genug, der Text war Felix zu viel (2026-09-22); die Beschriftung
  // fuer Screenreader bleibt. Seit 2026-10-27 nur, wenn die Maus ueber der
  // Aufgabe steht - siehe style.css.
  function ghostItem(area, todo) {
    const li = el("li", "todo ghost");
    const form = el("form", "ghost");
    const input = el("input");
    input.setAttribute("aria-label", "Unteraufgabe zu „" + todo.title + "“");
    form.append(el("span", "ring"), input);
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const text = input.value.trim();
      if (!text) return;
      input.value = "";
      if (!(await run("POST", "todos", { areaId: area.id, parentId: todo.id, title: text })) && !input.value) {
        input.value = text;
      }
    });
    li.append(form);
    return li;
  }

  // Das Detailfeld unter einer Aufgabe: Faelligkeit setzen, Erinnerungen
  // anlegen und entfernen. Ein zweiter Klick auf den Text klappt es zu.
  function toggleDetails(li, todo) {
    const next = li.nextSibling;
    if (next && next.classList && next.classList.contains("details")) { next.remove(); return; }
    const box = el("div", "details");

    const dueRow = el("div", "row");
    dueRow.append(el("span", "lbl", "Fällig"));
    const due = el("input");
    due.type = "date";
    due.value = todo.dueAt || "";
    const dueSave = el("button", "mini", "Speichern");
    dueSave.type = "button";
    dueSave.addEventListener("click", () =>
      run("PUT", "todos/" + todo.id, { title: todo.title, dueAt: due.value || null }));
    const dueClear = el("button", "mini quiet", "Keine");
    dueClear.type = "button";
    dueClear.addEventListener("click", () =>
      run("PUT", "todos/" + todo.id, { title: todo.title, dueAt: null }));
    dueRow.append(due, dueSave, dueClear);
    box.append(dueRow);

    const remRow = el("div", "row");
    remRow.append(el("span", "lbl", "Erinnern"));
    const at = el("input");
    at.type = "datetime-local";
    const add = el("button", "mini", "+");
    add.type = "button";
    add.addEventListener("click", () => {
      if (!at.value) return;
      run("POST", "todos/" + todo.id + "/reminders", { at: toInstant(at.value) });
    });
    remRow.append(at, add);
    box.append(remRow);

    if (todo.reminders && todo.reminders.length) {
      const list = el("ul", "reminders");
      for (const r of todo.reminders) {
        const item = el("li", r.sentAt ? "sent" : "", fmtDateTime(r.at) + (r.sentAt ? " (geschickt)" : ""));
        const del = el("button", "x", "×");
        del.type = "button";
        del.addEventListener("click", () => run("DELETE", "todos/" + todo.id + "/reminders/" + r.id));
        item.append(del);
        list.append(item);
      }
      box.append(list);
    }
    li.after(box);
  }

  function areaTile(area) {
    const tile = el("section", "area");
    const h2 = el("h2");
    h2.append(el("span", null, area.name), el("span", "count", area.openCount + " offen"));
    const tools = el("span", "tools");
    const rename = el("button", "x", "✎");
    rename.type = "button"; rename.title = "Umbenennen";
    rename.addEventListener("click", () => {
      const name = prompt("Neuer Name für den Bereich:", area.name);
      if (name && name.trim() && name.trim() !== area.name) run("PUT", "areas/" + area.id, { name: name.trim() });
    });
    const del = el("button", "x", "×");
    del.type = "button"; del.title = "Bereich löschen";
    del.addEventListener("click", () => {
      if (confirm("Bereich „" + area.name + "“ mit allen Aufgaben löschen?")) run("DELETE", "areas/" + area.id);
    });
    tools.append(rename, del);
    h2.append(tools);
    tile.append(h2);

    const list = el("ul", "todos");
    for (const todo of area.todos) {
      // Aufgabe und Unteraufgaben als eine Gruppe: ueber ihr klappt die leere
      // Zeile auf (style.css), und sie bleibt offen, solange die Maus von der
      // Aufgabe zu ihr hinunterfaehrt.
      const group = el("li", "group");
      const inner = el("ul", "todos");
      inner.append(todoItem(todo, { pin: true }));
      // Unteraufgaben, darunter bei offenen Aufgaben die leere Zeile. Steht die
      // Aufgabe in „Heute", kommen ihre Unteraufgaben ohnehin mit.
      if (todo.children.length || !todo.doneAt) {
        const sub = el("ul", "todos");
        for (const child of todo.children) sub.append(todoItem(child, { pin: !todo.today }));
        if (!todo.doneAt) sub.append(ghostItem(area, todo));
        inner.append(sub);
      }
      group.append(inner);
      list.append(group);
    }
    tile.append(list);
    tile.append(addForm("Neue Aufgabe", (text) =>
      run("POST", "todos", { areaId: area.id, title: text })));
    return tile;
  }

  // „Heute": eine Liste statt Kacheln, in Felix' Reihenfolge, zum Ziehen am
  // Griff. Heute Erledigtes bleibt an seinem Platz. Unten das Feld fuer
  // Aufgaben, die keiner Liste gehoeren.
  // „Heute" in zwei Kacheln, immer beide (Felix, 15.12. abends: „ich will da
  // immer beides sehen"): links die Liste in Felix' Reihenfolge, rechts die
  // Timeline. Auf dem Handy untereinander, die Liste zuerst. Aus der Liste
  // zieht man Aufgaben auf eine Uhrzeit (am Text), geordnet wird am Griff.
  function todayPanel(today, calendar) {
    const tile = el("section", "area today-list");
    const h2 = el("h2");
    h2.append(el("span", null, new Date().toLocaleDateString("de-DE",
      { weekday: "long", day: "2-digit", month: "2-digit" })),
      el("span", "count", today.openCount + " offen"));
    tile.append(h2);

    // Erst die Timeline: die Liste braucht ihren Tag (was heute eingeplant ist).
    const timeline = timelineTile(today, calendar);
    const plannedToday = new Set(timeline.model.planned.map((p) => p.id));

    const list = el("ul", "todos ranked");
    for (const item of today.items) {
      const entry = el("li", "item");
      entry.dataset.id = item.todo.id;
      const inner = el("ul", "todos");
      const adHoc = !item.areaId;
      const open = !item.todo.doneAt;
      const row = todoItem(item.todo, {
        unpin: !adHoc, del: adHoc, areaName: item.areaName, parentTitle: item.parentTitle,
        plan: open && !plannedToday.has(item.todo.id) ? item : null });
      // Der Griff auch an Erledigtem: es steht zwischen den offenen, und eine
      // Reihenfolge ohne es schoebe es beim Dienst ans Ende.
      const grip = el("span", "grip", "⠿");
      grip.title = "Ziehen zum Ordnen";
      grip.setAttribute("aria-label", "Ziehen zum Ordnen");
      row.prepend(grip);
      // Am Text auf die Timeline ziehen - nur Offenes, wie in Fokus. Ein Klick auf
      // den Text klappt weiter die Details auf.
      if (open) {
        const title = row.querySelector(".title");
        title.classList.add("plannable");
        pressDrag(title, listGesture(title, item, timeline.model));
      }
      inner.append(row);
      if (item.todo.children.length) {
        const sub = el("ul", "todos");
        for (const child of item.todo.children) sub.append(todoItem(child, { del: false }));
        inner.append(sub);
      }
      entry.append(inner);
      list.append(entry);
    }
    sortable(list);
    const scroll = el("div", "today-scroll");
    scroll.append(list);
    scroll.addEventListener("scroll", () => { savedListScroll = scroll.scrollTop; }, { passive: true });
    tile.append(scroll);
    tile.append(addForm("Neue Aufgabe", (text) => run("POST", "todos", { title: text, today: true })));
    todayEl.replaceChildren(tile, timeline.tile);
    if (savedListScroll) scroll.scrollTop = savedListScroll;
    afterTimelineRender();
  }

  // Ziehen am Griff, mit Maus und Finger (Pointer Events statt HTML-Drag-and-
  // Drop - das kennt auf dem Handy keinen Finger). Die Zeile wandert sofort;
  // losgelassen geht die neue Reihenfolge an den Dienst.
  function sortable(list) {
    const rows = () => [...list.querySelectorAll(":scope > li.item")];
    list.addEventListener("pointerdown", (ev) => {
      const grip = ev.target.closest(".grip");
      if (!grip) return;
      const row = grip.closest("li.item");
      const before = rows().map((r) => r.dataset.id).join();
      ev.preventDefault();
      row.classList.add("dragging");
      const move = (e) => {
        const others = rows().filter((r) => r !== row);
        const next = others.find((r) => {
          const box = r.getBoundingClientRect();
          return e.clientY < box.top + box.height / 2;
        });
        if (next) list.insertBefore(row, next);
        else if (others.length) others[others.length - 1].after(row);
      };
      const end = async () => {
        document.removeEventListener("pointermove", move);
        document.removeEventListener("pointerup", end);
        document.removeEventListener("pointercancel", end);
        row.classList.remove("dragging");
        const ids = rows().map((r) => r.dataset.id);
        if (ids.join() === before) return;
        // Nimmt der Dienst sie nicht an, stuende sonst eine Reihenfolge da, die es nicht gibt.
        if (!(await run("PUT", "today", { ids }))) load();
      };
      // Am Dokument, nicht am Griff: die Zeile wandert beim Ziehen im DOM, und
      // ein umgehaengtes Element verliert seinen Pointer-Capture - danach kaeme
      // am Griff nichts mehr an, auch nicht das Loslassen.
      document.addEventListener("pointermove", move);
      document.addEventListener("pointerup", end);
      document.addEventListener("pointercancel", end);
    });
  }

  // ---------------------------------------------------------------------------
  // Die Timeline neben „Heute" (seit 15.12., wie in Fokus): der Tag von 6 bis
  // 24 Uhr, Felix' Termine als feste graue Bloecke, darauf die Aufgaben aus
  // „Heute", die er aus der Liste daneben dorthin zieht.
  //
  // Gerechnet wird in Minuten des Tages nach der Uhr des Browsers (0 =
  // Mitternacht, 1440 = Mitternacht danach) - an den Tagen der Zeitumstellung
  // liegt 14:00 so trotzdem auf der 14-Uhr-Linie. Die Rechnung ist dieselbe
  // wie in cockpit-ios (TodayTimelineLayout.swift).
  // ---------------------------------------------------------------------------

  const TL = {
    grid: 15,        // Raster beim Ziehen und beim Aendern der Laenge
    fresh: 30,       // so lang ist ein frisch eingeplanter Block (Felix, 15.12.)
    min: 15,         // kuerzer wird ein Block nicht
    startHour: 6,    // frueher nur, wenn heute schon etwas vorher liegt
    hourPx: 60,
    hold: 300,       // so lange liegt der Finger still, bevor er zieht statt scrollt
    staleMs: 60 * 60 * 1000,
  };
  // Bis 15.12. abends gab es einen Umschalter Liste/Timeline; sein gemerkter
  // Wert ist ohne Bedeutung und fliegt raus.
  try { localStorage.removeItem("todo.todayLayout"); } catch (e) { /* ohne Speicher nichts zu tun */ }

  let lastBoard = null;
  let lastRenderAt = 0;
  let current = null;        // die gezeichnete Timeline: {scroller, lane, scale, nowLine}
  let jumpToNow = true;      // beim naechsten sichtbaren Zeichnen zur Uhrzeit springen
  let savedScroll = null;    // Scrollstand ueber ein Neuzeichnen hinweg
  let savedListScroll = 0;   // dasselbe fuer die Liste daneben
  let drag = null;           // laufendes Ziehen - solange wartet ein neues Brett
  let pendingBoard = null;
  let suppressClickUntil = 0;
  let menuEl = null;

  const pad2 = (n) => String(n).padStart(2, "0");
  const hm = (date) => pad2(date.getHours()) + ":" + pad2(date.getMinutes());
  // 1440 als „24:00", nicht als „00:00" - ein Block bis Mitternacht endet heute.
  const hmMinute = (m) => pad2(Math.floor(m / 60)) + ":" + pad2(m % 60);
  const midnight = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
  const sameDay = (a, b) => a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth()
    && a.getDate() === b.getDate();

  function durationLabel(minutes) {
    if (minutes < 60) return minutes + " min";
    if (minutes % 60 === 0) return minutes / 60 + " h";
    return String(minutes / 60).replace(".", ",") + " h";
  }

  // Bei einer einzeln geholten Unteraufgabe mit der Aufgabe darueber, wie in der Liste.
  const itemTitle = (item) => (item.parentTitle ? item.parentTitle + " › " : "") + item.todo.title;

  // Uhrzeit <-> Hoehe, das Raster und wohin ein Block faellt.
  function makeScale(now, earliest) {
    const day = midnight(now);
    const next = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1);
    let startHour = TL.startHour;
    if (earliest && sameDay(earliest, now)) startHour = Math.min(startHour, earliest.getHours());
    const s = {
      day, next, startHour, endHour: 24,
      startMinute: startHour * 60, endMinute: 1440,
      ppm: TL.hourPx / 60,
    };
    s.height = (s.endMinute - s.startMinute) * s.ppm;
    // Was vor dem Tag liegt, ist 0, was danach liegt, 1440.
    s.minuteOf = (date) => {
      if (date <= day) return 0;
      if (date >= next) return 1440;
      return date.getHours() * 60 + date.getMinutes() + date.getSeconds() / 60;
    };
    s.dateAt = (m) => {
      if (m >= 1440) return next;
      const v = Math.max(0, m);
      return new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(v / 60), v % 60);
    };
    s.y = (m) => (m - s.startMinute) * s.ppm;
    s.minuteAtY = (y) => s.startMinute + y / s.ppm;
    // So, dass der Block ganz auf die Timeline passt.
    s.clamp = (start, minutes) => Math.min(Math.max(start, s.startMinute), Math.max(s.startMinute, s.endMinute - minutes));
    // Die Viertelstunde, in der Zeiger oder Finger steht. Der Hauch: aus 15:00
    // darf durch Rundung nie 14:59,99 werden.
    s.snapped = (y, minutes) => s.clamp(Math.floor(s.minuteAtY(y) / TL.grid + 1e-6) * TL.grid, minutes);
    s.moved = (start, dy, minutes) => s.clamp(start + Math.round(dy / s.ppm / TL.grid) * TL.grid, minutes);
    s.resized = (minutes, start, dy) => {
      const snapped = Math.round((minutes + dy / s.ppm) / TL.grid) * TL.grid;
      return Math.min(Math.max(snapped, TL.min), Math.max(TL.min, s.endMinute - start));
    };
    // Die naechste volle Viertelstunde ab jetzt - wohin ein angeklickter Eintrag kommt.
    s.nextQuarter = (date, minutes) => s.clamp(Math.ceil(s.minuteOf(date) / TL.grid - 1e-6) * TL.grid, minutes);
    return s;
  }

  // Ueberlappende Bloecke nebeneinander, wie im Kalender: jede Gruppe
  // zusammenhaengender Ueberschneidungen teilt sich die Breite, ein Block nimmt
  // die erste freie Spalte. Termine und Aufgaben gemeinsam. Kurze Bloecke zaehlen
  // so lang, wie sie gezeichnet werden, sonst ueberdeckten sie sich.
  function placeColumns(blocks) {
    const sorted = blocks.slice().sort((a, b) =>
      a.start - b.start || b.end - a.end || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
    const result = {};
    let group = [];
    let ends = [];
    let groupEnd = -Infinity;
    const close = () => {
      for (const m of group) result[m.id] = { column: m.column, columns: ends.length };
      group = [];
      ends = [];
    };
    for (const b of sorted) {
      const end = Math.max(b.end, b.start + TL.min);
      if (b.start >= groupEnd) { close(); groupEnd = end; } else groupEnd = Math.max(groupEnd, end);
      let free = ends.findIndex((e) => e <= b.start);
      if (free < 0) { ends.push(end); free = ends.length - 1; } else ends[free] = end;
      group.push({ id: b.id, column: free });
    }
    close();
    return result;
  }

  // Was die Timeline zeigt - fertig sortiert und verteilt.
  function timelineModel(today, calendar, now) {
    const day = midnight(now);
    const next = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1);
    const onDay = ((calendar && calendar.events) || [])
      .map((e) => ({ id: e.id, title: e.title, allDay: e.allDay, start: new Date(e.start), end: new Date(e.end) }))
      .filter((e) => e.start < next && (e.end > day || (+e.end === +e.start && e.start >= day)));
    const timed = onDay.filter((e) => !e.allDay).sort((a, b) => a.start - b.start);
    // Ein Plan von einem anderen Tag zaehlt hier nicht: den von gestern schickt der
    // Dienst nicht, einer fuer morgen steht in der Leiste.
    const slotted = today.items.filter((i) => i.todo.slot && sameDay(new Date(i.todo.slot.start), now));
    const starts = timed.map((e) => e.start).filter((d) => d >= day)
      .concat(slotted.map((i) => new Date(i.todo.slot.start)));
    const earliest = starts.length ? new Date(Math.min(...starts)) : null;
    const scale = makeScale(now, earliest);
    const planned = slotted.map((i) => ({
      item: i, id: i.todo.id, minutes: i.todo.slot.minutes,
      start: Math.round(scale.minuteOf(new Date(i.todo.slot.start))),
    }));
    const plannedIds = new Set(planned.map((p) => p.id));
    const blocks = timed.map((e) => ({ id: "e:" + e.id, start: scale.minuteOf(e.start), end: scale.minuteOf(e.end) }))
      .concat(planned.map((p) => ({ id: "t:" + p.id, start: p.start, end: p.start + p.minutes })));
    return {
      scale, planned, events: timed,
      allDay: onDay.filter((e) => e.allDay),
      // Offenes aus „Heute" ohne Platz von heute - die Leiste unten.
      unplanned: today.items.filter((i) => !i.todo.doneAt && !plannedIds.has(i.todo.id)),
      placements: placeColumns(blocks),
    };
  }

  // Ohne Termine oder mit einem alten Stand sagt die Timeline es - sonst saehe
  // ein leerer Tag aus wie ein freier.
  function calendarNote(calendar, now) {
    if (!calendar) return "Termine sind noch nicht da.";
    if (now - new Date(calendar.syncedAt) <= TL.staleMs) return null;
    return "Termine nicht aktuell – Stand " + fmtDateTime(calendar.syncedAt) + ".";
  }

  // Wo ein Block steht: kurze mindestens eine Viertelstunde hoch, alles auf der Timeline.
  function boxFor(scale, start, end, placement) {
    const top = Math.min(Math.max(start, scale.startMinute), scale.endMinute - TL.min);
    const bottom = Math.min(Math.max(end, top + TL.min), scale.endMinute);
    const p = placement || { column: 0, columns: 1 };
    return {
      top: scale.y(top), height: Math.max((bottom - top) * scale.ppm - 2, 14),
      left: (p.column / p.columns) * 100, width: 100 / p.columns,
    };
  }

  function placeBox(node, box) {
    node.style.top = box.top + "px";
    node.style.height = box.height + "px";
    node.style.left = box.left + "%";
    node.style.width = "calc(" + box.width + "% - 2px)";
    // Kurze Bloecke in einer Zeile, mittlere mit einer Zeile Titel - sonst
    // laege der Text unter dem Griff.
    node.classList.toggle("short", box.height < 30);
    node.classList.toggle("mid", box.height >= 30 && box.height < 56);
  }

  function timelineTile(today, calendar) {
    const now = new Date();
    const model = timelineModel(today, calendar, now);
    const scale = model.scale;
    const tile = el("section", "area today-timeline");
    const h2 = el("h2");
    h2.append(el("span", null, "Timeline"));
    tile.append(h2);
    const wrap = el("div", "tl");

    const note = calendarNote(calendar, now);
    if (model.allDay.length || note) {
      const head = el("div", "tl-head");
      if (model.allDay.length) {
        const caps = el("div", "tl-allday");
        for (const e of model.allDay) {
          const cap = el("span", "tl-cap", e.title);
          cap.title = "Ganztägig: " + e.title;
          caps.append(cap);
        }
        head.append(caps);
      }
      if (note) head.append(el("p", "tl-note", note));
      wrap.append(head);
    }
    // Ohne die Leiste von frueher muss die Timeline selbst sagen, wie etwas
    // auf sie kommt - solange es noch Offenes ohne Uhrzeit gibt.
    if (model.unplanned.length) {
      wrap.append(el("p", "tl-hint", "Aufgaben aus der Liste hierher ziehen – oder die Uhr daneben für die nächste Viertelstunde."));
    }

    const scroller = el("div", "tl-scroll");
    const body = el("div", "tl-body");
    const hours = el("div", "tl-hours");
    const lane = el("div", "tl-lane");
    hours.setAttribute("aria-hidden", "true");
    hours.style.height = lane.style.height = scale.height + "px";
    for (let h = scale.startHour; h <= scale.endHour; h++) {
      if (h < scale.endHour) {
        const label = el("span", "tl-hour", pad2(h) + ":00");
        label.style.top = scale.y(h * 60) + "px";
        hours.append(label);
        const half = el("div", "tl-line half");
        half.style.top = scale.y(h * 60 + 30) + "px";
        lane.append(half);
      }
      const line = el("div", "tl-line");
      line.style.top = scale.y(h * 60) + "px";
      lane.append(line);
    }

    for (const e of model.events) {
      const node = el("div", "tl-block tl-event");
      const start = scale.minuteOf(e.start);
      const end = scale.minuteOf(e.end);
      placeBox(node, boxFor(scale, start, end, model.placements["e:" + e.id]));
      const time = hm(e.start) + "–" + (e.end >= scale.next ? "24:00" : hm(e.end));
      node.append(el("span", "t", e.title), el("span", "when", time));
      node.setAttribute("aria-label", "Termin " + e.title + ", " + time);
      lane.append(node);
    }
    for (const p of model.planned) lane.append(todoBlock(p, model));

    const nowLine = el("div", "tl-now");
    nowLine.setAttribute("aria-hidden", "true");
    lane.append(nowLine);

    body.append(hours, lane);
    scroller.append(body);
    scroller.addEventListener("scroll", () => { savedScroll = scroller.scrollTop; }, { passive: true });
    wrap.append(scroller);
    tile.append(wrap);
    current = { scroller, lane, scale, nowLine };
    placeNowLine();
    return { tile, model };
  }

  // Die rote Linie bei der aktuellen Uhrzeit - jede halbe Minute nachgezogen.
  function placeNowLine() {
    if (!current) return;
    const now = new Date();
    const minute = current.scale.minuteOf(now);
    const show = sameDay(now, current.scale.day) && minute >= current.scale.startMinute;
    current.nowLine.hidden = !show;
    if (show) current.nowLine.style.top = current.scale.y(minute) + "px";
  }

  // Nach dem Zeichnen: Scrollstand zurueck - oder, beim Oeffnen, zur Uhrzeit.
  // Auf einem versteckten Reiter geht beides nicht, dann beim Zeigen (showView).
  function afterTimelineRender() {
    if (!current || todayEl.hidden) return;
    const sc = current.scroller;
    if (!sc.clientHeight) return;
    if (jumpToNow || savedScroll == null) {
      const now = new Date();
      const y = sameDay(now, current.scale.day) ? current.scale.y(current.scale.minuteOf(now)) : 0;
      sc.scrollTop = Math.max(0, y - sc.clientHeight / 3);
      jumpToNow = false;
    } else {
      sc.scrollTop = savedScroll;
    }
    savedScroll = sc.scrollTop;
  }

  function todoBlock(p, model) {
    const scale = model.scale;
    const todo = p.item.todo;
    const node = el("div", "tl-block tl-todo" + (todo.doneAt ? " done" : ""));
    node.tabIndex = 0;
    node.setAttribute("role", "button");
    node.dataset.id = todo.id;
    const placement = model.placements["t:" + p.id];
    const title = el("span", "t", itemTitle(p.item));
    const when = el("span", "when");
    node.append(title, when);
    const show = (v) => {
      placeBox(node, boxFor(scale, v.start, v.start + v.minutes, placement));
      when.textContent = hmMinute(v.start) + "–" + hmMinute(v.start + v.minutes);
      node.setAttribute("aria-label", itemTitle(p.item) + ", " + when.textContent
        + (todo.doneAt ? ", erledigt" : "") + ". Klicken für Dauer, Abhaken und Entfernen");
    };
    show(p);

    pressDrag(node, blockGesture(node, p, scale, show, "move"));
    if (!todo.doneAt && node.style.height && parseFloat(node.style.height) >= 28) {
      const grip = el("span", "tl-grip");
      grip.title = "Ziehen ändert die Dauer";
      node.append(grip);
      pressDrag(grip, blockGesture(node, p, scale, show, "resize"), true);
    }
    node.addEventListener("click", () => {
      if (Date.now() < suppressClickUntil) return;
      openMenu(node, p, scale);
    });
    node.addEventListener("keydown", (ev) => {
      if (ev.key === "Enter" || ev.key === " ") { ev.preventDefault(); openMenu(node, p, scale); }
    });
    return node;
  }

  // Verschieben in Viertelstunden oder die Laenge am Griff unten.
  function blockGesture(node, p, scale, show, kind) {
    return {
      scrolls: "always",
      start(g) {
        closeMenu();
        g.scroll0 = current.scroller.scrollTop;
        g.value = { start: p.start, minutes: p.minutes };
        node.classList.add("lifted");
      },
      move(g) {
        const dy = g.y - g.y0 + current.scroller.scrollTop - g.scroll0;
        g.value = kind === "move"
          ? { start: scale.moved(p.start, dy, p.minutes), minutes: p.minutes }
          : { start: p.start, minutes: scale.resized(p.minutes, p.start, dy) };
        show(g.value);
      },
      end(g, released) {
        node.classList.remove("lifted");
        const v = g.value;
        if (!released || v.start === p.start && v.minutes === p.minutes) { show(p); return false; }
        // Der Block bleibt, wo er losgelassen wurde, bis das Brett kommt.
        setSlot(p.id, scale, v.start, v.minutes);
        return true;
      },
    };
  }

  async function setSlot(id, scale, start, minutes) {
    const ok = await run("PUT", "todos/" + id + "/slot", { start: scale.dateAt(start).toISOString(), minutes });
    // Nimmt der Dienst es nicht an, stuende sonst ein Plan da, den es nicht gibt.
    if (!ok && lastBoard) render(lastBoard);
  }

  // Die Uhr an einer Zeile der Liste: ab der naechsten Viertelstunde, 30 Minuten.
  function planNext(item) {
    if (!current) return;
    const scale = current.scale;
    setSlot(item.todo.id, scale, scale.nextQuarter(new Date(), TL.fresh), TL.fresh);
  }

  // Aus der Liste auf eine Uhrzeit: beginnt in der Viertelstunde unter dem
  // Zeiger. Neu Eingeplantes dauert 30 Minuten, ein schon heute eingeplanter
  // Eintrag behaelt seine Laenge (wie in Fokus).
  function listGesture(source, item, model) {
    const scale = model.scale;
    const planned = model.planned.find((p) => p.id === item.todo.id);
    const minutes = planned ? planned.minutes : TL.fresh;
    let ghost = null;
    let preview = null;
    const target = (g) => {
      const r = current.scroller.getBoundingClientRect();
      const top = Math.max(r.top, 0);
      const bottom = Math.min(r.bottom, window.innerHeight);
      if (g.x < r.left || g.x > r.right || g.y < top || g.y > bottom) return null;
      return scale.snapped(g.y - current.lane.getBoundingClientRect().top, minutes);
    };
    return {
      scrolls: "inside",
      start(g) {
        closeMenu();
        ghost = el("div", "tl-ghost", itemTitle(item));
        document.body.append(ghost);
        source.closest("li.todo").classList.add("lifted");
        this.move(g);
      },
      move(g) {
        ghost.style.transform = "translate(" + (g.x - 14) + "px," + (g.y - 18) + "px)";
        g.target = target(g);
        current.lane.classList.toggle("drop", g.target != null);
        if (g.target == null) {
          if (preview) { preview.remove(); preview = null; }
          return;
        }
        if (!preview) {
          preview = el("div", "tl-block tl-preview");
          preview.append(el("span", "t", itemTitle(item)), el("span", "when"));
          current.lane.append(preview);
        }
        placeBox(preview, boxFor(scale, g.target, g.target + minutes));
        preview.lastChild.textContent = hmMinute(g.target) + "–" + hmMinute(g.target + minutes);
      },
      end(g, released) {
        ghost.remove();
        source.closest("li.todo").classList.remove("lifted");
        current.lane.classList.remove("drop");
        if (!released || g.target == null || (planned && g.target === planned.start)) {
          if (preview) preview.remove();
          return false;
        }
        // Die Vorschau bleibt stehen, bis das Brett kommt.
        setSlot(item.todo.id, scale, g.target, minutes);
        return true;
      },
    };
  }

  // Druecken und Ziehen mit Maus, Stift und Finger (Pointer Events). Die Maus
  // zieht, sobald sie sich bewegt. Der Finger erst, wenn er kurz still lag - ein
  // Wischen ueber einen Block scrollt weiter die Timeline. Am Griff (immediate)
  // zieht auch der Finger sofort; dort ist das Scrollen per CSS aus.
  // Ein kurzer Druck ohne Ziehen bleibt ein Klick (click-Event).
  function pressDrag(node, handlers, immediate) {
    node.addEventListener("pointerdown", (ev) => {
      if (drag || !ev.isPrimary || (ev.pointerType === "mouse" && ev.button !== 0)) return;
      ev.stopPropagation(); // der Griff liegt im Block
      const waits = ev.pointerType === "touch" && !immediate;
      if (!waits) ev.preventDefault(); // keine Textauswahl mit der Maus
      const g = { pointerId: ev.pointerId, x0: ev.clientX, y0: ev.clientY, x: ev.clientX, y: ev.clientY,
        active: false, handlers, armed: false };
      const activate = () => {
        if (g.active) return;
        g.active = true;
        drag = g;
        document.body.classList.add("tl-dragging");
        suppressClickUntil = Infinity;
        if (ev.pointerType === "touch" && navigator.vibrate) { try { navigator.vibrate(8); } catch (e) { /* egal */ } }
        handlers.start(g);
        requestAnimationFrame(autoScroll);
      };
      const timer = waits ? setTimeout(activate, TL.hold) : null;
      const finish = (released) => {
        clearTimeout(timer);
        document.removeEventListener("pointermove", move);
        document.removeEventListener("pointerup", up);
        document.removeEventListener("pointercancel", cancel);
        document.removeEventListener("keydown", key, true);
        if (!g.active) return;
        drag = null;
        document.body.classList.remove("tl-dragging");
        // Das click-Event nach dem Loslassen gehoert noch zum Ziehen.
        suppressClickUntil = Date.now() + 400;
        const saving = handlers.end(g, released);
        if (pendingBoard) {
          const board = pendingBoard;
          pendingBoard = null;
          if (!saving) render(board);
        }
      };
      const move = (e) => {
        if (e.pointerId !== g.pointerId) return;
        g.x = e.clientX;
        g.y = e.clientY;
        if (!g.active) {
          const dist = Math.hypot(g.x - g.x0, g.y - g.y0);
          if (waits) { if (dist > 8) finish(false); return; } // der Finger will scrollen
          if (dist < 4) return;
          activate();
        }
        handlers.move(g);
      };
      const up = (e) => { if (e.pointerId === g.pointerId) finish(true); };
      const cancel = (e) => { if (e.pointerId === g.pointerId) finish(false); };
      // Escape bricht ab - der Block springt zurueck.
      const key = (e) => { if (e.key === "Escape" && g.active) { e.preventDefault(); finish(false); } };
      // Am Dokument, nicht am Element: ein Neuzeichnen haengt Elemente um.
      document.addEventListener("pointermove", move);
      document.addEventListener("pointerup", up);
      document.addEventListener("pointercancel", cancel);
      document.addEventListener("keydown", key, true);
    });
    // Langes Druecken oeffnet auf Android sonst das Kontextmenue.
    node.addEventListener("contextmenu", (ev) => ev.preventDefault());
  }

  // Waehrend gezogen wird, scrollt der Finger nicht die Seite. Am Dokument und
  // ausdruecklich nicht passiv - Safari nimmt preventDefault sonst nicht an.
  document.addEventListener("touchmove", (ev) => { if (drag && ev.cancelable) ev.preventDefault(); }, { passive: false });

  // Am oberen und unteren Rand der Timeline scrollt sie beim Ziehen mit - je
  // tiefer im Rand, desto schneller. Ein Eintrag aus der Liste kommt von der
  // Seite oder von oben: fuer ihn erst, wenn er einmal mitten in der Timeline war.
  function autoScroll() {
    const g = drag;
    if (!g || !current) return;
    const sc = current.scroller;
    const r = sc.getBoundingClientRect();
    const top = Math.max(r.top, 0);
    const bottom = Math.min(r.bottom, window.innerHeight);
    const zone = Math.min(48, (bottom - top) / 4);
    let speed = 0;
    if (g.handlers.scrolls === "inside") {
      // Auf dem Handy steht die Timeline unter der Liste, oft ausserhalb des
      // Bildes: am Rand des Fensters scrollt dann die Seite mit (sonst steht sie still).
      const edge = 56;
      // Nur, solange die Timeline in diese Richtung noch aus dem Fenster ragt.
      const pageSpeed = g.y > window.innerHeight - edge && r.bottom > window.innerHeight + 1
        ? Math.min(1, (g.y - (window.innerHeight - edge)) / edge)
        : g.y < edge && r.top < -1 ? -Math.min(1, (edge - g.y) / edge) : 0;
      if (pageSpeed) {
        const before = window.scrollY;
        window.scrollBy(0, pageSpeed * 14);
        if (window.scrollY !== before) { g.handlers.move(g); requestAnimationFrame(autoScroll); return; }
      }
      const inside = g.x >= r.left && g.x <= r.right && g.y >= top && g.y <= bottom;
      if (inside && g.y > top + zone && g.y < bottom - zone) g.armed = true;
      if (!inside || !g.armed) { requestAnimationFrame(autoScroll); return; }
    }
    if (g.y < top + zone) speed = -Math.min(1, (top + zone - g.y) / zone);
    else if (g.y > bottom - zone) speed = Math.min(1, (g.y - (bottom - zone)) / zone);
    if (speed) {
      const before = sc.scrollTop;
      sc.scrollTop = before + speed * 14;
      if (sc.scrollTop !== before) g.handlers.move(g);
    }
    requestAnimationFrame(autoScroll);
  }

  // Das kleine Menue an einem Block: abhaken, Dauer, von der Timeline nehmen.
  function openMenu(anchor, p, scale) {
    closeMenu();
    const todo = p.item.todo;
    const menu = el("div", "tl-menu");
    menu.setAttribute("role", "menu");
    menu.setAttribute("aria-label", itemTitle(p.item));
    menu.append(el("p", "tl-menu-title", itemTitle(p.item)),
      el("p", "tl-menu-time", hmMinute(p.start) + "–" + hmMinute(p.start + p.minutes)));
    const item = (text, cls, action) => {
      const b = el("button", cls, text);
      b.type = "button";
      b.setAttribute("role", "menuitem");
      b.addEventListener("click", () => { closeMenu(); action(); });
      return b;
    };
    menu.append(item(todo.doneAt ? "Wieder öffnen" : "Abhaken", "act", () =>
      run(todo.doneAt ? "DELETE" : "POST", "todos/" + todo.id + "/done")));
    const durs = el("div", "durs");
    durs.append(el("span", "lbl", "Dauer"));
    for (const minutes of [15, 30, 60, 90, 120]) {
      const b = item(durationLabel(minutes), minutes === p.minutes ? "on" : null, () => {
        if (minutes === p.minutes) return;
        // Nicht ueber Mitternacht hinaus.
        setSlot(p.id, scale, p.start, Math.min(minutes, Math.max(TL.min, scale.endMinute - p.start)));
      });
      b.setAttribute("aria-pressed", minutes === p.minutes ? "true" : "false");
      durs.append(b);
    }
    menu.append(durs);
    menu.append(item("Von der Timeline nehmen", "act danger", () => run("DELETE", "todos/" + todo.id + "/slot")));
    document.body.append(menu);

    const r = anchor.getBoundingClientRect();
    const left = Math.min(Math.max(8, r.left), window.innerWidth - menu.offsetWidth - 8);
    let top = r.bottom + 6;
    if (top + menu.offsetHeight > window.innerHeight - 8) top = Math.max(8, r.top - menu.offsetHeight - 6);
    menu.style.left = left + "px";
    menu.style.top = top + "px";
    menuEl = menu;
    const first = menu.querySelector("button");
    if (first) first.focus({ preventScroll: true });
    setTimeout(() => {
      document.addEventListener("pointerdown", outsideMenu, true);
      document.addEventListener("keydown", menuKey, true);
      window.addEventListener("scroll", closeMenu, true);
      window.addEventListener("resize", closeMenu);
    });
  }

  function outsideMenu(ev) { if (menuEl && !menuEl.contains(ev.target)) closeMenu(); }
  function menuKey(ev) { if (ev.key === "Escape") closeMenu(); }

  function closeMenu() {
    if (!menuEl) return;
    menuEl.remove();
    menuEl = null;
    document.removeEventListener("pointerdown", outsideMenu, true);
    document.removeEventListener("keydown", menuKey, true);
    window.removeEventListener("scroll", closeMenu, true);
    window.removeEventListener("resize", closeMenu);
  }

  // Die Linie wandert mit; nach Mitternacht holt die Seite das neue Brett (ein
  // Plan von gestern faellt dann weg). Wer den Tab nach einer Weile wieder
  // aufmacht, bekommt einen frischen Stand - auch die Termine.
  setInterval(() => {
    if (!current) return;
    if (!sameDay(new Date(), current.scale.day)) { if (!document.hidden && !drag) load(); return; }
    placeNowLine();
  }, 30000);
  document.addEventListener("visibilitychange", () => {
    if (document.hidden || drag) return;
    const dayChanged = current && !sameDay(new Date(), current.scale.day);
    if (dayChanged || Date.now() - lastRenderAt > 5 * 60 * 1000) load();
  });

  // Welcher Reiter: „#heute" in der Adresse, damit ein Lesezeichen direkt dorthin fuehrt.
  function showView() {
    const today = location.hash === "#heute";
    // Wer nach „Heute" wechselt, sieht die Timeline bei der aktuellen Uhrzeit.
    if (today && todayEl.hidden) jumpToNow = true;
    boardEl.hidden = today;
    todayEl.hidden = !today;
    document.getElementById("tab-board").classList.toggle("on", !today);
    document.getElementById("tab-today").classList.toggle("on", today);
    document.title = today ? "Heute" : "To-Do";
    // „Heute" ist so hoch wie das Fenster - dann weniger Rand unten.
    document.body.classList.toggle("on-today", today);
    if (today) afterTimelineRender();
  }
  window.addEventListener("hashchange", showView);

  function render(board) {
    // Waehrend gezogen wird, bleibt die Timeline stehen - das Brett kommt danach.
    if (drag) { pendingBoard = board; return; }
    lastBoard = board;
    lastRenderAt = Date.now();
    closeMenu();
    todayPanel(board.today, board.calendar);
    boardEl.replaceChildren();
    for (const area of board.areas) boardEl.append(areaTile(area));
    const fresh = el("section", "area new");
    fresh.append(addForm("Neuer Bereich", (name) => run("POST", "areas", { name })));
    boardEl.append(fresh);

    archive.hidden = !(board.hiddenDoneCount > 0 || showAll);
    archive.replaceChildren();
    if (!archive.hidden) {
      const b = el("button", null, showAll
        ? "Ältere erledigte wieder ausblenden"
        : board.hiddenDoneCount + " ältere erledigte anzeigen");
      b.addEventListener("click", () => { showAll = !showAll; load(); });
      archive.append(b);
    }
  }

  showView();
  load();
})();

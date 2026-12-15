// Das Brett: Bereiche als Kacheln, Aufgaben mit Unteraufgaben - und daneben
// „Heute", die geholten Aufgaben in eigener Reihenfolge. Jede Antwort des
// Dienstes ist das ganze Brett - hier wird nur gezeichnet, nie gerechnet.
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

  // opts.pin: der Knopf „Heute" (holen oder wieder rausnehmen), opts.unpin:
  // „Raus" in „Heute" selbst, opts.del: „Löschen" - ohne Angabe da.
  // opts.context: was in „Heute" vor bzw. hinter dem Text steht.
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
    // Eingeplant auf der Timeline in Fokus (seit 15.12.) - hier nur zu sehen.
    if (todo.slot) {
      const hm = (iso) => new Date(iso).toLocaleTimeString("de-DE", { hour: "2-digit", minute: "2-digit" });
      title.append(el("span", "bell", "🕒 " + hm(todo.slot.start) + "–" + hm(todo.slot.end)));
    }
    li.append(box, title);
    // Aufklappen: Faelligkeit und Erinnerungen. Ein Klick auf den Text.
    title.style.cursor = "pointer";
    title.title = "Fälligkeit und Erinnerungen";
    title.addEventListener("click", () => toggleDetails(li, todo));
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
  function todayPanel(today) {
    const tile = el("section", "area");
    const h2 = el("h2");
    h2.append(el("span", null, new Date().toLocaleDateString("de-DE",
      { weekday: "long", day: "2-digit", month: "2-digit" })),
      el("span", "count", today.openCount + " offen"));
    tile.append(h2);

    const list = el("ul", "todos ranked");
    for (const item of today.items) {
      const entry = el("li", "item");
      entry.dataset.id = item.todo.id;
      const inner = el("ul", "todos");
      const adHoc = !item.areaId;
      const row = todoItem(item.todo, {
        unpin: !adHoc, del: adHoc, areaName: item.areaName, parentTitle: item.parentTitle });
      // Der Griff auch an Erledigtem: es steht zwischen den offenen, und eine
      // Reihenfolge ohne es schoebe es beim Dienst ans Ende.
      const grip = el("span", "grip", "⠿");
      grip.title = "Ziehen zum Ordnen";
      grip.setAttribute("aria-label", "Ziehen zum Ordnen");
      row.prepend(grip);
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
    tile.append(list);
    tile.append(addForm("Neue Aufgabe", (text) => run("POST", "todos", { title: text, today: true })));
    todayEl.replaceChildren(tile);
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

  // Welcher Reiter: „#heute" in der Adresse, damit ein Lesezeichen direkt dorthin fuehrt.
  function showView() {
    const today = location.hash === "#heute";
    boardEl.hidden = today;
    todayEl.hidden = !today;
    document.getElementById("tab-board").classList.toggle("on", !today);
    document.getElementById("tab-today").classList.toggle("on", today);
    document.title = today ? "Heute" : "To-Do";
  }
  window.addEventListener("hashchange", showView);

  function render(board) {
    todayPanel(board.today);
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

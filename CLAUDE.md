# Arbeitsregeln für `todo`

Ein Spring-Boot-Dienst für Felix' To-Do-Listen: Bereiche (Privat, Uni,
Server, …) mit Aufgaben und Unteraufgaben. Läuft als `fherrmann.com/todo` im
privaten Bereich — **mit** Weboberfläche (Kacheln nebeneinander) und als
Tab in der iOS-App Fokus (`~/Server-Projects/cockpit-ios`).

## Vor dem ersten Handgriff

1. `README.md` lesen — Regeln und API stehen dort.
2. `../SERVER-CONTEXT.md` für Deploy, nginx, Port.
3. Die App liest `Board` so, wie er hier serialisiert wird. Wer ein Feld
   umbenennt, zieht `../cockpit-ios/Shared/TodoModels.swift` mit.

## Die Regeln, die nicht offensichtlich sind

- **Erledigtes verschwindet, wird aber nicht gelöscht.** Drei Tage
  durchgestrichen sichtbar (`todo.done-visible-days`), dann fällt es aus dem
  Brett. `GET /api/board?all=true` holt es zurück; `DELETE /api/todos/{id}`
  ist der einzige Weg, wirklich zu löschen.
- **Eine Ebene Unteraufgaben**, nicht mehr. Und eine Unteraufgabe hängt am
  Schicksal ihrer Aufgabe: ist die vom Brett, ist sie es auch.
- **Jede Antwort ist das ganze Brett.** Keine Teilantworten, die ein Client
  zusammensetzen müsste.
- **Der Link wird nur beim Anlegen gesetzt.** `PUT /api/todos/{id}` lässt ihn
  stehen, auch ohne `link` im Rumpf: Fokus auf dem Handy und offene
  Browser-Tabs kennen das Feld nicht. Ein PUT, das ihn übernimmt, löschte bei
  jedem Speichern Links.
- **Die App darf die Kennung einer neuen Aufgabe selbst vergeben** (`id`,
  kleingeschriebene UUID): Fokus zeigt offline Angelegtes sofort und schickt es
  später. Dieselbe Kennung zweimal legt nichts doppelt an. Schreiber teilen sich
  eine Sperre (`synchronized (repository)`) - auch der `ReminderScheduler`.
- **„Heute" ist eine Liste von Kennungen** (`TodoData.today`), keine Eigenschaft
  der Aufgabe: so ist die Reihenfolge ein einziges `PUT /api/today`. Erledigtes
  bleibt darin; ob es zu sehen ist (heute erledigt), entscheidet das Lesen.
  Aufgaben **ohne Bereich** (`areaId: null`) gibt es nur dort — jeder Code, der
  `areaId()` vergleicht, muss `null` aushalten. Regeln im README.
- **Der Zeitplan (`slot`) ist ein Blick auf „Heute"** (seit 15.12.): Einplanen
  holt nach „Heute", Rausnehmen nimmt von der Timeline, ein Plan von gestern
  kommt nicht mehr mit. `PUT /api/todos/{id}` lässt ihn stehen (ältere Clients
  kennen das Feld nicht). Termine (`Board.calendar`) kommen vom Assistenten per
  `PUT /api/calendar` - der Dienst bekommt **keinen** iCloud-Zugang, das
  App-Passwort bleibt beim Assistenten (`deploy/setup-kalender.sh` dort).
- **Erinnerungen schickt der Dienst**, nicht die App (`ReminderScheduler`,
  jede Minute). Eine erledigte Aufgabe erinnert an nichts mehr; eine um mehr
  als eine Stunde verpasste Erinnerung ist verpasst. Beides wird als
  „geschickt" abgehakt, sonst bliebe sie ewig fällig.

## Bauen und prüfen

```bash
JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home ./gradlew test
./gradlew bootRun     # lokal: http://127.0.0.1:48210/todo/, Cookie fh_private=changeme-local-token
```

**Nie behaupten, etwas baue, ohne `./gradlew test` gelaufen zu haben.**

## Konventionen

Wie bei `habits`: Bezeichner englisch, Kommentare deutsch; kein Token im
Repo (`/etc/todo.env`, vom Setup-Skript aus der nginx-Map geschrieben);
Fehler als Klartext; committen **und** pushen — der Server baut aus dem Repo.
Die Weboberfläche ist Vanilla-JS ohne Framework und ohne Build-Schritt
(`static/app.js`); sie zeichnet nur, was der Dienst liefert. Einzige Ausnahme
ist die Timeline in „Heute" (seit 15.12.): wo ein Block steht (Raster,
Spalten bei Überschneidung, Zeitumstellung), rechnet der Browser wie Fokus
(`cockpit-ios/Fokus/Todo/TodayTimelineLayout.swift`) - Änderungen dort und
hier gemeinsam. „Heute“ zeigt Liste und Timeline immer nebeneinander (schmal
untereinander), ohne Umschalter; eingeplant wird durch Ziehen am Text einer
Zeile oder mit der Uhr daneben. Ziehen läuft über Pointer Events für Maus und
Finger; der Finger zieht erst nach 0,3 s Stillhalten, sonst scrollt er. Die Bedienung
lässt sich headless prüfen: lokale Instanz mit eigenem `--todo.data-file`/
`--todo.calendar-file` (nie `/opt/todo/data`), Chrome unter
`/usr/bin/google-chrome`, puppeteer-core nur im Scratch-Ordner (keine
Abhängigkeit des Repos).

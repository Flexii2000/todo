# To-Do

Aufgaben in Bereichen — Privat, Uni, Server, und was sonst noch kommt. Ein
Spring-Boot-Dienst unter `fherrmann.com/todo` im privaten Bereich: im Browser
stehen die Bereiche als **Kacheln nebeneinander** (auf dem Handy
untereinander), in der iOS-App Fokus (`~/Server-Projects/cockpit-ios`) als
Seiten im selben Tab. Daneben **„Heute"**: im Browser ein zweiter Reiter
(`#heute`), in Fokus ein Umschalter oben im To-Do-Tab.

## Was es kann

- **Bereiche** anlegen, umbenennen, löschen (mit allen Aufgaben). Die drei vom
  Anfang legt der Dienst beim ersten Start an.
- **Aufgaben** mit **Unteraufgaben** — genau eine Ebene tief.
- **Abhaken.** Eine erledigte Aufgabe bleibt **drei Tage durchgestrichen**
  stehen und verschwindet dann von selbst. Gelöscht wird sie dabei nicht:
  sie steht weiter in der Datei, „ältere erledigte anzeigen" holt sie zurück,
  und der Haken lässt sich jederzeit wieder lösen — auch danach.
- Offene Aufgaben oben (älteste zuerst), erledigte darunter (zuletzt
  erledigte zuerst).
- **Fälligkeit** je Aufgabe — eine Anzeige, überfällig heißt rot, mehr nicht.
- **Heute** (seit 2026-10-26): einzelne Aufgaben aus den Bereichen holen (die
  Sonne in der Zeile, im Browser wie in Fokus; dort auch im Menü)
  und dort in eine eigene Reihenfolge ziehen — zuerst oben. Dazu Aufgaben,
  die **keiner Liste** gehören: in „Heute" angelegt, nur dort zu sehen.
  Regeln, alle von Felix entschieden:
  - **Kein Tagesreset.** Was geholt ist, bleibt, bis es erledigt oder
    rausgenommen ist.
  - **Erledigtes bis Mitternacht, an seinem Platz.** Heute Abgehaktes steht
    durchgestrichen dort, wo es stand (seit 2026-10-27; vorher rutschte es nach
    unten), und zieht beim Ordnen mit. Ab dem nächsten Tag ist es aus „Heute"
    weg — im Bereich steht es weiter drei Tage. Eine Aufgabe ohne Bereich ist
    danach nirgends mehr zu sehen, zählt aber zu den „älteren erledigten".
  - **Unteraufgaben:** eine geholte Hauptaufgabe bringt ihre Unteraufgaben
    mit (von denen Erledigtes ebenfalls nur bis Mitternacht). Eine
    Unteraufgabe lässt sich auch einzeln holen, dann steht der Text der
    Aufgabe darüber davor („Hausarbeit › Gliederung"). Wird danach die ganze
    Aufgabe geholt, fällt die einzelne aus der Liste — sonst stünde sie doppelt.
  - Neu Geholtes kommt **ans Ende**. Rausnehmen lässt die Aufgabe in ihrem
    Bereich; eine ohne Bereich lässt sich nur abhaken oder löschen.
- **Timeline in „Heute"** (seit 2026-12-15, Felix): in Fokus und im Browser
  zieht man Aufgaben aus „Heute" auf eine Uhrzeit (Raster 15 min, Start 30 min,
  Länge am unteren Rand). Der Dienst speichert das als `slot` an der Aufgabe — so
  ist der Plan auf allen Geräten gleich, und der Assistent sieht ihn. Regeln:
  - Einplanen holt die Aufgabe nach „Heute", falls sie dort noch nicht steht.
    Aus „Heute" nehmen nimmt sie auch von der Timeline; von der Timeline nehmen
    lässt sie in „Heute".
  - Ein Plan von gestern kommt nicht mehr mit (`slot: null`), die Aufgabe bleibt
    in „Heute" (kein Tagesreset). Einer für morgen kommt mit.
  - Holt man eine Aufgabe, deren Unteraufgaben einzeln eingeplant waren, fallen
    die von der Timeline — sie stehen jetzt unter ihr.
  - Abhaken und Ändern lassen den Plan stehen.
  - Daneben **Felix' Termine** als feste graue Blöcke. Der Dienst hat keinen
    Zugang zu iCloud: der Hintergrunddienst des Assistenten
    (`assistant-hintergrund`, Repo `assistant`) liest Felix' eigene Kalender
    alle 5 Minuten per CalDAV und schickt sie mit `PUT /api/calendar`. Der Dienst
    merkt sich den letzten Stand (`data/calendar.json`) und legt jedem Brett die
    Termine von heute und morgen bei (`calendar`, mit `syncedAt`).
  - **Im Browser** (seit 2026-12-15 abends): **Liste und Timeline immer
    beide**, kein Umschalter (Felix: „ich will da immer beides sehen“) — breit
    die Liste links, die Timeline rechts, zusammen so hoch wie das Fenster, jede
    scrollt für sich; schmal (iPhone hochkant, unter 52rem) untereinander, die
    Liste zuerst. Die Timeline zeigt 06–24 Uhr (früher, wenn heute schon vorher
    etwas liegt), springt beim Öffnen zur roten Linie der aktuellen Uhrzeit,
    Termine grau und fest, ganztägige oben als Kapseln; fehlen die Termine oder
    sind sie älter als eine Stunde, steht ein Hinweis darüber.
    - **Einplanen:** eine offene Aufgabe **am Text** aus der Liste auf die
      Timeline ziehen — sie beginnt in der Viertelstunde unter dem Zeiger,
      30 min (eine schon heute eingeplante behält ihre Länge). Oder die **Uhr**
      in der Zeile: ab der nächsten Viertelstunde, 30 min. Ein Klick auf den
      Text klappt wie bisher die Details auf, geordnet wird weiter am Griff ⠿.
      Die Leiste „Ohne Uhrzeit“ gibt es dafür nicht mehr.
    - **Auf der Timeline:** Blöcke ziehen verschiebt in Viertelstunden, der
      Griff unten ändert die Länge, ein Klick öffnet das Menü (Abhaken, Dauer
      15 min–2 h, „Von der Timeline nehmen“); Escape bricht ein Ziehen ab.
      Überschneidungen stehen nebeneinander.
    - **Maus und Finger** über Pointer Events: der Finger zieht erst, wenn er
      0,3 s still lag (sonst scrollt er), am Griff sofort. Beim Ziehen scrollt
      die Seite nicht von selbst mit dem Finger; am Rand der Timeline scrollt
      sie mit, und auf dem Handy scrollt die Seite am Fensterrand mit, solange
      die Timeline unter der Liste noch nicht ganz im Bild ist.
    - Wo ein Block steht, rechnet der Browser nach seiner Uhr — dieselbe
      Rechnung wie `cockpit-ios/Fokus/Todo/TodayTimelineLayout.swift`; wer eine
      ändert, zieht die andere nach. Nach Mitternacht und beim Zurückkehren in
      einen Tab, der länger als 5 min stand, holt die Seite das Brett neu. Den
      gemerkten Wert des früheren Umschalters (`localStorage`
      `todo.todayLayout`) löscht die Seite beim Laden.
- **Link** je Aufgabe, optional — für Aufgaben, die ein anderer Dienst anlegt
  (Torbens Feature-Wünsche landen als Unteraufgabe unter „Healthy“ mit Link
  auf ihre Wunsch-Seite). Im Browser und in Fokus ein kleines ↗ neben dem
  Titel. Gesetzt wird er nur beim Anlegen; Ändern lässt ihn stehen, weil
  ältere Clients das Feld nicht kennen und ihn sonst löschen würden.
- **Erinnerungen**, beliebig viele je Aufgabe: Zeitpunkte, zu denen der Dienst
  eine Push-Nachricht an die Fokus-App schickt („Erinnerung: Hausarbeit —
  Uni · fällig am 10.09."). Nur solange die Aufgabe offen ist; nur in der
  Zukunft anlegbar; eine Erinnerung, die der Dienst um mehr als eine Stunde
  verpasst hat (Ausfall), gilt als verpasst und geht nicht mehr raus.

## Erinnerungen: warum der Dienst schickt und nicht die App

Eine Erinnerung, die im Browser angelegt wurde, muss auch kommen, wenn die
App seit Tagen zu ist. Deshalb sieht der Dienst jede Minute nach
(`ReminderScheduler`, `todo.push.check-interval`) und schickt fällige selbst
über APNs — derselbe Weg wie beim Kalorienzähler (`push/ApnsClient`, ohne
Bibliothek, DER→JOSE im Test festgehalten). Die Fokus-App meldet ihre
Push-Kennung mit `POST /api/devices` an; abgelehnte Kennungen fliegen raus.
Ohne Schlüssel in `/etc/todo.env` bleibt alles stumm, sonst läuft der Dienst
unverändert.

Außerdem kann ein anderer Dienst beim Anlegen einer Aufgabe eine
**Benachrichtigung** mitschicken (`notification: {title, body}`): der
Kalorienzähler meldet so Feature Requests von anderen („Feature Request ·
coHabit — Torben: …“). Sie geht erst raus, wenn die Aufgabe steht, im
Hintergrund (`push/PushNotifier`), und trägt den Link der Aufgabe mit — ein
Tipp darauf öffnet in Fokus die Karte. Zu lange Texte werden gekürzt, ein
leerer Titel heißt: keine Benachrichtigung; an ihr scheitert keine Aufgabe.

## REST-API

Alles unter `/todo/api`, hinter dem `fh_private`-Cookie (sonst 403). **Jede
Antwort ist das ganze Brett** (`Board`).

| Methode | Pfad | Was |
|---|---|---|
| GET | `/api/board?all=false` | alle Bereiche mit sichtbaren Aufgaben; `all=true` auch die älteren erledigten |
| POST | `/api/areas` | `{name}` → 201 |
| PUT | `/api/areas/{id}` | `{name}` |
| DELETE | `/api/areas/{id}` | samt Aufgaben |
| POST | `/api/todos` | `{areaId, parentId?, title, link?, notification?, id?, today?}` → 201; `notification` = `{title, body}`; `id` siehe unten; `today: true` holt sie gleich nach „Heute" — ohne `areaId` ist es eine Aufgabe ohne Bereich (ohne `today` bleibt ein fehlender Bereich ein 400) |
| PUT | `/api/todos/{id}` | `{title, dueAt?}` — fehlt `dueAt`, gibt es keine Fälligkeit mehr; der Link bleibt, wie er ist |
| POST | `/api/todos/{id}/reminders` | `{at}` (Zeitpunkt mit Zone, nur Zukunft) → 201 |
| DELETE | `/api/todos/{id}/reminders/{rid}` | Erinnerung entfernen |
| POST | `/api/devices` | `{token}` — Push-Kennung der Fokus-App |
| POST | `/api/todos/{id}/done` | abhaken (idempotent, der erste Zeitpunkt bleibt) |
| DELETE | `/api/todos/{id}/done` | Haken zurück |
| DELETE | `/api/todos/{id}` | wirklich löschen, samt Unteraufgaben |
| POST | `/api/todos/{id}/today` | nach „Heute" holen, ans Ende (idempotent; steht ihre Aufgabe schon dort, passiert nichts) |
| DELETE | `/api/todos/{id}/today` | aus „Heute" nehmen; bei einer Aufgabe ohne Bereich 400 |
| PUT | `/api/today` | `{ids}` — die Reihenfolge, zuerst oben. Unbekannte Kennungen zählen nicht, nicht genannte rutschen ans Ende |
| PUT | `/api/todos/{id}/slot` | `{start, minutes?}` — auf die Timeline legen oder verschieben; `start` ein Zeitpunkt mit Zone (Sekunden fallen weg), `minutes` 5–1440, ohne 30. Holt nach „Heute" |
| DELETE | `/api/todos/{id}/slot` | von der Timeline nehmen (idempotent); in „Heute" bleibt sie |
| PUT | `/api/calendar` | `{events: [{id?, title, start, end?, allDay?, calendar?}]}` → 204, ohne Brett. Ersetzt den ganzen Stand; ein ungültiger Termin (kein Beginn, Ende vor Beginn) lehnt alles ab (400). Schickt der Assistent |

```
Board     areas[], today, includesHidden, hiddenDoneCount, now, calendar | null
AreaView  id, name, position, openCount, hiddenDoneCount, todos[]
TodoView  id, title, link | null, createdAt, doneAt | null, visibleUntil | null,
          dueAt | null, today, reminders[] {id, at, sentAt | null}, children[],
          slot | null {start, end, minutes}
Calendar  syncedAt, events[] {id, title, start, end, allDay, calendar}
          (heute und morgen, nach Beginn; null, solange nie etwas kam)
TodayView openCount, items[]
TodayItem areaId | null, areaName | null, parentId | null, parentTitle | null, todo (TodoView)
```

`TodoView.today` heißt: selbst geholt. Eine Unteraufgabe, die mit ihrer
Aufgabe in „Heute" steht, hat `false`. `today.items` kommt fertig sortiert:
alles in Felix' Reihenfolge, heute Erledigtes an seinem Platz; die
Unteraufgaben einer geholten Aufgabe in der Reihenfolge des Anlegens, auch
abgehakte (im Bereich rutschen sie weiter nach unten). Aufgaben ohne Bereich
stehen nur dort, nie in `areas`.

Fehler kommen als Klartext (`Eine Aufgabe braucht einen Text.`).

`link` ist eine absolute Adresse mit `https://` oder `http://`, höchstens 500
Zeichen, wird getrimmt; leer oder fehlend heißt kein Link. Alles andere ist
ein 400:

- `Der Link muss mit https:// oder http:// anfangen.`
- `Der Link ist zu lang.`
- `Der Link ist keine gültige Adresse.`

Die Schema-Prüfung ist nicht Kosmetik — die Weboberfläche setzt den Link als
`href`, ein `javascript:` wäre dort ausführbar. `link` steht in jeder
`TodoView`, auch als `null`.

**Kennung vom Client** (seit 2026-10-12): Fokus legt Aufgaben auch ohne Netz an,
zeigt sie sofort und schickt sie später. Dafür vergibt die App die Kennung selbst
(`id`, kleingeschriebene UUID — sonst 400 `Die Kennung ist keine UUID.`), damit
Haken, Ändern und Unteraufgaben vor dem Senden schon ein Ziel haben. **Ein zweites
Anlegen mit derselben Kennung legt nichts an** und schickt keine zweite
Benachrichtigung — der Postausgang darf nachsenden, wenn eine Antwort verloren
ging. Ohne `id` vergibt der Dienst eine, wie bisher (Weboberfläche, Kalorienzähler).
`DELETE` auf eine schon gelöschte Aufgabe ist ein 404; die App nimmt das als erledigt.

**Eine Sperre für alle Schreiber:** jedes Ändern lädt, ändert und speichert unter
derselben Sperre wie der `ReminderScheduler`. Der verschickt seine Pushes außerhalb
und vermerkt sie danach mit frisch gelesenem Stand — vorher schrieb er nach dem
Verschicken seinen alten Stand zurück, und was in der Zwischenzeit dazukam, war weg.

## Daten

`data/calendar.json` — der letzte Stand der Termine vom Assistenten (seit
2026-12-15); fehlt oder kaputt heißt: keine Termine, bis der nächste kommt.

`data/todo.json` — Bereiche, Aufgaben und `today`, die Kennungen in „Heute"
in Felix' Reihenfolge (Aufgaben ohne Bereich haben `areaId: null`). Geschrieben
wird erst daneben, dann umbenannt. Neue Felder sind optional: eine ältere Datei
ohne `link`, `reminders`, `today` oder `slot` lädt weiter, dann eben ohne. Wer
`TodoData` ändert, nimmt `today` mit (`withTodos`, `withAreas`) — einen
Konstruktor mit nur zwei Feldern gibt es absichtlich nicht mehr. Kein Archiv-Mechanismus:
„verschwunden" ist eine Frage der Sichtfrist beim Lesen, nicht des Speicherns.

## Betrieb

`todo.service` (User `todo`, `/opt/todo`) auf `127.0.0.1:48210`, nginx
`location /todo/` unter `fherrmann.com` mit Privat-Gate — ein Pfad, keine
Subdomain. Die Karte auf der Landing Page steht im privaten Block.

```bash
# einmalig
ssh HeimServerRemote 'git clone git@github.com:Flexii2000/todo.git ~/services/todo'
ssh -t HeimServerRemote '~/services/todo/deploy/setup-todo.sh'
# später (ohne Passwort, auch für Agenten: update-service.sh, SERVER-CONTEXT.md)
ssh HeimServerLocal '~/services/todo/deploy/update-todo.sh'
```

## Bauen

```bash
JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home ./gradlew test
```

Java 25, Spring Boot 4, keine Datenbank — wie `habits`.

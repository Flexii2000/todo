package com.fherrmann.todo.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Eine Aufgabe.
 *
 * @param areaId   der Bereich, oder {@code null} bei einer Aufgabe, die in
 *                 „Heute" angelegt wurde und keiner Liste gehoert. Die steht
 *                 nur dort, bis sie erledigt ist.
 * @param parentId gesetzt bei einer Unteraufgabe - genau eine Ebene tief.
 *                 Eine Unteraufgabe einer Unteraufgabe gibt es nicht; wer das
 *                 braucht, hat eher einen neuen Bereich.
 * @param link     eine Adresse zur Aufgabe (nur http/https), oder {@code null} -
 *                 etwa die Wunsch-Seite, von der eine automatisch angelegte
 *                 Aufgabe stammt. Gesetzt wird er nur beim Anlegen.
 * @param dueAt    Faelligkeit, oder {@code null}. Nur eine Anzeige - ueberfaellig
 *                 heisst rot, nicht mehr.
 * @param reminders beliebig viele Zeitpunkte, zu denen der Dienst eine Push-
 *                 Nachricht schickt - solange die Aufgabe offen ist
 * @param doneAt   wann sie abgehakt wurde, oder {@code null}. Sie bleibt
 *                 danach drei Tage durchgestrichen sichtbar und verschwindet
 *                 dann - geloescht wird sie dabei nicht, sie steht weiter in
 *                 der Datei und im Archiv.
 * @param slot     wann sie in „Heute" eingeplant ist (Timeline in Fokus), oder
 *                 {@code null}. Aeltere Dateien kennen das Feld nicht.
 */
public record Todo(
        String id,
        String areaId,
        String parentId,
        String title,
        String link,
        Instant createdAt,
        Instant doneAt,
        LocalDate dueAt,
        List<Reminder> reminders,
        Slot slot) {

    public Todo {
        // Aeltere Dateien kennen das Feld nicht - dann eben keine. Fuer den
        // Link gilt dasselbe, er bleibt dann einfach null.
        reminders = reminders == null ? List.of() : List.copyOf(reminders);
    }

    /** Ohne Zeitplan - so legen alle an, die ihn nicht kennen. */
    public Todo(String id, String areaId, String parentId, String title, String link, Instant createdAt,
                Instant doneAt, LocalDate dueAt, List<Reminder> reminders) {
        this(id, areaId, parentId, title, link, createdAt, doneAt, dueAt, reminders, null);
    }

    public boolean isDone() {
        return doneAt != null;
    }

    /** Ohne Bereich: in „Heute" angelegt, und nur dort zu sehen. */
    public boolean isAdHoc() {
        return areaId == null;
    }

    public Todo withDoneAt(Instant doneAt) {
        return new Todo(id, areaId, parentId, title, link, createdAt, doneAt, dueAt, reminders, slot);
    }

    /** Der Link bleibt dabei, wie er ist - siehe {@code TodoService#update}. */
    public Todo withTitleAndDueAt(String title, LocalDate dueAt) {
        return new Todo(id, areaId, parentId, title, link, createdAt, doneAt, dueAt, reminders, slot);
    }

    public Todo withReminders(List<Reminder> reminders) {
        return new Todo(id, areaId, parentId, title, link, createdAt, doneAt, dueAt, reminders, slot);
    }

    /** @param slot {@code null} nimmt die Aufgabe von der Timeline */
    public Todo withSlot(Slot slot) {
        return new Todo(id, areaId, parentId, title, link, createdAt, doneAt, dueAt, reminders, slot);
    }
}

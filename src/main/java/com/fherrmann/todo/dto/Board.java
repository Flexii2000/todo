package com.fherrmann.todo.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Das ganze Brett, fertig sortiert - jede Antwort des Dienstes ist eins.
 *
 * <p>Eine Form fuer alles, statt je Aenderung ein anderes Stueck: die
 * Weboberflaeche zeichnet daraus neu, die App ersetzt ihren Stand. Beide
 * muessen nichts zusammensetzen.
 *
 * @param today           „Heute": was Felix sich fuer den Tag geholt hat, in
 *                        seiner Reihenfolge, dazu die Aufgaben ohne Bereich
 * @param hiddenDoneCount erledigte Aufgaben, die aelter als die Sichtfrist
 *                        sind und deshalb nicht mitkommen - damit die
 *                        Oberflaeche „12 ältere erledigte" anbieten kann
 * @param calendar        Felix' Termine von heute und morgen fuer die Timeline
 *                        in Fokus (seit 15.12.), oder {@code null}, solange der
 *                        Assistent noch keine geschickt hat
 */
public record Board(List<AreaView> areas, TodayView today, boolean includesHidden, int hiddenDoneCount,
                    Instant now, CalendarView calendar) {

    public Board(List<AreaView> areas, TodayView today, boolean includesHidden, int hiddenDoneCount, Instant now) {
        this(areas, today, includesHidden, hiddenDoneCount, now, null);
    }

    public record AreaView(String id, String name, int position, int openCount,
                           int hiddenDoneCount, List<TodoView> todos) {
    }

    /**
     * @param link         Adresse zur Aufgabe (http/https), oder {@code null}.
     *                     Steht immer im JSON, auch als {@code null}.
     * @param visibleUntil bei erledigten: bis wann sie noch zu sehen ist.
     *                     Damit kann die Oberflaeche „verschwindet morgen" sagen.
     * @param today        ob die Aufgabe selbst in „Heute" steht. Eine
     *                     Unteraufgabe, deren Aufgabe dort steht, kommt mit,
     *                     ohne selbst geholt zu sein - dann {@code false}.
     * @param slot         wann sie eingeplant ist (Timeline), oder {@code null}.
     *                     Ein Plan von gestern oder frueher kommt nicht mehr mit.
     */
    public record TodoView(String id, String title, String link, Instant createdAt, Instant doneAt,
                           Instant visibleUntil, LocalDate dueAt, boolean today, List<ReminderView> reminders,
                           List<TodoView> children, SlotView slot) {

        public TodoView(String id, String title, String link, Instant createdAt, Instant doneAt,
                        Instant visibleUntil, LocalDate dueAt, boolean today, List<ReminderView> reminders,
                        List<TodoView> children) {
            this(id, title, link, createdAt, doneAt, visibleUntil, dueAt, today, reminders, children, null);
        }
    }

    /** Ein Block auf der Timeline; {@code end} nur der Bequemlichkeit halber (start + minutes). */
    public record SlotView(Instant start, Instant end, int minutes) {
    }

    /**
     * Termine aus Felix' eigenen iCloud-Kalendern - der Assistent schickt sie alle
     * paar Minuten ({@code PUT /api/calendar}), der Dienst reicht sie nur durch.
     *
     * @param syncedAt wann sie zuletzt kamen - die App kann einen alten Stand so kennzeichnen
     * @param events   was heute oder morgen (Berliner Zeit) stattfindet, nach Beginn sortiert
     */
    public record CalendarView(Instant syncedAt, List<EventView> events) {
    }

    /** Ein Termin: nicht verschiebbar, nur zum Drumherum-Planen. */
    public record EventView(String id, String title, Instant start, Instant end, boolean allDay,
                            String calendar) {
    }

    public record ReminderView(String id, Instant at, Instant sentAt) {
    }

    /**
     * „Heute": offene in Felix' Reihenfolge, darunter was heute erledigt
     * wurde (zuletzt erledigte oben). Erledigtes von gestern ist hier weg,
     * auch wenn es in seinem Bereich noch durchgestrichen steht.
     *
     * @param openCount offene Eintraege samt offener Unteraufgaben darunter
     */
    public record TodayView(int openCount, List<TodayItem> items) {
    }

    /**
     * Ein Eintrag in „Heute" mit dem, was die Oberflaeche dazuschreibt.
     *
     * @param areaId      der Bereich, oder {@code null} bei einer Aufgabe ohne
     * @param parentTitle bei einer einzeln geholten Unteraufgabe der Text der
     *                    Aufgabe darueber („Hausarbeit ›"), sonst {@code null}
     * @param todo        die Aufgabe; bei einer Hauptaufgabe mit ihren
     *                    Unteraufgaben (Erledigtes nur von heute)
     */
    public record TodayItem(String areaId, String areaName, String parentId, String parentTitle, TodoView todo) {
    }
}

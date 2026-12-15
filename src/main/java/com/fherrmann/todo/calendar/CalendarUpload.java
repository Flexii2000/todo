package com.fherrmann.todo.calendar;

import java.time.Instant;
import java.util.List;

/**
 * Was der Assistent schickt ({@code PUT /api/calendar}): Felix' Termine der
 * naechsten Tage, jedes Mal vollstaendig - der Stand ersetzt den vorigen.
 */
public record CalendarUpload(List<Event> events) {

    /**
     * @param id       eine feste Kennung je Termin (UID und Beginn), damit die App
     *                 ihn beim Neuzeichnen wiedererkennt; fehlt sie, vergibt der Dienst eine
     * @param end      Ende; fehlt es, ist der Termin ein Zeitpunkt (bzw. bei ganztags ein Tag)
     * @param calendar Name des Kalenders - nur zur Anzeige
     */
    public record Event(String id, String title, Instant start, Instant end, Boolean allDay, String calendar) {
    }
}

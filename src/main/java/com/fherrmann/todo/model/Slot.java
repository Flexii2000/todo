package com.fherrmann.todo.model;

import java.time.Duration;
import java.time.Instant;

/**
 * Wann eine Aufgabe in „Heute" eingeplant ist - ein Block auf der Timeline in
 * Fokus (seit 15.12.).
 *
 * @param start   Beginn, auf die Minute
 * @param minutes Dauer in Minuten (5 bis 24 h); Fokus beginnt mit 30 und
 *                rastert in Viertelstunden, der Dienst schreibt kein Raster vor
 */
public record Slot(Instant start, int minutes) {

    public Instant end() {
        return start.plus(Duration.ofMinutes(minutes));
    }
}

package com.fherrmann.todo.calendar;

import com.fherrmann.todo.dto.Board;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Felix' Kalendertermine fuer die Timeline in Fokus (seit 15.12.).
 *
 * <p>Der Dienst hat selbst keinen Zugang zu iCloud und soll keinen bekommen: das
 * App-Passwort liegt beim Assistenten (und beim Padel-Dienst). Der Assistent
 * liest die Termine ohnehin per CalDAV und schickt sie alle paar Minuten hierher;
 * der Dienst merkt sich den letzten Stand (auch ueber einen Neustart, in
 * {@code calendar.json} neben {@code todo.json}) und legt ihn jedem Brett bei.
 * Gerechnet wird hier nichts - nur, was heute oder morgen stattfindet.
 */
@Component
public class CalendarStore {

    static final int MAX_EVENTS = 1000;
    static final int MAX_TITLE = 200;
    static final int MAX_CALENDAR_NAME = 100;

    private final Path file;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private Stored stored;
    private boolean loaded;

    public CalendarStore(@Value("${todo.calendar-file:data/calendar.json}") String file, ObjectMapper objectMapper,
                         Clock clock) {
        this.file = Path.of(file);
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Was in der Datei steht: der letzte Stand des Assistenten. */
    record Stored(Instant syncedAt, List<Board.EventView> events) {
        Stored {
            events = events == null ? List.of() : List.copyOf(events);
        }
    }

    /** Ersetzt den Stand vollstaendig. Ein ungueltiger Termin lehnt alles ab - lieber der alte Stand als ein halber. */
    public synchronized void replace(CalendarUpload upload) {
        if (upload == null || upload.events() == null) {
            throw badRequest("Welche Termine?");
        }
        if (upload.events().size() > MAX_EVENTS) {
            throw badRequest("Zu viele Termine.");
        }
        List<Board.EventView> events = new ArrayList<>();
        int index = 0;
        for (CalendarUpload.Event e : upload.events()) {
            index++;
            if (e == null || e.start() == null) {
                throw badRequest("Termin " + index + " hat keinen Beginn.");
            }
            boolean allDay = Boolean.TRUE.equals(e.allDay());
            Instant end = e.end() != null ? e.end() : allDay ? e.start().plus(Duration.ofDays(1)) : e.start();
            if (end.isBefore(e.start())) {
                throw badRequest("Termin " + index + " endet vor seinem Beginn.");
            }
            String title = shorten(e.title(), MAX_TITLE);
            String id = e.id() == null || e.id().isBlank() ? "e" + index + "-" + e.start().toEpochMilli()
                    : shorten(e.id(), 300);
            events.add(new Board.EventView(id, title.isEmpty() ? "(ohne Titel)" : title, e.start(), end, allDay,
                    shorten(e.calendar(), MAX_CALENDAR_NAME)));
        }
        events.sort(Comparator.comparing(Board.EventView::start).thenComparing(Board.EventView::title));
        Stored next = new Stored(Instant.now(clock), events);
        write(next);
        stored = next;
        loaded = true;
    }

    /**
     * Was heute oder morgen (in der Zone des Dienstes) stattfindet, oder {@code null},
     * solange nie etwas kam. Zwei Tage, damit eine nach Mitternacht offene App nicht
     * leer dasteht, bis der naechste Stand kommt.
     */
    public synchronized Board.CalendarView view() {
        Stored current = current();
        if (current == null) {
            return null;
        }
        LocalDate day = LocalDate.now(clock);
        Instant from = day.atStartOfDay(clock.getZone()).toInstant();
        Instant to = day.plusDays(2).atStartOfDay(clock.getZone()).toInstant();
        List<Board.EventView> events = current.events().stream()
                .filter(e -> e.start().isBefore(to)
                        && (e.end().isAfter(from) || (e.end().equals(e.start()) && !e.start().isBefore(from))))
                .toList();
        return new Board.CalendarView(current.syncedAt(), events);
    }

    private Stored current() {
        if (!loaded) {
            loaded = true;
            if (Files.exists(file)) {
                try {
                    stored = objectMapper.readValue(Files.readAllBytes(file), Stored.class);
                } catch (IOException | RuntimeException e) {
                    // Eine kaputte Datei kostet nur die Termine bis zum naechsten Stand -
                    // das Brett darf daran nie scheitern.
                    stored = null;
                }
            }
        }
        return stored;
    }

    /** Erst daneben schreiben, dann umbenennen - wie {@code todo.json}. */
    private void write(Stored data) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            objectMapper.writeValue(temp.toFile(), data);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write calendar file: " + file, e);
        }
    }

    private static String shorten(String raw, int max) {
        String text = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}

package com.fherrmann.todo.calendar;

import com.fherrmann.todo.dto.Board;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Die Termine, die der Assistent schickt: ersetzen, ueber einen Neustart behalten, heute und morgen zeigen. */
class CalendarStoreTest {

    private static final Path FILE = Path.of("build/tmp/calendar-store-test/calendar.json");
    /** 14:00 in Berlin. */
    private static final Instant NOW = Instant.parse("2026-12-15T13:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Europe/Berlin"));
    private final ObjectMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() throws IOException {
        Files.deleteIfExists(FILE);
    }

    private CalendarStore store() {
        return new CalendarStore(FILE.toString(), mapper, CLOCK);
    }

    private static CalendarUpload.Event event(String title, String start, String end) {
        return new CalendarUpload.Event(title + "|" + start, title, Instant.parse(start),
                end == null ? null : Instant.parse(end), false, "Kalender A");
    }

    private static List<String> titles(Board.CalendarView view) {
        return view.events().stream().map(Board.EventView::title).toList();
    }

    @Test
    void ohneStandGibtEsKeinenKalender() {
        assertNull(store().view());
    }

    @Test
    void zeigtNurHeuteUndMorgenNachBeginnSortiert() {
        CalendarStore store = store();
        store.replace(new CalendarUpload(List.of(
                event("Übermorgen", "2026-12-17T09:00:00Z", "2026-12-17T10:00:00Z"),
                event("Morgen", "2026-12-16T09:00:00Z", "2026-12-16T10:00:00Z"),
                event("Gestern", "2026-12-14T09:00:00Z", "2026-12-14T10:00:00Z"),
                event("Heute", "2026-12-15T08:00:00Z", "2026-12-15T09:00:00Z"),
                // ueber Mitternacht von gestern auf heute: gehoert dazu
                event("Nacht", "2026-12-14T22:00:00Z", "2026-12-15T01:00:00Z"))));

        Board.CalendarView view = store.view();

        assertEquals(List.of("Nacht", "Heute", "Morgen"), titles(view));
        assertEquals(NOW, view.syncedAt());
    }

    @Test
    void einNeuerStandErsetztDenAltenUndUeberlebtEinenNeustart() {
        store().replace(new CalendarUpload(List.of(event("Alt", "2026-12-15T08:00:00Z", "2026-12-15T09:00:00Z"))));
        store().replace(new CalendarUpload(List.of(event("Neu", "2026-12-15T10:00:00Z", "2026-12-15T11:00:00Z"))));

        assertEquals(List.of("Neu"), titles(store().view()));
    }

    @Test
    void ganztagsOhneEndeIstEinTagOhneTitelEinPlatzhalter() {
        CalendarStore store = store();
        store.replace(new CalendarUpload(List.of(new CalendarUpload.Event(null, "  ", Instant.parse("2026-12-14T23:00:00Z"),
                null, true, null))));

        Board.EventView e = store.view().events().getFirst();
        assertTrue(e.allDay());
        assertEquals(Instant.parse("2026-12-15T23:00:00Z"), e.end());
        assertEquals("(ohne Titel)", e.title());
        assertEquals("", e.calendar());
    }

    @Test
    void einKaputterTerminLehntAllesAbUndDerAlteStandBleibt() {
        CalendarStore store = store();
        store.replace(new CalendarUpload(List.of(event("Alt", "2026-12-15T08:00:00Z", "2026-12-15T09:00:00Z"))));

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> store.replace(
                new CalendarUpload(List.of(event("Verkehrt", "2026-12-15T10:00:00Z", "2026-12-15T09:00:00Z")))));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
        assertEquals(List.of("Alt"), titles(store.view()));
        assertThrows(ResponseStatusException.class, () -> store.replace(new CalendarUpload(null)));
    }

    @Test
    void eineKaputteDateiKostetNurDieTermine() throws IOException {
        Files.createDirectories(FILE.getParent());
        Files.writeString(FILE, "{kaputt");

        assertNull(store().view());
    }
}

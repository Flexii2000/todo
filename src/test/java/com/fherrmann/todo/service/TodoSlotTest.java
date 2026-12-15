package com.fherrmann.todo.service;

import com.fherrmann.todo.dto.Board;
import com.fherrmann.todo.dto.SlotRequest;
import com.fherrmann.todo.dto.TodoRequest;
import com.fherrmann.todo.model.Area;
import com.fherrmann.todo.model.TodoData;
import com.fherrmann.todo.push.PushNotifier;
import com.fherrmann.todo.repository.TodoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Die Timeline in „Heute": einplanen, verschieben, runternehmen - und was um Mitternacht passiert. */
class TodoSlotTest {

    /** 14:00 in Berlin. */
    private static final Instant NOW = Instant.parse("2026-12-15T13:00:00Z");
    /** 00:30 in Berlin, am Tag darauf. */
    private static final Instant AFTER_MIDNIGHT = Instant.parse("2026-12-15T23:30:00Z");
    /** 15:00 in Berlin. */
    private static final Instant THREE_PM = Instant.parse("2026-12-15T14:00:00Z");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final AtomicReference<TodoData> stored = new AtomicReference<>();
    private TodoService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(NOW);
        stored.set(new TodoData(List.of(new Area("privat", "Privat", 0, NOW.minus(Duration.ofDays(30)))),
                List.of(), List.of()));
    }

    private TodoService serviceAt(Instant now) {
        TodoRepository repository = mock(TodoRepository.class);
        when(repository.load()).thenAnswer(inv -> stored.get());
        doAnswer(inv -> { stored.set(inv.getArgument(0)); return null; }).when(repository).save(any());
        return new TodoService(repository, mock(PushNotifier.class), Clock.fixed(now, BERLIN), 3);
    }

    private String create(String title) {
        service.createTodo(new TodoRequest("privat", null, title, null, null));
        return idOf(title);
    }

    private String createSub(String parent, String title) {
        service.createTodo(new TodoRequest("privat", parent, title, null, null));
        return idOf(title);
    }

    private String idOf(String title) {
        return stored.get().todos().stream().filter(t -> t.title().equals(title)).findFirst().orElseThrow().id();
    }

    private static Board.TodoView inToday(Board board, String id) {
        return board.today().items().stream().map(Board.TodayItem::todo).filter(t -> t.id().equals(id))
                .findFirst().orElse(null);
    }

    @Test
    void einplanenHoltNachHeuteUndDauertOhneAngabeDreissigMinuten() {
        String rasen = create("Rasen mähen");

        Board board = service.setSlot(rasen, new SlotRequest(THREE_PM, null));

        Board.TodoView todo = inToday(board, rasen);
        assertNotNull(todo, "steht jetzt in Heute");
        assertTrue(todo.today());
        assertEquals(THREE_PM, todo.slot().start());
        assertEquals(30, todo.slot().minutes());
        assertEquals(THREE_PM.plus(Duration.ofMinutes(30)), todo.slot().end());
        // Im Bereich steht derselbe Plan - es ist dieselbe Aufgabe.
        assertEquals(THREE_PM, board.areas().getFirst().todos().getFirst().slot().start());
    }

    @Test
    void verschiebenUndDauerAendernErsetztDenPlan() {
        String rasen = create("Rasen mähen");
        service.addToToday(rasen);
        service.setSlot(rasen, new SlotRequest(THREE_PM, 30));

        Board board = service.setSlot(rasen, new SlotRequest(THREE_PM.plus(Duration.ofMinutes(45)), 90));

        Board.TodoView todo = inToday(board, rasen);
        assertEquals(THREE_PM.plus(Duration.ofMinutes(45)), todo.slot().start());
        assertEquals(90, todo.slot().minutes());
        assertEquals(1, board.today().items().size(), "nicht doppelt in Heute");
    }

    @Test
    void sekundenFallenWeg() {
        String rasen = create("Rasen mähen");

        Board board = service.setSlot(rasen, new SlotRequest(THREE_PM.plusSeconds(42), 15));

        assertEquals(THREE_PM, inToday(board, rasen).slot().start());
    }

    @Test
    void ohneBeginnOderMitUnsinnigerDauerIstEs400() {
        String rasen = create("Rasen mähen");

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.setSlot(rasen, new SlotRequest(null, 30))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.setSlot(rasen, new SlotRequest(THREE_PM, 0))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.setSlot(rasen, new SlotRequest(THREE_PM, 24 * 60 + 1))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.setSlot("gibt-es-nicht", new SlotRequest(THREE_PM, 30))).getStatusCode());
        assertTrue(stored.get().today().isEmpty(), "nichts geholt");
    }

    @Test
    void runternehmenLaesstDieAufgabeInHeute() {
        String rasen = create("Rasen mähen");
        service.setSlot(rasen, new SlotRequest(THREE_PM, 30));

        Board board = service.clearSlot(rasen);

        Board.TodoView todo = inToday(board, rasen);
        assertNotNull(todo);
        assertNull(todo.slot());
        // Noch einmal: nichts passiert, kein Fehler.
        assertNull(inToday(service.clearSlot(rasen), rasen).slot());
    }

    @Test
    void ausHeuteNehmenNimmtAuchVonDerTimeline() {
        String rasen = create("Rasen mähen");
        service.setSlot(rasen, new SlotRequest(THREE_PM, 30));

        service.removeFromToday(rasen);
        Board board = service.addToToday(rasen);

        assertNull(inToday(board, rasen).slot(), "beim erneuten Holen ohne alten Plan");
    }

    @Test
    void textAendernLaesstDenPlanStehen() {
        String rasen = create("Rasen mähen");
        service.setSlot(rasen, new SlotRequest(THREE_PM, 60));

        // So schickt es jeder Client, der den Plan nicht kennt.
        Board board = service.update(rasen, new TodoRequest(null, null, "Rasen mähen (vorne)", null, null));

        assertEquals(60, inToday(board, rasen).slot().minutes());
    }

    @Test
    void abhakenLaesstDenPlanStehen() {
        String rasen = create("Rasen mähen");
        service.setSlot(rasen, new SlotRequest(THREE_PM, 60));

        Board board = service.done(rasen);

        assertNotNull(inToday(board, rasen).slot(), "erledigt bleibt es an seinem Platz, wie in der Liste");
    }

    @Test
    void derPlanVonGesternKommtNachMitternachtNichtMehrMit() {
        String rasen = create("Rasen mähen");
        service.setSlot(rasen, new SlotRequest(THREE_PM, 30));

        Board board = serviceAt(AFTER_MIDNIGHT).board(false);

        Board.TodoView todo = inToday(board, rasen);
        assertNotNull(todo, "offen bleibt es in Heute - kein Tagesreset");
        assertNull(todo.slot());
    }

    @Test
    void einPlanFuerMorgenKommtMit() {
        String rasen = create("Rasen mähen");
        Instant tomorrow = THREE_PM.plus(Duration.ofDays(1));

        Board board = service.setSlot(rasen, new SlotRequest(tomorrow, 30));

        assertEquals(tomorrow, inToday(board, rasen).slot().start());
    }

    @Test
    void holtManDieAufgabeDarueberFallenDieEinzelnGeplantenUnteraufgabenVonDerTimeline() {
        String arbeit = create("Hausarbeit");
        String gliederung = createSub(arbeit, "Gliederung");
        service.setSlot(gliederung, new SlotRequest(THREE_PM, 30));

        Board board = service.addToToday(arbeit);

        Board.TodoView top = inToday(board, arbeit);
        assertEquals(1, board.today().items().size());
        assertNull(top.children().getFirst().slot());
    }

    @Test
    void eineMitIhrerAufgabeGeholteUnteraufgabeBleibtDarunter() {
        String arbeit = create("Hausarbeit");
        String gliederung = createSub(arbeit, "Gliederung");
        service.addToToday(arbeit);

        service.setSlot(gliederung, new SlotRequest(THREE_PM, 30));

        assertEquals(List.of(arbeit), stored.get().today(), "nicht zusaetzlich einzeln geholt");
    }

    @Test
    void ohneKalenderIstDasFeldLeer() {
        assertNull(service.board(false).calendar());
    }
}

package com.fherrmann.todo.service;

import com.fherrmann.todo.dto.Board;
import com.fherrmann.todo.dto.TodayOrder;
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
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** „Heute": holen, ordnen, rausnehmen, Aufgaben ohne Bereich und was um Mitternacht passiert. */
class TodoTodayTest {

    /** 14:00 in Berlin. */
    private static final Instant NOW = Instant.parse("2026-09-04T12:00:00Z");
    /** 00:30 in Berlin, am Tag darauf. */
    private static final Instant AFTER_MIDNIGHT = Instant.parse("2026-09-04T22:30:00Z");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final AtomicReference<TodoData> stored = new AtomicReference<>();
    private TodoService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(NOW);
        stored.set(new TodoData(List.of(
                new Area("privat", "Privat", 0, NOW.minus(Duration.ofDays(30))),
                new Area("uni", "Uni", 1, NOW.minus(Duration.ofDays(30)))),
                List.of(), List.of()));
    }

    private TodoService serviceAt(Instant now) {
        TodoRepository repository = mock(TodoRepository.class);
        when(repository.load()).thenAnswer(inv -> stored.get());
        doAnswer(inv -> { stored.set(inv.getArgument(0)); return null; }).when(repository).save(any());
        return new TodoService(repository, mock(PushNotifier.class), Clock.fixed(now, BERLIN), 3);
    }

    private String create(String area, String title) {
        Board board = service.createTodo(new TodoRequest(area, null, title, null, null));
        return board.areas().stream().filter(a -> a.id().equals(area)).findFirst().orElseThrow()
                .todos().stream().filter(t -> t.title().equals(title)).findFirst().orElseThrow().id();
    }

    private String createSub(String area, String parent, String title) {
        service.createTodo(new TodoRequest(area, parent, title, null, null));
        return stored.get().todos().stream().filter(t -> t.title().equals(title)).findFirst().orElseThrow().id();
    }

    private static List<String> titles(Board board) {
        return board.today().items().stream().map(i -> i.todo().title()).toList();
    }

    @Test
    void geholtWirdAnsEndeUndNochmalHolenAendertNichts() {
        String rasen = create("privat", "Rasen mähen");
        String lesen = create("uni", "Lesen");
        service.addToToday(lesen);
        Board board = service.addToToday(rasen);
        assertEquals(List.of("Lesen", "Rasen mähen"), titles(board));
        assertEquals(2, board.today().openCount());
        assertEquals("Uni", board.today().items().get(0).areaName());
        assertTrue(board.areas().get(0).todos().get(0).today(), "im Bereich als geholt markiert");

        board = service.addToToday(lesen);
        assertEquals(List.of("Lesen", "Rasen mähen"), titles(board));
        assertEquals(List.of(lesen, rasen), stored.get().today());
    }

    @Test
    void rausnehmenLaesstSieImBereich() {
        String rasen = create("privat", "Rasen mähen");
        service.addToToday(rasen);
        Board board = service.removeFromToday(rasen);
        assertTrue(board.today().items().isEmpty());
        assertEquals(1, board.areas().get(0).todos().size());
        assertFalse(board.areas().get(0).todos().get(0).today());
        // Noch einmal rausnehmen: nichts passiert.
        service.removeFromToday(rasen);
    }

    @Test
    void ohneBereichNurInHeute() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.createTodo(new TodoRequest(null, null, "Müll", null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());

        Board board = service.createTodo(new TodoRequest(null, null, "Müll", null, null, null, null, true));
        assertEquals(List.of("Müll"), titles(board));
        Board.TodayItem item = board.today().items().get(0);
        assertNull(item.areaId());
        assertNull(item.areaName());
        assertTrue(item.todo().today());
        assertTrue(board.areas().stream().allMatch(a -> a.todos().isEmpty()), "in keinem Bereich");

        String id = item.todo().id();
        e = assertThrows(ResponseStatusException.class, () -> service.removeFromToday(id));
        assertEquals("Eine Aufgabe ohne Bereich gibt es nur in Heute.", e.getReason());
        // Holen aendert nichts - sie steht schon dort.
        assertEquals(List.of(id), stored.get().today());
        service.addToToday(id);
        assertEquals(List.of(id), stored.get().today());
    }

    @Test
    void anlegenMitTodayImBereichHoltSieGleich() {
        Board board = service.createTodo(new TodoRequest("uni", null, "Gliederung", null, null, null, null, true));
        assertEquals(List.of("Gliederung"), titles(board));
        assertEquals("uni", board.today().items().get(0).areaId());
        assertEquals(1, board.areas().get(1).todos().size());
    }

    @Test
    void reihenfolgeNachDemZiehen() {
        String a = create("privat", "A");
        String b = create("privat", "B");
        String c = create("uni", "C");
        service.addToToday(a);
        service.addToToday(b);
        service.addToToday(c);
        // Was nicht in Heute steht, zaehlt nicht; was fehlt, rutscht ans Ende.
        Board board = service.orderToday(new TodayOrder(List.of(c, "gibtsnicht", a, c)));
        assertEquals(List.of("C", "A", "B"), titles(board));

        assertThrows(ResponseStatusException.class, () -> service.orderToday(new TodayOrder(null)));
    }

    @Test
    void abgehaktesBleibtAnSeinemPlatz() {
        String a = create("privat", "A");
        String b = create("privat", "B");
        String c = create("privat", "C");
        Arrays.asList(a, b, c).forEach(service::addToToday);
        Board board = service.done(b);
        assertEquals(List.of("A", "B", "C"), titles(board));
        assertNotNull(board.today().items().get(1).todo().doneAt());
        assertEquals(2, board.today().openCount());
        board = service.reopen(b);
        assertEquals(List.of("A", "B", "C"), titles(board));

        // Geordnet wird mit dem Erledigten - es zieht mit.
        service.done(a);
        board = service.orderToday(new TodayOrder(List.of(c, a, b)));
        assertEquals(List.of("C", "A", "B"), titles(board));
    }

    @Test
    void abgehakteUnteraufgabeBleibtAnIhremPlatz() {
        String arbeit = create("uni", "Hausarbeit");
        String gliederung = createSub("uni", arbeit, "Gliederung");
        createSub("uni", arbeit, "Literatur");
        service.addToToday(arbeit);
        Board board = service.done(gliederung);
        assertEquals(List.of("Gliederung", "Literatur"),
                board.today().items().get(0).todo().children().stream().map(Board.TodoView::title).toList());
        assertEquals(List.of("Literatur", "Gliederung"),
                board.areas().get(1).todos().get(0).children().stream().map(Board.TodoView::title).toList(),
                "im Bereich rutscht sie weiter nach unten");
    }

    @Test
    void erledigtesStehtBisMitternacht() {
        String a = create("privat", "A");
        service.addToToday(a);
        service.createTodo(new TodoRequest(null, null, "Müll", null, null, null, null, true));
        String muell = stored.get().today().get(1);
        service.done(a);
        Board board = serviceAt(NOW.plus(Duration.ofMinutes(5))).done(muell);
        assertEquals(List.of("A", "Müll"), titles(board), "heute erledigt, an ihrem Platz");
        assertEquals(0, board.hiddenDoneCount());

        Board tomorrow = serviceAt(AFTER_MIDNIGHT).board(false);
        assertTrue(tomorrow.today().items().isEmpty());
        assertEquals(1, tomorrow.areas().get(0).todos().size(), "im Bereich steht sie noch drei Tage");
        assertEquals(1, tomorrow.hiddenDoneCount(), "die ohne Bereich ist nirgends mehr zu sehen");
        assertEquals(List.of("A", "Müll"), titles(serviceAt(AFTER_MIDNIGHT).board(true)));
    }

    @Test
    void hauptaufgabeBringtIhreUnteraufgabenMit() {
        String arbeit = create("uni", "Hausarbeit");
        String gliederung = createSub("uni", arbeit, "Gliederung");
        createSub("uni", arbeit, "Literatur");

        // Erst einzeln: mit dem Text der Aufgabe darueber.
        Board board = service.addToToday(gliederung);
        Board.TodayItem item = board.today().items().get(0);
        assertEquals("Gliederung", item.todo().title());
        assertEquals(arbeit, item.parentId());
        assertEquals("Hausarbeit", item.parentTitle());

        // Dann die ganze Aufgabe: die einzeln geholte stuende sonst doppelt da.
        board = service.addToToday(arbeit);
        assertEquals(List.of("Hausarbeit"), titles(board));
        assertEquals(List.of("Gliederung", "Literatur"),
                board.today().items().get(0).todo().children().stream().map(Board.TodoView::title).toList());
        assertEquals(3, board.today().openCount());
        assertEquals(List.of(arbeit), stored.get().today());

        // Und eine Unteraufgabe holen, deren Aufgabe schon dort steht: nichts.
        service.addToToday(gliederung);
        assertEquals(List.of(arbeit), stored.get().today());
    }

    @Test
    void unteraufgabenInHeuteNurBisMitternachtErledigt() {
        String arbeit = create("uni", "Hausarbeit");
        String gliederung = createSub("uni", arbeit, "Gliederung");
        service.addToToday(arbeit);
        service.done(gliederung);
        Board tomorrow = serviceAt(AFTER_MIDNIGHT).board(false);
        assertTrue(tomorrow.today().items().get(0).todo().children().isEmpty());
        assertEquals(1, tomorrow.areas().get(1).todos().get(0).children().size(), "im Bereich noch da");
    }

    @Test
    void loeschenNimmtAuchAusHeute() {
        String arbeit = create("uni", "Hausarbeit");
        String gliederung = createSub("uni", arbeit, "Gliederung");
        String rasen = create("privat", "Rasen mähen");
        service.addToToday(gliederung);
        service.addToToday(rasen);
        service.deleteTodo(arbeit);
        assertEquals(List.of(rasen), stored.get().today());
        service.deleteArea("privat");
        assertTrue(stored.get().today().isEmpty());
    }

    @Test
    void unteraufgabeOhneBereichNurUnterEinerOhneBereich() {
        service.createTodo(new TodoRequest(null, null, "Müll", null, null, null, null, true));
        String muell = stored.get().today().get(0);
        String rasen = create("privat", "Rasen mähen");
        assertThrows(ResponseStatusException.class,
                () -> service.createTodo(new TodoRequest("privat", muell, "Tonne", null, null)));
        assertThrows(ResponseStatusException.class,
                () -> service.createTodo(new TodoRequest(null, rasen, "Kanten", null, null, null, null, true)));
        Board board = service.createTodo(new TodoRequest(null, muell, "Gelbe Tonne", null, null, null, null, true));
        assertEquals(List.of("Müll"), titles(board));
        assertEquals("Gelbe Tonne", board.today().items().get(0).todo().children().get(0).title());
        assertEquals(List.of(muell), stored.get().today(), "die Unteraufgabe kommt mit ihrer Aufgabe");
    }
}

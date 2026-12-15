package com.fherrmann.todo.service;

import com.fherrmann.todo.calendar.CalendarStore;
import com.fherrmann.todo.dto.AreaRequest;
import com.fherrmann.todo.dto.Board;
import com.fherrmann.todo.dto.SlotRequest;
import com.fherrmann.todo.dto.TodayOrder;
import com.fherrmann.todo.dto.TodoRequest;
import com.fherrmann.todo.dto.ReminderRequest;
import com.fherrmann.todo.model.Area;
import com.fherrmann.todo.model.Reminder;
import com.fherrmann.todo.model.Slot;
import com.fherrmann.todo.model.Todo;
import com.fherrmann.todo.model.TodoData;
import com.fherrmann.todo.push.PushNotifier;
import com.fherrmann.todo.repository.TodoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Die Regeln: Bereiche, Aufgaben, Unteraufgaben, und was nach dem Abhaken
 * passiert.
 *
 * <p>Die eine Regel, die nicht offensichtlich ist: <b>Erledigtes verschwindet,
 * wird aber nicht geloescht.</b> Eine abgehakte Aufgabe bleibt drei Tage
 * durchgestrichen stehen - lange genug, um ein Versehen zu bemerken - und
 * faellt dann aus dem Brett. In der Datei steht sie weiter; {@code all=true}
 * holt sie zurueck.
 *
 * <p>Jedes Aendern laedt, aendert und speichert unter einer Sperre - derselben
 * wie der {@link ReminderScheduler}. Sonst schriebe ein Lauf, der zwischen
 * Laden und Speichern Pushes verschickt, seinen alten Stand zurueck, und was in
 * der Zeit dazukam, waere weg. Nachgesendete Aenderungen aus dem Postausgang
 * der App kommen in Schueben, da faellt so etwas auf.
 */
@Service
public class TodoService {

    static final int MAX_TITLE = 200;
    static final int MAX_AREA_NAME = 40;
    static final int MAX_LINK = 500;
    static final int MAX_NOTIFICATION_TITLE = 100;
    static final int MAX_NOTIFICATION_BODY = 300;
    /** So lang ist ein frisch auf die Timeline gezogener Block in Fokus. */
    static final int DEFAULT_SLOT_MINUTES = 30;
    static final int MIN_SLOT_MINUTES = 5;
    static final int MAX_SLOT_MINUTES = 24 * 60;
    /** Kennungen, die ein Client selbst vergibt: kleingeschriebene UUIDs, wie der Dienst sie auch erzeugt. */
    private static final Pattern CLIENT_ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final TodoRepository repository;
    private final PushNotifier notifier;
    private final Clock clock;
    private final Duration doneVisible;
    /** Termine fuer die Timeline; {@code null} in Tests, die sie nicht brauchen. */
    private final CalendarStore calendar;

    public TodoService(TodoRepository repository, PushNotifier notifier, Clock clock, int doneVisibleDays) {
        this(repository, notifier, clock, doneVisibleDays, null);
    }

    @Autowired
    public TodoService(TodoRepository repository, PushNotifier notifier, Clock clock,
                       @Value("${todo.done-visible-days:3}") int doneVisibleDays, CalendarStore calendar) {
        this.repository = repository;
        this.notifier = notifier;
        this.clock = clock;
        this.doneVisible = Duration.ofDays(doneVisibleDays);
        this.calendar = calendar;
    }

    // MARK: - Das Brett

    public Board board(boolean includeHidden) {
        return board(repository.load(), includeHidden);
    }

    Board board(TodoData data, boolean includeHidden) {
        Instant now = Instant.now(clock);
        LocalDate day = LocalDate.now(clock);
        Set<String> inToday = new HashSet<>(data.today());
        List<Board.AreaView> areas = new ArrayList<>();
        int hiddenTotal = 0;
        List<Area> sorted = new ArrayList<>(data.areas());
        sorted.sort(Comparator.comparingInt(Area::position).thenComparing(Area::createdAt));
        for (Area area : sorted) {
            List<Board.TodoView> tops = new ArrayList<>();
            int open = 0;
            int hidden = 0;
            for (Todo todo : sortedTodos(data, area.id(), null)) {
                // Eine Unteraufgabe haengt am Schicksal ihrer Aufgabe: ist die
                // verschwunden, ist sie es auch - egal ob selbst erledigt.
                if (!isVisible(todo, now) && !includeHidden) {
                    hidden++;
                    continue;
                }
                List<Board.TodoView> children = new ArrayList<>();
                for (Todo child : sortedTodos(data, area.id(), todo.id())) {
                    if (!isVisible(child, now) && !includeHidden) {
                        hidden++;
                        continue;
                    }
                    if (!child.isDone()) {
                        open++;
                    }
                    children.add(view(child, List.of(), inToday, day));
                }
                if (!todo.isDone()) {
                    open++;
                }
                tops.add(view(todo, children, inToday, day));
            }
            hiddenTotal += hidden;
            areas.add(new Board.AreaView(area.id(), area.name(), area.position(), open, hidden, tops));
        }
        Set<String> shownToday = new HashSet<>();
        Board.TodayView today = today(data, now, includeHidden, inToday, shownToday);
        // Aufgaben ohne Bereich gibt es nur in „Heute" - was dort ausgeblendet ist,
        // zaehlt zu den aelteren erledigten wie das aus den Bereichen.
        hiddenTotal += (int) data.todos().stream()
                .filter(t -> t.isAdHoc() && !shownToday.contains(t.id())).count();
        return new Board(areas, today, includeHidden, hiddenTotal, now, calendar == null ? null : calendar.view());
    }

    /**
     * „Heute": die geholten Aufgaben in Felix' Reihenfolge. Was heute erledigt
     * wurde, bleibt an seinem Platz stehen, statt nach unten zu rutschen -
     * Erledigtes von gestern ist hier weg, auch wenn es in seinem Bereich noch
     * drei Tage durchgestrichen steht. Eine geholte Hauptaufgabe bringt ihre
     * Unteraufgaben mit (auch die in ihrer Reihenfolge, abgehakt oder nicht);
     * eine einzeln geholte Unteraufgabe steht fuer sich, mit dem Text der
     * Aufgabe darueber.
     */
    private Board.TodayView today(TodoData data, Instant now, boolean includeHidden, Set<String> inToday,
                                  Set<String> shown) {
        LocalDate day = LocalDate.now(clock);
        Map<String, Todo> byId = new HashMap<>();
        for (Todo todo : data.todos()) {
            byId.put(todo.id(), todo);
        }
        Map<String, Area> areas = new HashMap<>();
        for (Area area : data.areas()) {
            areas.put(area.id(), area);
        }
        List<String> order = new ArrayList<>(new LinkedHashSet<>(data.today()));
        // Aufgaben ohne Bereich stehen beim Anlegen schon in der Liste; fehlt eine
        // trotzdem, steht sie hinten statt nirgends.
        for (Todo todo : sortedTodos(data, null, null)) {
            if (!inToday.contains(todo.id())) {
                order.add(todo.id());
            }
        }
        List<Board.TodayItem> items = new ArrayList<>();
        int openCount = 0;
        for (String id : order) {
            Todo todo = byId.get(id);
            if (todo == null) {
                continue;
            }
            Todo parent = todo.parentId() == null ? null : byId.get(todo.parentId());
            Area area = todo.isAdHoc() ? null : areas.get(todo.areaId());
            if ((!todo.isAdHoc() && area == null) || (parent != null && coveredByParent(parent, inToday))) {
                continue;
            }
            // Eine Unteraufgabe haengt am Schicksal ihrer Aufgabe - wie im Bereich.
            if (!includeHidden && (!isToday(todo, day) || (parent != null && !isVisible(parent, now)))) {
                continue;
            }
            List<Board.TodoView> children = new ArrayList<>();
            if (parent == null) {
                for (Todo child : todosOf(data, todo.areaId(), todo.id())) {
                    if (!includeHidden && !isToday(child, day)) {
                        continue;
                    }
                    if (!child.isDone()) {
                        openCount++;
                    }
                    shown.add(child.id());
                    children.add(view(child, List.of(), inToday, day));
                }
            }
            shown.add(todo.id());
            if (!todo.isDone()) {
                openCount++;
            }
            items.add(new Board.TodayItem(todo.areaId(), area == null ? null : area.name(),
                    parent == null ? null : parent.id(), parent == null ? null : parent.title(),
                    view(todo, children, inToday, day)));
        }
        return new Board.TodayView(openCount, items);
    }

    /** Offen, oder heute erledigt - so lange steht etwas in „Heute". */
    private boolean isToday(Todo todo, LocalDate day) {
        return !todo.isDone() || !LocalDate.ofInstant(todo.doneAt(), clock.getZone()).isBefore(day);
    }

    /**
     * Ob eine Unteraufgabe schon mit ihrer Aufgabe in „Heute" steht - dann wird
     * sie nicht noch einmal einzeln gefuehrt.
     */
    private static boolean coveredByParent(Todo parent, Set<String> inToday) {
        return parent.isAdHoc() || inToday.contains(parent.id());
    }

    /**
     * Offene zuerst (aelteste oben), Erledigte dahinter (zuletzt erledigte oben).
     * Bereich {@code null}: die Aufgaben ohne Bereich.
     */
    private static List<Todo> sortedTodos(TodoData data, String areaId, String parentId) {
        List<Todo> todos = todosOf(data, areaId, parentId);
        todos.sort((a, b) -> {
            if (a.isDone() != b.isDone()) {
                return a.isDone() ? 1 : -1;
            }
            return a.isDone()
                    ? b.doneAt().compareTo(a.doneAt())
                    : a.createdAt().compareTo(b.createdAt());
        });
        return todos;
    }

    /**
     * In der Reihenfolge des Anlegens, abgehakt oder nicht - so stehen die
     * Unteraufgaben in „Heute", wo ein Haken nichts verschieben soll.
     */
    private static List<Todo> todosOf(TodoData data, String areaId, String parentId) {
        List<Todo> todos = new ArrayList<>();
        for (Todo todo : data.todos()) {
            if (Objects.equals(todo.areaId(), areaId)
                    && (parentId == null ? todo.parentId() == null : parentId.equals(todo.parentId()))) {
                todos.add(todo);
            }
        }
        todos.sort(Comparator.comparing(Todo::createdAt));
        return todos;
    }

    boolean isVisible(Todo todo, Instant now) {
        return !todo.isDone() || todo.doneAt().plus(doneVisible).isAfter(now);
    }

    /**
     * @param day heute - ein Plan von einem frueheren Tag kommt nicht mehr mit. „Heute"
     *            hat keinen Tagesreset, die Aufgabe steht morgen noch da, aber 14:00 von
     *            gestern ist kein Plan fuer heute.
     */
    private Board.TodoView view(Todo todo, List<Board.TodoView> children, Set<String> inToday, LocalDate day) {
        Slot slot = todo.slot();
        Board.SlotView slotView = slot == null
                || LocalDate.ofInstant(slot.start(), clock.getZone()).isBefore(day)
                ? null : new Board.SlotView(slot.start(), slot.end(), slot.minutes());
        return new Board.TodoView(todo.id(), todo.title(), todo.link(), todo.createdAt(), todo.doneAt(),
                todo.isDone() ? todo.doneAt().plus(doneVisible) : null,
                todo.dueAt(),
                inToday.contains(todo.id()),
                todo.reminders().stream()
                        .sorted(Comparator.comparing(Reminder::at))
                        .map(r -> new Board.ReminderView(r.id(), r.at(), r.sentAt()))
                        .toList(),
                children,
                slotView);
    }

    // MARK: - Bereiche

    public Board createArea(AreaRequest request) {
        synchronized (repository) {
            String name = cleanAreaName(request);
            TodoData data = repository.load();
            for (Area area : data.areas()) {
                if (area.name().equalsIgnoreCase(name)) {
                    throw badRequest("Den Bereich „" + area.name() + "“ gibt es schon.");
                }
            }
            int position = data.areas().stream().mapToInt(Area::position).max().orElse(-1) + 1;
            List<Area> areas = new ArrayList<>(data.areas());
            areas.add(new Area(TodoRepository.newId(), name, position, Instant.now(clock)));
            return save(data.withAreas(areas));
        }
    }

    public Board renameArea(String id, AreaRequest request) {
        synchronized (repository) {
            String name = cleanAreaName(request);
            TodoData data = repository.load();
            Area existing = findArea(data, id);
            List<Area> areas = new ArrayList<>();
            for (Area area : data.areas()) {
                areas.add(area.id().equals(id)
                        ? new Area(existing.id(), name, existing.position(), existing.createdAt())
                        : area);
            }
            return save(data.withAreas(areas));
        }
    }

    /** Loescht den Bereich mit allen Aufgaben - auch den erledigten. Weg ist weg. */
    public Board deleteArea(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            findArea(data, id);
            Set<String> gone = new HashSet<>();
            for (Todo todo : data.todos()) {
                if (id.equals(todo.areaId())) {
                    gone.add(todo.id());
                }
            }
            return save(new TodoData(
                    data.areas().stream().filter(a -> !a.id().equals(id)).toList(),
                    data.todos().stream().filter(t -> !gone.contains(t.id())).toList(),
                    data.today().stream().filter(t -> !gone.contains(t)).toList()));
        }
    }

    // MARK: - Aufgaben

    public Board createTodo(TodoRequest request) {
        String title = cleanTitle(request);
        String link = cleanLink(request.link());
        String clientId = cleanClientId(request.id());
        Board board;
        synchronized (repository) {
            TodoData data = repository.load();
            if (clientId != null && data.todos().stream().anyMatch(t -> t.id().equals(clientId))) {
                // Dieselbe Aufgabe noch einmal - aus dem Postausgang nachgesendet, weil
                // die erste Antwort unterwegs verloren ging. Nichts doppelt, keine zweite Meldung.
                return board(data, false);
            }
            board = addTodo(data, request, title, link, clientId);
        }
        // Erst wenn die Aufgabe steht: eine Meldung zu einer abgelehnten waere falscher Alarm.
        TodoRequest.Notification notification = request.notification();
        String notificationTitle = notification == null ? "" : shorten(notification.title(), MAX_NOTIFICATION_TITLE);
        if (!notificationTitle.isEmpty()) {
            notifier.announce(notificationTitle, shorten(notification.body(), MAX_NOTIFICATION_BODY), link);
        }
        return board;
    }

    /**
     * Ohne Bereich nur mit {@code today}: eine Aufgabe, die in „Heute" angelegt
     * wird und keiner Liste gehoert. Ein fehlender Bereich ohne das bleibt ein
     * Fehler - sonst landete jede Aufgabe eines Clients, der das Feld vergisst,
     * still in „Heute".
     */
    private Board addTodo(TodoData data, TodoRequest request, String title, String link, String clientId) {
        if (request.areaId() == null && !request.wantsToday()) {
            throw badRequest("Zu welchem Bereich gehört die Aufgabe?");
        }
        if (request.areaId() != null) {
            findArea(data, request.areaId());
        }
        Todo parent = null;
        if (request.parentId() != null) {
            parent = findTodo(data, request.parentId());
            if (parent.parentId() != null) {
                throw badRequest("Eine Unteraufgabe kann keine Unteraufgaben haben.");
            }
            if (!Objects.equals(parent.areaId(), request.areaId())) {
                throw badRequest("Die Aufgabe darüber liegt in einem anderen Bereich.");
            }
        }
        String id = clientId != null ? clientId : TodoRepository.newId();
        List<Todo> todos = new ArrayList<>(data.todos());
        todos.add(new Todo(id, request.areaId(), request.parentId(),
                title, link, Instant.now(clock), null, request.dueAt(), List.of()));
        List<String> today = new ArrayList<>(data.today());
        if (request.wantsToday() && (parent == null || !coveredByParent(parent, new HashSet<>(today)))) {
            today.add(id);
        }
        return save(new TodoData(data.areas(), todos, today));
    }

    /**
     * Die Kennung eines Clients: leer heisst keine. Sonst nur eine kleingeschriebene
     * UUID - der Client fragt spaeter mit genau dieser Zeichenkette nach der Aufgabe,
     * ein still umgeschriebener Wert fuehrte dann ins Leere.
     */
    private static String cleanClientId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String id = raw.trim();
        if (!CLIENT_ID.matcher(id).matches()) {
            throw badRequest("Die Kennung ist keine UUID.");
        }
        return id;
    }

    /**
     * Text und Faelligkeit aendern. Keine Faelligkeit im Request heisst: keine
     * mehr. Der Link bleibt unberuehrt, auch wenn der Rumpf keinen mitbringt -
     * so schicken es alle Clients, die ihn nicht kennen.
     */
    public Board update(String id, TodoRequest request) {
        synchronized (repository) {
            String title = cleanTitle(request);
            TodoData data = repository.load();
            findTodo(data, id);
            return save(data.withTodos(data.todos().stream()
                    .map(t -> t.id().equals(id) ? t.withTitleAndDueAt(title, request.dueAt()) : t).toList()));
        }
    }

    // MARK: - Erinnerungen

    public Board addReminder(String id, ReminderRequest request) {
        synchronized (repository) {
            if (request == null || request.at() == null) {
                throw badRequest("Wann soll erinnert werden?");
            }
            if (request.at().isBefore(Instant.now(clock))) {
                throw badRequest("Der Zeitpunkt liegt in der Vergangenheit.");
            }
            TodoData data = repository.load();
            Todo todo = findTodo(data, id);
            List<Reminder> reminders = new ArrayList<>(todo.reminders());
            reminders.add(new Reminder(TodoRepository.newId(), request.at(), null));
            return save(replace(data, todo.withReminders(reminders)));
        }
    }

    public Board deleteReminder(String id, String reminderId) {
        synchronized (repository) {
            TodoData data = repository.load();
            Todo todo = findTodo(data, id);
            List<Reminder> reminders = todo.reminders().stream()
                    .filter(r -> !r.id().equals(reminderId)).toList();
            if (reminders.size() == todo.reminders().size()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Erinnerung nicht gefunden.");
            }
            return save(replace(data, todo.withReminders(reminders)));
        }
    }

    private static TodoData replace(TodoData data, Todo updated) {
        return data.withTodos(data.todos().stream()
                .map(t -> t.id().equals(updated.id()) ? updated : t).toList());
    }

    /** Abhaken. Noch einmal abhaken aendert nichts - der Zeitpunkt bleibt der erste. */
    public Board done(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            findTodo(data, id);
            Instant now = Instant.now(clock);
            return save(data.withTodos(data.todos().stream()
                    .map(t -> t.id().equals(id) && !t.isDone() ? t.withDoneAt(now) : t).toList()));
        }
    }

    /** Haken zurueck - auch bei einer, die schon aus dem Brett gefallen war. */
    public Board reopen(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            findTodo(data, id);
            return save(data.withTodos(data.todos().stream()
                    .map(t -> t.id().equals(id) ? t.withDoneAt(null) : t).toList()));
        }
    }

    /** Wirklich loeschen, samt Unteraufgaben. Der Ausnahmefall, nicht der Weg. */
    public Board deleteTodo(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            findTodo(data, id);
            Set<String> gone = new HashSet<>();
            for (Todo todo : data.todos()) {
                if (todo.id().equals(id) || id.equals(todo.parentId())) {
                    gone.add(todo.id());
                }
            }
            return save(new TodoData(data.areas(),
                    data.todos().stream().filter(t -> !gone.contains(t.id())).toList(),
                    data.today().stream().filter(t -> !gone.contains(t)).toList()));
        }
    }

    // MARK: - Heute

    /**
     * Holt eine Aufgabe nach „Heute", ans Ende. Steht sie schon dort - selbst
     * oder mit ihrer Aufgabe darueber -, aendert sich nichts. Eine Hauptaufgabe
     * bringt ihre Unteraufgaben mit; einzeln geholte fallen dabei aus der Liste,
     * sonst stuenden sie doppelt da.
     */
    public Board addToToday(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            TodoData pinned = pinned(data, findTodo(data, id));
            return pinned == data ? board(data, false) : save(pinned);
        }
    }

    /**
     * Der Stand mit der Aufgabe in „Heute" - oder {@code data} selbst, wenn sie schon
     * dort steht (selbst, als Aufgabe ohne Bereich oder mit ihrer Aufgabe darueber).
     * Einzeln geholte Unteraufgaben fallen dabei aus der Liste und von der Timeline:
     * sie stehen jetzt mit ihr da, und nur Eintraege von „Heute" haben einen Platz darauf.
     */
    private TodoData pinned(TodoData data, Todo todo) {
        String id = todo.id();
        Set<String> inToday = new HashSet<>(data.today());
        Todo parent = todo.parentId() == null ? null : findTodo(data, todo.parentId());
        if (todo.isAdHoc() || inToday.contains(id) || (parent != null && coveredByParent(parent, inToday))) {
            return data;
        }
        Set<String> children = new HashSet<>();
        for (Todo other : data.todos()) {
            if (id.equals(other.parentId())) {
                children.add(other.id());
            }
        }
        List<String> today = new ArrayList<>(data.today().stream().filter(t -> !children.contains(t)).toList());
        today.add(id);
        return new TodoData(data.areas(),
                data.todos().stream().map(t -> children.contains(t.id()) ? t.withSlot(null) : t).toList(),
                today);
    }

    /**
     * Nimmt eine Aufgabe aus „Heute" - in ihrem Bereich bleibt sie. Eine Aufgabe
     * ohne Bereich hat kein Woanders; sie wird abgehakt oder geloescht.
     */
    public Board removeFromToday(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            Todo todo = findTodo(data, id);
            if (todo.isAdHoc()) {
                throw badRequest("Eine Aufgabe ohne Bereich gibt es nur in Heute.");
            }
            // Raus aus „Heute" heisst auch runter von der Timeline - die zeigt nur „Heute".
            return save(new TodoData(data.areas(),
                    todo.slot() == null ? data.todos() : replace(data, todo.withSlot(null)).todos(),
                    data.today().stream().filter(t -> !t.equals(id)).toList()));
        }
    }

    // MARK: - Timeline

    /**
     * Legt eine Aufgabe auf die Timeline oder verschiebt sie dort. Steht sie noch
     * nicht in „Heute", kommt sie dorthin (ans Ende) - die Timeline ist ein Blick
     * auf „Heute", nicht daneben. So kann auch der Assistent „X um 14 Uhr" planen.
     */
    public Board setSlot(String id, SlotRequest request) {
        synchronized (repository) {
            if (request == null || request.start() == null) {
                throw badRequest("Wann soll es losgehen?");
            }
            int minutes = request.minutes() == null ? DEFAULT_SLOT_MINUTES : request.minutes();
            if (minutes < MIN_SLOT_MINUTES || minutes > MAX_SLOT_MINUTES) {
                throw badRequest("Die Dauer muss zwischen " + MIN_SLOT_MINUTES + " Minuten und 24 Stunden liegen.");
            }
            TodoData data = repository.load();
            Todo todo = findTodo(data, id);
            TodoData pinned = pinned(data, todo);
            Slot slot = new Slot(request.start().truncatedTo(ChronoUnit.MINUTES), minutes);
            return save(replace(pinned, findTodo(pinned, id).withSlot(slot)));
        }
    }

    /** Von der Timeline nehmen - in „Heute" bleibt die Aufgabe. Noch einmal aendert nichts. */
    public Board clearSlot(String id) {
        synchronized (repository) {
            TodoData data = repository.load();
            Todo todo = findTodo(data, id);
            return todo.slot() == null ? board(data, false) : save(replace(data, todo.withSlot(null)));
        }
    }

    /**
     * Die Reihenfolge, wie sie nach dem Ziehen zu sehen ist. Kennungen, die nicht
     * (mehr) in „Heute" stehen, zaehlen nicht; was in „Heute" steht, aber nicht
     * mitkam - eben auf einem anderen Geraet geholt, oder Erledigtes von gestern -,
     * rutscht ans Ende statt verloren zu gehen.
     */
    public Board orderToday(TodayOrder order) {
        synchronized (repository) {
            if (order == null || order.ids() == null) {
                throw badRequest("Welche Reihenfolge?");
            }
            TodoData data = repository.load();
            Set<String> current = new LinkedHashSet<>(data.today());
            Set<String> next = new LinkedHashSet<>();
            for (String id : order.ids()) {
                if (current.contains(id)) {
                    next.add(id);
                }
            }
            next.addAll(current);
            return save(data.withToday(List.copyOf(next)));
        }
    }

    // MARK: - Kleinkram

    private Board save(TodoData data) {
        repository.save(data);
        return board(data, false);
    }

    private static Area findArea(TodoData data, String id) {
        return data.areas().stream().filter(a -> a.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bereich nicht gefunden."));
    }

    private static Todo findTodo(TodoData data, String id) {
        return data.todos().stream().filter(t -> t.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Aufgabe nicht gefunden."));
    }

    private static String cleanTitle(TodoRequest request) {
        String title = request == null || request.title() == null ? "" : request.title().trim();
        if (title.isEmpty()) {
            throw badRequest("Eine Aufgabe braucht einen Text.");
        }
        if (title.length() > MAX_TITLE) {
            throw badRequest("Der Text darf höchstens " + MAX_TITLE + " Zeichen haben.");
        }
        return title;
    }

    /**
     * Leer heisst kein Link. Sonst nur eine absolute Adresse mit http oder
     * https: die Weboberflaeche setzt den Link als {@code href}, und ein
     * {@code javascript:}-Link waere dort ausfuehrbarer Code.
     */
    private static String cleanLink(String raw) {
        String link = raw == null ? "" : raw.trim();
        if (link.isEmpty()) {
            return null;
        }
        if (link.length() > MAX_LINK) {
            throw badRequest("Der Link ist zu lang.");
        }
        String lower = link.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            throw badRequest("Der Link muss mit https:// oder http:// anfangen.");
        }
        if (!hasHost(link)) {
            throw badRequest("Der Link ist keine gültige Adresse.");
        }
        return link;
    }

    private static boolean hasHost(String link) {
        try {
            return new URI(link).getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /**
     * Eine Zeile, notfalls gekuerzt. Die Benachrichtigung ist Beiwerk: an ihr
     * soll keine Aufgabe scheitern, die sonst angelegt wuerde.
     */
    private static String shorten(String raw, int max) {
        String text = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
    }

    private static String cleanAreaName(AreaRequest request) {
        String name = request == null || request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw badRequest("Ein Bereich braucht einen Namen.");
        }
        if (name.length() > MAX_AREA_NAME) {
            throw badRequest("Der Name darf höchstens " + MAX_AREA_NAME + " Zeichen haben.");
        }
        return name;
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}

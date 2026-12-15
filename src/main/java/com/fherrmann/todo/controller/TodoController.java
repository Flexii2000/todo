package com.fherrmann.todo.controller;

import com.fherrmann.todo.calendar.CalendarStore;
import com.fherrmann.todo.calendar.CalendarUpload;
import com.fherrmann.todo.dto.AreaRequest;
import com.fherrmann.todo.dto.DeviceRegistration;
import com.fherrmann.todo.dto.ReminderRequest;
import com.fherrmann.todo.push.DeviceTokens;
import com.fherrmann.todo.dto.Board;
import com.fherrmann.todo.dto.SlotRequest;
import com.fherrmann.todo.dto.TodayOrder;
import com.fherrmann.todo.dto.TodoRequest;
import com.fherrmann.todo.service.TodoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Jede Antwort ist das ganze Brett ({@link Board}); die Clients setzen nichts zusammen. */
@RestController
@RequestMapping("/api")
public class TodoController {

    private final TodoService service;
    private final DeviceTokens devices;
    private final CalendarStore calendar;

    public TodoController(TodoService service, DeviceTokens devices, CalendarStore calendar) {
        this.service = service;
        this.devices = devices;
        this.calendar = calendar;
    }

    /** @param all auch erledigte Aufgaben, die aelter als die Sichtfrist sind */
    @GetMapping("/board")
    public Board board(@RequestParam(defaultValue = "false") boolean all) {
        return service.board(all);
    }

    @PostMapping("/areas")
    public ResponseEntity<Board> createArea(@RequestBody AreaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createArea(request));
    }

    @PutMapping("/areas/{id}")
    public Board renameArea(@PathVariable String id, @RequestBody AreaRequest request) {
        return service.renameArea(id, request);
    }

    @DeleteMapping("/areas/{id}")
    public Board deleteArea(@PathVariable String id) {
        return service.deleteArea(id);
    }

    @PostMapping("/todos")
    public ResponseEntity<Board> createTodo(@RequestBody TodoRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createTodo(request));
    }

    /** Text und Faelligkeit. Ohne {@code dueAt} im Rumpf gibt es keine mehr; der Link bleibt. */
    @PutMapping("/todos/{id}")
    public Board updateTodo(@PathVariable String id, @RequestBody TodoRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/todos/{id}/reminders")
    public ResponseEntity<Board> addReminder(@PathVariable String id, @RequestBody ReminderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addReminder(id, request));
    }

    @DeleteMapping("/todos/{id}/reminders/{reminderId}")
    public Board deleteReminder(@PathVariable String id, @PathVariable String reminderId) {
        return service.deleteReminder(id, reminderId);
    }

    /** Die Fokus-App meldet ihre Push-Kennung an - bei jedem Start, iOS tauscht sie gelegentlich. */
    @PostMapping("/devices")
    public ResponseEntity<Void> registerDevice(@RequestBody DeviceRegistration request) {
        if (request == null || request.token() == null || request.token().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        devices.add(request.token().trim());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/todos/{id}/done")
    public Board done(@PathVariable String id) {
        return service.done(id);
    }

    @DeleteMapping("/todos/{id}/done")
    public Board reopen(@PathVariable String id) {
        return service.reopen(id);
    }

    @DeleteMapping("/todos/{id}")
    public Board deleteTodo(@PathVariable String id) {
        return service.deleteTodo(id);
    }

    /** Nach „Heute" holen, ans Ende - noch einmal holen aendert nichts. */
    @PostMapping("/todos/{id}/today")
    public Board addToToday(@PathVariable String id) {
        return service.addToToday(id);
    }

    /** Aus „Heute" nehmen; im Bereich bleibt die Aufgabe. */
    @DeleteMapping("/todos/{id}/today")
    public Board removeFromToday(@PathVariable String id) {
        return service.removeFromToday(id);
    }

    /** Die Reihenfolge in „Heute", zuerst oben. */
    @PutMapping("/today")
    public Board orderToday(@RequestBody TodayOrder order) {
        return service.orderToday(order);
    }

    /** Auf die Timeline legen oder dort verschieben; holt die Aufgabe dabei nach „Heute". */
    @PutMapping("/todos/{id}/slot")
    public Board setSlot(@PathVariable String id, @RequestBody SlotRequest request) {
        return service.setSlot(id, request);
    }

    /** Von der Timeline nehmen; in „Heute" bleibt sie. */
    @DeleteMapping("/todos/{id}/slot")
    public Board clearSlot(@PathVariable String id) {
        return service.clearSlot(id);
    }

    /**
     * Felix' Termine der naechsten Tage, vom Assistenten (alle paar Minuten, jedes Mal
     * vollstaendig). Antwortet ohne Brett - der Assistent braucht keins.
     */
    @PutMapping("/calendar")
    public ResponseEntity<Void> putCalendar(@RequestBody CalendarUpload upload) {
        calendar.replace(upload);
        return ResponseEntity.noContent().build();
    }
}

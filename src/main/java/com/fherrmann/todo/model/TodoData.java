package com.fherrmann.todo.model;

import java.util.List;

/**
 * Alles, was in {@code todo.json} steht.
 *
 * @param today die Aufgaben in „Heute", als Kennungen in der Reihenfolge, die
 *              Felix festgelegt hat - zuerst oben. Aufgaben ohne Bereich
 *              stehen immer darin, alle anderen nur, wenn sie geholt wurden.
 *              Erledigte bleiben in der Liste: ob sie zu sehen sind, ist wie
 *              beim Brett eine Frage des Lesens, nicht des Speicherns.
 */
public record TodoData(List<Area> areas, List<Todo> todos, List<String> today) {

    public TodoData {
        areas = areas == null ? List.of() : List.copyOf(areas);
        todos = todos == null ? List.of() : List.copyOf(todos);
        // Aeltere Dateien kennen „Heute" nicht - dann steht eben nichts darin.
        today = today == null ? List.of() : List.copyOf(today);
    }

    // Ohne Konstruktor mit zwei Feldern: wer Bereiche oder Aufgaben ersetzt,
    // nimmt „Heute" so mit und kann es nicht aus Versehen leeren.

    public TodoData withAreas(List<Area> areas) {
        return new TodoData(areas, todos, today);
    }

    public TodoData withTodos(List<Todo> todos) {
        return new TodoData(areas, todos, today);
    }

    public TodoData withToday(List<String> today) {
        return new TodoData(areas, todos, today);
    }
}

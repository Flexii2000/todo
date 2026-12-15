package com.fherrmann.todo.dto;

import java.time.Instant;

/**
 * Eine Aufgabe auf die Timeline legen oder dort verschieben ({@code PUT
 * /api/todos/{id}/slot}). Ohne {@code minutes} dauert sie 30 Minuten - so lang
 * ist ein frisch gezogener Block in Fokus.
 */
public record SlotRequest(Instant start, Integer minutes) {
}

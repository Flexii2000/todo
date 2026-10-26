package com.fherrmann.todo.dto;

import java.util.List;

/** Die Reihenfolge in „Heute", wie sie nach dem Ziehen zu sehen ist - zuerst oben. */
public record TodayOrder(List<String> ids) {
}

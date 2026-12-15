package com.fherrmann.todo.controller;

import com.fherrmann.todo.push.PushNotifier;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Timeline und Termine ueber HTTP - so, wie Fokus und der Assistent sie schicken,
 * und so, dass aeltere Clients weiter alles bekommen, was sie kennen.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "todo.data-file=build/tmp/timeline-api-test/todo.json",
        "todo.calendar-file=build/tmp/timeline-api-test/calendar.json",
        "todo.push.devices-file=build/tmp/timeline-api-test/devices.json",
        "todo.security.token=testtoken"})
class TodoTimelineApiTest {

    private static final Path DATA = Path.of("build/tmp/timeline-api-test/todo.json");
    private static final Cookie COOKIE = new Cookie("fh_private", "testtoken");
    private static final String RASEN = "0b7c3a52-4e0f-4c8e-9f1d-2a6b5c4d3e21";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @MockitoBean
    private PushNotifier notifier;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        Files.deleteIfExists(DATA);
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
    }

    /** Heute 15:00 in Berlin - die Termine muessen heute liegen, sonst filtert das Brett sie weg. */
    private static Instant todayAt(int hour) {
        return LocalDate.now(ZoneId.of("Europe/Berlin")).atTime(hour, 0).atZone(ZoneId.of("Europe/Berlin"))
                .toInstant();
    }

    @Test
    void einplanenVerschiebenUndRunternehmen() throws Exception {
        mockMvc.perform(post("/api/todos").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"" + RASEN + "\",\"areaId\":null,\"title\":\"Rasen\",\"today\":true}"))
                .andExpect(status().isCreated())
                // Ein Feld, das jeder Client sieht - auch als null.
                .andExpect(jsonPath("$.today.items[0].todo", hasKey("slot")))
                .andExpect(jsonPath("$.today.items[0].todo.slot", nullValue()));

        String start = todayAt(15).toString();
        mockMvc.perform(put("/api/todos/" + RASEN + "/slot").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"start\":\"" + start + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.items[0].todo.slot.start").value(start))
                .andExpect(jsonPath("$.today.items[0].todo.slot.minutes").value(30))
                .andExpect(jsonPath("$.today.items[0].todo.slot.end").value(todayAt(15).plus(30, ChronoUnit.MINUTES).toString()));

        // Mit Zone wie aus Fokus (ISO mit Versatz) - derselbe Zeitpunkt.
        mockMvc.perform(put("/api/todos/" + RASEN + "/slot").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"start\":\"" + DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                                todayAt(16).atZone(ZoneId.of("Europe/Berlin"))) + "\",\"minutes\":45}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.items[0].todo.slot.start").value(todayAt(16).toString()))
                .andExpect(jsonPath("$.today.items[0].todo.slot.minutes").value(45));

        // Ein aelterer Client aendert den Text - der Plan bleibt.
        mockMvc.perform(put("/api/todos/" + RASEN).cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Rasen mähen\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.items[0].todo.slot.minutes").value(45));

        mockMvc.perform(delete("/api/todos/" + RASEN + "/slot").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.items", hasSize(1)))
                .andExpect(jsonPath("$.today.items[0].todo.slot", nullValue()));
    }

    @Test
    void falscheAngabenSind400UndOhneCookie403() throws Exception {
        mockMvc.perform(post("/api/todos").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"" + RASEN + "\",\"areaId\":null,\"title\":\"Rasen\",\"today\":true}"))
                .andExpect(status().isCreated());

        mockMvc.perform(put("/api/todos/" + RASEN + "/slot").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"minutes\":30}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/todos/" + RASEN + "/slot").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"start\":\"" + todayAt(15) + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/calendar").contentType(MediaType.APPLICATION_JSON).content("{\"events\":[]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void termineVomAssistentenStehenImBrett() throws Exception {
        String body = "{\"events\":[{\"id\":\"u1\",\"title\":\"Termin A\",\"start\":\"" + todayAt(9)
                + "\",\"end\":\"" + todayAt(10) + "\",\"allDay\":false,\"calendar\":\"Kalender A\"},"
                + "{\"title\":\"Termin B\",\"start\":\"" + todayAt(0) + "\",\"allDay\":true}]}";

        mockMvc.perform(put("/api/calendar").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/board").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendar.syncedAt", not(nullValue())))
                .andExpect(jsonPath("$.calendar.events", hasSize(2)))
                .andExpect(jsonPath("$.calendar.events[0].title").value("Termin B"))
                .andExpect(jsonPath("$.calendar.events[0].allDay").value(true))
                .andExpect(jsonPath("$.calendar.events[1].id").value("u1"))
                .andExpect(jsonPath("$.calendar.events[1].end").value(todayAt(10).toString()));
    }
}

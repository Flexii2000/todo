package com.fherrmann.todo.controller;

import com.fherrmann.todo.push.PushNotifier;
import com.jayway.jsonpath.JsonPath;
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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** „Heute" ueber HTTP, so wie Weboberflaeche und Postausgang der App es schicken. */
@SpringBootTest
@TestPropertySource(properties = {
        "todo.data-file=build/tmp/today-api-test/todo.json",
        "todo.push.devices-file=build/tmp/today-api-test/devices.json",
        "todo.security.token=testtoken"})
class TodoTodayApiTest {

    private static final Path DATA = Path.of("build/tmp/today-api-test/todo.json");
    private static final Cookie COOKIE = new Cookie("fh_private", "testtoken");
    private static final String RASEN = "0b7c3a52-4e0f-4c8e-9f1d-2a6b5c4d3e21";
    private static final String MUELL = "6f2d9b80-1c3a-4b7e-8d5f-3e9a0c1b2d44";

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

    private void create(String json) throws Exception {
        mockMvc.perform(post("/api/todos").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
    }

    @Test
    void holenOrdnenRausnehmen() throws Exception {
        String board = mockMvc.perform(get("/api/board").cookie(COOKIE))
                .andExpect(jsonPath("$.today.openCount").value(0))
                .andExpect(jsonPath("$.today.items", hasSize(0)))
                .andReturn().getResponse().getContentAsString();
        String privat = JsonPath.read(board, "$.areas[0].id");

        create("{\"areaId\":\"" + privat + "\",\"title\":\"Rasen mähen\",\"id\":\"" + RASEN + "\"}");
        // Ohne Bereich: so legt die Weboberflaeche in „Heute" an, die App mit eigener Kennung.
        create("{\"title\":\"Müll\",\"today\":true,\"id\":\"" + MUELL + "\"}");
        mockMvc.perform(post("/api/todos/" + RASEN + "/today").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.areas[0].todos[0].today").value(true))
                .andExpect(jsonPath("$.today.items[0].areaId").doesNotExist())
                .andExpect(jsonPath("$.today.items[0].todo.id").value(MUELL))
                .andExpect(jsonPath("$.today.items[1].areaName").value("Privat"))
                .andExpect(jsonPath("$.today.items[1].parentTitle").isEmpty());

        mockMvc.perform(put("/api/today").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + RASEN + "\",\"" + MUELL + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.items[0].todo.id").value(RASEN));

        mockMvc.perform(delete("/api/todos/" + MUELL + "/today").cookie(COOKIE))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/todos/" + RASEN + "/today").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.areas[0].todos[0].today").value(false))
                .andExpect(jsonPath("$.today.items", hasSize(1)));
    }

    @Test
    void ohneBereichUndOhneTodayBleibtEinFehler() throws Exception {
        mockMvc.perform(post("/api/todos").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Irgendwo\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/todos/" + RASEN + "/today").cookie(COOKIE))
                .andExpect(status().isNotFound());
    }
}

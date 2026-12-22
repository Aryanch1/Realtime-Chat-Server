package com.aryanmouli.realtimechat.controller;

import com.aryanmouli.realtimechat.service.ChatRoomService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ChatRoomService rooms;

    @Test
    void healthReportsUp() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void createRoomThenListAndFetch() throws Exception {
        mvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Announcements\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("announcements"))
                .andExpect(jsonPath("$.memberCount").value(0));

        // Second create of the same room is a 200, not an error.
        mvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"announcements\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/rooms/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("announcements"));

        mvc.perform(get("/api/rooms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='announcements')]").exists());
    }

    @Test
    void createRoomRejectsBlankName() throws Exception {
        mvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownRoomIs404() throws Exception {
        mvc.perform(get("/api/rooms/never-created-xyz")).andExpect(status().isNotFound());
        mvc.perform(get("/api/rooms/never-created-xyz/history")).andExpect(status().isNotFound());
    }

    @Test
    void historyReturnsRecentMessagesWithLimit() throws Exception {
        rooms.ensureRoom("history-room");
        rooms.addMessage("history-room", "Aryan", "first");
        rooms.addMessage("history-room", "Zoe", "second");
        rooms.addMessage("history-room", "Aryan", "third");

        mvc.perform(get("/api/rooms/history-room/history").param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].content").value("second"))
                .andExpect(jsonPath("$[1].content").value("third"))
                .andExpect(jsonPath("$[1].username").value("Aryan"));
    }

    @Test
    void invalidRoomNameIs400() throws Exception {
        mvc.perform(get("/api/rooms/bad%2Fslash")).andExpect(status().isBadRequest());
    }
}

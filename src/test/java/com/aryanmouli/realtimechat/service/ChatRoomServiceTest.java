package com.aryanmouli.realtimechat.service;

import com.aryanmouli.realtimechat.model.ChatMessage;
import com.aryanmouli.realtimechat.model.RoomInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatRoomServiceTest {

    @Test
    void joinCreatesRoomAndTracksPresenceSorted() {
        ChatRoomService service = new ChatRoomService(100);
        assertEquals(List.of("Zoe"), service.join("general", "s1", "Zoe"));
        assertEquals(List.of("Aryan", "Zoe"), service.join("general", "s2", "Aryan"));
        assertTrue(service.roomExists("general"));
        assertTrue(service.isMember("general", "s1"));
        assertEquals(List.of("Aryan", "Zoe"), service.presence("general"));
    }

    @Test
    void leaveRemovesOnlyThatSession() {
        ChatRoomService service = new ChatRoomService(100);
        service.join("general", "s1", "Aryan");
        service.join("general", "s2", "Zoe");
        assertEquals(Optional.of("Aryan"), service.leave("general", "s1"));
        assertEquals(List.of("Zoe"), service.presence("general"));
        assertEquals(Optional.empty(), service.leave("general", "s1"));
        assertEquals(Optional.empty(), service.leave("missing", "s9"));
    }

    @Test
    void rejoinWithSameSessionUpdatesName() {
        ChatRoomService service = new ChatRoomService(100);
        service.join("general", "s1", "Old Name");
        service.join("general", "s1", "New Name");
        assertEquals(List.of("New Name"), service.presence("general"));
    }

    @Test
    void historyIsCappedAndDropsOldestFirst() {
        ChatRoomService service = new ChatRoomService(3);
        for (int i = 1; i <= 5; i++) {
            service.addMessage("general", "Aryan", "msg " + i);
        }
        List<ChatMessage> history = service.history("general", 0);
        assertEquals(3, history.size());
        assertEquals(List.of("msg 3", "msg 4", "msg 5"),
                history.stream().map(ChatMessage::content).toList());
    }

    @Test
    void historyLimitReturnsMostRecentOldestFirst() {
        ChatRoomService service = new ChatRoomService(100);
        for (int i = 1; i <= 5; i++) {
            service.addMessage("general", "Aryan", "msg " + i);
        }
        assertEquals(List.of("msg 4", "msg 5"),
                service.history("general", 2).stream().map(ChatMessage::content).toList());
        assertEquals(5, service.history("general", 500).size());
        assertTrue(service.history("missing", 10).isEmpty());
    }

    @Test
    void messagesCarryRoomUserAndTimestamp() {
        ChatRoomService service = new ChatRoomService(100);
        ChatMessage message = service.addMessage("dev", "Aryan", "hello");
        assertEquals("dev", message.room());
        assertEquals("Aryan", message.username());
        assertEquals("hello", message.content());
        assertFalse(message.id().isBlank());
        assertTrue(message.timestamp() != null);
    }

    @Test
    void roomsAreIsolatedFromEachOther() {
        ChatRoomService service = new ChatRoomService(100);
        service.join("general", "s1", "Aryan");
        service.join("dev", "s2", "Zoe");
        service.addMessage("dev", "Zoe", "only in dev");
        assertTrue(service.history("general", 0).isEmpty());
        assertEquals(1, service.history("dev", 0).size());
        assertEquals(List.of("Aryan"), service.presence("general"));
    }

    @Test
    void listRoomsSortedWithCounts() {
        ChatRoomService service = new ChatRoomService(100);
        service.ensureRoom("zeta");
        service.join("alpha", "s1", "Aryan");
        service.addMessage("alpha", "Aryan", "hi");
        List<RoomInfo> rooms = service.listRooms();
        assertEquals(List.of("alpha", "zeta"), rooms.stream().map(RoomInfo::name).toList());
        assertEquals(1, rooms.get(0).memberCount());
        assertEquals(1, rooms.get(0).historySize());
        assertEquals(0, rooms.get(1).memberCount());
        assertTrue(service.roomInfo("missing").isEmpty());
    }

    @Test
    void invalidHistoryCapRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ChatRoomService(0));
    }
}

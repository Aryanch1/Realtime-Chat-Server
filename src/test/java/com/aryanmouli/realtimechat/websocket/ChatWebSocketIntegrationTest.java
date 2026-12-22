package com.aryanmouli.realtimechat.websocket;

import com.aryanmouli.realtimechat.service.ChatRoomService;
import com.aryanmouli.realtimechat.service.RateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Integration tests for the full protocol: the real handler, room service
 * and rate limiter wired together, driven through in-memory sessions that
 * capture every frame the server sends. The rate limit is 5 messages per
 * window here so flooding can be exercised quickly.
 */
class ChatWebSocketIntegrationTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private ChatWebSocketHandler handler;
    private int sessionSeq;

    @BeforeEach
    void setUp() {
        handler = new ChatWebSocketHandler(
                new ChatRoomService(100), new RateLimiter(5, 10), mapper);
    }

    /** A fake client: captures server frames, sends client frames. */
    private final class Client {
        final WebSocketSession session = mock(WebSocketSession.class);
        final List<JsonNode> frames = new ArrayList<>();
        boolean open = true;

        Client() throws Exception {
            String id = "session-" + (++sessionSeq);
            Map<String, Object> attributes = new HashMap<>();
            when(session.getId()).thenReturn(id);
            when(session.getAttributes()).thenReturn(attributes);
            when(session.isOpen()).thenAnswer(inv -> open);
            doAnswer(inv -> {
                WebSocketMessage<?> message = inv.getArgument(0);
                frames.add(mapper.readTree(message.getPayload().toString()));
                return null;
            }).when(session).sendMessage(any());
            handler.afterConnectionEstablished(session);
        }

        void send(String json) throws Exception {
            handler.handleTextMessage(session, new TextMessage(json));
        }

        void close() throws Exception {
            open = false;
            handler.afterConnectionClosed(session, CloseStatus.NORMAL);
        }

        JsonNode await(Predicate<JsonNode> match, String description) {
            return frames.stream().filter(match).findFirst()
                    .orElseGet(() -> fail("missing frame: " + description + "; received: " + frames));
        }

        long count(Predicate<JsonNode> match) {
            return frames.stream().filter(match).count();
        }
    }

    private static Predicate<JsonNode> type(String type) {
        return frame -> type.equals(frame.path("type").asText());
    }

    @Test
    void twoClientsExchangeMessagesTypingAndPresence() throws Exception {
        Client aryan = new Client();
        Client zoe = new Client();

        aryan.send("{\"type\":\"join\",\"room\":\"general\",\"username\":\"Aryan\"}");
        JsonNode welcome = aryan.await(type("welcome"), "aryan welcome");
        assertEquals("general", welcome.path("room").asText());
        assertEquals("Aryan", welcome.path("presence").get(0).asText());
        assertEquals(0, welcome.path("history").size());

        zoe.send("{\"type\":\"join\",\"room\":\"general\",\"username\":\"Zoe\"}");
        JsonNode zoeWelcome = zoe.await(type("welcome"), "zoe welcome");
        assertEquals(2, zoeWelcome.path("presence").size());

        aryan.await(f -> type("system").test(f)
                && f.path("content").asText().contains("Zoe joined"), "join notice");
        aryan.await(f -> type("presence").test(f)
                && f.path("presence").size() == 2, "presence of two");

        aryan.send("{\"type\":\"typing\",\"typing\":true}");
        JsonNode typing = zoe.await(type("typing"), "typing frame");
        assertEquals("Aryan", typing.path("username").asText());
        assertTrue(typing.path("typing").asBoolean());
        // Typing is not echoed back to the sender.
        assertEquals(0, aryan.count(type("typing")));

        aryan.send("{\"type\":\"message\",\"content\":\"hello room\"}");
        JsonNode received = zoe.await(f -> type("message").test(f)
                && "hello room".equals(f.path("content").asText()), "broadcast message");
        assertEquals("Aryan", received.path("username").asText());
        assertTrue(received.hasNonNull("id"));
        assertTrue(received.hasNonNull("timestamp"));
        aryan.await(f -> type("message").test(f)
                && "hello room".equals(f.path("content").asText()), "sender echo");

        zoe.send("{\"type\":\"leave\"}");
        zoe.await(type("left"), "leave acknowledgement");
        aryan.await(f -> type("system").test(f)
                && f.path("content").asText().contains("Zoe left"), "leave notice");
        aryan.await(f -> type("presence").test(f)
                && f.path("presence").size() == 1, "presence back to one");
    }

    @Test
    void disconnectAlsoRemovesPresence() throws Exception {
        Client aryan = new Client();
        Client zoe = new Client();
        aryan.send("{\"type\":\"join\",\"room\":\"general\",\"username\":\"Aryan\"}");
        zoe.send("{\"type\":\"join\",\"room\":\"general\",\"username\":\"Zoe\"}");
        zoe.close();
        aryan.await(f -> type("system").test(f)
                && f.path("content").asText().contains("Zoe left"), "disconnect notice");
        JsonNode lastPresence = aryan.frames.stream()
                .filter(type("presence")).reduce((a, b) -> b).orElseThrow();
        assertEquals(1, lastPresence.path("presence").size());
    }

    @Test
    void lateJoinerReceivesHistory() throws Exception {
        Client first = new Client();
        Client late = new Client();
        first.send("{\"type\":\"join\",\"room\":\"history-ws\",\"username\":\"Aryan\"}");
        first.send("{\"type\":\"message\",\"content\":\"before you arrived\"}");

        late.send("{\"type\":\"join\",\"room\":\"history-ws\",\"username\":\"Late\"}");
        JsonNode welcome = late.await(type("welcome"), "late welcome");
        assertEquals(1, welcome.path("history").size());
        assertEquals("before you arrived", welcome.path("history").get(0).path("content").asText());
        assertEquals("Aryan", welcome.path("history").get(0).path("username").asText());
    }

    @Test
    void roomsDoNotLeakMessages() throws Exception {
        Client a = new Client();
        Client b = new Client();
        a.send("{\"type\":\"join\",\"room\":\"room-a\",\"username\":\"Aryan\"}");
        b.send("{\"type\":\"join\",\"room\":\"room-b\",\"username\":\"Zoe\"}");
        a.send("{\"type\":\"message\",\"content\":\"only for room a\"}");
        a.await(type("message"), "a echo");
        assertEquals(0, b.count(type("message")));
        assertEquals(0, b.count(type("system")));
    }

    @Test
    void joiningSecondRoomLeavesFirst() throws Exception {
        Client mover = new Client();
        Client stayer = new Client();
        stayer.send("{\"type\":\"join\",\"room\":\"first\",\"username\":\"Stayer\"}");
        mover.send("{\"type\":\"join\",\"room\":\"first\",\"username\":\"Mover\"}");
        mover.send("{\"type\":\"join\",\"room\":\"second\",\"username\":\"Mover\"}");
        stayer.await(f -> type("system").test(f)
                && f.path("content").asText().contains("Mover left"), "left first room");
        JsonNode welcome = mover.frames.stream()
                .filter(type("welcome")).reduce((x, y) -> y).orElseThrow();
        assertEquals("second", welcome.path("room").asText());
    }

    @Test
    void validationAndProtocolErrorsAreReported() throws Exception {
        Client client = new Client();

        client.send("{\"type\":\"message\",\"content\":\"too soon\"}");
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("join a room"), "join-first error");

        client.send("{\"type\":\"join\",\"room\":\"general\",\"username\":\"x\"}");
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("username"), "username error");

        client.send("{\"type\":\"bogus\"}");
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("unknown frame type"), "unknown type error");

        client.send("not json at all");
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("valid JSON"), "json error");

        client.send("{\"type\":\"join\",\"room\":\"errors\",\"username\":\"Aryan\"}");
        client.await(type("welcome"), "welcome");
        client.send("{\"type\":\"message\",\"content\":\"   \"}");
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("blank"), "blank message error");

        client.send("{\"type\":\"ping\"}");
        client.await(type("pong"), "pong");
    }

    @Test
    void rateLimitBlocksFloodingSession() throws Exception {
        Client client = new Client();
        client.send("{\"type\":\"join\",\"room\":\"flood\",\"username\":\"Flooder\"}");
        for (int i = 0; i < 8; i++) {
            client.send("{\"type\":\"message\",\"content\":\"spam " + i + "\"}");
        }
        client.await(f -> type("error").test(f)
                && f.path("error").asText().contains("rate limit"), "rate limit error");
        // Exactly the configured 5 messages were accepted and echoed.
        assertEquals(5, client.count(type("message")));
        assertEquals(3, client.count(f -> type("error").test(f)
                && f.path("error").asText().contains("rate limit")));
    }
}

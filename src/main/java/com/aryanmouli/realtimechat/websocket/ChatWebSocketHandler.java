package com.aryanmouli.realtimechat.websocket;

import com.aryanmouli.realtimechat.model.ChatMessage;
import com.aryanmouli.realtimechat.service.ChatRoomService;
import com.aryanmouli.realtimechat.service.ChatValidator;
import com.aryanmouli.realtimechat.service.RateLimiter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plain-JSON WebSocket protocol handler for {@code /ws/chat}.
 *
 * <p>Client to server frames (JSON, one per text message):
 * <ul>
 *   <li>{@code {"type":"join","room":"general","username":"Aryan"}}</li>
 *   <li>{@code {"type":"message","content":"hello"}}</li>
 *   <li>{@code {"type":"typing","typing":true}}</li>
 *   <li>{@code {"type":"leave"}}</li>
 *   <li>{@code {"type":"ping"}}</li>
 * </ul>
 *
 * <p>Server to client frames: {@code welcome} (with history and presence),
 * {@code message}, {@code presence}, {@code typing}, {@code system}
 * (join/leave notices), {@code error} and {@code pong}. See the README for
 * the full protocol reference.
 *
 * <p>A session belongs to at most one room at a time; joining a second room
 * first leaves the previous one. Chat messages are validated and rate
 * limited per session before they are stored or broadcast.
 */
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final String ATTR_ROOM = "room";
    private static final String ATTR_USERNAME = "username";
    private static final int HISTORY_ON_JOIN = 50;

    private final ChatRoomService rooms;
    private final RateLimiter rateLimiter;
    private final ObjectMapper mapper;

    /** sessionId -> live session, for broadcasts. */
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    /** sessionId -> room, mirror of the session attribute for fast lookup. */
    private final Map<String, String> sessionRoom = new ConcurrentHashMap<>();

    public ChatWebSocketHandler(ChatRoomService rooms, RateLimiter rateLimiter, ObjectMapper mapper) {
        this.rooms = rooms;
        this.rateLimiter = rateLimiter;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        JsonNode frame;
        try {
            frame = mapper.readTree(message.getPayload());
        } catch (JsonProcessingException e) {
            sendError(session, "frame must be valid JSON");
            return;
        }
        String type = frame.path("type").asText("");
        try {
            switch (type) {
                case "join" -> handleJoin(session, frame);
                case "message" -> handleMessage(session, frame);
                case "typing" -> handleTyping(session, frame);
                case "leave" -> leaveCurrentRoom(session, true);
                case "ping" -> send(session, node("pong"));
                default -> sendError(session, "unknown frame type: " + (type.isBlank() ? "(missing)" : type));
            }
        } catch (IllegalArgumentException e) {
            sendError(session, e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        leaveCurrentRoom(session, false);
        sessions.remove(session.getId());
        rateLimiter.remove(session.getId());
    }

    // ---------------------------------------------------------------- join

    private void handleJoin(WebSocketSession session, JsonNode frame) {
        String room = ChatValidator.validateRoom(text(frame, "room"));
        String username = ChatValidator.validateUsername(text(frame, "username"));

        leaveCurrentRoom(session, false);
        session.getAttributes().put(ATTR_ROOM, room);
        session.getAttributes().put(ATTR_USERNAME, username);
        sessionRoom.put(session.getId(), room);
        List<String> presence = rooms.join(room, session.getId(), username);

        ObjectNode welcome = node("welcome");
        welcome.put("room", room);
        welcome.put("username", username);
        welcome.set("presence", stringArray(presence));
        ArrayNode history = welcome.putArray("history");
        for (ChatMessage past : rooms.history(room, HISTORY_ON_JOIN)) {
            history.add(messageNode(past));
        }
        send(session, welcome);

        ObjectNode system = node("system");
        system.put("room", room);
        system.put("content", username + " joined the room");
        broadcast(room, system, session.getId());
        broadcastPresence(room);
    }

    // ------------------------------------------------------------- message

    private void handleMessage(WebSocketSession session, JsonNode frame) {
        String room = currentRoom(session);
        String username = (String) session.getAttributes().get(ATTR_USERNAME);
        if (room == null || username == null) {
            sendError(session, "join a room before sending messages");
            return;
        }
        String content = ChatValidator.validateMessage(text(frame, "content"));
        if (!rateLimiter.tryAcquire(session.getId())) {
            sendError(session, "rate limit exceeded: at most " + rateLimiter.maxMessages()
                    + " messages per " + rateLimiter.window().toSeconds() + " seconds");
            return;
        }
        ChatMessage stored = rooms.addMessage(room, username, content);
        ObjectNode out = node("message");
        out.setAll(messageNode(stored));
        broadcast(room, out, null);
    }

    // -------------------------------------------------------------- typing

    private void handleTyping(WebSocketSession session, JsonNode frame) {
        String room = currentRoom(session);
        String username = (String) session.getAttributes().get(ATTR_USERNAME);
        if (room == null || username == null) {
            sendError(session, "join a room before sending typing indicators");
            return;
        }
        ObjectNode out = node("typing");
        out.put("room", room);
        out.put("username", username);
        out.put("typing", frame.path("typing").asBoolean(false));
        broadcast(room, out, session.getId());
    }

    // --------------------------------------------------------------- leave

    private void leaveCurrentRoom(WebSocketSession session, boolean acknowledge) {
        String room = sessionRoom.remove(session.getId());
        Object username = session.getAttributes().remove(ATTR_USERNAME);
        session.getAttributes().remove(ATTR_ROOM);
        if (room == null) {
            if (acknowledge) {
                sendError(session, "not in a room");
            }
            return;
        }
        rooms.leave(room, session.getId()).ifPresent(left -> {
            ObjectNode system = node("system");
            system.put("room", room);
            system.put("content", left + " left the room");
            broadcast(room, system, session.getId());
            broadcastPresence(room);
        });
        if (acknowledge && username != null) {
            ObjectNode left = node("left");
            left.put("room", room);
            send(session, left);
        }
    }

    // -------------------------------------------------------------- helpers

    private String currentRoom(WebSocketSession session) {
        return sessionRoom.get(session.getId());
    }

    private void broadcastPresence(String room) {
        ObjectNode out = node("presence");
        out.put("room", room);
        out.set("presence", stringArray(rooms.presence(room)));
        broadcast(room, out, null);
    }

    /** Sends a frame to every session in the room except {@code excludeSessionId}. */
    private void broadcast(String room, ObjectNode frame, String excludeSessionId) {
        String payload;
        try {
            payload = mapper.writeValueAsString(frame);
        } catch (JsonProcessingException e) {
            return;
        }
        for (WebSocketSession peer : sessions.values()) {
            if (peer.getId().equals(excludeSessionId) || !peer.isOpen()) {
                continue;
            }
            if (room.equals(sessionRoom.get(peer.getId()))) {
                sendQuietly(peer, payload);
            }
        }
    }

    private ObjectNode messageNode(ChatMessage message) {
        ObjectNode node = mapper.createObjectNode();
        node.put("id", message.id());
        node.put("room", message.room());
        node.put("username", message.username());
        node.put("content", message.content());
        node.put("timestamp", message.timestamp().toString());
        return node;
    }

    private ObjectNode node(String type) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", type);
        return node;
    }

    private ArrayNode stringArray(List<String> values) {
        ArrayNode array = mapper.createArrayNode();
        values.forEach(array::add);
        return array;
    }

    private static String text(JsonNode frame, String field) {
        JsonNode value = frame.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private void sendError(WebSocketSession session, String error) {
        ObjectNode out = node("error");
        out.put("error", error);
        send(session, out);
    }

    private void send(WebSocketSession session, ObjectNode frame) {
        try {
            sendQuietly(session, mapper.writeValueAsString(frame));
        } catch (JsonProcessingException ignored) {
            // Frames are built by this class, so serialization cannot fail in practice.
        }
    }

    private void sendQuietly(WebSocketSession session, String payload) {
        try {
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(payload));
                }
            }
        } catch (IOException ignored) {
            // Peer vanished mid-send; its close callback cleans up presence.
        }
    }
}

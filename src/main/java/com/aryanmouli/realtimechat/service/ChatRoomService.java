package com.aryanmouli.realtimechat.service;

import com.aryanmouli.realtimechat.model.ChatMessage;
import com.aryanmouli.realtimechat.model.RoomInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory room registry: presence (which sessions are in which room) and
 * per-room message history capped at a fixed size.
 *
 * <p>Rooms are created on first join (or via the REST API) and kept for the
 * life of the process so history survives everyone leaving. All per-room
 * state is guarded by synchronizing on the room object, which keeps join,
 * leave, append and snapshot operations atomic relative to each other.
 */
@Service
public class ChatRoomService {

    private final int historyCap;
    private final Map<String, RoomState> rooms = new ConcurrentHashMap<>();

    public ChatRoomService(@Value("${chat.history-cap:100}") int historyCap) {
        if (historyCap < 1) {
            throw new IllegalArgumentException("chat.history-cap must be at least 1");
        }
        this.historyCap = historyCap;
    }

    private static final class RoomState {
        /** sessionId -> username */
        final Map<String, String> members = new ConcurrentHashMap<>();
        /** oldest first */
        final Deque<ChatMessage> history = new ArrayDeque<>();
    }

    /** Creates the room if it does not exist yet and returns its info. */
    public RoomInfo ensureRoom(String room) {
        return info(room, state(room));
    }

    public boolean roomExists(String room) {
        return rooms.containsKey(room);
    }

    /**
     * Adds a session to a room (creating the room if needed).
     *
     * @return the sorted display names present after joining
     */
    public List<String> join(String room, String sessionId, String username) {
        RoomState state = state(room);
        synchronized (state) {
            state.members.put(sessionId, username);
            return sortedMembers(state);
        }
    }

    /**
     * Removes a session from a room.
     *
     * @return the username that left, or empty if the session was not present
     */
    public Optional<String> leave(String room, String sessionId) {
        RoomState state = rooms.get(room);
        if (state == null) {
            return Optional.empty();
        }
        synchronized (state) {
            return Optional.ofNullable(state.members.remove(sessionId));
        }
    }

    public boolean isMember(String room, String sessionId) {
        RoomState state = rooms.get(room);
        return state != null && state.members.containsKey(sessionId);
    }

    /** Sorted display names currently present in the room. */
    public List<String> presence(String room) {
        RoomState state = rooms.get(room);
        if (state == null) {
            return List.of();
        }
        synchronized (state) {
            return sortedMembers(state);
        }
    }

    /**
     * Appends a message to the room history, dropping the oldest messages
     * once the cap is exceeded.
     *
     * @return the stored message
     */
    public ChatMessage addMessage(String room, String username, String content) {
        RoomState state = state(room);
        ChatMessage message = new ChatMessage(
                UUID.randomUUID().toString(), room, username, content, Instant.now());
        synchronized (state) {
            state.history.addLast(message);
            while (state.history.size() > historyCap) {
                state.history.removeFirst();
            }
        }
        return message;
    }

    /**
     * The most recent {@code limit} messages in the room, oldest first.
     * A non-positive limit returns the full kept history.
     */
    public List<ChatMessage> history(String room, int limit) {
        RoomState state = rooms.get(room);
        if (state == null) {
            return List.of();
        }
        synchronized (state) {
            List<ChatMessage> all = new ArrayList<>(state.history);
            if (limit > 0 && all.size() > limit) {
                return List.copyOf(all.subList(all.size() - limit, all.size()));
            }
            return List.copyOf(all);
        }
    }

    public Optional<RoomInfo> roomInfo(String room) {
        RoomState state = rooms.get(room);
        return state == null ? Optional.empty() : Optional.of(info(room, state));
    }

    /** All known rooms, sorted by name. */
    public List<RoomInfo> listRooms() {
        return rooms.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> info(e.getKey(), e.getValue()))
                .toList();
    }

    public int historyCap() {
        return historyCap;
    }

    private RoomState state(String room) {
        return rooms.computeIfAbsent(room, r -> new RoomState());
    }

    private RoomInfo info(String room, RoomState state) {
        synchronized (state) {
            return new RoomInfo(room, state.members.size(), sortedMembers(state), state.history.size());
        }
    }

    private static List<String> sortedMembers(RoomState state) {
        return state.members.values().stream().sorted().toList();
    }
}

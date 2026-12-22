package com.aryanmouli.realtimechat.controller;

import com.aryanmouli.realtimechat.model.ChatMessage;
import com.aryanmouli.realtimechat.model.RoomInfo;
import com.aryanmouli.realtimechat.service.ChatRoomService;
import com.aryanmouli.realtimechat.service.ChatValidator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * REST surface alongside the WebSocket endpoint: health, room listing and
 * creation, presence, and capped history reads.
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatRoomService rooms;

    public ChatController(ChatRoomService rooms) {
        this.rooms = rooms;
    }

    public record CreateRoomRequest(
            @NotBlank @Size(max = ChatValidator.MAX_ROOM_LENGTH) String name) {
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "rooms", rooms.listRooms().size(),
                "timestamp", Instant.now().toString());
    }

    @GetMapping("/rooms")
    public List<RoomInfo> listRooms() {
        return rooms.listRooms();
    }

    /** Creates a room ahead of anyone joining. 201 if new, 200 if it existed. */
    @PostMapping("/rooms")
    public ResponseEntity<RoomInfo> createRoom(@Valid @RequestBody CreateRoomRequest request) {
        String room = ChatValidator.validateRoom(request.name());
        boolean existed = rooms.roomExists(room);
        RoomInfo info = rooms.ensureRoom(room);
        return ResponseEntity.status(existed ? HttpStatus.OK : HttpStatus.CREATED).body(info);
    }

    @GetMapping("/rooms/{room}")
    public ResponseEntity<RoomInfo> room(@PathVariable String room) {
        return rooms.roomInfo(ChatValidator.validateRoom(room))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Most recent messages in the room, oldest first. Default limit 50, max 500. */
    @GetMapping("/rooms/{room}/history")
    public ResponseEntity<List<ChatMessage>> history(
            @PathVariable String room,
            @RequestParam(defaultValue = "50") int limit) {
        String normalized = ChatValidator.validateRoom(room);
        if (!rooms.roomExists(normalized)) {
            return ResponseEntity.notFound().build();
        }
        int bounded = Math.max(1, Math.min(limit, 500));
        return ResponseEntity.ok(rooms.history(normalized, bounded));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badInput(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}

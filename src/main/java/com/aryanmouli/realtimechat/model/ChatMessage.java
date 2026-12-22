package com.aryanmouli.realtimechat.model;

import java.time.Instant;

/**
 * One message stored in a room's history.
 *
 * @param id        unique id (UUID string)
 * @param room      room name the message belongs to
 * @param username  display name of the sender
 * @param content   message text (already validated and trimmed)
 * @param timestamp when the server accepted the message
 */
public record ChatMessage(String id, String room, String username, String content, Instant timestamp) {
}

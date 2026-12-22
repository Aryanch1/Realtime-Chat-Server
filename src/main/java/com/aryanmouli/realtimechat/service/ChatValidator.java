package com.aryanmouli.realtimechat.service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Input validation and normalization for everything a client can send.
 * Every method returns the normalized value or throws
 * {@link IllegalArgumentException} with a client-safe message.
 */
public final class ChatValidator {

    public static final int MAX_USERNAME_LENGTH = 24;
    public static final int MAX_ROOM_LENGTH = 32;
    public static final int MAX_MESSAGE_LENGTH = 1000;

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9 _-]{2," + MAX_USERNAME_LENGTH + "}");
    private static final Pattern ROOM = Pattern.compile("[a-z0-9][a-z0-9-]{0," + (MAX_ROOM_LENGTH - 1) + "}");

    private ChatValidator() {
    }

    /** Trims and validates a display name: 2-24 letters, digits, spaces, _ or -. */
    public static String validateUsername(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("username is required");
        }
        String username = raw.trim();
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException(
                    "username must be 2-" + MAX_USERNAME_LENGTH + " characters of letters, digits, spaces, _ or -");
        }
        return username;
    }

    /** Normalizes a room name to a lowercase slug: letters, digits and -. */
    public static String validateRoom(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("room is required");
        }
        String room = raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
        if (!ROOM.matcher(room).matches()) {
            throw new IllegalArgumentException(
                    "room must be 1-" + MAX_ROOM_LENGTH + " characters of lowercase letters, digits or -");
        }
        return room;
    }

    /** Trims and validates message text: 1-1000 characters, no control characters. */
    public static String validateMessage(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("message content is required");
        }
        String content = raw.trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("message content must not be blank");
        }
        if (content.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException(
                    "message content must be at most " + MAX_MESSAGE_LENGTH + " characters");
        }
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (Character.isISOControl(c) && c != '\n' && c != '\t') {
                throw new IllegalArgumentException("message content contains control characters");
            }
        }
        return content;
    }
}

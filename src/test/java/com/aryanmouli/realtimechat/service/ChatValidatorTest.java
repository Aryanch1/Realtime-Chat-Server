package com.aryanmouli.realtimechat.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChatValidatorTest {

    @Test
    void usernameTrimmedAndAccepted() {
        assertEquals("Aryan M", ChatValidator.validateUsername("  Aryan M  "));
        assertEquals("dev_01-x", ChatValidator.validateUsername("dev_01-x"));
    }

    @Test
    void usernameRejectedWhenTooShortLongOrIllegal() {
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateUsername(null));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateUsername("a"));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateUsername("x".repeat(25)));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateUsername("bad<script>"));
    }

    @Test
    void roomNormalizedToSlug() {
        assertEquals("general", ChatValidator.validateRoom(" General "));
        assertEquals("dev-team-1", ChatValidator.validateRoom("Dev Team 1"));
    }

    @Test
    void roomRejectedWhenIllegal() {
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateRoom(null));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateRoom("   "));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateRoom("-leading"));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateRoom("bad/slash"));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateRoom("x".repeat(33)));
    }

    @Test
    void messageTrimmedAndAccepted() {
        assertEquals("hello world", ChatValidator.validateMessage("  hello world  "));
        assertEquals("line one\nline two", ChatValidator.validateMessage("line one\nline two"));
    }

    @Test
    void messageRejectedWhenBlankTooLongOrControlChars() {
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateMessage(null));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateMessage("   "));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateMessage("x".repeat(1001)));
        assertThrows(IllegalArgumentException.class, () -> ChatValidator.validateMessage("bad\u0007bell"));
    }
}

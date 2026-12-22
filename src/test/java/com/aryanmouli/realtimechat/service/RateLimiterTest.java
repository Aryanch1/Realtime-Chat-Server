package com.aryanmouli.realtimechat.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-22T09:30:00Z");

    @Test
    void allowsUpToLimitThenBlocks() {
        RateLimiter limiter = new RateLimiter(3, 10);
        assertTrue(limiter.tryAcquire("s1", T0));
        assertTrue(limiter.tryAcquire("s1", T0.plusSeconds(1)));
        assertTrue(limiter.tryAcquire("s1", T0.plusSeconds(2)));
        assertFalse(limiter.tryAcquire("s1", T0.plusSeconds(3)));
    }

    @Test
    void windowSlidesAndAllowsAgain() {
        RateLimiter limiter = new RateLimiter(2, 10);
        assertTrue(limiter.tryAcquire("s1", T0));
        assertTrue(limiter.tryAcquire("s1", T0.plusSeconds(5)));
        assertFalse(limiter.tryAcquire("s1", T0.plusSeconds(9)));
        // First hit has aged out of the 10 second window.
        assertTrue(limiter.tryAcquire("s1", T0.plusSeconds(11)));
    }

    @Test
    void limitsArePerKey() {
        RateLimiter limiter = new RateLimiter(1, 10);
        assertTrue(limiter.tryAcquire("s1", T0));
        assertFalse(limiter.tryAcquire("s1", T0));
        assertTrue(limiter.tryAcquire("s2", T0));
    }

    @Test
    void removeResetsKey() {
        RateLimiter limiter = new RateLimiter(1, 10);
        assertTrue(limiter.tryAcquire("s1", T0));
        limiter.remove("s1");
        assertTrue(limiter.tryAcquire("s1", T0));
    }

    @Test
    void invalidConfigRejected() {
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(5, 0));
    }
}

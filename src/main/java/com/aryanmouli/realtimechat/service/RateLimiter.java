package com.aryanmouli.realtimechat.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limiter keyed by session id. Each key may perform at
 * most {@code maxMessages} actions inside any {@code window} span; older
 * timestamps are pruned on every check so memory stays bounded per key.
 */
@Component
public class RateLimiter {

    private final int maxMessages;
    private final Duration window;
    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public RateLimiter(@Value("${chat.rate-limit.max-messages:20}") int maxMessages,
                       @Value("${chat.rate-limit.window-seconds:10}") long windowSeconds) {
        if (maxMessages < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("rate limit values must be positive");
        }
        this.maxMessages = maxMessages;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    /** Records an attempt now; returns true if it is within the limit. */
    public boolean tryAcquire(String key) {
        return tryAcquire(key, Instant.now());
    }

    /** Visible for testing with explicit timestamps. */
    boolean tryAcquire(String key, Instant now) {
        Deque<Instant> deque = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            Instant cutoff = now.minus(window);
            while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                deque.removeFirst();
            }
            if (deque.size() >= maxMessages) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }

    /** Drops all state for a key (call when a session disconnects). */
    public void remove(String key) {
        hits.remove(key);
    }

    public int maxMessages() {
        return maxMessages;
    }

    public Duration window() {
        return window;
    }
}

package com.aryanmouli.realtimechat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Realtime Chat Server entry point.
 *
 * <p>Serves a WebSocket chat endpoint at {@code /ws/chat}, REST endpoints
 * under {@code /api}, and a small static web client at {@code /}.
 */
@SpringBootApplication
public class RealtimeChatApplication {

    public static void main(String[] args) {
        SpringApplication.run(RealtimeChatApplication.class, args);
    }
}

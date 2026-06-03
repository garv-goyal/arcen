package com.arcen.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Configures Spring's STOMP-over-WebSocket messaging.
 *
 * WHY STOMP over raw WebSockets?
 * ───────────────────────────────
 * Raw WebSockets are just a byte stream — you have to invent your own
 * message framing, routing, and subscription model. STOMP is a simple
 * text protocol built on top of WebSockets that gives us:
 *   • Named destinations (/topic/vehicles, /app/control)
 *   • Pub/Sub: any number of clients subscribe to /topic/vehicles and
 *     automatically receive every broadcast the server sends there.
 *   • Easy integration with Spring's @MessageMapping and
 *     SimpMessagingTemplate for server → client pushes.
 *
 * ENDPOINTS:
 *   ws://localhost:8080/ws           – WebSocket handshake URL
 *   /topic/vehicles                  – server broadcasts vehicle frames here
 *   /topic/status                    – server broadcasts sim stats here
 *   /app/control                     – clients publish control commands here
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // In-memory STOMP broker: messages sent to /topic/... are fanned out
        // to all subscribers (i.e., every connected frontend client).
        config.enableSimpleBroker("/topic");

        // Prefix for messages routed to @MessageMapping methods in controllers.
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // The WebSocket handshake endpoint.
        // setAllowedOriginPatterns("*") permits the Next.js dev server
        // running on localhost:3000 to connect.
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*");
    }
}

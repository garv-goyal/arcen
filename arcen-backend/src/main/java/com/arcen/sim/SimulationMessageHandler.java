package com.arcen.sim;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.util.Map;

/**
 * Handles STOMP messages sent by the frontend to /app/control.
 *
 * The frontend connects via WebSocket (STOMP), subscribes to
 * /topic/vehicles to receive live vehicle frames, and publishes
 * control commands to /app/control to drive the simulation.
 *
 * SUPPORTED COMMANDS (sent as JSON from the client):
 * ──────────────────────────────────────────────────
 * {"type":"START"}
 * {"type":"PAUSE"}
 * {"type":"CLEAR"}
 * {"type":"SPAWN","count":50}
 * {"type":"SET_TARGET","count":200}
 */
@Controller
public class SimulationMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(SimulationMessageHandler.class);

    private final SimulationEngine engine;

    public SimulationMessageHandler(SimulationEngine engine) {
        this.engine = engine;
    }

    /**
     * Receives a control command from any connected WebSocket client.
     *
     * The payload is deserialised by Jackson as a {@code Map<String, Object>}
     * so we don't need a separate DTO class for each command type.
     */
    @MessageMapping("/control")
    public void handleControl(@Payload Map<String, Object> command) {
        String type = String.valueOf(command.getOrDefault("type", "")).toUpperCase();
        log.debug("WebSocket control command: {}", command);

        switch (type) {
            case "START"      -> engine.start();
            case "PAUSE"      -> engine.pause();
            case "CLEAR"      -> engine.clearAll();
            case "SPAWN"      -> {
                int count = ((Number) command.getOrDefault("count", 10)).intValue();
                int spawned = engine.spawnVehicles(count);
                log.info("Spawned {} vehicles via WebSocket command", spawned);
            }
            case "SET_TARGET" -> {
                int count = ((Number) command.getOrDefault("count", 0)).intValue();
                engine.setTargetCount(count);
                log.info("Target vehicle count set to {} via WebSocket", count);
            }
            default           -> log.warn("Unknown control command type: {}", type);
        }
    }
}

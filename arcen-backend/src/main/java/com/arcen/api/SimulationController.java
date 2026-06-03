package com.arcen.api;

import com.arcen.sim.SimulationEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * REST API for controlling the simulation engine.
 *
 * These endpoints are useful for:
 *  a) The frontend UI control panel (spawn rate slider, start/stop button).
 *  b) Direct curl testing to verify the engine is working before
 *     connecting a WebSocket client.
 *
 * ALL ENDPOINTS:
 * ──────────────────────────────────────────────────────────────────
 * GET  /api/simulation/status          – live sim stats
 * POST /api/simulation/start           – start (or resume) the sim
 * POST /api/simulation/pause           – pause the sim
 * POST /api/simulation/spawn?count=N   – immediately spawn N vehicles
 * POST /api/simulation/target?count=N  – set target vehicle count
 * DELETE /api/simulation/vehicles      – clear all active vehicles
 */
@RestController
@RequestMapping("/api/simulation")
@CrossOrigin(origins = "*")
public class SimulationController {

    private final SimulationEngine engine;

    public SimulationController(SimulationEngine engine) {
        this.engine = engine;
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("running",        engine.isRunning());
        body.put("activeVehicles", engine.activeVehicles());
        body.put("targetCount",    engine.targetVehicleCount());
        body.put("totalSpawned",   engine.totalSpawned());
        body.put("totalCompleted", engine.totalCompleted());
        return ResponseEntity.ok(body);
    }

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> start() {
        engine.start();
        return ok("Simulation started");
    }

    @PostMapping("/pause")
    public ResponseEntity<Map<String, Object>> pause() {
        engine.pause();
        return ok("Simulation paused");
    }

    @PostMapping("/spawn")
    public ResponseEntity<Map<String, Object>> spawn(
            @RequestParam(defaultValue = "10") int count) {
        if (count < 1 || count > 500) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "count must be between 1 and 500"));
        }
        int spawned = engine.spawnVehicles(count);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requested", count);
        body.put("spawned",   spawned);
        body.put("active",    engine.activeVehicles());
        return ResponseEntity.ok(body);
    }

    @PostMapping("/target")
    public ResponseEntity<Map<String, Object>> setTarget(
            @RequestParam int count) {
        if (count < 0 || count > 5000) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "count must be between 0 and 5000"));
        }
        engine.setTargetCount(count);
        return ok("Target set to " + count);
    }

    @DeleteMapping("/vehicles")
    public ResponseEntity<Map<String, Object>> clearVehicles() {
        engine.clearAll();
        return ok("All vehicles cleared");
    }

    // ── Helper ────────────────────────────────────────────────────────────

    private ResponseEntity<Map<String, Object>> ok(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message",       message);
        body.put("activeVehicles", engine.activeVehicles());
        body.put("running",        engine.isRunning());
        return ResponseEntity.ok(body);
    }
}

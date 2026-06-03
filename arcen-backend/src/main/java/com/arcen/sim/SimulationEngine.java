package com.arcen.sim;

import com.arcen.graph.GraphService;
import com.arcen.graph.RoadGraph;
import com.arcen.routing.AStarRouter;
import com.arcen.routing.PathResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Core simulation engine — the heart of Arcen.
 *
 * ─────────────────────────────────────────────────────────────────
 * WHAT THIS SERVICE DOES
 * ─────────────────────────────────────────────────────────────────
 * 1. Runs a 30 Hz (every 33 ms) scheduled tick loop via @Scheduled.
 * 2. Each tick:
 *    a. Advances every active vehicle along its A*-computed route.
 *    b. Removes vehicles that have reached their destination.
 *    c. Tops up the fleet to the target vehicle count by spawning
 *       new vehicles with randomly chosen source/destination nodes.
 *    d. Broadcasts the positions of all active vehicles over STOMP
 *       WebSockets to every subscribed frontend client.
 *
 * ─────────────────────────────────────────────────────────────────
 * THREAD SAFETY
 * ─────────────────────────────────────────────────────────────────
 * • vehicles  — ConcurrentHashMap: safe for the tick thread and any
 *               REST-thread calling spawnVehicles() or clearAll().
 * • nextId    — AtomicInteger: lock-free unique ID generation.
 * • running   — AtomicBoolean: start/stop toggle.
 * • targetCount — AtomicInteger: live-adjustable vehicle target.
 *
 * ─────────────────────────────────────────────────────────────────
 * VEHICLE SPAWNING
 * ─────────────────────────────────────────────────────────────────
 * Pick two random graph node indices. Route via A*. If a path is
 * found, create a Vehicle with a random speed between 8–14 m/s
 * (28–50 km/h), simulating mixed urban traffic. If no path is found
 * (e.g., disconnected component), skip silently — next tick tries again.
 *
 * ─────────────────────────────────────────────────────────────────
 * WEBSOCKET BROADCAST FORMAT
 * ─────────────────────────────────────────────────────────────────
 * Every tick sends one message to /topic/vehicles:
 * {
 *   "count": 150,
 *   "vehicles": [
 *     {"id":1, "lat":40.712, "lon":-74.012, "heading":45.2}, …
 *   ]
 * }
 */
@Service
public class SimulationEngine {

    private static final Logger log = LoggerFactory.getLogger(SimulationEngine.class);

    // Tick interval must match @Scheduled fixedRate below
    private static final double TICK_DELTA_S    = 0.033;  // 33ms ≈ 30fps
    private static final int    MAX_SPAWN_BATCH = 10;     // max spawns per tick

    private final GraphService           graphService;
    private final AStarRouter            router;
    private final SimpMessagingTemplate  messaging;

    // ── Simulation state ──────────────────────────────────────────────────
    private final Map<Integer, Vehicle> vehicles    = new ConcurrentHashMap<>();
    private final AtomicInteger         nextId      = new AtomicInteger(1);
    private final AtomicBoolean         running     = new AtomicBoolean(false);
    private final AtomicInteger         targetCount = new AtomicInteger(0);

    // Stats (updated each tick, read by REST status endpoint)
    private volatile int  lastBroadcastCount = 0;
    private volatile long totalSpawned       = 0;
    private volatile long totalCompleted     = 0;

    // Heatmap: live vehicle count per segment this tick, keyed by (fromNode << 32 | toNode).
    // Replaced each tick so the REST endpoint always sees current density, not history.
    private volatile Map<Long, Integer> latestTraffic = Map.of();

    public SimulationEngine(GraphService graphService,
                            AStarRouter router,
                            SimpMessagingTemplate messaging) {
        this.graphService = graphService;
        this.router       = router;
        this.messaging    = messaging;
    }

    // ── Main tick loop ────────────────────────────────────────────────────

    /**
     * Called by Spring's scheduler every 33 milliseconds (~30 fps).
     * Does nothing if the simulation is paused or the graph is not loaded.
     */
    @Scheduled(fixedRate = 33)
    public void tick() {
        if (!running.get() || !graphService.isReady()) return;

        RoadGraph graph = graphService.getGraph();

        // ── 1. Advance all vehicles ──────────────────────────────────────
        List<Integer> toRemove = new ArrayList<>();
        for (Vehicle v : vehicles.values()) {
            v.tick(TICK_DELTA_S, graph);
            if (v.completed) {
                toRemove.add(v.id);
                totalCompleted++;
            }
        }
        toRemove.forEach(vehicles::remove);

        // ── 2. Top up fleet ──────────────────────────────────────────────
        int deficit = targetCount.get() - vehicles.size();
        if (deficit > 0) {
            int batch = Math.min(deficit, MAX_SPAWN_BATCH);
            for (int i = 0; i < batch; i++) {
                spawnOne(graph);
            }
        }

        // ── 2b. Reroute any vehicle whose upcoming path crosses a blocked edge ──
        if (!graph.getBlockedEdges().isEmpty()) {
            for (Vehicle v : vehicles.values()) {
                if (!v.completed && hasBlockedSegmentAhead(v, graph)) {
                    rerouteVehicle(v, graph);
                }
            }
        }

        // ── 3. Build live heatmap snapshot for this tick ──────────────────
        Map<Long, Integer> snap = new java.util.HashMap<>();
        for (Vehicle v : vehicles.values()) {
            if (!v.completed && v.segmentIndex < v.route.size() - 1) {
                int  fromNode = v.route.get(v.segmentIndex);
                int  toNode   = v.route.get(v.segmentIndex + 1);
                long key      = ((long) fromNode << 32) | (toNode & 0xFFFFFFFFL);
                snap.merge(key, 1, Integer::sum);
            }
        }
        latestTraffic = Map.copyOf(snap);

        // ── 4. Collect snapshots and broadcast ───────────────────────────
        List<VehicleSnapshot> snapshots = new ArrayList<>(vehicles.size());
        for (Vehicle v : vehicles.values()) {
            snapshots.add(v.snapshot());
        }
        lastBroadcastCount = snapshots.size();

        // BroadcastPayload is serialised to JSON automatically by Jackson
        messaging.convertAndSend("/topic/vehicles",
                new BroadcastPayload(snapshots.size(), snapshots));
    }

    // ── Control API ───────────────────────────────────────────────────────

    /** Start the simulation. */
    public void start() {
        if (!graphService.isReady()) {
            log.warn("Cannot start simulation — graph not loaded.");
            return;
        }
        running.set(true);
        log.info("Simulation started. Target vehicles: {}", targetCount.get());
    }

    /** Pause the simulation (tick loop keeps running but does nothing). */
    public void pause() {
        running.set(false);
        log.info("Simulation paused.");
    }

    /** Remove all active vehicles and reset stats. */
    public void clearAll() {
        vehicles.clear();
        log.info("All vehicles cleared.");
    }

    /** Immediately spawn {@code count} additional vehicles. */
    public int spawnVehicles(int count) {
        if (!graphService.isReady()) return 0;
        RoadGraph graph = graphService.getGraph();
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            if (spawnOne(graph)) spawned++;
        }
        return spawned;
    }

    /** Set the target vehicle count (engine auto-fills up to this number). */
    public void setTargetCount(int count) {
        targetCount.set(Math.max(0, count));
        if (!running.get() && count > 0) start();
    }

    // ── Status ────────────────────────────────────────────────────────────

    public boolean isRunning()          { return running.get(); }
    public int     activeVehicles()     { return vehicles.size(); }
    public int     targetVehicleCount() { return targetCount.get(); }
    public long    totalSpawned()       { return totalSpawned; }
    public long    totalCompleted()     { return totalCompleted; }

    // ── Private helpers ───────────────────────────────────────────────────

    /**
     * Attempts to spawn a single vehicle on a random source → destination pair.
     * Returns true if a valid route was found and the vehicle was added.
     */
    private boolean spawnOne(RoadGraph graph) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int n   = graph.nodeCount();
        int src = rng.nextInt(n);
        int dst = rng.nextInt(n);
        if (src == dst) return false;

        PathResult result = router.route(graph, src, dst);
        if (!result.found() || result.path().size() < 2) return false;

        // Extract route as node indices by snapping path coordinates back to nodes
        List<Integer> route = pathToNodeIndices(result, graph);
        if (route.size() < 2) return false;

        // Random speed 8–14 m/s (≈ 28–50 km/h) to simulate mixed traffic
        double speedMps = 8.0 + rng.nextDouble() * 6.0;
        int    id       = nextId.getAndIncrement();
        vehicles.put(id, new Vehicle(id, route, speedMps, graph));
        totalSpawned++;
        return true;
    }

    /**
     * Converts a {@link PathResult}'s coordinate list back to graph node indices
     * by snapping each [lat, lon] pair to the nearest node.
     * This is fast because path coordinates are already on-graph nodes.
     */
    private List<Integer> pathToNodeIndices(PathResult result, RoadGraph graph) {
        List<Integer> indices = new ArrayList<>(result.path().size());
        for (double[] coord : result.path()) {
            int idx = graphService.nearestNode(coord[0], coord[1]);
            if (indices.isEmpty() || indices.get(indices.size() - 1) != idx) {
                indices.add(idx);
            }
        }
        return indices;
    }

    public Map<Long, Integer> getLatestTraffic() { return latestTraffic; }

    // ── Rerouting helpers ─────────────────────────────────────────────────

    private boolean hasBlockedSegmentAhead(Vehicle v, RoadGraph graph) {
        for (int i = v.segmentIndex; i < v.route.size() - 1; i++) {
            int e = graph.findEdge(v.route.get(i), v.route.get(i + 1));
            if (e != -1 && graph.isBlocked(e)) return true;
        }
        return false;
    }

    private void rerouteVehicle(Vehicle v, RoadGraph graph) {
        int src  = v.route.get(v.segmentIndex);
        int dest = v.route.get(v.route.size() - 1);

        PathResult result = router.route(graph, src, dest);
        if (!result.found() || result.path().size() < 2) {
            v.completed = true;
            return;
        }

        List<Integer> newRoute = pathToNodeIndices(result, graph);
        if (newRoute.size() < 2) { v.completed = true; return; }

        v.route.clear();
        v.route.addAll(newRoute);
        v.segmentIndex    = 0;
        v.segmentProgress = 0.0;
    }

    // ── Inner record for JSON payload ─────────────────────────────────────

    /**
     * The JSON payload sent to /topic/vehicles each tick.
     * Jackson serialises this automatically.
     */
    public record BroadcastPayload(int count, List<VehicleSnapshot> vehicles) {}
}

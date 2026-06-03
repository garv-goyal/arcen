package com.arcen.api;

import com.arcen.graph.GraphService;
import com.arcen.graph.RoadGraph;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * REST API for the road-blocking / incident simulation feature.
 *
 * POST   /api/roads/block?lat=&lon=   — snap to nearest edge and block it
 * DELETE /api/roads/block/{edgeId}    — unblock a specific edge
 * GET    /api/roads/blocked           — list all currently blocked edges
 *
 * Blocked edges are skipped by all three routing algorithms (Dijkstra,
 * A*, Bidirectional Dijkstra), so newly spawned vehicles automatically
 * route around them.
 */
@RestController
@RequestMapping("/api/roads")
@CrossOrigin(origins = "*")
public class RoadBlockingController {

    private final GraphService graphService;

    // Metadata for all currently blocked edges (for the list endpoint)
    private final Map<Integer, BlockedRoadInfo> blockedMap = new ConcurrentHashMap<>();

    public RoadBlockingController(GraphService graphService) {
        this.graphService = graphService;
    }

    @PostMapping("/block")
    public ResponseEntity<?> block(
            @RequestParam double lat,
            @RequestParam double lon) {

        if (!graphService.isReady()) {
            return ResponseEntity.status(503).body(Map.of("error", "Graph not loaded"));
        }

        RoadGraph             graph = graphService.getGraph();
        GraphService.EdgeInfo edge  = graphService.nearestEdge(lat, lon);

        if (edge.edgeId() < 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "No edge found near given coordinates"));
        }

        graph.blockEdge(edge.edgeId());

        BlockedRoadInfo info = new BlockedRoadInfo(
                edge.edgeId(),
                graph.lat(edge.fromNode()), graph.lon(edge.fromNode()),
                graph.lat(edge.toNode()),   graph.lon(edge.toNode())
        );
        blockedMap.put(edge.edgeId(), info);

        return ResponseEntity.ok(info);
    }

    @DeleteMapping("/block/{edgeId}")
    public ResponseEntity<Void> unblock(@PathVariable int edgeId) {
        if (!graphService.isReady()) return ResponseEntity.status(503).build();
        graphService.getGraph().unblockEdge(edgeId);
        blockedMap.remove(edgeId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/blocked")
    public ResponseEntity<List<BlockedRoadInfo>> listBlocked() {
        return ResponseEntity.ok(new ArrayList<>(blockedMap.values()));
    }

    public record BlockedRoadInfo(
            int    edgeId,
            double fromLat,
            double fromLon,
            double toLat,
            double toLon
    ) {}
}

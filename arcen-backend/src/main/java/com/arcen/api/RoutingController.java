package com.arcen.api;

import com.arcen.graph.GraphService;
import com.arcen.graph.RoadGraph;
import com.arcen.routing.AStarRouter;
import com.arcen.routing.BidirectionalDijkstraRouter;
import com.arcen.routing.DijkstraRouter;
import com.arcen.routing.PathResult;
import com.arcen.routing.Router;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * REST controller exposing the Arcen routing API.
 *
 * Endpoints:
 * ──────────────────────────────────────────────────────────────────
 * GET /api/route
 *   Run a single algorithm between two lat/lon points.
 *   Params: fromLat, fromLon, toLat, toLon, algo (dijkstra|astar|bidir)
 *
 * GET /api/benchmark
 *   Run ALL THREE algorithms for the same query and return a side-by-side
 *   comparison of nodes explored and computation time.
 *   Params: fromLat, fromLon, toLat, toLon
 *
 * GET /api/status
 *   Health check — reports whether the graph is loaded and its size.
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")   // allow the Next.js dev server to call us
public class RoutingController {

    private static final Logger log = LoggerFactory.getLogger(RoutingController.class);

    private final GraphService              graphService;
    private final DijkstraRouter            dijkstra;
    private final AStarRouter               aStar;
    private final BidirectionalDijkstraRouter bidir;

    public RoutingController(GraphService graphService,
                             DijkstraRouter dijkstra,
                             AStarRouter aStar,
                             BidirectionalDijkstraRouter bidir) {
        this.graphService = graphService;
        this.dijkstra     = dijkstra;
        this.aStar        = aStar;
        this.bidir        = bidir;
    }

    // ── /api/status ────────────────────────────────────────────────────────

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("graphLoaded", graphService.isReady());
        if (graphService.isReady()) {
            RoadGraph g = graphService.getGraph();
            body.put("nodes", g.nodeCount());
            body.put("edges", g.edgeCount());
        }
        return ResponseEntity.ok(body);
    }

    // ── /api/route ─────────────────────────────────────────────────────────

    @GetMapping("/route")
    public ResponseEntity<Map<String, Object>> route(
            @RequestParam double fromLat,
            @RequestParam double fromLon,
            @RequestParam double toLat,
            @RequestParam double toLon,
            @RequestParam(defaultValue = "astar") String algo) {

        if (!graphService.isReady()) {
            return serviceUnavailable("Graph not loaded. " +
                    "Set arcen.osm-file in application.yml and restart.");
        }

        RoadGraph graph = graphService.getGraph();
        int from = graphService.nearestNode(fromLat, fromLon);
        int to   = graphService.nearestNode(toLat,   toLon);

        Router router = switch (algo.toLowerCase()) {
            case "dijkstra"           -> dijkstra;
            case "bidir", "bidir-dijkstra" -> bidir;
            default                   -> aStar;   // "astar" or anything else
        };

        log.info("[{}] route from ({}, {}) to ({}, {})", router.name(),
                fromLat, fromLon, toLat, toLon);

        PathResult result = router.route(graph, from, to);
        log.info(result.summary());

        return ResponseEntity.ok(toJson(result));
    }

    // ── /api/benchmark ─────────────────────────────────────────────────────

    @GetMapping("/benchmark")
    public ResponseEntity<Map<String, Object>> benchmark(
            @RequestParam double fromLat,
            @RequestParam double fromLon,
            @RequestParam double toLat,
            @RequestParam double toLon) {

        if (!graphService.isReady()) {
            return serviceUnavailable("Graph not loaded.");
        }

        RoadGraph graph = graphService.getGraph();
        int from = graphService.nearestNode(fromLat, fromLon);
        int to   = graphService.nearestNode(toLat,   toLon);

        List<Router> routers = List.of(dijkstra, aStar, bidir);
        List<Map<String, Object>> results = new ArrayList<>();

        for (Router r : routers) {
            PathResult pr = r.route(graph, from, to);
            log.info(pr.summary());

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("algorithm",       pr.algorithm());
            entry.put("found",           pr.found());
            entry.put("nodesExplored",   pr.nodesExplored());
            entry.put("computeTimeMs",   pr.computeTimeMs());
            entry.put("totalTimeSeconds",pr.found() ? pr.totalTimeSeconds() : null);
            entry.put("totalDistanceM",  pr.found() ? pr.totalDistanceM()   : null);
            results.add(entry);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", Map.of("lat", fromLat, "lon", fromLon,
                "snapNodeIndex", from,
                "snapLat", graph.lat(from), "snapLon", graph.lon(from)));
        body.put("to",   Map.of("lat", toLat,   "lon", toLon,
                "snapNodeIndex", to,
                "snapLat", graph.lat(to),   "snapLon", graph.lon(to)));
        body.put("results", results);
        return ResponseEntity.ok(body);
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    private Map<String, Object> toJson(PathResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("algorithm",        r.algorithm());
        m.put("found",            r.found());
        m.put("nodesExplored",    r.nodesExplored());
        m.put("computeTimeMs",    r.computeTimeMs());
        m.put("totalTimeSeconds", r.found() ? r.totalTimeSeconds() : null);
        m.put("totalDistanceM",   r.found() ? r.totalDistanceM()   : null);
        m.put("path",             r.path());
        return m;
    }

    @SuppressWarnings("unchecked")
    private <T> ResponseEntity<T> serviceUnavailable(String message) {
        Map<String, Object> body = Map.of("error", message);
        return (ResponseEntity<T>) ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(body);
    }
}

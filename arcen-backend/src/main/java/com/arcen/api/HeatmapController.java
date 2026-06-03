package com.arcen.api;

import com.arcen.graph.GraphService;
import com.arcen.graph.RoadGraph;
import com.arcen.sim.SimulationEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

/**
 * GET /api/heatmap
 *
 * Returns the live vehicle density per road segment for the current tick.
 * Only segments with at least one vehicle are included. The snapshot is
 * replaced every 33 ms by the simulation engine, so the data is always
 * current — no historical accumulation.
 *
 * Response: [{fromLat, fromLon, toLat, toLon, count}, …]
 * count = number of vehicles currently on that segment (typically 1–5).
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class HeatmapController {

    private final SimulationEngine engine;
    private final GraphService     graphService;

    public HeatmapController(SimulationEngine engine, GraphService graphService) {
        this.engine       = engine;
        this.graphService = graphService;
    }

    /**
     * GET /api/heatmap/roads
     *
     * Returns GeoJSON LineString features for every unique road segment in the
     * graph (deduplicated — bidirectional roads appear once). Called once when
     * the heatmap is first enabled; the frontend caches it as the green base layer.
     */
    @GetMapping("/heatmap/roads")
    public ResponseEntity<java.util.Map<String, Object>> allRoads() {
        if (!graphService.isReady()) {
            return ResponseEntity.ok(java.util.Map.of(
                    "type", "FeatureCollection", "features", List.of()));
        }
        RoadGraph graph    = graphService.getGraph();
        List<Object> features = new ArrayList<>();

        for (int u = 0; u < graph.nodeCount(); u++) {
            for (int e = graph.firstEdge(u); e != -1; e = graph.nextEdge(e)) {
                int v = graph.edgeTo(e);
                if (u < v) { // skip reverse duplicate of bidirectional edges
                    features.add(java.util.Map.of(
                            "type", "Feature",
                            "geometry", java.util.Map.of(
                                    "type", "LineString",
                                    "coordinates", List.of(
                                            List.of(graph.lon(u), graph.lat(u)),
                                            List.of(graph.lon(v), graph.lat(v))
                                    )
                            ),
                            "properties", java.util.Map.of()
                    ));
                }
            }
        }

        return ResponseEntity.ok(java.util.Map.of(
                "type", "FeatureCollection",
                "features", features));
    }

    @GetMapping("/heatmap")
    public ResponseEntity<List<HeatmapEdge>> heatmap() {
        if (!graphService.isReady()) return ResponseEntity.ok(List.of());

        RoadGraph           graph  = graphService.getGraph();
        int                 n      = graph.nodeCount();
        List<HeatmapEdge>   result = new ArrayList<>();

        for (var entry : engine.getLatestTraffic().entrySet()) {
            long key      = entry.getKey();
            int  fromNode = (int) (key >> 32);
            int  toNode   = (int) (key & 0xFFFFFFFFL);

            if (fromNode < 0 || fromNode >= n || toNode < 0 || toNode >= n) continue;

            result.add(new HeatmapEdge(
                    graph.lat(fromNode), graph.lon(fromNode),
                    graph.lat(toNode),   graph.lon(toNode),
                    entry.getValue()
            ));
        }

        return ResponseEntity.ok(result);
    }

    public record HeatmapEdge(
            double fromLat,
            double fromLon,
            double toLat,
            double toLon,
            int    count
    ) {}
}

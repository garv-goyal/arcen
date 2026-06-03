package com.arcen.graph;

import com.arcen.parser.OsmParser;
import com.arcen.parser.ParsedOsmData;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;

/**
 * Spring singleton service that owns the loaded {@link RoadGraph}.
 *
 * On startup, if {@code arcen.osm-file} is set in application.yml,
 * it parses the file and builds the graph. The graph is then available
 * to any Spring bean via {@link #getGraph()}.
 *
 * Also provides the {@link #nearestNode} utility used by the routing
 * controller to snap a user-supplied lat/lon coordinate to the closest
 * intersection in the graph (O(n) linear scan — fast enough for cities
 * up to ~100k nodes; a KD-tree can be added later for larger maps).
 */
@Service
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    @Value("${arcen.osm-file:}")
    private String osmFilePath;

    private RoadGraph graph;

    @PostConstruct
    public void init() {
        if (osmFilePath == null || osmFilePath.isBlank()) {
            log.info("arcen.osm-file not configured — graph not loaded. " +
                     "Set the property and restart to enable routing.");
            return;
        }
        File f = new File(osmFilePath);
        if (!f.exists()) {
            log.warn("OSM file not found at '{}' — graph not loaded.", osmFilePath);
            return;
        }
        try {
            log.info("Loading road graph from: {}", f.getAbsolutePath());
            ParsedOsmData data = new OsmParser().parse(f);
            graph = GraphBuilder.build(data);
            log.info("Road graph ready: {}", graph);
        } catch (Exception e) {
            log.error("Failed to load OSM file '{}': {}", osmFilePath, e.getMessage(), e);
        }
    }

    /**
     * Returns the loaded {@link RoadGraph}, or {@code null} if no map
     * has been loaded yet.
     */
    public RoadGraph getGraph() {
        return graph;
    }

    /**
     * Returns {@code true} if a graph has been successfully loaded.
     */
    public boolean isReady() {
        return graph != null;
    }

    /**
     * Finds the directed edge closest to the given lat/lon by computing
     * the perpendicular distance from the point to each edge segment.
     * O(E) — fine for city-scale graphs called on user clicks.
     */
    public EdgeInfo nearestEdge(double lat, double lon) {
        if (graph == null) throw new IllegalStateException("Graph not loaded");
        int bestEdge = -1, bestFrom = -1, bestTo = -1;
        double bestDist = Double.MAX_VALUE;
        for (int u = 0; u < graph.nodeCount(); u++) {
            for (int e = graph.firstEdge(u); e != -1; e = graph.nextEdge(e)) {
                int v = graph.edgeTo(e);
                double dist = pointToSegmentDist(
                        lat, lon,
                        graph.lat(u), graph.lon(u),
                        graph.lat(v), graph.lon(v));
                if (dist < bestDist) {
                    bestDist = dist;
                    bestEdge = e;
                    bestFrom = u;
                    bestTo   = v;
                }
            }
        }
        return new EdgeInfo(bestEdge, bestFrom, bestTo);
    }

    private double pointToSegmentDist(double pLat, double pLon,
                                      double aLat, double aLon,
                                      double bLat, double bLon) {
        double ax = aLon - pLon, ay = aLat - pLat;
        double abx = bLon - aLon, aby = bLat - aLat;
        double lenSq = abx * abx + aby * aby;
        double t = lenSq > 0 ? -(ax * abx + ay * aby) / lenSq : 0.0;
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = ax + t * abx, cy = ay + t * aby;
        return Math.sqrt(cx * cx + cy * cy);
    }

    public record EdgeInfo(int edgeId, int fromNode, int toNode) {}

    /**
     * Finds the internal node index of the road intersection closest to
     * the given geographical coordinate using the Haversine formula.
     *
     * @param lat latitude  in decimal degrees
     * @param lon longitude in decimal degrees
     * @return internal node index (0-based) of the nearest intersection
     * @throws IllegalStateException if no graph has been loaded
     */
    public int nearestNode(double lat, double lon) {
        if (graph == null) {
            throw new IllegalStateException("Graph not loaded");
        }
        int    best     = 0;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < graph.nodeCount(); i++) {
            double d = GraphBuilder.haversine(lat, lon, graph.lat(i), graph.lon(i));
            if (d < bestDist) {
                bestDist = d;
                best     = i;
            }
        }
        return best;
    }
}

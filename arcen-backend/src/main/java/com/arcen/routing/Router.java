package com.arcen.routing;

import com.arcen.graph.RoadGraph;

import java.util.List;

/**
 * Common interface implemented by every routing algorithm.
 *
 * All implementations accept internal node indices (not OSM IDs or lat/lon).
 * Coordinate-to-index conversion is the caller's responsibility
 * (see {@link com.arcen.graph.GraphService#nearestNode}).
 */
public interface Router {

    /**
     * Computes the fastest route between two internal node indices.
     *
     * @param graph the road graph to search
     * @param from  source node index (0-based, from {@link RoadGraph})
     * @param to    destination node index
     * @return a {@link PathResult}; {@link PathResult#found()} is false
     *         if the destination is unreachable
     */
    PathResult route(RoadGraph graph, int from, int to);

    /**
     * Same as {@link #route} but also appends each settled node's [lat, lon]
     * to {@code capture} in exploration order. Used by the benchmark endpoint
     * to power the real-time search-frontier visualiser on the frontend.
     * Override in concrete routers; the default falls back to plain routing.
     */
    default PathResult routeWithCapture(RoadGraph graph, int from, int to,
                                        List<double[]> capture) {
        return route(graph, from, to);
    }

    /** Human-readable algorithm name used in logs and API responses. */
    String name();
}

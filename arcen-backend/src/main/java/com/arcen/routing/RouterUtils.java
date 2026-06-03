package com.arcen.routing;

import com.arcen.graph.GraphBuilder;
import com.arcen.graph.RoadGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shared utility methods used by all routing algorithm implementations.
 *
 * Keeps Dijkstra / A* / Bidirectional code free of repeated boilerplate
 * for path reconstruction, coordinate conversion, and distance summing.
 */
final class RouterUtils {

    // Maximum road speed used as the A* heuristic denominator.
    // 120 km/h = 33.33 m/s — no road in our dataset can be faster than this,
    // so dividing haversine(u, target) by this speed gives an ADMISSIBLE
    // (never-overestimating) lower-bound on remaining travel time.
    static final double MAX_SPEED_MPS = 120.0 / 3.6;  // 33.33 m/s

    private RouterUtils() {}

    /**
     * Reconstructs the ordered list of internal node indices from the
     * {@code prev[]} array produced by Dijkstra / A*.
     *
     * Follows prev[dst] → prev[prev[dst]] → ... → src, then reverses.
     * Returns an empty list if no path exists (prev[dst] == -1 && dst != src).
     */
    static List<Integer> reconstructPath(int[] prev, int src, int dst) {
        List<Integer> path = new ArrayList<>();
        int u = dst;
        while (u != -1) {
            path.add(u);
            if (u == src) break;
            u = prev[u];
        }
        if (path.isEmpty() || path.get(path.size() - 1) != src) {
            return Collections.emptyList(); // dst unreachable from src
        }
        Collections.reverse(path);
        return path;
    }

    /**
     * Converts a list of internal node indices into ordered [lat, lon] pairs.
     */
    static List<double[]> toCoordinates(RoadGraph graph, List<Integer> nodeIndices) {
        List<double[]> coords = new ArrayList<>(nodeIndices.size());
        for (int idx : nodeIndices) {
            coords.add(new double[]{graph.lat(idx), graph.lon(idx)});
        }
        return coords;
    }

    /**
     * Sums the Haversine distances between every consecutive pair of nodes
     * in the path to get the total route distance in metres.
     */
    static double totalDistance(RoadGraph graph, List<Integer> nodeIndices) {
        double total = 0;
        for (int i = 1; i < nodeIndices.size(); i++) {
            int a = nodeIndices.get(i - 1);
            int b = nodeIndices.get(i);
            total += GraphBuilder.haversine(
                    graph.lat(a), graph.lon(a),
                    graph.lat(b), graph.lon(b));
        }
        return total;
    }

    /**
     * Builds the final {@link PathResult} given a reconstructed node index
     * list, the algorithm name, total cost in seconds, nodes explored count,
     * and start timestamp in nanoseconds.
     */
    static PathResult buildResult(RoadGraph graph, List<Integer> nodeIndices,
                                  String algoName, double totalCostSec,
                                  int explored, long startNs) {
        if (nodeIndices.isEmpty()) {
            return new PathResult(algoName, List.of(), 0, 0, explored,
                    System.nanoTime() - startNs);
        }
        List<double[]> coords   = toCoordinates(graph, nodeIndices);
        double         distM    = totalDistance(graph, nodeIndices);
        long           elapsed  = System.nanoTime() - startNs;
        return new PathResult(algoName, coords, totalCostSec, distM, explored, elapsed);
    }

    /**
     * Admissible A* heuristic: great-circle distance from node {@code u}
     * to the target node, divided by the maximum possible road speed.
     * This gives a lower-bound on remaining travel time in seconds.
     */
    static double heuristic(RoadGraph graph, int u, int target) {
        return GraphBuilder.haversine(
                graph.lat(u), graph.lon(u),
                graph.lat(target), graph.lon(target)) / MAX_SPEED_MPS;
    }
}

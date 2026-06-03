package com.arcen.routing;

import java.util.List;

/**
 * Immutable result object returned by every routing algorithm.
 *
 * @param algorithm          Human-readable name of the algorithm used.
 * @param path               Ordered list of [lat, lon] coordinate pairs
 *                           from source to destination.
 *                           Empty list if no path exists.
 * @param totalTimeSeconds   Total estimated travel time in seconds.
 * @param totalDistanceM     Total path distance in metres (Haversine sum).
 * @param nodesExplored      Number of nodes settled during the search.
 *                           Lower = faster algorithm.
 * @param computeTimeNs      Wall-clock computation time in nanoseconds.
 */
public record PathResult(
        String        algorithm,
        List<double[]> path,
        double        totalTimeSeconds,
        double        totalDistanceM,
        int           nodesExplored,
        long          computeTimeNs
) {
    /** Convenience: true if a valid route was found. */
    public boolean found() {
        return path != null && !path.isEmpty();
    }

    /** Computation time formatted as milliseconds (2 decimal places). */
    public String computeTimeMs() {
        return "%.2f ms".formatted(computeTimeNs / 1_000_000.0);
    }

    /** Returns a one-line summary string for logging and benchmarks. */
    public String summary() {
        if (!found()) {
            return "[%s] No path found — explored %d nodes in %s"
                    .formatted(algorithm, nodesExplored, computeTimeMs());
        }
        return "[%s] %.0f s | %.0f m | %d waypoints | explored %d nodes | %s"
                .formatted(algorithm, totalTimeSeconds, totalDistanceM,
                           path.size(), nodesExplored, computeTimeMs());
    }
}

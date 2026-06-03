package com.arcen.sim;

import com.arcen.graph.GraphBuilder;
import com.arcen.graph.RoadGraph;

import java.util.List;

/**
 * Mutable vehicle state managed exclusively by {@link SimulationEngine}.
 *
 * Package-private: nothing outside the sim package touches this directly.
 * External consumers only see the immutable {@link VehicleSnapshot}.
 *
 * ─────────────────────────────────────────────────────────────────
 * MOVEMENT MODEL
 * ─────────────────────────────────────────────────────────────────
 * A vehicle's route is a list of internal node indices computed by A*.
 * The route is subdivided into segments: [node₀→node₁], [node₁→node₂], …
 *
 * Each tick, the vehicle advances by: travelMetres = speedMps × deltaSeconds
 *
 * Within a segment, progress is tracked as a fraction [0.0, 1.0] of the
 * segment's Haversine length. When progress reaches 1.0, the vehicle
 * moves to the next segment. When all segments are exhausted, the vehicle
 * is marked completed and removed by the engine on the next tick.
 *
 * Current lat/lon are linearly interpolated between the two segment
 * endpoint coordinates using the fractional progress value.
 * This gives smooth continuous movement rather than node-to-node snapping.
 */
class Vehicle {

    final int          id;
    final List<Integer> route;        // ordered node indices: src → dst
    final double       speedMps;      // constant speed in metres/second

    int     segmentIndex    = 0;      // which segment we are currently on
    double  segmentProgress = 0.0;    // fraction along the current segment
    double  lat;                      // interpolated current latitude
    double  lon;                      // interpolated current longitude
    double  heading         = 0.0;    // compass bearing [0, 360)
    boolean completed       = false;  // true once destination reached

    Vehicle(int id, List<Integer> route, double speedMps, RoadGraph graph) {
        this.id       = id;
        this.route    = route;
        this.speedMps = speedMps;
        // Initialise position at the first node of the route
        this.lat = graph.lat(route.get(0));
        this.lon = graph.lon(route.get(0));
    }

    /**
     * Advance this vehicle along its route by {@code deltaSeconds} seconds.
     * Updates lat, lon, heading. Sets {@code completed = true} when the
     * destination is reached.
     */
    void tick(double deltaSeconds, RoadGraph graph) {
        if (completed || route.size() < 2) {
            completed = true;
            return;
        }

        double travelM = speedMps * deltaSeconds;

        // Consume travel budget across as many segments as needed
        while (travelM > 1e-6) {
            if (segmentIndex >= route.size() - 1) {
                completed = true;
                int last = route.get(route.size() - 1);
                lat = graph.lat(last);
                lon = graph.lon(last);
                return;
            }

            int    fromNode   = route.get(segmentIndex);
            int    toNode     = route.get(segmentIndex + 1);
            double segLenM    = GraphBuilder.haversine(
                    graph.lat(fromNode), graph.lon(fromNode),
                    graph.lat(toNode),   graph.lon(toNode));

            if (segLenM < 0.5) {
                // Degenerate segment (duplicate OSM nodes) — skip
                segmentIndex++;
                continue;
            }

            double remainingM = segLenM * (1.0 - segmentProgress);

            if (travelM >= remainingM) {
                travelM         -= remainingM;
                segmentProgress  = 0.0;
                segmentIndex++;
            } else {
                segmentProgress += travelM / segLenM;
                travelM          = 0.0;
            }
        }

        // Interpolate current lat/lon within the active segment
        if (segmentIndex < route.size() - 1) {
            int    from    = route.get(segmentIndex);
            int    to      = route.get(segmentIndex + 1);
            double t       = segmentProgress;
            double fromLat = graph.lat(from), fromLon = graph.lon(from);
            double toLat   = graph.lat(to),   toLon   = graph.lon(to);

            lat     = fromLat + t * (toLat - fromLat);
            lon     = fromLon + t * (toLon - fromLon);
            heading = bearing(fromLat, fromLon, toLat, toLon);
        }
    }

    /** Returns an immutable snapshot of this vehicle's current state. */
    VehicleSnapshot snapshot() {
        return new VehicleSnapshot(id, lat, lon, heading);
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    /**
     * Calculates the initial compass bearing from (lat1,lon1) to (lat2,lon2).
     * Result is in degrees [0, 360): 0=North, 90=East, 180=South, 270=West.
     */
    private static double bearing(double lat1, double lon1,
                                   double lat2, double lon2) {
        double dLon  = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);
        double y     = Math.sin(dLon) * Math.cos(rLat2);
        double x     = Math.cos(rLat1) * Math.sin(rLat2)
                     - Math.sin(rLat1) * Math.cos(rLat2) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }
}

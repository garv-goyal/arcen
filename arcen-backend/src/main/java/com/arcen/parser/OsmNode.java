package com.arcen.parser;

/**
 * Immutable value object representing a single OpenStreetMap node.
 *
 * An OSM node is a geographic point identified by a 64-bit ID
 * and a latitude/longitude coordinate pair.
 */
public record OsmNode(long id, double lat, double lon) {

    /**
     * Quick validation: latitude must be in [-90, 90],
     * longitude must be in [-180, 180].
     */
    public OsmNode {
        if (lat < -90 || lat > 90) {
            throw new IllegalArgumentException(
                    "Invalid latitude %f for node %d".formatted(lat, id));
        }
        if (lon < -180 || lon > 180) {
            throw new IllegalArgumentException(
                    "Invalid longitude %f for node %d".formatted(lon, id));
        }
    }

    @Override
    public String toString() {
        return "OsmNode{id=%d, lat=%.6f, lon=%.6f}".formatted(id, lat, lon);
    }
}

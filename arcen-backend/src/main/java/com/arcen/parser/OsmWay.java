package com.arcen.parser;

import java.util.List;

/**
 * Immutable value object representing a single OpenStreetMap way.
 *
 * A "way" in OSM is an ordered sequence of node references that
 * together describe a road, path, or other linear feature.
 *
 * We capture:
 *  - id          : The OSM way ID.
 *  - nodeRefs    : Ordered list of OSM node IDs that make up this way.
 *  - highway     : The value of the "highway" tag (e.g. "primary",
 *                  "residential", "motorway"). Empty string if absent.
 *  - oneway      : True if this road only allows travel in the
 *                  direction the nodes are listed.
 *  - maxSpeedKph : Posted speed limit in km/h (0 means unknown).
 *  - name        : Street name from the "name" tag, or empty string.
 */
public record OsmWay(
        long id,
        List<Long> nodeRefs,
        String highway,
        boolean oneway,
        int maxSpeedKph,
        String name
) {
    /**
     * Canonical set of OSM highway values we consider "driveable roads".
     * We skip footpaths, cycleways, construction zones, etc.
     */
    private static final java.util.Set<String> DRIVEABLE = java.util.Set.of(
            "motorway", "motorway_link",
            "trunk", "trunk_link",
            "primary", "primary_link",
            "secondary", "secondary_link",
            "tertiary", "tertiary_link",
            "unclassified", "residential",
            "living_street", "service"
    );

    /** Returns true if this way represents a road vehicles can drive on. */
    public boolean isDriveable() {
        return DRIVEABLE.contains(highway);
    }

    /** Returns true if this way can be traversed in both directions. */
    public boolean isBidirectional() {
        return !oneway;
    }

    @Override
    public String toString() {
        return "OsmWay{id=%d, highway='%s', nodes=%d, oneway=%b, speed=%d}"
                .formatted(id, highway, nodeRefs.size(), oneway, maxSpeedKph);
    }
}

package com.arcen.parser;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The result produced by {@link OsmParser} after a full parse pass.
 *
 * Holds:
 *  - nodes    : All OSM nodes found in the file, keyed by their OSM ID.
 *  - ways     : Only the driveable ways (filtered by {@link OsmWay#isDriveable()}).
 *  - stats    : Diagnostic counters (total ways seen, skipped, etc.)
 */
public final class ParsedOsmData {

    private final Map<Long, OsmNode> nodes;
    private final List<OsmWay>       ways;
    private final Stats              stats;

    public ParsedOsmData(Map<Long, OsmNode> nodes,
                         List<OsmWay> ways,
                         Stats stats) {
        this.nodes = Collections.unmodifiableMap(new HashMap<>(nodes));
        this.ways  = Collections.unmodifiableList(ways);
        this.stats = stats;
    }

    public Map<Long, OsmNode> nodes()  { return nodes; }
    public List<OsmWay>       ways()   { return ways;  }
    public Stats              stats()  { return stats; }

    /**
     * Diagnostic counters collected during parsing.
     */
    public record Stats(
            int totalNodesFound,
            int totalWaysFound,
            int driveableWays,
            int skippedWays,
            long parseTimeMs
    ) {
        @Override
        public String toString() {
            return ("ParsedOsmData.Stats{nodes=%d, totalWays=%d, " +
                    "driveable=%d, skipped=%d, timeMs=%d}")
                    .formatted(totalNodesFound, totalWaysFound,
                               driveableWays, skippedWays, parseTimeMs);
        }
    }

    @Override
    public String toString() {
        return "ParsedOsmData{nodes=%d, driveableWays=%d, %s}"
                .formatted(nodes.size(), ways.size(), stats);
    }
}

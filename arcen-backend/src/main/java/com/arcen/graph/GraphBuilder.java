package com.arcen.graph;

import com.arcen.parser.OsmNode;
import com.arcen.parser.OsmWay;
import com.arcen.parser.ParsedOsmData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts raw {@link ParsedOsmData} into a {@link RoadGraph}.
 *
 * ─────────────────────────────────────────────────────────────────
 * BUILD PROCESS (two passes over the ways list)
 * ─────────────────────────────────────────────────────────────────
 *
 * Pass 1 – Count edges & assign internal node indices:
 *   We iterate over every driveable way and every consecutive pair of
 *   node references. Each pair = 1 directed edge (plus its reverse
 *   for two-way streets). This lets us allocate the exact-size arrays
 *   up front — no re-allocation, no ArrayList overhead.
 *
 * Pass 2 – Fill arrays:
 *   We fill to[], weight[], next[], and head[] using a front-pointer
 *   technique. Each new edge for source node u is prepended to the
 *   linked list at head[u], so head[u] always points to the most
 *   recently added edge, which points to the previous one via next[].
 *
 * ─────────────────────────────────────────────────────────────────
 * EDGE WEIGHTS (travel time in seconds)
 * ─────────────────────────────────────────────────────────────────
 *   weight = distance_metres / speed_m_per_second
 *
 * We use time rather than distance so that Dijkstra / A* returns the
 * fastest route instead of the shortest route — matching real GPS
 * behaviour.
 *
 * ─────────────────────────────────────────────────────────────────
 * HAVERSINE FORMULA
 * ─────────────────────────────────────────────────────────────────
 *   Calculates the great-circle distance between two lat/lon points
 *   on the Earth's surface (approximate radius = 6,371,000 m).
 *   Accuracy is ±0.5% for city-scale distances — more than sufficient.
 */
public final class GraphBuilder {

    private static final Logger log = LoggerFactory.getLogger(GraphBuilder.class);

    private static final double EARTH_RADIUS_M = 6_371_000.0;

    /** Utility class — no instances. */
    private GraphBuilder() {}

    /**
     * Builds and returns an immutable {@link RoadGraph} from parsed OSM data.
     *
     * @param data the result of {@link com.arcen.parser.OsmParser#parse}
     * @return a compact, primitive-array road graph
     */
    public static RoadGraph build(ParsedOsmData data) {
        long startMs = System.currentTimeMillis();

        Map<Long, OsmNode> osmNodes = data.nodes();
        List<OsmWay>       ways     = data.ways();

        // ── Step 1: Assign a dense internal index to every referenced node ──
        // Only nodes that appear in at least one driveable way get an index.
        Map<Long, Integer> nodeIndex = new HashMap<>(osmNodes.size());
        int nodeCount = 0;

        for (OsmWay way : ways) {
            for (long ref : way.nodeRefs()) {
                if (osmNodes.containsKey(ref) && !nodeIndex.containsKey(ref)) {
                    nodeIndex.put(ref, nodeCount++);
                }
            }
        }

        // ── Step 2: Count directed edges ────────────────────────────────────
        int edgeCount = 0;
        for (OsmWay way : ways) {
            int segments = way.nodeRefs().size() - 1;
            if (segments <= 0) continue;
            edgeCount += way.isBidirectional() ? segments * 2 : segments;
        }

        log.debug("Allocating arrays: {} nodes, {} directed edges", nodeCount, edgeCount);

        // ── Step 3: Allocate arrays ─────────────────────────────────────────
        double[] lat    = new double[nodeCount];
        double[] lon    = new double[nodeCount];
        long[]   osmId  = new long[nodeCount];
        int[]    head   = new int[nodeCount];
        int[]    to     = new int[edgeCount];
        double[] weight = new double[edgeCount];
        int[]    next   = new int[edgeCount];

        // head[] starts as -1 (no edges) for every node
        java.util.Arrays.fill(head, -1);
        java.util.Arrays.fill(next, -1);

        // Fill coordinate arrays
        nodeIndex.forEach((osmNodeId, idx) -> {
            OsmNode n = osmNodes.get(osmNodeId);
            lat[idx]   = n.lat();
            lon[idx]   = n.lon();
            osmId[idx] = osmNodeId;
        });

        // ── Step 4: Fill edge arrays ────────────────────────────────────────
        int edgePtr = 0;  // next free slot in the edge arrays

        for (OsmWay way : ways) {
            List<Long> refs        = way.nodeRefs();
            double     speedMps    = (way.maxSpeedKph() / 3.6);  // km/h → m/s

            for (int i = 0; i < refs.size() - 1; i++) {
                Integer uIdx = nodeIndex.get(refs.get(i));
                Integer vIdx = nodeIndex.get(refs.get(i + 1));

                // Skip segment if either node wasn't in our parsed nodes map
                if (uIdx == null || vIdx == null) continue;

                double distM  = haversine(lat[uIdx], lon[uIdx], lat[vIdx], lon[vIdx]);
                double timeSec = (speedMps > 0) ? distM / speedMps : distM / 8.33; // fallback 30 km/h

                // Forward edge: u → v
                edgePtr = addEdge(edgePtr, uIdx, vIdx, timeSec, head, to, weight, next);

                // Reverse edge: v → u  (only for two-way roads)
                if (way.isBidirectional()) {
                    edgePtr = addEdge(edgePtr, vIdx, uIdx, timeSec, head, to, weight, next);
                }
            }
        }

        long elapsed = System.currentTimeMillis() - startMs;
        RoadGraph graph = new RoadGraph(nodeCount, lat, lon, osmId, head,
                                        edgePtr, to, weight, next);
        log.info("Graph built in {} ms – {}", elapsed, graph);
        return graph;
    }

    // ── Reverse graph ─────────────────────────────────────────────────────────

    /**
     * Builds the TRANSPOSE (reverse) of the given graph:
     * every directed edge u → v becomes v → u with the same weight.
     *
     * Used by Bidirectional Dijkstra for the backward search phase so
     * that one-way roads are traversed in the correct direction.
     *
     * Time + Space: O(V + E)
     */
    public static RoadGraph buildReverse(RoadGraph original) {
        int n = original.nodeCount();
        int m = original.edgeCount();

        double[] lat    = new double[n];
        double[] lon    = new double[n];
        long[]   osmId  = new long[n];
        int[]    head   = new int[n];
        int[]    to     = new int[m];
        double[] weight = new double[m];
        int[]    next   = new int[m];

        for (int i = 0; i < n; i++) {
            lat[i]   = original.lat(i);
            lon[i]   = original.lon(i);
            osmId[i] = original.osmId(i);
        }
        java.util.Arrays.fill(head, -1);
        java.util.Arrays.fill(next, -1);

        int ptr = 0;
        for (int u = 0; u < n; u++) {
            for (int e = original.firstEdge(u); e != -1; e = original.nextEdge(e)) {
                int    v = original.edgeTo(e);
                double w = original.edgeWeight(e);
                // Reverse edge: v → u
                to[ptr]     = u;
                weight[ptr] = w;
                next[ptr]   = head[v];
                head[v]     = ptr;
                ptr++;
            }
        }
        return new RoadGraph(n, lat, lon, osmId, head, ptr, to, weight, next);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Prepends a new directed edge (u → v) into the linked-list structure
     * and returns the updated edge pointer.
     */
    private static int addEdge(int edgePtr, int u, int v, double w,
                               int[] head, int[] to, double[] weight, int[] next) {
        to[edgePtr]     = v;
        weight[edgePtr] = w;
        next[edgePtr]   = head[u];  // link to previous first edge of u
        head[u]         = edgePtr;  // this edge is now the first of u
        return edgePtr + 1;
    }

    /**
     * Haversine formula: great-circle distance between two lat/lon points.
     *
     * @param lat1 latitude  of point 1 in decimal degrees
     * @param lon1 longitude of point 1 in decimal degrees
     * @param lat2 latitude  of point 2 in decimal degrees
     * @param lon2 longitude of point 2 in decimal degrees
     * @return distance in metres
     */
    public static double haversine(double lat1, double lon1,
                                   double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                 + Math.cos(Math.toRadians(lat1))
                 * Math.cos(Math.toRadians(lat2))
                 * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_M * c;
    }
}

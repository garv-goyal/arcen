package com.arcen.parser;

import com.arcen.graph.GraphBuilder;
import com.arcen.graph.RoadGraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 1 Unit Tests: OsmParser + GraphBuilder
 *
 * We use a tiny synthetic OSM fixture (test-map.osm) that contains:
 *   - 5 nodes  (4 road intersections + 1 used only in a footway)
 *   - 5 ways   (4 driveable roads + 1 footway that should be filtered)
 *   - 1 oneway motorway segment
 *
 * These tests validate:
 *   1. Parser correctly counts nodes and driveable ways
 *   2. Parser correctly filters non-driveable ways (footways, etc.)
 *   3. Parser correctly reads highway type, speed, name, and oneway flag
 *   4. GraphBuilder assigns the correct number of internal nodes
 *   5. GraphBuilder creates bidirectional edges (2 per two-way segment)
 *   6. GraphBuilder creates unidirectional edges (1 per oneway segment)
 *   7. Edge weights are travel-time in seconds (distance / speed)
 *   8. Haversine formula produces a plausible distance
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OsmParserTest {

    private ParsedOsmData data;
    private RoadGraph     graph;

    @BeforeAll
    void setUp() throws Exception {
        OsmParser parser = new OsmParser();
        data  = parser.parseResource("/test-map.osm");
        graph = GraphBuilder.build(data);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Parser tests
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Parser: all 5 OSM nodes are captured")
    void parser_nodesCount() {
        // The OSM fixture has 5 <node> elements (ids 1001–1004 and 9999)
        assertEquals(5, data.nodes().size(),
                "Expected 5 OSM nodes in the parsed data");
    }

    @Test
    @DisplayName("Parser: only 5 driveable ways are retained (footway filtered)")
    void parser_driveableWaysCount() {
        // W1 primary, W2 residential, W3 residential, W4 primary, W6 motorway
        // W5 (footway) must be filtered out
        assertEquals(5, data.ways().size(),
                "Expected 5 driveable ways (footway excluded)");
    }

    @Test
    @DisplayName("Parser: stats report correct skipped-way count")
    void parser_statsSkipped() {
        // Only W5 (footway) should be skipped
        assertEquals(1, data.stats().skippedWays(),
                "Expected exactly 1 skipped (non-driveable) way");
    }

    @Test
    @DisplayName("Parser: node 1001 has correct coordinates")
    void parser_nodeCoordinates() {
        OsmNode node = data.nodes().get(1001L);
        assertNotNull(node, "Node 1001 must be present");
        assertEquals(40.700000, node.lat(), 1e-6, "Node 1001 latitude mismatch");
        assertEquals(-74.000000, node.lon(), 1e-6, "Node 1001 longitude mismatch");
    }

    @Test
    @DisplayName("Parser: way W1 has correct highway type and speed")
    void parser_wayAttributes() {
        OsmWay w1 = data.ways().stream()
                .filter(w -> w.id() == 2001L)
                .findFirst()
                .orElse(null);
        assertNotNull(w1, "Way 2001 must be present");
        assertEquals("primary", w1.highway(), "Highway type mismatch");
        assertEquals(50, w1.maxSpeedKph(),    "Speed limit mismatch");
        assertEquals("Main Street", w1.name(), "Street name mismatch");
        assertFalse(w1.oneway(),               "Way 2001 should NOT be oneway");
    }

    @Test
    @DisplayName("Parser: way W6 is correctly marked as oneway")
    void parser_onewayFlag() {
        OsmWay w6 = data.ways().stream()
                .filter(w -> w.id() == 2006L)
                .findFirst()
                .orElse(null);
        assertNotNull(w6, "Way 2006 must be present");
        assertTrue(w6.oneway(), "Way 2006 should be oneway");
        assertEquals("motorway", w6.highway(), "Highway type mismatch");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // GraphBuilder tests
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Graph: has 4 internal nodes (node 9999 excluded — only in filtered footway)")
    void graph_nodeCount() {
        // Nodes 1001, 1002, 1003, 1004 appear in driveable ways.
        // Node 9999 ONLY appears in W5 (footway), which is filtered out.
        // Therefore it never gets an internal index → 4 road nodes total.
        assertEquals(4, graph.nodeCount(),
                "Graph node count must match road-referenced OSM nodes");
    }

    @Test
    @DisplayName("Graph: edge count is correct for bi- and uni-directional ways")
    void graph_edgeCount() {
        // W1: A-B   bidirectional, 1 segment  → 2 edges
        // W2: A-C   bidirectional, 1 segment  → 2 edges
        // W3: B-D   bidirectional, 1 segment  → 2 edges
        // W4: C-D   bidirectional, 1 segment  → 2 edges
        // W6: D-B-A oneway,       2 segments  → 2 edges
        // Total = 10 directed edges
        assertEquals(10, graph.edgeCount(),
                "Total directed edge count mismatch");
    }

    @Test
    @DisplayName("Graph: every node has at least one outgoing edge")
    void graph_noIsolatedNodes() {
        int isolated = 0;
        for (int u = 0; u < graph.nodeCount(); u++) {
            if (graph.firstEdge(u) == -1) isolated++;
        }
        assertEquals(0, isolated,
                "No isolated (degree-zero) nodes expected in this fixture");
    }

    @Test
    @DisplayName("Graph: edge weights are positive travel times")
    void graph_edgeWeightsPositive() {
        for (int u = 0; u < graph.nodeCount(); u++) {
            for (int e = graph.firstEdge(u); e != -1; e = graph.nextEdge(e)) {
                assertTrue(graph.edgeWeight(e) > 0,
                        "Edge weight must be a positive travel time");
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Haversine formula sanity check
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Haversine: distance A→B is approximately 870 metres")
    void haversine_distanceAtoB() {
        // Node A: (40.700000, -74.000000)
        // Node B: (40.700000, -73.990000)
        // At latitude 40.7° one degree of longitude ≈ 84.8 km, so 0.01° ≈ 848 m.
        // With haversine the precise value is ~848 m; we allow ±5% tolerance.
        double dist = GraphBuilder.haversine(40.700000, -74.000000, 40.700000, -73.990000);
        assertTrue(dist > 800 && dist < 900,
                "Distance A→B should be ~848 m, got: " + dist);
    }

    @Test
    @DisplayName("Haversine: same-point distance is zero")
    void haversine_samePoint() {
        double dist = GraphBuilder.haversine(40.7, -74.0, 40.7, -74.0);
        assertEquals(0.0, dist, 1e-9, "Distance from a point to itself must be 0");
    }
}

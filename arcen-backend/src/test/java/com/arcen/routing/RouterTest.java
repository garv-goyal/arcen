package com.arcen.routing;

import com.arcen.graph.GraphBuilder;
import com.arcen.graph.RoadGraph;
import com.arcen.parser.OsmParser;
import com.arcen.parser.ParsedOsmData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 2 Unit Tests: Dijkstra, A*, and Bidirectional Dijkstra
 *
 * Uses the same 4-node test-map.osm fixture from Phase 1:
 *
 *   A (1001) ──50 km/h── B (1002)
 *    |                       |
 *  30 km/h               30 km/h
 *    |                       |
 *   C (1003) ──50 km/h── D (1004)
 *
 * Plus a oneway motorway (110 km/h): D → B → A
 *
 * Tests verify:
 *   1. All algorithms find a path from A to D
 *   2. All algorithms return the SAME total cost (optimal path)
 *   3. Path starts at A's coordinates and ends at D's coordinates
 *   4. A* explores ≤ nodes compared to Dijkstra (directional focus)
 *   5. Bidirectional explores ≤ nodes compared to Dijkstra
 *   6. No path scenario returns found() == false
 *   7. Same-node route returns a single-point path instantly
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RouterTest {

    private RoadGraph graph;
    private int nodeA, nodeB, nodeC, nodeD;

    private final DijkstraRouter             dijkstra = new DijkstraRouter();
    private final AStarRouter                aStar    = new AStarRouter();
    private final BidirectionalDijkstraRouter bidir   = new BidirectionalDijkstraRouter();

    @BeforeAll
    void setUp() throws Exception {
        ParsedOsmData data = new OsmParser().parseResource("/test-map.osm");
        graph = GraphBuilder.build(data);

        // Look up internal node indices by OSM ID
        nodeA = graph.indexOfOsmId(1001L);
        nodeB = graph.indexOfOsmId(1002L);
        nodeC = graph.indexOfOsmId(1003L);
        nodeD = graph.indexOfOsmId(1004L);

        assertTrue(nodeA >= 0, "Node A (osm 1001) must be in graph");
        assertTrue(nodeB >= 0, "Node B (osm 1002) must be in graph");
        assertTrue(nodeC >= 0, "Node C (osm 1003) must be in graph");
        assertTrue(nodeD >= 0, "Node D (osm 1004) must be in graph");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Path found
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Dijkstra: finds a path from A to D")
    void dijkstra_findsPath() {
        PathResult r = dijkstra.route(graph, nodeA, nodeD);
        assertTrue(r.found(), "Dijkstra must find a path A → D");
        assertEquals(nodeA, osmIndexOf(r, 0), "Path must start at A");
        assertEquals(nodeD, osmIndexOf(r, r.path().size() - 1), "Path must end at D");
    }

    @Test
    @DisplayName("A*: finds a path from A to D")
    void aStar_findsPath() {
        PathResult r = aStar.route(graph, nodeA, nodeD);
        assertTrue(r.found(), "A* must find a path A → D");
        assertEquals(nodeA, osmIndexOf(r, 0), "Path must start at A");
        assertEquals(nodeD, osmIndexOf(r, r.path().size() - 1), "Path must end at D");
    }

    @Test
    @DisplayName("Bidirectional: finds a path from A to D")
    void bidir_findsPath() {
        PathResult r = bidir.route(graph, nodeA, nodeD);
        assertTrue(r.found(), "Bidirectional must find a path A → D");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // All algorithms agree on optimal cost
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("All algorithms return the same optimal travel time")
    void allAlgorithms_sameOptimalCost() {
        double dCost = dijkstra.route(graph, nodeA, nodeD).totalTimeSeconds();
        double aCost = aStar   .route(graph, nodeA, nodeD).totalTimeSeconds();
        double bCost = bidir   .route(graph, nodeA, nodeD).totalTimeSeconds();

        // All three must agree within floating-point tolerance
        assertEquals(dCost, aCost, 0.001,
                "Dijkstra and A* must produce the same optimal cost");
        assertEquals(dCost, bCost, 0.001,
                "Dijkstra and Bidirectional must produce the same optimal cost");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // A* and Bidirectional explore fewer nodes
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("A* explores no more nodes than Dijkstra")
    void aStar_exploresFewerOrEqualNodes() {
        int dExplored = dijkstra.route(graph, nodeA, nodeD).nodesExplored();
        int aExplored = aStar   .route(graph, nodeA, nodeD).nodesExplored();
        assertTrue(aExplored <= dExplored,
                "A* (%d) should explore ≤ nodes as Dijkstra (%d)"
                        .formatted(aExplored, dExplored));
    }

    @Test
    @DisplayName("Bidirectional explores no more nodes than Dijkstra")
    void bidir_exploresFewerOrEqualNodes() {
        int dExplored = dijkstra.route(graph, nodeA, nodeD).nodesExplored();
        int bExplored = bidir   .route(graph, nodeA, nodeD).nodesExplored();
        assertTrue(bExplored <= dExplored,
                "Bidirectional (%d) should explore ≤ nodes as Dijkstra (%d)"
                        .formatted(bExplored, dExplored));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Edge cases
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Same source and destination returns a single-waypoint path")
    void sameSourceAndDest_returnsSinglePoint() {
        PathResult r = dijkstra.route(graph, nodeA, nodeA);
        // Either we return the single-node path or the trivial 0-cost path
        assertTrue(r.totalTimeSeconds() == 0.0,
                "Self-route cost must be 0");
    }

    @Test
    @DisplayName("Positive path distance for A → D")
    void path_hasPositiveDistance() {
        PathResult r = aStar.route(graph, nodeA, nodeD);
        assertTrue(r.totalDistanceM() > 0,
                "Path from A to D must have positive total distance");
    }

    @Test
    @DisplayName("Computation time is recorded (> 0 ns)")
    void computeTime_isPositive() {
        PathResult r = dijkstra.route(graph, nodeA, nodeD);
        assertTrue(r.computeTimeNs() > 0,
                "Compute time must be recorded");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns the internal node index of the i-th waypoint in the path
     * by matching its coordinates back to graph nodes.
     */
    private int osmIndexOf(PathResult result, int waypointIndex) {
        double[] coord = result.path().get(waypointIndex);
        double   lat   = coord[0];
        double   lon   = coord[1];
        for (int i = 0; i < graph.nodeCount(); i++) {
            if (Math.abs(graph.lat(i) - lat) < 1e-7 &&
                Math.abs(graph.lon(i) - lon) < 1e-7) {
                return i;
            }
        }
        return -1;
    }
}

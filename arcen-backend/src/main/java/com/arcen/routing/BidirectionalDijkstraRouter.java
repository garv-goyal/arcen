package com.arcen.routing;

import com.arcen.graph.GraphBuilder;
import com.arcen.graph.RoadGraph;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

@Component
public class BidirectionalDijkstraRouter implements Router {

    @Override public String name() { return "Bidirectional Dijkstra"; }

    @Override
    public PathResult route(RoadGraph graph, int src, int dst) {
        return search(graph, src, dst, null);
    }

    @Override
    public PathResult routeWithCapture(RoadGraph graph, int src, int dst, List<double[]> capture) {
        return search(graph, src, dst, capture);
    }

    private PathResult search(RoadGraph graph, int src, int dst, List<double[]> capture) {
        long startNs = System.nanoTime();

        if (src == dst) {
            return new PathResult(name(),
                    List.of(new double[]{graph.lat(src), graph.lon(src)}),
                    0, 0, 0, System.nanoTime() - startNs);
        }

        RoadGraph revGraph = GraphBuilder.buildReverse(graph);
        int n = graph.nodeCount();

        double[]  fwdDist    = new double[n];
        double[]  bwdDist    = new double[n];
        int[]     fwdPrev    = new int[n];
        int[]     bwdPrev    = new int[n];
        boolean[] fwdSettled = new boolean[n];
        boolean[] bwdSettled = new boolean[n];

        Arrays.fill(fwdDist, Double.MAX_VALUE);
        Arrays.fill(bwdDist, Double.MAX_VALUE);
        Arrays.fill(fwdPrev, -1);
        Arrays.fill(bwdPrev, -1);

        fwdDist[src] = 0;
        bwdDist[dst] = 0;

        PriorityQueue<long[]> fwdPQ = new PriorityQueue<>(
                (a, b) -> Double.compare(Double.longBitsToDouble(a[1]), Double.longBitsToDouble(b[1])));
        PriorityQueue<long[]> bwdPQ = new PriorityQueue<>(
                (a, b) -> Double.compare(Double.longBitsToDouble(a[1]), Double.longBitsToDouble(b[1])));

        fwdPQ.offer(new long[]{src, Double.doubleToLongBits(0.0)});
        bwdPQ.offer(new long[]{dst, Double.doubleToLongBits(0.0)});

        double best    = Double.MAX_VALUE;
        int    meeting = -1;
        int    explored = 0;

        while (!fwdPQ.isEmpty() && !bwdPQ.isEmpty()) {

            // ── Forward step ──────────────────────────────────────────────────
            long[] fTop  = fwdPQ.poll();
            int    fu    = (int) fTop[0];
            double fCost = Double.longBitsToDouble(fTop[1]);

            if (fCost <= fwdDist[fu]) {
                fwdSettled[fu] = true;
                explored++;
                if (capture != null) capture.add(new double[]{graph.lat(fu), graph.lon(fu)});

                if (bwdDist[fu] != Double.MAX_VALUE) {
                    double candidate = fwdDist[fu] + bwdDist[fu];
                    if (candidate < best) { best = candidate; meeting = fu; }
                }

                for (int e = graph.firstEdge(fu); e != -1; e = graph.nextEdge(e)) {
                    if (graph.isBlocked(e)) continue;
                    int    v  = graph.edgeTo(e);
                    double nd = fwdDist[fu] + graph.edgeWeight(e);
                    if (nd < fwdDist[v]) {
                        fwdDist[v] = nd;
                        fwdPrev[v] = fu;
                        fwdPQ.offer(new long[]{v, Double.doubleToLongBits(nd)});
                    }
                }
            }

            if (!fwdPQ.isEmpty() && !bwdPQ.isEmpty()) {
                if (Double.longBitsToDouble(fwdPQ.peek()[1])
                        + Double.longBitsToDouble(bwdPQ.peek()[1]) >= best) break;
            }

            // ── Backward step ─────────────────────────────────────────────────
            long[] bTop  = bwdPQ.poll();
            int    bu    = (int) bTop[0];
            double bCost = Double.longBitsToDouble(bTop[1]);

            if (bCost <= bwdDist[bu]) {
                bwdSettled[bu] = true;
                explored++;
                if (capture != null) capture.add(new double[]{graph.lat(bu), graph.lon(bu)});

                if (fwdDist[bu] != Double.MAX_VALUE) {
                    double candidate = fwdDist[bu] + bwdDist[bu];
                    if (candidate < best) { best = candidate; meeting = bu; }
                }

                for (int e = revGraph.firstEdge(bu); e != -1; e = revGraph.nextEdge(e)) {
                    int    v  = revGraph.edgeTo(e);
                    double nd = bwdDist[bu] + revGraph.edgeWeight(e);
                    if (nd < bwdDist[v]) {
                        bwdDist[v] = nd;
                        bwdPrev[v] = bu;
                        bwdPQ.offer(new long[]{v, Double.doubleToLongBits(nd)});
                    }
                }
            }

            if (!fwdPQ.isEmpty() && !bwdPQ.isEmpty()) {
                if (Double.longBitsToDouble(fwdPQ.peek()[1])
                        + Double.longBitsToDouble(bwdPQ.peek()[1]) >= best) break;
            }
        }

        if (meeting == -1) {
            return new PathResult(name(), List.of(), 0, 0, explored, System.nanoTime() - startNs);
        }

        List<Integer> fullPath = buildBidirPath(fwdPrev, bwdPrev, src, dst, meeting);
        return RouterUtils.buildResult(graph, fullPath, name(), best, explored, startNs);
    }

    private List<Integer> buildBidirPath(int[] fwdPrev, int[] bwdPrev,
                                         int src, int dst, int meeting) {
        List<Integer> fwd = new ArrayList<>();
        for (int u = meeting; u != -1; u = fwdPrev[u]) {
            fwd.add(u);
            if (u == src) break;
        }
        Collections.reverse(fwd);

        List<Integer> bwd = new ArrayList<>();
        for (int u = bwdPrev[meeting]; u != -1; u = bwdPrev[u]) {
            bwd.add(u);
            if (u == dst) break;
        }

        fwd.addAll(bwd);
        return fwd;
    }
}

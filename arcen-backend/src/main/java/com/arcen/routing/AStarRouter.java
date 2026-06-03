package com.arcen.routing;

import com.arcen.graph.RoadGraph;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

@Component
public class AStarRouter implements Router {

    @Override public String name() { return "A*"; }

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
        int  n       = graph.nodeCount();

        double[] gCost = new double[n];
        int[]    prev  = new int[n];
        Arrays.fill(gCost, Double.MAX_VALUE);
        Arrays.fill(prev, -1);
        gCost[src] = 0.0;

        PriorityQueue<long[]> pq = new PriorityQueue<>(
                (a, b) -> Double.compare(
                        Double.longBitsToDouble(a[1]),
                        Double.longBitsToDouble(b[1])));
        pq.offer(new long[]{src, Double.doubleToLongBits(RouterUtils.heuristic(graph, src, dst))});

        int explored = 0;

        while (!pq.isEmpty()) {
            long[] top = pq.poll();
            int    u   = (int) top[0];

            if (Double.longBitsToDouble(top[1]) >
                    gCost[u] + RouterUtils.heuristic(graph, u, dst) + 1e-9) continue;
            if (u == dst) break;

            explored++;
            if (capture != null) capture.add(new double[]{graph.lat(u), graph.lon(u)});

            for (int e = graph.firstEdge(u); e != -1; e = graph.nextEdge(e)) {
                if (graph.isBlocked(e)) continue;
                int    v    = graph.edgeTo(e);
                double newG = gCost[u] + graph.edgeWeight(e);
                if (newG < gCost[v]) {
                    gCost[v] = newG;
                    prev[v]  = u;
                    pq.offer(new long[]{v, Double.doubleToLongBits(newG + RouterUtils.heuristic(graph, v, dst))});
                }
            }
        }

        List<Integer> path = RouterUtils.reconstructPath(prev, src, dst);
        return RouterUtils.buildResult(graph, path, name(),
                gCost[dst] == Double.MAX_VALUE ? 0 : gCost[dst],
                explored, startNs);
    }
}

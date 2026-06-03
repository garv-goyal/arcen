# Arcen

Real-time traffic routing simulator built on a graph of Manhattan's actual road network.

Vehicles navigate the OSM road graph autonomously. Click two points to run a route — Dijkstra, A\*, and Bidirectional Dijkstra all race to find it and the sidebar shows how many intersections each had to check. You can also block roads mid-simulation and watch vehicles reroute.

## Stack

- **Backend** — Java 25 / Spring Boot 4, custom OSM graph parser, STOMP over WebSocket, streams positions at ~30fps
- **Frontend** — Next.js 16 / React 19, MapLibre GL for map rendering, Zustand for state

## Running locally

**Backend**
```bash
cd arcen-backend
./mvnw spring-boot:run
```

**Frontend**
```bash
cd arcen-frontend
npm install
npm run dev
```

Open `http://localhost:3000`.

## How it works

The backend parses a Manhattan `.osm` file into an adjacency list graph (~70k nodes, ~150k edges). Vehicles pick random origin/destination pairs and follow computed paths. Position updates are broadcast over WebSocket 30 times per second.

When you click two points on the map, all three algorithms run in parallel on the same graph. The result panel shows compute time and nodes explored — A\* typically checks 5–10x fewer intersections than Dijkstra on this graph.

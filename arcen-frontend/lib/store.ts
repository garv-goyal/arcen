import { create } from "zustand";

// ── Types ────────────────────────────────────────────────────────────────────

export interface VehicleSnapshot {
  id:      number;
  lat:     number;
  lon:     number;
  heading: number;
}

export interface BenchmarkResult {
  algorithm:        string;
  found:            boolean;
  nodesExplored:    number;
  computeTimeMs:    string;
  totalTimeSeconds: number | null;
  totalDistanceM:   number | null;
}

export interface HeatmapEdge {
  fromLat: number;
  fromLon: number;
  toLat:   number;
  toLon:   number;
  count:   number;
}

export interface BlockedRoad {
  edgeId:  number;
  fromLat: number;
  fromLon: number;
  toLat:   number;
  toLon:   number;
}

export type AlgoKey = "dijkstra" | "astar" | "bidir";

// ── Store interface ──────────────────────────────────────────────────────────

interface SimulationStore {
  // Theme
  isDarkMode:     boolean;
  setDarkMode:    (v: boolean) => void;
  toggleDarkMode: () => void;

  // WebSocket state
  connected:    boolean;
  setConnected: (v: boolean) => void;

  // Vehicle data
  vehicles:     VehicleSnapshot[];
  setVehicles:  (v: VehicleSnapshot[]) => void;
  vehicleCount: number;

  // Simulation controls
  running:       boolean;
  setRunning:    (v: boolean) => void;
  targetCount:   number;
  setTargetCount:(v: number) => void;

  // Stats
  fps:            number;
  setFps:         (v: number) => void;
  totalSpawned:   number;
  setTotalSpawned:(v: number) => void;

  // Algorithm selection
  selectedAlgo:    AlgoKey;
  setSelectedAlgo: (v: AlgoKey) => void;

  // Benchmark results
  benchmarkResults:    BenchmarkResult[] | null;
  setBenchmarkResults: (v: BenchmarkResult[] | null) => void;
  benchmarkLoading:    boolean;
  setBenchmarkLoading: (v: boolean) => void;

  // Map click routing
  fromPoint:    [number, number] | null;
  toPoint:      [number, number] | null;
  routePath:    number[][] | null;
  setFromPoint: (v: [number, number] | null) => void;
  setToPoint:   (v: [number, number] | null) => void;
  setRoutePath: (v: number[][] | null) => void;
  clearRoute:   () => void;

  // Heatmap — two-layer: full road network (cached) + live traffic counts
  showHeatmap:    boolean;
  heatmapData:    HeatmapEdge[];
  allRoadsFC:     object | null;   // GeoJSON FeatureCollection, fetched once
  setShowHeatmap: (v: boolean) => void;
  setHeatmapData: (v: HeatmapEdge[]) => void;
  setAllRoadsFC:  (v: object | null) => void;

  // Road blocking
  roadBlockingMode:    boolean;
  blockedRoads:        BlockedRoad[];
  setRoadBlockingMode: (v: boolean) => void;
  setBlockedRoads:     (v: BlockedRoad[]) => void;
}

// ── Store ────────────────────────────────────────────────────────────────────

export const useSimStore = create<SimulationStore>((set, get) => ({
  // Theme
  isDarkMode: false,
  setDarkMode: (v) => {
    if (typeof document !== "undefined") {
      document.documentElement.classList.toggle("dark", v);
      try { localStorage.setItem("arcen-theme", v ? "dark" : "light"); } catch {}
    }
    set({ isDarkMode: v });
  },
  toggleDarkMode: () => get().setDarkMode(!get().isDarkMode),

  // WebSocket
  connected:    false,
  setConnected: (v) => set({ connected: v }),

  // Vehicles
  vehicles:     [],
  vehicleCount: 0,
  setVehicles:  (v) => set({ vehicles: v, vehicleCount: v.length }),

  // Controls
  running:       false,
  setRunning:    (v) => set({ running: v }),
  targetCount:   0,
  setTargetCount:(v) => set({ targetCount: v }),

  // Stats
  fps:    0,
  setFps: (v) => set({ fps: v }),
  totalSpawned:    0,
  setTotalSpawned: (v) => set({ totalSpawned: v }),

  // Algo
  selectedAlgo:    "astar",
  setSelectedAlgo: (v) => set({ selectedAlgo: v }),

  // Benchmark
  benchmarkResults:    null,
  setBenchmarkResults: (v) => set({ benchmarkResults: v }),
  benchmarkLoading:    false,
  setBenchmarkLoading: (v) => set({ benchmarkLoading: v }),

  // Route
  fromPoint: null,
  toPoint:   null,
  routePath: null,
  setFromPoint: (v) => set({ fromPoint: v }),
  setToPoint:   (v) => set({ toPoint: v }),
  setRoutePath: (v) => set({ routePath: v }),
  clearRoute:   () => set({ fromPoint: null, toPoint: null, routePath: null, benchmarkResults: null }),

  // Heatmap
  showHeatmap:    false,
  heatmapData:    [],
  allRoadsFC:     null,
  setShowHeatmap: (v) => set({ showHeatmap: v }),
  setHeatmapData: (v) => set({ heatmapData: v }),
  setAllRoadsFC:  (v) => set({ allRoadsFC: v }),

  // Road blocking
  roadBlockingMode: false,
  blockedRoads:     [],
  setRoadBlockingMode: (v) => set({ roadBlockingMode: v }),
  setBlockedRoads:     (v) => set({ blockedRoads: v }),
}));

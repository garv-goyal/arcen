"use client";

import { useEffect, useCallback } from "react";
import { Client } from "@stomp/stompjs";
import { useSimStore, BlockedRoad, HeatmapEdge } from "@/lib/store";

const BACKEND  = process.env.NEXT_PUBLIC_BACKEND_URL ?? "http://localhost:8080";
const WS_URL   = BACKEND.replace(/^http/, "ws") + "/ws";
const API_BASE = BACKEND + "/api";

// ── Module-level STOMP singleton ─────────────────────────────────────────────
let _client: Client | null = null;
let _fpsInterval: ReturnType<typeof setInterval> | null = null;
let _frameCount = 0;
let _refCount   = 0;

function getOrCreateClient(
  setConnected: (v: boolean) => void,
  setVehicles:  (v: unknown[]) => void,
  setFps:       (v: number) => void,
  setRunning:   (v: boolean) => void,
) {
  if (typeof window === "undefined") return null;
  if (_client) return _client;

  _client = new Client({
    brokerURL:      WS_URL,
    reconnectDelay: 4000,
    onConnect: () => {
      setConnected(true);
      setRunning(true);
      _client!.subscribe("/topic/vehicles", (msg) => {
        const payload = JSON.parse(msg.body);
        setVehicles(payload.vehicles ?? []);
        _frameCount++;
      });
    },
    onDisconnect: () => { setConnected(false); setRunning(false); },
    onStompError: (frame) => { console.error("STOMP error:", frame.headers.message); },
  });

  _client.activate();

  _fpsInterval = setInterval(() => {
    setFps(_frameCount);
    _frameCount = 0;
  }, 1000);

  return _client;
}

export function useSimulation() {
  const {
    setConnected, setVehicles, setFps,
    setRunning, setBenchmarkResults, setBenchmarkLoading,
    setRoutePath,
  } = useSimStore();

  useEffect(() => {
    _refCount++;
    getOrCreateClient(
      setConnected,
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      setVehicles as (v: any[]) => void,
      setFps,
      setRunning,
    );
    return () => {
      _refCount--;
      if (_refCount <= 0) {
        _client?.deactivate();
        _client = null;
        if (_fpsInterval) { clearInterval(_fpsInterval); _fpsInterval = null; }
        _frameCount = 0;
        setConnected(false);
      }
    };
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // ── WebSocket publish ─────────────────────────────────────────────────────
  const publish = useCallback((body: object) => {
    _client?.publish({ destination: "/app/control", body: JSON.stringify(body) });
  }, []);

  const start    = useCallback(() => { publish({ type: "START" }); setRunning(true);  }, [publish, setRunning]);
  const pause    = useCallback(() => { publish({ type: "PAUSE" }); setRunning(false); }, [publish, setRunning]);
  const clearAll = useCallback(() => publish({ type: "CLEAR" }),       [publish]);
  const spawnNow = useCallback((n: number) => publish({ type: "SPAWN",      count: n }), [publish]);
  const setTarget= useCallback((n: number) => publish({ type: "SET_TARGET", count: n }), [publish]);

  // ── REST helpers ──────────────────────────────────────────────────────────
  const fetchRoute = useCallback(async (
    fromLat: number, fromLon: number,
    toLat:   number, toLon:   number,
    algo:    string,
  ) => {
    try {
      const url  = `${API_BASE}/route?fromLat=${fromLat}&fromLon=${fromLon}&toLat=${toLat}&toLon=${toLon}&algo=${algo}`;
      const res  = await fetch(url);
      const data = await res.json();
      if (data.found && data.path?.length) setRoutePath(data.path);
      return data;
    } catch (e) { console.error("Route fetch failed:", e); return null; }
  }, [setRoutePath]);

  const runBenchmark = useCallback(async (
    fromLat: number, fromLon: number,
    toLat:   number, toLon:   number,
  ) => {
    setBenchmarkLoading(true);
    setBenchmarkResults(null);
    try {
      const url  = `${API_BASE}/benchmark?fromLat=${fromLat}&fromLon=${fromLon}&toLat=${toLat}&toLon=${toLon}`;
      const res  = await fetch(url);
      const data = await res.json();
      setBenchmarkResults(data.results ?? []);
    } catch (e) { console.error("Benchmark failed:", e); }
    finally { setBenchmarkLoading(false); }
  }, [setBenchmarkLoading, setBenchmarkResults]);

  const fetchHeatmap = useCallback(async () => {
    try {
      const res  = await fetch(`${API_BASE}/heatmap`);
      const data: HeatmapEdge[] = await res.json();
      useSimStore.getState().setHeatmapData(Array.isArray(data) ? data : []);
    } catch (e) { console.error("Heatmap fetch failed:", e); }
  }, []);

  const blockRoad = useCallback(async (lat: number, lon: number): Promise<BlockedRoad | null> => {
    try {
      const res  = await fetch(`${API_BASE}/roads/block?lat=${lat}&lon=${lon}`, { method: "POST" });
      const data: BlockedRoad = await res.json();
      const state = useSimStore.getState();
      // Avoid duplicates
      if (!state.blockedRoads.find(r => r.edgeId === data.edgeId)) {
        state.setBlockedRoads([...state.blockedRoads, data]);
      }
      return data;
    } catch (e) { console.error("Block road failed:", e); return null; }
  }, []);

  const unblockRoad = useCallback(async (edgeId: number) => {
    try {
      await fetch(`${API_BASE}/roads/block/${edgeId}`, { method: "DELETE" });
      const state = useSimStore.getState();
      state.setBlockedRoads(state.blockedRoads.filter(r => r.edgeId !== edgeId));
    } catch (e) { console.error("Unblock road failed:", e); }
  }, []);

  const fetchAllRoads = useCallback(async () => {
    if (useSimStore.getState().allRoadsFC) return; // already cached
    try {
      const res  = await fetch(`${API_BASE}/heatmap/roads`);
      const data = await res.json();
      useSimStore.getState().setAllRoadsFC(data);
    } catch (e) { console.error("All-roads fetch failed:", e); }
  }, []);

  return { start, pause, clearAll, spawnNow, setTarget, fetchRoute, runBenchmark, fetchHeatmap, fetchAllRoads, blockRoad, unblockRoad };
}

"use client";

import { useEffect, useRef } from "react";
import maplibregl, { GeoJSONSource } from "maplibre-gl";
import { useSimStore, VehicleSnapshot, HeatmapEdge, BlockedRoad } from "@/lib/store";

const LIGHT_STYLE = "https://tiles.openfreemap.org/styles/positron";
const DARK_STYLE  = "https://tiles.openfreemap.org/styles/dark";

interface ArcenMapProps {
  onMapClick?: (lat: number, lon: number) => void;
}

export default function ArcenMap({ onMapClick }: ArcenMapProps) {
  const containerRef  = useRef<HTMLDivElement>(null);
  const mapRef        = useRef<maplibregl.Map | null>(null);
  const rafRef        = useRef<number>(0);
  const readyRef      = useRef(false);
  const vehiclesRef   = useRef<VehicleSnapshot[]>([]);
  const onClickRef    = useRef(onMapClick);
  const themeInitRef  = useRef(false);
  const routeAnimRef  = useRef<ReturnType<typeof setInterval> | null>(null);

  // Store subscriptions
  const vehicles    = useSimStore(s => s.vehicles);
  const routePath   = useSimStore(s => s.routePath);
  const heatmapData = useSimStore(s => s.heatmapData);
  const showHeatmap = useSimStore(s => s.showHeatmap);
  const allRoadsFC  = useSimStore(s => s.allRoadsFC);
  const blockedRoads= useSimStore(s => s.blockedRoads);
  const isDarkMode  = useSimStore(s => s.isDarkMode);

  useEffect(() => { onClickRef.current = onMapClick; });
  useEffect(() => { vehiclesRef.current = vehicles; }, [vehicles]);

  // ── Add all custom sources + layers ───────────────────────────────────────
  function setupLayers(map: maplibregl.Map) {
    // ── Heatmap: full road network base (all roads, light green) ──────────
    map.addSource("roads-base", { type: "geojson", data: emptyFC() });
    map.addLayer({
      id: "roads-base-line", type: "line", source: "roads-base",
      layout: { "visibility": useSimStore.getState().showHeatmap ? "visible" : "none" },
      paint: { "line-color": "#22C55E", "line-width": 1.5, "line-opacity": 0.22 },
    });

    // ── Heatmap: active traffic overlay (green → red by vehicle density) ──
    map.addSource("heatmap", { type: "geojson", data: emptyFC() });
    map.addLayer({
      id: "heatmap-lines", type: "line", source: "heatmap",
      layout: { "visibility": useSimStore.getState().showHeatmap ? "visible" : "none" },
      paint: {
        "line-color": ["interpolate", ["linear"], ["coalesce", ["get", "count"], 1],
          1, "#22C55E", 2, "#F59E0B", 4, "#F97316", 8, "#EF4444"],
        "line-width": 2.5, "line-opacity": 0.85,
      },
    });

    // ── Vehicles ──────────────────────────────────────────────────────────
    map.addSource("vehicles", { type: "geojson", data: emptyFC() });
    map.addLayer({
      id: "vehicles-halo", type: "circle", source: "vehicles",
      paint: { "circle-radius": 9, "circle-color": "#E8622A", "circle-opacity": 0.18, "circle-blur": 1.0 },
    });
    map.addLayer({
      id: "vehicles-core", type: "circle", source: "vehicles",
      paint: { "circle-radius": 3.5, "circle-color": "#E8622A", "circle-opacity": 0.92 },
    });

    // ── Route ─────────────────────────────────────────────────────────────
    map.addSource("route", { type: "geojson", data: emptyFC() });
    map.addLayer({
      id: "route-line", type: "line", source: "route",
      paint: { "line-color": "#4A6FA5", "line-width": 3.5, "line-opacity": 0.9 },
    });

    // ── Blocked roads ─────────────────────────────────────────────────────
    map.addSource("blocked-roads", { type: "geojson", data: emptyFC() });
    map.addLayer({
      id: "blocked-roads-line", type: "line", source: "blocked-roads",
      paint: { "line-color": "#EF4444", "line-width": 5, "line-opacity": 0.9, "line-dasharray": [3, 2] },
    });
  }

  // ── Re-apply data after a style reload ────────────────────────────────────
  function restoreData(map: maplibregl.Map) {
    const state = useSimStore.getState();
    if (state.allRoadsFC && state.showHeatmap) {
      (map.getSource("roads-base") as GeoJSONSource | undefined)
        ?.setData(state.allRoadsFC as Parameters<GeoJSONSource["setData"]>[0]);
    }
    if (state.heatmapData.length > 0) {
      (map.getSource("heatmap") as GeoJSONSource | undefined)?.setData(heatmapFC(state.heatmapData));
    }
    if (state.routePath && state.routePath.length >= 2) {
      (map.getSource("route") as GeoJSONSource | undefined)?.setData(routeFC(state.routePath));
    }
    if (state.blockedRoads.length > 0) {
      (map.getSource("blocked-roads") as GeoJSONSource | undefined)?.setData(blockedFC(state.blockedRoads));
    }
  }

  // ── rAF loop: vehicle positions ───────────────────────────────────────────
  function startTick(map: maplibregl.Map) {
    const tick = () => {
      if (readyRef.current) {
        const src = map.getSource("vehicles") as GeoJSONSource | undefined;
        if (src) {
          src.setData({
            type: "FeatureCollection",
            features: vehiclesRef.current.map(v => ({
              type:       "Feature",
              geometry:   { type: "Point", coordinates: [v.lon, v.lat] },
              properties: { vid: v.id },
            })),
          });
        }
      }
      rafRef.current = requestAnimationFrame(tick);
    };
    rafRef.current = requestAnimationFrame(tick);
  }

  // ── Create a map at a given style ─────────────────────────────────────────
  function mountMap(isDark: boolean, center?: maplibregl.LngLatLike, zoom?: number, pitch?: number, bearing?: number) {
    if (!containerRef.current) return;
    const map = new maplibregl.Map({
      container: containerRef.current,
      style:     isDark ? DARK_STYLE : LIGHT_STYLE,
      center:    center  ?? [-73.985, 40.758],
      zoom:      zoom    ?? 13,
      pitch:     pitch   ?? 45,
      bearing:   bearing ?? -10,
      antialias: true,
    });
    map.addControl(new maplibregl.NavigationControl({ showCompass: true }), "top-right");
    map.on("styleimagemissing", (e) => {
      map.addImage(e.id, { width: 1, height: 1, data: new Uint8Array(4) });
    });
    map.on("click", e => onClickRef.current?.(e.lngLat.lat, e.lngLat.lng));
    map.on("load", () => {
      setupLayers(map);
      restoreData(map);
      readyRef.current = true;
      startTick(map);
    });
    mapRef.current = map;
  }

  // ── Init ──────────────────────────────────────────────────────────────────
  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;
    mountMap(useSimStore.getState().isDarkMode);
    return () => {
      cancelAnimationFrame(rafRef.current);
      if (routeAnimRef.current) clearInterval(routeAnimRef.current);
      readyRef.current = false;
      mapRef.current?.remove();
      mapRef.current = null;
    };
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // ── Theme switch ──────────────────────────────────────────────────────────
  useEffect(() => {
    if (!themeInitRef.current) { themeInitRef.current = true; return; }
    const old = mapRef.current;
    const center  = old?.getCenter();
    const zoom    = old?.getZoom();
    const pitch   = old?.getPitch();
    const bearing = old?.getBearing();
    cancelAnimationFrame(rafRef.current);
    if (routeAnimRef.current) { clearInterval(routeAnimRef.current); routeAnimRef.current = null; }
    readyRef.current = false;
    old?.remove();
    mapRef.current = null;
    mountMap(isDarkMode, center, zoom, pitch, bearing);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isDarkMode]);

  // ── Route: animate drawing the path when it first arrives ─────────────────
  useEffect(() => {
    if (routeAnimRef.current) { clearInterval(routeAnimRef.current); routeAnimRef.current = null; }
    const map = mapRef.current;
    if (!map || !readyRef.current) return;
    const src = map.getSource("route") as GeoJSONSource | undefined;
    if (!src) return;

    if (!routePath || routePath.length < 2) { src.setData(emptyFC()); return; }

    // Animate: reveal the path point-by-point over ~500 ms
    let revealed = 2;
    const total  = routePath.length;
    const step   = Math.max(1, Math.ceil(total / 30)); // ~30 frames
    src.setData(routeFC(routePath.slice(0, revealed)));

    routeAnimRef.current = setInterval(() => {
      revealed = Math.min(revealed + step, total);
      const m = mapRef.current;
      if (!m || !readyRef.current) return;
      (m.getSource("route") as GeoJSONSource | undefined)?.setData(routeFC(routePath.slice(0, revealed)));
      if (revealed >= total) { clearInterval(routeAnimRef.current!); routeAnimRef.current = null; }
    }, 16);
  }, [routePath]);

  // ── Heatmap: all-roads base layer ─────────────────────────────────────────
  useEffect(() => {
    if (!mapRef.current || !readyRef.current) return;
    const src = mapRef.current.getSource("roads-base") as GeoJSONSource | undefined;
    if (!src) return;
    if (allRoadsFC && showHeatmap) {
      src.setData(allRoadsFC as Parameters<GeoJSONSource["setData"]>[0]);
    } else {
      src.setData(emptyFC());
    }
  }, [allRoadsFC, showHeatmap]);

  // ── Heatmap: live traffic overlay ─────────────────────────────────────────
  useEffect(() => {
    if (!mapRef.current || !readyRef.current) return;
    const src = mapRef.current.getSource("heatmap") as GeoJSONSource | undefined;
    if (!src) return;
    src.setData(heatmapData.length > 0 ? heatmapFC(heatmapData) : emptyFC());
  }, [heatmapData]);

  // ── Heatmap visibility toggle ─────────────────────────────────────────────
  useEffect(() => {
    if (!mapRef.current || !readyRef.current) return;
    const vis = showHeatmap ? "visible" : "none";
    try {
      mapRef.current.setLayoutProperty("roads-base-line", "visibility", vis);
      mapRef.current.setLayoutProperty("heatmap-lines",   "visibility", vis);
    } catch { /* layers may not exist during map recreation */ }

    // Clear road network when heatmap is turned off
    if (!showHeatmap) {
      (mapRef.current.getSource("roads-base") as GeoJSONSource | undefined)?.setData(emptyFC());
    }
  }, [showHeatmap]);

  // ── Blocked roads ─────────────────────────────────────────────────────────
  useEffect(() => {
    if (!mapRef.current || !readyRef.current) return;
    const src = mapRef.current.getSource("blocked-roads") as GeoJSONSource | undefined;
    if (!src) return;
    src.setData(blockedRoads.length > 0 ? blockedFC(blockedRoads) : emptyFC());
  }, [blockedRoads]);

  return <div ref={containerRef} style={{ width: "100%", height: "100%" }} />;
}

// ── GeoJSON helpers ───────────────────────────────────────────────────────────

const emptyFC = () => ({ type: "FeatureCollection" as const, features: [] as never[] });

function routeFC(path: number[][]) {
  return {
    type: "FeatureCollection" as const,
    features: [{
      type: "Feature" as const,
      geometry: { type: "LineString" as const, coordinates: path.map(p => [p[1], p[0]]) },
      properties: {},
    }],
  };
}

function heatmapFC(edges: HeatmapEdge[]) {
  return {
    type: "FeatureCollection" as const,
    features: edges.map(e => ({
      type:       "Feature" as const,
      geometry:   { type: "LineString" as const, coordinates: [[e.fromLon, e.fromLat], [e.toLon, e.toLat]] },
      properties: { count: e.count },
    })),
  };
}

function blockedFC(roads: BlockedRoad[]) {
  return {
    type: "FeatureCollection" as const,
    features: roads.map(r => ({
      type:       "Feature" as const,
      geometry:   { type: "LineString" as const, coordinates: [[r.fromLon, r.fromLat], [r.toLon, r.toLat]] },
      properties: { edgeId: r.edgeId },
    })),
  };
}

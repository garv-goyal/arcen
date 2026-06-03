"use client";

import dynamic from "next/dynamic";
import { useEffect } from "react";
import { useSimStore } from "@/lib/store";
import { useSimulation } from "@/lib/useSimulation";

const ArcenMap = dynamic(() => import("@/components/ArcenMap"), {
  ssr: false,
  loading: () => (
    <div style={{
      width: "100%", height: "100%",
      display: "flex", alignItems: "center", justifyContent: "center",
      background: "var(--bg-base)", color: "var(--text-muted)", fontSize: 13,
    }}>
      Loading map…
    </div>
  ),
});

const Sidebar = dynamic(() => import("@/components/Sidebar"), {
  ssr: false,
  loading: () => (
    <div style={{ width: 272, flexShrink: 0, background: "var(--bg-surface)", borderRight: "1px solid var(--border)" }} />
  ),
});

export default function HomePage() {
  const { vehicleCount, fps, connected, fromPoint, toPoint } = useSimStore();
  const { clearRoute, toggleDarkMode, isDarkMode, roadBlockingMode } = useSimStore();
  const { fetchRoute, runBenchmark, blockRoad } = useSimulation();

  // Sync dark mode from localStorage on mount (layout script sets the class, store needs to match)
  useEffect(() => {
    try {
      if (localStorage.getItem("arcen-theme") === "dark") {
        useSimStore.getState().setDarkMode(true);
      }
    } catch {}
  }, []);

  const handleMapClick = async (lat: number, lon: number) => {
    const state = useSimStore.getState();

    if (state.roadBlockingMode) {
      await blockRoad(lat, lon);
      return;
    }

    if (!state.fromPoint) {
      state.setFromPoint([lat, lon]);
    } else if (!state.toPoint) {
      state.setToPoint([lat, lon]);
      const from = state.fromPoint;
      const result = await fetchRoute(from[0], from[1], lat, lon, "astar");
      if (result?.found) {
        runBenchmark(from[0], from[1], lat, lon);
      }
    } else {
      clearRoute();
      useSimStore.getState().setFromPoint([lat, lon]);
    }
  };

  return (
    <div style={{
      display: "flex", flexDirection: "column",
      height: "100vh", background: "var(--bg-base)", overflow: "hidden",
    }}>

      {/* ── Top nav bar ──────────────────────────────────────────────────── */}
      <header style={{
        display: "flex", alignItems: "center", justifyContent: "space-between",
        padding: "0 20px", height: 50, flexShrink: 0,
        background: "var(--bg-surface)",
        borderBottom: "1px solid var(--border)",
        boxShadow: "var(--shadow-sm)",
        zIndex: 10,
      }}>
        {/* Logo + wordmark */}
        <div style={{ display: "flex", alignItems: "center", gap: 10 }}>

          {/* Route icon */}
          <svg width="28" height="28" viewBox="0 0 28 28" fill="none" style={{ flexShrink: 0 }}>
            <circle cx="6" cy="22" r="3" fill="var(--accent)" />
            <path d="M6 22 C6 10 14 6 22 6" stroke="var(--accent)" strokeWidth="2.5" strokeLinecap="round" fill="none" />
            <circle cx="22" cy="6" r="4" fill="none" stroke="var(--accent)" strokeWidth="2" />
            <circle cx="22" cy="6" r="1.8" fill="var(--accent)" />
          </svg>

          {/* Wordmark */}
          <div style={{ display: "flex", alignItems: "baseline", lineHeight: 1 }}>
            <span style={{ fontSize: 18, fontWeight: 300, letterSpacing: "-0.02em", color: "var(--text-primary)" }}>
              Arc
            </span>
            <span style={{ fontSize: 18, fontWeight: 800, letterSpacing: "-0.04em", color: "var(--accent)" }}>
              en
            </span>
          </div>

          {/* Divider + tagline */}
          <div style={{ width: 1, height: 14, background: "var(--border)", margin: "0 4px" }} />
          <span style={{ fontSize: 12, color: "var(--text-muted)" }}>Real-time routing engine</span>

        </div>

        {/* Right side: pills + theme toggle */}
        <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
          <span className="pill">
            <span className="status-dot" style={{ background: "var(--green)" }} />
            {vehicleCount.toLocaleString()} vehicles
          </span>
          <span className="pill">
            <span style={{ color: fps >= 25 ? "var(--green)" : "var(--amber)", fontWeight: 600 }}>{fps}</span>
            &nbsp;fps
          </span>
          <span className="pill">
            <span className="status-dot" style={{ background: connected ? "var(--green)" : "var(--red)" }} />
            {connected ? "Live" : "Offline"}
          </span>

          {/* Theme toggle */}
          <button
            onClick={toggleDarkMode}
            title={isDarkMode ? "Switch to light mode" : "Switch to dark mode"}
            style={{
              width: 34, height: 34, borderRadius: 8,
              display: "flex", alignItems: "center", justifyContent: "center",
              background: "var(--bg-elevated)",
              border: "1px solid var(--border)",
              cursor: "pointer", color: "var(--text-secondary)",
              transition: "all 0.14s",
            }}
          >
            {isDarkMode ? (
              /* Sun icon */
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="12" cy="12" r="5"/>
                <line x1="12" y1="1" x2="12" y2="3"/>
                <line x1="12" y1="21" x2="12" y2="23"/>
                <line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/>
                <line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/>
                <line x1="1" y1="12" x2="3" y2="12"/>
                <line x1="21" y1="12" x2="23" y2="12"/>
                <line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/>
                <line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/>
              </svg>
            ) : (
              /* Moon icon */
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>
              </svg>
            )}
          </button>
        </div>
      </header>

      {/* ── Main content ─────────────────────────────────────────────────── */}
      <div style={{ display: "flex", flex: 1, overflow: "hidden" }}>
        <Sidebar />
        <div style={{ flex: 1, position: "relative", overflow: "hidden" }}>
          <ArcenMap onMapClick={handleMapClick} />

          {/* Context hint */}
          {roadBlockingMode && (
            <MapHint accent="var(--red)">
              🚧 Road-block mode: click a road to block it
            </MapHint>
          )}
          {!roadBlockingMode && !fromPoint && (
            <MapHint accent="var(--accent)">
              Click the map to set a route origin
            </MapHint>
          )}
          {!roadBlockingMode && fromPoint && !toPoint && (
            <MapHint accent="var(--info)">
              Click a destination: route + benchmark will run automatically
            </MapHint>
          )}
        </div>
      </div>
    </div>
  );
}

// ── Map hint overlay ──────────────────────────────────────────────────────────

function MapHint({ accent, children }: { accent: string; children: React.ReactNode }) {
  return (
    <div style={{
      position: "absolute", bottom: 22, left: "50%", transform: "translateX(-50%)",
      padding: "8px 18px", borderRadius: 20,
      background: "var(--bg-surface)",
      border: `1px solid ${accent}44`,
      boxShadow: "var(--shadow-md)",
      fontSize: 13, color: "var(--text-secondary)",
      pointerEvents: "none", whiteSpace: "nowrap",
    }}>
      {children}
    </div>
  );
}

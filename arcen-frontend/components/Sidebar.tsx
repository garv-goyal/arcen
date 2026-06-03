"use client";

import { useSimStore } from "@/lib/store";
import { useSimulation } from "@/lib/useSimulation";
import { useState, useEffect, useRef } from "react";

function AnimatedCounter({ value, style }: { value: number; style?: React.CSSProperties }) {
  const [display, setDisplay] = useState(value);
  const prevRef = useRef(value);

  useEffect(() => {
    const start = prevRef.current;
    const end   = value;
    if (start === end) return;
    const startTime = performance.now();
    const step = (now: number) => {
      const t = Math.min((now - startTime) / 400, 1);
      const eased = 1 - Math.pow(1 - t, 3);
      setDisplay(Math.round(start + (end - start) * eased));
      if (t < 1) requestAnimationFrame(step);
      else prevRef.current = value;
    };
    requestAnimationFrame(step);
  }, [value]);

  return <span style={style}>{display.toLocaleString()}</span>;
}

function SectionLabel({ children }: { children: React.ReactNode }) {
  return (
    <div style={{
      fontSize: 11, fontWeight: 600, color: "var(--text-muted)",
      letterSpacing: "0.08em", textTransform: "uppercase", marginBottom: 10,
    }}>
      {children}
    </div>
  );
}

function Section({ children }: { children: React.ReactNode }) {
  return <div style={{ padding: "14px 16px" }}>{children}</div>;
}

export default function Sidebar() {
  const {
    connected, vehicleCount, fps, running,
    targetCount, setTargetCount,
    benchmarkResults, benchmarkLoading,
    fromPoint, toPoint, clearRoute,
    showHeatmap, setShowHeatmap,
    roadBlockingMode, blockedRoads, setRoadBlockingMode,
  } = useSimStore();

  const { start, pause, clearAll, spawnNow, setTarget, fetchHeatmap, fetchAllRoads, unblockRoad } = useSimulation();
  const [sliderVal, setSliderVal] = useState(targetCount);

  useEffect(() => { setSliderVal(targetCount); }, [targetCount]);

  useEffect(() => {
    if (!showHeatmap) return;
    fetchAllRoads();
    fetchHeatmap();
    const id = setInterval(fetchHeatmap, 3000);
    return () => clearInterval(id);
  }, [showHeatmap, fetchHeatmap, fetchAllRoads]);

  const handleSlider = (e: React.ChangeEvent<HTMLInputElement>) => {
    const v = parseInt(e.target.value);
    setSliderVal(v);
    setTargetCount(v);
    setTarget(v);
    e.target.style.setProperty("--slider-pct", `${(v / 500) * 100}%`);
  };

  const maxNodes = benchmarkResults
    ? Math.max(...benchmarkResults.map(r => r.nodesExplored))
    : 0;

  return (
    <aside style={{
      width: 272,
      height: "100%",
      display: "flex",
      flexDirection: "column",
      overflowY: "auto",
      flexShrink: 0,
      background: "var(--bg-surface)",
      borderRight: "1px solid var(--border)",
    }}>

      {/* ── Connection status ─────────────────────────────────────────── */}
      <Section>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
          <div style={{ display: "flex", alignItems: "center", gap: 7 }}>
            <span className="status-dot" style={{ background: connected ? "var(--green)" : "var(--red)" }} />
            <span style={{ fontSize: 13, fontWeight: 500, color: connected ? "var(--green)" : "var(--red)" }}>
              {connected ? "Connected" : "Disconnected"}
            </span>
          </div>
          <span style={{ fontSize: 12, color: "var(--text-muted)" }}>
            {running ? "Running" : "Paused"}
          </span>
        </div>
      </Section>

      <hr className="divider" />

      {/* ── Live metrics ─────────────────────────────────────────────── */}
      <Section>
        <SectionLabel>Live Traffic</SectionLabel>
        <div style={{ display: "flex", alignItems: "flex-end", gap: 6, marginBottom: 12 }}>
          <AnimatedCounter
            value={vehicleCount}
            style={{ fontSize: 40, fontWeight: 700, lineHeight: 1, color: "var(--text-primary)" }}
          />
          <span style={{ fontSize: 13, color: "var(--text-muted)", marginBottom: 5 }}>vehicles</span>
        </div>
        <div style={{ display: "flex", gap: 20 }}>
          <div>
            <div style={{ fontSize: 11, color: "var(--text-muted)", marginBottom: 2 }}>FPS</div>
            <div style={{ fontSize: 16, fontWeight: 600, color: fps >= 25 ? "var(--green)" : "var(--amber)" }}>
              {fps}
            </div>
          </div>
          <div>
            <div style={{ fontSize: 11, color: "var(--text-muted)", marginBottom: 2 }}>Target</div>
            <div style={{ fontSize: 16, fontWeight: 600, color: "var(--text-secondary)" }}>{sliderVal}</div>
          </div>
        </div>
      </Section>

      <hr className="divider" />

      {/* ── Spawn target ─────────────────────────────────────────────── */}
      <Section>
        <SectionLabel>Spawn Target</SectionLabel>
        <input
          type="range" min={0} max={500} step={10}
          value={sliderVal}
          onChange={handleSlider}
          style={{ "--slider-pct": `${(sliderVal / 500) * 100}%` } as React.CSSProperties}
        />
        <div style={{ display: "flex", gap: 5, marginTop: 10, flexWrap: "wrap" }}>
          {[50, 100, 200, 500].map(n => (
            <button
              key={n}
              className="btn btn-secondary"
              style={{ flex: 1, fontSize: 12, padding: "5px 4px" }}
              onClick={() => { setSliderVal(n); setTargetCount(n); setTarget(n); }}
            >
              {n}
            </button>
          ))}
        </div>
        <div style={{ display: "flex", gap: 6, marginTop: 8 }}>
          <button className="btn btn-primary" style={{ flex: 1, fontSize: 13 }} onClick={running ? pause : start}>
            {running ? "Pause" : "Start"}
          </button>
          <button
            className="btn btn-danger"
            style={{ fontSize: 13, padding: "7px 12px" }}
            onClick={() => { clearAll(); setTarget(0); setTargetCount(0); setSliderVal(0); }}
          >
            Clear
          </button>
        </div>
      </Section>

      <hr className="divider" />

      {/* ── Instant spawn ────────────────────────────────────────────── */}
      <Section>
        <SectionLabel>Instant Spawn</SectionLabel>
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 6 }}>
          {[10, 25, 50, 100].map(n => (
            <button
              key={n}
              className="btn btn-secondary"
              style={{ fontSize: 12 }}
              onClick={() => spawnNow(n)}
            >
              +{n} vehicles
            </button>
          ))}
        </div>
      </Section>

      <hr className="divider" />

      {/* ── Route planner ────────────────────────────────────────────── */}
      <Section>
        <SectionLabel>Route Planner</SectionLabel>
        <div style={{ fontSize: 11, color: "var(--text-muted)", marginBottom: 10, lineHeight: 1.6 }}>
          Click two points on the map. The route and a 3-algorithm comparison appear automatically.
        </div>
        <div style={{ display: "flex", flexDirection: "column", gap: 8, marginBottom: 10 }}>
          <RoutePoint color="var(--accent)" label="From" point={fromPoint} placeholder="Click map to set origin" />
          <RoutePoint color="var(--info)"   label="To"   point={toPoint}   placeholder="Click map to set destination" />
        </div>
        {(fromPoint || toPoint) && (
          <button className="btn btn-secondary" style={{ fontSize: 12, width: "100%" }} onClick={clearRoute}>
            Clear route
          </button>
        )}
      </Section>

      {/* ── Algorithm race results ────────────────────────────────────── */}
      {(benchmarkLoading || benchmarkResults) && (
        <>
          <hr className="divider" />
          <Section>
            <SectionLabel>Algorithm Race</SectionLabel>
            {benchmarkLoading ? (
              <div style={{ textAlign: "center", color: "var(--text-muted)", fontSize: 13, padding: "4px 0" }}>
                Computing…
              </div>
            ) : (
              <>
                <div style={{
                  fontSize: 11, color: "var(--text-muted)", marginBottom: 12,
                  lineHeight: 1.6, padding: "7px 9px",
                  background: "var(--bg-elevated)", borderRadius: 6,
                }}>
                  All 3 find the <strong style={{ color: "var(--text-secondary)" }}>exact same route.</strong>{" "}
                  The race shows how many road intersections each algorithm had to check before finding it.
                  Fewer intersections checked means a smarter search.
                </div>

                {/* Bar chart: intersections checked */}
                {(() => {
                  const dijkstraNodes = benchmarkResults!.find(r => r.algorithm === "Dijkstra")?.nodesExplored ?? 1;
                  const colors = ["var(--amber)", "var(--accent)", "var(--info)"];
                  return (
                    <div style={{ marginBottom: 14 }}>
                      <div style={{ fontSize: 11, color: "var(--text-muted)", marginBottom: 8 }}>
                        Intersections checked (fewer is a smarter search)
                      </div>
                      {benchmarkResults!.map((r, i) => {
                        const pct   = maxNodes > 0 ? (r.nodesExplored / maxNodes) * 100 : 0;
                        const color = colors[i] ?? "var(--text-secondary)";
                        const ratio = r.algorithm !== "Dijkstra" && dijkstraNodes > 0
                          ? Math.round(dijkstraNodes / Math.max(r.nodesExplored, 1))
                          : null;
                        return (
                          <div key={r.algorithm} style={{ marginBottom: 9 }}>
                            <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                              <span style={{ fontSize: 12, color: "var(--text-secondary)" }}>{r.algorithm}</span>
                              <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                                {ratio !== null && ratio > 1 && (
                                  <span style={{
                                    fontSize: 10, color: "var(--green)", fontWeight: 600,
                                    background: "rgba(34,197,94,0.1)", borderRadius: 4, padding: "1px 5px",
                                  }}>
                                    {ratio}x faster
                                  </span>
                                )}
                                <span style={{ fontSize: 12, color, fontWeight: 600 }}>
                                  {r.nodesExplored.toLocaleString()}
                                </span>
                              </div>
                            </div>
                            <div style={{ height: 4, background: "var(--bg-elevated)", borderRadius: 2, overflow: "hidden" }}>
                              <div style={{
                                height: "100%", width: `${pct}%`, background: color, borderRadius: 2,
                                transition: "width 0.5s cubic-bezier(0.34,1.56,0.64,1)",
                              }} />
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  );
                })()}

                {/* Compute time */}
                <div style={{ fontSize: 11, color: "var(--text-muted)", marginBottom: 6 }}>Compute time</div>
                {benchmarkResults!.map((r, i) => {
                  const colors = ["var(--amber)", "var(--accent)", "var(--info)"];
                  return (
                    <div key={r.algorithm} style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                      <span style={{ fontSize: 12, color: "var(--text-secondary)" }}>{r.algorithm}</span>
                      <span style={{ fontSize: 12, color: colors[i] ?? "var(--text-secondary)", fontWeight: 600 }}>
                        {r.computeTimeMs}
                      </span>
                    </div>
                  );
                })}
              </>
            )}
          </Section>
        </>
      )}

      <hr className="divider" />

      {/* ── Traffic heatmap ───────────────────────────────────────────── */}
      <Section>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
          <div>
            <div style={{ fontSize: 13, fontWeight: 500, color: "var(--text-primary)" }}>Traffic Heatmap</div>
            <div style={{ fontSize: 11, color: "var(--text-muted)", marginTop: 2 }}>
              Color roads by live vehicle density
            </div>
          </div>
          <label className="toggle">
            <input type="checkbox" checked={showHeatmap} onChange={e => setShowHeatmap(e.target.checked)} />
            <span className="toggle-track" />
            <span className="toggle-thumb" />
          </label>
        </div>
        {showHeatmap && (
          <div style={{ marginTop: 10 }}>
            <div style={{ display: "flex", gap: 4, alignItems: "center", marginBottom: 5 }}>
              <HeatDot color="#22C55E" label="Low" />
              <div style={{ flex: 1, height: 4, borderRadius: 2, background: "linear-gradient(to right, #22C55E, #F59E0B, #F97316, #EF4444)" }} />
              <HeatDot color="#EF4444" label="High" />
            </div>
            <div style={{ fontSize: 11, color: "var(--text-muted)" }}>
              All roads shown in green. Active roads color by vehicle count. Updates every 3s.
            </div>
          </div>
        )}
      </Section>

      <hr className="divider" />

      {/* ── Road blocking ─────────────────────────────────────────────── */}
      <Section>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
          <div>
            <div style={{ fontSize: 13, fontWeight: 500, color: "var(--text-primary)" }}>Block Roads</div>
            <div style={{ fontSize: 11, color: "var(--text-muted)", marginTop: 2 }}>
              {roadBlockingMode ? "Click a road on the map to block it" : "Simulate road incidents"}
            </div>
          </div>
          <label className="toggle">
            <input type="checkbox" checked={roadBlockingMode} onChange={e => setRoadBlockingMode(e.target.checked)} />
            <span className="toggle-track" />
            <span className="toggle-thumb" />
          </label>
        </div>

        {blockedRoads.length > 0 && (
          <div style={{ display: "flex", flexDirection: "column", gap: 5, marginTop: 10 }}>
            {blockedRoads.map(road => (
              <div key={road.edgeId} style={{
                display: "flex", alignItems: "center", justifyContent: "space-between",
                padding: "7px 10px", borderRadius: 7,
                background: "rgba(239,68,68,0.07)",
                border: "1px solid rgba(239,68,68,0.18)",
              }}>
                <div>
                  <div style={{ fontSize: 12, color: "var(--red)", fontWeight: 500 }}>
                    Road #{road.edgeId}
                  </div>
                  <div style={{ fontSize: 11, color: "var(--text-muted)", marginTop: 1 }}>
                    {road.fromLat.toFixed(4)}, {road.fromLon.toFixed(4)}
                  </div>
                </div>
                <button
                  className="btn btn-secondary"
                  style={{ fontSize: 11, padding: "4px 8px", flexShrink: 0 }}
                  onClick={() => unblockRoad(road.edgeId)}
                >
                  Unblock
                </button>
              </div>
            ))}
          </div>
        )}
      </Section>

    </aside>
  );
}

// ── Helpers ───────────────────────────────────────────────────────────────────

function RoutePoint({ color, label, point, placeholder }: {
  color: string; label: string;
  point: [number, number] | null; placeholder: string;
}) {
  return (
    <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
      <span style={{ width: 8, height: 8, borderRadius: "50%", background: color, flexShrink: 0 }} />
      <div style={{ flex: 1, minWidth: 0 }}>
        <span style={{ fontSize: 10, color: "var(--text-muted)", letterSpacing: "0.06em", textTransform: "uppercase" }}>
          {label}
        </span>
        <div style={{ fontSize: 12, color: point ? "var(--text-primary)" : "var(--text-muted)", marginTop: 1, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
          {point ? `${point[0].toFixed(4)}, ${point[1].toFixed(4)}` : placeholder}
        </div>
      </div>
    </div>
  );
}

function HeatDot({ color, label }: { color: string; label: string }) {
  return (
    <div style={{ display: "flex", alignItems: "center", gap: 3 }}>
      <span style={{ width: 8, height: 8, borderRadius: 2, background: color, display: "inline-block" }} />
      <span style={{ fontSize: 10, color: "var(--text-muted)" }}>{label}</span>
    </div>
  );
}

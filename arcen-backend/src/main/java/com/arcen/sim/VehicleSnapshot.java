package com.arcen.sim;

/**
 * Immutable snapshot of a single vehicle's state at one simulation tick.
 *
 * This is what gets serialised to JSON and broadcast over WebSockets
 * to every connected frontend client 30 times per second.
 *
 * Field names are deliberately short to minimise payload size:
 *   id       – unique vehicle identifier
 *   lat      – current latitude (decimal degrees)
 *   lon      – current longitude (decimal degrees)
 *   heading  – compass bearing in degrees [0, 360): 0=N, 90=E, 180=S, 270=W
 */
public record VehicleSnapshot(int id, double lat, double lon, double heading) {}

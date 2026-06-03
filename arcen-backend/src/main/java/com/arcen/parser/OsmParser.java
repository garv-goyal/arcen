package com.arcen.parser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * High-performance OpenStreetMap XML parser using Java's StAX API.
 *
 * WHY StAX (not DOM / SAX)?
 * ─────────────────────────
 * • DOM loads the entire XML tree into memory — a 100 MB .osm file would
 *   allocate ~800 MB of objects. Completely impractical.
 * • SAX uses callbacks and is event-driven, but requires the caller to
 *   manage a complex state machine manually.
 * • StAX (Streaming API for XML) gives us a pull-based cursor model:
 *   we ask for the next event. This is cleaner than SAX and far more
 *   memory-efficient than DOM. For multi-hundred-MB map files, StAX is
 *   the correct choice.
 *
 * PARSING STRATEGY (two-phase):
 * ──────────────────────────────
 * Phase A – Node collection:
 *   Scan the file once, storing every <node> element in a HashMap
 *   keyed by its OSM ID. Coordinates are stored as raw doubles.
 *
 * Phase B – Way extraction (same pass, different element):
 *   For each <way>, collect its child <nd ref="..."/> IDs into a list.
 *   Read <tag> children for "highway", "oneway", "maxspeed", "name".
 *   If the way has a driveable highway value, keep it; otherwise discard.
 *
 * This single-pass approach minimises file I/O and keeps memory usage
 * proportional to the number of nodes and driveable ways only.
 */
@Component
public class OsmParser {

    private static final Logger log = LoggerFactory.getLogger(OsmParser.class);

    // ── Default speed limits (km/h) when maxspeed tag is absent ───────────
    private static final Map<String, Integer> DEFAULT_SPEEDS = Map.ofEntries(
            Map.entry("motorway",      110),
            Map.entry("motorway_link",  60),
            Map.entry("trunk",          90),
            Map.entry("trunk_link",     60),
            Map.entry("primary",        60),
            Map.entry("primary_link",   50),
            Map.entry("secondary",      50),
            Map.entry("secondary_link", 40),
            Map.entry("tertiary",       40),
            Map.entry("tertiary_link",  30),
            Map.entry("unclassified",   30),
            Map.entry("residential",    30),
            Map.entry("living_street",  10),
            Map.entry("service",        20)
    );

    /**
     * Parse an OSM XML file from a {@link File} reference.
     *
     * @param osmFile the .osm XML file to parse
     * @return a {@link ParsedOsmData} containing nodes and driveable ways
     * @throws IOException        if the file cannot be read
     * @throws XMLStreamException if the XML is malformed
     */
    public ParsedOsmData parse(File osmFile)
            throws IOException, XMLStreamException {
        log.info("Parsing OSM file: {} ({} MB)",
                osmFile.getName(),
                "%.2f".formatted(osmFile.length() / 1_048_576.0));
        try (InputStream in = new BufferedInputStream(
                new FileInputStream(osmFile), 256 * 1024)) {
            return doParse(in, osmFile.length());
        }
    }

    /**
     * Parse an OSM XML file from a resource name on the classpath.
     * Useful for unit tests (place small .osm files under src/test/resources).
     *
     * @param resourcePath classpath-relative path, e.g. "/test-map.osm"
     * @return a {@link ParsedOsmData} containing nodes and driveable ways
     */
    public ParsedOsmData parseResource(String resourcePath)
            throws IOException, XMLStreamException {
        InputStream raw = getClass().getResourceAsStream(resourcePath);
        if (raw == null) {
            throw new FileNotFoundException(
                    "Classpath resource not found: " + resourcePath);
        }
        log.info("Parsing OSM resource: {}", resourcePath);
        try (InputStream in = new BufferedInputStream(raw, 64 * 1024)) {
            return doParse(in, -1);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // INTERNAL IMPLEMENTATION
    // ─────────────────────────────────────────────────────────────────────────

    private ParsedOsmData doParse(InputStream in, long fileSizeBytes)
            throws XMLStreamException {

        long startMs = System.currentTimeMillis();

        // Pre-allocate collections. For a typical city extract, a few hundred
        // thousand nodes and tens of thousands of ways are expected.
        Map<Long, OsmNode> nodes      = new HashMap<>(128_000);
        List<OsmWay>       ways       = new ArrayList<>(16_000);

        int totalNodes = 0;
        int totalWays  = 0;
        int skipped    = 0;

        XMLInputFactory factory = XMLInputFactory.newInstance();
        // Disable DTD fetching for security and speed
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        XMLStreamReader reader = factory.createXMLStreamReader(in);

        // ── State variables for way parsing ────────────────────────────────
        boolean inWay        = false;
        long    wayId        = 0;
        List<Long> wayRefs   = null;
        String  wayHighway   = "";
        boolean wayOneway    = false;
        int     waySpeed     = 0;
        String  wayName      = "";

        while (reader.hasNext()) {
            int event = reader.next();

            if (event == XMLStreamConstants.START_ELEMENT) {
                String tag = reader.getLocalName();

                switch (tag) {
                    case "node" -> {
                        totalNodes++;
                        OsmNode node = parseNode(reader);
                        if (node != null) {
                            nodes.put(node.id(), node);
                        }
                    }

                    case "way" -> {
                        inWay      = true;
                        wayId      = longAttr(reader, "id");
                        wayRefs    = new ArrayList<>();
                        wayHighway = "";
                        wayOneway  = false;
                        waySpeed   = 0;
                        wayName    = "";
                        totalWays++;
                    }

                    case "nd" -> {
                        // Child of <way> — a node reference
                        if (inWay) {
                            long ref = longAttr(reader, "ref");
                            if (ref != 0) wayRefs.add(ref);
                        }
                    }

                    case "tag" -> {
                        if (inWay) {
                            String k = reader.getAttributeValue(null, "k");
                            String v = reader.getAttributeValue(null, "v");
                            if (k != null && v != null) {
                                switch (k) {
                                    case "highway"  -> wayHighway = v.trim().toLowerCase();
                                    case "oneway"   -> wayOneway  = parseOneway(v);
                                    case "maxspeed" -> waySpeed   = parseMaxSpeed(v);
                                    case "name"     -> wayName    = v;
                                }
                            }
                        }
                    }
                }

            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if ("way".equals(reader.getLocalName()) && inWay) {
                    inWay = false;
                    OsmWay way = buildWay(wayId, wayRefs, wayHighway,
                            wayOneway, waySpeed, wayName);
                    if (way.isDriveable() && way.nodeRefs().size() >= 2) {
                        // Fill in default speed if not explicitly tagged
                        if (way.maxSpeedKph() == 0) {
                            int defaultSpeed =
                                    DEFAULT_SPEEDS.getOrDefault(way.highway(), 30);
                            way = new OsmWay(way.id(), way.nodeRefs(), way.highway(),
                                    way.oneway(), defaultSpeed, way.name());
                        }
                        ways.add(way);
                    } else {
                        skipped++;
                    }
                }
            }
        }

        reader.close();

        long elapsed = System.currentTimeMillis() - startMs;
        ParsedOsmData.Stats stats = new ParsedOsmData.Stats(
                totalNodes, totalWays, ways.size(), skipped, elapsed);

        log.info("Parse complete – {}", stats);
        return new ParsedOsmData(nodes, ways, stats);
    }

    // ── Element parsers ───────────────────────────────────────────────────────

    /**
     * Parses a single <node id="..." lat="..." lon="..."/> element.
     * Returns null if attributes are missing or coordinates are invalid.
     */
    private OsmNode parseNode(XMLStreamReader reader) {
        try {
            long   id  = longAttr(reader, "id");
            double lat = doubleAttr(reader, "lat");
            double lon = doubleAttr(reader, "lon");
            if (id == 0) return null;
            return new OsmNode(id, lat, lon);
        } catch (Exception e) {
            // Malformed node — skip silently; OSM files can have oddities
            return null;
        }
    }

    private OsmWay buildWay(long id, List<Long> refs, String highway,
                            boolean oneway, int speed, String name) {
        return new OsmWay(id,
                refs == null ? List.of() : List.copyOf(refs),
                highway, oneway, speed, name);
    }

    // ── Attribute helpers ─────────────────────────────────────────────────────

    private long longAttr(XMLStreamReader r, String name) {
        String v = r.getAttributeValue(null, name);
        if (v == null || v.isBlank()) return 0L;
        try { return Long.parseLong(v.trim()); } catch (NumberFormatException e) { return 0L; }
    }

    private double doubleAttr(XMLStreamReader r, String name) {
        String v = r.getAttributeValue(null, name);
        if (v == null || v.isBlank()) return 0.0;
        try { return Double.parseDouble(v.trim()); } catch (NumberFormatException e) { return 0.0; }
    }

    /**
     * Parses an OSM "oneway" tag value.
     * Accepted truthy values: "yes", "true", "1", "-1" (reverse direction).
     */
    private boolean parseOneway(String value) {
        String v = value.trim().toLowerCase();
        return v.equals("yes") || v.equals("true") || v.equals("1") || v.equals("-1");
    }

    /**
     * Parses an OSM "maxspeed" tag value.
     * Handles plain numbers ("50"), km/h strings ("50 km/h"), mph ("30 mph"),
     * and OSM advisory strings ("national", "urban") → returns 0 for unknown.
     */
    private int parseMaxSpeed(String value) {
        if (value == null) return 0;
        String v = value.trim().toLowerCase();
        // Remove units
        v = v.replace("km/h", "").replace("kmh", "")
             .replace("kph", "").trim();
        if (v.endsWith("mph")) {
            // Convert mph → km/h
            try {
                double mph = Double.parseDouble(v.replace("mph", "").trim());
                return (int) Math.round(mph * 1.60934);
            } catch (NumberFormatException e) { return 0; }
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0; // "national", "signals", etc.
        }
    }
}

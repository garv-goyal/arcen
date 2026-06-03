package com.arcen;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Arcen — High-Performance GIS Traffic Routing Engine.
 *
 * The road graph is loaded automatically on startup via GraphService
 * (@PostConstruct) using the path configured in application.yml:
 *
 *   arcen.osm-file: data/manhattan.osm
 *
 * No command-line arguments needed.
 */
@SpringBootApplication
public class ArcenApplication {

    private static final Logger log = LoggerFactory.getLogger(ArcenApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(ArcenApplication.class, args);
        log.info("✅  Arcen server is up. Frontend: http://localhost:3000  API: http://localhost:8080/api/status");
    }
}

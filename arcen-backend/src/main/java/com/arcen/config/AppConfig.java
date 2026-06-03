package com.arcen.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's @Scheduled task executor.
 * Required for the SimulationEngine's 30 fps tick loop.
 */
@Configuration
@EnableScheduling
public class AppConfig {
}

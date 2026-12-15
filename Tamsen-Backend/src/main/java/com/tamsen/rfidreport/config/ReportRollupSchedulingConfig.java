package com.tamsen.rfidreport.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Ensures @EnableScheduling is always active for report-rollup schedulers,
 * independent of the global {@code app.scheduling.enabled} flag.
 *
 * The global flag (via {@link SchedulingConfig}) may be set to {@code false}
 * in local/dev to suppress unrelated scheduled jobs (email, backup, etc.).
 * This config ensures the rollup schedulers can run independently.
 */
@Configuration
@EnableScheduling
public class ReportRollupSchedulingConfig {
}

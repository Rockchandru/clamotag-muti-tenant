package com.tamsen.rfidreport.config;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;

/**
 * ShedLockConfig  (High: "Multiple application instances")
 *
 * Without this, if you ever run 2+ instances of this app behind a load
 * balancer (for scale or zero-downtime deploys), EVERY instance's
 * DashboardDailyRollupScheduler fires its @Scheduled methods at the same
 * time - same client, same date, same heavy queries, N times over,
 * fighting each other on the same DB rows.
 *
 * ShedLock uses a plain DB table (see V3__shedlock_and_version_column.sql)
 * as a distributed lock: whichever instance grabs the lock row first runs
 * the job; the others see it's locked and skip that run entirely. No
 * extra infrastructure (Redis/Zookeeper) needed - it reuses your existing
 * MySQL DataSource.
 *

 * (check https://search.maven.org for the current version)
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class ShedLockConfig {

    @Bean
    public LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(dataSource);
    }
}
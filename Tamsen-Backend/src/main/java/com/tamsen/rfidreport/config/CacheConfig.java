package com.tamsen.rfidreport.config;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * CacheConfig — FINAL MERGED VERSION                     i revert the my code after the live issues .
 * Single file covers ALL caches:
 *   1. Dashboard caches  (used by CacheService for DashboardController)
 *   2. Report caches     (used by CacheService for MainController)
 *
 * No separate config files needed.
 * No Redis needed — Caffeine lives inside the JVM.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.setAllowNullValues(false);

        // ── DASHBOARD CACHES ──────────────────────────────────────────────────
        // Used by CacheService methods called from DashboardController

        // 4 KPI cards — most viewed, 5 min TTL
        manager.registerCustomCache("dashboardSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // Heaviest query — location overview table, 5 min TTL
        manager.registerCustomCache("locationOverview",
                Caffeine.newBuilder()
                        .maximumSize(50000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("punchSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("staffSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // Trend changes slowly — 10 min TTL
        manager.registerCustomCache("attendanceTrend",
                Caffeine.newBuilder()
                        .maximumSize(5000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("staffList",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("deviceSummary",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("locationDetails",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("latestPunchDate",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // ── SHARED CACHE ──────────────────────────────────────────────────────
        // clientCode lookup used by BOTH dashboard AND report sections.
        // 30 min TTL — client codes almost never change.

        manager.registerCustomCache("clientCodeByLocation",
                Caffeine.newBuilder()
                        .maximumSize(30000)
                        .expireAfterWrite(30, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // ── REPORT CACHES ─────────────────────────────────────────────────────
        // Used by CacheService methods called from MainController.
        // summary, tower, room, nonpunching, stafffood all share ONE cache
        // differentiated by key prefix (e.g. "summary:", "room:", "tower:").
        // 10 min TTL — report data for a past date never changes mid-session.

        manager.registerCustomCache("reportSummary",
                Caffeine.newBuilder()
                        .maximumSize(50000)   // more entries: many date+location combos
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // ── MASTER CACHES ─────────────────────────────────────────────────────
        manager.registerCustomCache("locations",
                Caffeine.newBuilder()
                        .maximumSize(500)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("towers",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        return manager;
    }
}






























/**
 * CacheConfig — FINAL MERGED VERSION
 *
 * Single file covers ALL caches:
 *   1. Dashboard caches  (used by CacheService for DashboardController)
 *   2. Report caches     (used by CacheService for MainController)
 *
 * No separate config files needed.
 * No Redis needed — Caffeine lives inside the JVM.
 *//*

@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.setAllowNullValues(false);

        // ── DASHBOARD CACHES ──────────────────────────────────────────────────
        // Used by CacheService methods called from DashboardController

        // 4 KPI cards — most viewed, 5 min TTL
        manager.registerCustomCache("dashboardSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // Heaviest query — location overview table, 5 min TTL
        manager.registerCustomCache("locationOverview",
                Caffeine.newBuilder()
                        .maximumSize(50000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("punchSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("staffSummary",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // Trend changes slowly — 10 min TTL
        manager.registerCustomCache("attendanceTrend",
                Caffeine.newBuilder()
                        .maximumSize(5000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("staffList",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("deviceSummary",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("locationDetails",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        manager.registerCustomCache("latestPunchDate",
                Caffeine.newBuilder()
                        .maximumSize(20000)
                        .expireAfterWrite(5, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // ── SHARED CACHE ──────────────────────────────────────────────────────
        // clientCode lookup used by BOTH dashboard AND report sections.
        // 30 min TTL — client codes almost never change.

        manager.registerCustomCache("clientCodeByLocation",
                Caffeine.newBuilder()
                        .maximumSize(30000)
                        .expireAfterWrite(30, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // ── REPORT CACHES ─────────────────────────────────────────────────────
        // Used by CacheService methods called from MainController.
        // summary, tower, room, nonpunching, stafffood all share ONE cache
        // differentiated by key prefix (e.g. "summary:", "room:", "tower:").
        // 10 min TTL — report data for a past date never changes mid-session.

        manager.registerCustomCache("reportSummary",
                Caffeine.newBuilder()
                        .maximumSize(50000)   // more entries: many date+location combos
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // this is the add cache for location and tower

        // ── MASTER CACHES (NEW) ───────────────────────────────────────────────
        // Used by LocationTowerService (@Cacheable / @CacheEvict).
        //
        // "locations"  — key: clientCode
        //   e.g. "1001" → ["All","MVL","Pallavaram","KSV","WFD","KKD"]
        //   Locations change very rarely (new site onboarding).
        //   10 min TTL is safe; evicted immediately when admin upserts a location.
        //   maximumSize 500: supports up to 500 distinct clientCodes before LRU eviction.
        manager.registerCustomCache("locations",
                Caffeine.newBuilder()
                        .maximumSize(500)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        // "towers"  — key: clientCode + ":" + location
        //   e.g. "1001:WFD" → ["All","A"]
        //   e.g. "1001:All" → ["All","A","B","C","D","E"]
        //   One entry per (client × location) pair.
        //   For 500 clients × ~10 locations avg = 5 000 expected entries.
        //   maximumSize 10 000 gives comfortable headroom with LRU eviction.
        //   10 min TTL matches locations; evicted on upsert.
        manager.registerCustomCache("towers",
                Caffeine.newBuilder()
                        .maximumSize(10000)
                        .expireAfterWrite(10, TimeUnit.MINUTES)
                        .recordStats()
                        .build());

        return manager;

    }
}
*/
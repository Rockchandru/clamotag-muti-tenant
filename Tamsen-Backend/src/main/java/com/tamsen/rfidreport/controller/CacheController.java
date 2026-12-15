package com.tamsen.rfidreport.controller;


import com.github.benmanes.caffeine.cache.Cache;

import com.tamsen.rfidreport.service.CacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CacheController — FINAL MERGED VERSION
 *
 * Single controller covers ALL cache management:
 *   dashboard caches + report caches + stats.
 *
 * DELETE /api/cache/evict/dashboard  — evict dashboard caches
 * DELETE /api/cache/evict/reports    — evict report caches
 * DELETE /api/cache/evict/all        — evict everything (use after data import)
 * GET    /api/cache/stats            — hit rate / size per cache name
 */
@RestController
@RequestMapping("/api/cache")
public class CacheController {

    private static final Logger logger = LoggerFactory.getLogger(CacheController.class);

    private final CacheService  cacheService;
    private final CacheManager  cacheManager;

    // Single CacheService replaces both CacheDashboardService + CacheReportService
    public CacheController(CacheService cacheService, CacheManager cacheManager) {
        this.cacheService = cacheService;
        this.cacheManager = cacheManager;
    }

    @DeleteMapping("/evict/dashboard")
    //@InternalOnly
    public ResponseEntity<Map<String, Object>> evictDashboard() {
        cacheService.evictDashboardCaches();
        logger.info("Dashboard caches evicted via REST");
        return ResponseEntity.ok(Map.of("status", "ok", "evicted", "dashboard"));
    }

    @DeleteMapping("/evict/reports")
    //@InternalOnly
    public ResponseEntity<Map<String, Object>> evictReports() {
        cacheService.evictReportCaches();
        logger.info("Report caches evicted via REST");
        return ResponseEntity.ok(Map.of("status", "ok", "evicted", "reports"));
    }

    @DeleteMapping("/evict/all")
    //@InternalOnly
    public ResponseEntity<Map<String, Object>> evictAll() {
        cacheService.evictAllCaches();
        logger.info("All caches evicted via REST");
        return ResponseEntity.ok(Map.of("status", "ok", "evicted", "all"));
    }

    /**
     * Returns hit rate, miss count, size, eviction count per named cache.
     *
     * Example response:
     * {
     *   "locationOverview": { "size":8, "hitCount":2403, "missCount":12,
     *                         "hitRate":"99.5%", "evictionCount":0 },
     *   "reportSummary":    { "size":45, "hitCount":891, "missCount":23,
     *                         "hitRate":"97.5%", "evictionCount":0 }
     * }
     * hitRate should be >95% after warmup is working correctly.
     */
    @GetMapping("/stats")
    //@InternalOnly
    public ResponseEntity<Map<String, Object>> stats() {
        Map<String, Object> result = new LinkedHashMap<>();

        for (String name : cacheManager.getCacheNames()) {
            org.springframework.cache.Cache springCache = cacheManager.getCache(name);
            if (springCache instanceof CaffeineCache caffeineCache) {
                Cache<Object, Object> native_ = caffeineCache.getNativeCache();
                var stats = native_.stats();

                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("size",          native_.estimatedSize());
                entry.put("hitCount",      stats.hitCount());
                entry.put("missCount",     stats.missCount());
                entry.put("hitRate",       String.format("%.1f%%", stats.hitRate() * 100));
                entry.put("evictionCount", stats.evictionCount());
                result.put(name, entry);
            }
        }

        return ResponseEntity.ok(result);
    }
}
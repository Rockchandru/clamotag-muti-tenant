package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.DashboardSummaryRangeDto;
import com.tamsen.rfidreport.config.DashboardAccess;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.service.DashboardDailyRollupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.time.LocalDate;

/**
 * DashboardFastController  (Phase 2 - unified)
 *
 * ONE endpoint for the dashboard, whether it's the default "today" view
 * OR a custom date-range pick:
 *
 *   GET /api/dashboard-summary/fast?clientCode=ABC123
 *      -> today only
 *
 *   GET /api/dashboard-summary/fast?clientCode=ABC123&start=2026-04-12&end=2026-04-14
 *      -> that range, still fast (reads dashboard_daily_summary rows,
 *         SUMs the additive metrics, no live scan of Main)
 *
 * The frontend's date picker onChange can now call this SAME endpoint
 * with different start/end instead of switching to the 5 legacy
 * endpoints. Those legacy endpoints (DashboardController) are untouched
 * and still work if you need them for anything this doesn't cover.
 */
@RestController
@RequestMapping("/api/dashboard-summary")
public class DashboardFastController {

    private static final Logger logger = LoggerFactory.getLogger(DashboardFastController.class);

    private final DashboardDailyRollupService rollupService;

    public DashboardFastController(DashboardDailyRollupService rollupService) {
        this.rollupService = rollupService;
    }

    @GetMapping("/fast")
    public ResponseEntity<?> getFastSummary(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {

        // accept either a single `date`, or `start`/`end` - mirrors how the
        // rest of your controllers already accept both shapes
        LocalDate rangeStart = start != null ? start : date;
        LocalDate rangeEnd   = end != null ? end : date;

        try {
            DashboardSummaryRangeDto dto = rollupService.getRangeSummary(DashboardAccess.requireTenantWide(clientCode), rangeStart, rangeEnd);
            return ResponseEntity.ok(dto);
        } catch (CustomMessageException ex) {
            return ResponseEntity.status(ex.getStatus()).body(java.util.Map.of("status", "error", "message", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            // e.g. range too large - see MAX_RANGE_DAYS in DashboardDailyRollupService
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    java.util.Map.of("status", "error", "message", ex.getMessage()));
        } catch (Exception ex) {
            logger.error("dashboard-summary/fast failed for client={}: {}", clientCode, ex.getMessage(), ex);
            return ResponseEntity.internalServerError().body(
                    java.util.Map.of("status", "error", "message", "Failed to load dashboard summary"));
        }
    }
}

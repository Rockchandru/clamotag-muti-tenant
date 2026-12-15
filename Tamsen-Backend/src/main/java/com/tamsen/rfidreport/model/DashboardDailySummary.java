package com.tamsen.rfidreport.model;
import com.tamsen.rfidreport.enums.RefreshStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DashboardDailySummary
 *
 * One row per (clientCode, summaryDate). "Today's" row IS the fast-path
 * data for the default dashboard view. A custom date range is served by
 * reading several of these rows and combining them in
 * DashboardDailyRollupService - SUM for flow metrics, latest-day for
 * state metrics.
 *
 * (client_code, summary_date) has a UNIQUE constraint at the DB level -
 * this is what protects correctness under concurrent writes; see
 * DashboardDailyRollupService.upsert() for how races against that
 * constraint are handled.
 */
@Entity
@Table(name = "dashboard_daily_summary",
        uniqueConstraints = @UniqueConstraint(columnNames = {"client_code", "summary_date"}))
@Getter
@Setter
public class DashboardDailySummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_code", nullable = false, length = 64)
    private String clientCode = "ALL";

    @Column(name = "summary_date", nullable = false)
    private LocalDate summaryDate;

    // optimistic-lock style version column - lets us detect (not just avoid)
    // lost updates if two writers touch the same row; JPA manages this
    // automatically on every save()
    @Version
    @Column(name = "version")
    private Long version;

    // ---- flow metrics: safe to SUM across days ----
    @Column(name = "total_punches", nullable = false)
    private Long totalPunches = 0L;

    @Column(name = "staff_in", nullable = false)
    private Integer staffIn = 0;

    @Column(name = "staff_out", nullable = false)
    private Integer staffOut = 0;

    @Column(name = "late_staff", nullable = false)
    private Integer lateStaff = 0;

    // ---- state metrics: use latest day in a range, do not SUM ----
    @Column(name = "total_deployed_locations", nullable = false)
    private Long totalDeployedLocations = 0L;

    @Column(name = "total_active_devices", nullable = false)
    private Long totalActiveDevices = 0L;

    @Column(name = "overall_active_staff", nullable = false)
    private Long overallActiveStaff = 0L;

    @Column(name = "present_staff", nullable = false)
    private Integer presentStaff = 0;

    @Column(name = "absent_staff", nullable = false)
    private Integer absentStaff = 0;

    @Column(name = "on_leave_staff", nullable = false)
    private Integer onLeaveStaff = 0;

    @Column(name = "device_online", nullable = false)
    private Long deviceOnline = 0L;

    @Column(name = "device_offline", nullable = false)
    private Long deviceOffline = 0L;

    @Column(name = "device_maintenance", nullable = false)
    private Long deviceMaintenance = 0L;

    // Plain String mapping on purpose - do NOT add @JdbcTypeCode(SqlTypes.JSON).
    // That annotation makes Hibernate generate `cast(? as json)` in the INSERT,
    // which MySQL 8.0.17+ supports but MariaDB does NOT (MariaDB's JSON type
    // is just LONGTEXT + a CHECK(JSON_VALID(...)) constraint under the hood,
    // and CAST(... AS JSON) is not a valid MariaDB CAST target -> SQL error
    // 1064). We already serialize to a JSON string ourselves via ObjectMapper
    // before setting this field, so a plain string bind is all that's needed.
    @Column(name = "location_overview_json", columnDefinition = "json")
    private String locationOverviewJson;

    @Column(name = "last_updated_at", nullable = false)
    private LocalDateTime lastUpdatedAt;

    @Column(name = "refresh_duration_ms")
    private Long refreshDurationMs;

    @Enumerated(EnumType.STRING)
    @Column(name = "refresh_status", nullable = false, length = 16)
    private RefreshStatus refreshStatus = RefreshStatus.OK;

    @Column(name = "refresh_error", length = 512)
    private String refreshError;
}
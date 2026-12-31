package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportDynamicRollupServiceTest {
    final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    final SummaryService legacy = mock(SummaryService.class);
    final ReportDynamicRollupService.Request request =
            new ReportDynamicRollupService.Request(4L, LocalDate.of(2026, 1, 1), List.of(8L), true);

    ReportDynamicRollupService service(boolean enabled) {
        return new ReportDynamicRollupService(jdbc, scopes, legacy, new ObjectMapper(), enabled);
    }

    @Test void disabledWriteNeverTouchesDatabase() {
        assertThrows(CustomMessageException.class, () -> service(false).write(1, request));
        verify(scopes).configurationScope(1, "edit");
        verifyNoInteractions(jdbc);
    }

    @Test void unconfirmedHistoryNeverTouchesDatabase() {
        var unconfirmed = new ReportDynamicRollupService.Request(4L, request.date(), List.of(8L), false);
        assertThrows(CustomMessageException.class, () -> service(true).preview(1, unconfirmed));
        verifyNoInteractions(jdbc);
    }

    @SuppressWarnings("unchecked")
    void seed(boolean write, String storedEmployee) {
        when(scopes.configurationScope(1, write ? "edit" : "view"))
                .thenReturn(new ReportLocationScopeService.Scope(1, "synthetic", null, null, 2));
        doReturn(List.of(new ReportDynamicRollupService.Owner(4, "SITE", 2, 3)))
                .when(jdbc).query(eq(ReportDynamicRollupService.OWNED), any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(new ReportDynamicTowerCalculator.Tower(8, "Z")))
                .when(jdbc).query(contains("FROM client_location_tower_master t"), any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(new ReportDynamicRollupService.Stored(9, storedEmployee)))
                .when(jdbc).query(eq(ReportDynamicRollupService.DAILY + " ORDER BY id LIMIT :employeeLimit" + (write ? " FOR UPDATE" : "")),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(new ReportDynamicTowerCalculator.Punch("E1", "Test", "UNKNOWN", "Z", 60)))
                .when(jdbc).query(eq(ReportDynamicRollupService.RAW), any(MapSqlParameterSource.class), any(RowMapper.class));
        when(legacy.normalizeDesignation("UNKNOWN")).thenReturn("UNKNOWN");
    }

    @Test void previewReturnsCountsWithoutWrite() {
        seed(false, "E1");
        var result = service(false).preview(1, request);
        assertEquals(1, result.employees());
        assertFalse(result.written());
        verify(jdbc, never()).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test void identityMismatchRefusesWrite() {
        seed(true, "OTHER");
        assertThrows(CustomMessageException.class, () -> service(true).write(1, request));
        verify(jdbc, never()).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test void preparesOnlyExistingPayload() {
        seed(true, "E1");
        when(jdbc.batchUpdate(eq(ReportDynamicRollupService.WRITE), any(SqlParameterSource[].class)))
                .thenReturn(new int[]{1});
        assertTrue(service(true).write(1, request).written());
        verify(jdbc).batchUpdate(eq(ReportDynamicRollupService.WRITE), any(SqlParameterSource[].class));
        assertTrue(ReportDynamicRollupService.WRITE.startsWith("UPDATE report_daily_summary SET tower_counts_json = :payload"));
    }
}

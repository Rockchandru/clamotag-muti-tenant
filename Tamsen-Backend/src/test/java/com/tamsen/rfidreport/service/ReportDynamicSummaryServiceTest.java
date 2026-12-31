package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportDynamicSummaryServiceTest {
    final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    final ReportDynamicSummaryService service = new ReportDynamicSummaryService(jdbc, scopes, new ObjectMapper());
    final LocalDate day = LocalDate.of(2026, 1, 1);
    final ReportDynamicSummaryService.Filter filter =
            new ReportDynamicSummaryService.Filter(1, null, null, null, null, day, day, null, null);

    @Test void deniedScopeNeverQueriesDatabase() {
        when(scopes.resolve(1, null, null, "view")).thenThrow(ReportLocationScopeService.denied("Not permitted"));
        assertThrows(CustomMessageException.class, () -> service.list(filter, 0, 25));
        verifyNoInteractions(jdbc);
    }

    @SuppressWarnings("unchecked")
    void missingCoverage() {
        when(scopes.resolve(1, null, null, "view"))
                .thenReturn(new ReportLocationScopeService.Scope(1, "synthetic", null, null, 2));
        doReturn(new ReportDynamicSummaryService.Coverage(2, 1)).when(jdbc)
                .queryForObject(eq(ReportDynamicSummaryService.COVERAGE), any(MapSqlParameterSource.class), any(RowMapper.class));
    }

    @Test void incompleteCoverageIsNotZero() {
        missingCoverage();
        var result = service.list(filter, 0, 25);
        assertFalse(result.ready());
        assertNull(result.total());
        assertTrue(result.rows().isEmpty());
        verify(jdbc, never()).queryForObject(eq(ReportDynamicSummaryService.COUNT), any(MapSqlParameterSource.class), eq(Long.class));
    }

    @Test void exportRejectsIncompleteCoverage() {
        missingCoverage();
        assertThrows(CustomMessageException.class, () -> service.exportRows(filter));
        verify(jdbc, never()).queryForObject(eq(ReportDynamicSummaryService.COUNT), any(MapSqlParameterSource.class), eq(Long.class));
    }
}

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.DesignationRoomSummary;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportDesignationRoomServiceTest {
    private final LocalDate day = LocalDate.of(2025, 1, 15);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    private final SummaryService summaries = mock(SummaryService.class);
    private final ReportDesignationRoomService service = new ReportDesignationRoomService(jdbc, scopes, summaries);

    private void scope() {
        when(scopes.resolve(1L, null, null, "view")).thenReturn(
                new ReportLocationScopeService.Scope(1, "SYNTH", 10L, 100L, 9));
    }

    private ReportDesignationRoomService.Filter filter(Long location, Long tower, LocalDate end, String employee) {
        return new ReportDesignationRoomService.Filter(1, null, null, location, tower,
                day, end, employee, "Doctor");
    }

    @Test
    void rejectsInvalidDateRangeTowerOrPageBeforeAnyQuery() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(null, null, day.plusDays(31), ""), 0, 25)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(null, 1L, day, ""), 0, 25)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(null, null, day, ""), 0, 101)).getStatus());
        verifyNoInteractions(scopes, jdbc, summaries);
    }

    @Test
    void rejectsUnverifiedLocationAndCrossLocationTower() {
        scope();
        when(jdbc.queryForObject(startsWith("SELECT COUNT(*) FROM ("), any(MapSqlParameterSource.class),
                eq(Long.class))).thenReturn(0L, 1L, 0L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.list(filter(2L, null, day, ""), 0, 25)).getStatus());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.list(filter(1L, 99L, day, ""), 0, 25)).getStatus());
        verify(jdbc, times(3)).queryForObject(startsWith("SELECT COUNT(*) FROM ("),
                any(MapSqlParameterSource.class), eq(Long.class));
        verifyNoMoreInteractions(jdbc);
        verifyNoInteractions(summaries);
    }

    @Test
    void prefixEscapesWildcards() {
        assertEquals("E!_1!%!!%", ReportDesignationRoomService.prefix("E_1%!"));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void pageUsesScopeAndInclusiveDatesAndExistingCalculator() {
        scope();
        var raw = java.util.Collections.singletonList(new Object[]{"Doctor", "E01", "Synthetic", "101",
                "NORTH", "Site", 2L, "08:00:00", "09:00:00"});
        var row = new DesignationRoomSummary();
        when(jdbc.queryForObject(eq(ReportDesignationRoomService.COUNT_SQL),
                any(MapSqlParameterSource.class), eq(Long.class))).thenReturn(25L);
        doReturn(raw).when(jdbc).query(eq(ReportDesignationRoomService.PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        when(summaries.buildDesignationRoomSummaries(raw, day, day)).thenReturn(List.of(row));
        var result = service.list(filter(null, null, day, " E_1% "), 1, 10);
        assertEquals(25L, result.total());
        assertEquals(11, row.getsNo().intValue());
        assertEquals(List.of(row), result.rows());
        verify(jdbc).query(eq(ReportDesignationRoomService.PAGE_SQL),
                argThat((MapSqlParameterSource p) -> p.getValue("companyId").equals(10L)
                        && p.getValue("branchId").equals(100L)
                        && p.getValue("clientCode").equals("SYNTH")
                        && p.getValue("offset").equals(10L) && p.getValue("limit").equals(10)
                        && p.getValue("employeePrefix").equals("E!_1!%%")
                        && p.getValue("designationPrefix").equals("Doctor%")
                        && p.getValue("fromDate").equals(day) && p.getValue("toDate").equals(day)),
                any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void exportCapBlocksBeforeLoadingRows() {
        scope();
        when(jdbc.queryForObject(eq(ReportDesignationRoomService.COUNT_SQL),
                any(MapSqlParameterSource.class), eq(Long.class))).thenReturn(5001L);
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, assertThrows(CustomMessageException.class,
                () -> service.exportRows(filter(null, null, day, ""))).getStatus());
        verify(jdbc, never()).query(eq(ReportDesignationRoomService.PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verifyNoInteractions(summaries);
    }
}

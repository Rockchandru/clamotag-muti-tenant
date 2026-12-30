package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportNightServiceTest {
    private final LocalDate day = LocalDate.of(2025, 1, 15);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    private final RfidNightReportService legacy = mock(RfidNightReportService.class);

    private ReportNightService service(String mode) {
        return new ReportNightService(jdbc, scopes, legacy, mode, 30, 3, 5, "Excluded");
    }

    private ReportNightService.Filter filter(Long location, LocalDate date, String employee) {
        return new ReportNightService.Filter(1, null, null, location, date, employee, "");
    }

    private void setupScope() {
        when(scopes.resolve(1L, null, null, "view")).thenReturn(
                new ReportLocationScopeService.Scope(1, "SYNTH", 10L, 100L, 9L));
        when(legacy.window(day)).thenReturn(new LocalDateTime[]{day.atTime(22, 0), day.plusDays(1).atTime(6, 0)});
    }

    @Test
    void rejectsBadPageLocationAndFutureDateBeforeQuery() {
        var service = service("ACTUAL");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(null, day, ""), -1, 25)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(0L, day, ""), 0, 25)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(filter(null, ReportLocationScopeService.today().plusDays(1), ""), 0, 25)).getStatus());
        verifyNoInteractions(scopes, jdbc, legacy);
    }

    @Test
    void rejectsUnownedLocationBeforeReportRead() {
        setupScope();
        when(jdbc.queryForObject(startsWith("SELECT COUNT(*) FROM ("), any(MapSqlParameterSource.class),
                eq(Long.class))).thenReturn(0L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service("ACTUAL").list(filter(99L, day, ""), 0, 25)).getStatus());
        verify(jdbc).queryForObject(startsWith("SELECT COUNT(*) FROM ("), any(MapSqlParameterSource.class), eq(Long.class));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void expectedRetainsSpecialDesignationAndMinimumInterval() {
        assertEquals(16, ReportNightService.expected("Nurse", 30, 480));
        assertEquals(8, ReportNightService.expected("Regional Manager", 30, 480));
        assertEquals(4, ReportNightService.expected("Executive", 120, 480));
        assertEquals(480, ReportNightService.expected("", 0, 480));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pageGroupsOnlyReturnedEmployeeRoomsAndKeepsWindowAndScope() throws Exception {
        setupScope();
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, true, false);
        when(rs.getLong("total")).thenReturn(32L);
        when(rs.getInt("complete")).thenReturn(1);
        when(rs.getLong("location_id")).thenReturn(1L);
        when(rs.getString("employee_id")).thenReturn("E1");
        when(rs.getString("location")).thenReturn("SYNTHETIC");
        when(rs.getString("employee_name")).thenReturn("Name");
        when(rs.getString("designation")).thenReturn("Nurse");
        when(rs.getInt("interval_minutes")).thenReturn(30);
        when(rs.getLong("total_punch")).thenReturn(4L);
        when(rs.getLong("row_no")).thenReturn(1L, 26L);
        when(rs.getString("room_hex")).thenReturn("42,41");
        when(rs.getLong("room_hex_length")).thenReturn(5L);
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(i -> {
            String sql = i.getArgument(0);
            MapSqlParameterSource p = i.getArgument(1);
            assertTrue(sql.contains("row_no > :offset AND row_no <= :offset + :limit"));
            assertTrue(sql.contains("FLOOR(COUNT(*) / 2)"));
            assertFalse(sql.contains("MOD(rn, 2)"));
            assertFalse(sql.contains("walk AS"));
            assertEquals(25L, p.getValue("offset"));
            assertEquals(10L, p.getValue("companyId"));
            assertEquals(100L, p.getValue("branchId"));
            assertEquals(day.plusDays(1), p.getValue("endDate"));
            assertEquals("E!_%", p.getValue("employeePrefix"));
            return ((ResultSetExtractor<?>) i.getArgument(2)).extractData(rs);
        });
        var result = service("ACTUAL").list(filter(null, day, "E_"), 1, 25);
        assertEquals(32, result.total());
        assertEquals(1, result.rows().size());
        assertEquals("A, B", result.rows().get(0).roomNumber());
        assertEquals(16, result.rows().get(0).expectedPunch());
        assertEquals(4, result.rows().get(0).totalPunch());
        assertEquals(day.plusDays(1).atTime(6, 0), result.windowEnd());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void collapsedNeverReturnsTruncatedRecursionResults() throws Exception {
        setupScope();
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        when(rs.getInt("complete")).thenReturn(0);
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(i -> {
            String sql = i.getArgument(0);
            assertTrue(sql.contains("walk AS"));
            assertTrue(sql.contains("COUNT(*) = MAX(total_events)"));
            return ((ResultSetExtractor<?>) i.getArgument(2)).extractData(rs);
        });
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(CustomMessageException.class,
                () -> service("ALL").list(filter(null, day, ""), 0, 25)).getStatus());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void customLongWindowKeepsExactPairGapRule() throws Exception {
        setupScope();
        when(legacy.window(day)).thenReturn(new LocalDateTime[]{day.atTime(6, 0), day.plusDays(1).atTime(5, 0)});
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(false);
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(i -> {
            String sql = i.getArgument(0);
            assertTrue(sql.contains("MOD(rn, 2)"));
            assertFalse(sql.contains("FLOOR(COUNT(*) / 2)"));
            return ((ResultSetExtractor<?>) i.getArgument(2)).extractData(rs);
        });
        assertEquals(0, service("ACTUAL").list(filter(null, day, ""), 0, 25).total());
    }

    @Test
    void roomEncodingPreservesDelimitersAndRejectsTruncation() {
        assertEquals("A,B, D", ReportNightService.decodeRooms("412C42,44", 9, 5));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(CustomMessageException.class,
                () -> ReportNightService.decodeRooms("412C42", 9, 5)).getStatus());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void exportRejectsOverLimitEvenWhenNoPageRowsReturned() throws Exception {
        setupScope();
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        when(rs.getLong("total")).thenReturn(5001L);
        when(rs.getInt("complete")).thenReturn(1);
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(i ->
                ((ResultSetExtractor<?>) i.getArgument(2)).extractData(rs));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, assertThrows(CustomMessageException.class,
                () -> service("ACTUAL").exportRows(filter(null, day, ""))).getStatus());
    }
}

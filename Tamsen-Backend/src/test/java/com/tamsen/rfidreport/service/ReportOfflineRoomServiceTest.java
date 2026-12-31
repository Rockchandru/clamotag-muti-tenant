package com.tamsen.rfidreport.service;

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

class ReportOfflineRoomServiceTest {
    private final LocalDate day = LocalDate.of(2025, 1, 15);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    private final ReportOfflineRoomService service = new ReportOfflineRoomService(jdbc, scopes);

    private void scope() {
        when(scopes.resolve(1L, null, null, "view")).thenReturn(
                new ReportLocationScopeService.Scope(1, "SYNTH", 10L, 100L, 9));
    }

    @Test
    void rejectsUnboundedRangeAndTowerWithoutSpecificLocation() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(1, null, null, null, null, day, day.plusDays(31), "", 0, 25)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.list(1, null, null, null, 1L, day, day, "", 0, 25)).getStatus());
        verifyNoInteractions(scopes, jdbc);
    }

    @Test
    void rejectsLocationOutsideVerifiedScope() {
        scope();
        when(jdbc.query(startsWith("SELECT p.location, p.verified_from FROM ("), any(MapSqlParameterSource.class),
                any(RowMapper.class))).thenReturn(List.of());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.list(1, null, null, 2L, null, day, day, "", 0, 25)).getStatus());
        verify(scopes).requireSchema();
        verify(jdbc).query(startsWith("SELECT p.location, p.verified_from FROM ("),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void rejectsTowerOutsideSelectedLocation() {
        scope();
        when(jdbc.query(startsWith("SELECT p.location, p.verified_from FROM ("), any(MapSqlParameterSource.class),
                any(RowMapper.class))).thenReturn(List.of(new ReportOfflineRoomService.VerifiedLocation("Site", day.minusDays(10))));
        when(jdbc.queryForObject(startsWith("SELECT COUNT(*) FROM ("), any(MapSqlParameterSource.class),
                eq(Long.class))).thenReturn(0L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.list(1, null, null, 1L, 99L, day, day, "", 0, 25)).getStatus());
        verify(jdbc).query(startsWith("SELECT p.location, p.verified_from FROM ("),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(jdbc).queryForObject(startsWith("SELECT COUNT(*) FROM ("),
                any(MapSqlParameterSource.class), eq(Long.class));
        verifyNoMoreInteractions(jdbc);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void pageUsesServerScopeAndDatabaseLimitWithMatchingCount() {
        scope();
        var counts = new ReportOfflineRoomService.Counts(30, 5, 25);
        var row = new ReportOfflineRoomService.Room(1, "Site", "NORTH", "100", null);
        var sentinel = new ReportOfflineRoomService.CountedRoom(row, counts, 1, false);
        var pageRow = new ReportOfflineRoomService.CountedRoom(row, counts, 11, false);
        doReturn(List.of(sentinel, pageRow)).when(jdbc).query(eq(ReportOfflineRoomService.COUNTED_PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        var result = service.list(1, null, null, null, null, day, day, "100", 1, 10);
        assertEquals(25L, result.total());
        assertEquals(List.of(row), result.rows());
        assertEquals(counts, result.summary());
        assertEquals("Asia/Kolkata", result.timeZone());
        verify(jdbc).query(eq(ReportOfflineRoomService.COUNTED_PAGE_SQL),
                argThat((MapSqlParameterSource p) ->
                        p.getValue("companyId").equals(10L)
                                && p.getValue("branchId").equals(100L)
                                && p.getValue("clientCode").equals("SYNTH")
                                && p.getValue("limit").equals(10)
                                && p.getValue("offset").equals(10L)
                                && p.getValue("roomSearch").equals("100")), any(RowMapper.class));
        verify(jdbc, never()).query(eq(ReportOfflineRoomService.LOCATION_INDEX_CHECK),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(jdbc, never()).queryForObject(eq(ReportOfflineRoomService.COUNT_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(jdbc, never()).query(eq(ReportOfflineRoomService.PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void selectedLocationBindsVerifiedSourceAndHistoricalStartNotReportStart() {
        scope();
        var verified = day.minusDays(100);
        doReturn(List.of(new ReportOfflineRoomService.VerifiedLocation("Site", verified)))
                .when(jdbc).query(startsWith("SELECT p.location, p.verified_from FROM ("),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(1, 2, 3)).when(jdbc).query(eq(ReportOfflineRoomService.LOCATION_INDEX_CHECK),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        String hinted = ReportOfflineRoomService.selectedIndexSql(ReportOfflineRoomService.COUNTED_PAGE_SQL);
        assertTrue(hinted.contains("FORCE INDEX (idx_main_client_loc_date)"));
        assertTrue(hinted.contains("e.date >= :historyFrom"));
        doReturn(List.of()).when(jdbc).query(eq(hinted),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        service.list(1, null, null, 1L, null, day, day, "", 0, 25);
        verify(jdbc).query(eq(hinted),
                argThat((MapSqlParameterSource p) -> "Site".equals(p.getValue("sourceLocation"))
                        && verified.equals(p.getValue("historyFrom"))
                        && day.equals(p.getValue("fromDate"))), any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void missingOrDifferentIndexUsesUnhintedBaseline() {
        scope();
        doReturn(List.of(new ReportOfflineRoomService.VerifiedLocation("Site", day.minusDays(10))))
                .when(jdbc).query(startsWith("SELECT p.location, p.verified_from FROM ("),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(), List.of(1, 2)).when(jdbc).query(eq(ReportOfflineRoomService.LOCATION_INDEX_CHECK),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of()).when(jdbc).query(eq(ReportOfflineRoomService.COUNTED_PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        for (int i = 0; i < 2; i++) {
            var result = service.list(1, null, null, 1L, null, day, day, "", 0, 25);
            assertEquals(0L, result.total());
        }
        verify(jdbc, times(2)).query(eq(ReportOfflineRoomService.COUNTED_PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(jdbc, never()).query(eq(ReportOfflineRoomService.selectedIndexSql(
                ReportOfflineRoomService.COUNTED_PAGE_SQL)), any(MapSqlParameterSource.class), any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void summarySentinelNeverLeaksReportedRoomAndEmptyHistoryReturnsZero() {
        scope();
        var counts = new ReportOfflineRoomService.Counts(1, 1, 0);
        var row = new ReportOfflineRoomService.Room(1, "Site", "NORTH", "001", null);
        doReturn(List.of(new ReportOfflineRoomService.CountedRoom(row, counts, 1, true)), List.of())
                .when(jdbc).query(eq(ReportOfflineRoomService.COUNTED_PAGE_SQL),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        var allReported = service.list(1, null, null, null, null, day, day, "", 0, 25);
        assertEquals(counts, allReported.summary());
        assertTrue(allReported.rows().isEmpty());
        var empty = service.list(1, null, null, null, null, day, day, "", 0, 25);
        assertEquals(new ReportOfflineRoomService.Counts(0, 0, 0), empty.summary());
        assertTrue(empty.rows().isEmpty());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void exportUsesSameAuthorizedQueryAndAllMatchingRows() {
        scope();
        var counts = new ReportOfflineRoomService.Counts(3, 1, 2);
        var rows = List.of(new ReportOfflineRoomService.Room(1, "Site", "NORTH", "001", null),
                new ReportOfflineRoomService.Room(1, "Site", "SOUTH", "001", day.minusDays(1).atTime(9, 0)));
        doReturn(counts).when(jdbc).queryForObject(eq(ReportOfflineRoomService.COUNT_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(rows).when(jdbc).query(eq(ReportOfflineRoomService.PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));

        var result = service.exportRows(1, null, null, null, null, day, day, "001");
        assertEquals(rows, result.rows());
        assertEquals(2L, result.total());
        verify(scopes).resolve(1L, null, null, "view");
        verify(scopes).requireSchema();
        verify(jdbc).query(eq(ReportOfflineRoomService.PAGE_SQL),
                argThat((MapSqlParameterSource p) -> p.getValue("companyId").equals(10L)
                        && p.getValue("branchId").equals(100L)
                        && p.getValue("clientCode").equals("SYNTH")
                        && p.getValue("offset").equals(0L)
                        && p.getValue("limit").equals(ReportOfflineRoomService.MAX_EXPORT_ROWS)
                        && p.getValue("roomSearch").equals("001")), any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void selectedExportUsesSameCompositePathForCountAndRows() {
        scope();
        doReturn(List.of(new ReportOfflineRoomService.VerifiedLocation("Site", day.minusDays(10))))
                .when(jdbc).query(startsWith("SELECT p.location, p.verified_from FROM ("),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(1, 2, 3)).when(jdbc).query(eq(ReportOfflineRoomService.LOCATION_INDEX_CHECK),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        String countSql = ReportOfflineRoomService.selectedIndexSql(ReportOfflineRoomService.COUNT_SQL);
        String pageSql = ReportOfflineRoomService.selectedIndexSql(ReportOfflineRoomService.PAGE_SQL);
        var row = new ReportOfflineRoomService.Room(1, "Site", "NORTH", "001", null);
        doReturn(new ReportOfflineRoomService.Counts(1, 0, 1))
                .when(jdbc).queryForObject(eq(countSql), any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(row)).when(jdbc).query(eq(pageSql),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        var result = service.exportRows(1, null, null, 1L, null, day, day, "");
        assertEquals(List.of(row), result.rows());
        verify(jdbc).queryForObject(eq(countSql), any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(jdbc).query(eq(pageSql), any(MapSqlParameterSource.class), any(RowMapper.class));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void largeExportRejectsBeforeLoadingRows() {
        scope();
        long tooMany = ReportOfflineRoomService.MAX_EXPORT_ROWS + 1L;
        doReturn(new ReportOfflineRoomService.Counts(tooMany, 0, tooMany))
                .when(jdbc).queryForObject(eq(ReportOfflineRoomService.COUNT_SQL),
                        any(MapSqlParameterSource.class), any(RowMapper.class));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, assertThrows(CustomMessageException.class,
                () -> service.exportRows(1, null, null, null, null, day, day, "")).getStatus());
        verify(jdbc, never()).query(eq(ReportOfflineRoomService.PAGE_SQL),
                any(MapSqlParameterSource.class), any(RowMapper.class));
    }
}

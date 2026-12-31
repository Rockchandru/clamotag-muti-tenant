package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static com.tamsen.rfidreport.service.ReportDynamicRollupService.*;
import static com.tamsen.rfidreport.service.ReportDynamicTowerCalculator.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportDynamicScheduledRefreshTest {
    final LocalDate day = ReportLocationScopeService.today().minusDays(1);
    final LocalDateTime start = day.atStartOfDay(), before = start.minusDays(1);
    final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    final SummaryService legacy = mock(SummaryService.class);
    final ObjectMapper json = new ObjectMapper();
    final ReportDynamicRollupService service = new ReportDynamicRollupService(jdbc,scopes,legacy,json,false);
    final ScheduledOwner owner = new ScheduledOwner(1,new Owner(4,"SITE",2,3),before,before,before,before);
    final RefreshPlan prior = new RefreshPlan("synthetic","SITE",day,1,4,2,3,Map.of(8L,"Z"),true);

    void enable(LocalDate from) {
        ReflectionTestUtils.setField(service,"autoEnabled",true);
        ReflectionTestUtils.setField(service,"autoFromDate",from.toString());
    }

    @SuppressWarnings("unchecked")
    void seed(List<ScheduledRow> rows) {
        when(scopes.schemaReady()).thenReturn(true);
        doReturn(List.of(owner)).when(jdbc).query(eq(SCHEDULED_OWNER),any(MapSqlParameterSource.class),any(RowMapper.class));
        doReturn(rows).when(jdbc).query(eq(SCHEDULED_ROWS),any(MapSqlParameterSource.class),any(RowMapper.class));
        doReturn(List.of(new Tower(8,"Z"))).when(jdbc).query(contains("t.id IN (:towerIds)"),any(MapSqlParameterSource.class),any(RowMapper.class));
        doReturn(List.of(new ScheduledTower(8,"Z",true,before,before))).when(jdbc)
                .query(eq(SCHEDULED_TOWERS),any(MapSqlParameterSource.class),any(RowMapper.class));
    }

    String payload(String batch, int count, long tenant) throws Exception {
        return json.writeValueAsString(new Payload(1,tenant,2,3,4,day.toString(),batch,count,"test","Synthetic","UNKNOWN",
                Map.of(8L,1L),Map.of(8L,"Z"),1,1,0,1));
    }

    RefreshPlan capture() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try { return service.captureScheduled("synthetic","SITE",day); }
        finally { TransactionSynchronizationManager.setActualTransactionActive(false); }
    }

    @Test void disabledAndTodayNeverReadDatabase() {
        assertNull(capture());
        assertFalse(service.refreshScheduled(new Replacement(prior,Set.of(9L))));
        enable(day);
        assertNull(service.captureScheduled("synthetic","SITE",ReportLocationScopeService.today()));
        verifyNoInteractions(jdbc,scopes);
    }

    @Test void prospectiveOnlyOnOrAfterConfiguredDate() {
        seed(List.of(new ScheduledRow(9,"E1",null)));
        enable(day.plusDays(1));
        assertNull(capture());
        enable(day);
        RefreshPlan plan = capture();
        assertNotNull(plan);
        assertFalse(plan.priorConfirmed());
        assertEquals(Map.of(8L,"Z"),plan.towerLabels());
        verify(jdbc,never()).batchUpdate(anyString(),any(SqlParameterSource[].class));
    }

    @Test void changedInactiveTowerMakesProspectiveDayUnavailable() {
        assertNull(prospectiveTowerSet(List.of(new ScheduledTower(8,"Z",true,before,before),
                new ScheduledTower(9,"OLD",false,before,start.plusHours(1))),start));
        assertNull(prospectiveTowerSet(List.of(new ScheduledTower(8,"Z",true,start.plusHours(1),start.plusHours(1))),start));
        assertEquals(Map.of(8L,"Z"),prospectiveTowerSet(List.of(new ScheduledTower(8,"Z",true,before,before),
                new ScheduledTower(9,"OLD",false,before,before)),start));
    }

    @Test void previouslyConfirmedHistoryDoesNotNeedProspectiveStart() throws Exception {
        seed(List.of(new ScheduledRow(9,"E1",payload("batch",1,1))));
        enable(day.plusDays(1));
        RefreshPlan plan=capture();
        assertNotNull(plan);
        assertTrue(plan.priorConfirmed());
        assertEquals(Map.of(8L,"Z"),plan.towerLabels());
    }

    @Test void partialOrForeignBatchNeverFallsBackToCurrentTowerSet() throws Exception {
        enable(day);
        seed(List.of(new ScheduledRow(9,"E1",payload("batch",2,1)),new ScheduledRow(10,"E2",null)));
        assertNull(capture());
        seed(List.of(new ScheduledRow(9,"E1",payload("batch",1,99))));
        assertNull(capture());
        verify(jdbc,never()).query(eq(SCHEDULED_TOWERS),any(MapSqlParameterSource.class),any(RowMapper.class));
    }

    @Test void mismatchedReplacementAndConcurrentPreparationNotOverwritten() throws Exception {
        enable(day);
        seed(List.of(new ScheduledRow(10,"E1",null)));
        assertFalse(service.refreshScheduled(new Replacement(prior,Set.of(9L))));
        seed(List.of(new ScheduledRow(9,"E1",payload("manual",1,1))));
        assertFalse(service.refreshScheduled(new Replacement(prior,Set.of(9L))));
        verify(jdbc,never()).batchUpdate(anyString(),any(SqlParameterSource[].class));
    }

    @SuppressWarnings("unchecked")
    @Test void refreshRecalculatesNewRawPunchesOnlyInPayload() throws Exception {
        enable(day);
        seed(List.of(new ScheduledRow(9,"E1",null)));
        doReturn(List.of(new Stored(9,"E1"))).when(jdbc).query(eq(DAILY+" ORDER BY id LIMIT :employeeLimit FOR UPDATE"),
                any(MapSqlParameterSource.class),any(RowMapper.class));
        doReturn(List.of(new Punch("E1","Synthetic","UNKNOWN","Z",60),
                new Punch("E1","Synthetic","UNKNOWN","Z",3600))).when(jdbc)
                .query(eq(RAW),any(MapSqlParameterSource.class),any(RowMapper.class));
        when(legacy.normalizeDesignation("UNKNOWN")).thenReturn("UNKNOWN");
        when(jdbc.batchUpdate(eq(WRITE),any(SqlParameterSource[].class))).thenAnswer(inv->{
            SqlParameterSource[] params=inv.getArgument(1);
            assertEquals(1,params.length);
            var result=json.readTree((String)params[0].getValue("payload"));
            assertEquals(2,result.path("raw").asInt());
            assertEquals(1,result.path("tenantId").asLong());
            assertEquals(4,result.path("locationId").asLong());
            assertEquals(1,result.path("employeeCount").asInt());
            assertEquals(9L,params[0].getValue("rowId"));
            return new int[]{1};
        });
        assertTrue(service.refreshScheduled(new Replacement(prior,Set.of(9L))));
        verify(jdbc).batchUpdate(eq(WRITE),any(SqlParameterSource[].class));
    }
}

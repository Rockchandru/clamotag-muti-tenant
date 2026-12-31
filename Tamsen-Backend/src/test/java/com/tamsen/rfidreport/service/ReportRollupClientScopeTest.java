package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.ReportDailySummary;
import java.util.Map;
import java.util.Set;
import com.tamsen.rfidreport.repository.ReportDailySummaryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportRollupClientScopeTest {
    private final LocalDate date = LocalDate.of(2025, 1, 15);

    @Test
    void producerRetainsExplicitClientForSameLocationLabel() {
        SummaryService summary = mock(SummaryService.class);
        ReportDailySummaryRepository repo = mock(ReportDailySummaryRepository.class);
        ReportRollupService producer = new ReportRollupService();
        ReflectionTestUtils.setField(producer, "summaryService", summary);
        ReflectionTestUtils.setField(producer, "rollupRepo", repo);
        when(summary.getSortedSummariesForClientDateAndLocation("T1", date, "Site")).thenReturn(List.of());
        when(summary.getSortedSummariesForClientDateAndLocation("T2", date, "Site")).thenReturn(List.of());

        producer.buildDailyRollup("T1", "Site", date);
        producer.buildDailyRollup("T2", "Site", date);

        verify(summary).getSortedSummariesForClientDateAndLocation("T1", date, "Site");
        verify(summary).getSortedSummariesForClientDateAndLocation("T2", date, "Site");
        verifyNoMoreInteractions(summary);
        verify(repo).deleteExisting("T1", "Site", date);
        verify(repo).deleteExisting("T2", "Site", date);
        verifyNoMoreInteractions(repo);
    }

    @Test
    void invalidProducerInputsCannotReadOrDelete() {
        SummaryService summary = mock(SummaryService.class);
        ReportDailySummaryRepository repo = mock(ReportDailySummaryRepository.class);
        ReportRollupService producer = new ReportRollupService();
        ReflectionTestUtils.setField(producer, "summaryService", summary);
        ReflectionTestUtils.setField(producer, "rollupRepo", repo);
        producer.buildDailyRollup("MASTER", "Site", date);
        producer.buildDailyRollup("T1", "All", date);
        producer.buildDailyRollup("T1", "Site", null);
        verifyNoInteractions(summary, repo);
    }

    @Test
    void scheduledReplacementCapturesBeforeDeleteAndFinishesSeparately() {
        SummaryService summary=mock(SummaryService.class);
        ReportDailySummaryRepository repo=mock(ReportDailySummaryRepository.class);
        ReportDynamicRollupService dynamic=mock(ReportDynamicRollupService.class);
        ReportRollupService producer=new ReportRollupService();
        ReflectionTestUtils.setField(producer,"summaryService",summary);
        ReflectionTestUtils.setField(producer,"rollupRepo",repo);
        ReflectionTestUtils.setField(producer,"dynamicRollup",dynamic);
        EmployeeFloorSummary employee=mock(EmployeeFloorSummary.class);
        when(employee.getEmployeeId()).thenReturn("E1");
        when(summary.getSortedSummariesForClientDateAndLocation("T1",date,"Site")).thenReturn(List.of(employee));
        var plan=new ReportDynamicRollupService.RefreshPlan("T1","Site",date,1,4,2,3,Map.of(8L,"Z"),true);
        when(dynamic.captureScheduled("T1","Site",date)).thenReturn(plan);
        when(repo.save(any(ReportDailySummary.class))).thenAnswer(inv -> {
            ReportDailySummary row=inv.getArgument(0);row.setId(22L);return row;
        });
        var replacement=producer.buildScheduledDailyRollup("T1","Site",date);
        assertNotNull(replacement);
        assertEquals(Set.of(22L),replacement.rowIds());
        var order=inOrder(dynamic,repo);
        order.verify(dynamic).captureScheduled("T1","Site",date);
        order.verify(repo).deleteExisting("T1","Site",date);
        order.verify(repo).save(any(ReportDailySummary.class));
        verify(dynamic,never()).refreshScheduled(any());
        when(dynamic.refreshScheduled(replacement)).thenThrow(new IllegalStateException("synthetic"));
        assertDoesNotThrow(()->producer.completeScheduledDynamicRollup(replacement));
        verify(dynamic).refreshScheduled(replacement);
    }

    @Test
    void explicitSummaryReadsHeadersUsingOnlySuppliedClient() {
        SummaryService service = new SummaryService();
        EmployeeSwipeRepository repo = mock(EmployeeSwipeRepository.class);
        ReflectionTestUtils.setField(service, "repository", repo);
        when(repo.getEmployeeHeaderData(date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                "Site", "T2")).thenReturn(List.of());
        assertTrue(service.getSortedSummariesForClientDateAndLocation("T2", date, "Site").isEmpty());
        verify(repo).getEmployeeHeaderData(date.atStartOfDay(), date.plusDays(1).atStartOfDay(), "Site", "T2");
        verifyNoMoreInteractions(repo);
        assertThrows(IllegalArgumentException.class,
                () -> service.getSortedSummariesForClientDateAndLocation("All", date, "Site"));
    }
}

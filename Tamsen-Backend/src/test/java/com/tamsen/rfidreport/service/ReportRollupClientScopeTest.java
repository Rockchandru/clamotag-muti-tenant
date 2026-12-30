package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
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

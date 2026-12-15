/*package com.tamsen.rfidreporttest.scheduler;


import com.tamsen.rfidreport.scheduler.ReportJobScheduler;
import com.tamsen.rfidreport.service.ReportJobService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class ReportJobSchedulerTest {

    private ReportJobService jobService;
    private ReportJobScheduler scheduler;

    @BeforeEach
    void setUp() {
        jobService = mock(ReportJobService.class);
        scheduler = new ReportJobScheduler();
        // Inject mock service
        scheduler.jobService = jobService;
    }

    @Test
    void testRunReportJobSuccess() {
        scheduler.runReportJob();

        // Verify that jobService.markJobStarted and markJobCompleted were called
        verify(jobService, times(1)).markJobStarted("Report_summary_MVL");
        verify(jobService, times(1)).markJobCompleted("Report_summary_MVL");
        verify(jobService, never()).markJobFailed(anyString(), anyString());
    }

    @Test
    void testRunReportJobHandlesException() {
        // Simulate exception when completing
        doThrow(new RuntimeException("Test failure"))
                .when(jobService).markJobCompleted("Report_summary_MVL");

        scheduler.runReportJob();

        // Verify that markJobFailed was called
        verify(jobService, times(1)).markJobStarted("Report_summary_MVL");
        verify(jobService, times(1)).markJobCompleted("Report_summary_MVL");
        verify(jobService, times(1)).markJobFailed(eq("Report_summary_MVL"), anyString());
    }
}
*/
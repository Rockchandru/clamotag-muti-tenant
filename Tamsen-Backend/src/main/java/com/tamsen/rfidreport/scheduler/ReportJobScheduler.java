package com.tamsen.rfidreport.scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tamsen.rfidreport.service.ReportJobService;



@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ReportJobScheduler {

    @Autowired
	public ReportJobService jobService;

    @Scheduled(cron = "${send.report.expression}")
    public void runReportJob() {
        String[] location = {"MVL","Pallavaram","KSV","Whitefied","Kochi","Nelangarai"};
        String jobName = "Report_summary_" + location;

        jobService.markJobStarted(jobName);

        try {
            // Generate report for MVL
            // Send email to MVL recipients
            jobService.markJobCompleted(jobName);
        } catch (Exception e) {
            jobService.markJobFailed(jobName, e.getMessage());
        }
    }
}
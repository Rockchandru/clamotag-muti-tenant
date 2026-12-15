package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.model.DashboardDailySummary;
import com.tamsen.rfidreport.repository.DashboardDailySummaryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * DashboardDailySummaryWriter
 *
 * BUG-1 fix: previously the rollup service self-invoked a @Transactional
 * (REQUIRES_NEW) method, which bypasses Spring's proxy, so a self-heal INSERT
 * triggered inside DashboardDailyRollupService.getRangeSummary() (which runs in
 * a read-only transaction) executed inside that read-only transaction and was
 * rolled back -> UnexpectedRollbackException -> HTTP 500 for any client with no
 * dashboard_daily_summary rows yet.
 *
 * This bean owns the write path in its own truly-new transaction. The read-only
 * getRangeSummary() read/self-heal flow now delegates ALL writes here, plus the
 * post-write re-reads, so missing rows are flushed and immediately visible.
 * Scheduler and ActiveUnitService callers keep their existing behaviour (their
 * buildDailyRow() writes now also commit through this bean instead of being
 * bypassed by the old self-invocation).
 */
@Service
public class DashboardDailySummaryWriter {

    private final DashboardDailySummaryRepository repository;

    public DashboardDailySummaryWriter(DashboardDailySummaryRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DashboardDailySummary saveInNewTransaction(DashboardDailySummary row) {
        return repository.saveAndFlush(row);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<DashboardDailySummary> findInNewTransaction(String clientCode, LocalDate date) {
        return repository.findByClientCodeAndSummaryDate(clientCode, date);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<DashboardDailySummary> findRangeInNewTransaction(String clientCode, LocalDate start, LocalDate end) {
        return repository.findByClientCodeAndSummaryDateBetweenOrderBySummaryDateAsc(clientCode, start, end);
    }
}
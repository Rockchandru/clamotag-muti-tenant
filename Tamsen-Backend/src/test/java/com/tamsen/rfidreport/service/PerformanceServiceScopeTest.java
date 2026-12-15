package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * PHASE-1 SCOPE SAFETY — performance service boundary.
 *
 * Proves that an unscoped clientCode (null / blank / legacy "MASTER")
 * NEVER reaches PerformanceRepository.fetchRawSwipesForDateRange()
 * (the raw Main query that scans ALL tenants), while real client codes
 * are forwarded scope-for-scope unchanged.
 */
@ExtendWith(MockitoExtension.class)
class PerformanceServiceScopeTest {

    @Mock private PerformanceRepository performanceRepository;
    @Mock private SummaryService summaryService;
    @InjectMocks private PerformanceService performanceService;

    private final LocalDate from = LocalDate.of(2026, 5, 1);
    private final LocalDate to   = LocalDate.of(2026, 5, 30);

    // CASE A: MASTERADMIN with no selected client, Location = All
    @Test
    void nullClientCodeNeverRunsRawMainQuery() {
        PagedResponse<StaffPerformanceDTO> r =
                performanceService.getTopPerformingStaff(from, to, null, null, 1, 10);

        assertEquals(0, r.getTotalRecords());
        verifyNoInteractions(performanceRepository);
    }

    // CASE B: blank clientCode
    @Test
    void blankClientCodeNeverRunsRawMainQuery() {
        PagedResponse<StaffPerformanceDTO> r =
                performanceService.getLowPerformingStaff(from, to, null, "   ", 1, 10);

        assertEquals(0, r.getTotalRecords());
        verifyNoInteractions(performanceRepository);
    }

    // Legacy "MASTER" marker — secondary safety, still never runs a query
    @Test
    void legacyMasterMarkerNeverRunsRawMainQuery() {
        PagedResponse<StaffPerformanceDTO> r =
                performanceService.getTopPerformingStaff(from, to, null, "MASTER", 1, 10);

        assertEquals(0, r.getTotalRecords());
        verifyNoInteractions(performanceRepository);
    }

    // CASE C: MASTERADMIN with a valid selected client, Location = All
    @Test
    void validClientWithoutLocationIsScopedToClient() {
        when(performanceRepository.fetchActiveRoster("1001", null)).thenReturn(Collections.emptyList());
        when(performanceRepository.fetchRawSwipesForDateRange(from, to, null, "1001"))
                .thenReturn(Collections.emptyList());

        performanceService.getTopPerformingStaff(from, to, null, "1001", 1, 10);

        verify(performanceRepository).fetchRawSwipesForDateRange(from, to, null, "1001");
    }

    // CASE D: valid selected client + specific location
    @Test
    void validClientWithLocationIsScopedToClientAndLocation() {
        when(performanceRepository.fetchActiveRoster("1001", "KSV")).thenReturn(Collections.emptyList());
        when(performanceRepository.fetchRawSwipesForDateRange(from, to, "KSV", "1001"))
                .thenReturn(Collections.emptyList());

        performanceService.getLowPerformingStaff(from, to, "KSV", "1001", 1, 10);

        verify(performanceRepository).fetchRawSwipesForDateRange(from, to, "KSV", "1001");
    }

    // CASE E/F: tenant-bound roles (SUPERADMIN / USER) forward their OWN
    // client code untouched — isolation is enforced upstream by the scope resolver.
    @Test
    void tenantBoundClientCodeIsForwardedUnchanged() {
        when(performanceRepository.fetchActiveRoster("777", null)).thenReturn(Collections.emptyList());
        when(performanceRepository.fetchRawSwipesForDateRange(from, to, null, "777"))
                .thenReturn(Collections.emptyList());

        performanceService.getRoleCompliance(from, to, null, "777", 1, 100);

        verify(performanceRepository).fetchRawSwipesForDateRange(from, to, null, "777");
    }
}
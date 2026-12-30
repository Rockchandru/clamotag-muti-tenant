package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.RfidReportScope;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MasterDashboardPerformanceServiceTest {
    @Mock private RfidReportScope scope;
    @Mock private NamedParameterJdbcTemplate jdbc;
    private final LocalDate from = LocalDate.of(2026, 5, 1);
    private final LocalDate to = LocalDate.of(2026, 5, 31);

    @AfterEach void clear() { TenantContext.clear(); }

    private MasterDashboardPerformanceService global(List<String> clients) {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        when(scope.resolve()).thenReturn(new RfidReportScope.Resolved(true, clients));
        return new MasterDashboardPerformanceService(scope, jdbc);
    }

    @Test void emptyActiveTenantSetDoesNotQueryDatabase() {
        var service = global(List.of());
        assertEquals(0, service.staff(from, to, null, 1, 10, true).getTotalRecords());
        assertEquals(0, service.compliance(from, to, null, 1, 10).getTotalRecords());
        verifyNoInteractions(jdbc);
    }

    @Test void nonGlobalCallerCannotUseGlobalQuery() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        var service = new MasterDashboardPerformanceService(scope, jdbc);
        assertThrows(CustomMessageException.class, () -> service.staff(from, to, null, 1, 10, false));
        verifyNoInteractions(scope, jdbc);
    }

    @Test void globalWindowIsBounded() {
        var service = global(List.of("TEST-A"));
        assertThrows(IllegalArgumentException.class, () -> service.compliance(from, from.plusDays(93), null, 1, 10));
        verifyNoInteractions(jdbc);
    }

    @Test void activeTenantListAndBoundPageReachDailySummaryQuery() {
        var service = global(List.of("TEST-A", "TEST-B"));
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(new PagedResponse.OverallSummary());

        var page = service.staff(from, to, "Site-X", 2, 500, true);
        assertEquals(100, page.getPageSize());
        assertEquals(2, page.getPage());
        verify(jdbc).query(argThat(sql -> sql.contains("performance_daily")
                        && sql.contains("PARTITION BY pd.client_code, pd.employee_no")
                        && sql.contains("GROUP BY client_code, employee_no")
                        && sql.contains("LIMIT :limit OFFSET :offset")),
                org.mockito.ArgumentMatchers.<MapSqlParameterSource>argThat(params -> List.of("TEST-A", "TEST-B").equals(params.getValue("clients"))
                        && Integer.valueOf(100).equals(params.getValue("limit"))
                        && Long.valueOf(100).equals(params.getValue("offset"))
                        && "SITE-X".equals(params.getValue("location"))),
                any(RowMapper.class));
    }
}

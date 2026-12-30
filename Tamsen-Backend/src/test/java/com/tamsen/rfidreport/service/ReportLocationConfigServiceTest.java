package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;

import static com.tamsen.rfidreport.service.ReportLocationConfigService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportLocationConfigServiceTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    private final CacheManager cache = mock(CacheManager.class);
    private final AuditService audit = mock(AuditService.class);
    private final ReportLocationScopeService.Scope scope =
            new ReportLocationScopeService.Scope(1L, "SYNTH", null, null, 99L);

    @Test
    void lockedByDefaultEvenIfSchemaInstalled() {
        when(scopes.configurationScope(1, "create")).thenReturn(scope);
        var locked = new ReportLocationConfigService(jdbc, scopes, cache, audit, false);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(CustomMessageException.class,
                () -> locked.create(1, new CreateMapping(10L, 100L, "SITE", LocalDate.of(2026, 1, 1),
                        true, List.of("T1")))).getStatus());
        verifyNoInteractions(jdbc, cache, audit);
    }

    @Test
    void explicitHistoricConfirmationRequired() {
        when(scopes.configurationScope(1, "create")).thenReturn(scope);
        var enabled = new ReportLocationConfigService(jdbc, scopes, cache, audit, true);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> enabled.create(1, new CreateMapping(10L, 100L, "SITE", LocalDate.of(2026, 1, 1),
                        false, List.of()))).getStatus());
        verifyNoInteractions(jdbc, cache, audit);
    }

    @Test
    void exactLabelsAndBoundedTowerLength() {
        assertEquals("North-3", sourceLabel("North-3", 10, "Tower"));
        for (String value : List.of("", " A", "A ", "All", "12345678901", "A\nB")) {
            assertThrows(CustomMessageException.class, () -> sourceLabel(value, 10, "Tower"));
        }
        assertEquals("A!_!%!!%", prefixPattern("A_%!"));
        assertThrows(CustomMessageException.class, () -> ReportLocationScopeService.validatePage(-1, 25));
        assertThrows(CustomMessageException.class, () -> ReportLocationScopeService.validatePage(0, 101));
    }

    @Test
    void invalidDiscoveryWindowDoesNotQueryMain() {
        when(scopes.configurationScope(1, "view")).thenReturn(scope);
        var service = new ReportLocationConfigService(jdbc, scopes, cache, audit, false);
        assertThrows(CustomMessageException.class, () -> service.sources(1,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), "", 0, 25));
        verifyNoInteractions(jdbc, cache, audit);
    }
}

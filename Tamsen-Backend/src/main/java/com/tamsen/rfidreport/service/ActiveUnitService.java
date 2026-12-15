package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.ActiveUnitReportDTO;
import com.tamsen.rfidreport.dto.ActiveUnitRequest;
import com.tamsen.rfidreport.model.ActiveUnit;
import com.tamsen.rfidreport.repository.ActiveUnitRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
public class ActiveUnitService {

    private static final Logger logger = LoggerFactory.getLogger(ActiveUnitService.class);

    @Autowired
    private ActiveUnitRepository repository;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private DashboardDailyRollupService dashboardDailyRollupService;

    public List<ActiveUnitReportDTO> getReport(String location, String tower, List<String> clientCodes) {
        if (clientCodes == null || clientCodes.isEmpty()) return List.of();
        String locationFilter = "All".equalsIgnoreCase(location) ? null : location;
        String towerFilter = "All".equalsIgnoreCase(tower) ? null : tower;
        List<ActiveUnit> units = repository.findReportRows(clientCodes, locationFilter, towerFilter);

        return units.stream()
                .map(unit -> new ActiveUnitReportDTO(
                        unit.getId(),
                        unit.getTower() != null ? unit.getTower() : "-",
                        unit.getLocation() != null ? unit.getLocation() : "-",
                        unit.getNoOfDevices(),
                        unit.getNoOfDevices() > 0 ? "completed" : "pending",
                        unit.getClientCode(),
                        unit.getState(),
                        unit.getLocation(),
                        unit.getUnitDate()))
                .collect(Collectors.toList());
    }

    @Transactional
    public ActiveUnit addUnit(ActiveUnitRequest request, String clientCode) {
        ActiveUnit unit = new ActiveUnit();
        applyRequest(unit, request, true);
        unit.setClientCode(requireText(clientCode, "A real tenant clientCode is required"));
        ActiveUnit saved = repository.saveAndFlush(unit);
        refreshDashboard(saved, clientCode);
        return saved;
    }

    @Transactional
    public ActiveUnit updateById(Long id, ActiveUnitRequest request, String clientCode) {
        ActiveUnit existing = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Active unit with id " + id + " not found"));

        assertOwnedBy(existing, clientCode);
        applyRequest(existing, request, false);
        ActiveUnit updated = repository.saveAndFlush(existing);
        refreshDashboard(updated, clientCode);
        return updated;
    }

    @Transactional
    public void deleteById(Long id, String clientCode) {
        ActiveUnit existing = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Active unit with id " + id + " not found"));
        assertOwnedBy(existing, clientCode);
        repository.delete(existing);
        repository.flush();
        refreshDashboard(existing, clientCode);
    }

    private void applyRequest(ActiveUnit unit, ActiveUnitRequest request, boolean requireLegacyFields) {
        if (request == null) throw new IllegalArgumentException("Request body is required");

        String city = request.city();
        if (city == null || city.isBlank()) city = request.location();

        if (request.state() != null && !request.state().isBlank()) {
            unit.setState(request.state().trim());
        } else if (requireLegacyFields) {
            throw new IllegalArgumentException("State is required");
        }
        unit.setLocation(requireText(city, "City is required"));
        unit.setTower(requireText(request.tower(), "Tower is required"));

        if (request.noOfDevices() == null || request.noOfDevices() < 1) {
            throw new IllegalArgumentException("Number of devices must be 1 or more");
        }
        unit.setNoOfDevices(request.noOfDevices());
        if (request.date() != null && !request.date().isBlank()) {
            unit.setUnitDate(parseDate(request.date()));
        } else if (requireLegacyFields) {
            throw new IllegalArgumentException("Date is required");
        }
    }

    private LocalDate parseDate(String value) {
        String date = requireText(value, "Date is required");
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Date must use YYYY-MM-DD format");
        }
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
        return value.trim();
    }

    private void assertOwnedBy(ActiveUnit unit, String clientCode) {
        String expected = requireText(clientCode, "A real tenant clientCode is required");
        if (unit.getClientCode() == null || !expected.equalsIgnoreCase(unit.getClientCode().trim())) {
            throw new SecurityException("Active unit belongs to another tenant");
        }
    }

    private void refreshDashboard(ActiveUnit unit, String clientCode) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        dates.add(LocalDate.now());
        if (unit.getUnitDate() != null) dates.add(unit.getUnitDate());
        if (unit.getCreatedAt() != null) dates.add(unit.getCreatedAt().toLocalDate());

        // Rollups use their own transactional repositories. Running them inside
        // the unit write transaction can mark that transaction rollback-only if
        // a concurrent rollup encounters an optimistic-lock race.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cacheService.evictActiveUnitDashboardCaches();
                CompletableFuture.runAsync(() -> {
                    try {
                        for (LocalDate date : dates) {
                            dashboardDailyRollupService.buildDailyRow(clientCode, date);
                            dashboardDailyRollupService.buildDailyRow("ALL", date);
                        }
                    } catch (Exception ex) {
                        logger.error("Active unit saved, but dashboard refresh failed for client={}", clientCode, ex);
                    } finally {
                        cacheService.evictActiveUnitDashboardCaches();
                    }
                });
            }
        });
    }

    @Transactional
    public void deleteByLocationAndTower(String location, String tower) {
        List<ActiveUnit> units = repository.findByLocationAndTower(location, tower);
        repository.deleteAll(units);
    }
}

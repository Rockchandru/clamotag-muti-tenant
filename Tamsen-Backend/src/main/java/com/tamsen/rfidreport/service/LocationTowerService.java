package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.LocationTowerUpsertDto;
import com.tamsen.rfidreport.model.ClientLocationMaster;
import com.tamsen.rfidreport.model.ClientLocationTowerMaster;
import com.tamsen.rfidreport.repository.ClientLocationMasterRepository;
import com.tamsen.rfidreport.repository.ClientLocationTowerMasterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;

/**
 * Service responsible for:
 * - Serving locations/towers for a client from master tables (fast, indexed).
 * - Validating that a client cannot access another client's data.
 * - Cache with Spring Cache (back by Caffeine or Redis in prod).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocationTowerService {

    private static final String ALL = "All";

    private final ClientLocationMasterRepository locationRepo;
    private final ClientLocationTowerMasterRepository towerRepo;

    // ── LOCATIONS ────────────────────────────────────────────────

    /**
     * Returns locations for a client, always prepending "All".
     * Cached per clientCode; evict on master-table writes.
     */
    @Cacheable(value = "locations", key = "#clientCode")
    public LocationTowerUpsertDto getLocations(String clientCode) {
        List<String> raw = StringUtils.hasText(clientCode)
                ? locationRepo.findActiveLocationsByClientCode(clientCode)
                : locationRepo.findAllActiveLocations();
        List<String> result = new ArrayList<>();
        result.add(ALL);
        result.addAll(raw);
        log.debug("Locations for client={}: {}", clientCode, result);
        return LocationTowerUpsertDto.builder().locations(result).build();
    }

    public LocationTowerUpsertDto getLocationsForClients(List<String> clientCodes) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        values.add(ALL);
        for (String clientCode : clientCodes) {
            values.addAll(locationRepo.findActiveLocationsByClientCode(clientCode));
        }
        return LocationTowerUpsertDto.builder().locations(new ArrayList<>(values)).build();
    }

    // ── TOWERS ───────────────────────────────────────────────────

    /**
     * Returns towers for a client.
     * If location is null/blank/"All" → all distinct towers for that client.
     * Otherwise  → towers scoped to that specific location.
     *
     * Security: also validates that the requested location belongs to this client.
     */
    @Cacheable(value = "towers", key = "#clientCode + ':' + #location")
    public LocationTowerUpsertDto getTowers(String clientCode, String location) {
        List<String> raw;

        boolean isAllLocation = !StringUtils.hasText(location) || ALL.equalsIgnoreCase(location);

        if (isAllLocation) {
            raw = StringUtils.hasText(clientCode)
                    ? towerRepo.findActiveTowersByClientCode(clientCode)
                    : towerRepo.findAllActiveTowers();
        } else {
            // Security: ensure this location belongs to the client
            boolean locationAllowed = StringUtils.hasText(clientCode)
                    ? locationRepo.existsByClientCodeAndLocation(clientCode, location)
                    : locationRepo.existsByLocation(location);
            if (!locationAllowed) {
                log.warn("Security: client={} attempted to access location={} — denied", clientCode, location);
                throw new SecurityException("Location does not belong to client");
            }
            raw = StringUtils.hasText(clientCode)
                    ? towerRepo.findActiveTowersByClientCodeAndLocation(clientCode, location)
                    : towerRepo.findAllActiveTowersByLocation(location);
        }

        List<String> result = new ArrayList<>();
        result.add(ALL);
        result.addAll(raw);

        log.debug("Towers for client={}, location={}: {}", clientCode, location, result);
        return LocationTowerUpsertDto.builder()
                .towers(result)
                .selectedLocation(isAllLocation ? ALL : location)
                .build();
    }

    public LocationTowerUpsertDto getTowersForClients(List<String> clientCodes, String location) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        values.add(ALL);
        boolean allLocation = !StringUtils.hasText(location) || ALL.equalsIgnoreCase(location);
        for (String clientCode : clientCodes) {
            if (allLocation) {
                values.addAll(towerRepo.findActiveTowersByClientCode(clientCode));
            } else if (locationRepo.existsByClientCodeAndLocation(clientCode, location)) {
                values.addAll(towerRepo.findActiveTowersByClientCodeAndLocation(clientCode, location));
            }
        }
        return LocationTowerUpsertDto.builder()
                .towers(new ArrayList<>(values))
                .selectedLocation(allLocation ? ALL : location)
                .build();
    }

    // ── ADMIN: Upsert mappings ────────────────────────────────────

    @Transactional
    @CacheEvict(value = {"locations", "towers"}, allEntries = true)
    public void upsertLocation(String clientCode, String location) {
        validateClientCode(clientCode);
        if (!locationRepo.existsByClientCodeAndLocation(clientCode, location)) {
            locationRepo.save(
                    ClientLocationMaster.builder()
                            .clientCode(clientCode)
                            .location(location)
                            .build()
            );
            log.info("Added location={} for client={}", location, clientCode);
        }
    }

    @Transactional
    @CacheEvict(value = {"locations", "towers"}, allEntries = true)
    public void upsertTower(String clientCode, String location, String tower) {
        validateClientCode(clientCode);
        // Ensure location exists first
        upsertLocation(clientCode, location);
        if (!towerRepo.existsByClientCodeAndLocationAndTower(clientCode, location, tower)) {
            towerRepo.save(
                    ClientLocationTowerMaster.builder()
                            .clientCode(clientCode)
                            .location(location)
                            .tower(tower)
                            .build()
            );
            log.info("Added tower={} for client={}, location={}", tower, clientCode, location);
        }
    }

    // ── VALIDATION ────────────────────────────────────────────────

    /**
     * Validates that a given (clientCode, location, tower) triple is consistent.
     * Call from report controllers before executing heavy queries on Main.
     */
    public void validateAccess(String clientCode, String location, String tower) {
        validateClientCode(clientCode);
        if (StringUtils.hasText(location) && !ALL.equalsIgnoreCase(location)) {
            if (!locationRepo.existsByClientCodeAndLocation(clientCode, location)) {
                throw new SecurityException("Location does not belong to client: " + location);
            }
        }
        if (StringUtils.hasText(tower) && !ALL.equalsIgnoreCase(tower)) {
            if (StringUtils.hasText(location) && !ALL.equalsIgnoreCase(location)) {
                if (!towerRepo.existsByClientCodeAndLocationAndTower(clientCode, location, tower)) {
                    throw new SecurityException("Tower does not belong to client/location: " + tower);
                }
            }
        }
    }

    private void validateClientCode(String clientCode) {
        if (!StringUtils.hasText(clientCode)) {
            throw new IllegalArgumentException("clientCode must not be blank");
        }
    }
}

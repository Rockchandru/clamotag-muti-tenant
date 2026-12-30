
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.time.LocalDate;

import com.tamsen.rfidreport.dto.*;

import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.model.DesignationIntervalRules;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.EmployeeSwipe;
import com.tamsen.rfidreport.model.SwipeRecord;
import com.tamsen.rfidreport.repository.*;
import com.tamsen.rfidreport.repository.ClientFoodReportRepository;
import com.tamsen.rfidreport.repository.DesignationIntervalRulesRepository;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.repository.StaffFoodReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.annotation.PostConstruct;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class SummaryService {

    private static final Logger logger = LoggerFactory.getLogger(SummaryService.class);


    private static final DateTimeFormatter PDF_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");     // add for food report
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Kolkata");                         // add for food report

    // cache for resolved client codes (key = normalized location)
    // private final Map<String, String> locationClientCache = new HashMap<>();
    private final Map<String, String> locationClientCache = new ConcurrentHashMap<>(); // new methods use concurrenthashmap
    // private final Map<String, String> locationClientCache = new HashMap<>();
/*
    private static final DateTimeFormatter PDF_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");     // add for food report
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Kolkata");            */             // add for food report


    // Tunable defaults
    private static final long DEFAULT_DEBOUNCE_SECONDS = 30L; // collapse only very close reads
    private static final int DEFAULT_SLOT_INTERVAL_MINUTES = 15; // business slot interval
    private static final int DESIGNATION_WINDOW_MINUTES = 30; // apply only for special designations
    private static final int DEFAULT_INTERVAL_MINUTES = 30; // fallback interval for expected calculation

    // private final Map<String, String> locationClientCache = new ConcurrentHashMap<>(); // new methods use concurrenthashmap

    @Autowired
    private EmployeeSwipeRepository repository;

    @Autowired
    private StaffFoodReportRepository staffrepository;


    @Autowired
    private DesignationIntervalRulesRepository rulesRepo;

    @Autowired
    private ClientFoodReportRepository clientrepository;

    /*@Autowired
    private DesignationIntervalRulesRepository rulesRepo;*/

    @Value("${report.shift.start:6}")
    private int defaultShiftStartHour;


    @Autowired
    private JdbcTemplate jdbcTemplate;


    // cache: reportDate -> (normalizedDesignation -> intervalMinutes)
    private final Map<LocalDate, Map<String, Long>> rulesCache = new ConcurrentHashMap<>();


    /**
     * Resolve clientCode for a given location:
     * - Step 1: get client_code directly from the `main` table (which already has location+client_code).
     * - Step 2: verify that client_code exists in client_details (metadata).
     */
    // Convert report date to inclusive start/end timestamps
    public static java.sql.Timestamp[] toDayTimestamps(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusDays(1).minusNanos(1);
        return new java.sql.Timestamp[]{
                java.sql.Timestamp.valueOf(start),
                java.sql.Timestamp.valueOf(end)
        };
    }

    // Expose towers map safely
    public Map<String, List<String>> getLocationTowers() {
        return Collections.unmodifiableMap(locationTowers);
    }


    // Clear client code cache (useful in dev or when client_details change)
    public void clearClientCodeCache() {
        synchronized (locationClientCache) {
            locationClientCache.clear();
        }
    }

    // DB timezone for epoch calculations; configurable via application.properties       new method add for like roomreport fetching time based full report
    @Value("${report.db.zone:Asia/Kolkata}")
    private String dbZoneIdString;

    private ZoneId dbZone() {
        try {
            return ZoneId.of(dbZoneIdString);
        } catch (Exception ex) {
            return ZoneId.systemDefault();
        }
    }


    // Simple slot holder
    private static class Slot {
        final LocalDateTime start;
        final LocalDateTime end;

        Slot(LocalDateTime s, LocalDateTime e) {
            this.start = s;
            this.end = e;
        }
    }

    private LocalDateTime parseDeviceTimestamp(Object deviceTsObj, LocalDate rowDate, LocalDate reportDate) {
        if (deviceTsObj == null) return null;
        try {
            if (deviceTsObj instanceof java.sql.Timestamp) return ((java.sql.Timestamp) deviceTsObj).toLocalDateTime();
            if (deviceTsObj instanceof Timestamp) return ((Timestamp) deviceTsObj).toLocalDateTime();
            if (deviceTsObj instanceof java.sql.Time) {
                LocalTime lt = ((java.sql.Time) deviceTsObj).toLocalTime();
                return LocalDateTime.of(rowDate != null ? rowDate : reportDate, lt);
            }
            if (deviceTsObj instanceof java.util.Date) {
                return ((java.util.Date) deviceTsObj).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
            }
            String s = deviceTsObj.toString().trim();
            try {
                DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
                return LocalDateTime.parse(s, f);
            } catch (Exception ignored) {}
            try { return LocalDateTime.parse(s); } catch (Exception ignored) {}
            try {
                LocalTime lt = LocalTime.parse(s, DateTimeFormatter.ofPattern("HH:mm:ss"));
                return LocalDateTime.of(rowDate != null ? rowDate : reportDate, lt);
            } catch (Exception ignored) {}
        } catch (Exception ex) { /* fall through */ }
        return null;
    }

    private boolean isDesignationSpecial(String designation) {
        if (designation == null) return false;
        String d = designation.trim().toLowerCase(Locale.ROOT);
        return d.contains("regional manager") || d.contains("executive") || d.contains("system administrator");
    }

    private LocalDateTime roundDownToSlot(LocalDateTime dt, int slotMinutes) {
        if (dt == null || slotMinutes <= 0) return dt;
        int minuteOfDay = dt.getHour() * 60 + dt.getMinute();
        int slotIndex = minuteOfDay / slotMinutes;
        int roundedMinuteOfDay = slotIndex * slotMinutes;
        int hour = roundedMinuteOfDay / 60;
        int minute = roundedMinuteOfDay % 60;
        return LocalDateTime.of(dt.toLocalDate(), LocalTime.of(hour, minute, 0));
    }

    private Map<String, Long> computeEmployeeExpectedSlots(
            List<RoomPunchSummary> summaries,
            Map<String, String> empDesignationMap,
            Map<String, Integer> empIntervalMap,
            int shiftHoursDefault) {

        final int DEFAULT_SLOT_INTERVAL_MINUTES = 30;
        final int DESIGNATION_WINDOW_MINUTES = 60;

        Map<String, List<RoomPunchSummary>> byEmployee = summaries.stream()
                .collect(Collectors.groupingBy(r -> r.getEmployeeNo() == null ? "UNKNOWN" : r.getEmployeeNo(),
                        LinkedHashMap::new, Collectors.toList()));

        Map<String, Long> result = new HashMap<>();
        for (Map.Entry<String, List<RoomPunchSummary>> ent : byEmployee.entrySet()) {
            String emp = ent.getKey();
            if (emp == null || emp.equals("UNKNOWN")) { result.put(emp, 0L); continue; }
            List<RoomPunchSummary> rows = ent.getValue();
            if (rows.isEmpty()) { result.put(emp, 0L); continue; }

            int slotInterval = empIntervalMap.getOrDefault(emp, DEFAULT_SLOT_INTERVAL_MINUTES);
            String desig = empDesignationMap.get(emp);
            if (desig == null || desig.isBlank()) {
                for (RoomPunchSummary r : rows) {
                    if (r.getDesignation() != null && !r.getDesignation().isBlank()) { desig = r.getDesignation(); break; }
                }
            }

            int effectiveSlotInterval = slotInterval;
            if (desig != null && isDesignationSpecial(desig)) effectiveSlotInterval = Math.max(slotInterval, DESIGNATION_WINDOW_MINUTES);

            LocalDateTime firstPunch = rows.stream()
                    .map(RoomPunchSummary::getFirstPunchDevice)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(null);

            if (firstPunch == null) { result.put(emp, 0L); continue; }

            LocalDateTime origin = roundDownToSlot(firstPunch, effectiveSlotInterval);
            int shiftHours = shiftHoursDefault > 0 ? shiftHoursDefault : 24;
            int totalSlots = (int) Math.ceil((shiftHours * 60.0) / (double) effectiveSlotInterval);
            result.put(emp, (long) totalSlots);
        }
        return result;
    }

    // timing download endpoint helper method
    private List<TimingDTO> toTimingDTOs(List<Map<String, Object>> timingMaps) {
        if (timingMaps == null) return List.of();
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss");

        return timingMaps.stream().map(m -> {
            String interval = Objects.toString(m.getOrDefault("bucket", ""), "");
            Object timeObj = m.get("time");
            String timeStr = "";
            if (timeObj instanceof java.time.LocalDateTime) {
                timeStr = ((java.time.LocalDateTime) timeObj).format(timeFmt);
            } else if (timeObj instanceof java.sql.Timestamp) {
                timeStr = ((java.sql.Timestamp) timeObj).toLocalDateTime().format(timeFmt);
            } else {
                timeStr = Objects.toString(timeObj, "");
            }

            String emp = Objects.toString(m.getOrDefault("employeeNo", m.getOrDefault("employeeId", "")), "");
            Object towersObj = m.get("towers");
            String towers = "";
            if (towersObj instanceof Collection) {
                towers = ((Collection<?>) towersObj).stream().map(Object::toString).collect(Collectors.joining(","));
            } else {
                towers = Objects.toString(towersObj, "");
            }

            Integer count = 0;
            Object c = m.get("count");
            if (c instanceof Number) count = ((Number) c).intValue();
            else count = Integer.valueOf(Objects.toString(c, "0"));

            return new TimingDTO(interval, timeStr, emp, towers, count);
        }).collect(Collectors.toList());
    }

    private Map<String, Object> timingDtoToMap(TimingDTO t, String location) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bucket", t.getInterval());
        m.put("time", t.getTime());
        m.put("employeeNo", t.getEmployeeId());
        m.put("location", location);
        m.put("towers", t.getTower() == null ? List.of() : Arrays.asList(t.getTower().split(",")));
        m.put("count", t.getCount() == null ? 0 : t.getCount());
        return m;
    }

    /**
     * Client Code null skip safe without break the application and client cache to run without dp call below the method.
     */

    public String getClientCodeForLocation(String location) {
        if (location == null || location.isBlank()) return null;

        // HTTP requests must never derive or replace tenant scope from a location.
        // Schedulers have no TenantContext and continue to use the DB lookup below.
        if (TenantContext.getTenantScope() != null) {
            return TenantContext.isGlobalScope() ? null : TenantContext.getClientCode();
        }

        return getClientCodeForLocationUnscoped(location);
    }

    /** Scheduler-only lookup when there is no authenticated request scope. */
    public String getClientCodeForLocationUnscoped(String location) {
        if (location == null || location.isBlank()) return null;

        String key = location.trim().toLowerCase(Locale.ROOT);

        // ✅ Fast cache check
        String cached = locationClientCache.get(key);
        if (cached != null) return cached;

        try {
            String sql =
                    "SELECT client_code FROM Main " +
                            "WHERE LOWER(TRIM(location)) = ? " +
                            "AND client_code IS NOT NULL " +
                            "AND LOWER(TRIM(client_code)) <> 'unknown' " +
                            "GROUP BY client_code " +
                            "ORDER BY COUNT(*) DESC " +
                            "LIMIT 1";

            String clientCode = jdbcTemplate.queryForObject(sql, new Object[]{key}, String.class);

            if (clientCode == null || clientCode.isBlank()) {
                logger.warn("⚠️ No valid client_code in Main for location='{}'", key);
                return null;
            }

            try {
                String verified = jdbcTemplate.queryForObject(
                        "SELECT client_code FROM Client_Details WHERE client_code = ? LIMIT 1",
                        new Object[]{clientCode}, String.class
                );

                locationClientCache.put(key, verified); // ✅ cache verified
                return verified;

            } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
                logger.warn("⚠️ client_code '{}' not found in Client_Details for '{}'", clientCode, key);

                locationClientCache.put(key, clientCode); // ✅ cache fallback
                return clientCode;
            }

        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            logger.warn("⚠️ No client_code rows for location='{}'", key);
            return null;
        } catch (Exception ex) {
            logger.error("❌ lookupClientCode error for location='{}': {}", key, ex.getMessage(), ex);
            return null;
        }
    }


    //====================================================== clientcode missing  error


   /* public String getClientCodeForLocation(String location) {
        if (location == null || location.isBlank()) return null;
        String key = location.trim().toLowerCase(Locale.ROOT);
        if (locationClientCache.containsKey(key)) return locationClientCache.get(key);

        try {
            String sql =
                    "SELECT client_code FROM Main " +
                            "WHERE LOWER(TRIM(location)) = ? " +
                            "  AND client_code IS NOT NULL " +
                            "  AND LOWER(TRIM(client_code)) <> 'unknown' " +
                            "GROUP BY client_code " +
                            "ORDER BY COUNT(*) DESC " +
                            "LIMIT 1";

            String clientCode = jdbcTemplate.queryForObject(sql, new Object[]{key}, String.class);
            if (clientCode == null || clientCode.isBlank()) {
                logger.warn("⚠️ lookupClientCode: no valid client_code found in main for location='{}'", key);
               // locationClientCache.put(key, null);
                return null;
            }

            try {
                String verified = jdbcTemplate.queryForObject(
                        "SELECT client_code FROM Client_Details WHERE client_code = ? LIMIT 1",
                        new Object[]{clientCode}, String.class);
                 locationClientCache.put(key, verified);
                return verified;

            } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
                logger.warn("⚠️ client_code '{}' found in main for '{}' but not present in client_details", clientCode, key);
               // locationClientCache.put(key, clientCode);
                return clientCode;
            }
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            logger.warn("⚠️ lookupClientCode: no client_code rows for location='{}'", key);
            //locationClientCache.put(key, null);
            return null;
        } catch (Exception ex) {
            logger.error("❌ lookupClientCode error for location='{}': {}", key, ex.getMessage(), ex);
            //locationClientCache.put(key, null);
            return null;
        }
    }*/

    /**
     * Return configured locations when param is null/blank, otherwise return a normalized single-location list.
     */
    public List<String> getLocationsListOrDefault(String param) {
        // If no param provided, return a stable copy of configured locations (uppercase keys from init())
        if (param == null || param.isBlank()) {
            return Collections.unmodifiableList(new ArrayList<>(locationTowers.keySet()));
        }

        // Normalize single location to match keys used in locationTowers
        String normalized = param.trim().toUpperCase(Locale.ROOT);
        return Collections.singletonList(normalized);
    }


    /*
   //   this is the unsed and error
    public String getClientCodeForLocation(String location) {
        if (location == null || location.isBlank()) return null;
        try {
            // Step 1: get client_code from main table
            String clientCode = jdbcTemplate.queryForObject(
                "SELECT DISTINCT client_code FROM main WHERE LOWER(location) = LOWER(?) LIMIT 1",
                new Object[]{location.trim().toLowerCase()},
                String.class
            );

            // Step 2: verify client_code exists in client_details
            return jdbcTemplate.queryForObject(
                "SELECT client_code FROM client_details WHERE client_code = ? LIMIT 1",
                new Object[]{clientCode},
                String.class
            );
        } catch (Exception e) {
            logger.warn("⚠️ No client code found for {}", location);
            return null;
        }
    }

*/
    // Designation-based swipe frequency (unique keys only)
    public static final Map<String, Duration> swipeFrequency = Map.ofEntries(
            // 15-minute roles
            Map.entry("STAFF NURSE", Duration.ofMinutes(15)),
            Map.entry("JUNIOR STAFF NURSE", Duration.ofMinutes(15)),
            Map.entry("SENIOR STAFF NURSE", Duration.ofMinutes(15)),
            Map.entry("NURSE", Duration.ofMinutes(15)),

            // 30-minute roles
            Map.entry("CARETAKER", Duration.ofMinutes(30)),
            Map.entry("CARETAKER INTERN", Duration.ofMinutes(30)),

            // Coverage / once-per-day roles (24h)
            Map.entry("KITCHEN STAFF", Duration.ofHours(24)),
            Map.entry("AC TECHNICIAN", Duration.ofHours(24)),
            Map.entry("SECURITY", Duration.ofHours(24)),
            Map.entry("MAINTENANCE TECHNICIAN", Duration.ofHours(24)),
            Map.entry("REGIONAL MANAGER", Duration.ofHours(24)),
            Map.entry("SR EXECUTIVE-OPERATIONS", Duration.ofHours(24)),
            Map.entry("EXECUTIVE-OPERATIONS & ADMIN", Duration.ofHours(24)),
            Map.entry("SENIOR EXECUTIVE-DIET & NUTRITION", Duration.ofHours(24)),
            Map.entry("EXECUTIVE WELLNESS COORDINATOR", Duration.ofHours(24)),

            // 8-hour clinical / shift roles
            Map.entry("PHYSIOTHERAPIST", Duration.ofHours(8)),
            Map.entry("INTERN", Duration.ofHours(8)),
            Map.entry("CHIEF MEDICAL OFFICER", Duration.ofHours(8)),
            Map.entry("DUTY MEDICAL OFFICER", Duration.ofHours(8)),

            // Newly added designations (ensure keys are normalized and unique)
            Map.entry("CLINICAL CARE COORDINATOR", Duration.ofHours(8)),
            Map.entry("UNIT MANAGER", Duration.ofHours(24)),
            Map.entry("TRAINEE IT", Duration.ofHours(8)),
            Map.entry("MANAGER IT", Duration.ofHours(24)),
            Map.entry("PHYSICIAN ASSISTANT", Duration.ofHours(8)),

            // Fallback
            Map.entry("UNKNOWN", Duration.ofHours(24))
    );

    // Tower mappings injected from properties (CSV lists)
    @Value("${report.towers.MVL: A,B,C,D,E}")
    public String mvlTowers;
    @Value("${report.towers.Coimbatore: A,B,C,D,E}")
    public String coimbatoreTowers;
    @Value("${report.towers.KKD: A,B,C,D,E}")
    public String KKDTowers;
    @Value("${report.towers.Pallavaram: A,B,C,D,E}")
    public String PallavaramTowers;
    @Value("${report.towers.NLK: A,B,C,D,E}")
    public String NLKTowers;
    @Value("${report.towers.Perungudi: A,B,C,D,E}")
    public String perungudiTowers;
    @Value("${report.towers.ARM: A,B,C,D,E}")
    public String ARMTowers;
    @Value("${report.towers.WFD: A,B,C,D,E}")
    public String WFDTowers;
    @Value("${report.towers.KSV: A,B,C,D,E}")
    public String ksvTowers;
    // @Value("${report.towers.Kasavanahalli: A,B,C,D,E}") public String kasavanahalliTowers;
    @Value("${report.towers.Hyderabad: A,B,C,D,E}")
    public String hyderabadTowers;

    //@Value("&{report.tower.C.I.T Nagar: A}")
    //public String C.I.T Nagar;

    private Map<String, List<String>> locationTowers;

    @PostConstruct
    public void init() {
        locationTowers = new HashMap<>();
        locationTowers.put("MVL", csvToList(mvlTowers));
        locationTowers.put("COIMBATORE", csvToList(coimbatoreTowers));
        locationTowers.put("KKD", csvToList(KKDTowers));
        locationTowers.put("Pallavaram", csvToList(PallavaramTowers));
        locationTowers.put("NLK", csvToList(NLKTowers));
        locationTowers.put("PERUNGUDI", csvToList(perungudiTowers));
        locationTowers.put("ARM", csvToList(ARMTowers));
        locationTowers.put("WFD", csvToList(WFDTowers));
        locationTowers.put("KSV", csvToList(ksvTowers));
        // locationTowers.put("KASAVANAHALLI", csvToList(kasavanahalliTowers));
        locationTowers.put("HYDERABAD", csvToList(hyderabadTowers));
        //locationTowers.put("C.I.T Nagar", csvToList(C.I.T Nagar));


        // make immutable to avoid accidental modification at runtime
        locationTowers = Collections.unmodifiableMap(locationTowers);
    }

    public List<String> csvToList(String csv) {
        if (csv == null || csv.isBlank()) return List.of("A", "B", "C", "D", "E");
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .map(String::toUpperCase)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public String normalizeDesignation(String designation) {
        if (designation == null) return "UNKNOWN";
        return designation.replace("-", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .toUpperCase();
    }

    public String normalizeTower(String tower) {
        if (tower == null) return "UNKNOWN";
        String t = tower.trim().toUpperCase()
                .replace("TOWER-", "")
                .replace("TOWER ", "")
                .replace("TWR-", "")
                .replace("TWR ", "")
                .replace("-", "")
                .trim();
        if (t.length() == 1 && "ABCDE".contains(t)) return t;
        if (t.endsWith("A") || t.endsWith("B") || t.endsWith("C") || t.endsWith("D") || t.endsWith("E")) {
            return t.substring(t.length() - 1);
        }
        return t;
    }


    // Build timing report: bucket raw swipes into intervals (unchanged logic)
    public List<Map<String, Object>> buildTimingReport(List<Object[]> rawSwipes,
                                                       Duration interval,
                                                       LocalDateTime start,
                                                       String employeeNo,
                                                       String location,
                                                       String tower) {
        List<Map<String, Object>> timingData = new ArrayList<>();

        List<SwipeRecord> swipeRecords = rawSwipes.stream()
                .map(cols -> new SwipeRecord(
                        ((Timestamp) cols[0]).toLocalDateTime(),
                        normalizeTower((String) cols[1])
                ))
                .sorted(Comparator.comparing(SwipeRecord::getTime))
                .collect(Collectors.toList());

        long bucketSizeMinutes = Math.max(1, interval.toMinutes());

        // Map bucket -> distinct towers
        Map<Long, Set<String>> bucketToTowers = new HashMap<>();

        for (SwipeRecord record : swipeRecords) {
            String normTower = normalizeTower(record.getTower());

            if (!"All".equalsIgnoreCase(tower) && !normTower.equalsIgnoreCase(tower)) continue;
            if (!locationTowers.getOrDefault(location.toUpperCase(), List.of("A", "B", "C", "D", "E"))
                    .contains(normTower)) continue;

            long minutesSinceMidnight = Duration.between(
                    record.getTime().toLocalDate().atStartOfDay(),
                    record.getTime()
            ).toMinutes();
            long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

            // only add distinct tower once per bucket
            bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
        }

        // Build output rows
        for (Map.Entry<Long, Set<String>> entry : bucketToTowers.entrySet()) {
            long bucketKey = entry.getKey();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bucket", bucketKey);
            row.put("time", start.plusMinutes(bucketKey * bucketSizeMinutes));
            row.put("employeeNo", employeeNo);
            row.put("location", location);
            row.put("towers", entry.getValue());
            row.put("count", entry.getValue().size()); // count = distinct towers only
            timingData.add(row);
        }

        return timingData;
    }

    /**
     * Internal report-rollup entry point. The producer already knows the client
     * identity from its scoped job/request; never infer it again from a label.
     * Retains the legacy punch calculation until normalized rollup cutover.
     */
    public List<EmployeeFloorSummary> getSortedSummariesForClientDateAndLocation(
            String clientCode, LocalDate date, String location) {
        if (clientCode == null || clientCode.isBlank() || "MASTER".equalsIgnoreCase(clientCode)
                || "All".equalsIgnoreCase(clientCode) || date == null
                || location == null || location.isBlank() || "All".equalsIgnoreCase(location.trim())) {
            throw new IllegalArgumentException("A specific client, location and business date are required.");
        }
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusDays(1);
        String loc = location.trim(); // retain legacy normalization until reviewed rollup cutover
        List<Object[]> headers = repository.getEmployeeHeaderData(start, end, loc, clientCode);
        if (headers == null || headers.isEmpty()) return Collections.emptyList();
        List<EmployeeFloorSummary> summaries = buildSummaries(headers, start, end, loc, clientCode, "All");
        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary row) -> row.getExpectedPunch() - row.getTotal())
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));
        return summaries;
    }

    // Client-aware sorted summaries (kept, aligns with your snippet)
    public List<EmployeeFloorSummary> getSortedSummariesForDateAndLocation(LocalDate date, String location, String nameFilter) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        String loc = (location == null || location.isBlank()) ? "All" : location.trim();
        String clientCode = getClientCodeForLocation(loc);
        if (clientCode == null) return Collections.emptyList();

        List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
        if (headerRows.isEmpty()) return Collections.emptyList();

        // Optional filter: starting letters or substring match
        if (nameFilter != null && !nameFilter.isBlank()) {
            String prefixLower = nameFilter.toLowerCase();
            headerRows = headerRows.stream()
                    .filter(r -> ((String) r[2]).toLowerCase().startsWith(prefixLower))
                    .collect(Collectors.toList());
        }

        List<EmployeeFloorSummary> summaries = buildSummaries(headerRows, start, end, loc, clientCode, "All");

        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));

        return summaries;
    }

    /**
     * Build summaries for a list of employee header rows.
     * Each row is expected to contain: [id, employeeId, name, designation, ...]
     */

    public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
                                                     LocalDateTime start,
                                                     LocalDateTime end,
                                                     String location,
                                                     String clientCode,
                                                     String tower) {

        List<EmployeeFloorSummary> summaries = new ArrayList<>();

        // Get the towers for the given location
        List<String> towersForLocation = location == null
                ? List.of("A", "B", "C", "D", "E")
                : locationTowers.getOrDefault(location.toUpperCase(), List.of("A", "B", "C", "D", "E"));

        for (Object[] row : employeeHeaderRows) {
            try {
                if (row[1] == null || row[2] == null || row[3] == null) continue;

                // Extract employee details from header row
                String employeeId = ((String) row[1]).trim();
                String employeeName = ((String) row[2]).trim();
                String rawDesignation = ((String) row[3]).trim();
                String normalizedDesignation = normalizeDesignation(rawDesignation);

                // Determine swipe interval for this designation
                Duration interval = swipeFrequency.getOrDefault(normalizedDesignation, swipeFrequency.get("UNKNOWN"));

                // Fetch all raw swipe records for this employee
                List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(
                        employeeId, start, end, location, clientCode
                );

                // Convert raw swipes to SwipeRecord objects and sort by time
                List<SwipeRecord> swipeRecords = nativeSwipes.stream()
                        .map(cols -> new SwipeRecord(
                                ((Timestamp) cols[0]).toLocalDateTime(),
                                normalizeTower((String) cols[1])
                        ))
                        .sorted(Comparator.comparing(SwipeRecord::getTime))
                        .collect(Collectors.toList());

                // Deduplicate raw swipes (HH:mm:ss)
                Set<String> uniqueRawSwipes = swipeRecords.stream()
                        .map(record -> String.format("%02d:%02d:%02d",
                                record.getTime().getHour(),
                                record.getTime().getMinute(),
                                record.getTime().getSecond()))
                        .collect(Collectors.toSet());
                long rawCount = uniqueRawSwipes.size();

                // Bucket swipes into interval windows
                long bucketSizeMinutes = Math.max(1, interval.toMinutes());
                Map<Long, Set<String>> bucketToTowers = new HashMap<>();

                for (SwipeRecord record : swipeRecords) {
                    String t = record.getTower();
                    if (t == null || t.isBlank()) continue;
                    String normTower = normalizeTower(t);
                    if (!towersForLocation.contains(normTower)) continue;

                    long minutesSinceMidnight = Duration.between(
                            record.getTime().toLocalDate().atStartOfDay(),
                            record.getTime()
                    ).toMinutes();
                    long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

                    bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
                }

                // Count valid punches per tower
                Map<String, Long> towerPunches = new HashMap<>();
                for (String t : towersForLocation) {
                    long count = bucketToTowers.values().stream()
                            .filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
                            .count();
                    towerPunches.put(t, count);
                }

                // Ensure all towers A..E exist
                for (String t : List.of("A", "B", "C", "D", "E")) {
                    towerPunches.putIfAbsent(t, 0L);
                }

                // Apply tower filter if specified
                if (!"All".equalsIgnoreCase(tower)) {
                    towerPunches = towerPunches.entrySet().stream()
                            .filter(e -> e.getKey().equalsIgnoreCase(tower))
                            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                }

                long validPunches = towerPunches.values().stream().mapToLong(Long::longValue).sum();

                // Compute expected punches
                long expected;
                if (!"All".equalsIgnoreCase(tower)) {
                    expected = 1;
                } else if (interval.toHours() >= 24) {
                    expected = towersForLocation.size();
                } else {
                    LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
                    long intervalMinutes = Math.max(1, interval.toMinutes());
                    expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
                }

                long missing = Math.max(expected - validPunches, 0);

                // Build summary object
                summaries.add(new EmployeeFloorSummary(
                        ((Number) row[0]).intValue(), // sNo
                        employeeId,
                        employeeName,
                        rawDesignation,
                        towerPunches,
                        validPunches,
                        missing,
                        expected,
                        rawCount
                ));

            } catch (Exception ex) {
                logger.error("❌ Error processing row (empId={}): {}", row[1], Arrays.toString(row), ex);
            }
        }

        // Sort summaries: shortfall desc, then total asc
        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));

        return summaries;
    }


    // Add inside SummaryService
    public List<EmployeeFloorSummary> buildNonPunchingSummaries(List<Object[]> nonPunchingRows,
                                                                LocalDateTime start,
                                                                LocalDateTime end,
                                                                String location,
                                                                String clientCode) {
        List<EmployeeFloorSummary> summaries = new ArrayList<>();
        for (Object[] row : nonPunchingRows) {
            try {
                if (row[1] == null || row[2] == null || row[3] == null) continue;

                String employeeId = ((String) row[1]).trim();
                String employeeName = ((String) row[2]).trim();
                String designation = ((String) row[3]).trim();

                // Map<String, Long> zeroTowers = new HashMap<>();
                Map<String, Long> zeroTowers = new LinkedHashMap<>();                // new line add
                zeroTowers.put("A", 0L);
                zeroTowers.put("B", 0L);
                zeroTowers.put("C", 0L);
                zeroTowers.put("D", 0L);
                zeroTowers.put("E", 0L);

                summaries.add(new EmployeeFloorSummary(
                        ((Number) row[0]).intValue(),
                        employeeId,
                        employeeName,
                        designation,
                        zeroTowers,
                        0L, // total punches
                        0L, // missing punches
                        0L, // expected punches
                        0L  // raw count
                ));
            } catch (Exception ex) {
                logger.error("Error building non-punching summary: {}", Arrays.toString(row), ex);
            }
        }
        return summaries;
    }


    // performance improvemnt  add new helper methods


    private LocalDateTime toLocalDateTime(Object o) {
        if (o == null) return null;
        if (o instanceof Timestamp) return ((Timestamp) o).toLocalDateTime();
        if (o instanceof LocalDateTime) return (LocalDateTime) o;
        if (o instanceof String) {
            try {
                return LocalDateTime.parse((String) o);
            } catch (Exception ex) {
                return null;
            }
        }
        return null;
    }

    public Map<String, List<Object[]>> batchFetchSwipesForEmployees(List<String> employeeIds,
                                                                    LocalDateTime start,
                                                                    LocalDateTime end,
                                                                    String location,
                                                                    String clientCode) {
        if (employeeIds == null || employeeIds.isEmpty()) return Collections.emptyMap();

        // Protect against extremely large IN lists by batching
        final int BATCH_SIZE = 400; // tune as needed
        Map<String, List<Object[]>> grouped = new LinkedHashMap<>();

        List<List<String>> batches = new ArrayList<>();
        for (int i = 0; i < employeeIds.size(); i += BATCH_SIZE) {
            batches.add(employeeIds.subList(i, Math.min(i + BATCH_SIZE, employeeIds.size())));
        }

        for (List<String> batch : batches) {
            // Build placeholders for this batch: "?, ?, ?"
            String inClause = batch.stream().map(id -> "?").collect(Collectors.joining(","));

            // Build SQL as a normal String (no text block)
            String sql = "SELECT e.employee_no AS employee_no, " +
                    "STR_TO_DATE(CONCAT(e.date, ' ', e.time_from_device), '%Y-%m-%d %H:%i:%s') AS full_time, " +
                    "TRIM(UPPER(e.tower)) AS tower " +
                    "FROM Main e " +
                    "WHERE e.employee_no IN (" + inClause + ") " +
                    "  AND (? IS NULL OR ? = '' OR e.client_code = ?) " +
                    "  AND e.date BETWEEN DATE(?) AND DATE(?) " +
                    "  AND ( " +
                    "       (e.date = DATE(?) AND e.time_from_device >= TIME(?)) " +
                    "    OR (e.date = DATE(?) AND e.time_from_device <= TIME(?)) " +
                    "    OR (e.date > DATE(?) AND e.date < DATE(?)) " +
                    "  ) " +
                    "ORDER BY e.employee_no, full_time";

            // Build params: employeeIds..., clientCode, start, end, start, start, end, end, start, end
            List<Object> params = new ArrayList<>();
            params.addAll(batch);
            params.add(clientCode);
            params.add(clientCode);
            params.add(clientCode);
            params.add(Timestamp.valueOf(start));
            params.add(Timestamp.valueOf(end));
            params.add(Timestamp.valueOf(start));
            params.add(Timestamp.valueOf(start));
            params.add(Timestamp.valueOf(end));
            params.add(Timestamp.valueOf(end));
            params.add(Timestamp.valueOf(start));
            params.add(Timestamp.valueOf(end));

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params.toArray());

            for (Map<String, Object> r : rows) {
                String emp = r.get("employee_no") == null ? "" : r.get("employee_no").toString();
                Object fullTime = r.get("full_time");
                Object tower = r.get("tower");
                grouped.computeIfAbsent(emp, k -> new ArrayList<>()).add(new Object[]{fullTime, tower});
            }
        }

        return grouped;
    }


    public EmployeeFloorSummary buildSummaryForEmployee(Object[] headerRow,
                                                        List<Object[]> empSwipes,
                                                        LocalDateTime start,
                                                        LocalDateTime end,
                                                        String location,
                                                        String clientCode,
                                                        String towerParam) {
        int sNo = 0;
        if (headerRow[0] instanceof Number) sNo = ((Number) headerRow[0]).intValue();
        String employeeId = headerRow[1] == null ? "" : headerRow[1].toString().trim();
        String employeeName = headerRow[2] == null ? "" : headerRow[2].toString().trim();
        String rawDesignation = headerRow.length > 3 && headerRow[3] != null ? headerRow[3].toString().trim() : "UNKNOWN";
        String normalizedDesignation = normalizeDesignation(rawDesignation);
        // Duration interval = swipeFrequency.getOrDefault(normalizedDesignation, swipeFrequency.get("UNKNOWN"));


        // CHANGED: use DB-driven rule first, fallback to static map
        long intervalMinutes = getIntervalMinutesForDesignation(normalizedDesignation, start.toLocalDate());
        Duration interval = Duration.ofMinutes(Math.max(1, intervalMinutes));


        List<SwipeRecord> swipeRecords = empSwipes.stream().map(cols -> {
            LocalDateTime ts = toLocalDateTime(cols.length > 0 ? cols[0] : null);
            String towerRaw = cols.length > 1 && cols[1] != null ? cols[1].toString() : null;
            return new SwipeRecord(ts, normalizeTower(towerRaw));
        }).filter(r -> r.getTime() != null).sorted(Comparator.comparing(SwipeRecord::getTime)).collect(Collectors.toList());

        Set<Integer> uniqueRawSwipes = swipeRecords.stream()
                .map(r -> r.getTime().toLocalTime().toSecondOfDay())
                .collect(Collectors.toSet());
        long rawCount = uniqueRawSwipes.size();

        long bucketSizeMinutes = Math.max(1, interval.toMinutes());
        Map<Long, Set<String>> bucketToTowers = new TreeMap<>();
        List<String> towersForLocation = Optional.ofNullable(location)
                .map(loc -> locationTowers.getOrDefault(loc.toUpperCase(), List.of("A", "B", "C", "D", "E")))
                .orElse(List.of("A", "B", "C", "D", "E"));

        for (SwipeRecord record : swipeRecords) {
            String normTower = record.getTower();
            if (!"ALL".equalsIgnoreCase(towerParam) && !normTower.equalsIgnoreCase(towerParam)) continue;
            if (!towersForLocation.contains(normTower)) continue;
            long minutesSinceMidnight = Duration.between(record.getTime().toLocalDate().atStartOfDay(), record.getTime()).toMinutes();
            long bucketKey = Math.floorDiv(minutesSinceMidnight, bucketSizeMinutes);
            bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
        }

        Map<String, Long> towerPunches = new LinkedHashMap<>();
        for (String t : towersForLocation) {
            long count = bucketToTowers.values().stream().filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t))).count();
            towerPunches.put(t, count);
        }

        long validPunches = towerPunches.values().stream().mapToLong(Long::longValue).sum();

        long expected;
        if (!"ALL".equalsIgnoreCase(towerParam)) expected = 1L;
        else if (interval.toHours() >= 24) expected = towersForLocation.size();
        else {
            LocalDateTime shiftStart = start.toLocalDate().atTime(defaultShiftStartHour, 0);
            long intervalMins = Math.max(1, interval.toMinutes());
            long shiftMinutes = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes();
            expected = (long) Math.ceil(shiftMinutes / (double) intervalMinutes);
        }

        long missing = Math.max(expected - validPunches, 0);

        return new EmployeeFloorSummary(sNo, employeeId, employeeName, rawDesignation, towerPunches, validPunches, missing, expected, rawCount);
    }


    // get the vendor  location for main table . dynamicaly
    public List<String> getLocationsForClient(String clientCode) {
        return repository.findLocationsByClientCode(clientCode);
    }


    // get the vendor based tower for main table . dynamicaly
    public List<String> getTowersForClient(String clientCode) {
        return repository.findTowersByClientCode(clientCode);

    }

    //====================================================new report logic here below


    // -------------------------
    // DB-driven designation rules
    // -------------------------
    private String desigKey(String designation) {
        if (designation == null) return "UNKNOWN";
        return designation.replace("-", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .toUpperCase(Locale.ROOT);
    }

    public Map<String, Long> loadRulesForDate(LocalDate asOfDate) {
        if (asOfDate == null) asOfDate = LocalDate.now();
        return rulesCache.computeIfAbsent(asOfDate, d -> {
            List<Object[]> rows = repository.findRulesEffectiveOn(d);
            Map<String, Long> map = new LinkedHashMap<>();
            if (rows == null) return Collections.unmodifiableMap(map);
            for (Object[] r : rows) {
                String rawDesig = r.length > 1 && r[1] != null ? r[1].toString() : "UNKNOWN";
                String key = desigKey(rawDesig);
                Long interval = 0L;
                try {
                    interval = r.length > 2 && r[2] != null ? Long.parseLong(r[2].toString()) : 0L;
                } catch (Exception ex) {
                    interval = 0L;
                }
                map.putIfAbsent(key, interval);
            }
            return Collections.unmodifiableMap(map);
        });
    }

    public long getIntervalMinutesForDesignation(String designation, LocalDate reportDate) {
        Map<String, Long> rules = loadRulesForDate(reportDate == null ? LocalDate.now() : reportDate);
        String key = desigKey(designation);
        Long val = rules.get(key);
        if (val != null && val > 0) return val;

        Duration d = swipeFrequency.getOrDefault(key, swipeFrequency.get("UNKNOWN"));
        if (d != null) return Math.max(1, d.toMinutes());


        return 1440L;
    }

    public void clearRulesCache() {
        rulesCache.clear();
    }


    // -------------------------
    // Room report driver (implements your SQL logic)
    // -------------------------
    private LocalDateTime toLocalDateTimeFromDateAndTime(Object dateObj, Object timeObj) {
        try {
            LocalDate date;
            if (dateObj instanceof java.sql.Date) date = ((java.sql.Date) dateObj).toLocalDate();
            else date = LocalDate.parse(dateObj.toString());
            LocalTime time;
            if (timeObj instanceof java.sql.Time) time = ((java.sql.Time) timeObj).toLocalTime();
            else if (timeObj instanceof java.sql.Timestamp)
                time = ((java.sql.Timestamp) timeObj).toLocalDateTime().toLocalTime();
            else time = LocalTime.parse(timeObj.toString());
            return LocalDateTime.of(date, time);
        } catch (Exception ex) {
            logger.debug("Failed to parse date/time: dateObj={}, timeObj={}", dateObj, timeObj);
            return null;
        }
    }

    @Transactional(readOnly = true)
    public List<RoomPunchSummary> getRoomSummaryForEmployeeShiftAware(
            String employeeFilter,
            LocalDate reportDate,
            String location,
            String clientCode,
            int shiftHoursDefault,
            int dayShiftStartHour,
            int nightShiftStartHour) {

        final int DEFAULT_INTERVAL_MINUTES = 30;
        final long DEFAULT_DEBOUNCE_SECONDS = 30L; // treat reads within 30s as bounce
        if (reportDate == null) reportDate = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        java.sql.Date sqlDate = java.sql.Date.valueOf(reportDate);

        // 1) Fetch raw rows (expected layout: [room, employeeNo, name, designation, date, device_ts, tower])
        List<Object[]> raw = repository.fetchSwipesForDate(sqlDate, location, clientCode);
        if (raw == null) raw = Collections.emptyList();

        // 2) Optional employee filter
        if (employeeFilter != null && !employeeFilter.isBlank()) {
            String ef = employeeFilter.trim();
            raw = raw.stream()
                    .filter(r -> ef.equals(Objects.toString(r[1], "")))
                    .collect(Collectors.toList());
        }

        // 3) Report updated timestamp (for PDF header)
        Timestamp reportUpdatedTs = repository.findMaxTimeOfSheetUpdate(sqlDate, location, clientCode);
        LocalDateTime reportUpdatedAt = reportUpdatedTs == null ? null : reportUpdatedTs.toLocalDateTime();

        // 4) Metadata caches
        Map<String, String> empNameMap = new HashMap<>();
        Map<String, String> empDesignationMap = new HashMap<>();
        Map<String, String> empLocationMap = new HashMap<>();

        // 5) Build rawByComposite (employee||room) -> list of LocalDateTime
        Map<String, List<LocalDateTime>> rawByComposite = new LinkedHashMap<>();
        for (Object[] row : raw) {
            String room = row.length > 0 && row[0] != null ? row[0].toString().trim() : null;
            String emp = row.length > 1 && row[1] != null ? row[1].toString().trim() : null;
            String name = row.length > 2 && row[2] != null ? row[2].toString().trim() : null;
            String desig = row.length > 3 && row[3] != null ? row[3].toString().trim() : null;

            if (emp != null) {
                if (name != null && !name.isBlank()) empNameMap.putIfAbsent(emp, name);
                if (desig != null && !desig.isBlank()) empDesignationMap.putIfAbsent(emp, desig);
                if (room != null && !room.isBlank()) empLocationMap.putIfAbsent(emp, room);
            }

            // parse date column (optional) to help parse time-only values
            LocalDate rowDate = null;
            if (row.length > 4 && row[4] != null) {
                Object dateObj = row[4];
                try {
                    if (dateObj instanceof java.sql.Date) rowDate = ((java.sql.Date) dateObj).toLocalDate();
                    else if (dateObj instanceof java.util.Date) rowDate = ((java.util.Date) dateObj).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                    else rowDate = LocalDate.parse(dateObj.toString());
                } catch (Exception ignored) { rowDate = null; }
            }

            // parse device timestamp (index 5 preferred)
            LocalDateTime deviceDateTime = parseDeviceTimestamp(row.length > 5 ? row[5] : null, rowDate, reportDate);
            // fallback: try index 4 if it contains timestamp
            if (deviceDateTime == null && row.length > 4 && row[4] != null) {
                deviceDateTime = parseDeviceTimestamp(row[4], rowDate, reportDate);
            }

            if (deviceDateTime == null) {
                if (logger != null) logger.debug("Skipping row with invalid device timestamp: emp={}, room={}, rawTimeObj={}", emp, room, row.length > 5 ? row[5] : null);
                continue;
            }

            String empKey = emp == null ? "UNKNOWN" : emp;
            String roomKey = room == null ? "UNKNOWN" : room;
            String composite = empKey + "||" + roomKey;
            rawByComposite.computeIfAbsent(composite, k -> new ArrayList<>()).add(deviceDateTime);
        }

        // 6) Deduplicate & sort per composite
        for (Map.Entry<String, List<LocalDateTime>> ent : rawByComposite.entrySet()) {
            Set<LocalDateTime> dedup = new TreeSet<>(ent.getValue());
            ent.setValue(new ArrayList<>(dedup));
        }

        // 7) Build empIntervalMap (per employee) from designation rules with fallback
        Map<String, Integer> empIntervalMap = new HashMap<>();
        for (String composite : rawByComposite.keySet()) {
            String emp = composite.split("\\|\\|", 2)[0];
            if (emp == null || emp.equals("UNKNOWN")) continue;
            if (empIntervalMap.containsKey(emp)) continue;

            String desig = empDesignationMap.get(emp);
            if (desig == null) {
                for (Object[] r : raw) {
                    if (r == null || r.length < 4) continue;
                    String empFromRow = r[1] == null ? null : r[1].toString();
                    if (!Objects.equals(emp, empFromRow)) continue;
                    String desFromRow = r[3] == null ? null : r[3].toString();
                    if (desFromRow != null && !desFromRow.isBlank()) {
                        desig = desFromRow;
                        empDesignationMap.putIfAbsent(emp, desig);
                        break;
                    }
                }
            }

            int interval = DEFAULT_INTERVAL_MINUTES;
            if (desig != null && !desig.isBlank()) {
                try {
                    Optional<DesignationIntervalRules> ruleOpt =
                            rulesRepo.findFirstByDesignationIgnoreCaseAndEffectiveDateLessThanEqualOrderByEffectiveDateDesc(desig.trim(), reportDate);
                    if (ruleOpt.isPresent() && ruleOpt.get().getIntervalMinutes() != null) {
                        interval = ruleOpt.get().getIntervalMinutes();
                    }
                } catch (Exception ignored) { /* keep default */ }
            }
            empIntervalMap.put(emp, interval);
        }

        // 8) Collapse, debounce, pair and compute minutes per composite
        Map<String, Integer> compositeAllPunch = new HashMap<>();
        Map<String, Integer> compositeActualPairs = new HashMap<>();
        Map<String, Long> compositeTotalMinutes = new HashMap<>();
        Map<String, LocalDateTime> compositeFirst = new HashMap<>();
        Map<String, LocalDateTime> compositeLast = new HashMap<>();

        for (Map.Entry<String, List<LocalDateTime>> ent : rawByComposite.entrySet()) {
            String composite = ent.getKey();
            String emp = composite.split("\\|\\|", 2)[0];
            int interval = empIntervalMap.getOrDefault(emp, DEFAULT_INTERVAL_MINUTES);

            List<LocalDateTime> times = new ArrayList<>(ent.getValue());
            if (times.isEmpty()) {
                compositeAllPunch.put(composite, 0);
                compositeActualPairs.put(composite, 0);
                compositeTotalMinutes.put(composite, 0L);
                compositeFirst.put(composite, null);
                compositeLast.put(composite, null);
                continue;
            }

            times.sort(Comparator.naturalOrder());

            // Debounce collapse: remove bounces within DEFAULT_DEBOUNCE_SECONDS
            List<LocalDateTime> debounced = new ArrayList<>();
            LocalDateTime lastKept = null;
            for (LocalDateTime t : times) {
                if (lastKept == null) { lastKept = t; debounced.add(t); continue; }
                long diffSec = Duration.between(lastKept, t).getSeconds();
                if (diffSec < DEFAULT_DEBOUNCE_SECONDS) continue; // bounce -> skip
                lastKept = t;
                debounced.add(t);
            }

            // Collapse timestamps within 'interval' minutes (keep first timestamp of window).
            List<LocalDateTime> collapsed = new ArrayList<>();
            LocalDateTime windowStart = null;
            for (LocalDateTime t : debounced) {
                if (windowStart == null) { windowStart = t; collapsed.add(t); continue; }
                long diffMinutes = Duration.between(windowStart, t).getSeconds() / 60;
                if (diffMinutes < interval) continue; // duplicate within collapse window -> skip
                windowStart = t;
                collapsed.add(t);
            }

            // Pair collapsed timestamps into (0,1),(2,3) and compute minutes (rounded)
            int allPunch = collapsed.size();
            int pairs = 0;
            long minutesSum = 0L;
            for (int i = 0; i + 1 < collapsed.size(); i += 2) {
                LocalDateTime in = collapsed.get(i);
                LocalDateTime out = collapsed.get(i + 1);
                if (in == null || out == null) continue;
                if (out.isAfter(in)) {
                    long durationSec = Duration.between(in, out).getSeconds();
                    long mins = Math.round(durationSec / 60.0);
                    if (mins >= 1 && mins <= 720) {
                        minutesSum += mins;
                        pairs++;
                    }
                }
            }

            compositeAllPunch.put(composite, allPunch);
            compositeActualPairs.put(composite, pairs);
            compositeTotalMinutes.put(composite, minutesSum);
            compositeFirst.put(composite, collapsed.isEmpty() ? null : collapsed.get(0));
            compositeLast.put(composite, collapsed.isEmpty() ? null : collapsed.get(collapsed.size() - 1));
        }

        // 9) Compute employee-level expected slots (once per employee)
        Map<String, Integer> designationShiftHours = new HashMap<>();
        designationShiftHours.put("Caretaker", 12);
        designationShiftHours.put("Caretaker - Intern", 12);
        designationShiftHours.put("Caretaker-Intern", 12);
        designationShiftHours.put("Staff Nurse", 12);
        designationShiftHours.put("Junior Staff Nurse", 12);
        designationShiftHours.put("Senior Staff Nurse", 12);
        designationShiftHours.put("Physiotherapist", 8);
        designationShiftHours.put("Executive - Wellness Coordinator", 24);
        designationShiftHours.put("Executive-Operations", 24);
        designationShiftHours.put("System Administrator", 24);

        // Build temporary summaries (per composite) to compute expected slots using firstPunchDevice
        List<RoomPunchSummary> tempSummaries = new ArrayList<>();
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for (String composite : rawByComposite.keySet()) {
            String[] parts = composite.split("\\|\\|", 2);
            String emp = parts.length > 0 ? parts[0] : "UNKNOWN";
            String room = parts.length > 1 ? parts[1] : parts[0];

            RoomPunchSummary s = new RoomPunchSummary();
            s.setEmployeeNo(emp.equals("UNKNOWN") ? null : emp);
            s.setName(empNameMap.getOrDefault(emp, ""));
            s.setDesignation(empDesignationMap.getOrDefault(emp, ""));
            s.setRoomNo(room);
            s.setDate(reportDate.format(dtf));
            s.setFirstPunchDevice(compositeFirst.get(composite));
            s.setLastPunchDevice(compositeLast.get(composite));
         //   s.setAllPunch(compositeAllPunch.getOrDefault(composite, 0));
            s.setActualPunch(compositeActualPairs.getOrDefault(composite, 0));
            s.setTotalMinutes(compositeTotalMinutes.getOrDefault(composite, 0L));
            s.setIntervalMinutes(empIntervalMap.getOrDefault(emp, DEFAULT_INTERVAL_MINUTES));
            s.setReportUpdatedAt(reportUpdatedAt);
            tempSummaries.add(s);
        }

        // compute expected slots per employee (pure function)
        Map<String, Long> empExpectedSlots = computeEmployeeExpectedSlots(tempSummaries, empDesignationMap, empIntervalMap, shiftHoursDefault);

        // 10) Build final per-row summaries by pairing collapsed timestamps into rows
        List<RoomPunchSummary> summaries = new ArrayList<>();
        for (String composite : rawByComposite.keySet()) {
            String[] parts = composite.split("\\|\\|", 2);
            String emp = parts.length > 0 ? parts[0] : "UNKNOWN";
            String room = parts.length > 1 ? parts[1] : parts[0];

            List<LocalDateTime> collapsed = rawByComposite.getOrDefault(composite, Collections.emptyList());
           // int collapsedCount = collapsed.size();

            int collapsedCount = compositeAllPunch.getOrDefault(composite, 0);

            for (int i = 0; i < collapsed.size(); i += 2) {
                LocalDateTime in = collapsed.get(i);
                LocalDateTime out = (i + 1 < collapsed.size()) ? collapsed.get(i + 1) : null;

                RoomPunchSummary s = new RoomPunchSummary();
                s.setEmployeeNo(emp.equals("UNKNOWN") ? null : emp);
                s.setName(empNameMap.getOrDefault(emp, ""));
                s.setDesignation(empDesignationMap.getOrDefault(emp, ""));
                s.setRoomNo(room);
                s.setReportUpdatedAt(reportUpdatedAt);
                s.setFirstPunchDevice(in);
                s.setLastPunchDevice(out);
               // s.setAllPunch(collapsedCount); // representative collapsed count
                if (i == 0) {
                  //  s.setAllPunch(collapsedCount);
                } else {
                   // s.setAllPunch(0);
                }
                if (out != null && out.isAfter(in)) {
                    long secs = Duration.between(in, out).getSeconds();
                    if (secs < 0) secs = 0;
                    if (secs > 12 * 3600) secs = 0; // ignore unrealistic long durations
                    if (secs > 0) {
                        s.setActualPunch(1);
                        long mins = Math.round(secs / 60.0);
                        s.setTotalMinutes(mins);
                        try { s.setTotalHours((double) (mins / 60) + ((mins % 60) / 100.0)); } catch (Exception ignored) {}
                    } else {
                        s.setActualPunch(0);
                        s.setTotalMinutes(0L);
                        try { s.setTotalHours(0.0); } catch (Exception ignored) {}
                    }
                } else {
                    s.setActualPunch(0);
                    s.setTotalMinutes(0L);
                    try { s.setTotalHours(0.0); } catch (Exception ignored) {}
                }

                s.setIntervalMinutes(empIntervalMap.getOrDefault(emp, DEFAULT_INTERVAL_MINUTES));
                s.setExpectedPunch(0L); // per-room expected remains 0
                s.setExpectedPunch(empExpectedSlots.getOrDefault(emp, 0L)); // canonical employee expected
                s.setLocation(empLocationMap.getOrDefault(emp, ""));
                s.setDate(reportDate.format(dtf));

                summaries.add(s);
            }
        }

        // 11) Stable sort: employeeNo, roomNo, inTime
        summaries.sort(Comparator
                .comparing((RoomPunchSummary r) -> r.getEmployeeNo(), Comparator.nullsFirst(String::compareTo))
                .thenComparing(r -> r.getRoomNo(), Comparator.nullsFirst(String::compareTo))
                .thenComparing(r -> r.getFirstPunchDevice(), Comparator.nullsFirst(LocalDateTime::compareTo)));

        // 12) set sNo sequentially
        int idx = 1;
        for (RoomPunchSummary r : summaries) r.setsNo(idx++);

        // 13) For backward compatibility: set expectedPunch only on first row per employee (PDF may read this)
        Set<String> seenEmp = new HashSet<>();
        for (RoomPunchSummary row : summaries) {
            String emp = row.getEmployeeNo();
            if (emp == null) continue;
            if (!seenEmp.contains(emp)) {
                long empExpected = empExpectedSlots.getOrDefault(emp, 0L);
                row.setExpectedPunch(empExpected); // first row shows employee expected
                seenEmp.add(emp);
            } else {
                row.setExpectedPunch(0L);
            }
        }

        // 14) Append REPORT TOTAL and EXPECTED (sum) rows
      //  long sumAllPunch = summaries.stream().mapToLong(RoomPunchSummary::getAllPunch).sum();
        long sumActualPunch = summaries.stream().mapToLong(RoomPunchSummary::getActualPunch).sum();
        long sumMinutes = summaries.stream().mapToLong(RoomPunchSummary::getTotalMinutes).sum();
        long sumExpected = empExpectedSlots.values().stream().mapToLong(Long::longValue).sum();

        RoomPunchSummary totalRow = new RoomPunchSummary();
        totalRow.setRoomNo("TOTAL");
        totalRow.setDate(reportDate.format(dtf));
        totalRow.setTotalMinutes(sumMinutes);
        long totalH = sumMinutes / 60;
        long totalM = sumMinutes % 60;
        try { totalRow.setTotalHours(totalH + (totalM / 100.0)); } catch (Exception ignored) {}
        totalRow.setActualPunch((int) sumActualPunch);
     //   totalRow.setAllPunch((int) sumAllPunch);
        totalRow.setIntervalMinutes(DEFAULT_INTERVAL_MINUTES);
        summaries.add(totalRow);

        RoomPunchSummary expectedRow = new RoomPunchSummary();
        expectedRow.setRoomNo("EXPECTED (sum)");
        expectedRow.setDate(reportDate.format(dtf));
      //  expectedRow.setAllPunch((int) Math.max(0, sumExpected));
        expectedRow.setIntervalMinutes(DEFAULT_INTERVAL_MINUTES);
        summaries.add(expectedRow);

        // 15) set reportUpdatedAt on each row (if DTO supports it)
        for (RoomPunchSummary r : summaries) {
            try { r.setReportUpdatedAt(reportUpdatedAt); } catch (Exception ignored) {}
        }

        return summaries;
    }


        /**
         * Fetch and return trimmed staff food rows for the given date/location/client.
         * Only returns columns: employeeNo, name, location, designation, placeType, breakfast, lunch, dinner, sNo, date.
         */

        public List<StaffFoodRow> getStaffFoodReport (LocalDate reportDate, String location, String clientCode){
            if (reportDate == null) reportDate = LocalDate.now(REPORT_ZONE).minusDays(1);

            List<Object[]> raw = staffrepository.fetchStaffFoodReportByDate(reportDate, location, clientCode);
            if (raw == null) raw = Collections.emptyList();

            List<StaffFoodRow> rows = new ArrayList<>(raw.size());
            for (Object[] r : raw) {
                // Defensive mapping: check length and nulls
                String emp = r.length > 0 && r[0] != null ? r[0].toString() : "";
                String name = r.length > 1 && r[1] != null ? r[1].toString() : "";
                String loc = r.length > 2 && r[2] != null ? r[2].toString() : (location == null ? "" : location);
                String des = r.length > 3 && r[3] != null ? r[3].toString() : "";
                String placeType = r.length > 4 && r[4] != null ? r[4].toString() : "Dining";
                String breakfast = r.length > 5 && r[5] != null ? r[5].toString() : "N";
                String lunch = r.length > 6 && r[6] != null ? r[6].toString() : "N";
                String dinner = r.length > 7 && r[7] != null ? r[7].toString() : "N";

                StaffFoodRow row = new StaffFoodRow();
                row.setEmployeeNo(emp);
                row.setName(name);
                row.setLocation(loc);
                row.setDesignation(des);
                row.setPlaceType(placeType);
                row.setBreakfast(breakfast);
                row.setLunch(lunch);
                row.setDinner(dinner);
                row.setDate(reportDate.format(PDF_DATE_FMT));
                rows.add(row);
            }

            // Sort by location then employeeNo to match SQL ORDER BY
            rows.sort(Comparator.comparing(StaffFoodRow::getLocation, Comparator.nullsFirst(String::compareTo))
                    .thenComparing(StaffFoodRow::getEmployeeNo, Comparator.nullsFirst(String::compareTo)));

            // Assign sNo sequentially
            for (int i = 0; i < rows.size(); i++) rows.get(i).setsNo(i + 1);

            return rows;
        }



// client report

        public List<StaffFoodRow> getClientFoodReport (LocalDate reportDate, String location, String clientCode,
                String designation, String placeType){
            if (reportDate == null) reportDate = LocalDate.now(REPORT_ZONE).minusDays(1);

            List<Object[]> raw = clientrepository.fetchClientFoodReportByDate(reportDate, location, clientCode, designation, placeType);
            if (raw == null) raw = Collections.emptyList();

            List<StaffFoodRow> rows = new ArrayList<>(raw.size());
            DateTimeFormatter display = DateTimeFormatter.ofPattern("dd/MM/yyyy");

            for (Object[] r : raw) {
                StaffFoodRow row = new StaffFoodRow();
                row.setEmployeeNo(r.length > 0 && r[0] != null ? r[0].toString() : "");
                row.setName(r.length > 1 && r[1] != null ? r[1].toString() : "");
                row.setLocation(r.length > 2 && r[2] != null ? r[2].toString() : (location == null ? "" : location));
                row.setPlaceType(r.length > 3 && r[3] != null ? r[3].toString() : (placeType == null ? "Dining" : placeType));
                row.setDesignation(r.length > 4 && r[4] != null ? r[4].toString() : (designation == null ? "" : designation));
                row.setBreakfast(r.length > 5 && r[5] != null ? r[5].toString() : "N");
                row.setLunch(r.length > 6 && r[6] != null ? r[6].toString() : "N");
                row.setDinner(r.length > 7 && r[7] != null ? r[7].toString() : "N");
                row.setDate(reportDate.format(display));
                rows.add(row);
            }

            rows.sort(Comparator.comparing(StaffFoodRow::getLocation, Comparator.nullsFirst(String::compareTo))
                    .thenComparing(StaffFoodRow::getEmployeeNo, Comparator.nullsFirst(String::compareTo)));

            for (int i = 0; i < rows.size(); i++) rows.get(i).setsNo(i + 1);

            return rows;
        }


        // this below the new report deviation report

    // ============================================================================
// ADD THESE METHODS INTO SummaryService.java (paste alongside existing methods)
// ============================================================================

    /**
     * Normalize a comma-separated designation filter param into the upper-cased,
     * trimmed CSV format expected by FIND_IN_SET in the repository queries.
     * Blank/null => no filter (all designations).
     */
    public String normalizeDesignationCsv(String designationParam) {
        if (designationParam == null || designationParam.isBlank()) return null;
        return Arrays.stream(designationParam.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.joining(","));
    }

    /**
     * Build Designation Room Report rows from the repository's GROUP BY rollup.
     *
     * One row = one employee + one room. A single doctor who visited
     * three different rooms will produce three rows here.
     *
     * missingPunch = max(expected - actual, 0).
     * visitStatus is derived in the DTO getter — not stored here.
     * No internal boolean flags (deviation/underPunched/overPunched) —
     * missingPunch and visitStatus carry all the information a manager needs.
     */
    public List<DesignationRoomSummary> buildDesignationRoomSummaries(
            List<Object[]> rows, LocalDate start, LocalDate end) {

        List<DesignationRoomSummary> out = new ArrayList<>();
        if (rows == null) return out;

        // span in minutes across the full date range (used to compute expected visits)
        long spanMinutes = Math.max(1, java.time.temporal.ChronoUnit.MINUTES.between(
                start.atStartOfDay(), end.plusDays(1).atStartOfDay()));

        int sNo = 1;
        for (Object[] r : rows) {
            // column order matches findDesignationRoomSummary query:
            // 0=designation, 1=employeeId, 2=employeeName, 3=roomNumber,
            // 4=tower, 5=location, 6=punchCount, 7=firstPunch, 8=lastPunch
            String designation  = r.length > 0 && r[0] != null ? r[0].toString() : "UNKNOWN";
            String employeeId   = r.length > 1 && r[1] != null ? r[1].toString() : "";
            String employeeName = r.length > 2 && r[2] != null ? r[2].toString() : "";
            String roomNumber   = r.length > 3 && r[3] != null ? r[3].toString() : "";
            String tower        = r.length > 4 && r[4] != null ? r[4].toString() : "";
            String location     = r.length > 5 && r[5] != null ? r[5].toString() : "";
            long punchCount     = r.length > 6 && r[6] != null ? ((Number) r[6]).longValue() : 0L;
            String firstPunch   = r.length > 7 && r[7] != null ? r[7].toString() : "";
            String lastPunch    = r.length > 8 && r[8] != null ? r[8].toString() : "";

            // expected visits = date range span / designation's interval
            // reuses your existing DB-rule + static-map logic — no duplicate code
            long intervalMinutes = getIntervalMinutesForDesignation(designation, start);
            long expected        = Math.max(1, spanMinutes / Math.max(1, intervalMinutes));
            long missing         = Math.max(0, expected - punchCount);

            DesignationRoomSummary row =
                    new DesignationRoomSummary();
            row.setsNo(sNo++);
            row.setDesignation(designation);
            row.setEmployeeId(employeeId);
            row.setEmployeeName(employeeName);
            row.setRoomNumber(roomNumber);
            row.setTower(tower);
            row.setLocation(location);
            row.setPunchCount(punchCount);
            row.setFirstPunch(firstPunch);
            row.setLastPunch(lastPunch);
            row.setIntervalMinutes(intervalMinutes);
            row.setExpectedPunch(expected);
            row.setMissingPunch(missing);
            // visitStatus is computed in the DTO getter — nothing to set here

            out.add(row);
        }
        return out;
    }

    }




















// un used below the code       -------------------//



/*

    public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
            LocalDateTime start,
            LocalDateTime end,
            String location,
            String clientCode,
            String tower) {
        List<EmployeeFloorSummary> summaries = new ArrayList<>();
        List<String> towersForLocation = location == null
            ? List.of("A","B","C","D","E")
            : locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"));

        for (Object[] row : employeeHeaderRows) {
            try {
                if (row[1] == null || row[2] == null || row[3] == null) continue;

                String employeeId = ((String) row[1]).trim();
                String employeeName = ((String) row[2]).trim();
                String rawDesignation = ((String) row[3]).trim();
                String normalizedDesignation = normalizeDesignation(rawDesignation);

                Duration interval = swipeFrequency.getOrDefault(normalizedDesignation, swipeFrequency.get("UNKNOWN"));

                // Fetch raw swipes — FIXED: include clientCode to match repository signature
                List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(
                    employeeId, start, end, location, clientCode
                );

                List<SwipeRecord> swipeRecords = nativeSwipes.stream()
                    .map(cols -> new SwipeRecord(
                        ((Timestamp) cols[0]).toLocalDateTime(),
                        normalizeTower((String) cols[1])
                    ))
                    .sorted(Comparator.comparing(SwipeRecord::getTime))
                    .collect(Collectors.toList());

                // Raw dedup
                Set<String> uniqueRawSwipes = swipeRecords.stream()
                    .map(record -> String.format("%02d:%02d:%02d",
                        record.getTime().getHour(),
                        record.getTime().getMinute(),
                        record.getTime().getSecond()))
                    .collect(Collectors.toSet());
                long rawCount = uniqueRawSwipes.size();

                // Bucket conflict fix
                long bucketSizeMinutes = Math.max(1, interval.toMinutes());
                Map<Long, Set<String>> bucketToTowers = new HashMap<>();
                Map<Long, LocalDateTime> bucketToTime = new HashMap<>();

                for (SwipeRecord record : swipeRecords) {
                    String t = record.getTower();
                    if (t == null || t.isBlank()) continue;
                    String normTower = normalizeTower(t);
                    if (!towersForLocation.contains(normTower)) continue;

                    long minutesSinceMidnight = Duration.between(
                        record.getTime().toLocalDate().atStartOfDay(),
                        record.getTime()
                    ).toMinutes();
                    long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

                    bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
                    bucketToTime.putIfAbsent(bucketKey, record.getTime());
                }

                // Compute per-tower valid punches
                Map<String, Long> towerPunches = new HashMap<>();
                for (String t : towersForLocation) {
                    long count = bucketToTowers.values().stream()
                        .filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
                        .count();
                    towerPunches.put(t, count);
                }

                // Ensure A..E exist
                towerPunches.putIfAbsent("A", 0L);
                towerPunches.putIfAbsent("B", 0L);
                towerPunches.putIfAbsent("C", 0L);
                towerPunches.putIfAbsent("D", 0L);
                towerPunches.putIfAbsent("E", 0L);

                // ✅ Apply tower filter
                if (!"All".equalsIgnoreCase(tower)) {
                    towerPunches = towerPunches.entrySet().stream()
                        .filter(e -> e.getKey().equalsIgnoreCase(tower))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                }

                long validPunches = towerPunches.values().stream().mapToLong(Long::longValue).sum();

                // Expected punches
                long expected;
                if (!"All".equalsIgnoreCase(tower)) {
                    expected = 1; // only one tower expected
                } else if (interval.toHours() >= 24) {
                    expected = towersForLocation.size();
                } else {
                    LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
                    long intervalMinutes = Math.max(1, interval.toMinutes());
                    expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
                }

                long missing = Math.max(expected - validPunches, 0);

                // Build summary
                summaries.add(new EmployeeFloorSummary(
                    ((Number) row[0]).intValue(),
                    employeeId,
                    employeeName,
                    rawDesignation,
                    towerPunches,
                    validPunches,
                    missing,
                    expected,
                    rawCount
                ));

                // Audit log
                bucketToTime.forEach((bucket, time) -> {
                    logger.debug("⏱ Valid punch bucket={} time={} towers={}", bucket, time, bucketToTowers.get(bucket));
                });

                logger.info("📊 [{}] {} | Loc={} | Interval={} | Raw={} | Valid={} | Expected={} | Missing={} | Towers={} | Avail={}",
                    employeeId, normalizedDesignation, location, interval, rawCount, validPunches, expected, missing,
                    towerPunches, towersForLocation);

            } catch (Exception ex) {
                logger.error("❌ Error processing row (empId={}): {}", row[1], Arrays.toString(row), ex);
            }
        }

        return summaries;
    }
    */

/*
    // Add inside SummaryService
    public List<EmployeeFloorSummary> buildNonPunchingSummaries(List<Object[]> nonPunchingRows,
                                                                LocalDateTime start,
                                                                LocalDateTime end,
                                                                String location,
                                                                String clientCode) {
        List<EmployeeFloorSummary> summaries = new ArrayList<>();
        for (Object[] row : nonPunchingRows) {
            try {
                if (row[1] == null || row[2] == null || row[3] == null) continue;

                String employeeId = ((String) row[1]).trim();
                String employeeName = ((String) row[2]).trim();
                String designation = ((String) row[3]).trim();

                Map<String, Long> zeroTowers = new HashMap<>();
                zeroTowers.put("A", 0L);
                zeroTowers.put("B", 0L);
                zeroTowers.put("C", 0L);
                zeroTowers.put("D", 0L);
                zeroTowers.put("E", 0L);

                summaries.add(new EmployeeFloorSummary(
                        ((Number) row[0]).intValue(),
                        employeeId,
                        employeeName,
                        designation,
                        zeroTowers,
                        0L, // total punches
                        0L, // missing punches
                        0L, // expected punches
                        0L  // raw count
                ));
            } catch (Exception ex) {
                logger.error("Error building non-punching summary: {}", Arrays.toString(row), ex);
            }
        }
        return summaries;
    }
}























/*package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.SwipeRecord;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.annotation.PostConstruct;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SummaryService {

    private static final Logger logger = LoggerFactory.getLogger(SummaryService.class);

    @Autowired
    private EmployeeSwipeRepository repository;

    @Value("${report.shift.start:6}")
    private int defaultShiftStartHour;


    @Autowired private JdbcTemplate jdbcTemplate;
    public String getClientCodeForLocation(String location) {
    	try {
    	return jdbcTemplate.queryForObject( "SELECT client_code FROM Client_Details WHERE LOWER(location) = LOWER(?) LIMIT 1", new Object[]{location.trim().toLowerCase()}, String.class ); }
         catch (Exception e) {
        	 logger.warn("⚠️ No client code found for {}", location);
        	 return null; } }

  /*  public List<EmployeeFloorSummary> getSortedSummariesForDateAndLocation(LocalDate date, String location) {
    	LocalDateTime start = date.atStartOfDay();
    	LocalDateTime end = start.plusHours(24);
    	String clientCode = getClientCodeForLocation(location);
    	if (clientCode == null) return Collections.emptyList();
    	List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, location, clientCode);
    	if (headerRows == null || headerRows.isEmpty())
    		return Collections.emptyList();
    	List<EmployeeFloorSummary> summaries = buildSummaries(headerRows, start, end, location, clientCode, "All");
    	summaries.sort(Comparator.comparingLong(s -> (s.getExpectedPunch() - s.getTotal())).reversed() .thenComparingLong(EmployeeFloorSummary::getTotal));
    	return summaries; }
    */
 // Designation-based swipe frequency (unique keys only)
  /*  public static final Map<String, Duration> swipeFrequency = Map.ofEntries(
        // 15-minute roles
        Map.entry("STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("JUNIOR STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("SENIOR STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("NURSE", Duration.ofMinutes(15)),

        // 30-minute roles
        Map.entry("CARETAKER", Duration.ofMinutes(30)),
        Map.entry("CARETAKER INTERN", Duration.ofMinutes(30)),

        // Coverage / once-per-day roles (24h)
        Map.entry("KITCHEN STAFF", Duration.ofHours(24)),
        Map.entry("AC TECHNICIAN", Duration.ofHours(24)),
        Map.entry("SECURITY", Duration.ofHours(24)),
        Map.entry("MAINTENANCE TECHNICIAN", Duration.ofHours(24)),
        Map.entry("REGIONAL MANAGER", Duration.ofHours(24)),
        Map.entry("SR EXECUTIVE-OPERATIONS", Duration.ofHours(24)),
        Map.entry("EXECUTIVE-OPERATIONS & ADMIN", Duration.ofHours(24)),
        Map.entry("SENIOR EXECUTIVE-DIET & NUTRITION", Duration.ofHours(24)),
        Map.entry("EXECUTIVE WELLNESS COORDINATOR", Duration.ofHours(24)),

        // 8-hour clinical / shift roles
        Map.entry("PHYSIOTHERAPIST", Duration.ofHours(8)),
        Map.entry("INTERN", Duration.ofHours(8)),
        Map.entry("CHIEF MEDICAL OFFICER", Duration.ofHours(8)),
        Map.entry("DUTY MEDICAL OFFICER", Duration.ofHours(8)),

        // Newly added designations (ensure keys are normalized and unique)
        Map.entry("CLINICAL CARE COORDINATOR", Duration.ofHours(8)),
        Map.entry("UNIT MANAGER", Duration.ofHours(24)),
        Map.entry("TRAINEE IT", Duration.ofHours(8)),
        Map.entry("MANAGER IT", Duration.ofHours(24)),
        Map.entry("PHYSICIAN ASSISTANT", Duration.ofHours(8)),

        // Fallback
        Map.entry("UNKNOWN", Duration.ofHours(24))
    );


    // Tower mappings injected from properties (CSV lists)
    @Value("${report.towers.MVL: A,B,C,D,E}") public String mvlTowers;
    @Value("${report.towers.Coimbatore: A,B,C,D,E}") public String coimbatoreTowers;
    @Value("${report.towers.Kochi: A,B,C,D,E}") public String kochiTowers;
    @Value("${report.towers.Pallavaram: A }") public String pallavaramTowers;
    @Value("${report.towers.Neelankarai: A,B,C,D,E}") public String neelankaraiTowers;
    @Value("${report.towers.Perungudi: A,B,C,D,E}") public String perungudiTowers;
    @Value("${report.towers.Arumbakkam: A,B,C,D,E}") public String arumbakkamTowers;
    @Value("${report.towers.Whitefield: A,B,C,D,E}") public String whitefieldTowers;
    @Value("${report.towers.Kasavanahalli: A,B}") public String kasavanahalliTowers;
    @Value("${report.towers.Hyderabad: A,B,C,D,E}") public String hyderabadTowers;

    private Map<String, List<String>> locationTowers;

    @PostConstruct
    public void init() {
        locationTowers = new HashMap<>();
        locationTowers.put("MVL", csvToList(mvlTowers));
        locationTowers.put("COIMBATORE", csvToList(coimbatoreTowers));
        locationTowers.put("KOCHI", csvToList(kochiTowers));
        locationTowers.put("PALLAVARAM", csvToList(pallavaramTowers));
        locationTowers.put("NEELANKARAI", csvToList(neelankaraiTowers));
        locationTowers.put("PERUNGUDI", csvToList(perungudiTowers));
        locationTowers.put("ARUMBAKKAM", csvToList(arumbakkamTowers));
        locationTowers.put("WHITEFIELD", csvToList(whitefieldTowers));
        locationTowers.put("KASAVANAHALLI", csvToList(kasavanahalliTowers));
        locationTowers.put("HYDERABAD", csvToList(hyderabadTowers));
    }

    public List<String> csvToList(String csv) {
    	if (csv == null || csv.isBlank())
    		return List.of("A","B","C","D","E");
    	return Arrays.stream(csv.split(","))
    			.map(String::trim)
    			.map(String::toUpperCase)
    			.filter(s -> !s.isEmpty())
    			.toList(); }

    public String normalizeDesignation(String designation) {
        if (designation == null) return "UNKNOWN";
        return designation.replace("-", " ")
                          .replaceAll("\\s+", " ")
                          .trim()
                          .toUpperCase();
    }

    public String normalizeTower(String tower) {
        if (tower == null) return "UNKNOWN";
        String t = tower.trim().toUpperCase()
                .replace("TOWER-", "")
                .replace("TOWER ", "")
                .replace("TWR-", "")
                .replace("TWR ", "")
                .replace("-", "")
                .trim();
        if (t.length() == 1 && "ABCDE".contains(t)) return t;
        if (t.endsWith("A") || t.endsWith("B") || t.endsWith("C") || t.endsWith("D") || t.endsWith("E")) {
            return t.substring(t.length() - 1);
        }
        return t;
    }




 // existing buildSummaries(...) should remain unchanged

  /* public List<EmployeeFloorSummary> getSortedSummariesForDateAndLocation(LocalDate date, String location) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusHours(24);
        List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, location);
        if (headerRows == null || headerRows.isEmpty()) return Collections.emptyList();
        List<EmployeeFloorSummary> summaries = buildSummaries(headerRows, start, end, location);
        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));
        return summaries;
    }
    */
   /* public List<EmployeeFloorSummary> getPage(List<EmployeeFloorSummary> sortedSummaries, int page, int size) {
        int total = sortedSummaries.size();
        int from = Math.min((page - 1) * size, total);
        int to = Math.min(from + size, total);
        if (from >= to) return Collections.emptyList();
        return sortedSummaries.subList(from, to);
    }

 // Backward-compatible version: defaults tower to "All"
 // Backward-compatible overloads
   /* public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows, LocalDateTime start, LocalDateTime end, String location) {
    	return buildSummaries(employeeHeaderRows, start, end, location, getClientCodeForLocation(location), "All"); }

    public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows, LocalDateTime start, LocalDateTime end, String location, String tower) {
    	return buildSummaries(employeeHeaderRows, start, end, location, getClientCodeForLocation(location), tower); }


 // Build timing report: bucket raw swipes into intervals
    public List<Map<String,Object>> buildTimingReport(List<Object[]> rawSwipes,
            Duration interval,
            LocalDateTime start,
            String employeeNo,
            String location,
            String tower) {
List<Map<String,Object>> timingData = new ArrayList<>();

List<SwipeRecord> swipeRecords = rawSwipes.stream()
.map(cols -> new SwipeRecord(
((Timestamp) cols[0]).toLocalDateTime(),
normalizeTower((String) cols[1])
))
.sorted(Comparator.comparing(SwipeRecord::getTime))
.collect(Collectors.toList());

long bucketSizeMinutes = Math.max(1, interval.toMinutes());

// Map bucket -> distinct towers
Map<Long, Set<String>> bucketToTowers = new HashMap<>();

for (SwipeRecord record : swipeRecords) {
String normTower = normalizeTower(record.getTower());

if (!"All".equalsIgnoreCase(tower) && !normTower.equalsIgnoreCase(tower)) continue;
if (!locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"))
.contains(normTower)) continue;

long minutesSinceMidnight = Duration.between(
record.getTime().toLocalDate().atStartOfDay(),
record.getTime()
).toMinutes();
long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

// only add distinct tower once per bucket
bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
}

// Build output rows
for (Map.Entry<Long, Set<String>> entry : bucketToTowers.entrySet()) {
long bucketKey = entry.getKey();
Map<String,Object> row = new LinkedHashMap<>();
row.put("bucket", bucketKey);
row.put("time", start.plusMinutes(bucketKey * bucketSizeMinutes));
row.put("employeeNo", employeeNo);
row.put("location", location);
row.put("towers", entry.getValue());
row.put("count", entry.getValue().size()); // count = distinct towers only
timingData.add(row);
}

return timingData;
}

 // Client-aware sorted summaries
    public List<EmployeeFloorSummary> getSortedSummariesForDateAndLocation(LocalDate date, String location) {
    	LocalDateTime start = date.atStartOfDay();
    	LocalDateTime end = start.plusHours(24);
    	String clientCode = getClientCodeForLocation(location);
    	if (clientCode == null)
    		return Collections.emptyList();
    	List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, location, clientCode);
    	if (headerRows == null || headerRows.isEmpty()) return Collections.emptyList();
    	List<EmployeeFloorSummary> summaries = buildSummaries(headerRows, start, end, location, clientCode, "All");
    	summaries.sort(Comparator .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal())) .reversed() .thenComparingLong(EmployeeFloorSummary::getTotal));
    	return summaries; }

    /**
     * Build summaries for a list of employee header rows.
     * Each row is expected to contain: [id, employeeId, name, designation, ...]
     */


 /*   public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
            LocalDateTime start,
            LocalDateTime end,
            String location,
            String clientCode,
            String tower) {
List<EmployeeFloorSummary> summaries = new ArrayList<>();
List<String> towersForLocation = location == null
? List.of("A","B","C","D","E")
: locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"));

for (Object[] row : employeeHeaderRows) {
try {
if (row[1] == null || row[2] == null || row[3] == null) continue;

String employeeId = ((String) row[1]).trim();
String employeeName = ((String) row[2]).trim();
String rawDesignation = ((String) row[3]).trim();
String normalizedDesignation = normalizeDesignation(rawDesignation);

Duration interval = swipeFrequency.getOrDefault(normalizedDesignation, swipeFrequency.get("UNKNOWN"));

// Fetch raw swipes
List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(employeeId, start, end, location, clientCode);

List<SwipeRecord> swipeRecords = nativeSwipes.stream()
.map(cols -> new SwipeRecord(
((Timestamp) cols[0]).toLocalDateTime(),
normalizeTower((String) cols[1])
))
.sorted(Comparator.comparing(SwipeRecord::getTime))
.collect(Collectors.toList());

// Raw dedup
Set<String> uniqueRawSwipes = swipeRecords.stream()
.map(record -> String.format("%02d:%02d:%02d",
record.getTime().getHour(),
record.getTime().getMinute(),
record.getTime().getSecond()))
.collect(Collectors.toSet());
long rawCount = uniqueRawSwipes.size();

// Bucket conflict fix
long bucketSizeMinutes = Math.max(1, interval.toMinutes());
Map<Long, Set<String>> bucketToTowers = new HashMap<>();
Map<Long, LocalDateTime> bucketToTime = new HashMap<>();

for (SwipeRecord record : swipeRecords) {
String t = record.getTower();
if (t == null || t.isBlank()) continue;
String normTower = normalizeTower(t);
if (!towersForLocation.contains(normTower)) continue;

long minutesSinceMidnight = Duration.between(
record.getTime().toLocalDate().atStartOfDay(),
record.getTime()
).toMinutes();
long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
bucketToTime.putIfAbsent(bucketKey, record.getTime());
}

// Compute per-tower valid punches
Map<String, Long> towerPunches = new HashMap<>();
for (String t : towersForLocation) {
long count = bucketToTowers.values().stream()
.filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
.count();
towerPunches.put(t, count);
}

// Ensure A..E exist
towerPunches.putIfAbsent("A", 0L);
towerPunches.putIfAbsent("B", 0L);
towerPunches.putIfAbsent("C", 0L);
towerPunches.putIfAbsent("D", 0L);
towerPunches.putIfAbsent("E", 0L);

// ✅ Apply tower filter
if (!"All".equalsIgnoreCase(tower)) {
towerPunches = towerPunches.entrySet().stream()
.filter(e -> e.getKey().equalsIgnoreCase(tower))
.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
}

long validPunches = towerPunches.values().stream().mapToLong(Long::longValue).sum();

// Expected punches
long expected;
if (!"All".equalsIgnoreCase(tower)) {
expected = 1; // only one tower expected
} else if (interval.toHours() >= 24) {
expected = towersForLocation.size();
} else {
LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
long intervalMinutes = Math.max(1, interval.toMinutes());
expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
}

long missing = Math.max(expected - validPunches, 0);

// Build summary
summaries.add(new EmployeeFloorSummary(
((Number) row[0]).intValue(),
employeeId,
employeeName,
rawDesignation,
towerPunches,
validPunches,
missing,
expected,
rawCount
));

// Audit log
bucketToTime.forEach((bucket, time) -> {
logger.debug("⏱ Valid punch bucket={} time={} towers={}", bucket, time, bucketToTowers.get(bucket));
});

logger.info("📊 [{}] {} | Loc={} | Interval={} | Raw={} | Valid={} | Expected={} | Missing={} | Towers={} | Avail={}",
employeeId, normalizedDesignation, location, interval, rawCount, validPunches, expected, missing,
towerPunches, towersForLocation);

} catch (Exception ex) {
logger.error("❌ Error processing row (empId={}): {}", row[1], Arrays.toString(row), ex);
}
}

return summaries;
}
}

    */















 /*
package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.SwipeRecord;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.annotation.PostConstruct;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SummaryService {

    private static final Logger logger = LoggerFactory.getLogger(SummaryService.class);

    // cache for resolved client codes (key = normalized location)
    private final Map<String, String> locationClientCache = new HashMap<>();

    @Autowired
    private EmployeeSwipeRepository repository;

    @Value("${report.shift.start:6}")
    private int defaultShiftStartHour;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Designation-based swipe frequency (unique keys only)
    public static final Map<String, Duration> swipeFrequency = Map.ofEntries(
        Map.entry("STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("JUNIOR STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("SENIOR STAFF NURSE", Duration.ofMinutes(15)),
        Map.entry("NURSE", Duration.ofMinutes(15)),
        Map.entry("CARETAKER", Duration.ofMinutes(30)),
        Map.entry("CARETAKER INTERN", Duration.ofMinutes(30)),
        Map.entry("KITCHEN STAFF", Duration.ofHours(24)),
        Map.entry("AC TECHNICIAN", Duration.ofHours(24)),
        Map.entry("SECURITY", Duration.ofHours(24)),
        Map.entry("MAINTENANCE TECHNICIAN", Duration.ofHours(24)),
        Map.entry("REGIONAL MANAGER", Duration.ofHours(24)),
        Map.entry("SR EXECUTIVE-OPERATIONS", Duration.ofHours(24)),
        Map.entry("EXECUTIVE-OPERATIONS & ADMIN", Duration.ofHours(24)),
        Map.entry("SENIOR EXECUTIVE-DIET & NUTRITION", Duration.ofHours(24)),
        Map.entry("EXECUTIVE WELLNESS COORDINATOR", Duration.ofHours(24)),
        Map.entry("PHYSIOTHERAPIST", Duration.ofHours(8)),
        Map.entry("INTERN", Duration.ofHours(8)),
        Map.entry("CHIEF MEDICAL OFFICER", Duration.ofHours(8)),
        Map.entry("DUTY MEDICAL OFFICER", Duration.ofHours(8)),
        Map.entry("CLINICAL CARE COORDINATOR", Duration.ofHours(8)),
        Map.entry("UNIT MANAGER", Duration.ofHours(24)),
        Map.entry("TRAINEE IT", Duration.ofHours(8)),
        Map.entry("MANAGER IT", Duration.ofHours(24)),
        Map.entry("PHYSICIAN ASSISTANT", Duration.ofHours(8)),
        Map.entry("UNKNOWN", Duration.ofHours(24))
    );

    // Tower mappings injected from properties (CSV lists)
    @Value("${report.towers.MVL: A,B,C,D,E}") public String mvlTowers;
    @Value("${report.towers.Coimbatore: A,B,C,D,E}") public String coimbatoreTowers;
    @Value("${report.towers.Kochi: A,B,C,D,E}") public String kochiTowers;
    @Value("${report.towers.Pallavaram: A,B,C,D,E}") public String pallavaramTowers;
    @Value("${report.towers.Neelankarai: A,B,C,D,E}") public String neelankaraiTowers;
    @Value("${report.towers.Perungudi: A,B,C,D,E}") public String perungudiTowers;
    @Value("${report.towers.Arumbakkam: A,B,C,D,E}") public String arumbakkamTowers;
    @Value("${report.towers.Whitefield: A,B,C,D,E}") public String whitefieldTowers;
    @Value("${report.towers.KSV: A,B,C,D,E}") public String ksvTowers;
    @Value("${report.towers.Hyderabad: A,B,C,D,E}") public String hyderabadTowers;

    private Map<String, List<String>> locationTowers;

    @PostConstruct
    public void init() {
        Map<String, List<String>> map = new HashMap<>();
        map.put("MVL", csvToList(mvlTowers));
        map.put("COIMBATORE", csvToList(coimbatoreTowers));
        map.put("KOCHI", csvToList(kochiTowers));
        map.put("PALLAVARAM", csvToList(pallavaramTowers));
        map.put("NEELANKARAI", csvToList(neelankaraiTowers));
        map.put("PERUNGUDI", csvToList(perungudiTowers));
        map.put("ARUMBAKKAM", csvToList(arumbakkamTowers));
        map.put("WHITEFIELD", csvToList(whitefieldTowers));
        map.put("KSV", csvToList(ksvTowers));
        map.put("HYDERABAD", csvToList(hyderabadTowers));
        locationTowers = Collections.unmodifiableMap(map);
    }

    public List<String> csvToList(String csv) {
        if (csv == null || csv.isBlank()) return List.of("A","B","C","D","E");
        return Arrays.stream(csv.split(","))
                     .map(String::trim)
                     .map(String::toUpperCase)
                     .filter(s -> !s.isEmpty())
                     .toList();
    }

    public Map<String, List<String>> getLocationTowers() {
        return Collections.unmodifiableMap(locationTowers);
    }

    public void clearClientCodeCache() {
        synchronized (locationClientCache) {
            locationClientCache.clear();
        }
    }

    public static java.sql.Timestamp[] toDayTimestamps(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusDays(1).minusNanos(1);
        return new java.sql.Timestamp[] {
            java.sql.Timestamp.valueOf(start),
            java.sql.Timestamp.valueOf(end)
        };
    }

    /**
     * Resolve clientCode for a given location:
     * - Query Main table grouped by client_code and return the most frequent client_code for the location.
     * - Verify existence in Client_Details if possible.
     */


/*
public String getClientCodeForLocation(String location) {
    if (location == null || location.isBlank()) return null;
    String key = location.trim().toLowerCase(Locale.ROOT);

    try {
        String sql =
                "SELECT client_code FROM Main " +
                        "WHERE LOWER(TRIM(location)) = ? " +
                        "  AND client_code IS NOT NULL " +
                        "  AND LOWER(TRIM(client_code)) <> 'unknown' " +
                        "GROUP BY client_code " +
                        "ORDER BY COUNT(*) DESC " +
                        "LIMIT 1";

        String clientCode = jdbcTemplate.queryForObject(sql, new Object[]{ key }, String.class);
        if (clientCode == null || clientCode.isBlank()) {
            logger.warn("lookupClientCode: no valid client_code found in main for location='{}'", key);
            return null;
        }

        try {
            String verified = jdbcTemplate.queryForObject(
                    "SELECT client_code FROM Client_Details WHERE client_code = ? LIMIT 1",
                    new Object[]{ clientCode }, String.class);
            return verified;
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            logger.warn("client_code '{}' found in main for '{}' but not present in client_details", clientCode, key);
            return clientCode;
        }
    } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
        logger.warn("lookupClientCode: no client_code rows for location='{}'", key);
        return null;
    } catch (Exception ex) {
        logger.error("lookupClientCode error for location='{}': {}", key, ex.getMessage(), ex);
        return null;
    }
}

public String normalizeDesignation(String designation) {
    if (designation == null) return "UNKNOWN";
    return designation.replace("-", " ")
            .replaceAll("\\s+", " ")
            .trim()
            .toUpperCase();
}

public String normalizeTower(String tower) {
    if (tower == null) return "UNKNOWN";
    String t = tower.trim().toUpperCase()
            .replace("TOWER-", "")
            .replace("TOWER ", "")
            .replace("TWR-", "")
            .replace("TWR ", "")
            .replace("-", "")
            .trim();
    if (t.length() == 1 && "ABCDE".contains(t)) return t;
    if (t.endsWith("A") || t.endsWith("B") || t.endsWith("C") || t.endsWith("D") || t.endsWith("E")) {
        return t.substring(t.length() - 1);
    }
    return t;
}

// Build timing report: bucket raw swipes into intervals
public List<Map<String,Object>> buildTimingReport(List<Object[]> rawSwipes,
                                                  Duration interval,
                                                  LocalDateTime start,
                                                  String employeeNo,
                                                  String location,
                                                  String tower) {
    List<Map<String,Object>> timingData = new ArrayList<>();

    List<SwipeRecord> swipeRecords = rawSwipes.stream()
            .map(cols -> new SwipeRecord(
                    ((Timestamp) cols[0]).toLocalDateTime(),
                    normalizeTower(cols.length > 1 && cols[1] != null ? cols[1].toString() : null)
            ))
            .sorted(Comparator.comparing(SwipeRecord::getTime))
            .collect(Collectors.toList());

    long bucketSizeMinutes = Math.max(1, interval.toMinutes());

    // Map bucket -> distinct towers
    Map<Long, Set<String>> bucketToTowers = new HashMap<>();

    for (SwipeRecord record : swipeRecords) {
        String normTower = normalizeTower(record.getTower());

        if (!"All".equalsIgnoreCase(tower) && !normTower.equalsIgnoreCase(tower)) continue;
        if (!locationTowers.getOrDefault(location == null ? "" : location.toUpperCase(), List.of("A","B","C","D","E"))
                .contains(normTower)) continue;

        long minutesSinceMidnight = Duration.between(
                record.getTime().toLocalDate().atStartOfDay(),
                record.getTime()
        ).toMinutes();
        long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

        // only add distinct tower once per bucket
        bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
    }

    // Build output rows
    for (Map.Entry<Long, Set<String>> entry : bucketToTowers.entrySet()) {
        long bucketKey = entry.getKey();
        Map<String,Object> row = new LinkedHashMap<>();
        row.put("bucket", bucketKey);
        row.put("time", start.plusMinutes(bucketKey * bucketSizeMinutes));
        row.put("employeeNo", employeeNo);
        row.put("location", location);
        row.put("towers", entry.getValue());
        row.put("count", entry.getValue().size()); // count = distinct towers only
        timingData.add(row);
    }

    return timingData;
}

// Client-aware sorted summaries
public List<EmployeeFloorSummary> getSortedSummariesForDateAndLocation(LocalDate date, String location, String nameFilter) {
    LocalDateTime start = date.atStartOfDay();
    LocalDateTime end = start.plusHours(24);

    String loc = (location == null || location.isBlank()) ? "All" : location.trim();
    String clientCode = getClientCodeForLocation(loc);
    if (clientCode == null) return Collections.emptyList();

    List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
    if (headerRows == null || headerRows.isEmpty()) return Collections.emptyList();

    // Optional filter: starting letters or substring match
    if (nameFilter != null && !nameFilter.isBlank()) {
        String prefixLower = nameFilter.toLowerCase();
        headerRows = headerRows.stream()
                .filter(r -> r[2] != null && ((String) r[2]).toLowerCase().startsWith(prefixLower))
                .collect(Collectors.toList());
    }

    List<EmployeeFloorSummary> summaries = buildSummaries(headerRows, start, end, loc, clientCode, "All", nameFilter);

    summaries.sort(Comparator
            .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
            .reversed()
            .thenComparingLong(EmployeeFloorSummary::getTotal));

    return summaries;
}

/**
 * Build non-punching summaries (employees present in header but with no swipes).
 */



/*
public List<EmployeeFloorSummary> buildNonPunchingSummaries(List<Object[]> nonPunchingRows,
                                                            LocalDateTime start,
                                                            LocalDateTime end,
                                                            String location,
                                                            String clientCode) {
    List<EmployeeFloorSummary> summaries = new ArrayList<>();
    if (nonPunchingRows == null || nonPunchingRows.isEmpty()) return summaries;

    for (Object[] row : nonPunchingRows) {
        try {
            if (row == null || row.length < 4) continue;
            if (row[1] == null || row[2] == null || row[3] == null) continue;

            String employeeId = row[1].toString().trim();
            String employeeName = row[2].toString().trim();
            String designation = row[3].toString().trim();

            Map<String, Long> zeroTowers = new LinkedHashMap<>();
            zeroTowers.put("A", 0L);
            zeroTowers.put("B", 0L);
            zeroTowers.put("C", 0L);
            zeroTowers.put("D", 0L);
            zeroTowers.put("E", 0L);

            EmployeeFloorSummary summary = new EmployeeFloorSummary(
                    ((Number) row[0]).intValue(),
                    employeeId,
                    employeeName,
                    designation,
                    zeroTowers,
                    0L, // total punches
                    0L, // missing punches
                    0L, // expected punches
                    0L  // raw count
            );

            summary.setLocation(location == null || location.isBlank() ? "All" : location);
            summaries.add(summary);
        } catch (Exception ex) {
            logger.error("Error building non-punching summary: {}", Arrays.toString(row), ex);
        }
    }
    return summaries;
}

/**
 * Primary buildSummaries method with optional nameFilter.
 * This is the canonical implementation used by controllers.
 */

/*
public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
                                                 LocalDateTime start,
                                                 LocalDateTime end,
                                                 String location,
                                                 String clientCode,
                                                 String tower,
                                                 String nameFilter) {

    List<EmployeeFloorSummary> summaries = new ArrayList<>();
    if (employeeHeaderRows == null || employeeHeaderRows.isEmpty()) return summaries;

    // Towers for this location (default A..E)
    List<String> towersForLocation = (location == null || "All".equalsIgnoreCase(location))
            ? List.of("A","B","C","D","E")
            : locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"));

    // Defensive dedupe of header rows by employeeId (preserve first occurrence)
    LinkedHashMap<String, Object[]> uniqueHeader = new LinkedHashMap<>();
    for (Object[] row : employeeHeaderRows) {
        if (row == null || row.length < 4) continue;
        String empId = row[1] == null ? "" : row[1].toString().trim();
        uniqueHeader.putIfAbsent(empId, row);
    }

    // Build summaries, skipping duplicates (we already deduped header rows above)
    for (Object[] row : uniqueHeader.values()) {
        try {
            if (row == null || row.length < 4) continue;
            if (row[1] == null || row[2] == null || row[3] == null) continue;

            String employeeId = row[1].toString().trim();
            String employeeName = row[2].toString().trim();
            String rawDesignation = row[3].toString().trim();
            String normalizedDesignation = normalizeDesignation(rawDesignation);

            // Name filter: allow exact or starts-with; do a lightweight pre-filter here
            if (nameFilter != null && !nameFilter.isBlank()) {
                String q = nameFilter.trim().toLowerCase(Locale.ROOT);
                if (employeeName == null || !employeeName.toLowerCase(Locale.ROOT).startsWith(q)) {
                    continue;
                }
            }

            Duration interval = swipeFrequency.getOrDefault(normalizedDesignation,
                    swipeFrequency.getOrDefault("UNKNOWN", Duration.ofHours(24)));

            List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(employeeId, start, end, location, clientCode);
            if (nativeSwipes == null) nativeSwipes = Collections.emptyList();

            List<SwipeRecord> swipeRecords = nativeSwipes.stream()
                    .filter(cols -> cols != null && cols.length > 0 && cols[0] != null)
                    .map(cols -> {
                        Timestamp ts = (Timestamp) cols[0];
                        String towerVal = cols.length > 1 && cols[1] != null ? cols[1].toString() : null;
                        return new SwipeRecord(ts.toLocalDateTime(), normalizeTower(towerVal));
                    })
                    .sorted(Comparator.comparing(SwipeRecord::getTime))
                    .collect(Collectors.toList());

            // Raw unique swipe times (HH:mm:ss)
            Set<String> uniqueRawSwipes = swipeRecords.stream()
                    .map(r -> String.format("%02d:%02d:%02d", r.getTime().getHour(), r.getTime().getMinute(), r.getTime().getSecond()))
                    .collect(Collectors.toSet());
            long rawCount = uniqueRawSwipes.size();

            long bucketSizeMinutes = Math.max(1, interval.toMinutes());
            Map<Long, Set<String>> bucketToTowers = new HashMap<>();

            for (SwipeRecord record : swipeRecords) {
                String t = record.getTower();
                if (t == null || t.isBlank()) continue;
                String normTower = normalizeTower(t);
                if (!towersForLocation.contains(normTower)) continue;

                long minutesSinceMidnight = Duration.between(record.getTime().toLocalDate().atStartOfDay(), record.getTime()).toMinutes();
                long bucketKey = minutesSinceMidnight / bucketSizeMinutes;
                bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
            }

            Map<String, Long> towerPunches = new LinkedHashMap<>();
            for (String t : towersForLocation) {
                long count = bucketToTowers.values().stream()
                        .filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
                        .count();
                towerPunches.put(t, count);
            }

            // Ensure A..E keys exist
            for (String t : List.of("A","B","C","D","E")) {
                towerPunches.putIfAbsent(t, 0L);
            }

            // Apply single-tower filter if requested
            if (tower != null && !"All".equalsIgnoreCase(tower)) {
                final String towerFilter = tower.trim().toUpperCase(Locale.ROOT);
                towerPunches = towerPunches.entrySet().stream()
                        .filter(e -> e.getKey().equalsIgnoreCase(towerFilter))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a,b)->a, LinkedHashMap::new));
            }

            long validPunches = towerPunches.values().stream().mapToLong(Long::longValue).sum();

            long expected;
            if (tower != null && !"All".equalsIgnoreCase(tower)) {
                expected = 1;
            } else if (interval.toHours() >= 24) {
                expected = towersForLocation.size();
            } else {
                LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
                long intervalMinutes = Math.max(1, interval.toMinutes());
                expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
            }

            long missing = Math.max(expected - validPunches, 0);

            // Use a stable sNo placeholder (we will recompute S.No in controller after combining across locations)
            int sNoFromRow = -1;
            try { sNoFromRow = ((Number) row[0]).intValue(); } catch (Exception ignored) {}

            EmployeeFloorSummary summary = new EmployeeFloorSummary(
                    sNoFromRow,
                    employeeId,
                    employeeName,
                    rawDesignation,
                    towerPunches,
                    validPunches,
                    missing,
                    expected,
                    rawCount
            );

            summary.setLocation(location == null || location.isBlank() ? "All" : location);
            summaries.add(summary);

        } catch (Exception ex) {
            logger.error("Error processing header row: {} — {}", Arrays.toString(row), ex.getMessage(), ex);
        }
    }

    // If a nameFilter was provided, prioritize exact matches first, then starts-with
    if (nameFilter != null && !nameFilter.isBlank()) {
        String q = nameFilter.trim().toLowerCase(Locale.ROOT);

        List<EmployeeFloorSummary> exact = summaries.stream()
                .filter(s -> s.getEmployeeName() != null && s.getEmployeeName().equalsIgnoreCase(q))
                .collect(Collectors.toList());

        List<EmployeeFloorSummary> starts = summaries.stream()
                .filter(s -> s.getEmployeeName() != null && s.getEmployeeName().toLowerCase(Locale.ROOT).startsWith(q))
                .collect(Collectors.toList());

        LinkedHashMap<String, EmployeeFloorSummary> merged = new LinkedHashMap<>();
        exact.forEach(s -> merged.put(s.getEmployeeId() + "|" + s.getEmployeeName(), s));
        starts.forEach(s -> merged.putIfAbsent(s.getEmployeeId() + "|" + s.getEmployeeName(), s));

        summaries = new ArrayList<>(merged.values());
    }

    // Sort summaries: shortfall desc (expected - total), then total asc, then employeeId
    summaries.sort(Comparator
            .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
            .reversed()
            .thenComparingLong(EmployeeFloorSummary::getTotal)
            .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

    return summaries;
}


/**
 * Backwards-compatible overload used elsewhere in code: delegates to canonical method without nameFilter.
 */


/*
public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
                                                 LocalDateTime start,
                                                 LocalDateTime end,
                                                 String location,
                                                 String clientCode,
                                                 String tower) {
    return buildSummaries(employeeHeaderRows, start, end, location, clientCode, tower, null);
}
}

















  /*  public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
            LocalDateTime start,
            LocalDateTime end,
            String location) {
List<EmployeeFloorSummary> summaries = new ArrayList<>();
List<String> towersForLocation = location == null
? List.of("A","B","C","D","E")
: locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"));

for (Object[] row : employeeHeaderRows) {
try {
if (row[1] == null || row[2] == null || row[3] == null) continue;

String employeeId = ((String) row[1]).trim();
String employeeName = ((String) row[2]).trim();
String rawDesignation = ((String) row[3]).trim();
String normalizedDesignation = normalizeDesignation(rawDesignation);

// Use normalized designation as lookup key
String lookupDesignationKey = normalizedDesignation;

Duration interval = swipeFrequency.getOrDefault(lookupDesignationKey, swipeFrequency.get("UNKNOWN"));

// Fetch raw swipe rows from repository (native query)
List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(employeeId, start, end, location);

// Convert to typed swipe records and sort by time
List<SwipeRecord> swipeRecords = nativeSwipes.stream()
.map(cols -> new SwipeRecord(
((Timestamp) cols[0]).toLocalDateTime(),
normalizeTower((String) cols[1])
))
.sorted(Comparator.comparing(SwipeRecord::getTime))
.collect(Collectors.toList());

// Raw dedup by hh:mm:ss (keeps unique timestamps)
Set<String> uniqueRawSwipes = swipeRecords.stream()
.map(record -> String.format("%02d:%02d:%02d",
record.getTime().getHour(),
record.getTime().getMinute(),
record.getTime().getSecond()))
.collect(Collectors.toSet());
long rawCount = uniqueRawSwipes.size();

// -------------------------
// BUCKET CONFLICT FIX START
// -------------------------
// Build bucketToTowers: bucketKey -> distinct towers seen in that bucket
long bucketSizeMinutes = Math.max(1, interval.toMinutes()); // guard against zero
Map<Long, Set<String>> bucketToTowers = new HashMap<>();
Map<Long, LocalDateTime> bucketToTime = new HashMap<>(); // capture first punch time per bucket

for (SwipeRecord record : swipeRecords) {
String tower = record.getTower();
if (tower == null || tower.isBlank()) continue;

// normalize and filter by configured towers for this location
String normTower = normalizeTower(tower);
if (!towersForLocation.contains(normTower)) continue;

long minutesSinceMidnight = Duration.between(
record.getTime().toLocalDate().atStartOfDay(),
record.getTime()
).toMinutes();
long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

// collect distinct towers per bucket (fixes overwrite conflict)
bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);

// store first valid punch time for this bucket
bucketToTime.putIfAbsent(bucketKey, record.getTime());
}

// Compute per-tower valid punches: count how many buckets contain each tower
Map<String, Integer> towerPunches = new HashMap<>();
for (String t : towersForLocation) {
int count = (int) bucketToTowers.values().stream()
.filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
.count();
towerPunches.put(t, count);
}
// -----------------------
// BUCKET CONFLICT FIX END
// -----------------------

// Ensure A..E exist for summary fields
towerPunches.putIfAbsent("A", 0L);
towerPunches.putIfAbsent("B", 0L);
towerPunches.putIfAbsent("C", 0L);
towerPunches.putIfAbsent("D", 0L);
towerPunches.putIfAbsent("E", 0L);

long a = towerPunches.getOrDefault("A", 0);
long b = towerPunches.getOrDefault("B", 0);
long c = towerPunches.getOrDefault("C", 0);
long d = towerPunches.getOrDefault("D", 0);
long e = towerPunches.getOrDefault("E", 0);

long validPunches = towerPunches.values().stream().mapToLong(Integer::longValue).sum();

// Expected punches
long expected;
if (interval.toHours() >= 24) {
// coverage roles → one per available tower at location
expected = towersForLocation.size();
} else {
LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
long intervalMinutes = Math.max(1, interval.toMinutes());
expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
}

long missing = Math.max(expected - validPunches, 0);
//Build summary with dynamic towerPunches
//Build summary
summaries.add(new EmployeeFloorSummary(
        ((Number) row[0]).intValue(),
        employeeId,
        employeeName,
        rawDesignation,
        towerPunches,
        validPunches,
        missing,
        expected,
        rawCount
));
// Extra: log bucket punch times for audit
bucketToTime.forEach((bucket, time) -> {
logger.debug("⏱ Valid punch bucket={} time={} towers={}", bucket, time, bucketToTowers.get(bucket));
});

logger.info("📊 [{}] {} | Loc={} | Interval={} | Raw={} | Valid={} | Expected={} | Missing={} | Towers={} | Avail={}",
employeeId, normalizedDesignation, location, interval, rawCount, validPunches, expected, missing,
towerPunches, towersForLocation);

} catch (Exception ex) {
logger.error("❌ Error processing row (empId={}): {}", row[1], Arrays.toString(row), ex);
}
}

return summaries;
}
}





















   /*
    public List<EmployeeFloorSummary> buildSummaries(List<Object[]> employeeHeaderRows,
                                                     LocalDateTime start,
                                                     LocalDateTime end,
                                                     String location) {
        List<EmployeeFloorSummary> summaries = new ArrayList<>();
        List<String> towersForLocation = location == null
                ? List.of("A","B","C","D","E")
                : locationTowers.getOrDefault(location.toUpperCase(), List.of("A","B","C","D","E"));

        for (Object[] row : employeeHeaderRows) {
            try {
                if (row[1] == null || row[2] == null || row[3] == null) continue;

                String employeeId = ((String) row[1]).trim();
                String employeeName = ((String) row[2]).trim();
                String rawDesignation = ((String) row[3]).trim();
                String normalizedDesignation = normalizeDesignation(rawDesignation);

                // Use normalized designation as lookup key
                String lookupDesignationKey = normalizedDesignation;

                Duration interval = swipeFrequency.getOrDefault(lookupDesignationKey, swipeFrequency.get("UNKNOWN"));

                // Fetch raw swipe rows from repository (native query)
                List<Object[]> nativeSwipes = repository.getTowerSwipeRecordsNative(employeeId, start, end, location);

                // Convert to typed swipe records and sort by time
                List<SwipeRecord> swipeRecords = nativeSwipes.stream()
                        .map(cols -> new SwipeRecord(
                            ((Timestamp) cols[0]).toLocalDateTime(),
                            normalizeTower((String) cols[1])
                        ))
                        .sorted(Comparator.comparing(SwipeRecord::getTime))
                        .collect(Collectors.toList());

                // Raw dedup by hh:mm:ss (keeps unique timestamps)
                Set<String> uniqueRawSwipes = swipeRecords.stream()
                    .map(record -> String.format("%02d:%02d:%02d",
                        record.getTime().getHour(),
                        record.getTime().getMinute(),
                        record.getTime().getSecond()))
                    .collect(Collectors.toSet());
                long rawCount = uniqueRawSwipes.size();

                // -------------------------
                // BUCKET CONFLICT FIX START
                // -------------------------
                // Build bucketToTowers: bucketKey -> distinct towers seen in that bucket
                long bucketSizeMinutes = Math.max(1, interval.toMinutes()); // guard against zero
                Map<Long, Set<String>> bucketToTowers = new HashMap<>();

                for (SwipeRecord record : swipeRecords) {
                    String tower = record.getTower();
                    if (tower == null || tower.isBlank()) continue;

                    // normalize and filter by configured towers for this location
                    String normTower = normalizeTower(tower);
                    if (!towersForLocation.contains(normTower)) continue;

                    long minutesSinceMidnight = Duration.between(
                        record.getTime().toLocalDate().atStartOfDay(),
                        record.getTime()
                    ).toMinutes();
                    long bucketKey = minutesSinceMidnight / bucketSizeMinutes;

                    // collect distinct towers per bucket (fixes overwrite conflict)
                    bucketToTowers.computeIfAbsent(bucketKey, k -> new HashSet<>()).add(normTower);
                }

                // Compute per-tower valid punches: count how many buckets contain each tower
                Map<String, Integer> towerPunches = new HashMap<>();
                for (String t : towersForLocation) {
                    int count = (int) bucketToTowers.values().stream()
                            .filter(set -> set.stream().anyMatch(s -> s.equalsIgnoreCase(t)))
                            .count();
                    towerPunches.put(t, count);
                }
                // -----------------------
                // BUCKET CONFLICT FIX END
                // -----------------------

                // Ensure A..E exist for summary fields
                towerPunches.putIfAbsent("A", 0);
                towerPunches.putIfAbsent("B", 0);
                towerPunches.putIfAbsent("C", 0);
                towerPunches.putIfAbsent("D", 0);
                towerPunches.putIfAbsent("E", 0);

                long a = towerPunches.getOrDefault("A", 0);
                long b = towerPunches.getOrDefault("B", 0);
                long c = towerPunches.getOrDefault("C", 0);
                long d = towerPunches.getOrDefault("D", 0);
                long e = towerPunches.getOrDefault("E", 0);

                long validPunches = towerPunches.values().stream().mapToLong(Integer::longValue).sum();

                // Expected punches
                long expected;
                if (interval.toHours() >= 24) {
                    // coverage roles → one per available tower at location
                    expected = towersForLocation.size();
                } else {
                    LocalDateTime shiftStart = start.withHour(defaultShiftStartHour).withMinute(0).withSecond(0);
                    long intervalMinutes = Math.max(1, interval.toMinutes());
                    expected = Duration.between(shiftStart, shiftStart.plusHours(8)).toMinutes() / intervalMinutes;
                }

                long missing = Math.max(expected - validPunches, 0);

                // Build summary (uses your existing EmployeeFloorSummary class)
                summaries.add(new EmployeeFloorSummary(
                    ((Number) row[0]).intValue(), employeeId, employeeName, rawDesignation,
                    a, b, c, d, e,
                    validPunches, missing,
                    expected, rawCount
                ));

                logger.info("📊 [{}] {} | Loc={} | Interval={} | Raw={} | Valid={} | Expected={} | Missing={} | Towers={} | Avail={}",
                        employeeId, normalizedDesignation, location, interval, rawCount, validPunches, expected, missing,
                        towerPunches, towersForLocation);

            } catch (Exception ex) {
                logger.error("❌ Error processing row (empId={}): {}", row[1], Arrays.toString(row), ex);
            }
        }

        return summaries;
    }
}

*/



















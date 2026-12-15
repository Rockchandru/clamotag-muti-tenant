package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.annotation.InternalOnly;
import com.tamsen.rfidreport.config.JwtAuthFilter;
import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.RfidReportScope;
import com.tamsen.rfidreport.config.TenantScopeResolver;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.ActiveUnit;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.ReportFoodDailySummary;
import com.tamsen.rfidreport.model.ReportNonPunchDailySummary;
import com.tamsen.rfidreport.repository.*;
import com.tamsen.rfidreport.scheduler.EmailScheduler;
import com.tamsen.rfidreport.scheduler.EmailScheduler.ResolvedRecipients;
import com.tamsen.rfidreport.service.*;
import jakarta.servlet.http.HttpServletResponse;
import com.tamsen.rfidreport.repository.NameMappingRepository;                //----add namemapping table
import com.tamsen.rfidreport.repository.OfflineReportRepository;
import jakarta.servlet.http.HttpServletRequest;
import com.tamsen.rfidreport.service.CacheService;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.time.LocalDate;
import com.tamsen.rfidreport.dto.RollupAggregateRow;
import com.tamsen.rfidreport.repository.ReportDailySummaryRepository;
import com.tamsen.rfidreport.service.ReportRollupService;
import com.tamsen.rfidreport.dto.RoomRollupAggregateRow;
import com.tamsen.rfidreport.repository.ReportRoomDailySummaryRepository;
import com.tamsen.rfidreport.service.RoomReportRollupService;
import com.tamsen.rfidreport.repository.ReportFoodDailySummaryRepository;
import com.tamsen.rfidreport.service.FoodReportRollupService;

@Slf4j

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api")
public class MainController {

    private static final Logger logger = LoggerFactory.getLogger(MainController.class);

    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_DATE; // new line for room reprot

    private final EmployeeSwipeRepository repository;
    private final SummaryService summaryService;
    private final PdfReportGenerator pdfReportGenerator;
    private final Emailservices emailService;
    private final MainService mainService;
    private final EmailScheduler scheduler;
    private final ExcelReportGenerator excelreport;
    private final CsvReportGenerator csvreport;
    private final NameMappingRepository nameMappingRepository;
    private final OfflineReportRepository offlineRepo;
    private ReportDispatcher reportDispatcher;
    private ActiveUnitService activeUnitService;
    private JwtAuthFilter jwtAuthFilter;
    private final JwtUtil jwtUtil;
    private final  CacheService cacheService;
    private final LocationTowerService   service;
// report enhancement
    private final ReportDailySummaryRepository reportDailySummaryRepository;
    private final ReportRollupService reportRollupService;
    private final ReportRoomDailySummaryRepository reportRoomDailySummaryRepository;
    private final RoomReportRollupService roomReportRollupService;
    private final NonPunchingRollupService nonPunchingRollupService;
    private final ReportFoodDailySummaryRepository reportFoodDailySummaryRepository;
    private final FoodReportRollupService foodReportRollupService;
    private final ReportNonPunchDailySummaryRepository reportNonPunchDailySummaryRepository;
    private final RfidReportScope rfidReportScope;
    private final TenantScopeResolver tenantScopeResolver;



    @Value("${report.location:MVL}")
    private String defaultLocation;

    @Value("${report.locations:}")
    private String configuredLocationsCsv;

    @Value("${report.daysAgo:1}")
    private int daysAgo;


    @Value("${report.maxPageSize:200}")
    private int maxPageSize;

    public MainController(EmployeeSwipeRepository repository,
                          SummaryService summaryService,
                          PdfReportGenerator pdfReportGenerator,
                          Emailservices emailService,
                          MainService mainService,
                          EmailScheduler scheduler, ExcelReportGenerator excelreport, CsvReportGenerator csvreport,
                          NameMappingRepository nameMappingRepository, OfflineReportRepository offlineRepo,
                          ActiveUnitService activeUnitService, ReportDispatcher reportDispatcher ,JwtAuthFilter jwtAuthFilter
                         ,JwtUtil jwtUtil , CacheService cacheService, LocationTowerService   service ,ReportDailySummaryRepository reportDailySummaryRepository ,
                          ReportRollupService reportRollupService , ReportRoomDailySummaryRepository reportRoomDailySummaryRepository , RoomReportRollupService roomReportRollupService ,
                           ReportFoodDailySummaryRepository reportFoodDailySummaryRepository , FoodReportRollupService foodReportRollupService , NonPunchingRollupService  nonPunchingRollupService ,  ReportNonPunchDailySummaryRepository reportNonPunchDailySummaryRepository,
                           RfidReportScope rfidReportScope, TenantScopeResolver tenantScopeResolver) {

        this.repository = repository;
        this.summaryService = summaryService;
        this.pdfReportGenerator = pdfReportGenerator;
        this.emailService = emailService;
        this.scheduler = scheduler;
        this.excelreport = excelreport;
        this.csvreport = csvreport;
        this.nameMappingRepository = nameMappingRepository;
        this.offlineRepo = offlineRepo;
        this.activeUnitService = activeUnitService;
        this.reportDispatcher = reportDispatcher;
        this.jwtAuthFilter=jwtAuthFilter;
        this.jwtUtil=jwtUtil;
        this.mainService=mainService;
        this.cacheService = cacheService;
        this.service=service;
        this.reportDailySummaryRepository=reportDailySummaryRepository;
        this.reportRollupService=reportRollupService;
        this.reportRoomDailySummaryRepository=reportRoomDailySummaryRepository;
        this.roomReportRollupService=roomReportRollupService;
        this.reportFoodDailySummaryRepository=reportFoodDailySummaryRepository;
        this.foodReportRollupService=foodReportRollupService;
        this.nonPunchingRollupService=nonPunchingRollupService;
        this.reportNonPunchDailySummaryRepository=reportNonPunchDailySummaryRepository;
        this.rfidReportScope=rfidReportScope;
        this.tenantScopeResolver=tenantScopeResolver;

    }

    private RfidReportScope.Resolved resolveRfidReportScope() {
        RfidReportScope.Resolved scope = rfidReportScope.resolve();
        logger.debug("RFID report scope={} clients={}", scope.mode(), scope.clientCodes().size());
        return scope;
    }

    @GetMapping("/debug")
    public String debug(Authentication authentication) {
        // Principal can be userId (internal) or clientName (third-party)
        Object principal = authentication.getPrincipal();
        // List of roles/authorities
        var authorities = authentication.getAuthorities();

        System.out.println("Principal: " + principal);
        System.out.println("Authorities: " + authorities);

        return "Check logs for principal and roles";
    }

    @GetMapping("/rfid-records")
    //@InternalOnly // only internal can access this api using this annotation
    public ResponseEntity<?> fetchData(@RequestParam LocalDate fromDate, @RequestParam LocalDate toDate,  @RequestParam(defaultValue = "0") int page,Authentication authentication) {


        if (fromDate == null || toDate == null) {

            throw new CustomMessageException(HttpStatus.BAD_REQUEST,"DATE-400",  "Date is mandatory");
        }

        if (ChronoUnit.DAYS.between(fromDate, toDate) > 7) {
            throw new CustomMessageException(HttpStatus.BAD_REQUEST,"DATE-401",  "Max 7 days allowed");
        }
        log.info("Endpoint Hit by  : {}",authentication);

        return ResponseEntity.ok(mainService.getByDate(fromDate,toDate,page,authentication));
    }
    // ---------------- Utility ----------------
    private List<String> getLocationsListOrDefault(String overrideCsv) {
        if (overrideCsv != null && !overrideCsv.isBlank()) {
            String[] arr = overrideCsv.split(",");
            List<String> list = new ArrayList<>();
            for (String s : arr) if (s != null && !s.isBlank()) list.add(s.trim());
            return list;
        }
        if (configuredLocationsCsv != null && !configuredLocationsCsv.isBlank()) {
            String[] arr = configuredLocationsCsv.split(",");
            List<String> list = new ArrayList<>();
            for (String s : arr) if (s != null && !s.isBlank()) list.add(s.trim());
            return list;
        }
        return List.of(defaultLocation);
    }

    private LocalDate resolveReportDate(String date) {
        if (date != null && !date.isBlank()) {
            try {
                return LocalDate.parse(date);
            } catch (DateTimeParseException ex) {
                logger.warn("Invalid date provided (will fallback to daysAgo): {}", date);
            }
        }
        return LocalDate.now().minusDays(daysAgo);
    }

    private String escapeCsv(String input) {
        if (input == null) return "";
        if (input.contains(",") || input.contains("\"") || input.contains("\n") || input.contains("\r")) {
            return "\"" + input.replace("\"", "\"\"") + "\"";
        }
        return input;
    }

    /**
     * Helper to ensure filenames are unique within the attachments map.
     */
    private String uniqueFileName(Map<String, byte[]> attachments, String desired) {
        if (!attachments.containsKey(desired)) return desired;
        String base = desired;
        String ext = "";
        int dot = desired.lastIndexOf('.');
        if (dot > 0) {
            base = desired.substring(0, dot);
            ext = desired.substring(dot);
        }
        int i = 1;
        String candidate;
        do {
            candidate = String.format("%s_%d%s", base, i++, ext);
        } while (attachments.containsKey(candidate));
        return candidate;
    }

    private String getSelectedRoleIdFromRequest(HttpServletRequest request) {
        // 1. Header from frontend
        String header = request.getHeader("X-Selected-Role-Id");
        if (header != null && !header.isBlank()) return header;

        // 2. Request attribute set by JwtAuthFilter
        Object attr = request.getAttribute("selectedRoleId");
        if (attr != null) return String.valueOf(attr);

        // 3. Try jwtClaims map if filter attached it
        Object jwtClaimsObj = request.getAttribute("jwtClaims");
        if (jwtClaimsObj instanceof Map) {
            Object sel = ((Map<?, ?>) jwtClaimsObj).get("selectedRoleId");
            if (sel != null) return String.valueOf(sel);
        }

        // 4. Last resort: parse token via JwtUtil (if you want)
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            Integer sel = jwtUtil.getSelectedRoleIdFromToken(token);
            if (sel != null) return String.valueOf(sel);
        }
        return null;
    }

    // ─────────────────────────────────────────────────────────────────────────
// HELPER — add this private method once to MainController   use this helper for reports
// ─────────────────────────────────────────────────────────────────────────
    private LocalDateTime[] resolveReportDateRange(String date, String fromDate, String toDate) {
        LocalDate from = null;
        LocalDate to   = null;

        // Priority 1: explicit from/to range
        if (fromDate != null && !fromDate.isBlank() && toDate != null && !toDate.isBlank()) {
            try {
                from = LocalDate.parse(fromDate.trim());
                to   = LocalDate.parse(toDate.trim());
                if (to.isBefore(from)) { LocalDate tmp = from; from = to; to = tmp; }
            } catch (Exception ignored) {
                from = null; to = null;
            }
        }

        // Priority 2: single date
        if (from == null) {
            try {
                from = (date != null && !date.isBlank()) ? LocalDate.parse(date.trim()) : LocalDate.now();
            } catch (Exception ignored) {
                from = LocalDate.now();
            }
            to = from;
        }

        // Safety cap: max 31 days to prevent expensive full-table scans
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > 31) {
            to = from.plusDays(31);
        }

        return new LocalDateTime[]{ from.atStartOfDay(), to.plusDays(1).atStartOfDay() };
    }

    // ─────────────────────────────────────────────────────────────────────────
// HELPER — resolves locParam: null/blank → "All" (search all locations) report serach use this helper
// ─────────────────────────────────────────────────────────────────────────
    private String resolveLocParam(String location) {
        return (location == null || location.isBlank()) ? "All" : location.trim();
    }



    private String getClientCodeFromRequest(HttpServletRequest request) {
        String header = request.getHeader("X-Client-Code");
        if (header != null && !header.isBlank()) return header;
        Object attr = request.getAttribute("clientCode");
        if (attr != null) return String.valueOf(attr);
        Object jwtClaimsObj = request.getAttribute("jwtClaims");
        if (jwtClaimsObj instanceof Map) {
            Object cc = ((Map<?, ?>) jwtClaimsObj).get("clientCode");
            if (cc == null) cc = ((Map<?, ?>) jwtClaimsObj).get("client_code");
            if (cc != null) return String.valueOf(cc);
        }
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            return jwtUtil.getClientCode(token);
        }
        return null;
    }


    @SuppressWarnings("unchecked")
    private List<String> getPermissionsFromRequest(HttpServletRequest request) {
        // Prefer jwtClaims attribute
        Object jwtClaimsObj = request.getAttribute("jwtClaims");
        if (jwtClaimsObj instanceof Map) {
            Object perms = ((Map<?, ?>) jwtClaimsObj).get("permissions");
            if (perms instanceof Collection) {
                return ((Collection<?>) perms).stream().map(Object::toString).collect(Collectors.toList());
            } else if (perms instanceof String) {
                return Arrays.stream(((String) perms).split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
            }
        }
        // Fallback: parse token
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            String permsStr = jwtUtil.getClaim(token, "permissions"); // may return comma-separated or JSON string
            if (permsStr != null) {
                return Arrays.stream(permsStr.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
            }
        }
        return Collections.emptyList();
    }

    private LocalDate parseDateOrDefault(String dateStr, LocalDate def) {
        try {
            return dateStr == null || dateStr.isBlank() ? def : LocalDate.parse(dateStr);
        } catch (Exception ex) {
            return def;
        }
    }


    // Put these methods in MainController (or a shared component/service)

    @SuppressWarnings("unchecked")
    private Map<String, Object> getJwtClaimsFromRequest(HttpServletRequest request) {
        Object jwtClaimsObj = request.getAttribute("jwtClaims");
        if (jwtClaimsObj instanceof Map) return (Map<String, Object>) jwtClaimsObj;

        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            try {
                return jwtUtil.parseClaimsAsMap(auth.substring(7));
            } catch (Exception ignored) { }
        }
        return Collections.emptyMap();
    }

    private String resolveSelectedRoleId(HttpServletRequest request) {
        // 1) header
        String header = request.getHeader("X-Selected-Role-Id");
        if (header != null && !header.isBlank()) return header;

        // 2) request attribute set by JwtAuthFilter
        Object attr = request.getAttribute("selectedRoleId");
        if (attr != null) return String.valueOf(attr);

        // 3) jwtClaims
        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object claimSel = claims.get("selectedRoleId");
        if (claimSel != null) return String.valueOf(claimSel);

        // 4) token helper fallback
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            Integer sel = jwtUtil.getSelectedRoleIdFromToken(auth.substring(7));
            if (sel != null) return String.valueOf(sel);
        }
        return null;
    }

    private String resolveClientCode(HttpServletRequest request) {
        String header = request.getHeader("X-Client-Code");
        if (header != null && !header.isBlank()) return header;

        Object attr = request.getAttribute("clientCode");
        if (attr != null) return String.valueOf(attr);

        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object cc = claims.get("clientCode");
        if (cc == null) cc = claims.get("client_code");
        if (cc != null) return String.valueOf(cc);

        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) return jwtUtil.getClientCode(auth.substring(7));
        return null;
    }
    // -------------------------
    // Helpers (shared by endpoints)
    // -------------------------



    private String resolveSelectedRoleId(HttpServletRequest request, Authentication authentication) {
        // 1) header
        String header = request.getHeader("X-Selected-Role-Id");
        if (header != null && !header.isBlank()) return header;

        // 2) request attribute set by JwtAuthFilter
        Object attr = request.getAttribute("selectedRoleId");
        if (attr != null) return String.valueOf(attr);

        // 3) authentication details (if filter put details map)
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof Map) {
                Object sel = ((Map<?, ?>) details).get("selectedRoleId");
                if (sel != null) return String.valueOf(sel);
            } else if (details instanceof String) {
                // unlikely for selectedRoleId, but keep defensive
                String s = (String) details;
                if (!s.isBlank()) return s;
            }
        }

        // 4) jwtClaims
        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object claimSel = claims.get("selectedRoleId");
        if (claimSel != null) return String.valueOf(claimSel);

        // 5) token helper fallback
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            Integer sel = jwtUtil.getSelectedRoleIdFromToken(auth.substring(7));
            if (sel != null) return String.valueOf(sel);
        }
        return null;
    }

    private String resolveClientCode(HttpServletRequest request, Authentication authentication) {
        // 1) header
        String header = request.getHeader("X-Client-Code");
        if (header != null && !header.isBlank()) return header;

        // 2) request attribute
        Object attr = request.getAttribute("clientCode");
        if (attr != null) return String.valueOf(attr);

        // 3) authentication details map
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) return String.valueOf(cc);
            } else if (details instanceof String) {
                String s = (String) details;
                if (!s.isBlank()) return s;
            }
        }

        // 4) jwtClaims
        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object cc = claims.get("clientCode");
        if (cc == null) cc = claims.get("client_code");
        if (cc != null) return String.valueOf(cc);

        // 5) token helper fallback
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            try {
                return jwtUtil.getClientCode(auth.substring(7));
            } catch (Exception ignored) { }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<String> resolvePermissions(HttpServletRequest request, Authentication authentication) {
        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object perms = claims.get("permissions");
        List<String> out = new ArrayList<>();
        if (perms instanceof String) {
            String s = ((String) perms).trim();
            if (!s.isEmpty()) out.addAll(Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).collect(Collectors.toList()));
        } else if (perms instanceof Collection) {
            for (Object o : (Collection<?>) perms) if (o != null) out.add(o.toString());
        } else if (perms != null) {
            out.add(perms.toString());
        } else {
            // fallback: token helper may return comma string
            String auth = request.getHeader("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                String p = jwtUtil.getClaim(auth.substring(7), "permissions");
                if (p != null && !p.isBlank()) out.addAll(Arrays.stream(p.split(",")).map(String::trim).filter(x -> !x.isEmpty()).collect(Collectors.toList()));
            }
        }
        return out;
    }
    @SuppressWarnings("unchecked")
    private List<String> resolvePermissions(HttpServletRequest request) {
        Map<String, Object> claims = getJwtClaimsFromRequest(request);
        Object perms = claims.get("permissions");
        List<String> out = new ArrayList<>();
        if (perms instanceof String) {
            String s = ((String) perms).trim();
            if (!s.isEmpty()) out.addAll(Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).collect(Collectors.toList()));
        } else if (perms instanceof Collection) {
            for (Object o : (Collection<?>) perms) if (o != null) out.add(o.toString());
        } else if (perms != null) {
            out.add(perms.toString());
        } else {
            // fallback: token helper may return comma string
            String auth = request.getHeader("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                String p = jwtUtil.getClaim(auth.substring(7), "permissions");
                if (p != null && !p.isBlank()) out.addAll(Arrays.stream(p.split(",")).map(String::trim).filter(x -> !x.isEmpty()).collect(Collectors.toList()));
            }
        }
        return out;
    }
    /**
     * GET /api/summary
     * Required: date (yyyy-MM-dd)
     * Optional: location (defaults to configured defaultLocation)
     * Optional: page (1-based, default 1)
     * Optional: size (page size, default 15)
     * <p>
     * Response JSON:
     * {
     * "data": [ EmployeeFloorSummary ... ],
     * "meta": { "total": N, "page": p, "per_page": s, "total_pages": t },
     * "location": "MVL",
     * "date": "2025-12-04"
     * }
     */

    // --- employees search (replace existing method) ---
    @GetMapping("/employees/search")
    @InternalOnly
    public ResponseEntity<?> searchEmployees(
            @RequestHeader("Authorization") String authHeader,
            @RequestParam String q,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "10") int limit) {

        if (q == null || q.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Query parameter 'q' is required"));
        }

        // 🔒 Validate and extract clientCode from JWT
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing or invalid Authorization header"));
        }
        String token = authHeader.substring(7);
        if (!jwtUtil.validateToken(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid token"));
        }
        // jwt Utill token

        String clientCode = TenantContext.getClientCode();

        String query = q.trim();
        String queryLower = query.toLowerCase(Locale.ROOT);
        String locParam = (location == null || location.isBlank()) ? null : location.trim();
        boolean searchAll = locParam == null || "all".equalsIgnoreCase(locParam);

        final int SAFE_MAX = 8;
        int safeLimit = Math.max(1, Math.min(limit, SAFE_MAX));

        try {
            List<Object[]> rows;
            if (searchAll) {
                rows = repository.searchEmployeesByNameAcrossAll(queryLower, safeLimit * 2, clientCode);
            } else {
                rows = repository.searchEmployeesByNameAndLocation(queryLower, locParam, safeLimit * 2, clientCode);
            }

            if (rows == null || rows.isEmpty()) {
                return ResponseEntity.ok(Map.of("data", Collections.emptyList()));
            }

            LinkedHashMap<String, Map<String, String>> unique = new LinkedHashMap<>();
            for (Object[] r : rows) {
                if (r == null || r.length < 3) continue;
                String empId = r[0] == null ? "" : r[0].toString().trim();
                String name = r[1] == null ? "" : r[1].toString().trim();
                String loc = r[2] == null ? "" : r[2].toString().trim();

                if (!unique.containsKey(empId)) {
                    Map<String, String> item = new HashMap<>();
                    item.put("id", empId);
                    item.put("value", empId);
                    item.put("name", name);
                    item.put("location", loc);
                    item.put("label", name + " (" + empId + ")");
                    unique.put(empId, item);
                }
            }

            List<Map<String, String>> suggestions = new ArrayList<>(unique.values());

            // Prioritize exact matches, then starts-with, then alphabetical
            suggestions.sort((a, b) -> {
                String aName = a.get("name") == null ? "" : a.get("name").toLowerCase(Locale.ROOT);
                String bName = b.get("name") == null ? "" : b.get("name").toLowerCase(Locale.ROOT);

                boolean aExact = aName.equals(queryLower);
                boolean bExact = bName.equals(queryLower);
                if (aExact && !bExact) return -1;
                if (!aExact && bExact) return 1;

                boolean aStarts = aName.startsWith(queryLower);
                boolean bStarts = bName.startsWith(queryLower);
                if (aStarts && !bStarts) return -1;
                if (!aStarts && bStarts) return 1;

                return aName.compareTo(bName);
            });

            if (suggestions.size() > safeLimit) suggestions = suggestions.subList(0, safeLimit);

            return ResponseEntity.ok(Map.of("data", suggestions));
        } catch (Exception ex) {
            logger.error("Error searching employees q={} location={}", q, location, ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to search employees"));
        }
    }

    // --- get employee by id (new) ---

    @GetMapping("/employees/{id}")
    @InternalOnly
    public ResponseEntity<?> getEmployeeById(@RequestHeader("Authorization") String authHeader,
                                             @PathVariable("id") String id,
                                             @RequestParam(required = false) String location) {
        if (id == null || id.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "id required"));
        }

        // 🔒 Validate and extract clientCode from JWT
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing or invalid Authorization header"));
        }
        String token = authHeader.substring(7);


        if (!jwtUtil.validateToken(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid token"));
        }
        String clientCode = TenantContext.getClientCode();

        try {
            Object[] row = repository.findEmployeeById(id.trim(),
                    location == null ? null : location.trim(),
                    clientCode);   // 🔑 pass clientCode

            if (row == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Employee not found"));
            }

            Map<String, Object> result = Map.of(
                    "id", row[0],
                    "name", row[1],
                    "designation", row.length > 2 ? row[2] : null,
                    "location", row.length > 3 ? row[3] : null,
                    "clientCode", row.length > 4 ? row[4] : null
            );
            return ResponseEntity.ok(result);
        } catch (Exception ex) {
            logger.error("Error fetching employee id={}", id, ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to fetch employee"));
        }
    }

   /* // --- summary endpoint (fixed) ---   this is the current code working  code
    @GetMapping("/summary")
    @InternalOnly
    public ResponseEntity<?> getSummary(Authentication authentication,
                                        HttpServletRequest request,
                                        @RequestParam String date,
                                        @RequestParam(required = false) String location,
                                        @RequestParam(required = false, defaultValue = "1") int page,
                                        @RequestParam(required = false, defaultValue = "15") int size,
                                        @RequestParam(required = false) String name,
                                        @RequestParam(required = false) String employeeId) {

        logger.info("/summary called date={} location={} page={} size={} name={} employeeId={}",
                date, location, page, size, name, employeeId);

        // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }

        // fallback: request attribute set by JwtAuthFilter
        if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }

        // fallback: header from frontend
        if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }

        // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* leave clientCode null *//* }
            }
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        String locParam = (location == null || location.isBlank()) ? defaultLocation : location.trim();
        boolean searchAllLocations = "all".equalsIgnoreCase(locParam);
        List<String> locationsToQuery = searchAllLocations ? getLocationsListOrDefault(null) : List.of(locParam);

        List<EmployeeFloorSummary> combinedSummaries = new ArrayList<>();

        for (String loc : locationsToQuery) {
            // ✅ Always pass clientCode into repository calls
            List<Object[]> headerRows;
            if (employeeId != null && !employeeId.isBlank()) {
                headerRows = repository.findEmployeeHeaderById(employeeId.trim(), loc, clientCode);
            } else {
                headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
            }

            if (headerRows == null || headerRows.isEmpty()) continue;

            // Deduplicate header rows
            Map<String, Object[]> unique = new LinkedHashMap<>();
            for (Object[] r : headerRows) {
                if (r == null || r.length < 3) continue;
                String empId = r[1] == null ? "" : r[1].toString().trim();
                unique.putIfAbsent(empId, r);
            }
            List<Object[]> dedupedHeaderRows = new ArrayList<>(unique.values());

            // Apply filters (employeeId or name)
            if (employeeId != null && !employeeId.isBlank()) {
                String empIdNorm = employeeId.trim();
                dedupedHeaderRows = dedupedHeaderRows.stream()
                        .filter(r -> empIdNorm.equalsIgnoreCase(r[1] == null ? "" : r[1].toString().trim()))
                        .collect(Collectors.toList());
                if (dedupedHeaderRows.isEmpty()) continue;
            } else if (name != null && !name.isBlank()) {
                String prefixLower = name.toLowerCase(Locale.ROOT);
                dedupedHeaderRows = dedupedHeaderRows.stream()
                        .filter(r -> {
                            String nm = r[2] == null ? "" : r[2].toString();
                            return nm.toLowerCase(Locale.ROOT).startsWith(prefixLower);
                        })
                        .collect(Collectors.toList());
                if (dedupedHeaderRows.isEmpty()) continue;
            }

            // Fetch swipes with clientCode
            List<String> employeeIds = dedupedHeaderRows.stream()
                    .map(r -> r[1] == null ? "" : r[1].toString().trim())
                    .filter(id -> !id.isEmpty())
                    .collect(Collectors.toList());

            Map<String, List<Object[]>> swipesByEmp = Collections.emptyMap();
            if (!employeeIds.isEmpty()) {
                swipesByEmp = summaryService.batchFetchSwipesForEmployees(employeeIds, start, end, loc, clientCode);
            }

            // backup code without implementation for cache layer

            // Build summaries
//            List<EmployeeFloorSummary> summariesForLocation = new ArrayList<>();
//            for (Object[] headerRow : dedupedHeaderRows) {
//                String empId = headerRow[1] == null ? "" : headerRow[1].toString().trim();
//                List<Object[]> empSwipes = swipesByEmp.getOrDefault(empId, Collections.emptyList());
//
//                EmployeeFloorSummary s = summaryService.buildSummaryForEmployee(
//                        headerRow, empSwipes, start, end, loc, clientCode, "All"
//                );
//                if (s != null) {
//                    s.setLocation(loc);
//                    summariesForLocation.add(s);
//                }
//            }
//
//            combinedSummaries.addAll(summariesForLocation);
//        }

            // Build summaries
            // new cache layer implemented .
            final String _loc = loc;
            final String _client = clientCode;
            final List<Object[]> _headers = dedupedHeaderRows;
            final Map<String, List<Object[]>> _swipes = swipesByEmp;
            List<EmployeeFloorSummary> summariesForLocation =
                    cacheService.buildAndCacheSummary(_client, reportDate, _loc, () -> {
                        List<EmployeeFloorSummary> built = new ArrayList<>();
                        for (Object[] headerRow : _headers) {
                            String empId = headerRow[1] == null ? "" : headerRow[1].toString().trim();
                            List<Object[]> empSwipes = _swipes.getOrDefault(empId, Collections.emptyList());
                            EmployeeFloorSummary s = summaryService.buildSummaryForEmployee(
                                    headerRow, empSwipes, start, end, _loc, _client, "All");
                            if (s != null) {
                                s.setLocation(_loc);
                                built.add(s);
                            }
                        }
                        return built;
                    });
            combinedSummaries.addAll(summariesForLocation);
        }


        // Deduplicate across locations
        Map<String, EmployeeFloorSummary> byEmp = new LinkedHashMap<>();
        for (EmployeeFloorSummary s : combinedSummaries) {
            String id = s.getEmployeeId();
            if (!byEmp.containsKey(id)) {
                byEmp.put(id, s);
            } else {
                EmployeeFloorSummary existing = byEmp.get(id);
                if (s.getMissingPunch() > existing.getMissingPunch()) byEmp.put(id, s);
            }
        }
        combinedSummaries = new ArrayList<>(byEmp.values());

        // Sort
        combinedSummaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        // Assign sNo
        int sNo = 1;
        for (EmployeeFloorSummary s : combinedSummaries) {
            s.setsNo(sNo++);
        }

        // Pagination
        int total = combinedSummaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : combinedSummaries.subList(fromIndex, toIndex);

        Map<String, Object> meta = Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", searchAllLocations ? "All" : locParam,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }
*/


    //  below getsummary is old code
/*
    // --- summary endpoint (replace existing) ---
    @GetMapping("/summary")
    public ResponseEntity<?> getSummary(
            @RequestParam String date,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "15") int size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String employeeId // NEW optional param
    ) {
        logger.info("/summary called date={} location={} page={} size={} name={} employeeId={}",
                date, location, page, size, name, employeeId);


        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        String locParam = (location == null || location.isBlank()) ? defaultLocation : location.trim();
        boolean searchAllLocations = "all".equalsIgnoreCase(locParam);
        List<String> locationsToQuery = searchAllLocations ? getLocationsListOrDefault(null) : List.of(locParam);

        List<EmployeeFloorSummary> combinedSummaries = new ArrayList<>();

        for (String loc : locationsToQuery) {
            String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
                logger.warn("No client code for {}", loc);
                continue;
            }

            // Fast path: if employeeId provided, fetch only that header (optional repository method)
            // Replace the original "fast path" block with this robust version
            List<Object[]> headerRows;
            if (employeeId != null && !employeeId.isBlank()) {
                try {
                    Object maybe = repository.findEmployeeHeaderById(employeeId.trim(), loc,clientCode);

                    if (maybe == null) {
                        // no row for this employee in this location
                        continue;
                    }

                    // Case A: repository returned a single Object[] row
                    if (maybe instanceof Object[]) {
                        Object[] single = (Object[]) maybe;
                        headerRows = Collections.singletonList(single); // List<Object[]>
                    }
                    // Case B: repository returned a List<Object[]> (some repo methods do)
                    else if (maybe instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<?> rawList = (List<?>) maybe;
                        // verify elements are Object[]
                        if (!rawList.isEmpty() && rawList.get(0) instanceof Object[]) {
                            @SuppressWarnings("unchecked")
                            List<Object[]> casted = (List<Object[]>) rawList;
                            headerRows = casted;
                        } else {
                            // unexpected element type, fallback
                            headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                        }
                    }
                    // Case C: repository returned a single Map or other shape (unexpected)
                    else {
                        // fallback to full header fetch to preserve behavior
                        headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                    }
                } catch (ClassCastException | NoSuchMethodError ex) {
                    // repository method signature mismatch or not present — fallback
                    headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                } catch (Exception ex) {
                    // any other error — log and fallback
                    logger.warn("findEmployeeHeaderById fast path failed for {}@{}: {}", employeeId, loc, ex.getMessage());
                    headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                }
            } else {
                headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
            }

            if (headerRows == null || headerRows.isEmpty()) continue;

            // Deduplicate header rows preserving DB order
            Map<String, Object[]> unique = new LinkedHashMap<>();
            for (Object[] r : headerRows) {
                if (r == null || r.length < 3) continue;
                String empId = r[1] == null ? "" : r[1].toString().trim();
                unique.putIfAbsent(empId, r);
            }
            List<Object[]> dedupedHeaderRows = new ArrayList<>(unique.values());

            // If employeeId param provided, filter to that single employee (exact match)
            if (employeeId != null && !employeeId.isBlank()) {
                String empIdNorm = employeeId.trim();
                dedupedHeaderRows = dedupedHeaderRows.stream()
                        .filter(r -> empIdNorm.equalsIgnoreCase(r[1] == null ? "" : r[1].toString().trim()))
                        .collect(Collectors.toList());
                if (dedupedHeaderRows.isEmpty()) continue;
            } else if (name != null && !name.isBlank()) {
                // existing name prefix filter (unchanged)
                String prefixLower = name.toLowerCase(Locale.ROOT);
                dedupedHeaderRows = dedupedHeaderRows.stream()
                        .filter(r -> {
                            String nm = r[2] == null ? "" : r[2].toString();
                            return nm.toLowerCase(Locale.ROOT).startsWith(prefixLower);
                        })
                        .collect(Collectors.toList());
                if (dedupedHeaderRows.isEmpty()) continue;
            }

            // Collect employee IDs for a single batched fetch
            List<String> employeeIds = dedupedHeaderRows.stream()
                    .map(r -> r[1] == null ? "" : r[1].toString().trim())
                    .filter(id -> !id.isEmpty())
                    .collect(Collectors.toList());

            Map<String, List<Object[]>> swipesByEmp = Collections.emptyMap();
            if (!employeeIds.isEmpty()) {
                try {
                    swipesByEmp = summaryService.batchFetchSwipesForEmployees(employeeIds, start, end, loc, clientCode);
                } catch (Exception ex) {
                    logger.error("Error batch fetching swipes for location={} clientCode={}", loc, clientCode, ex);
                    swipesByEmp = Collections.emptyMap();
                }
            }

            // Build per-employee summaries using the pre-fetched swipe lists
            List<EmployeeFloorSummary> summariesForLocation = new ArrayList<>();
            for (Object[] headerRow : dedupedHeaderRows) {
                try {
                    String empId = headerRow[1] == null ? "" : headerRow[1].toString().trim();
                    List<Object[]> empSwipes = swipesByEmp.getOrDefault(empId, Collections.emptyList());

                    EmployeeFloorSummary s = summaryService.buildSummaryForEmployee(
                            headerRow, empSwipes, start, end, loc, clientCode, "All"
                    );
                    if (s != null) {
                        s.setLocation(loc);
                        summariesForLocation.add(s);
                    }
                } catch (Exception ex) {
                    logger.error("Error building summary for headerRow={} location={}", Arrays.toString(headerRow), loc, ex);
                }
            }

            combinedSummaries.addAll(summariesForLocation);
        }

        // Merge duplicates across locations: keep the row with larger missingPunch
        Map<String, EmployeeFloorSummary> byEmp = new LinkedHashMap<>();
        for (EmployeeFloorSummary s : combinedSummaries) {
            String id = s.getEmployeeId();
            if (!byEmp.containsKey(id)) {
                byEmp.put(id, s);
            } else {
                EmployeeFloorSummary existing = byEmp.get(id);
                if (s.getMissingPunch() > existing.getMissingPunch()) byEmp.put(id, s);
            }
        }
        combinedSummaries = new ArrayList<>(byEmp.values());

        // Sort as before
        combinedSummaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        // Assign sNo
        int sNo = 1;
        for (EmployeeFloorSummary s : combinedSummaries) {
            s.setsNo(sNo++);
        }

        // Pagination
        int total = combinedSummaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : combinedSummaries.subList(fromIndex, toIndex);

        Map<String, Object> meta = Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", searchAllLocations ? "All" : locParam,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }
*/


/*
    @GetMapping("/summary")
    public ResponseEntity<?> getSummary(
            @RequestParam String date,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "15") int size,
            @RequestParam(required = false) String name) {

        logger.info("/summary called date={} location={} page={} size={} name={}", date, location, page, size, name);

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        String locParam = (location == null || location.isBlank()) ? defaultLocation : location.trim();
        boolean searchAllLocations = "all".equalsIgnoreCase(locParam);
        List<String> locationsToQuery = searchAllLocations ? getLocationsListOrDefault(null) : List.of(locParam);

        List<EmployeeFloorSummary> combinedSummaries = new ArrayList<>();

        for (String loc : locationsToQuery) {
            String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
                logger.warn("No client code for {}", loc);
                continue;
            }

            List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
            if (headerRows == null || headerRows.isEmpty()) continue;

            Map<String, Object[]> unique = new LinkedHashMap<>();
            for (Object[] r : headerRows) {
                if (r == null || r.length < 3) continue;
                String empId = r[1] == null ? "" : r[1].toString().trim();
                unique.putIfAbsent(empId, r);
            }
            List<Object[]> dedupedHeaderRows = new ArrayList<>(unique.values());

            // ✅ FIXED: removed extra 'name' argument
            List<EmployeeFloorSummary> summaries =
                    summaryService.buildSummaries(dedupedHeaderRows, start, end, loc, clientCode, "All");
            summaries.forEach(s -> s.setLocation(loc));
            combinedSummaries.addAll(summaries);
        }

        if (combinedSummaries.isEmpty()) {
            Map<String, Object> empty = Map.of(
                    "data", Collections.emptyList(),
                    "meta", Map.of("total", 0, "page", page, "per_page", size, "total_pages", 0),
                    "location", searchAllLocations ? "All" : locParam,
                    "date", reportDate.toString()
            );
            return ResponseEntity.ok(empty);
        }

        Map<String, EmployeeFloorSummary> byEmp = new LinkedHashMap<>();
        for (EmployeeFloorSummary s : combinedSummaries) {
            String id = s.getEmployeeId();
            if (!byEmp.containsKey(id)) {
                byEmp.put(id, s);
            } else {
                EmployeeFloorSummary existing = byEmp.get(id);
                if (s.getMissingPunch() > existing.getMissingPunch()) byEmp.put(id, s);
            }
        }
        combinedSummaries = new ArrayList<>(byEmp.values());

        combinedSummaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        int sNo = 1;
        for (EmployeeFloorSummary s : combinedSummaries) {
            s.setsNo(sNo++);
        }

        int total = combinedSummaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : combinedSummaries.subList(fromIndex, toIndex);

        Map<String, Object> meta = Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", searchAllLocations ? "All" : locParam,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }
*/









    /*
    // ---------------- Summary (JSON) with pagination ----------------
    @GetMapping("/summary")
    public ResponseEntity<?> getSummary(
            @RequestParam String date,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "15") int size) {

        logger.info("📊 /summary called for date={} location={} page={} size={}", date, location, page, size);

        // Validate date
        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (Exception e) {
            logger.warn("⚠️ Invalid date format: {}. Expected yyyy-MM-dd", date);
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        // Normalize page/size and apply global cap
        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        String loc = (location == null || location.isBlank()) ? defaultLocation : location.trim();

        // Resolve clientCode
        String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No client code configured for " + loc));
        }

        // Fetch header rows scoped by clientCode
        List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
        if (headerRows == null || headerRows.isEmpty()) {
            Map<String, Object> empty = Map.of(
                    "data", Collections.emptyList(),
                    "meta", Map.of("total", 0, "page", page, "per_page", size, "total_pages", 0),
                    "location", loc,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                    "date", reportDate.toString()
            );
            logger.info("📊 No data for {} (client={}) on {}", loc, clientCode, reportDate);
            return ResponseEntity.ok(empty);
        }

        // Build summaries
        List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(headerRows, start, end, loc, clientCode, "All");

        // Sort same as PDF generation (shortfall desc, then total asc)
        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));

        int total = summaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);

        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : summaries.subList(fromIndex, toIndex);

        Map<String, Object> meta = Map.of(
                "total", total,
                "page", page,
                "per_page", size,
                "total_pages", totalPages
        );

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", loc,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                "date", reportDate.toString()
        );

        logger.info("📊 Returning page {} ({} rows) of {} total for {} (client={})", page, pageRows.size(), total, loc, clientCode);
        return ResponseEntity.ok(result);
    }

*/
    /* // ---------------- Summary CSV (single location) ----------------
     @GetMapping("/summary/csv")
     public ResponseEntity<byte[]> getCsvReport(@RequestParam String date,
                                                @RequestParam(required = false) String location) {
         logger.info("📄 /summary/csv called for date={} location={}", date, location);

         LocalDate reportDate;
         try {
             reportDate = LocalDate.parse(date);
         } catch (Exception e) {
             logger.warn("⚠️ Invalid date format: {}. Expected yyyy-MM-dd", date);
             return ResponseEntity.badRequest().build();
         }

         LocalDateTime start = reportDate.atStartOfDay();
         LocalDateTime end = start.plusHours(24);
         String loc = (location == null || location.isBlank()) ? defaultLocation : location.trim();

         // Resolve clientCode
         String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
             return ResponseEntity.badRequest()
                     .contentType(MediaType.TEXT_PLAIN)
                     .body(("No client code configured for " + loc).getBytes(StandardCharsets.UTF_8));

         // Fetch header rows scoped by clientCode
             List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
             List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(headerRows, start, end, loc, clientCode, "All");
        	
         StringBuilder sb = new StringBuilder();
         sb.append("S.No,Employee ID,Name,Designation,ClientCode,A,B,C,D,E,Total,Expected,Missing,Raw\n");

         int i = 1;
         for (EmployeeFloorSummary s : summaries) {
             sb.append(i++).append(",")
               .append(escapeCsv(s.getEmployeeId())).append(",")
               .append(escapeCsv(s.getEmployeeName())).append(",")
               .append(escapeCsv(s.getDesignation())).append(",")
               .append(clientCode).append(",")
               .append(s.getTowerA()).append(",")
               .append(s.getTowerB()).append(",")
               .append(s.getTowerC()).append(",")
               .append(s.getTowerD()).append(",")
               .append(s.getTowerE()).append(",")
               .append(s.getTotal()).append(",")
               .append(s.getExpectedPunch()).append(",")
               .append(s.getMissingPunch()).append(",")
               .append(s.getRawCount()).append("\n");
         }

         String filename = "Tower_Report_" + loc + "_Client_" + clientCode + "_" + reportDate + ".csv";
         return ResponseEntity.ok()
                 .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                 .contentType(MediaType.valueOf("text/csv"))
                 .body(sb.toString().getBytes(StandardCharsets.UTF_8));
     }
     }
     */
    // ---------------- Summary CSV (single location) ----------------
    @GetMapping("/summary/csv")
    @InternalOnly
    public ResponseEntity<byte[]> getCsvReport(@RequestParam String date,
                                               @RequestParam(required = false) String location) {
        logger.info("📄 /summary/csv called for date={} location={}", date, location);

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (Exception e) {
            logger.warn("⚠️ Invalid date format: {}. Expected yyyy-MM-dd", date);
            return ResponseEntity.badRequest().build();
        }

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);
        String loc = (location == null || location.isBlank()) ? defaultLocation : location.trim();

        // Resolve clientCode
        String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
            // Return 400 with a plain-text message body (as byte[])
            return ResponseEntity.badRequest()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(("No client code configured for " + loc).getBytes(StandardCharsets.UTF_8));
        }

        // ✅ Normal path continues here
        List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
        List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(headerRows, start, end, loc, clientCode, "All");

        StringBuilder sb = new StringBuilder();
        sb.append("S.No,Employee ID,Name,Designation,A,B,C,D,E,Total,Expected,Missing,Raw\n");
        //ClientCode,

        int i = 1;
        for (EmployeeFloorSummary s : summaries) {
            sb.append(i++).append(",")
                    .append(escapeCsv(s.getEmployeeId())).append(",")
                    .append(escapeCsv(s.getEmployeeName())).append(",")
                    .append(escapeCsv(s.getDesignation())).append(",")
                    //.append(clientCode).append(",")
                    .append(s.getTowerA()).append(",")
                    .append(s.getTowerB()).append(",")
                    .append(s.getTowerC()).append(",")
                    .append(s.getTowerD()).append(",")
                    .append(s.getTowerE()).append(",")
                    .append(s.getTotal()).append(",")
                    .append(s.getExpectedPunch()).append(",")
                    .append(s.getMissingPunch()).append(",")
                    .append(s.getRawCount()).append("\n");
        }

        String filename = "Tower_Report_" + loc + "_" + reportDate + ".csv";
        //+ "_Client_" + clientCode
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.valueOf("text/csv"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- Generate PDFs for one or many locations and return base64 map ----------------
    @PostMapping(value = "/generate-pdfs", produces = MediaType.APPLICATION_JSON_VALUE)
    @InternalOnly
    public ResponseEntity<Map<String, String>> generatePdfs(@RequestParam(required = false) String date,
                                                            @RequestParam(required = false) String locationsCsv) {
        LocalDate reportDate = resolveReportDate(date);
        List<String> locations = (locationsCsv != null && !locationsCsv.isBlank())
                ? Arrays.stream(locationsCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()
                : getLocationsListOrDefault(null);

        Map<String, String> result = new LinkedHashMap<>();
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);

        for (String loc : locations) {
            try {
                String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
                    logger.warn("⚠️ No client code configured for {}", loc);
                    result.put(loc, "no-clientcode");
                    continue;
                }

                List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                if (headerRows == null || headerRows.isEmpty()) {
                    logger.warn("⚠️ No data for location {} (client={}) on {}", loc, clientCode, reportDate);
                    result.put(loc, "no-data");
                    continue;
                }

                List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(headerRows, start, end, loc, clientCode, "All");
                byte[] pdf = pdfReportGenerator.generateTowerSummaryPdf(summaries, reportDate, loc);
                String encoded = Base64.getEncoder().encodeToString(pdf);
                result.put(loc, encoded);
                logger.info("📄 PDF generated for {} (client={}) ({} bytes)", loc, clientCode, pdf.length);
            } catch (Exception e) {
                logger.error("❌ PDF generation failed for {}: {}", loc, e.getMessage(), e);
                result.put(loc, "error:" + e.getMessage());
            }
        }
        return ResponseEntity.ok(result);
    }
    // ---------------- Manual send (generate PDF and send email) ----------------

    @PostMapping("/summary/send")
    @InternalOnly
    public ResponseEntity<String> sendSummaryReport(@RequestParam(required = false) String date,
                                                    @RequestParam(required = false) String locationsCsv) {
        logger.info("📧 /summary/send called with date={} locations={}", date, locationsCsv);

        try {
            LocalDate reportDate = resolveReportDate(date);

            List<String> locations = (locationsCsv != null && !locationsCsv.isBlank())
                    ? Arrays.stream(locationsCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()
                    : getLocationsListOrDefault(null);

            LocalDateTime startOfDay = reportDate.atStartOfDay();
            LocalDateTime endOfDay = startOfDay.plusDays(1).minusNanos(1);
            String formattedDate = reportDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"));

            if (scheduler.getLocationRecipientMap().isEmpty() && scheduler.getLocationToMap().isEmpty()) {
                logger.warn("⚠️ No recipients configured, aborting send");
                return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).body("No recipients configured");
            }

            String subjectBase = "RFID Report — " + formattedDate;
            String runId = UUID.randomUUID().toString().substring(0, 8);
            logger.info("RUN {}: manual send for {} locations", runId, locations.size());

            // Process each location independently to ensure per-location attachments and sends
            for (String rawLoc : locations) {
                if (rawLoc == null || rawLoc.isBlank()) {
                    logger.warn("⚠️ Skipping blank location entry");
                    continue;
                }

                String locKey = rawLoc.trim().toUpperCase(Locale.ROOT); // canonical key
                String displayName = rawLoc.trim();                     // for email body / filenames

                // Build attachments map per-location (fresh map each iteration)
                Map<String, byte[]> attachments = new LinkedHashMap<>();

                // Deterministic client code lookup (use lookupClientCode in SummaryService)
                String clientCode = summaryService.getClientCodeForLocation(locKey);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
                    logger.warn("⚠️ No client code configured for {}. Skipping.", locKey);
                    continue;
                }

                try {
                   /* // Tower summary
                    List<Object[]> headerRows = repository.getEmployeeHeaderData(startOfDay, endOfDay, locKey, clientCode);
                    List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(headerRows, startOfDay, endOfDay, locKey, clientCode, "All");
                    if (summaries != null && !summaries.isEmpty()) {
                        byte[] pdf = pdfReportGenerator.generateTowerSummaryPdf(summaries, reportDate, displayName);
                        String filename = uniqueFileName(attachments,
                                String.format("Tower_Report_%s_%s.pdf", locKey, reportDate.format(DateTimeFormatter.ISO_DATE)));
                        attachments.put(filename, pdf);
                        logger.info("📄 Tower PDF prepared for {} (client={}) ({} bytes)", locKey, clientCode, pdf.length);
                    } else {
                        logger.info("ℹ️ No tower summary data for {} (client={}) on {}", locKey, clientCode, reportDate);
                    }*/

                    // Non-punching
                    List<Object[]> npRows = nameMappingRepository.getNonPunchingEmployees(startOfDay, endOfDay, locKey, clientCode);
                    if (npRows != null && !npRows.isEmpty()) {
                        List<EmployeeFloorSummary> npSummaries = summaryService.buildNonPunchingSummaries(npRows, startOfDay, endOfDay, locKey, clientCode);
                        if (npSummaries != null && !npSummaries.isEmpty()) {
                            byte[] npPdf = pdfReportGenerator.generateNonPunchingPdf(npSummaries, reportDate, displayName);
                            String npFilename = uniqueFileName(attachments,
                                    String.format("NonPunching_Report_%s_%s.pdf", locKey, reportDate.format(DateTimeFormatter.ISO_DATE)));
                            attachments.put(npFilename, npPdf);
                            logger.info("📄 Non‑punching PDF prepared for {} (client={}) ({} bytes)", locKey, clientCode, npPdf.length);
                        } else {
                            logger.info("ℹ️ No non‑punching summaries for {} on {}", locKey, reportDate);
                        }
                    } else {
                        logger.info("ℹ️ No non‑punching employees found for {} on {}", locKey, reportDate);
                    }

                    // ---------------- ROOM REPORT ----------------
                    try {
                        int shiftH = 12;
                        int dayStart = 6;
                        int nightStart = 20;

                        List<RoomPunchSummary> roomSummaries =
                                summaryService.getRoomSummaryForEmployeeShiftAware(
                                        null, reportDate, locKey, clientCode, shiftH, dayStart, nightStart);

                        if (roomSummaries != null && !roomSummaries.isEmpty()) {

                            byte[] roomPdf = pdfReportGenerator.generateRoomReportPdf(
                                    roomSummaries, reportDate, displayName);

                            String roomFilename = uniqueFileName(
                                    attachments,
                                    String.format("Room_Report_%s_%s.pdf",
                                            locKey,
                                            reportDate.format(DateTimeFormatter.ISO_DATE))
                            );

                            attachments.put(roomFilename, roomPdf);

                            logger.info("📄 Room Report PDF prepared for {} (client={}) ({} bytes)",
                                    locKey, clientCode, roomPdf.length);

                        } else {
                            logger.info("ℹ️ No room report data for {} on {}", locKey, reportDate);
                        }

                    } catch (Exception ex) {
                        logger.error("❌ Error generating room report for {}: {}", locKey, ex.getMessage(), ex);
                    }



                } catch (Exception ex) {
                    logger.error("❌ Error building attachments for {}: {}", locKey, ex.getMessage(), ex);
                    continue;
                }

                if (attachments.isEmpty()) {
                    logger.warn("⚠️ No attachments for location {}, skipping send", locKey);
                    continue;
                }

                // Resolve recipients for this single location (preserve order, then dedupe)
                ResolvedRecipients resolved = scheduler.resolveForLocation(locKey);
                List<String> toList = resolved == null ? Collections.emptyList() : resolved.getTo();
                List<String> ccList = resolved == null ? Collections.emptyList() : resolved.getCc();

                // Dedupe while preserving order
                List<String> dedupedTo = toList.stream().distinct().collect(Collectors.toList());
                List<String> dedupedCc = ccList.stream().distinct().filter(e -> !dedupedTo.contains(e)).collect(Collectors.toList());

                if (dedupedTo.isEmpty()) {
                    logger.warn("⚠️ No TO recipients resolved for {}, skipping send", locKey);
                    continue;
                }

                String subject = String.format("%s - %s", subjectBase, locKey);
                String body = scheduler.buildCoverageMessage(Collections.singletonList(displayName), formattedDate);

                // Debug log to ensure attachments are per-location
                logger.info("RUN {} SEND_CALL loc='{}' clientCode='{}' toCount={} ccCount={} attachments={}",
                        runId, locKey, clientCode, dedupedTo.size(), dedupedCc.size(), attachments.keySet());

                try {
                    emailService.sendWithAttachments(
                            dedupedTo.toArray(new String[0]),
                            dedupedCc.toArray(new String[0]),
                            subject, body, attachments);
                    logger.info("✅ Email sent for {} to {} with {} attachments", locKey, dedupedTo, attachments.size());
                } catch (Exception sendEx) {
                    logger.error("❌ Failed to send email for {}: {}", locKey, sendEx.getMessage(), sendEx);
                }
            }

            return ResponseEntity.ok("✅ Tower-wise report(s) for " + formattedDate + " sent successfully!");
        } catch (Exception e) {
            logger.error("❌ Failed to generate or send report", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("❌ Failed to generate or send report: " + e.getMessage());
        }
    }


   /* // ---------------- Summary Download ----------------   current working code report enhancemnet
    @PostMapping("/summary/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadSummaryReport(
            @RequestParam String date,
            @RequestParam String location,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        LocalDate reportDate = LocalDate.parse(date);
        LocalDateTime fullDayStart = reportDate.atStartOfDay();
        LocalDateTime fullDayEnd = fullDayStart.plusHours(24);

        String clientCode = summaryService.getClientCodeForLocation(location);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.badRequest().body(null);
        }

        List<Object[]> headerRows = repository.getEmployeeHeaderData(fullDayStart, fullDayEnd, location, clientCode);
        List<EmployeeFloorSummary> summaries =
                summaryService.buildSummaries(headerRows, fullDayStart, fullDayEnd, location, clientCode, "All");

        if (summaries == null || summaries.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);
        }

        byte[] fileBytes;
        String filename;
        MediaType mediaType;

        switch (format.toLowerCase()) {
            case "excel":
                fileBytes = excelreport.generateTowerSummaryExcel(summaries, reportDate, location);
                filename = "Tower_Report_" + location + "_" +
                        reportDate.format(DateTimeFormatter.ISO_DATE) + ".xlsx";
                mediaType = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                break;
            case "csv":
                fileBytes = csvreport.generateTowerSummaryCsv(summaries, reportDate, location);
                filename = "Tower_Report_" + location + "_" +
                        reportDate.format(DateTimeFormatter.ISO_DATE) + ".csv";
                mediaType = MediaType.TEXT_PLAIN;
                break;
            default: // pdf
                fileBytes = pdfReportGenerator.generateTowerSummaryPdf(summaries, reportDate, location);
                filename = "Tower_Report_" + location + "_" +
                        reportDate.format(DateTimeFormatter.ISO_DATE) + ".pdf";
                mediaType = MediaType.APPLICATION_PDF;
        }


        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename)
                .contentType(mediaType)
                .body(fileBytes);
    }


    // ---------------- Tower-wise report endpoint (vendor-scoped) ----------------
    @GetMapping("/tower-report")
    @InternalOnly
    public ResponseEntity<?> getTowerReport(Authentication authentication,
                                            HttpServletRequest request,
                                            @RequestParam String date,
                                            @RequestParam String location,
                                            @RequestParam(defaultValue = "All") String tower,
                                            @RequestParam(required = false) String name) {

        logger.info("/tower-report called date={} location={} tower={} name={}", date, location, tower, name);

        // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }

        // fallback: request attribute set by JwtAuthFilter
        if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }

        // fallback: header from frontend
        if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }

        // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* leave clientCode null *//* }
            }
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }
        // --- end clientCode resolution ---

        location = location == null ? "" : location.trim();
        tower = tower == null ? "All" : tower.trim();

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusDays(1);

        // Always filter by clientCode + location
        List<Object[]> rows = repository.getTowerWiseData(start, end, location, tower, name, clientCode);
        List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(rows, start, end, location, clientCode, tower);

        if (summaries == null) summaries = Collections.emptyList();

        // Deduplicate by employeeId if duplicates can appear
        Map<String, EmployeeFloorSummary> unique = new LinkedHashMap<>();
        for (EmployeeFloorSummary s : summaries) {
            String id = s.getEmployeeId() == null ? "" : s.getEmployeeId().trim();
            if (!unique.containsKey(id)) {
                unique.put(id, s);
            } else {
                EmployeeFloorSummary existing = unique.get(id);
                if (s.getMissingPunch() > existing.getMissingPunch()) unique.put(id, s);
            }
        }
        summaries = new ArrayList<>(unique.values());

        // Sort deterministically before numbering
        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        // Reassign S.No sequentially (1-based)
        int sNo = 1;
        for (EmployeeFloorSummary s : summaries) {
            s.setsNo(sNo++);
        }

        return ResponseEntity.ok(Map.of(
                "data", summaries,
                "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                "tower", tower,
                "date", reportDate.toString()
        ));
    }

    // Employee-specific report endpoint (vendor-scoped)
    @GetMapping("/employee-report")
    @InternalOnly
    public ResponseEntity<?> getEmployeeReport(Authentication authentication,
                                               HttpServletRequest request,
                                               @RequestParam String date,
                                               @RequestParam String location,
                                               @RequestParam(defaultValue = "All") String tower,
                                               @RequestParam String employeeNo) {

        logger.info("/employee-report called date={} location={} tower={} employeeNo={}", date, location, tower, employeeNo);

        // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }

        // fallback: request attribute set by JwtAuthFilter
        if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }

        // fallback: header from frontend
        if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }

        // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* leave clientCode null *//* }
            }
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }
        // --- end clientCode resolution ---

        location = location == null ? "" : location.trim();
        tower = tower == null ? "All" : tower.trim();

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusDays(1);

        // Always filter by clientCode + location
        List<Object[]> rows = repository.getEmployeeTowerData(employeeNo, start, end, location, tower, clientCode);
        if (rows == null || rows.isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    "data", Collections.emptyList(),
                    "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                    "tower", tower,
                    "employeeNo", employeeNo,
                    "date", reportDate.toString()
            ));
        }

        // Build summaries
        List<EmployeeFloorSummary> summaries = summaryService.buildSummaries(rows, start, end, location, clientCode, tower);
        if (summaries == null || summaries.isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    "data", Collections.emptyList(),
                    "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                    "tower", tower,
                    "employeeNo", employeeNo,
                    "date", reportDate.toString()
            ));
        }

        // Deduplicate summaries by employeeId
        Map<String, EmployeeFloorSummary> uniqueByEmp = new LinkedHashMap<>();
        for (EmployeeFloorSummary s : summaries) {
            String id = s.getEmployeeId() == null ? "" : s.getEmployeeId().trim();
            if (!uniqueByEmp.containsKey(id)) {
                uniqueByEmp.put(id, s);
            } else {
                EmployeeFloorSummary existing = uniqueByEmp.get(id);
                if (s.getMissingPunch() > existing.getMissingPunch()) {
                    uniqueByEmp.put(id, s);
                }
            }
        }

        List<EmployeeFloorSummary> dedupedSummaries = new ArrayList<>(uniqueByEmp.values());

        // Assign sNo sequentially (1-based)
        int sNo = 1;
        for (EmployeeFloorSummary s : dedupedSummaries) {
            s.setsNo(sNo++);
        }

        return ResponseEntity.ok(Map.of(
                "data", dedupedSummaries,
                "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                "tower", tower,
                "employeeNo", employeeNo,
                "date", reportDate.toString()
        ));
    }


    // ---------------- Timing report endpoint (vendor-scoped) ----------------
    @GetMapping("/timing-report")
    @InternalOnly
    public ResponseEntity<?> getTimingReport(Authentication authentication,
                                             HttpServletRequest request,
                                             @RequestParam String date,
                                             @RequestParam String location,
                                             @RequestParam(defaultValue = "All") String tower,
                                             @RequestParam String employeeNo,
                                             @RequestParam(defaultValue = "15") int intervalMinutes) {

        logger.info("/timing-report called date={} location={} tower={} employeeNo={} intervalMinutes={}",
                date, location, tower, employeeNo, intervalMinutes);

        // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }

        // fallback: request attribute set by JwtAuthFilter
        if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }

        // fallback: header from frontend
        if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }

        // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* leave clientCode null *//* }
            }
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        location = location == null ? "" : location.trim();
        tower = tower == null ? "All" : tower.trim();

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected yyyy-MM-dd"));
        }

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusDays(1);
        Duration interval = Duration.ofMinutes(Math.max(1, intervalMinutes));

        // Always filter by clientCode + location
        List<Object[]> rawSwipes = repository.getTimingReportRaw(employeeNo, start, end, location, tower, clientCode);
        List<Map<String, Object>> timingData = summaryService.buildTimingReport(rawSwipes, interval, start, employeeNo, location, tower);

        return ResponseEntity.ok(Map.of(
                "data", timingData,
                "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                "tower", tower,
                "employeeNo", employeeNo,
                "date", reportDate.toString(),
                "intervalMinutes", interval.toMinutes()
        ));
    }*/

    // ---------------- Cron control ----------------
    @PostMapping("/cron/toggle")
    @InternalOnly
    public ResponseEntity<String> toggleCron(@RequestParam boolean enable) {
        logger.info("🔄 /cron/toggle called with enable={}", enable);
        scheduler.setCronEnabled(enable);
        return ResponseEntity.ok("Cron job " + (enable ? "enabled" : "disabled"));
    }

    // ---------------- Recipient Management (location-based) ----------------
    @PostMapping("/recipients/to/add")
    @InternalOnly
    public ResponseEntity<String> addTo(@RequestParam String location,
                                        @RequestParam String email) {
        if (location == null || location.isBlank() || email == null || !email.matches(".+@.+\\..+")) {
            return ResponseEntity.badRequest().body("❌ Invalid location or email");
        }
        boolean added = scheduler.addToForLocation(location, email);
        if (!added) return ResponseEntity.ok("⚠️ TO already exists for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("✅ TO " + email + " added for location " + location.trim().toUpperCase());
    }

    @DeleteMapping("/recipients/to/remove")
    @InternalOnly
    public ResponseEntity<String> removeTo(@RequestParam String location,
                                           @RequestParam String email) {
        boolean removed = scheduler.removeToForLocation(location, email);
        if (!removed) return ResponseEntity.ok("⚠️ TO not found for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("✅ TO " + email + " removed for location " + location.trim().toUpperCase());
    }

    @DeleteMapping("/recipients/to/clear")
    @InternalOnly
    public ResponseEntity<String> clearTo(@RequestParam String location) {
        scheduler.clearToForLocation(location);
        return ResponseEntity.ok("✅ Cleared TOs for location " + location.trim().toUpperCase());
    }

    @GetMapping("/recipients/to")
    @InternalOnly
    public ResponseEntity<Map<String, List<String>>> listTos() {
        return ResponseEntity.ok(scheduler.getLocationToMap());
    }


    @DeleteMapping("/recipients/clear")
    @InternalOnly
    public ResponseEntity<String> clearRecipients() {
        scheduler.clearRecipients();
        return ResponseEntity.ok("✅ All recipients cleared");
    }

    @GetMapping("/recipients")
    @InternalOnly
    public ResponseEntity<Map<String, String>> listRecipients() {
        return ResponseEntity.ok(scheduler.getLocationRecipientMap());
    }

    // ---------------- CC Management ----------------
    @PostMapping("/cc/add")
    @InternalOnly
    public ResponseEntity<String> addCc(@RequestParam String email) {
        if (email == null || !email.matches(".+@.+\\..+")) {
            return ResponseEntity.badRequest().body("❌ Invalid email format");
        }
        scheduler.addCc(email);
        return ResponseEntity.ok("✅ Added CC recipient: " + email);
    }

    @DeleteMapping("/cc/remove")
    @InternalOnly
    public ResponseEntity<String> removeCc(@RequestParam String email) {
        scheduler.removeCc(email);
        return ResponseEntity.ok("✅ Removed CC recipient: " + email);
    }

    @DeleteMapping("/cc/clear")
    @InternalOnly
    public ResponseEntity<String> clearAllCcRecipients() {
        scheduler.clearCcRecipients();
        return ResponseEntity.ok("✅ All CC recipients have been removed.");
    }

    @GetMapping("/cc")
    @InternalOnly
    public ResponseEntity<List<String>> listCcRecipients() {
        return ResponseEntity.ok(scheduler.getCcRecipients());
    }

    // ---------------- Location-specific CC Management ----------------
    @PostMapping("/cc/locations/add")
    @InternalOnly
    public ResponseEntity<String> addLocationCc(@RequestParam String location,
                                                @RequestParam String email) {
        if (location == null || location.isBlank()) {
            return ResponseEntity.badRequest().body("❌ Location cannot be blank");
        }
        if (email == null || !email.matches(".+@.+\\..+")) {
            return ResponseEntity.badRequest().body("❌ Invalid email format");
        }
        boolean added = scheduler.addCcForLocation(location, email);
        if (!added) return ResponseEntity.ok("⚠️ CC already exists for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("✅ Added CC " + email + " for location " + location.trim().toUpperCase());
    }

    @DeleteMapping("/cc/locations/remove")
    @InternalOnly
    public ResponseEntity<String> removeLocationCc(@RequestParam String location,
                                                   @RequestParam String email) {
        if (location == null || location.isBlank()) {
            return ResponseEntity.badRequest().body("❌ Location cannot be blank");
        }
        boolean removed = scheduler.removeCcForLocation(location, email);
        if (!removed) return ResponseEntity.ok("⚠️ CC not found for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("✅ Removed CC " + email + " for location " + location.trim().toUpperCase());
    }

    @DeleteMapping("/cc/locations/clear")
    @InternalOnly
    public ResponseEntity<String> clearLocationCc(@RequestParam String location) {
        if (location == null || location.isBlank()) {
            return ResponseEntity.badRequest().body("❌ Location cannot be blank");
        }
        scheduler.clearCcForLocation(location);
        return ResponseEntity.ok("✅ Cleared CCs for location " + location.trim().toUpperCase());
    }

    @GetMapping("/cc/locations")
    @InternalOnly
    public ResponseEntity<Map<String, List<String>>> listLocationCcs() {
        return ResponseEntity.ok(scheduler.getLocationCcMap());
    }

    // ---------------- Combined View ----------------
    @GetMapping("/all")
    @InternalOnly
    public ResponseEntity<Map<String, Object>> getAllRecipients() {
        Map<String, Object> result = new HashMap<>();
        result.put("recipients_legacy", scheduler.getLocationRecipientMap());
        result.put("recipients_multi", scheduler.getLocationToMap());
        result.put("ccGlobal", scheduler.getCcRecipients());
        result.put("ccLocations", scheduler.getLocationCcMap());
        return ResponseEntity.ok(result);
    }




    @GetMapping("/email/status")
    @InternalOnly
    public ResponseEntity<String> getEmailStatus() {
        try {
            String status = emailService.getQuotaStatus();
            return ResponseEntity.ok("📬 " + status);
        } catch (Exception e) {
            logger.error("❌ Failed to fetch email status", e);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("❌ Unable to fetch email status: " + e.getMessage());
        }
    }
    // ---------------- Recipients ----------------


    @PostMapping("/recipients/add")
    @InternalOnly
    public ResponseEntity<String> addRecipient(@RequestParam String location,
                                               @RequestParam String email) {
        if (location == null || location.isBlank() || email == null || !email.matches(".+@.+\\..+")) {
            throw new CustomMessageException(HttpStatus.NOT_FOUND, "LOC-404", "Location cannot be invalid or empty");
        }
        boolean added = scheduler.addToForLocation(location, email);
        if (!added) return ResponseEntity.ok("Recipient already exists for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("Recipient " + email + " assigned");
    }

    @DeleteMapping("/recipients/remove")
    @InternalOnly
    public ResponseEntity<String> removeRecipient(@RequestParam String location,
                                                  @RequestParam(required = false) String email) {
        if (location == null || location.isBlank()) {
            return ResponseEntity.badRequest().body("Invalid location");
        }
        boolean removed = scheduler.removeToForLocation(location, email);
        if (!removed) return ResponseEntity.ok("Recipient not found for location " + location.trim().toUpperCase());
        return ResponseEntity.ok("Recipient removed");
    }

    // manual report was send to the email  the report enhanceing 12/06/26 -------------------------------------------------------------------------------------------------------

   /* @GetMapping("/nonpunching/csv")
    @InternalOnly
    public ResponseEntity<byte[]> getNonPunchingCsv(@RequestParam String date,
                                                    @RequestParam(required = false) String location) {
        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);
        String loc = (location == null || location.isBlank()) ? defaultLocation : location.trim();

        String clientCode = summaryService.getClientCodeForLocation(loc);
        if (clientCode == null && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(("No client code configured for " + loc).getBytes(StandardCharsets.UTF_8));
        }

        List<Object[]> rows = nameMappingRepository.getNonPunchingEmployees(start, end, loc, clientCode);
        StringBuilder sb = new StringBuilder();
        sb.append("S.No,Employee ID,Name,Designation,ClientCode,Location\n");

        int i = 1;
        for (Object[] r : rows) {
            sb.append(i++).append(",")
                    .append(escapeCsv((String) r[1])).append(",")
                    .append(escapeCsv((String) r[2])).append(",")
                    .append(escapeCsv((String) r[3])).append(",")
                    .append(escapeCsv((String) r[4])).append(",")
                    .append(escapeCsv((String) r[5])).append("\n");
        }

        String filename = "nonpunching_report_" + loc + "_" + reportDate + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.valueOf("text/csv"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // non punching report pagination with location wish filter option
    @GetMapping("/nonpunching-summary")
    @InternalOnly
    public ResponseEntity<?> getNonPunchingSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam String date,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "15") int size) {

        LocalDate reportDate;
        try {
            reportDate = LocalDate.parse(date);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date"));
        }

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime end = start.plusHours(24);
        String loc = (location == null || location.isBlank()) ? defaultLocation : location.trim();

        // Resolve clientCode: prefer token/authentication/request attribute/header, fallback to service lookup by location
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }
        if ((clientCode == null || clientCode.isBlank()) && request != null && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }
        if ((clientCode == null || clientCode.isBlank()) && request != null && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }
        if ((clientCode == null || clientCode.isBlank()) && request != null) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* ignore *//* }
            }
        }

        // Final fallback: service lookup by location (keeps previous behavior)
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            clientCode = summaryService.getClientCodeForLocation(loc);
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No client code for " + loc));
        }

        // without cache layer implementation backup code

       *//* List<Object[]> rows = nameMappingRepository.getNonPunchingEmployees(start, end, loc, clientCode);
        List<EmployeeFloorSummary> summaries = summaryService.buildNonPunchingSummaries(rows, start, end, loc, clientCode);*//*

        // new cache layer implemented

        final String _c3 = clientCode;
        final LocalDate _d3 = reportDate;
        final String _l3 = loc;
      List<EmployeeFloorSummary> summaries =
          cacheService.buildAndCacheNonPunching(_c3, _d3, _l3, () -> {
              List<Object[]> rows = nameMappingRepository
                                     .getNonPunchingEmployees(start, end, _l3, _c3);
              return summaryService.buildNonPunchingSummaries(rows, start, end, _l3, _c3);
          });


        if (summaries == null) summaries = Collections.emptyList();

        int total = summaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex) ? List.of() : summaries.subList(fromIndex, toIndex);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages),
                "location", loc,
                "clientCode", clientCode == null ? "ALL" : clientCode,
                "date", reportDate.toString()
        );
        return ResponseEntity.ok(result);
    }


    // manual offline report send to the email -------------------------------------------------

    @GetMapping("/offline/send")
    @InternalOnly
    public ResponseEntity<String> sendOfflineReport(@RequestParam String location,
                                                    @RequestParam String clientCode) {
        try {
            LocalDate reportDate = LocalDate.now().minusDays(1);
            Timestamp startTs = Timestamp.valueOf(reportDate.atStartOfDay());
            Timestamp endTs = Timestamp.valueOf(reportDate.plusDays(1).atStartOfDay().minusSeconds(1));


            List<Object[]> rows = offlineRepo.getOfflineRoomsByRange(location, clientCode, startTs, endTs);

            List<OfflineDevice> devices = new ArrayList<>();
            int sNo = 1;
            for (Object[] r : rows) {
                if (r == null || r.length < 3) continue;
                devices.add(new OfflineDevice(sNo++, r[0].toString(), r[1].toString(), r[2].toString()));
            }

            int totalRooms = offlineRepo.countTotalRooms(location, clientCode);
            int reportedRooms = offlineRepo.countReportedRoomsByRange(location, clientCode, startTs, endTs);
            int offlineCount = devices.size();

            byte[] pdf = pdfReportGenerator.generateOfflinePdf(devices, reportDate, location,
                    totalRooms, reportedRooms, offlineCount);

            String fileName = String.format("RFID_Offline_%s_%s.pdf",
                    location, reportDate.format(DateTimeFormatter.ISO_DATE));

            // send email
            EmailScheduler.ResolvedRecipients resolved = scheduler.resolveForGroup(List.of(location));
            emailService.sendWithAttachments(resolved.getTo(), resolved.getCc(),
                    "RFID Offline Report – " + location,
                    scheduler.buildCoverageMessage(List.of(location),
                            reportDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"))),
                    Map.of(fileName, pdf));

            return ResponseEntity.ok("Offline report sent successfully for " + location);
        } catch (Exception ex) {
            return ResponseEntity.internalServerError().body("Failed to send report: " + ex.getMessage());
        }
    }



@GetMapping("/offline/summary")
public ResponseEntity<?> getOfflineReportSummary(Authentication authentication,
                                                 HttpServletRequest request,
                                                 @RequestParam String location,
                                                 @RequestParam(required = false, defaultValue = "1") int page,
                                                 @RequestParam(required = false, defaultValue = "15") int size,
                                                 @RequestParam(required = false) String date) {

    logger.info("/offline/summary called location={} page={} size={} date={}", location, page, size, date);

    // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
    String clientCode = null;
    if (authentication != null) {
        Object details = authentication.getDetails();
        if (details instanceof String) {
            clientCode = (String) details;
        } else if (details instanceof Map) {
            Object cc = ((Map<?, ?>) details).get("clientCode");
            if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
            if (cc != null) clientCode = String.valueOf(cc);
        }
    }

    // fallback: request attribute set by JwtAuthFilter
    if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
        clientCode = String.valueOf(request.getAttribute("clientCode"));
    }

    // fallback: header from frontend
    if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
        clientCode = request.getHeader("X-Client-Code");
    }

    // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                    clientCode = TenantContext.getClientCode();
            } catch (Exception ignored) { *//* leave clientCode null *//* }
        }
    }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Missing client code in token"));
    }
    // --- end clientCode resolution ---

    // Validate/normalize date
    LocalDate reportDate;
    try {
        reportDate = (date == null || date.isBlank()) ? LocalDate.now().minusDays(1) : LocalDate.parse(date);
    } catch (DateTimeParseException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format, expected yyyy-MM-dd"));
    }

    if (page < 1) page = 1;
    if (size < 1) size = 15;
    final int MAX_PAGE_SIZE = 500;
    if (size > MAX_PAGE_SIZE) size = MAX_PAGE_SIZE;

    LocalDateTime start = reportDate.atStartOfDay();
    LocalDateTime end = start.plusDays(1);

    // Always filter by clientCode + location
    List<Object[]> rawRows = offlineRepo.getOfflineRoomsByRange(location, clientCode,
            Timestamp.valueOf(start), Timestamp.valueOf(end));
    if (rawRows == null) rawRows = Collections.emptyList();

    List<com.tamsen.rfidreport.dto.OfflineDevice> devices = new ArrayList<>();
    for (Object[] r : rawRows) {
        if (r == null) continue;
        String room = r.length > 0 && r[0] != null ? r[0].toString() : "";
        String floor = r.length > 1 && r[1] != null ? r[1].toString() : "";
        String loc = r.length > 2 && r[2] != null ? r[2].toString() : location;
        devices.add(new com.tamsen.rfidreport.dto.OfflineDevice(0, room, loc, floor));
    }

    // Compute summary counts with clientCode enforced
    int totalRooms = offlineRepo.countTotalRooms(location, clientCode);
    int reportedRooms = offlineRepo.countReportedRoomsByRange(location, clientCode,
            Timestamp.valueOf(start), Timestamp.valueOf(end));
    int offlineCount = devices.size();

    // Server-side pagination
    int total = devices.size();
    int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
    int fromIndex = Math.min((page - 1) * size, total);
    int toIndex = Math.min(fromIndex + size, total);
    List<com.tamsen.rfidreport.dto.OfflineDevice> pageRows =
            (fromIndex >= toIndex) ? Collections.emptyList() : devices.subList(fromIndex, toIndex);

    int startSno = (page - 1) * size;
    for (int i = 0; i < pageRows.size(); i++) {
        pageRows.get(i).setSNo(startSno + i + 1);
    }

    Map<String, Object> result = Map.of(
            "data", pageRows,
            "meta", Map.of(
                    "total", total,
                    "page", page,
                    "per_page", size,
                    "total_pages", totalPages
            ),
            "location", location,
                "clientCode", clientCode == null ? "ALL" : clientCode,
            "date", reportDate.toString(),
            "summary", Map.of(
                    "totalRooms", totalRooms,
                    "reportedRooms", reportedRooms,
                    "offlineCount", offlineCount
            )
    );

        return ResponseEntity.ok(result);
    }
*/
    // ---------------- Active Units Endpoints ----------------

    /*@GetMapping("/active-units-report")
    @InternalOnly
    public ResponseEntity<?> getActiveUnitsReport(@RequestParam String date,
                                                  @RequestParam(defaultValue = "All") String location,
                                                  @RequestParam(defaultValue = "All") String tower) {
        location = location.trim();
        tower = tower.trim();

        List<ActiveUnitReportDTO> report = activeUnitService.getReport(location, tower);

        return ResponseEntity.ok(Map.of(
                "data", report,
                "location", location,
                "tower", tower,
                "date", date
        ));
    }


    @PostMapping("/active-units")
    @InternalOnly
    public ResponseEntity<?> addActiveUnit(@RequestBody ActiveUnit unit) {
        ActiveUnit saved = activeUnitService.addUnit(unit);
        return ResponseEntity.ok(Map.of(
                "message", "Active unit added successfully",
                "data", saved
        ));
    }

    @DeleteMapping("/active-units/{id}")
    @InternalOnly
    public ResponseEntity<?> deleteActiveUnit(@PathVariable Long id) {
        activeUnitService.deleteById(id);
        return ResponseEntity.ok(Map.of(
                "message", "Active unit deleted successfully",
                "id", id
        ));
    }

    @DeleteMapping("/active-units")
    @InternalOnly
    public ResponseEntity<?> deleteByLocationAndTower(@RequestParam String location,
                                                      @RequestParam String tower) {
        activeUnitService.deleteByLocationAndTower(location.trim(), tower.trim());
        return ResponseEntity.ok(Map.of(
                "message", "Deleted active units",
                "location", location,
                "tower", tower
        ));
    }
*/



        // ──────────────────────────────────────────────────────────────────────
        // GET /api/active-units-report
        // ──────────────────────────────────────────────────────────────────────
        @GetMapping("/active-units-report")
        @PreAuthorize("hasRole('MASTERADMIN')")
        public ResponseEntity<?> getActiveUnitsReport(
                @RequestParam String date,
                @RequestParam(defaultValue = "All") String location,
                @RequestParam(defaultValue = "All") String tower,
                Authentication authentication,
                HttpServletRequest request) {
            try {
                location = location.trim();
                tower    = tower.trim();

                RfidReportScope.Resolved reportScope = resolveRfidReportScope();
                List<ActiveUnitReportDTO> report = activeUnitService.getReport(
                        location, tower, reportScope.clientCodes());

                return ResponseEntity.ok(Map.of(
                        "data",     report,
                        "location", location,
                        "tower",    tower,
                        "date",     date,
                        "scope",    reportScope.mode(),
                        "count",    report.size()
                ));
            } catch (Exception e) {
                return ResponseEntity
                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "Failed to load report: " + e.getMessage()));
            }
        }

        // ──────────────────────────────────────────────────────────────────────
        // POST /api/active-units
        // Body: { "location": "KSV", "tower": "A", "noOfDevices": 200 }
        // ──────────────────────────────────────────────────────────────────────
        @PostMapping("/active-units")
        @PreAuthorize("hasRole('MASTERADMIN')")
        public ResponseEntity<?> addActiveUnit(@RequestBody ActiveUnitRequest request) {
            try {
                String clientCode = tenantScopeResolver.resolveWriteClientCode(request.clientCode());
                ActiveUnit saved = activeUnitService.addUnit(request, clientCode);
                return ResponseEntity.ok(Map.of(
                        "message", "Active unit added successfully",
                        "data",    saved
                ));
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
            } catch (SecurityException e) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
            } catch (Exception e) {
                return ResponseEntity
                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "Failed to add unit: " + e.getMessage()));
            }
        }

        // ──────────────────────────────────────────────────────────────────────
        // PUT /api/active-units/{id}
        // Updates ONLY the unit with this specific ID.
        // Body: { "location": "KSV", "tower": "A", "noOfDevices": 300 }
        //
        // This is the correct approach: use the DB row's primary key (id) to
        // target exactly one record. No ambiguity about which row gets changed.
        // ──────────────────────────────────────────────────────────────────────
        @PutMapping("/active-units/{id}")
        @PreAuthorize("hasRole('MASTERADMIN')")
        public ResponseEntity<?> updateActiveUnit(
                @PathVariable Long id,
                @RequestBody ActiveUnitRequest request) {
            try {
                String clientCode = tenantScopeResolver.resolveWriteClientCode(request.clientCode());
                ActiveUnit updated = activeUnitService.updateById(id, request, clientCode);
                return ResponseEntity.ok(Map.of(
                        "message", "Active unit updated successfully",
                        "data",    updated
                ));
            } catch (IllegalArgumentException e) {
                HttpStatus status = e.getMessage() != null && e.getMessage().contains("not found")
                        ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
                return ResponseEntity.status(status)
                        .body(Map.of("error", e.getMessage()));
            } catch (SecurityException e) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
            } catch (Exception e) {
                return ResponseEntity
                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "Failed to update unit: " + e.getMessage()));
            }
        }

        // ──────────────────────────────────────────────────────────────────────
        // DELETE /api/active-units/{id}
        // Deletes ONLY the unit with this specific ID.
        // ──────────────────────────────────────────────────────────────────────
        @DeleteMapping("/active-units/{id}")
        @PreAuthorize("hasRole('MASTERADMIN')")
        public ResponseEntity<?> deleteActiveUnit(@PathVariable Long id) {
            try {
                String clientCode = tenantScopeResolver.resolveWriteClientCode(null);
                activeUnitService.deleteById(id, clientCode);
                return ResponseEntity.ok(Map.of(
                        "message", "Active unit deleted successfully",
                        "id",      id
                ));
            } catch (IllegalArgumentException e) {
                HttpStatus status = e.getMessage() != null && e.getMessage().contains("not found")
                        ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
                return ResponseEntity.status(status)
                        .body(Map.of("error", e.getMessage()));
            } catch (SecurityException e) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
            } catch (Exception e) {
                return ResponseEntity
                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "Failed to delete unit: " + e.getMessage()));
            }
        }

   /* // report download   this is the comment  for report enhancement

    @PostMapping("/timing/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadTimingReport(@RequestParam String date,
                                                       @RequestParam String employeeNo,
                                                       @RequestParam(required = false) String location,
                                                       @RequestParam(required = false) String tower,
                                                       @RequestParam(defaultValue = "15") int intervalMinutes,
                                                       @RequestParam(defaultValue = "pdf") String format) throws Exception {
        LocalDate reportDate = parseDateTolerant(date);
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime endExclusive = start.plusDays(1);
        String loc = normalizeLocation(location);
        String tw = normalizeTower(tower);

        String clientCode = summaryService.getClientCodeForLocation(loc);
        log.info("timing/download params date={} start={} end={} location={} tower={} employeeNo={} format={}",
                reportDate, start, endExclusive, loc, tw, employeeNo, format);

        // repository query must use >= :start AND < :end and accept tower = 'All'
        List<Object[]> rawSwipes = repository.getTimingReportRaw(employeeNo, start, endExclusive, loc, tw, clientCode);
        log.info("timing/download fetched rawSwipes={}", rawSwipes == null ? 0 : rawSwipes.size());

        // build timing maps (canonical shape)
        List<Map<String,Object>> timingMaps = summaryService.buildTimingReport(
                rawSwipes,
                Duration.ofMinutes(intervalMinutes),
                start,
                employeeNo,
                loc,
                tw
        );

        byte[] fileBytes;
        if ("pdf".equalsIgnoreCase(format)) {
            List<TimingDTO> timingDtos = toTimingDTOs(timingMaps);
            log.info("timing/download -> timingDtos.size={} firstElementClass={}",
                    timingDtos.size(),
                    timingDtos.isEmpty() ? "none" : timingDtos.get(0).getClass().getName());
            fileBytes = reportDispatcher.generateFile(timingDtos, format, reportDate, loc, "timing");
        } else {
            log.info("timing/download -> timingMaps.size={} firstElementClass={}",
                    timingMaps.size(),
                    timingMaps.isEmpty() ? "none" : timingMaps.get(0).getClass().getName());
            fileBytes = reportDispatcher.generateFile(timingMaps, format, reportDate, loc, "timing");
        }

        return buildResponse(fileBytes, "Timing_Report_" + employeeNo + "_" + reportDate, format);
    }


    @PostMapping("/employee/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadEmployeeReport(@RequestParam String date,
                                                         @RequestParam String employeeNo,
                                                         @RequestParam(required = false) String location,
                                                         @RequestParam(required = false) String tower,
                                                         @RequestParam(defaultValue = "pdf") String format) throws Exception {
        LocalDate reportDate = parseDateTolerant(date);
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime endExclusive = start.plusDays(1);
        String loc = normalizeLocation(location);
        String tw = normalizeTower(tower);

        String clientCode = summaryService.getClientCodeForLocation(loc);
        log.info("employee/download params date={} start={} end={} location={} tower={} employeeNo={} format={}",
                reportDate, start, endExclusive, loc, tw, employeeNo, format);

        List<Object[]> rows = repository.getEmployeeTowerData(employeeNo, start, endExclusive, loc, tw, clientCode);
        log.info("employee/download fetched rows={}", rows == null ? 0 : rows.size());

        Object data = summaryService.buildSummaries(rows, start, endExclusive, loc, clientCode, tw);

        byte[] fileBytes = reportDispatcher.generateFile(data, format, reportDate, loc, "employee");
        return buildResponse(fileBytes, "Employee_Report_" + employeeNo + "_" + reportDate, format);
    }


    @PostMapping("/tower/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadTowerReport(@RequestParam String date,
                                                      @RequestParam(required = false) String location,
                                                      @RequestParam(required = false) String tower,
                                                      @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate format
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDate reportDate = parseDateTolerant(date);
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime endExclusive = start.plusDays(1);
        String loc = normalizeLocation(location);
        String tw = normalizeTower(tower);

        String clientCode = summaryService.getClientCodeForLocation(loc);
        log.info("tower/download params date={} start={} end={} location={} tower={} format={}",
                reportDate, start, endExclusive, loc, tw, format);

        List<Object[]> rows = repository.getTowerWiseData(start, endExclusive, loc, tw, null, clientCode);
        log.info("tower/download fetched rows={}", rows == null ? 0 : rows.size());

        Object data = summaryService.buildSummaries(rows, start, endExclusive, loc, clientCode, tw);

byte[] fileBytes = reportDispatcher.generateFile(data, fmt, reportDate, loc, "tower");
        return buildResponse(fileBytes, "Tower_Report_" + tw + "_" + reportDate, fmt);
    }


@PostMapping("/nonpunching/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadNonPunchingReport(@RequestParam String date,
                                                            @RequestParam(required = false) String location,
                                                            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate format
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDate reportDate = parseDateTolerant(date);
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime endExclusive = start.plusDays(1);
        String loc = normalizeLocation(location);

        String clientCode = summaryService.getClientCodeForLocation(loc);
        log.info("nonpunching/download params date={} start={} end={} location={} format={}",
                reportDate, start, endExclusive, loc, fmt);

        List<Object[]> rows = nameMappingRepository.getNonPunchingEmployees(start, endExclusive, loc, clientCode);
        log.info("nonpunching/download fetched rows={}", rows == null ? 0 : rows.size());

        Object data = summaryService.buildNonPunchingSummaries(rows, start, endExclusive, loc, clientCode);

byte[] fileBytes = reportDispatcher.generateFile(data, fmt, reportDate, loc, "nonpunching");
        return buildResponse(fileBytes, "NonPunching_Report_" + loc + "_" + reportDate, fmt);
    }


@PostMapping("/offline/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadOfflineReport(@RequestParam String date,
                                                        @RequestParam(required = false) String location,
                                                        @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate format
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDate reportDate = parseDateTolerant(date);
        LocalDateTime start = reportDate.atStartOfDay();
        LocalDateTime endExclusive = start.plusDays(1);
        String loc = normalizeLocation(location);

        String clientCode = summaryService.getClientCodeForLocation(loc);
        log.info("offline/download params date={} start={} end={} location={} format={}",
                reportDate, start, endExclusive, loc, format);

        // repository returns rows of offline devices
        List<Object[]> rows = offlineRepo.getOfflineRoomsByRange(loc, clientCode, Timestamp.valueOf(start), Timestamp.valueOf(endExclusive.minusSeconds(1)));
        log.info("offline/download fetched rows={}", rows == null ? 0 : rows.size());

        List<OfflineDevice> devices = new ArrayList<>();
        if (rows != null) {
            for (Object[] r : rows) {
                devices.add(new OfflineDevice(
                        Integer.parseInt(r[0].toString()),
                        r[1].toString(),
                        r[2].toString(),
                        r[3].toString()
                ));
            }
        }

        // compute totals for offline report
        int totalRooms = devices.size(); // or compute from DB if available
        int reportedRooms = Math.max(0, totalRooms - devices.size());
        int offlineCount = devices.size();

        byte[] fileBytes = reportDispatcher.generateFile(devices, fmt, reportDate, loc, "offline");
        return buildResponse(fileBytes, "Offline_Report_" + loc + "_" + reportDate, fmt);
    }



    *//**
     * GET /api/roomreport
     *
     * Query params:
     *  - date (yyyy-MM-dd) optional, defaults to yesterday
     *  - location optional (e.g., KSV)
     *  - clientCode optional
     *
     * Returns: application/pdf (attachment) when data exists, 204 No Content when no rows.
     *//*
    @GetMapping(value = "/roomreport")
    @InternalOnly
    public ResponseEntity<byte[]> roomReport(
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "shiftHours", required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(value = "dayStart", required = false, defaultValue = "6") Integer dayShiftStartHour,
            @RequestParam(value = "nightStart", required = false, defaultValue = "20") Integer nightShiftStartHour) {

        try {
            LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
            String locKey = (location == null || location.isBlank()) ? null : location.trim();
            String client = (clientCode == null || clientCode.isBlank()) ? null : clientCode.trim();
            int shiftH = (shiftHours == null || shiftHours <= 0) ? 12 : shiftHours;
            int dayStart = (dayShiftStartHour == null || dayShiftStartHour < 0 || dayShiftStartHour > 23) ? 6 : dayShiftStartHour;
            int nightStart = (nightShiftStartHour == null || nightShiftStartHour < 0 || nightShiftStartHour > 23) ? 20 : nightShiftStartHour;

            logger.info("Room report requested -> date={}, location={}, clientCode={}, shiftHours={}, dayStart={}, nightStart={}",
                    reportDate, locKey, client, shiftH, dayStart, nightStart);
            logger.debug("roomReport invoked: date={}, location={}, clientCode={}, principal={}",
                    reportDate, locKey, client,
                    SecurityContextHolder.getContext().getAuthentication() == null
                            ? "anonymous"
                            : SecurityContextHolder.getContext().getAuthentication().getName());

            // Basic validation
            LocalDate oneYearAgo = LocalDate.now().minusYears(1);
            if (reportDate.isBefore(oneYearAgo) || reportDate.isAfter(LocalDate.now(ZoneId.of("Asia/Kolkata")))) {
                logger.warn("Requested reportDate out of allowed range: {}", reportDate);
                return ResponseEntity.badRequest().build();
            }

            // Call the shift-aware service
            List<RoomPunchSummary> roomSummaries = summaryService.getRoomSummaryForEmployeeShiftAware(
                    null, reportDate, locKey, client, shiftH, dayStart, nightStart);

            if (roomSummaries == null || roomSummaries.isEmpty()) {
                logger.info("No room summaries for {} (location={}, client={})", reportDate, locKey, client);
                return ResponseEntity.noContent().build();
            }

            String displayName = (locKey == null ? "ALL" : locKey.toUpperCase());
            byte[] pdf = pdfReportGenerator.generateRoomReportPdf(roomSummaries, reportDate, displayName);

            if (pdf == null || pdf.length == 0) {
                logger.error("PDF generator returned empty content for {} {}", displayName, reportDate);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }

            String rawFilename = String.format("Room_Report_%s_%s.pdf", displayName, reportDate.format(FILE_DATE_FMT));
            String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.toString()).replaceAll("\\+", "%20");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentLength(pdf.length);
            headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
            headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

            logger.info("Returning room PDF: {} ({} bytes)", rawFilename, pdf.length);
            return new ResponseEntity<>(pdf, headers, HttpStatus.OK);

        } catch (Exception ex) {
            logger.error("Error generating room report (date={}, location={}, client={}) : {}", date, location, clientCode, ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
*/


// this location and tower is directly use the main table
   /* @GetMapping("/locations")
    public ResponseEntity<?> getLocations(Authentication authentication, HttpServletRequest request) {
        String clientCode = resolveClientCode(request, authentication);

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        try {
            List<String> locations = summaryService.getLocationsForClient(clientCode);
            return ResponseEntity.ok(Map.of("locations", locations));
        } catch (Exception ex) {
            logger.error("Error fetching locations for clientCode ={}", clientCode, ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "failed to fetch locations"));
        }
    }




    @GetMapping("/towers")
    public ResponseEntity<?> getTowers(Authentication authentication, HttpServletRequest request) {
        String clientCode = resolveClientCode(request, authentication);

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid client code"));
        }

        try {
            List<String> towers = summaryService.getTowersForClient(clientCode);
            return ResponseEntity.ok(Map.of("towers", towers));
        } catch (Exception ex) {
            logger.error("Error fetching tower for clientCode={}", clientCode, ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "failed to fetch tower"));
        }
    }
*/

   // new  location and tower api for the after the implement the mastertable to handle the direclty api

    @GetMapping("/locations")
    public ResponseEntity<?> getLocations(
            Authentication authentication,
            HttpServletRequest request) {

        try {
            RfidReportScope.Resolved reportScope = resolveRfidReportScope();
            LocationTowerUpsertDto dto = service.getLocationsForClients(reportScope.clientCodes());
            return ResponseEntity.ok(dto);
        } catch (Exception ex) {
            log.error("Error fetching report locations", ex);
            return internalError("Failed to fetch locations");
        }
    }

    // ── GET /towers ───────────────────────────────────────────────

    /**
     * @param location optional — when absent or "All", returns all towers for the client.
     *                 When a specific location is given, returns only that location's towers.
     */
    @GetMapping("/towers")
    public ResponseEntity<?> getTowers(
            @RequestParam(name = "location", required = false) String location,
            Authentication authentication,
            HttpServletRequest request) {

        try {
            RfidReportScope.Resolved reportScope = resolveRfidReportScope();
            LocationTowerUpsertDto dto = service.getTowersForClients(reportScope.clientCodes(), location);
            return ResponseEntity.ok(dto);
        } catch (SecurityException se) {
            log.warn("Security violation for report location={}", location);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", se.getMessage()));
        } catch (Exception ex) {
            log.error("Error fetching report towers for location={}", location, ex);
            return internalError("Failed to fetch towers");
        }
    }

    // ── Helpers ───────────────────────────────────────────────────

    private ResponseEntity<Map<String, String>> unauthorized(String msg) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", msg));
    }

    private ResponseEntity<Map<String, String>> internalError(String msg) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", msg));
    }




    // -------------------- Helpers --------------------
    private static final DateTimeFormatter DMY =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private LocalDate parseDateTolerant(String date) {
        try {
            return LocalDate.parse(date, DMY);
        } catch (DateTimeParseException e) {
            return LocalDate.parse(date); // fallback to ISO yyyy-MM-dd
        }
    }

    private String normalizeLocation(String location) {
        return (location == null || location.isBlank()) ? defaultLocation : location.trim().toUpperCase();
    }

    private String normalizeTower(String tower) {
        if (tower == null || tower.isBlank()) return "All";
        return "ALL".equalsIgnoreCase(tower) ? "All" : tower.trim().toUpperCase();
    }

    private ResponseEntity<byte[]> buildResponse(byte[] fileBytes, String baseFilename, String format) {
        if (fileBytes == null || fileBytes.length == 0) {
            log.error("Empty fileBytes for report {}", baseFilename);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(("Failed to generate report").getBytes(StandardCharsets.UTF_8));
        }
        String filename = baseFilename + "." + (format.equalsIgnoreCase("excel") ? "xlsx" : format);
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8);
        MediaType mediaType = format.equalsIgnoreCase("pdf") ? MediaType.APPLICATION_PDF :
                format.equalsIgnoreCase("csv") ? MediaType.TEXT_PLAIN :
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"; filename*=UTF-8''" + encoded)
                .contentType(mediaType)
                .contentLength(fileBytes.length)
                .body(fileBytes);
    }


    // imports: java.time.format.DateTimeFormatter, java.sql.Timestamp, java.util.stream.Collectors
    private List<TimingDTO> toTimingDTOs(List<Map<String,Object>> timingMaps) {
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
// room report download with athurized client code with role based permision , to download the reports
   /* @GetMapping("/roomreport/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadRoomReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "shiftHours", required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(value = "dayStart", required = false, defaultValue = "6") Integer dayShiftStartHour,
            @RequestParam(value = "nightStart", required = false, defaultValue = "20") Integer nightShiftStartHour,
            @RequestParam(value = "page", required = false, defaultValue = "1") Integer page,
            @RequestParam(value = "size", required = false, defaultValue = "10") Integer size,
            @RequestParam(value = "format", required = false, defaultValue = "pdf") String format,
            @RequestParam(value = "all", required = false, defaultValue = "false") boolean all) {

        try {
            //  Resolve clientCode safely (handles String, Map, request attribute, header, token)
            String clientCode = null;
            if (authentication != null) {
                Object details = authentication.getDetails();
                if (details instanceof String) {
                    clientCode = (String) details;
                } else if (details instanceof Map) {
                    Object cc = ((Map<?, ?>) details).get("clientCode");
                    if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                    if (cc != null) clientCode = String.valueOf(cc);
                }
            }

            if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
                clientCode = String.valueOf(request.getAttribute("clientCode"));
            }

            if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
                clientCode = request.getHeader("X-Client-Code");
            }

            if ((clientCode == null || clientCode.isBlank())) {
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    try {
                    clientCode = TenantContext.getClientCode();
                    } catch (Exception ignored) { *//* leave clientCode null *//* }
                }
            }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            // --- end clientCode resolution ---

            LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
            String locKey = (location == null || location.isBlank()) ? null : location.trim();
            int shiftH = (shiftHours == null || shiftHours <= 0) ? 12 : shiftHours;
            int dayStart = (dayShiftStartHour == null || dayShiftStartHour < 0 || dayShiftStartHour > 23) ? 6 : dayShiftStartHour;
            int nightStart = (nightShiftStartHour == null || nightShiftStartHour < 0 || nightShiftStartHour > 23) ? 20 : nightShiftStartHour;

            // Fetch all summaries for filters (service uses clientCode)
            List<RoomPunchSummary> allSummaries = summaryService.getRoomSummaryForEmployeeShiftAware(
                    null, reportDate, locKey, clientCode, shiftH, dayStart, nightStart);

            if (allSummaries == null || allSummaries.isEmpty()) {
                return ResponseEntity.noContent().build();
            }

            boolean returningFull = all || (size != null && size <= 0);

            List<RoomPunchSummary> pageSlice;
            int safePage = (page == null || page <= 0) ? 1 : page;
            int safeSize = (size == null || size <= 0) ? 10 : size;

            if (returningFull) {
                pageSlice = new ArrayList<>(allSummaries);
                safePage = 1;
                safeSize = allSummaries.size();
            } else {
                int total = allSummaries.size();
                int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / safeSize);
                if (safePage > totalPages) safePage = totalPages;
                int fromIndex = Math.max(0, (safePage - 1) * safeSize);
                int toIndex = Math.min(fromIndex + safeSize, total);
                if (fromIndex >= toIndex) {
                    return ResponseEntity.noContent().build();
                }
                pageSlice = new ArrayList<>(allSummaries.subList(fromIndex, toIndex));
            }

            String displayName = (locKey == null ? "ALL" : locKey.toUpperCase());

            String fmt = (format == null || format.isBlank()) ? "pdf" : format.trim().toLowerCase();

            if ("pdf".equals(fmt)) {
                byte[] pdf = pdfReportGenerator.generateRoomReportPdf(pageSlice, reportDate, displayName);
                if (pdf == null || pdf.length == 0) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }

                String rawFilename = returningFull
                        ? String.format("Room_Report_%s_%s_full.pdf", displayName, reportDate.format(FILE_DATE_FMT))
                        : String.format("Room_Report_%s_%s_p%d.pdf", displayName, reportDate.format(FILE_DATE_FMT), safePage);

                String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_PDF);
                headers.setContentLength(pdf.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
                headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

                return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
            } else {
                byte[] file = excelreport.generateExcelForRoomReport(pageSlice, reportDate, displayName);
                if (file == null || file.length == 0) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }

                String ext = "xlsx";
                String rawFilename = returningFull
                        ? String.format("Room_Report_%s_%s_full.%s", displayName, reportDate.format(FILE_DATE_FMT), ext)
                        : String.format("Room_Report_%s_%s_p%d.%s", displayName, reportDate.format(FILE_DATE_FMT), safePage, ext);

                String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                headers.setContentLength(file.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
                headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

                return new ResponseEntity<>(file, headers, HttpStatus.OK);
            }

        } catch (Exception ex) {
            logger.error("Error downloading room report", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }


    // GET /roomreport  (returns JSON list only)
    @GetMapping(path = "/roomreport", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> roomReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "page", required = false, defaultValue = "1") Integer page,
            @RequestParam(value = "size", required = false, defaultValue = "10") Integer size,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "employeeId", required = false) String employeeId,
            @RequestParam(value = "shiftHours", required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(value = "dayStart", required = false, defaultValue = "6") Integer dayShiftStartHour,
            @RequestParam(value = "nightStart", required = false, defaultValue = "20") Integer nightShiftStartHour) {

        // Resolve clientCode safely (handles String, Map, request attribute, header, token)
        String clientCode = null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String) {
                clientCode = (String) details;
            } else if (details instanceof Map) {
                Object cc = ((Map<?, ?>) details).get("clientCode");
                if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                if (cc != null) clientCode = String.valueOf(cc);
            }
        }

        // fallback: request attribute set by JwtAuthFilter
        if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
            clientCode = String.valueOf(request.getAttribute("clientCode"));
        }

        // fallback: header from frontend
        if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
            clientCode = request.getHeader("X-Client-Code");
        }

        // last resort: parse token via JwtUtil
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            String authHeader = request.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    clientCode = TenantContext.getClientCode();
                } catch (Exception ignored) { *//* leave clientCode null *//* }
            }
        }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
        String locKey = (location == null || location.isBlank()) ? null : location.trim();
        int shiftH = (shiftHours == null || shiftHours <= 0) ? 12 : shiftHours;
        int dayStart = (dayShiftStartHour == null || dayShiftStartHour < 0 || dayShiftStartHour > 23) ? 6 : dayShiftStartHour;
        int nightStart = (nightShiftStartHour == null || nightShiftStartHour < 0 || nightShiftStartHour > 23) ? 20 : nightShiftStartHour;

        // Prefer employeeId param if provided; fall back to name
        String effectiveNameFilter = (employeeId != null && !employeeId.isBlank()) ? employeeId : name;

        // before the cache layer implementation
        *//*List<RoomPunchSummary> allSummaries = summaryService.getRoomSummaryForEmployeeShiftAware(
                effectiveNameFilter, reportDate, locKey, clientCode, shiftH, dayStart, nightStart);
        if (allSummaries == null) allSummaries = Collections.emptyList();
*//*
       //after the cache layer implementation

        final String _c2 = clientCode;
        final LocalDate _d2 = reportDate;
        final String _l2 = locKey;
        List<RoomPunchSummary> allSummaries =
          cacheService.buildAndCacheRoomReport(_c2, _d2, _l2, () ->
                             summaryService.getRoomSummaryForEmployeeShiftAware(
                                 effectiveNameFilter, _d2, _l2, _c2, shiftH, dayStart, nightStart)
                        );


        final int MAX_PAGE_SIZE = 1000;
        boolean returnAll = (size != null && size == 0);
        int safeSize = (size == null || size < 0) ? 10 : Math.min(size, MAX_PAGE_SIZE);
        int safePage = (page == null || page <= 0) ? 1 : page;

        int total = allSummaries.size();
        int totalPages;
        if (returnAll) {
            totalPages = 1;
            safeSize = total;
            safePage = 1;
        } else {
            totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / safeSize);
            if (safePage > totalPages) safePage = totalPages;
        }

        List<RoomPunchSummary> pageRows;
        if (returnAll) {
            pageRows = new ArrayList<>(allSummaries);
        } else {
            int fromIndex = Math.min((safePage - 1) * safeSize, total);
            int toIndex = Math.min(fromIndex + safeSize, total);
            pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : allSummaries.subList(fromIndex, toIndex);
        }

        long sumTotalMinutes = 0L;
        long sumAllPunch = 0L;
        long sumActualPunch = 0L;
        for (RoomPunchSummary s : allSummaries) {
            sumTotalMinutes += Optional.ofNullable(s.getTotalMinutes()).orElse(0L);
            sumAllPunch += Optional.ofNullable(s.getAllPunch()).map(Number::longValue).orElse(0L);
            sumActualPunch += Optional.ofNullable(s.getActualPunch()).map(Number::longValue).orElse(0L);
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("per_page", safeSize);
        meta.put("total_pages", totalPages);
        meta.put("totalMinutes", sumTotalMinutes);
        meta.put("sumAllPunch", sumAllPunch);
        meta.put("sumActualPunch", sumActualPunch);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", locKey == null ? "All" : locKey,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }

    *//**
     * GET /reports/stafffood/pdf  -> stream PDF attachment
     *//*
    @GetMapping(path = "/stafffood/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @InternalOnly
    public void staffFoodReportPdf(
            Authentication authentication,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            HttpServletResponse response) {

        String clientCode = (String) authentication.getDetails();
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            try {
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"Missing client code in token\"}");
            } catch (Exception ignored) {
            }
            return;
        }

        LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
        String locKey = (location == null || location.isBlank()) ? null : location.trim();

        try {
            List<StaffFoodRow> rows = summaryService.getStaffFoodReport(reportDate, locKey, clientCode);
            byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(rows, reportDate, locKey);
            String filename = "stafffoodreport_" + reportDate.toString() + ".pdf";

            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setContentLength(pdf.length);
            response.getOutputStream().write(pdf);
            response.getOutputStream().flush();
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            try {
                response.setContentType(MediaType.TEXT_PLAIN_VALUE);
                response.getWriter().write("Failed to generate PDF: " + e.getMessage());
            } catch (Exception ignored) {
            }
        }

    }

    *//**
     * GET /reports/stafffood  -> JSON list (trimmed columns)
     *//*

    @GetMapping(path = "/stafffood", produces = MediaType.APPLICATION_JSON_VALUE)
    @InternalOnly
    public ResponseEntity<?> staffFoodReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "page", required = false, defaultValue = "1") Integer page,
            @RequestParam(value = "size", required = false, defaultValue = "10") Integer size) {

        String clientCode = resolveClientCode(request, authentication);
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Missing client code in token"));
        }

        LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
        String locKey = (location == null || location.isBlank()) ? null : location.trim();



 // this the without cache layer implementation
        //List<StaffFoodRow> all = summaryService.getStaffFoodReport(reportDate, locKey, clientCode);

        // cache layer implementation
        List<StaffFoodRow> all = cacheService.getStaffFoodData(clientCode, reportDate, locKey);
        if (all == null) all = Collections.emptyList();

        final int MAX_PAGE_SIZE = 1000;
        boolean returnAll = (size != null && size == 0);
        int safeSize = (size == null || size < 0) ? 10 : Math.min(size, MAX_PAGE_SIZE);
        int safePage = (page == null || page <= 0) ? 1 : page;

        int total = all.size();
        int totalPages;
        if (returnAll) {
            totalPages = 1;
            safeSize = total;
            safePage = 1;
        } else {
            totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / safeSize);
            if (safePage > totalPages) safePage = totalPages;
        }

        List<StaffFoodRow> pageRows;
        if (returnAll) {
            pageRows = new ArrayList<>(all);
        } else {
            int fromIndex = Math.min((safePage - 1) * safeSize, total);
            int toIndex = Math.min(fromIndex + safeSize, total);
            pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : all.subList(fromIndex, toIndex);
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("per_page", safeSize);
        meta.put("total_pages", totalPages);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", locKey == null ? "All" : locKey,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }



    @GetMapping("/stafffood/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadStaffFoodReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "format", required = false, defaultValue = "pdf") String format) {

        try {
            // --- Resolve clientCode safely (handles String, Map, request attribute, header, token) ---
            String clientCode = null;
            if (authentication != null) {
                Object details = authentication.getDetails();
                if (details instanceof String) {
                    clientCode = (String) details;
                } else if (details instanceof Map) {
                    Object cc = ((Map<?, ?>) details).get("clientCode");
                    if (cc == null) cc = ((Map<?, ?>) details).get("client_code");
                    if (cc != null) clientCode = String.valueOf(cc);
                }
            }

            if ((clientCode == null || clientCode.isBlank()) && request.getAttribute("clientCode") != null) {
                clientCode = String.valueOf(request.getAttribute("clientCode"));
            }

            if ((clientCode == null || clientCode.isBlank()) && request.getHeader("X-Client-Code") != null) {
                clientCode = request.getHeader("X-Client-Code");
            }

            if ((clientCode == null || clientCode.isBlank())) {
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    try {
                    clientCode = TenantContext.getClientCode();
                    } catch (Exception ignored) { *//* leave clientCode null *//* }
                }
            }

        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            // Report date default: yesterday in IST
            LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
            String locKey = (location == null || location.isBlank()) ? null : location.trim();
            String displayName = (locKey == null ? "ALL" : locKey.toUpperCase());

            // Fetch the full dataset for the requested date/location (no pagination)
            List<StaffFoodRow> rows = summaryService.getStaffFoodReport(reportDate, locKey, clientCode);
            if (rows == null || rows.isEmpty()) {
                return ResponseEntity.noContent().build();
            }

            // Normalize format and default to PDF
            String fmt = (format == null || format.isBlank()) ? "pdf" : format.trim().toLowerCase();

            if ("pdf".equals(fmt)) {
                byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(rows, reportDate, displayName);
                if (pdf == null || pdf.length == 0) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }

                String rawFilename = String.format("Staff_Food_Report_%s_%s.pdf", displayName, reportDate.format(FILE_DATE_FMT));
                String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_PDF);
                headers.setContentLength(pdf.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
                headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

                return new ResponseEntity<>(pdf, headers, HttpStatus.OK);

            } else if ("xlsx".equals(fmt) || "xls".equals(fmt)) {
                byte[] xlsx = excelreport.generateStaffFoodReportXlsx(rows, reportDate, displayName);
                if (xlsx == null || xlsx.length == 0) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }

                String ext = "xlsx";
                String rawFilename = String.format("Staff_Food_Report_%s_%s.%s", displayName, reportDate.format(FILE_DATE_FMT), ext);
                String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                headers.setContentLength(xlsx.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
                headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

                return new ResponseEntity<>(xlsx, headers, HttpStatus.OK);

            } else if ("csv".equals(fmt)) {
                byte[] csv = csvreport.generateStaffFoodReportCsv(rows, reportDate, displayName);
                if (csv == null || csv.length == 0) {
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                }

                String rawFilename = String.format("Staff_Food_Report_%s_%s.csv", displayName, reportDate.format(FILE_DATE_FMT));
                String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
                headers.setContentLength(csv.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
                headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

                return new ResponseEntity<>(csv, headers, HttpStatus.OK);

            } else {
                // Unsupported format
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(("Unsupported format: " + format).getBytes(StandardCharsets.UTF_8));
            }

        } catch (Exception ex) {
            logger.error("Error downloading staff food report", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }


*/


    // client report

    @GetMapping(path = "/clientfood/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public void clientFoodReportPdf(
            Authentication authentication,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "designation", required = false) String designation,
            @RequestParam(value = "placeType", required = false) String placeType,
            HttpServletResponse response) {

        String clientCode = (String) authentication.getDetails();
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            try { response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"Missing client code in token\"}"); }
            catch (Exception ignored) {}
            return;
        }

        LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
        String locKey = (location == null || location.isBlank()) ? null : location.trim();

        try {
            List<StaffFoodRow> rows = summaryService.getClientFoodReport(reportDate, locKey, clientCode, designation, placeType);
            byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(rows, reportDate, locKey);
            String filename = "clientfoodreport_" + reportDate.toString() + ".pdf";

            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setContentLength(pdf.length);
            response.getOutputStream().write(pdf);
            response.getOutputStream().flush();
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            try {
                response.setContentType(MediaType.TEXT_PLAIN_VALUE);
                response.getWriter().write("Failed to generate PDF: " + e.getMessage());
            } catch (Exception ignored) {}
        }
    }

    @GetMapping(path = "/clientfood", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> clientFoodReport(
            Authentication authentication,
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "designation", required = false) String designation,
            @RequestParam(value = "placeType", required = false) String placeType,
            @RequestParam(value = "page", required = false, defaultValue = "1") Integer page,
            @RequestParam(value = "size", required = false, defaultValue = "10") Integer size) {

        String clientCode = (String) authentication.getDetails();
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(401).body(Map.of("error", "Missing client code in token"));
        }

        LocalDate reportDate = (date == null) ? LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1) : date;
        String locKey = (location == null || location.isBlank()) ? null : location.trim();

        List<StaffFoodRow> all = summaryService.getClientFoodReport(reportDate, locKey, clientCode, designation, placeType);
        if (all == null) all = Collections.emptyList();

        final int MAX_PAGE_SIZE = 1000;
        boolean returnAll = (size != null && size == 0);
        int safeSize = (size == null || size < 0) ? 10 : Math.min(size, MAX_PAGE_SIZE);
        int safePage = (page == null || page <= 0) ? 1 : page;

        int total = all.size();
        int totalPages;
        if (returnAll) {
            totalPages = 1;
            safeSize = total;
            safePage = 1;
        } else {
            totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / safeSize);
            if (safePage > totalPages) safePage = totalPages;
        }

        List<StaffFoodRow> pageRows;
        if (returnAll) {
            pageRows = new ArrayList<>(all);
        } else {
            int fromIndex = Math.min((safePage - 1) * safeSize, total);
            int toIndex = Math.min(fromIndex + safeSize, total);
            pageRows = (fromIndex >= toIndex) ? Collections.emptyList() : all.subList(fromIndex, toIndex);
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("per_page", safeSize);
        meta.put("total_pages", totalPages);

        Map<String, Object> result = Map.of(
                "data", pageRows,
                "meta", meta,
                "location", locKey == null ? "All" : locKey,
                "date", reportDate.toString()
        );

        return ResponseEntity.ok(result);
    }


    // api to remove the dp record without query to hit the url remove the  records

    @DeleteMapping("/rfid-records")
    public ResponseEntity<?> deleteRecords(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) LocalDate date,
            Authentication authentication) {

        int deletedCount = mainService.deleteRecords(fromDate, toDate, date, authentication);

        return ResponseEntity.ok(
                Map.of(
                        "status", "success",
                        "message", "Records deleted successfully",
                        "deletedCount", deletedCount
                )
        );
    }


    // please find the which month datas there


    @GetMapping("/rfid-records/months")
    public ResponseEntity<?> getMonths() {

        return ResponseEntity.ok(mainService.getAvailableMonths());
    }




    //======================= update report back end update code for below======================================



    // ═══════════════════════════════════════════════════════════════════════════
// 1.  GET /api/summary
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/summary")
    @InternalOnly
    public ResponseEntity<?> getSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1")  int page,
            @RequestParam(required = false, defaultValue = "15") int size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String employeeId) {

        logger.info("/summary date={} fromDate={} toDate={} location={} page={} size={} name={} employeeId={}",
                date, fromDate, toDate, location, page, size, name, employeeId);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom   = range[0].toLocalDate();
        LocalDate reportTo     = range[1].toLocalDate().minusDays(1);

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        String locParam            = resolveLocParam(location);
        boolean searchAllLocations = "all".equalsIgnoreCase(locParam);
        String locForQuery         = searchAllLocations ? null : locParam;

        // ── Read from rollup table — fast, no live computation ──
        List<RollupAggregateRow> aggregated = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<RollupAggregateRow> clientRows = employeeId != null && !employeeId.isBlank()
                    ? reportDailySummaryRepository.aggregateRangeForEmployee(
                            clientCode, locForQuery, employeeId.trim(), reportFrom, reportTo)
                    : reportDailySummaryRepository.aggregateRange(
                            clientCode, locForQuery, reportFrom, reportTo);
            if (clientRows == null || clientRows.isEmpty()) {
                List<String> locationsToEnsure = searchAllLocations
                        ? summaryService.getLocationsForClient(clientCode) : List.of(locForQuery);
                if (locationsToEnsure != null && reportRollupService.ensureRollupAvailable(
                        clientCode, locationsToEnsure, reportFrom, reportTo) > 0) {
                    clientRows = employeeId != null && !employeeId.isBlank()
                            ? reportDailySummaryRepository.aggregateRangeForEmployee(
                                    clientCode, locForQuery, employeeId.trim(), reportFrom, reportTo)
                            : reportDailySummaryRepository.aggregateRange(
                                    clientCode, locForQuery, reportFrom, reportTo);
                }
            }
            if (clientRows != null) aggregated.addAll(clientRows);
        }

        // ── Fallback: rollup not built yet — build missing location × date combinations ──
        // Rollups are queried once per explicit real client code. No null/MASTER broad query is permitted.

        // ── Optional name-prefix filter (in-memory) ──
        if ((employeeId == null || employeeId.isBlank()) && name != null && !name.isBlank()) {
            final String prefixLower = name.toLowerCase(Locale.ROOT);
            aggregated = aggregated.stream()
                    .filter(r -> r.getEmployeeName() != null &&
                            r.getEmployeeName().toLowerCase(Locale.ROOT).startsWith(prefixLower))
                    .collect(Collectors.toList());
        }

        // ── Map to EmployeeFloorSummary shape frontend expects ──
        List<EmployeeFloorSummary> combinedSummaries = aggregated.stream().map(r -> {
            Map<String, Long> towers = new LinkedHashMap<>();
            towers.put("A", r.getTowerA());
            towers.put("B", r.getTowerB());
            towers.put("C", r.getTowerC());
            towers.put("D", r.getTowerD());
            towers.put("E", r.getTowerE());
            EmployeeFloorSummary s = new EmployeeFloorSummary(
                    0, r.getEmployeeId(), r.getEmployeeName(), r.getDesignation(),
                    towers, r.getTotalPunch(), r.getMissingPunch(), r.getExpectedPunch(), r.getRawCount());
            s.setClient_code(r.getClientCode());
            s.setLocation(searchAllLocations ? "All" : locParam);
            return s;
        }).collect(Collectors.toList());

        combinedSummaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        int sNo = 1;
        for (EmployeeFloorSummary s : combinedSummaries) s.setsNo(sNo++);

        int total      = combinedSummaries.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex  = Math.min((page - 1) * size, total);
        int toIndex    = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex)
                ? Collections.emptyList()
                : combinedSummaries.subList(fromIndex, toIndex);

        return ResponseEntity.ok(Map.of(
                "data",     pageRows,
                "meta",     Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages),
                "location", searchAllLocations ? "All" : locParam,
                "date",     reportFrom.toString(),
                "fromDate", reportFrom.toString(),
                "toDate",   reportTo.toString()
        ));
    }

    // ═══════════════════════════════════════════════════════════════════════════
// 2.  POST /api/summary/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/summary/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadSummaryReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate format early - return 400 for unsupported formats
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        List<EmployeeFloorSummary> combined = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode) : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                List<Object[]> headerRows = repository.getEmployeeHeaderData(start, end, loc, clientCode);
                if (headerRows == null || headerRows.isEmpty()) continue;
                List<EmployeeFloorSummary> summaries =
                        summaryService.buildSummaries(headerRows, start, end, loc, clientCode, "All");
                if (name != null && !name.isBlank()) {
                    final String pfx = name.toLowerCase(Locale.ROOT);
                    summaries = summaries.stream()
                            .filter(s -> s.getEmployeeName() != null &&
                                    s.getEmployeeName().toLowerCase(Locale.ROOT).startsWith(pfx))
                            .collect(Collectors.toList());
                }
                combined.addAll(summaries);
            }
        }

        if (combined.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);

        String displayLoc = searchAll ? "All" : locParam;
        byte[] fileBytes;
        String filename;
        MediaType mediaType;

        switch (fmt) {
            case "excel":
            case "xlsx":
                fileBytes = excelreport.generateTowerSummaryExcel(combined, reportDate, displayLoc);
                filename  = "Summary_Report_" + displayLoc + "_" + reportDate.format(DateTimeFormatter.ISO_DATE) + ".xlsx";
                mediaType = MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                break;
            case "csv":
                fileBytes = csvreport.generateTowerSummaryCsv(combined, reportDate, displayLoc);
                filename  = "Summary_Report_" + displayLoc + "_" + reportDate.format(DateTimeFormatter.ISO_DATE) + ".csv";
                mediaType = MediaType.TEXT_PLAIN;
                break;
            case "pdf":
                fileBytes = pdfReportGenerator.generateTowerSummaryPdf(combined, reportDate, displayLoc);
                filename  = "Summary_Report_" + displayLoc + "_" + reportDate.format(DateTimeFormatter.ISO_DATE) + ".pdf";
                mediaType = MediaType.APPLICATION_PDF;
                break;
            default:
                // Should never reach here due to validation above
                throw new IllegalStateException("Unexpected format: " + fmt);
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename)
                .contentType(mediaType)
                .body(fileBytes);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 3.  GET /api/nonpunching-summary
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/nonpunching-summary")
    @InternalOnly
    public ResponseEntity<?> getNonPunchingSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1")  int page,
            @RequestParam(required = false, defaultValue = "15") int size) {

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom = range[0].toLocalDate();
        LocalDate reportTo   = range[1].toLocalDate().minusDays(1);

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        // Use only the authenticated effective tenant scope. Never infer a tenant from a location.
        Map<String, EmployeeFloorSummary> uniqueByEmp = new LinkedHashMap<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode)
                    : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                if ("All".equalsIgnoreCase(loc)) continue;
                for (LocalDate d = reportFrom; !d.isAfter(reportTo); d = d.plusDays(1)) {
                    List<ReportNonPunchDailySummary> rows =
                            reportNonPunchDailySummaryRepository.findInScopeByLocationAndReportDate(clientCode, loc, d);
                    if ((rows == null || rows.isEmpty())
                            && !nonPunchingRollupService.rowsExist(clientCode, loc, d)) {
                        nonPunchingRollupService.buildDailyRollup(clientCode, loc, d);
                        rows = reportNonPunchDailySummaryRepository.findInScopeByLocationAndReportDate(clientCode, loc, d);
                    }
                    if (rows == null) continue;
                    for (ReportNonPunchDailySummary r : rows) {
                        uniqueByEmp.putIfAbsent(clientCode + "\u0000" + r.getEmployeeId(), toEmptySummary(r));
                    }
                }
            }
        }

        List<EmployeeFloorSummary> combined = new ArrayList<>(uniqueByEmp.values());

        int total      = combined.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex  = Math.min((page - 1) * size, total);
        int toIndex    = Math.min(fromIndex + size, total);
        List<EmployeeFloorSummary> pageRows = (fromIndex >= toIndex)
                ? Collections.emptyList() : combined.subList(fromIndex, toIndex);

        return ResponseEntity.ok(Map.of(
                "data",     pageRows,
                "meta",     Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages),
                "location", searchAll ? "All" : locParam,
                "date",     reportFrom.toString(),
                "fromDate", reportFrom.toString(),
                "toDate",   reportTo.toString()
        ));
    }

    /** Maps a ReportNonPunchDailySummary rollup row to the EmployeeFloorSummary shape (all-zero towers/punches). */
    private EmployeeFloorSummary toEmptySummary(ReportNonPunchDailySummary r) {
        Map<String, Long> zeroTowers = new LinkedHashMap<>();
        zeroTowers.put("A", 0L); zeroTowers.put("B", 0L); zeroTowers.put("C", 0L);
        zeroTowers.put("D", 0L); zeroTowers.put("E", 0L);
        EmployeeFloorSummary summary = new EmployeeFloorSummary(
                0, r.getEmployeeId(), r.getEmployeeName(), r.getDesignation(),
                zeroTowers, 0L, 0L, 0L, 0L);
        summary.setClient_code(r.getClientCode());
        return summary;
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 4.  POST /api/nonpunching/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/nonpunching/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadNonPunchingReport(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        List<EmployeeFloorSummary> combined = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode) : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                List<Object[]> rows = nameMappingRepository
                        .getNonPunchingEmployees(start, end, loc, clientCode);
                List<EmployeeFloorSummary> summaries =
                        summaryService.buildNonPunchingSummaries(rows, start, end, loc, clientCode);
                if (summaries != null) combined.addAll(summaries);
            }
        }

        if (combined.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);

        String displayLoc = searchAll ? "All" : locParam;
        byte[] fileBytes  = reportDispatcher.generateFile(combined, format, reportDate, displayLoc, "nonpunching");
        return buildResponse(fileBytes,
                "NonPunching_Report_" + displayLoc + "_" + reportDate, format);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 5.  GET /api/offline/summary
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/offline/summary")
    public ResponseEntity<?> getOfflineReportSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1")  int page,
            @RequestParam(required = false, defaultValue = "15") int size,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) {

        logger.info("/offline/summary location={} page={} size={} date={} fromDate={} toDate={}",
                location, page, size, date, fromDate, toDate);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        final int MAX_PAGE_SIZE = 500;
        if (size > MAX_PAGE_SIZE) size = MAX_PAGE_SIZE;

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        List<com.tamsen.rfidreport.dto.OfflineDevice> allDevices = new ArrayList<>();
        int totalRooms = 0, reportedRooms = 0;

        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode) : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                List<Object[]> rawRows = offlineRepo.getOfflineRoomsByRange(
                        loc, clientCode, Timestamp.valueOf(start), Timestamp.valueOf(end));
                if (rawRows == null) continue;
                for (Object[] r : rawRows) {
                    if (r == null) continue;
                    String room  = r.length > 0 && r[0] != null ? r[0].toString() : "";
                    String floor = r.length > 1 && r[1] != null ? r[1].toString() : "";
                    String rLoc  = r.length > 2 && r[2] != null ? r[2].toString() : loc;
                    allDevices.add(new com.tamsen.rfidreport.dto.OfflineDevice(0, room, rLoc, floor));
                }
                totalRooms    += offlineRepo.countTotalRooms(loc, clientCode);
                reportedRooms += offlineRepo.countReportedRoomsByRange(loc, clientCode,
                        Timestamp.valueOf(start), Timestamp.valueOf(end));
            }
        }

        int offlineCount = allDevices.size();
        int total        = allDevices.size();
        int totalPages   = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex    = Math.min((page - 1) * size, total);
        int toIndex      = Math.min(fromIndex + size, total);
        List<com.tamsen.rfidreport.dto.OfflineDevice> pageRows =
                (fromIndex >= toIndex) ? Collections.emptyList() : allDevices.subList(fromIndex, toIndex);

        int startSno = (page - 1) * size;
        for (int i = 0; i < pageRows.size(); i++) pageRows.get(i).setSNo(startSno + i + 1);

        return ResponseEntity.ok(Map.of(
                "data",     pageRows,
                "meta",     Map.of("total", total, "page", page, "per_page", size, "total_pages", totalPages),
                "location", searchAll ? "All" : locParam,
                "date",     reportDate.toString(),
                "fromDate", start.toLocalDate().toString(),
                "toDate",   end.toLocalDate().minusDays(1).toString(),
                "summary",  Map.of(
                        "totalRooms",    totalRooms,
                        "reportedRooms", reportedRooms,
                        "offlineCount",  offlineCount)
        ));
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 6.  POST /api/offline/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/offline/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadOfflineReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        List<OfflineDevice> allDevices = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode) : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                List<Object[]> rows = offlineRepo.getOfflineRoomsByRange(
                        loc, clientCode, Timestamp.valueOf(start), Timestamp.valueOf(end.minusSeconds(1)));
                if (rows == null) continue;
                for (Object[] r : rows) {
                    allDevices.add(new OfflineDevice(0,
                            r.length > 0 && r[0] != null ? r[0].toString() : "",
                            r.length > 2 && r[2] != null ? r[2].toString() : loc,
                            r.length > 1 && r[1] != null ? r[1].toString() : ""));
                }
            }
        }

        if (allDevices.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);

        // re-number
        for (int i = 0; i < allDevices.size(); i++) allDevices.get(i).setSNo(i + 1);

        String displayLoc = searchAll ? "All" : locParam;
        byte[] fileBytes  = reportDispatcher.generateFile(allDevices, format, reportDate, displayLoc, "offline");
        return buildResponse(fileBytes,
                "Offline_Report_" + displayLoc + "_" + reportDate, format);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 7.  GET /api/tower-report
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/tower-report")
    @InternalOnly
    public ResponseEntity<?> getTowerReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "All") String tower,
            @RequestParam(required = false) String name) {

        logger.info("/tower-report date={} fromDate={} toDate={} location={} tower={} name={}",
                date, fromDate, toDate, location, tower, name);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom = range[0].toLocalDate();
        LocalDate reportTo   = range[1].toLocalDate().minusDays(1);

        String locParam   = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        String locForQuery = searchAll ? null : locParam;

        final String twr = (tower == null || tower.isBlank()) ? "All" : tower.trim().toUpperCase(Locale.ROOT);

        List<RollupAggregateRow> aggregated = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<RollupAggregateRow> clientRows = reportDailySummaryRepository.aggregateRange(
                    clientCode, locForQuery, reportFrom, reportTo);
            if (clientRows == null || clientRows.isEmpty()) {
                List<String> locationsToEnsure = searchAll
                        ? summaryService.getLocationsForClient(clientCode) : List.of(locForQuery);
                if (locationsToEnsure != null && reportRollupService.ensureRollupAvailable(
                        clientCode, locationsToEnsure, reportFrom, reportTo) > 0) {
                    clientRows = reportDailySummaryRepository.aggregateRange(
                            clientCode, locForQuery, reportFrom, reportTo);
                }
            }
            if (clientRows != null) aggregated.addAll(clientRows);
        }

        if (name != null && !name.isBlank()) {
            final String prefixLower = name.toLowerCase(Locale.ROOT);
            aggregated = aggregated.stream()
                    .filter(r -> r.getEmployeeName() != null &&
                            r.getEmployeeName().toLowerCase(Locale.ROOT).startsWith(prefixLower))
                    .collect(Collectors.toList());
        }

        List<EmployeeFloorSummary> summaries = aggregated.stream().map(r -> {
            Map<String, Long> towers = new LinkedHashMap<>();
            towers.put("A", r.getTowerA());
            towers.put("B", r.getTowerB());
            towers.put("C", r.getTowerC());
            towers.put("D", r.getTowerD());
            towers.put("E", r.getTowerE());

            long towerTotal = "All".equalsIgnoreCase(twr) ? r.getTotalPunch() : towers.getOrDefault(twr, 0L);
            long towerExpected = "All".equalsIgnoreCase(twr) ? r.getExpectedPunch() : 1L;

            EmployeeFloorSummary s = new EmployeeFloorSummary(
                    0, r.getEmployeeId(), r.getEmployeeName(), r.getDesignation(),
                    towers, towerTotal, 0L, towerExpected, r.getRawCount());
            s.setClient_code(r.getClientCode());
            s.setLocation(searchAll ? "All" : locParam);
            return s;
        }).collect(Collectors.toList());

        summaries.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> (s.getExpectedPunch() - s.getTotal()))
                .reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal)
                .thenComparing(EmployeeFloorSummary::getEmployeeId, Comparator.nullsLast(String::compareTo)));

        int sNo = 1;
        for (EmployeeFloorSummary s : summaries) s.setsNo(sNo++);

        return ResponseEntity.ok(Map.of(
                "data",     summaries,
                "location", searchAll ? "All" : locParam,
                "tower",    twr,
                "date",     reportFrom.toString(),
                "fromDate", reportFrom.toString(),
                "toDate",   reportTo.toString()
        ));
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 8.  POST /api/tower/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/tower/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadTowerReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String tower,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        tower = normalizeTower(tower);

        List<EmployeeFloorSummary> combined = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<String> locationsToQuery = searchAll
                    ? summaryService.getLocationsForClient(clientCode) : List.of(locParam);
            if (locationsToQuery == null) continue;
            for (String loc : locationsToQuery) {
                List<Object[]> rows = repository.getTowerWiseData(start, end, loc, tower, null, clientCode);
                List<EmployeeFloorSummary> summaries =
                        summaryService.buildSummaries(rows, start, end, loc, clientCode, tower);
                if (summaries != null) combined.addAll(summaries);
            }
        }

        if (combined.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);

        String displayLoc = searchAll ? "All" : locParam;
        byte[] fileBytes  = reportDispatcher.generateFile(combined, format, reportDate, displayLoc, "tower");
        return buildResponse(fileBytes,
                "Tower_Report_" + displayLoc + "_" + tower + "_" + reportDate, format);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 9.  GET /api/timing-report
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/timing-report")
    @InternalOnly
    public ResponseEntity<?> getTimingReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "All") String tower,
            @RequestParam String employeeNo,
            @RequestParam(defaultValue = "15") int intervalMinutes) {

        logger.info("/timing-report date={} fromDate={} toDate={} location={} tower={} employeeNo={} interval={}",
                date, fromDate, toDate, location, tower, employeeNo, intervalMinutes);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        tower = (tower == null || tower.isBlank()) ? "All" : tower.trim();
        Duration interval = Duration.ofMinutes(Math.max(1, intervalMinutes));

        List<Map<String, Object>> timingData = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<Object[]> clientRows = repository.getTimingReportRaw(
                    employeeNo, start, end, locParam, tower, clientCode);
            List<Map<String, Object>> clientTiming = summaryService.buildTimingReport(
                    clientRows, interval, start, employeeNo, locParam, tower);
            if (clientTiming != null) {
                clientTiming.forEach(row -> row.put("clientCode", clientCode));
                timingData.addAll(clientTiming);
            }
        }

        return ResponseEntity.ok(Map.of(
                "data",            timingData,
                "location",        locParam,
                "tower",           tower,
                "employeeNo",      employeeNo,
                "date",            reportDate.toString(),
                "fromDate",        start.toLocalDate().toString(),
                "toDate",          end.toLocalDate().minusDays(1).toString(),
                "intervalMinutes", interval.toMinutes()
        ));
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 10. POST /api/timing/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/timing/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadTimingReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam String employeeNo,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String tower,
            @RequestParam(defaultValue = "15") int intervalMinutes,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate required employeeNo and format
        if (employeeNo == null || employeeNo.trim().isEmpty()) {
            throw new IllegalArgumentException("employeeNo is required for timing report");
        }
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        String tw       = normalizeTower(tower);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        log.info("timing/download date={} start={} end={} location={} tower={} employeeNo={} format={}",
                reportDate, start, end, locParam, tw, employeeNo, format);

        List<Map<String, Object>> timingMaps = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<Object[]> clientRows = repository.getTimingReportRaw(
                    employeeNo, start, end, locParam, tw, clientCode);
            List<Map<String, Object>> clientTiming = summaryService.buildTimingReport(
                    clientRows, Duration.ofMinutes(intervalMinutes), start, employeeNo, locParam, tw);
            if (clientTiming != null) {
                clientTiming.forEach(row -> row.put("clientCode", clientCode));
                timingMaps.addAll(clientTiming);
            }
        }

        byte[] fileBytes;
        if ("pdf".equals(fmt)) {
            List<TimingDTO> timingDtos = toTimingDTOs(timingMaps);
            fileBytes = reportDispatcher.generateFile(timingDtos, fmt, reportDate, locParam, "timing");
        } else {
            fileBytes = reportDispatcher.generateFile(timingMaps, fmt, reportDate, locParam, "timing");
        }

        return buildResponse(fileBytes,
                "Timing_Report_" + employeeNo + "_" + reportDate, fmt);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 11. GET /api/roomreport  (JSON — used by RoomReportPage)
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping(path = "/roomreport", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> roomReportJson(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1")  Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(required = false, defaultValue = "6")  Integer dayShiftStartHour,
            @RequestParam(required = false, defaultValue = "20") Integer nightShiftStartHour) {

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom = range[0].toLocalDate();
        LocalDate reportTo   = range[1].toLocalDate().minusDays(1);

        String locParam = resolveLocParam(location);
        String locForService = "all".equalsIgnoreCase(locParam) ? null : locParam;

        String empFilter = (employeeId != null && !employeeId.isBlank()) ? employeeId.trim()
                : (name != null && !name.isBlank()) ? name.trim() : null;

        final int MAX_PAGE_SIZE = 100;
        boolean returnAll = size != null && size == 0;
        int safeSize = (size == null || size < 0) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        int safePage = returnAll ? 1 : (page == null || page <= 0) ? 1 : page;
        Pageable pageable = returnAll ? Pageable.unpaged() : PageRequest.of(safePage - 1, safeSize);

        List<RoomRollupAggregateRow> aggregated = reportScope.clientCodes().isEmpty()
                ? Collections.emptyList()
                : reportRoomDailySummaryRepository.aggregateRangePage(
                        reportScope.clientCodes(), locForService, empFilter, reportFrom, reportTo,
                        pageable);

        if (aggregated.isEmpty() && locForService != null && reportScope.clientCodes().size() == 1) {
            String clientCode = reportScope.clientCodes().get(0);
            boolean missing = !roomReportRollupService.rowsExist(clientCode, locForService, reportFrom);
            if (missing) {
                logger.warn("Room rollup missing for client={} loc={} date={} — building on-demand", clientCode, locForService, reportFrom);
                roomReportRollupService.buildDailyRollup(clientCode, locForService, reportFrom);
                aggregated = reportRoomDailySummaryRepository.aggregateRangePage(
                        reportScope.clientCodes(), locForService, empFilter, reportFrom, reportTo,
                        pageable);
                if (aggregated == null) aggregated = Collections.emptyList();
            }
        }

        long totalRecords = reportScope.clientCodes().isEmpty() ? 0L
                : reportRoomDailySummaryRepository.countAggregateRange(
                        reportScope.clientCodes(), locForService, empFilter, reportFrom, reportTo);
        int responsePageSize = returnAll ? (int) Math.min(totalRecords, Integer.MAX_VALUE) : safeSize;
        int totalPages = totalRecords == 0 ? 0 : returnAll ? 1 : (int) Math.ceil((double) totalRecords / safeSize);
        if (!returnAll && totalPages > 0 && safePage > totalPages) {
            safePage = totalPages;
            aggregated = reportRoomDailySummaryRepository.aggregateRangePage(
                    reportScope.clientCodes(), locForService, empFilter, reportFrom, reportTo,
                    PageRequest.of(safePage - 1, safeSize));
        }

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<RoomPunchSummary> allSummaries = new ArrayList<>();
        for (RoomRollupAggregateRow r : aggregated) {
            RoomPunchSummary s = new RoomPunchSummary();
            s.setEmployeeNo(r.getEmployeeId());
            s.setName(r.getEmployeeName());
            s.setDesignation(r.getDesignation());
            s.setRoomNo(r.getRoomNo());
            s.setFirstPunchDevice(r.getFirstPunch());
            s.setLastPunchDevice(r.getLastPunch());
         //   s.setAllPunch(r.getAllPunch());
            s.setActualPunch(r.getActualPunch());
            s.setTotalMinutes(r.getTotalMinutes());
            s.setExpectedPunch(r.getExpectedPunch());
            s.setIntervalMinutes(r.getIntervalMinutes());
            s.setLocation(locForService == null ? "All" : locForService);
            s.setDate(reportFrom.format(dtf));
            s.setClientCode(r.getClientCode());
            allSummaries.add(s);
        }

        int idx = returnAll ? 1 : (safePage - 1) * safeSize + 1;
        for (RoomPunchSummary rr : allSummaries) rr.setsNo(idx++);

        List<RoomPunchSummary> pageRows = allSummaries;

        long sumMinutes     = allSummaries.stream().mapToLong(RoomPunchSummary::getTotalMinutes).sum();
       // long sumAllPunch    = allSummaries.stream().mapToLong(RoomPunchSummary::getAllPunch).sum();
        long sumActualPunch = allSummaries.stream().mapToLong(RoomPunchSummary::getActualPunch).sum();

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("total",          totalRecords);
        meta.put("page",           safePage);
        meta.put("per_page",       responsePageSize);
        meta.put("total_pages",    totalPages);
        meta.put("currentPage",    safePage);
        meta.put("pageSize",       responsePageSize);
        meta.put("totalElements",  totalRecords);
        meta.put("totalRecords",   totalRecords);
        meta.put("totalPages",     totalPages);
        meta.put("totalMinutes",   sumMinutes);
       // meta.put("sumAllPunch",    sumAllPunch);
        meta.put("sumActualPunch", sumActualPunch);

        return ResponseEntity.ok(Map.of(
                "data",     pageRows,
                "meta",     meta,
                "location", locParam,
                "date",     reportFrom.toString(),
                "fromDate", reportFrom.toString(),
                "toDate",   reportTo.toString()
        ));
    }

    // ═══════════════════════════════════════════════════════════════════════════
// 12. GET /api/roomreport/download
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/roomreport/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadRoomReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(required = false, defaultValue = "6")  Integer dayShiftStartHour,
            @RequestParam(required = false, defaultValue = "20") Integer nightShiftStartHour,
            @RequestParam(required = false, defaultValue = "1")  Integer page,
            @RequestParam(required = false, defaultValue = "10") Integer size,
@RequestParam(required = false, defaultValue = "pdf") String format,
            @RequestParam(required = false, defaultValue = "false") boolean all) {

        // BUG-4: validate format early (before try) so GlobalExceptionHandler returns 400
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        try {
            RfidReportScope.Resolved reportScope = resolveRfidReportScope();

            LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
            LocalDate reportDate  = range[0].toLocalDate();

            String locParam     = resolveLocParam(location);
            String locForService = "all".equalsIgnoreCase(locParam) ? null : locParam;

            int shiftH     = (shiftHours == null || shiftHours <= 0) ? 12 : shiftHours;
            int dayStart   = (dayShiftStartHour  == null) ? 6  : dayShiftStartHour;
            int nightStart = (nightShiftStartHour == null) ? 20 : nightShiftStartHour;

            List<RoomPunchSummary> allSummaries = new ArrayList<>();
            for (String clientCode : reportScope.clientCodes()) {
                List<RoomPunchSummary> clientRows = summaryService.getRoomSummaryForEmployeeShiftAware(
                        null, reportDate, locForService, clientCode, shiftH, dayStart, nightStart);
                if (clientRows != null) allSummaries.addAll(clientRows);
            }

            if (allSummaries == null || allSummaries.isEmpty()) {
                return ResponseEntity.noContent().build();
            }

            boolean returningFull = all || (size != null && size <= 0);
            int safePage = (page == null || page <= 0) ? 1 : page;
            int safeSize = (size == null || size <= 0) ? 10 : size;
            List<RoomPunchSummary> pageSlice;

            if (returningFull) {
                pageSlice = new ArrayList<>(allSummaries);
                safePage  = 1;
                safeSize  = allSummaries.size();
            } else {
                int total      = allSummaries.size();
                int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / safeSize);
                if (safePage > totalPages) safePage = totalPages;
                int fromIndex  = Math.max(0, (safePage - 1) * safeSize);
                int toIndex    = Math.min(fromIndex + safeSize, total);
                if (fromIndex >= toIndex) return ResponseEntity.noContent().build();
                pageSlice = new ArrayList<>(allSummaries.subList(fromIndex, toIndex));
            }

            String displayLoc = locParam;

            if ("pdf".equals(fmt)) {
                byte[] pdf = pdfReportGenerator.generateRoomReportPdf(pageSlice, reportDate, displayLoc);
                if (pdf == null || pdf.length == 0) return ResponseEntity.status(500).build();
                String rawFilename = returningFull
                        ? String.format("Room_Report_%s_%s_full.pdf", displayLoc, reportDate.format(FILE_DATE_FMT))
                        : String.format("Room_Report_%s_%s_p%d.pdf",  displayLoc, reportDate.format(FILE_DATE_FMT), safePage);
                String enc = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_PDF);
                headers.setContentLength(pdf.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc);
                headers.setCacheControl("no-store");
                return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
            } else {
                byte[] file = excelreport.generateExcelForRoomReport(pageSlice, reportDate, displayLoc);
                if (file == null || file.length == 0) return ResponseEntity.status(500).build();
                String rawFilename = returningFull
                        ? String.format("Room_Report_%s_%s_full.xlsx", displayLoc, reportDate.format(FILE_DATE_FMT))
                        : String.format("Room_Report_%s_%s_p%d.xlsx",  displayLoc, reportDate.format(FILE_DATE_FMT), safePage);
                String enc = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                headers.setContentLength(file.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc);
                headers.setCacheControl("no-store");
                return new ResponseEntity<>(file, headers, HttpStatus.OK);
            }

        } catch (Exception ex) {
            logger.error("Error downloading room report", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 13. GET /api/stafffood  (JSON)
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping(path = "/stafffood", produces = MediaType.APPLICATION_JSON_VALUE)
    @InternalOnly
    public ResponseEntity<?> staffFoodReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "1")  Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom = range[0].toLocalDate();
        LocalDate reportTo   = range[1].toLocalDate().minusDays(1);

        String locParam    = resolveLocParam(location);
        String locKey       = "all".equalsIgnoreCase(locParam) ? "All" : locParam;

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        // Ensure the same rollup coverage as before, without loading every result row.
        for (String clientCode : reportScope.clientCodes()) {
            for (LocalDate d = reportFrom; !d.isAfter(reportTo); d = d.plusDays(1)) {
                if (!foodReportRollupService.rowsExist(clientCode, locKey, d)) {
                    foodReportRollupService.buildDailyRollup(
                            clientCode, "all".equalsIgnoreCase(locParam) ? null : locParam, d);
                }
            }
        }

        final int MAX_PAGE_SIZE = 100;
        boolean returnAll = size != null && size == 0;
        int safeSize = (size == null || size < 0) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        int safePage = returnAll ? 1 : (page == null || page <= 0) ? 1 : page;
        Pageable pageable = returnAll ? Pageable.unpaged() : PageRequest.of(safePage - 1, safeSize);

        Page<ReportFoodDailySummary> resultPage = reportScope.clientCodes().isEmpty()
                ? Page.empty(pageable)
                : reportFoodDailySummaryRepository.findFirstInScopeByDateRange(
                        reportScope.clientCodes(), locKey, reportFrom, reportTo, pageable);

        int total = (int) Math.min(resultPage.getTotalElements(), Integer.MAX_VALUE);
        int totalPages = total == 0 ? 0 : returnAll ? 1 : resultPage.getTotalPages();
        if (!returnAll && totalPages > 0 && safePage > totalPages) {
            safePage = totalPages;
            pageable = PageRequest.of(safePage - 1, safeSize);
            resultPage = reportFoodDailySummaryRepository.findFirstInScopeByDateRange(
                    reportScope.clientCodes(), locKey, reportFrom, reportTo, pageable);
        }

        int responsePageSize = returnAll ? total : safeSize;
        int serial = returnAll ? 1 : (safePage - 1) * safeSize + 1;
        List<StaffFoodRow> pageRows = new ArrayList<>();
        for (ReportFoodDailySummary r : resultPage.getContent()) {
            StaffFoodRow dto = new StaffFoodRow();
            dto.setsNo(serial++);
            dto.setEmployeeNo(r.getEmployeeId());
            dto.setName(r.getEmployeeName());
            dto.setLocation(r.getLocation());
            dto.setDesignation(r.getDesignation());
            dto.setPlaceType(r.getPlaceType());
            dto.setBreakfast(r.getBreakfast());
            dto.setLunch(r.getLunch());
            dto.setDinner(r.getDinner());
            dto.setClientCode(r.getClientCode());
            dto.setDate(r.getReportDate().format(dtf));
            pageRows.add(dto);
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("total",       total);
        meta.put("page",        safePage);
        meta.put("per_page",    responsePageSize);
        meta.put("total_pages", totalPages);
        meta.put("currentPage", safePage);
        meta.put("pageSize", responsePageSize);
        meta.put("totalElements", total);
        meta.put("totalRecords", total);
        meta.put("totalPages", totalPages);

        return ResponseEntity.ok(Map.of(
                "data",     pageRows,
                "meta",     meta,
                "location", locParam,
                "date",     reportFrom.toString(),
                "fromDate", reportFrom.toString(),
                "toDate",   reportTo.toString()
        ));
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 14. GET /api/stafffood/download
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/stafffood/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadStaffFoodReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "pdf") String format) {

        // BUG-4: validate format early (before try) so GlobalExceptionHandler returns 400
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();
        try {
            LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
            LocalDate reportDate  = range[0].toLocalDate();

            String locParam    = resolveLocParam(location);
            String locForQuery = "all".equalsIgnoreCase(locParam) ? null : locParam;
            String displayName = locParam;

            List<StaffFoodRow> rows = new ArrayList<>();
            for (String clientCode : reportScope.clientCodes()) {
                List<StaffFoodRow> clientRows = summaryService.getStaffFoodReport(reportDate, locForQuery, clientCode);
                if (clientRows != null) {
                    clientRows.forEach(row -> row.setClientCode(clientCode));
                    rows.addAll(clientRows);
                }
            }
            if (rows == null || rows.isEmpty()) return ResponseEntity.noContent().build();

            if ("pdf".equals(fmt)) {
                byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(rows, reportDate, displayName);
                if (pdf == null || pdf.length == 0) return ResponseEntity.status(500).build();
                String rawFilename = String.format("Staff_Food_Report_%s_%s.pdf", displayName, reportDate.format(FILE_DATE_FMT));
                String enc = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_PDF);
                headers.setContentLength(pdf.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc);
                headers.setCacheControl("no-store");
                return new ResponseEntity<>(pdf, headers, HttpStatus.OK);

            } else if ("xlsx".equals(fmt) || "excel".equals(fmt)) {
                byte[] xlsx = excelreport.generateStaffFoodReportXlsx(rows, reportDate, displayName);
                if (xlsx == null || xlsx.length == 0) return ResponseEntity.status(500).build();
                String rawFilename = String.format("Staff_Food_Report_%s_%s.xlsx", displayName, reportDate.format(FILE_DATE_FMT));
                String enc = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                headers.setContentLength(xlsx.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc);
                headers.setCacheControl("no-store");
                return new ResponseEntity<>(xlsx, headers, HttpStatus.OK);

            } else {
                byte[] csv = csvreport.generateStaffFoodReportCsv(rows, reportDate, displayName);
                if (csv == null || csv.length == 0) return ResponseEntity.status(500).build();
                String rawFilename = String.format("Staff_Food_Report_%s_%s.csv", displayName, reportDate.format(FILE_DATE_FMT));
                String enc = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.name()).replaceAll("\\+", "%20");
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
                headers.setContentLength(csv.length);
                headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + enc);
                headers.setCacheControl("no-store");
                return new ResponseEntity<>(csv, headers, HttpStatus.OK);
            }

        } catch (Exception ex) {
            logger.error("Error downloading staff food report", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 15. GET /api/employee-report  — FIXED to support location=All
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping("/employee-report")
    @InternalOnly
    public ResponseEntity<?> getEmployeeReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "All") String tower,
            @RequestParam String employeeNo) {

        logger.info("/employee-report date={} fromDate={} toDate={} location={} tower={} employeeNo={}",
                date, fromDate, toDate, location, tower, employeeNo);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate reportFrom = range[0].toLocalDate();
        LocalDate reportTo   = range[1].toLocalDate().minusDays(1);

        String locParam   = resolveLocParam(location);
        boolean searchAll = "all".equalsIgnoreCase(locParam);
        String locForQuery = searchAll ? null : locParam;
        final String twr = (tower == null || tower.isBlank()) ? "All" : tower.trim().toUpperCase(Locale.ROOT);

        List<RollupAggregateRow> aggregated = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<RollupAggregateRow> clientRows = reportDailySummaryRepository.aggregateRangeForEmployee(
                    clientCode, locForQuery, employeeNo.trim(), reportFrom, reportTo);
            if (clientRows == null || clientRows.isEmpty()) {
                List<String> locationsToEnsure = searchAll
                        ? summaryService.getLocationsForClient(clientCode) : List.of(locForQuery);
                if (locationsToEnsure != null && reportRollupService.ensureRollupAvailable(
                        clientCode, locationsToEnsure, reportFrom, reportTo) > 0) {
                    clientRows = reportDailySummaryRepository.aggregateRangeForEmployee(
                            clientCode, locForQuery, employeeNo.trim(), reportFrom, reportTo);
                }
            }
            if (clientRows != null) aggregated.addAll(clientRows);
        }

        if (aggregated.isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    "data",       Collections.emptyList(),
                    "location",   searchAll ? "All" : locParam,
                    "tower",      twr,
                    "employeeNo", employeeNo,
                    "date",       reportFrom.toString(),
                    "fromDate",   reportFrom.toString(),
                    "toDate",     reportTo.toString()
            ));
        }

        List<EmployeeFloorSummary> deduped = aggregated.stream().map(r -> {
            Map<String, Long> towers = new LinkedHashMap<>();
            towers.put("A", r.getTowerA());
            towers.put("B", r.getTowerB());
            towers.put("C", r.getTowerC());
            towers.put("D", r.getTowerD());
            towers.put("E", r.getTowerE());

            long towerTotal = "All".equalsIgnoreCase(twr) ? r.getTotalPunch() : towers.getOrDefault(twr, 0L);
            long towerExpected = "All".equalsIgnoreCase(twr) ? r.getExpectedPunch() : 1L;

            EmployeeFloorSummary s = new EmployeeFloorSummary(
                    1, r.getEmployeeId(), r.getEmployeeName(), r.getDesignation(),
                    towers, towerTotal, 0L, towerExpected, r.getRawCount());
            s.setClient_code(r.getClientCode());
            s.setLocation(searchAll ? "All" : locParam);
            return s;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(Map.of(
                "data",       deduped,
                "location",   searchAll ? "All" : locParam,
                "tower",      twr,
                "employeeNo", employeeNo,
                "date",       reportFrom.toString(),
                "fromDate",   reportFrom.toString(),
                "toDate",     reportTo.toString()
        ));
    }

    // ═══════════════════════════════════════════════════════════════════════════
// 16. POST /api/employee/download
// ═══════════════════════════════════════════════════════════════════════════
    @PostMapping("/employee/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadEmployeeReport(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam String employeeNo,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String tower,
            @RequestParam(defaultValue = "pdf") String format) throws Exception {

        // BUG-4: validate required employeeNo and format
        if (employeeNo == null || employeeNo.trim().isEmpty()) {
            throw new IllegalArgumentException("employeeNo is required for employee report");
        }
        String fmt = format == null ? "pdf" : format.trim().toLowerCase();
        if (!Set.of("pdf", "csv", "excel", "xlsx").contains(fmt)) {
            throw new IllegalArgumentException("Unsupported format: '" + format + "'. Supported: pdf, csv, excel, xlsx");
        }

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDateTime start   = range[0];
        LocalDateTime end     = range[1];
        LocalDate reportDate  = start.toLocalDate();

        String locParam = resolveLocParam(location);
        String tw       = normalizeTower(tower);

        RfidReportScope.Resolved reportScope = resolveRfidReportScope();

        log.info("employee/download date={} start={} end={} location={} tower={} employeeNo={} format={}",
                reportDate, start, end, locParam, tw, employeeNo, fmt);

        List<EmployeeFloorSummary> data = new ArrayList<>();
        for (String clientCode : reportScope.clientCodes()) {
            List<Object[]> rows = repository.getEmployeeTowerData(
                    employeeNo, start, end, locParam, tw, clientCode);
            List<EmployeeFloorSummary> clientData = summaryService.buildSummaries(
                    rows, start, end, locParam, clientCode, tw);
            if (clientData != null) data.addAll(clientData);
        }

        byte[] fileBytes = reportDispatcher.generateFile(data, fmt, reportDate, locParam, "employee");
        return buildResponse(fileBytes,
                "Employee_Report_" + employeeNo + "_" + reportDate, fmt);
    }


    // ═══════════════════════════════════════════════════════════════════════════
// 17. GET /api/roomreport  (PDF — original PDF-only endpoint)
//     NOTE: This and endpoint 11 share the same path but different
//     produces values. Spring selects based on Accept header:
//       Accept: application/json  → endpoint 11 (JSON)
//       Accept: application/pdf   → this endpoint (PDF)
// ═══════════════════════════════════════════════════════════════════════════
    @GetMapping(value = "/roomreport", produces = MediaType.APPLICATION_PDF_VALUE)
    @InternalOnly
    public ResponseEntity<byte[]> roomReportPdf(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(value = "date",       required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "fromDate",   required = false) String fromDate,
            @RequestParam(value = "toDate",     required = false) String toDate,
            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "shiftHours",  required = false, defaultValue = "12") Integer shiftHours,
            @RequestParam(value = "dayStart",    required = false, defaultValue = "6")  Integer dayShiftStartHour,
            @RequestParam(value = "nightStart",  required = false, defaultValue = "20") Integer nightShiftStartHour) {

        try {
            // Resolve date: prefer explicit date param; fall back to range start; default yesterday
            LocalDate reportDate;
            if (date != null) {
                reportDate = date;
            } else if (fromDate != null && !fromDate.isBlank()) {
                try { reportDate = LocalDate.parse(fromDate.trim()); }
                catch (Exception e) { reportDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1); }
            } else {
                reportDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1);
            }

            String locParam      = resolveLocParam(location);
            String locForService = "all".equalsIgnoreCase(locParam) ? null : locParam;
            RfidReportScope.Resolved reportScope = resolveRfidReportScope();
            int shiftH     = (shiftHours == null || shiftHours <= 0) ? 12 : shiftHours;
            int dayStart   = (dayShiftStartHour  == null) ? 6  : dayShiftStartHour;
            int nightStart = (nightShiftStartHour == null) ? 20 : nightShiftStartHour;

            LocalDate oneYearAgo = LocalDate.now().minusYears(1);
            if (reportDate.isBefore(oneYearAgo) || reportDate.isAfter(LocalDate.now(ZoneId.of("Asia/Kolkata")))) {
                return ResponseEntity.badRequest().build();
            }

            List<RoomPunchSummary> roomSummaries = new ArrayList<>();
            for (String clientCode : reportScope.clientCodes()) {
                List<RoomPunchSummary> clientRows = summaryService.getRoomSummaryForEmployeeShiftAware(
                        null, reportDate, locForService, clientCode, shiftH, dayStart, nightStart);
                if (clientRows != null) roomSummaries.addAll(clientRows);
            }

            if (roomSummaries == null || roomSummaries.isEmpty()) {
                return ResponseEntity.noContent().build();
            }

            String displayName = locParam.toUpperCase();
            byte[] pdf = pdfReportGenerator.generateRoomReportPdf(roomSummaries, reportDate, displayName);

            if (pdf == null || pdf.length == 0) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }

            String rawFilename = String.format("Room_Report_%s_%s.pdf",
                    displayName, reportDate.format(FILE_DATE_FMT));
            String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8.toString())
                    .replaceAll("\\+", "%20");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentLength(pdf.length);
            headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
            headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

            logger.info("Returning room PDF: {} ({} bytes)", rawFilename, pdf.length);
            return new ResponseEntity<>(pdf, headers, HttpStatus.OK);

        } catch (Exception ex) {
            logger.error("Error generating room report PDF: {}", ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }





    // ============================================================================
// ADD THESE 3 ENDPOINTS INTO YOUR EXISTING ReportController.java (paste
// alongside /summary, /summary/download, /nonpunching-summary, etc.)
//
// Reuses fields/helpers ALREADY DECLARED in this controller — nothing
// redefined here: repository, summaryService, pdfReportGenerator,
// maxPageSize, resolveClientCode(request, authentication),
// resolveReportDateRange(date, fromDate, toDate), resolveLocParam(location).
//
// Your existing location-listing API is untouched/reused as-is — only the
// designation-based report + its own employee search are added here.
// ============================================================================

    // ═══════════════════════════════════════════════════════════════════════
    // 5.  GET /api/designation-summary/designations
    //     Returns distinct designation list for this client — used to
    //     populate the frontend filter dropdown. Call this ONCE on page
    //     load, then pass the selected value(s) as `designation` param
    //     to /api/designation-summary.
    // ═══════════════════════════════════════════════════════════════════════
    @GetMapping("/designation-summary/designations")
    @InternalOnly
    public ResponseEntity<?> getDesignations(
            Authentication authentication,
            HttpServletRequest request) {

        String clientCode = resolveClientCode(request, authentication);
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        List<String> designations = repository.findDistinctDesignations(clientCode);
        return ResponseEntity.ok(Map.of("data", designations));
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 6.  GET /api/designation-summary
    // ═══════════════════════════════════════════════════════════════════════
    @GetMapping("/designation-summary")
    @InternalOnly
    public ResponseEntity<?> getDesignationSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String designation,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "15") int size) {

        String clientCode = resolveClientCode(request, authentication);
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate start = range[0].toLocalDate();
        LocalDate end = range[1].toLocalDate();

        if (page < 1) page = 1;
        if (size < 1) size = 15;
        if (size > maxPageSize) size = maxPageSize;

        String locParam = resolveLocParam(location);
        String locFilter = "all".equalsIgnoreCase(locParam) ? "" : locParam;
        String designationCsv = summaryService.normalizeDesignationCsv(designation);

        Page<Object[]> rawPage = repository.findDesignationRoomSummary(
                start, end, locFilter, employeeId, designationCsv, clientCode,
                PageRequest.of(page - 1, size));

        List<com.tamsen.rfidreport.dto.DesignationRoomSummary> rows =
                summaryService.buildDesignationRoomSummaries(rawPage.getContent(), start, end);

        return ResponseEntity.ok(Map.of(
                "data", rows,
                "meta", Map.of(
                        "total", rawPage.getTotalElements(),
                        "page", page,
                        "per_page", size,
                        "total_pages", rawPage.getTotalPages()
                ),
                "location", locFilter.isEmpty() ? "All" : locFilter,
                "designation", designation == null || designation.isBlank() ? "All" : designation,
                "fromDate", start.toString(),
                "toDate", end.toString()
        ));
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 6.  POST /api/designation-summary/download   (PDF — same flow as /summary/download)
    // ═══════════════════════════════════════════════════════════════════════
    @PostMapping("/designation-summary/download")
    @InternalOnly
    public ResponseEntity<byte[]> downloadDesignationSummary(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String designation,
            @RequestParam(required = false) String employeeId) throws Exception {

        String clientCode = resolveClientCode(request, authentication);
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(null);
        }

        LocalDateTime[] range = resolveReportDateRange(date, fromDate, toDate);
        LocalDate start = range[0].toLocalDate();
        LocalDate end = range[1].toLocalDate();

        String locParam = resolveLocParam(location);
        String locFilter = "all".equalsIgnoreCase(locParam) ? "" : locParam;
        String designationCsv = summaryService.normalizeDesignationCsv(designation);

        // Full (unpaginated) result set for the PDF — same pattern your
        // existing /summary/download uses (no UI page/size params there either).
        Page<Object[]> rawPage = repository.findDesignationRoomSummary(
                start, end, locFilter, employeeId, designationCsv, clientCode,
                PageRequest.of(0, Integer.MAX_VALUE >> 4));

        List<com.tamsen.rfidreport.dto.DesignationRoomSummary> rows =
                summaryService.buildDesignationRoomSummaries(rawPage.getContent(), start, end);

        if (rows.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).body(null);

        String displayLoc = locFilter.isEmpty() ? "All" : locFilter;
        String displayDesig = (designation == null || designation.isBlank()) ? "All" : designation;

        byte[] fileBytes = pdfReportGenerator.generateDesignationRoomReportPdf(rows, start, end, displayLoc, displayDesig);
        String filename = "Designation_Room_Report_" + displayDesig + "_" + displayLoc + "_"
                + start.format(DateTimeFormatter.ISO_DATE) + ".pdf";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename)
                .contentType(MediaType.APPLICATION_PDF)
                .body(fileBytes);
    }

    // ═══════════════════════════════════════════════════════════════════════
    // 7.  GET /api/designation-summary/employees/search
    //     Starts-with-letter employee search, scoped to designation (not a
    //     replacement for your existing location-based employee search).
    // ═══════════════════════════════════════════════════════════════════════
    @GetMapping("/designation-summary/employees/search")
    @InternalOnly
    public ResponseEntity<?> searchDesignationEmployees(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam String q,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String designation,
            @RequestParam(required = false, defaultValue = "10") int limit) {

        String clientCode = resolveClientCode(request, authentication);
        if ((clientCode == null || clientCode.isBlank()) && !TenantContext.isMasterAdmin()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Missing client code in token"));
        }
        if (q == null || q.isBlank()) {
            return ResponseEntity.ok(Map.of("data", List.of()));
        }

        String locParam = resolveLocParam(location);
        String locFilter = "all".equalsIgnoreCase(locParam) ? "" : locParam;
        String designationCsv = summaryService.normalizeDesignationCsv(designation);

        List<Object[]> rows = repository.searchEmployeesByNameAndDesignation(
                q.trim(), locFilter, designationCsv, Math.max(1, limit), clientCode);

        List<Map<String, String>> suggestions = rows.stream().map(r -> Map.of(
                "employeeId", r[0] == null ? "" : r[0].toString(),
                "employeeName", r[1] == null ? "" : r[1].toString(),
                "designation", r[2] == null ? "" : r[2].toString(),
                "location", r[3] == null ? "" : r[3].toString()
        )).collect(Collectors.toList());

        return ResponseEntity.ok(Map.of("data", suggestions));
    }

}











    
    
    
    
    
    
    

/*     offline device report logic email report .


// Offline device report (use timestamp-range and normalized location)
logger.info("Offline report params -> loc='{}' (norm='{}') clientCode='{}' startTs='{}' endTs='{}'",
        loc, normLocUpper, clientCode, startTs, endTs);

int totalRooms;
int reportedRooms;
try {
    totalRooms = offlineRepo.countTotalRooms(normLoc, clientCode);
} catch (Exception ex) {
    logger.warn("countTotalRooms failed for {}: {}", normLoc, ex.getMessage());
    totalRooms = 0;
}

try {
    reportedRooms = offlineRepo.countReportedRoomsByRange(normLoc, clientCode, startTs, endTs);
} catch (Exception ex) {
    logger.debug("countReportedRoomsByRange failed, falling back to date-based count: {}", ex.getMessage());
    reportedRooms = offlineRepo.countReportedRooms(normLoc, clientCode, reportDate);
}
logger.info("Counts from repo -> totalRooms={} reportedRooms={}", totalRooms, reportedRooms);

List<Object[]> offlineRows;
try {
    offlineRows = offlineRepo.getOfflineRoomsByRange(normLoc, clientCode, startTs, endTs);
} catch (Exception ex) {
    logger.debug("getOfflineRoomsByRange failed, falling back to legacy: {}", ex.getMessage());
    offlineRows = offlineRepo.getOfflineRooms(normLoc, clientCode, reportDate);
}
if (offlineRows == null) offlineRows = Collections.emptyList();

logger.info("repo.getOfflineRooms returned size={} for loc='{}' client='{}'", offlineRows.size(), normLoc, clientCode);
for (int i = 0; i < Math.min(5, offlineRows.size()); i++) {
    logger.debug("repo row[{}] = {}", i, Arrays.toString(offlineRows.get(i)));
}

List<OfflineDevice> devices = new ArrayList<>();
int sNo = 1;
for (Object[] r : offlineRows) {
    if (r == null) { logger.warn("Skipping null row"); continue; }
    if (r.length < 3) { logger.warn("Unexpected row shape: length={} row={}", r.length, Arrays.toString(r)); continue; }
    String room = r[0] == null ? "" : r[0].toString();
    String locationVal = r[1] == null ? "" : r[1].toString();
    String floor = r[2] == null ? "" : r[2].toString();
    devices.add(new OfflineDevice(sNo++, room, locationVal, floor));
}

logger.info("After mapping -> devices.size={} firstDevice={}", devices.size(), devices.isEmpty() ? "none" : devices.get(0));

byte[] offlinePdf = pdfReportGenerator.generateOfflinePdf(devices, reportDate, normLoc, totalRooms, reportedRooms, devices.size());
String offlineFile = String.format("OfflineDevice_Report_%s_%s.pdf", normLocUpper, reportDate.format(DateTimeFormatter.ISO_DATE));
attachments.put(offlineFile, offlinePdf);
logger.info("📄 Offline PDF prepared for {} ({} bytes)", normLoc, offlinePdf.length);
}


*/





















package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScopeResolver;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.StaffManagementService;
import com.tamsen.rfidreport.util.ExcelHelper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Map;

/**
 * ════════════════════════════════════════════════════════════════
 * Staff Management Controller  –  NameMapping table only
 * ════════════════════════════════════════════════════════════════
 *
 *  Base URL : /api/staffs
 *
 *  #   Method   URL                                  Action
 *  1   POST     /api/staffs                          Add staff
 *  2   PUT      /api/staffs                          Update staff
 *  3   POST     /api/staffs/view                     View single staff
 *  4   DELETE   /api/staffs                          Remove staff
 *  5   PATCH    /api/staffs/deactivate?empNo=X       Set status = "Relived"
 *  6   PATCH    /api/staffs/activate?empNo=X         Set status = ""
 *  7   GET      /api/staffs/search?...               Search (filters)
 *  8   GET      /api/staffs?page=1&size=15           Paginated list
 *  9   POST     /api/staffs/bulk-import              Bulk XLS upload
 * 10   GET      /api/staffs/bulk-status/{jobId}      Poll bulk job
 * ════════════════════════════════════════════════════════════════
 */
@RestController
@RequestMapping("/api/staffs")
public class StaffController {

  private static final Logger log = LoggerFactory.getLogger(StaffController.class);
  private final StaffManagementService service;
  private final TenantScopeResolver tenantScopeResolver;

  public StaffController(StaffManagementService service, TenantScopeResolver tenantScopeResolver) {

    this.service = service;
    this.tenantScopeResolver = tenantScopeResolver;
  }

  /* ──────────────────────────────────────────────────────────────
   *  1. ADD STAFF
   *
   *  POST /api/staffs
   *  Content-Type: application/json
   *
   *  Body:
   *  {
   *    "employeeNumber": "EMP001",    ← REQUIRED
   *    "cardNumber":     "CARD123",   ← REQUIRED
   *    "name":           "Ravi Kumar",← REQUIRED
   *    "clientCode":     "1001",
   *    "designation":    "Caretaker-Intern",
   *    "location":       "MVL",
   *    "state":          "Tamil Nadu",
   *    "country":        "India",
   *    "status":         "ACTIVE"     ← ACTIVE | INACTIVE (default ACTIVE)
   *  }
   *
   *  201 → StaffResponse
   *  400 → { "error": "Duplicate employee number: EMP001" }
   * ────────────────────────────────────────────────────────────── */
  // ── 1. ADD STAFF ──────────────────────────────────────────────────────────
  // Validate: req.clientCode must match token clientCode
  @PostMapping
  public ResponseEntity<?> addStaff(
          Authentication authentication,
          HttpServletRequest request,
          @RequestBody StaffCreateRequest req) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // If frontend sends a clientCode in body, it must match the token
      if (req.getClientCode() != null
              && !req.getClientCode().isBlank()
              && !tenantScopeResolver.canAccessClient(req.getClientCode())) {
        return clientMismatch(tokenClient);
      }

      // Always enforce token clientCode — never trust the body alone
      req.setClientCode(tenantScopeResolver.resolveWriteClientCode(req.getClientCode()));

      return ResponseEntity.status(HttpStatus.CREATED).body(service.addStaff(req));

    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      log.error("Failed to add staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to add staff"));
    }
  }

  /* ──────────────────────────────────────────────────────────────
   *  2. UPDATE STAFF
   *
   *  PUT /api/staffs
   *  Content-Type: application/json
   *
   *  Body (send only the fields to change):
   *  {
   *    "employeeNumber": "EMP001",    ← REQUIRED (lookup key)
   *    "location":       "Chennai",
   *    "designation":    "Sr Caretaker",
   *    "status":         "INACTIVE"
   *  }
   *
   *  200 → StaffResponse
   *  400 → { "error": "Employee not found: EMP001" }
   * ────────────────────────────────────────────────────────────── */
  // Validate: the employee being updated must belong to token clientCode
  @PutMapping
  public ResponseEntity<?> updateStaff(
          Authentication authentication,
          HttpServletRequest request,
          @RequestBody StaffUpdateRequest req) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // ── OWNERSHIP CHECK ──────────────────────────────────────────
      // Look up the employee BEFORE updating
      StaffLookupRequest lookup = new StaffLookupRequest();
      lookup.setEmployeeNumber(req.getEmployeeNumber());

      StaffResponse existing;
      try {
        existing = service.viewStaff(lookup);
      } catch (IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Employee not found: " + req.getEmployeeNumber()));
      }

      // Block if employee belongs to a different client
      if (!tenantScopeResolver.canAccessClient(existing.getClientCode())) {

        log.warn("BLOCKED update: employee '{}' belongs to client '{}' but token is '{}'",
                req.getEmployeeNumber(), existing.getClientCode(), tokenClient);

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error",
                        "Access denied: employee '" + req.getEmployeeNumber()
                                + "' does not belong to your account (clientCode: "
                                + tokenClient + ")"));
      }

      // ── BLOCK clientCode CHANGE ───────────────────────────────────
      // Even if the frontend sends a different clientCode in the body,
      // force it back to the token value — never allow clientCode to be changed
      req.setClientCode(existing.getClientCode());

      return ResponseEntity.ok(service.updateStaff(req));

    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      log.error("Failed to update staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to update staff"));
    }
  }
  /* ──────────────────────────────────────────────────────────────
   *  3. VIEW SINGLE STAFF
   *
   *  POST /api/staffs/view
   *  Content-Type: application/json
   *
   *  Body (supply at least one):
   *  { "employeeNumber": "EMP001" }
   *  { "cardNumber": "CARD123" }
   *  { "name": "Ravi Kumar" }
   *
   *  200 → StaffResponse
   *  400 → { "error": "Employee not found" }
   * ────────────────────────────────────────────────────────────── */
  // Validate: found employee must belong to token clientCode
  @PostMapping("/view")
  public ResponseEntity<?> viewStaff(
          Authentication authentication,
          HttpServletRequest request,
          @RequestBody StaffLookupRequest req) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      StaffResponse existing = service.viewStaff(req);

      if (existing == null || !tenantScopeResolver.canAccessClient(existing.getClientCode())) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error",
                        "Access denied: employee does not belong to your account (clientCode: "
                                + tokenClient + ")"));
      }

      return ResponseEntity.ok(existing);

    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      log.error("Failed to view staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to view staff"));
    }
  }
  /* ──────────────────────────────────────────────────────────────
   *  4. REMOVE STAFF
   *
   *  DELETE /api/staffs
   *  Content-Type: application/json
   *
   *  Body (supply at least one):
   *  { "employeeNumber": "EMP001" }
   *  { "cardNumber": "CARD123" }
   *  { "name": "Ravi Kumar" }
   *
   *  200 → { "message": "Employee removed" }
   *  404 → { "message": "Employee not found" }
   * ────────────────────────────────────────────────────────────── */
  @DeleteMapping
  public ResponseEntity<?> removeStaff(
          Authentication authentication,
          HttpServletRequest request,
          @RequestBody StaffLookupRequest req) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // Ownership check before delete
      StaffResponse existing = service.viewStaff(req);
      if (existing == null || !tenantScopeResolver.canAccessClient(existing.getClientCode())) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error",
                        "Access denied: employee does not belong to your account (clientCode: "
                                + tokenClient + ")"));
      }
      boolean removed = service.removeStaff(req);
      if (!removed)
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", "Employee not found"));

      return ResponseEntity.ok(Map.of("message", "Employee removed"));

    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      log.error("Failed to remove staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to remove staff"));
    }
  }


  /* ──────────────────────────────────────────────────────────────
   *  5. DEACTIVATE  →  Status_of_the_emp = "Relived"
   *
   *  PATCH /api/staffs/deactivate?employeeNumber=EMP001
   *
   *  200 → { "message": "Employee deactivated", "status": "Relived" }
   *  404 → { "message": "Employee not found" }
   * ────────────────────────────────────────────────────────────── */
  @PatchMapping("/deactivate")
  public ResponseEntity<?> deactivate(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam String employeeNumber) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      StaffLookupRequest lookup = new StaffLookupRequest();
      lookup.setEmployeeNumber(employeeNumber);
      StaffResponse existing = service.viewStaff(lookup);

      if (existing == null || !tenantScopeResolver.canAccessClient(existing.getClientCode())) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error",
                        "Access denied: employee does not belong to your account (clientCode: "
                                + tokenClient + ")"));
      }

      boolean ok = service.deactivateEmployee(employeeNumber);
      if (!ok)
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", "Employee not found"));

      return ResponseEntity.ok(Map.of("message", "Employee deactivated", "status", "Relived"));

    } catch (Exception ex) {
      log.error("Failed to deactivate staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to deactivate staff"));
    }
  }

  /* ──────────────────────────────────────────────────────────────
   *  6. ACTIVATE  →  Status_of_the_emp = ""  (Active)
   *
   *  PATCH /api/staffs/activate?employeeNumber=EMP001
   *
   *  200 → { "message": "Employee activated", "status": "Active" }
   *  404 → { "message": "Employee not found" }
   * ────────────────────────────────────────────────────────────── */
// Validate: employee must belong to token clientCode
  @PatchMapping("/activate")
  public ResponseEntity<?> activate(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam String employeeNumber) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      StaffLookupRequest lookup = new StaffLookupRequest();
      lookup.setEmployeeNumber(employeeNumber);
      StaffResponse existing = service.viewStaff(lookup);

      if (existing == null || !tenantScopeResolver.canAccessClient(existing.getClientCode())) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error",
                        "Access denied: employee does not belong to your account (clientCode: "
                                + tokenClient + ")"));
      }

      boolean ok = service.activateEmployee(employeeNumber);
      if (!ok)
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", "Employee not found"));

      return ResponseEntity.ok(Map.of("message", "Employee activated", "status", "Active"));

    } catch (Exception ex) {
      log.error("Failed to activate staff", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to activate staff"));
    }
  }

  /* ──────────────────────────────────────────────────────────────
   *  7. SEARCH
   *
   *  GET /api/staffs/search
   *
   *  Query params (all optional, combine freely):
   *    employeeNumber = EMP001
   *    location       = MVL
   *    status         = ACTIVE | INACTIVE
   *
   *  Examples:
   *    GET /api/staffs/search?location=MVL
   *    GET /api/staffs/search?status=INACTIVE
   *    GET /api/staffs/search?location=MVL&status=ACTIVE
   *    GET /api/staffs/search?employeeNumber=EMP001
   *    GET /api/staffs/search             ← returns all records
   *
   *  200 → [ StaffResponse, ... ]
   * ────────────────────────────────────────────────────────────── */



  /*@GetMapping
  public ResponseEntity<?> list(
          @RequestParam(defaultValue = "1")  int page,
          @RequestParam(defaultValue = "15") int size) {
    try {
      return ResponseEntity.ok(service.getStaffList(page, size));
    } catch (Exception ex) {
      log.error("Failed to fetch staff list", ex);
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
              .body(Map.of("error", "Failed to fetch staff list"));
    }
  }*/

  /* ──────────────────────────────────────────────────────────────
   *  8. PAGINATED LIST
   *
   *  GET /api/staffs?page=1&size=15
   *
   *  200 → StaffPageResponse
   *  {
   *    "content":    [ ... ],
   *    "totalCount": 250,
   *    "totalPages": 17,
   *    "currentPage": 1,
   *    "pageSize":   15
   *  }
   * ────────────────────────────────────────────────────────────── */
  /*@GetMapping
  public ResponseEntity<?> list(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam(defaultValue = "1") int page,
          @RequestParam(defaultValue = "15") int size) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      StaffPageResponse result = service.getStaffList(page, size);

      // Post-filter content to only this client's records
      List<StaffResponse> filtered = result.getContent().stream()
              .filter(s -> tokenClient.equals(s.getClientCode()))
              .toList();

      // Rebuild response with filtered content
      // Note: totalCount/totalPages will be approximate until repo-level filtering
      // is added — but no cross-client data will ever be returned
      StaffPageResponse safeResult = new StaffPageResponse(
              filtered,
              (long) filtered.size(),
              result.getTotalPages(),
              result.getCurrentPage(),
              result.getPageSize()
      );

      return ResponseEntity.ok(safeResult);

    } catch (Exception ex) {
      log.error("Failed to fetch staff list", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to fetch staff list"));
    }
  }*/


  // ── 7. SEARCH ─────────────────────────────────────────────────────────────
  @GetMapping("/search")
  public ResponseEntity<?> search(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam(required = false) String location,
          @RequestParam(required = false) String employeeNumber,
          @RequestParam(required = false) String status) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // Pass clientCode into search so DB filters correctly
      List<StaffResponse> results = service.searchEmployee(location, employeeNumber, status);

      // Filter by clientCode — safe guard
      List<StaffResponse> filtered = results.stream()
              .filter(s -> tenantScopeResolver.canAccessClient(s.getClientCode()))
              .toList();

      return ResponseEntity.ok(filtered);

    } catch (Exception ex) {
      log.warn("Search error: {}", ex.getMessage());
      return ResponseEntity.badRequest()
              .body(Map.of("error", "Invalid search parameters: " + ex.getMessage()));
    }
  }

  // ── 8. PAGINATED LIST ─────────────────────────────────────────────────────
  @GetMapping
  public ResponseEntity<?> list(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam(defaultValue = "1")  int page,
          @RequestParam(defaultValue = "15") int size) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // ✅ Use the new overload that filters at DB level — correct pagination
      StaffPageResponse result = service.getStaffList(page, size, tokenClient);

      return ResponseEntity.ok(result);

    } catch (Exception ex) {
      log.error("Failed to fetch staff list", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Failed to fetch staff list"));
    }
  }

  /* ──────────────────────────────────────────────────────────────
   *  9. BULK IMPORT
   *
   *  POST /api/staffs/bulk-import
   *  Content-Type: multipart/form-data
   *
   *  Form fields:
   *    file   = <.xls file>    (required, max 50 rows)
   *    userId = "admin01"      (required if not authenticated)
   *
   *  202 → { "jobId": 7, "status": "started" }
   *  Location: /api/staffs/bulk-status/7
   *
   *  XLS column layout:
   *   Col 4  = employeeNumber
   *   Col 5  = cardNumber
   *   Col 1+2= name (firstName + lastName combined)
   *   Col 6  = clientCode
   *   Col 9  = designation
   *   Col 10 = location
   *   Col 19 = state
   *   Col 20 = country
   *   Col 11 = status
   * ────────────────────────────────────────────────────────────── */
  /*@PostMapping(value = "/bulk-import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<?> bulkImport(
          Principal principal,
          @RequestParam(value = "userId", required = false) String userId,
          @RequestParam("file") MultipartFile file) {
    try {
      String effectiveUser = (principal != null && principal.getName() != null)
              ? principal.getName() : userId;
      if (effectiveUser == null || effectiveUser.isBlank())
        return ResponseEntity.badRequest().body(Map.of("error", "userId is required"));
      if (file == null || file.isEmpty())
        return ResponseEntity.badRequest().body(Map.of("error", "file is required"));

      BulkJobResponseDTO resp = service.submitBulkJob(effectiveUser, file);
      URI location = URI.create("/api/staffs/bulk-status/" + resp.getJobId());
      return ResponseEntity.accepted().location(location).body(resp);

    } catch (IllegalArgumentException ex) {
      log.warn("Bulk import invalid: {}", ex.getMessage());
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      log.error("Bulk import failed", ex);
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
              .body(Map.of("error", "Bulk import failed"));
    }
  }

  *//* ──────────────────────────────────────────────────────────────
   *  10. BULK JOB STATUS
   *
   *  GET /api/staffs/bulk-status/{jobId}
   *
   *  200 → BulkJobStatusDto
   *    { jobId, jobName, status, createdAt, updatedAt,
   *      userId, processedCount, totalCount, failedCount }
   *
   *  404 → { "error": "Job not found: 7" }
   * ────────────────────────────────────────────────────────────── *//*
  @GetMapping("/bulk-status/{jobId}")
  public ResponseEntity<?> bulkStatus(@PathVariable Long jobId) {
    try {
      return ResponseEntity.ok(service.getJobStatus(jobId));
    } catch (java.util.NoSuchElementException ex) {
      log.warn("Job not found: {}", jobId);
      return ResponseEntity.status(HttpStatus.NOT_FOUND)
              .body(Map.of("error", "Job not found: " + jobId));
    } catch (Exception ex) {
      log.error("Failed to fetch job status", ex);
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
              .body(Map.of("error", "Failed to fetch job status"));
    }
  }*/

  // StaffManagementService.bulkUpload() is called completely untouched.
  @PostMapping("/bulk-upload")
  public ResponseEntity<?> bulkUpload(
          Authentication authentication,
          HttpServletRequest request,
          @RequestParam("file") MultipartFile file) {
    try {
      String tokenClient = resolveClientCode(authentication, request);
      if (tokenClient == null && !TenantContext.isMasterAdmin())
        return unauthorized();

      // Pre-validate: parse Excel and check every row's clientCode
      // before passing to the service — service logic stays untouched
      if (file == null || file.isEmpty())
        return ResponseEntity.badRequest().body(List.of("File is empty"));

      String fileName = file.getOriginalFilename();
      if (fileName == null || !fileName.toLowerCase().endsWith(".xlsx"))
        return ResponseEntity.badRequest().body(List.of("Only .xlsx files allowed"));

      List<StaffExcelDto> rows = ExcelHelper.parseExcel(file);
      if (rows == null || rows.isEmpty())
        return ResponseEntity.badRequest().body(List.of("Excel file is empty"));

      // ── CLIENT CODE MISMATCH CHECK ────────────────────────────────
      List<String> mismatchErrors = new java.util.ArrayList<>();
      for (int i = 0; i < rows.size(); i++) {
        StaffExcelDto row = rows.get(i);
        int excelRow = i + 2;
        String rowClient = row.getClientCode() == null ? "" : row.getClientCode().trim();

        if (rowClient.isEmpty()) {
          mismatchErrors.add("Row " + excelRow
                  + ": Client Code is empty. Expected: " + tokenClient);
        } else if (!tenantScopeResolver.canAccessClient(rowClient)) {
          mismatchErrors.add("Row " + excelRow
                  + ": Client Code mismatch — found '" + rowClient
                  + "' but your account is '" + tokenClient
                  + "'. Upload rejected.");
        } else if (TenantContext.isGlobalScope()) {
          try {
            tenantScopeResolver.resolveWriteClientCode(rowClient);
          } catch (IllegalArgumentException ex) {
            mismatchErrors.add("Row " + excelRow + ": " + ex.getMessage());
          }
        }
      }

      if (!mismatchErrors.isEmpty())
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(mismatchErrors);
      // ─────────────────────────────────────────────────────────────

      // All rows passed clientCode check — delegate entirely to service (untouched)
      List<String> errors = service.bulkUpload(file);

      if (!errors.isEmpty())
        return ResponseEntity.badRequest().body(errors);

      return ResponseEntity.ok("File uploaded successfully");

    } catch (Exception ex) {
      log.error("Bulk upload failed", ex);
      return ResponseEntity.internalServerError()
              .body(Map.of("error", "Bulk upload failed"));
    }
  }
  // =========================================================================
  //  PRIVATE HELPERS
  // =========================================================================

  /**
   * Resolves clientCode from JWT — same fallback chain as PerformanceController.
   * 1. authentication.getDetails() → String or Map("clientCode")
   * 2. request.getAttribute("clientCode")   ← set by JwtAuthFilter
   * 3. request.getHeader("X-Client-Code")
   * 4. Authorization: Bearer → jwtUtil.getClientCode(token)
   *
   * Note: no ?clientCode= request param accepted here — staff APIs must
   * always use the token, never a user-supplied override.
   */
  private String resolveClientCode(Authentication authentication,
                                   HttpServletRequest request) {
    return tenantScopeResolver.currentClientCodeOrNull();
  }

  private ResponseEntity<?> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(Map.of("error", "Missing client code in token"));
  }

  private ResponseEntity<?> clientMismatch(String tokenClient) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(Map.of("error",
                    "Client code mismatch: you can only manage staff for your own account ("
                            + tokenClient + ")"));
  }
}



































/*

package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.model.StaffInfo;

import com.tamsen.rfidreport.service.StaffManagementService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.security.Principal;

import java.time.LocalDate;

import java.util.Map;

//@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/staffs")
public class StaffController {

  private static final Logger logger = LoggerFactory.getLogger(StaffController.class);
  private final StaffManagementService service;

  public StaffController(StaffManagementService service ) {
    this.service = service;

  }

  @PostMapping
  public ResponseEntity<?> addStaff(@RequestBody EmployeeCreateRequest req) {
    try {
      return ResponseEntity.status(HttpStatus.CREATED).body(service.addStaff(req));
    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to add staff"));
    }
  }

  @PutMapping
  public ResponseEntity<?> updateStaff(@RequestBody EmployeeUpdateRequest req) {
    try {
      return ResponseEntity.ok(service.updateStaff(req));
    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to update staff"));
    }
  }

  @PostMapping("/view")
  public ResponseEntity<?> viewStaff(@RequestBody EmployeeRemoveRequest req) {
    try {
      StaffInfo info = service.viewStaff(req);
      return ResponseEntity.ok(info);
    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to view staff"));
    }
  }

  @DeleteMapping
  public ResponseEntity<?> removeStaff(@RequestBody EmployeeRemoveRequest req) {
    try {
      boolean removed = service.removeStaff(req);
      if (!removed) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Employee not found"));
      return ResponseEntity.ok(Map.of("message", "Employee removed"));
    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to remove staff"));
    }
  }

  @PatchMapping("/deactivate")
  public ResponseEntity<?> deactivate(@RequestParam String employeeNumber) {
    try {
      boolean ok = service.deactivateEmployee(employeeNumber);
      if (!ok) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Employee not found"));
      return ResponseEntity.ok(Map.of("message", "Employee deactivated"));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to deactivate staff"));
    }
  }

  @GetMapping("/search")
  public ResponseEntity<?> search(@RequestParam(required = false) String date,
                                  @RequestParam(required = false) String location,
                                  @RequestParam(required = false) String employeeNumber,
                                  @RequestParam(required = false) String status) {
    try {
      LocalDate d = (date == null || date.isBlank()) ? null : LocalDate.parse(date);
      StaffInfo.Status st = (status == null || status.isBlank()) ? null : StaffInfo.Status.valueOf(status.toUpperCase());
      return ResponseEntity.ok(service.searchEmployee(d, location, employeeNumber, st));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "Invalid search parameters"));
    }
  }

  @GetMapping
  public ResponseEntity<?> list(@RequestParam(defaultValue = "1") int page,
                                @RequestParam(defaultValue = "15") int size) {
    try {
      return ResponseEntity.ok(service.getStaffList(page, size));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to fetch staff list"));
    }
  }


// api endpoint for the bulk upload concept
@PostMapping(value = "/bulk-import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
public ResponseEntity<?> bulkImport(
        Principal principal,
        @RequestParam(value = "userId", required = false) String userId,
        @RequestParam("file") MultipartFile file) {

  try {
    String effectiveUser = (principal != null && principal.getName() != null) ? principal.getName() : userId;
    if (effectiveUser == null || effectiveUser.isBlank()) {
      return ResponseEntity.badRequest().body(Map.of("error", "UserId is required"));
    }
    if (file == null || file.isEmpty()) {
      return ResponseEntity.badRequest().body(Map.of("error", "File is required"));
    }

    BulkJobResponseDTO resp = service.submitBulkJob(effectiveUser, file);
    URI location = URI.create("/api/staffs/bulk-status/" + resp.getJobId());
    return ResponseEntity.accepted().location(location).body(resp);

  } catch (IllegalArgumentException ex) {
    logger.warn("Bulk import request invalid: {}", ex.getMessage());
    return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
  } catch (Exception ex) {
    logger.error("Bulk import failed", ex);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Bulk import failed"));
  }
}


  @GetMapping("/bulk-status/{jobId}")
  public ResponseEntity<?> bulkStatus(@PathVariable Long jobId) {
    try {
      if (jobId == null) return ResponseEntity.badRequest().body(Map.of("error", "JobId is required"));
      BulkJobStatusDto status = service.getJobStatus(jobId);
      return ResponseEntity.ok(status);
    } catch (java.util.NoSuchElementException ex) {
      logger.warn("Job not found: {}", jobId);
      return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Job not found"));
    } catch (Exception ex) {
      logger.error("Failed to fetch job status", ex);
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Failed to fetch job status"));
    }
  }
}



*/

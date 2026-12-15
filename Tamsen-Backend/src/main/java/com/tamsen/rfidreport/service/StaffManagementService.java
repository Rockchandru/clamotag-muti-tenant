package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.model.NameMapping;
import com.tamsen.rfidreport.repository.BulkJobRepo;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import com.tamsen.rfidreport.util.ExcelHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Staff management service — operates exclusively on the NameMapping table.
 *
 * Available columns:
 *   SNo | date_of_adding | card_number | employee_number |
 *   name | client_code | designation | Location | State | Country | Status_of_the_emp
 *
 * Status convention:
 *   ACTIVE   → Status_of_the_emp = ""        (empty string)
 *   INACTIVE → Status_of_the_emp = "Relieved"
 */
@Service
public class StaffManagementService {

  private static final Logger log = LoggerFactory.getLogger(StaffManagementService.class);

  public static final String STATUS_ACTIVE   = "";
  public static final String STATUS_INACTIVE = "Relived";

  private final NameMappingRepository nameRepo;
  private final BulkJobRepo           bulkJobRepo;
  private final BulkExcelchecker      bulkExcelchecker;
  private final ApplicationEventPublisher eventPublisher;

  public StaffManagementService(NameMappingRepository nameRepo,
                                BulkJobRepo bulkJobRepo,
                                BulkExcelchecker bulkExcelchecker,
                                ApplicationEventPublisher eventPublisher) {
    this.nameRepo         = nameRepo;
    this.bulkJobRepo      = bulkJobRepo;
    this.bulkExcelchecker = bulkExcelchecker;
    this.eventPublisher   = eventPublisher;
  }

  /* ═══════════════════════════════════════════════════
     ADD STAFF
     ═══════════════════════════════════════════════════ */
  @Transactional
  public StaffResponse addStaff(StaffCreateRequest req) {
    if (req == null) throw new IllegalArgumentException("Request cannot be null");

    String empNum  = requireNonBlank(req.getEmployeeNumber(), "employeeNumber");
    String cardNum = requireNonBlank(req.getCardNumber(),     "cardNumber");
    String name    = requireNonBlank(req.getName(),           "name");

    if (nameRepo.existsByEmployeeNumber(empNum))
      throw new IllegalArgumentException("Duplicate employee number: " + empNum);
    if (nameRepo.existsByCardNumber(cardNum))
      throw new IllegalArgumentException("Duplicate card number: " + cardNum);

    NameMapping m = new NameMapping();
    m.setEmployeeNumber(empNum);
    m.setCardNumber(cardNum);
    m.setName(name.trim());
    m.setDateOfAdding(LocalDateTime.now());
    m.setClientCode(req.getClientCode());
    m.setDesignation(req.getDesignation());
    m.setLocation(req.getLocation());
    m.setState(req.getState());
    m.setCountry(req.getCountry());
    m.setStatusOfTheEmp(encodeStatus(req.getStatus()));

    try {
      NameMapping saved = nameRepo.save(m);
      log.info("Staff added: {}", saved.getEmployeeNumber());
      return toResponse(saved);
    } catch (DataIntegrityViolationException ex) {
      log.warn("DB constraint on add staff {}: {}", empNum, ex.getMessage());
      throw new IllegalArgumentException("Duplicate or invalid data for employee " + empNum);
    }
  }

  /* ═══════════════════════════════════════════════════
     UPDATE STAFF
     ═══════════════════════════════════════════════════ */
  @Transactional
  public StaffResponse updateStaff(StaffUpdateRequest req) {
    String empNum = requireNonBlank(req.getEmployeeNumber(), "employeeNumber");

    NameMapping m = nameRepo.findByEmployeeNumber(empNum)
            .orElseThrow(() -> new IllegalArgumentException("Employee not found: " + empNum));

    if (req.getCardNumber()  != null) m.setCardNumber(req.getCardNumber().trim());
    if (req.getName()        != null) m.setName(req.getName().trim());
    if (req.getClientCode()  != null) m.setClientCode(req.getClientCode().trim());
    if (req.getDesignation() != null) m.setDesignation(req.getDesignation().trim());
    if (req.getLocation()    != null) m.setLocation(req.getLocation().trim());
    if (req.getState()       != null) m.setState(req.getState().trim());
    if (req.getCountry()     != null) m.setCountry(req.getCountry().trim());
    if (req.getStatusOfTheEmp()      != null) m.setStatusOfTheEmp(encodeStatus(req.getStatusOfTheEmp()));

    NameMapping saved = nameRepo.save(m);
    log.info("Staff updated: {}", saved.getEmployeeNumber());
    return toResponse(saved);
  }

  /* ═══════════════════════════════════════════════════
     VIEW SINGLE STAFF
     ═══════════════════════════════════════════════════ */
  @Transactional(readOnly = true)
  public StaffResponse viewStaff(StaffLookupRequest req) {
    validateLookup(req);
    return toResponse(findByLookup(req));
  }

  /* ═══════════════════════════════════════════════════
     REMOVE STAFF
     ═══════════════════════════════════════════════════ */
  @Transactional
  public boolean removeStaff(StaffLookupRequest req) {
    validateLookup(req);
    try {
      NameMapping m = findByLookup(req);
      nameRepo.delete(m);
      log.info("Staff removed: {}", m.getEmployeeNumber());
      return true;
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  /* ═══════════════════════════════════════════════════
     DEACTIVATE  →  Status_of_the_emp = "Relived"
     ═══════════════════════════════════════════════════ */
  @Transactional
  public boolean deactivateEmployee(String employeeNumber) {
    return nameRepo.findByEmployeeNumber(employeeNumber).map(m -> {
      m.setStatusOfTheEmp(STATUS_INACTIVE);
      nameRepo.save(m);
      log.info("Deactivated (Relived): {}", employeeNumber);
      return true;
    }).orElse(false);
  }

  /* ═══════════════════════════════════════════════════
     ACTIVATE  →  Status_of_the_emp = ""  (Active)
     ═══════════════════════════════════════════════════ */
  @Transactional
  public boolean activateEmployee(String employeeNumber) {
    return nameRepo.findByEmployeeNumber(employeeNumber).map(m -> {
      m.setStatusOfTheEmp(STATUS_ACTIVE);
      nameRepo.save(m);
      log.info("Activated: {}", employeeNumber);
      return true;
    }).orElse(false);
  }

  /* ═══════════════════════════════════════════════════
     SEARCH  (employeeNumber | location | status)
     ═══════════════════════════════════════════════════ */
  @Transactional(readOnly = true)
  public List<StaffResponse> searchEmployee(String location,
                                            String employeeNumber,
                                            String status) {
    String dbStatus = null;
    if (status != null && !status.isBlank()) {
      dbStatus = encodeStatus(status);
    }

    return nameRepo.search(
            isBlank(employeeNumber) ? null : employeeNumber.trim(),
            isBlank(location)       ? null : location.trim(),
            dbStatus
    ).stream().map(this::toResponse).toList();
  }

  /* ═══════════════════════════════════════════════════
     PAGINATED LIST
     ═══════════════════════════════════════════════════ *//*
  @Transactional(readOnly = true)
  public List<StaffResponse> getStaffList(int page, int size) {
    int p = Math.max(0, page - 1);
    Pageable pageable = PageRequest.of(p, Math.max(1, size), Sort.by("sno").ascending());
    return nameRepo.findAll(pageable)
            .getContent()
            .stream().map(this::toResponse).toList();
  }*/



  // In StaffManagementService.java

  /* ═══════════════════════════════════════════════════
     PAGINATED LIST  (with total count + total pages)
     ═══════════════════════════════════════════════════ */
  /*@Transactional(readOnly = true)
  public StaffPageResponse getStaffList(int page, int size) {
    int p = Math.max(0, page - 1);
    int s = Math.max(1, size);
    Pageable pageable = PageRequest.of(p, s, Sort.by("sno").ascending());

    Page<NameMapping> result = nameRepo.findAll(pageable);

    List<StaffResponse> content = result.getContent()
            .stream()
            .map(this::toResponse)
            .toList();

    return new StaffPageResponse(
            content,
            result.getTotalElements(),   // overall total staff count
            result.getTotalPages(),      // total pages
            result.getNumber() + 1,      // current page (1-based)
            result.getSize()             // page size
    );
  }*/


  // Add this NEW method — do NOT touch your existing getStaffList(int, int)
  @Transactional(readOnly = true)
  public StaffPageResponse getStaffList(int page, int size, String clientCode) {
    int p = Math.max(0, page - 1);
    int s = Math.max(1, size);
    Pageable pageable = PageRequest.of(p, s, Sort.by("sno").ascending());

    Page<NameMapping> result = (clientCode == null || clientCode.isBlank())
            ? nameRepo.findAll(pageable)
            : nameRepo.findByClientCode(clientCode, pageable);

    List<StaffResponse> content = result.getContent()
            .stream()
            .map(this::toResponse)
            .toList();

    return new StaffPageResponse(
            content,
            result.getTotalElements(),  // ✅ correct count for this client only
            result.getTotalPages(),     // ✅ correct pages for this client only
            result.getNumber() + 1,
            result.getSize()
    );
  }
  /* ═══════════════════════════════════════════════════
     BULK IMPORT
     ═══════════════════════════════════════════════════ *//*
  @Transactional
  public BulkJobResponseDTO submitBulkJob(String userId, MultipartFile file) {
    if (file == null || file.isEmpty())
      throw new IllegalArgumentException("File required");

    String originalFilename = file.getOriginalFilename() == null
            ? "upload.xls" : file.getOriginalFilename();
    if (!originalFilename.toLowerCase().endsWith(".xls"))
      throw new IllegalArgumentException("Only .xls files are supported");

    BulkJobStatus job = new BulkJobStatus();
    job.setJobName("bulk_import_" + LocalDateTime.now().toLocalDate());
    job.setStatus("started");
    job.setCreatedAt(LocalDateTime.now());
    job.setUpdatedAt(LocalDateTime.now());
    job.setUserId(userId);
    job.setProcessedCount(0);
    job.setFailedCount(0);
    job.setTotalCount(0);
    bulkJobRepo.save(job);

    Path tempFile = null;
    try {
      tempFile = Files.createTempFile("bulk-upload-", ".xls");
      try (InputStream is = file.getInputStream()) {
        Files.copy(is, tempFile, StandardCopyOption.REPLACE_EXISTING);
      }
      eventPublisher.publishEvent(
              new BulkJobCreatedEvent(job.getJobId(), tempFile, originalFilename, userId));
    } catch (Exception e) {
      if (tempFile != null) {
        try { Files.deleteIfExists(tempFile); } catch (Exception ignored) { }
      }
      log.error("Failed to store uploaded file for job {}", job.getJobId(), e);
      throw new RuntimeException("Failed to store uploaded file", e);
    }

    BulkJobResponseDTO resp = new BulkJobResponseDTO();
    resp.setJobId(job.getJobId());
    resp.setStatus(job.getStatus());
    return resp;
  }

  *//* ═══════════════════════════════════════════════════
     BULK JOB STATUS
     ═══════════════════════════════════════════════════ *//*
  @Transactional(readOnly = true)
  public BulkJobStatusDto getJobStatus(Long jobId) {
    BulkJobStatus job = bulkJobRepo.findById(jobId).orElseThrow();
    BulkJobStatusDto dto = new BulkJobStatusDto();
    dto.setJobId(job.getJobId());
    dto.setJobName(job.getJobName());
    dto.setStatus(job.getStatus());
    dto.setCreatedAt(job.getCreatedAt());
    dto.setUpdatedAt(job.getUpdatedAt());
    dto.setUserId(job.getUserId());
    dto.setProcessedCount(job.getProcessedCount());
    dto.setTotalCount(job.getTotalCount());
    dto.setFailedCount(job.getFailedCount());
    return dto;
  }
*/

  @Transactional
  public List<String> bulkUpload(
          MultipartFile file
  ) {

    List<String> errors =
            new ArrayList<>();

    if (
            file == null ||
                    file.isEmpty()
    ) {

      errors.add(
              "File is empty"
      );

      return errors;
    }

    String fileName =
            file.getOriginalFilename();

    if (
            fileName == null ||
                    !fileName
                            .toLowerCase()
                            .endsWith(".xlsx")
    ) {

      errors.add(
              "Only .xlsx files allowed"
      );

      return errors;
    }

    List<StaffExcelDto> staffs =
            ExcelHelper.parseExcel(file);

    if (staffs.isEmpty()) {

      errors.add(
              "Excel file is empty"
      );

      return errors;
    }

    List<NameMapping> saveList =
            new ArrayList<>();

    for (
            int i = 0;

            i < staffs.size();

            i++
    ) {

      StaffExcelDto staff =
              staffs.get(i);

      System.out.println(staffs.get(i));

      int excelRow = i + 2;

      boolean hasError = false;

      // Card Number Validation
      if (
              staff.getCardNumber() == null ||
                      staff.getCardNumber()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Card Number"
        );

        hasError = true;
      }

      // Employee Number Validation
      if (
              staff.getEmployeeNumber() == null ||
                      staff.getEmployeeNumber()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Employee Number"
        );

        hasError = true;
      }

      // Employee client code Validation
      if (
              staff.getClientCode() == null ||
                      staff.getClientCode()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Client Code (Example:1001) "
        );

        hasError = true;
      }

      // Employee designation Validation
      if (
              staff.getDesignation() == null ||
                      staff.getDesignation()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Designation "
        );

        hasError = true;
      }

      // Employee Location Validation
      if (
              staff.getLocation() == null ||
                      staff.getLocation()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Location "
        );

        hasError = true;
      }

      // Employee State Validation
      if (
              staff.getState() == null ||
                      staff.getState()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill State "
        );

        hasError = true;
      }

      // Employee Country Validation
      if (
              staff.getCountry() == null ||
                      staff.getCountry()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Country "
        );

        hasError = true;
      }


      // Name Validation
      if (
              staff.getName() == null ||
                      staff.getName()
                              .trim()
                              .isEmpty()
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Please fill Staff Name"
        );

        hasError = true;
      }

      // Duplicate Card Validation
      if (
              !hasError &&
                      nameRepo
                              .existsByCardNumber(
                                      staff
                                              .getCardNumber()
                                              .trim()
                              )
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Card Number already exists"
        );

        hasError = true;
      }
      // Duplicate Card Validation
      if (
              !hasError &&
                      nameRepo
                              .existsByCardNumber(
                                      staff
                                              .getCardNumber()
                                              .trim()
                              )
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Card Number already exists"
        );

        hasError = true;
      }

      // Duplicate Employee Validation
      if (
              !hasError &&
                      nameRepo
                              .existsByEmployeeNumber(
                                      staff
                                              .getEmployeeNumber()
                                              .trim()
                              )
      ) {

        errors.add(
                "Row "
                        + excelRow
                        + ": Employee Number already exists"
        );

        hasError = true;
      }

      if (hasError) {
        continue;
      }

      NameMapping entity =
              new NameMapping();

      entity.setDateOfAdding(
              staff.getDateOfAdding()
      );

      entity.setCardNumber(
              staff.getCardNumber().trim()
      );

      entity.setEmployeeNumber(
              staff.getEmployeeNumber().trim()
      );

      entity.setName(
              staff.getName().trim()
      );

      entity.setClientCode(
              staff.getClientCode()
      );

      entity.setDesignation(
              staff.getDesignation()
      );

      entity.setLocation(
              staff.getLocation()
      );

      entity.setState(
              staff.getState()
      );

      entity.setCountry(
              staff.getCountry()
      );

      entity.setStatusOfTheEmp("");

      saveList.add(entity);
    }

    // Validation Failed
    if (!errors.isEmpty()) {
      return errors;
    }

    System.out.println(
            "Saving Count: "
                    + saveList.size()
    );

    nameRepo.saveAll(
            saveList
    );

    return errors;
  }

    /* ═══════════════════════════════════════════════════
       HELPERS
       ═══════════════════════════════════════════════════ */

  /** Convert incoming status string to DB value. */
  public static String encodeStatus(String status) {
    if (status == null || status.isBlank()) return STATUS_ACTIVE;
    return switch (status.trim().toUpperCase()) {
      case "INACTIVE", "RELIVED", "RELIEVED" -> STATUS_INACTIVE;
      default -> STATUS_ACTIVE;
    };
  }

  /** DB value → human label shown in response. */
  private static String decodeStatusLabel(String dbValue) {
    return STATUS_INACTIVE.equals(dbValue) ? "Relieved" : "Active";
  }

  private NameMapping findByLookup(StaffLookupRequest req) {
    if (!isBlank(req.getEmployeeNumber()))
      return nameRepo.findByEmployeeNumber(req.getEmployeeNumber().trim())
              .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

    if (!isBlank(req.getCardNumber()))
      return nameRepo.findByCardNumber(req.getCardNumber().trim())
              .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

    // name match
    return nameRepo.findAll().stream()
            .filter(m -> m.getName() != null
                    && m.getName().equalsIgnoreCase(req.getName().trim()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Employee not found"));
  }

  private void validateLookup(StaffLookupRequest req) {
    if (req == null
            || (isBlank(req.getEmployeeNumber())
            &&  isBlank(req.getCardNumber())
            &&  isBlank(req.getName()))) {
      throw new IllegalArgumentException(
              "Provide at least one of: employeeNumber, cardNumber, name");
    }
  }

  private StaffResponse toResponse(NameMapping m) {
    StaffResponse r = new StaffResponse();
    r.setSno(m.getSno());
    r.setDateOfAdding(m.getDateOfAdding());
    r.setCardNumber(m.getCardNumber());
    r.setEmployeeNumber(m.getEmployeeNumber());
    r.setName(m.getName());
    r.setClientCode(m.getClientCode());
    r.setDesignation(m.getDesignation());
    r.setLocation(m.getLocation());
    r.setState(m.getState());
    r.setCountry(m.getCountry());
    r.setStatusOfTheEmp(m.getStatusOfTheEmp());
    r.setStatusLabel(decodeStatusLabel(m.getStatusOfTheEmp()));
    return r;
  }

  private String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(field + " is required");
    return value.trim();
  }

  private boolean isBlank(String s) { return s == null || s.isBlank(); }
}

































/* // latest code before the direct use of namemapping table

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.event.BulkJobCreatedEvent;
import com.tamsen.rfidreport.model.BulkJobStatus;
import com.tamsen.rfidreport.model.NameMapping;
import com.tamsen.rfidreport.model.StaffInfo;
import com.tamsen.rfidreport.repository.BulkJobRepo;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import com.tamsen.rfidreport.repository.StaffInfoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

@Service
public class StaffManagementService {
  private static final Logger logger = LoggerFactory.getLogger(StaffManagementService.class);

  private final StaffInfoRepository staffRepo;
  private final NameMappingRepository nameRepo;
  private final BulkJobRepo bulkJobRepo;
  private final BulkExcelchecker bulkExcelchecker;
  //private final BulkFileProcessor bulkFileProcessor;
  private final NameMappingService nameMappingService;
  private final ApplicationEventPublisher eventPublisher;
  public StaffManagementService(StaffInfoRepository staffRepo,
                                NameMappingRepository nameRepo,
                                BulkJobRepo bulkJobRepo,
                                BulkExcelchecker bulkExcelchecker,
                                NameMappingService nameMappingService,
                                ApplicationEventPublisher eventPublisher) {
    this.staffRepo = staffRepo;
    this.nameRepo = nameRepo;
    this.bulkJobRepo = bulkJobRepo;
    this.bulkExcelchecker = bulkExcelchecker;
    this.nameMappingService = nameMappingService;
    this.eventPublisher = eventPublisher;
  }

  @Transactional
  public StaffInfo addStaff(EmployeeCreateRequest req) {
    if (req == null) throw new IllegalArgumentException("Request cannot be null");
    if (req.getEmployeeNumber() == null || req.getEmployeeNumber().isBlank()
            || req.getCardNumber() == null || req.getCardNumber().isBlank()) {
      throw new IllegalArgumentException("Employee number and card number are required");
    }

    String empNum = req.getEmployeeNumber().trim();
    String cardNum = req.getCardNumber().trim();

    if (staffRepo.existsByEmployeeNumber(empNum)) {
      throw new IllegalArgumentException("Duplicate employee number");
    }
    if (staffRepo.existsByCardNumber(cardNum)) {
      throw new IllegalArgumentException("Duplicate card number");
    }

    StaffInfo staff = new StaffInfo();
    staff.setFirstName(req.getFirstName());
    staff.setLastName(req.getLastName());
    staff.setEmployeeNumber(empNum);
    staff.setCardNumber(cardNum);
    staff.setClientCode(req.getClientCode());
    staff.setDesignation(req.getDesignation());

    if (req.getDateOfJoining() != null && !req.getDateOfJoining().isBlank()) {
     // staff.setDateOfJoining(LocalDate.parse(req.getDateOfJoining()));
      staff.setDateOfJoining(parseDateLenient(req.getDateOfJoining()));
      staff.setDob(parseDateLenient(req.getDob()));

    }

    if (req.getDob() != null && !req.getDob().isBlank()) {
      staff.setDob(LocalDate.parse(req.getDob()));
    }

    staff.setContactNumber(req.getContactNumber());
    staff.setEmailId(req.getEmailId());
    staff.setLocation(req.getLocation());
    staff.setStatus(parseStatus(req.getStatus()));
    staff.setMaritalStatus(parseMarital(req.getMaritalStatus()));
    staff.setCreatedBy(req.getCreatedBy());

    StaffInfo saved;
    try {
      saved = staffRepo.save(staff);
    } catch (DataIntegrityViolationException ex) {
      logger.warn("DB constraint violation while saving staff {}: {}", empNum, ex.getMessage());
      throw new IllegalArgumentException("Duplicate or invalid data for employee " + empNum);
    }

    NameMapping mapping = new NameMapping();
    mapping.setEmployeeNumber(saved.getEmployeeNumber());
    mapping.setCardNumber(saved.getCardNumber());
    mapping.setClientCode(saved.getClientCode());
    String fullName = (saved.getFirstName() != null ? saved.getFirstName() : "") + " " +
            (saved.getLastName() != null ? saved.getLastName() : "");
    mapping.setName(fullName.trim());
    mapping.setDesignation(saved.getDesignation());
    mapping.setLocation(saved.getLocation());
    mapping.setState(saved.getState());
    mapping.setCountry(saved.getCountry());
    if (saved.getStatus() != null) mapping.setStatusOfTheEmp(saved.getStatus().name());

    try {
      nameMappingService.saveNameMapping(mapping);
    } catch (Exception e) {
      logger.error("Failed to save NameMapping for {}, skipping mapping: {}", saved.getEmployeeNumber(), e.getMessage());
    }

    logger.info("Added staffinfo + namemapping for {}", saved.getEmployeeNumber());
    return saved;
  }


  @Transactional
  public EmployeeResponse updateStaff(EmployeeUpdateRequest req) {
    if (req.getEmployeeNumber() == null || req.getEmployeeNumber().isBlank()) {
      throw new IllegalArgumentException("employeeNumber is required for update");
    }

    StaffInfo staff = staffRepo.findByEmployeeNumber(req.getEmployeeNumber())
            .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

    if (req.getFirstName() != null) staff.setFirstName(req.getFirstName().trim());
    if (req.getLastName() != null) staff.setLastName(req.getLastName().trim());
    if (req.getCardNumber() != null) staff.setCardNumber(req.getCardNumber().trim());
    if (req.getClientCode() != null) staff.setClientCode(req.getClientCode().trim());
    if (req.getContactNumber() != null) staff.setContactNumber(req.getContactNumber().trim());
    if (req.getEmailId() != null) staff.setEmailId(req.getEmailId().trim());
    if (req.getDesignation() != null) staff.setDesignation(req.getDesignation().trim());
    if (req.getLocation() != null) staff.setLocation(req.getLocation().trim());
    if (req.getStatus() != null) staff.setStatus(parseStatus(req.getStatus()));
    if (req.getMaritalStatus() != null) staff.setMaritalStatus(parseMarital(req.getMaritalStatus()));
    if (req.getGuardianName() != null) staff.setGuardianName(req.getGuardianName());
    if (req.getState() != null) staff.setState(req.getState());
    if (req.getCountry() != null) staff.setCountry(req.getCountry());
    if (req.getCity() != null) staff.setCity(req.getCity());
    if (req.getPincode() != null) staff.setPincode(req.getPincode());
    if (req.getAddress() != null) staff.setAddress(req.getAddress());
    if (req.getEmergencyContact() != null) staff.setEmergencyContact(req.getEmergencyContact());

    StaffInfo saved = staffRepo.save(staff);

    NameMapping mapping = nameRepo.findByEmployeeNumber(saved.getEmployeeNumber()).orElse(new NameMapping());
    mapping.setEmployeeNumber(saved.getEmployeeNumber());
    mapping.setCardNumber(saved.getCardNumber());
    mapping.setClientCode(saved.getClientCode());
    mapping.setName((saved.getFirstName() + " " + saved.getLastName()).trim());
    mapping.setDesignation(saved.getDesignation());
    mapping.setLocation(saved.getLocation());
    mapping.setState(saved.getState());
    mapping.setCountry(saved.getCountry());
    mapping.setStatusOfTheEmp(saved.getStatus().name());

    try {
      nameMappingService.saveNameMapping(mapping);
    } catch (Exception e) {
      logger.error("Failed to update NameMapping for {}, skipping mapping update: {}", saved.getEmployeeNumber(), e.getMessage());
    }

    logger.info("Updated staffinfo + namemapping for {}", saved.getEmployeeNumber());
    return toResponse(saved);
  }

  @Transactional(readOnly = true)
  public StaffInfo viewStaff(EmployeeRemoveRequest req) {
    if (isBlank(req.getEmployeeNumber()) && isBlank(req.getCardNumber()) && isBlank(req.getName())) {
      throw new IllegalArgumentException("Provide employeeNumber or cardNumber or name to view");
    }

    Optional<StaffInfo> staffOpt = Optional.empty();
    if (!isBlank(req.getEmployeeNumber())) {
      staffOpt = staffRepo.findByEmployeeNumber(req.getEmployeeNumber().trim());
    } else if (!isBlank(req.getCardNumber())) {
      staffOpt = staffRepo.findByCardNumber(req.getCardNumber().trim());
    } else {
      List<StaffInfo> matches = staffRepo.search(null, null, null, null).stream()
              .filter(s -> (s.getFirstName() + " " + s.getLastName()).equalsIgnoreCase(req.getName().trim()))
              .toList();
      if (!matches.isEmpty()) staffOpt = Optional.of(matches.get(0));
    }

    return staffOpt.orElseThrow(() -> new IllegalArgumentException("Employee not found"));
  }

  @Transactional
  public boolean removeStaff(EmployeeRemoveRequest req) {
    if (isBlank(req.getEmployeeNumber()) && isBlank(req.getCardNumber()) && isBlank(req.getName())) {
      throw new IllegalArgumentException("Provide employeeNumber or cardNumber or name to remove");
    }

    StaffInfo staff = null;
    if (!isBlank(req.getEmployeeNumber())) {
      staff = staffRepo.findByEmployeeNumber(req.getEmployeeNumber().trim()).orElse(null);
    } else if (!isBlank(req.getCardNumber())) {
      staff = staffRepo.findByCardNumber(req.getCardNumber().trim()).orElse(null);
    } else {
      List<StaffInfo> matches = staffRepo.search(null, null, null, null).stream()
              .filter(s -> (s.getFirstName() + " " + s.getLastName()).equalsIgnoreCase(req.getName().trim()))
              .toList();
      if (!matches.isEmpty()) staff = matches.get(0);
    }

    if (staff == null) return false;

    staffRepo.delete(staff);
    try {
      nameMappingService.deleteByEmployeeNumber(staff.getEmployeeNumber());
    } catch (Exception e) {
      logger.error("Failed to delete NameMapping for {}, continuing: {}", staff.getEmployeeNumber(), e.getMessage());
    }

    logger.info("Removed staffinfo + namemapping for {}", staff.getEmployeeNumber());
    return true;
  }

  @Transactional
  public boolean deactivateEmployee(String employeeNumber) {
    StaffInfo staff = staffRepo.findByEmployeeNumber(employeeNumber).orElse(null);
    if (staff == null) return false;
    staff.setStatus(StaffInfo.Status.INACTIVE);
    staffRepo.save(staff);

    nameRepo.findByEmployeeNumber(employeeNumber).ifPresent(m -> {
      m.setStatusOfTheEmp(StaffInfo.Status.INACTIVE.name());
      try {
        nameMappingService.saveNameMapping(m);
      } catch (Exception e) {
        logger.error("Failed to update NameMapping status for {}, continuing: {}", employeeNumber, e.getMessage());
      }
    });

    logger.info("Deactivated employee {}", employeeNumber);
    return true;
  }

  @Transactional(readOnly = true)
  public List<StaffInfo> searchEmployee(LocalDate date, String location, String employeeNumber, StaffInfo.Status status) {
    return staffRepo.search(
            (employeeNumber == null || employeeNumber.isBlank()) ? null : employeeNumber.trim(),
            (location == null || location.isBlank()) ? null : location.trim(),
            date,
            status
    );
  }

  @Transactional(readOnly = true)
  public List<StaffInfo> getStaffList(int page, int size) {
    int p = Math.max(0, page - 1);
    Pageable pageable = PageRequest.of(p, Math.max(1, size), Sort.by("sno").ascending());
    return staffRepo.findAll(pageable).getContent();
  }



  @Transactional
  public BulkJobResponseDTO submitBulkJob(String userId, MultipartFile file) {
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("File required");
    String originalFilename = file.getOriginalFilename() == null ? "upload.xls" : file.getOriginalFilename();
    String lower = originalFilename.toLowerCase();
    if (!lower.endsWith(".xls")) {
      throw new IllegalArgumentException("Only .xls supported");
    }

    BulkJobStatus job = new BulkJobStatus();
    job.setJobName("bulk_import_" + LocalDateTime.now().toLocalDate());
    job.setStatus("started");
    job.setCreatedAt(LocalDateTime.now());
    job.setUpdatedAt(LocalDateTime.now());
    job.setUserId(userId);
    job.setProcessedCount(0);
    job.setFailedCount(0);
    job.setTotalCount(0);

    bulkJobRepo.save(job);

    Path tempFile = null;
    try {
      tempFile = Files.createTempFile("bulk-upload-", ".xls");
      try (InputStream is = file.getInputStream()) {
        Files.copy(is, tempFile, StandardCopyOption.REPLACE_EXISTING);
      }
      eventPublisher.publishEvent(new BulkJobCreatedEvent(job.getJobId(), tempFile, originalFilename, userId));
    } catch (Exception e) {
      if (tempFile != null) {
        try { Files.deleteIfExists(tempFile); } catch (Exception ex) { */
/* ignore *//*
 }
      }
      logger.error("Failed to store uploaded file for job {}", job.getJobId(), e);
      throw new RuntimeException("Failed to store uploaded file", e);
    }

    BulkJobResponseDTO resp = new BulkJobResponseDTO();
    resp.setJobId(job.getJobId());
    resp.setStatus(job.getStatus());
    return resp;
  }

  @Transactional(readOnly = true)
  public BulkJobStatusDto getJobStatus(Long jobId) {
    BulkJobStatus job = bulkJobRepo.findById(jobId).orElseThrow();
    BulkJobStatusDto dto = new BulkJobStatusDto();
    dto.setJobId(job.getJobId());
    dto.setJobName(job.getJobName());
    dto.setStatus(job.getStatus());
    dto.setCreatedAt(job.getCreatedAt());
    dto.setUpdatedAt(job.getUpdatedAt());
    dto.setUserId(job.getUserId());
    dto.setProcessedCount(job.getProcessedCount());
    dto.setTotalCount(job.getTotalCount());
    dto.setFailedCount(job.getFailedCount());
    return dto;
  }


  private boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }

  private StaffInfo.Status parseStatus(String status) {
    if (status == null) return StaffInfo.Status.ACTIVE;
    try { return StaffInfo.Status.valueOf(status.toUpperCase()); }
    catch (Exception ex) { return StaffInfo.Status.ACTIVE; }
  }

  private StaffInfo.MaritalStatus parseMarital(String m) {
    if (m == null) return StaffInfo.MaritalStatus.SINGLE;
    try { return StaffInfo.MaritalStatus.valueOf(m.toUpperCase()); }
    catch (Exception ex) { return StaffInfo.MaritalStatus.SINGLE; }
  }

  private EmployeeResponse toResponse(StaffInfo saved) {
    EmployeeResponse resp = new EmployeeResponse();
    resp.setEmployeeNumber(saved.getEmployeeNumber());
    resp.setEmployeeName(saved.getFirstName() + " " + saved.getLastName());
    resp.setCardNumber(saved.getCardNumber());
    resp.setClientCode(saved.getClientCode());
    resp.setDesignation(saved.getDesignation());
    resp.setLocation(saved.getLocation());
    resp.setStatus(saved.getStatus().name());
    resp.setContactNumber(saved.getContactNumber());
    resp.setEmailId(saved.getEmailId());
    return resp;
  }


  private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
          DateTimeFormatter.ISO_LOCAL_DATE,
          DateTimeFormatter.ofPattern("dd-MM-yyyy"),
          DateTimeFormatter.ofPattern("MM-dd-yyyy")
  );

  private LocalDate parseDateLenient(String text) {
    if (text == null || text.isBlank()) return null;
    String trimmed = text.trim();
    for (DateTimeFormatter fmt : DATE_FORMATTERS) {
      try {
        return LocalDate.parse(trimmed, fmt);
      } catch (DateTimeParseException ignored) { }
    }
    throw new IllegalArgumentException("Invalid date format: " + text + ". Expected yyyy-MM-dd or dd-MM-yyyy.");
  }

}

*/

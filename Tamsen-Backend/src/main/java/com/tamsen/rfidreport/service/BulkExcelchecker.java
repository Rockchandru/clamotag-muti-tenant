package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.StaffCreateRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses the bulk-upload XLS file into StaffCreateRequest objects.
 *
 * Maps only the columns that exist in NameMapping:
 *   employeeNumber, cardNumber, name (firstName+lastName),
 *   clientCode, designation, location, state, country, status
 *
 * XLS expected column layout (0-indexed):
 *  Col 1  – firstName    ┐
 *  Col 2  – lastName     ┘ combined → name
 *  Col 4  – employeeNumber
 *  Col 5  – cardNumber
 *  Col 6  – clientCode
 *  Col 9  – designation
 *  Col 10 – location
 *  Col 11 – status  (ACTIVE | INACTIVE)
 *  Col 19 – state
 *  Col 20 – country
 *
 * Max 50 data rows (row 0 = header, rows 1-50 = data).
 */
@Component
@Slf4j
public class BulkExcelchecker {

    private static final int MAX_ROWS = 50;

    public List<StaffCreateRequest> parse(InputStream is) {
        List<StaffCreateRequest> requests = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(is)) {
            Sheet sheet = workbook.getSheetAt(0);
            int lastRow = sheet.getLastRowNum();
            if (lastRow > MAX_ROWS) {
                throw new IllegalArgumentException(
                        "Bulk upload file must contain a maximum of "
                                + MAX_ROWS + " employees (found " + lastRow + " rows)");
            }

            for (int i = 1; i <= lastRow; i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;

                String firstName = getString(row, 1);
                String lastName  = getString(row, 2);

                // Build full name – skip row if both parts are blank
                String name = buildName(firstName, lastName);
                if (name == null || name.isBlank()) {
                    log.warn("Row {} skipped: name is blank", i);
                    continue;
                }

                StaffCreateRequest req = new StaffCreateRequest();
                req.setName(name);
                req.setEmployeeNumber(getString(row, 4));
                req.setCardNumber(getString(row, 5));
                req.setClientCode(getString(row, 6));
                req.setDesignation(getString(row, 9));
                req.setLocation(getString(row, 10));
                req.setStatus(getString(row, 11));
                req.setState(getString(row, 19));
                req.setCountry(getString(row, 20));

                requests.add(req);
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            log.error("Excel parsing failed", e);
            throw new RuntimeException("Failed to parse Excel file: " + e.getMessage(), e);
        }
        return requests;
    }

    /* ── helpers ──────────────────────────────────────────────── */

    private String buildName(String first, String last) {
        String f = first != null ? first.trim() : "";
        String l = last  != null ? last.trim()  : "";
        String full = (f + " " + l).trim();
        return full.isBlank() ? null : full;
    }

    private String getString(Row row, int col) {
        Cell cell = row.getCell(col, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell))
                    yield cell.getLocalDateTimeCellValue().toLocalDate().toString();
                DataFormatter fmt = new DataFormatter();
                yield fmt.formatCellValue(cell).trim();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case BLANK   -> null;
            default      -> cell.toString().trim();
        };
    }
}













/*
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.EmployeeCreateRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

@Component
@Slf4j
public class BulkExcelchecker {

    public List<EmployeeCreateRequest> parse(InputStream is) {
        List<EmployeeCreateRequest> requests = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(is)) {
            Sheet sheet = workbook.getSheetAt(0);
            int lastRow = sheet.getLastRowNum();
            if (lastRow > 50) {
                throw new IllegalArgumentException("Bulk upload file must contain only 50 employees maximum");
            }
            for (int i = 1; i <= lastRow; i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;
                EmployeeCreateRequest req = new EmployeeCreateRequest();
                req.setFirstName(getString(row, 1));
                req.setLastName(getString(row, 2));
                req.setDateOfJoining(getDate(row, 3));
                req.setEmployeeNumber(getString(row, 4));
                req.setCardNumber(getString(row, 5));
                req.setClientCode(getString(row, 6));
                req.setContactNumber(getString(row, 7));
                req.setEmailId(getString(row, 8));
                req.setDesignation(getString(row, 9));
                req.setLocation(getString(row, 10));
                req.setStatus(getString(row, 11));
                req.setMaritalStatus(getString(row, 12));
                req.setGuardianName(getString(row, 13));
                req.setDob(getDate(row, 14));
                req.setGender(getString(row, 15));
                req.setBloodGroup(getString(row, 16));
                req.setAddress(getString(row, 17));
                req.setCity(getString(row, 18));
                req.setState(getString(row, 19));
                req.setCountry(getString(row, 20));
                req.setPincode(getString(row, 21));
                req.setEmergencyContact(getString(row, 22));
                req.setIdProofType(getString(row, 23));
                req.setIdProofNumber(getString(row, 24));
                req.setBankAccountNumber(getString(row, 25));
                req.setIfscCode(getString(row, 26));
                req.setPhotoUrl(getString(row, 27));
                req.setJoiningRemarks(getString(row, 28));
                req.setCreatedBy(getString(row, 29));
                requests.add(req);
            }
        } catch (Exception e) {
            log.error("Excel parsing failed", e);
            throw new RuntimeException("Failed to parse Excel file", e);
        }
        return requests;
    }

    private String getString(Row row, int cellIndex) {
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) return null;
        switch (cell.getCellType()) {
            case STRING: return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue().toLocalDate().toString();
                } else {
                    DataFormatter formatter = new DataFormatter();
                    return formatter.formatCellValue(cell).trim();
                }
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            case BLANK: return null;
            default: return cell.toString().trim();
        }
    }
*/
/*
    private String getDate(Row row, int cellIndex) {
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate().toString();
            }
            if (cell.getCellType() == CellType.STRING) {
                return cell.getStringCellValue().trim();
            }
        } catch (Exception e) {
            log.warn("Invalid date at column {}", cellIndex);
        }
        return null;
    }
*//*



    private String getDate(Row row, int cellIndex) {
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate().toString(); // yyyy-MM-dd
            }
            if (cell.getCellType() == CellType.STRING) {
                String s = cell.getStringCellValue().trim();
                // try common formats and return ISO
                DateTimeFormatter[] fmts = new DateTimeFormatter[] {
                        DateTimeFormatter.ISO_LOCAL_DATE,           // 2026-01-12
                        DateTimeFormatter.ofPattern("dd-MM-yyyy"),  // 12-01-2026
                        DateTimeFormatter.ofPattern("MM-dd-yyyy")   // 01-12-2026
                };
                for (DateTimeFormatter fmt : fmts) {
                    try {
                        LocalDate d = LocalDate.parse(s, fmt);
                        return d.toString();
                    } catch (DateTimeParseException ignored) { }
                }
                // fallback: return original string and let service validate
                return s;
            }
        } catch (Exception e) {
            log.warn("Invalid date at column {}: {}", cellIndex, e.getMessage());
        }
        return null;
    }


}
*/

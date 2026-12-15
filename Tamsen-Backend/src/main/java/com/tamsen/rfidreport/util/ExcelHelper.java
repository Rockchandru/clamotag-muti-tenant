package com.tamsen.rfidreport.util;

import com.tamsen.rfidreport.dto.StaffExcelDto;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

import java.time.LocalDateTime;
import java.time.ZoneId;

import java.util.ArrayList;
import java.util.List;

public class ExcelHelper {

    public static List<StaffExcelDto> parseExcel(
            MultipartFile file
    ) {

        List<StaffExcelDto> staffs =
                new ArrayList<>();

        try (

                InputStream is =
                        file.getInputStream();

                Workbook workbook =
                        new XSSFWorkbook(is)

        ) {

            Sheet sheet =
                    workbook.getSheetAt(0);

            // Skip Header Row
            for (
                    int rowIndex = 1;

                    rowIndex <=
                            sheet.getLastRowNum();

                    rowIndex++
            ) {

                Row row =
                        sheet.getRow(rowIndex);

                // Skip Empty Row
                if (isRowEmpty(row)) {
                    continue;
                }

                StaffExcelDto dto =
                        new StaffExcelDto();

                // Column 0 -> date_of_adding
                dto.setDateOfAdding(
                        getDateValue(
                                row.getCell(0)
                        )
                );

                // Column 1 -> card_number
                dto.setCardNumber(
                        getValue(
                                row.getCell(1)
                        )
                );

                // Column 2 -> employee_number
                dto.setEmployeeNumber(
                        getValue(
                                row.getCell(2)
                        )
                );

                // Column 3 -> name
                dto.setName(
                        getValue(
                                row.getCell(3)
                        )
                );

                // Column 4 -> client_code
                dto.setClientCode(
                        getValue(
                                row.getCell(4)
                        )
                );

                // Column 5 -> designation
                dto.setDesignation(
                        getValue(
                                row.getCell(5)
                        )
                );

                // Column 6 -> location
                dto.setLocation(
                        getValue(
                                row.getCell(6)
                        )
                );

                // Column 7 -> state
                dto.setState(
                        getValue(
                                row.getCell(7)
                        )
                );

                // Column 8 -> country
                dto.setCountry(
                        getValue(
                                row.getCell(8)
                        )
                );

                staffs.add(dto);
            }

        } catch (Exception e) {

            throw new RuntimeException(
                    "Failed to parse excel file",
                    e
            );
        }

        return staffs;
    }

    private static String getValue(
            Cell cell
    ) {

        if (cell == null) {
            return "";
        }

        DataFormatter formatter =
                new DataFormatter();

        return formatter
                .formatCellValue(cell)
                .trim();
    }

    private static LocalDateTime getDateValue(
            Cell cell
    ) {

        if (cell == null) {
            return null;
        }

        try {

            // Excel Actual Date Format
            if (
                    cell.getCellType()
                            == CellType.NUMERIC
                            &&
                            DateUtil.isCellDateFormatted(
                                    cell
                            )
            ) {

                return cell
                        .getDateCellValue()
                        .toInstant()
                        .atZone(
                                ZoneId.systemDefault()
                        )
                        .toLocalDateTime();
            }

            // Text Date Format
            String dateValue =
                    getValue(cell);

            if (
                    dateValue == null
                            ||
                            dateValue.isBlank()
            ) {

                return null;
            }

            // Supported Formats
            String[] formats = {
                    "dd/MM/yyyy",
                    "d/M/yyyy",
                    "dd-MM-yyyy",
                    "d-M-yyyy",
                    "yyyy-MM-dd"
            };

            for (String format : formats) {

                try {

                    java.time.format.DateTimeFormatter formatter =
                            java.time.format.DateTimeFormatter.ofPattern(
                                    format
                            );

                    java.time.LocalDate localDate =
                            java.time.LocalDate.parse(
                                    dateValue,
                                    formatter
                            );

                    return localDate
                            .atStartOfDay();

                } catch (Exception ignored) {
                }
            }

        } catch (Exception e) {

            throw new RuntimeException(
                    "Invalid date format: "
                            + getValue(cell)
            );
        }

        return null;
    }

    private static boolean isRowEmpty(
            Row row
    ) {

        if (row == null) {
            return true;
        }

        for (
                int cellNum =
                row.getFirstCellNum();

                cellNum <
                        row.getLastCellNum();

                cellNum++
        ) {

            Cell cell =
                    row.getCell(cellNum);

            if (
                    cell != null
                            &&
                            cell.getCellType()
                                    != CellType.BLANK
                            &&
                            !getValue(cell)
                                    .isBlank()
            ) {

                return false;
            }
        }

        return true;
    }
}
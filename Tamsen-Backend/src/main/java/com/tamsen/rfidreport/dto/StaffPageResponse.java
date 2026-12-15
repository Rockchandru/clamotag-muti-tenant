package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Wrapper returned by GET /api/staffs?page=1&size=15
 *
 * {
 *   "content":      [ StaffResponse, ... ],
 *   "totalCount":   250,
 *   "totalPages":   17,
 *   "currentPage":  1,
 *   "pageSize":     15
 * }
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StaffPageResponse {

    private List<StaffResponse> content;
    private long                totalCount;    // total staff records in DB
    private int                 totalPages;
    private int                 currentPage;   // first page
    private int                 pageSize;
}
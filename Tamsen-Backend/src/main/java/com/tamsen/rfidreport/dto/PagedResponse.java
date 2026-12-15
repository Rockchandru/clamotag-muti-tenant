package com.tamsen.rfidreport.dto;
import java.util.List;

/**
 * Generic paginated response wrapper.
 *
 * Shape returned to frontend:
 * {
 *   "from"        : "2026-05-01",
 *   "to"          : "2026-05-03",
 *   "location"    : "KSV",
 *   "page"        : 1,
 *   "pageSize"    : 10,
 *   "totalRecords": 174,
 *   "totalPages"  : 18,
 *   "hasPrevious" : false,
 *   "hasNext"     : true,
 *   "summary"     : { ... },   // overall totals for dashboard header
 *   "data"        : [ ... ]
 * }
 */
public class PagedResponse<T> {

    private String from;
    private String to;
    private String location;

    // ---- pagination meta ----
    private int page;
    private int pageSize;
    private long totalRecords;
    private int totalPages;
    private boolean hasPrevious;
    private boolean hasNext;

    // ---- overall summary (used by frontend top-bar totals) ----
    private OverallSummary summary;

    // ---- current page data ----
    private List<T> data;

    // ---- constructors ----

    public PagedResponse() {}

    public PagedResponse(String from, String to, String location,
                         int page, int pageSize, long totalRecords,
                         OverallSummary summary, List<T> data) {
        this.from         = from;
        this.to           = to;
        this.location     = location;
        this.page         = page;
        this.pageSize     = pageSize;
        this.totalRecords = totalRecords;
        this.totalPages   = pageSize > 0 ? (int) Math.ceil((double) totalRecords / pageSize) : 1;
        this.hasPrevious  = page > 1;
        this.hasNext      = page < this.totalPages;
        this.summary      = summary;
        this.data         = data;
    }

    // ---- inner class: overall summary numbers for the dashboard header ----

    public static class OverallSummary {

        /** Total employees in scope (all pages combined). */
        private long totalEmployees;

        /** Employees with score > 0 (at least one punch). */
        private long activeEmployees;

        /** Employees with score = 0 (zero punches). */
        private long absentEmployees;

        /** Average performance score across ALL employees (rounded, no sci notation). */
        private double avgPerformanceScore;

        /** For compliance API: total compliant across all designations. */
        private long totalCompliant;

        /** For compliance API: total non-compliant across all designations. */
        private long totalNonCompliant;

        /** For compliance API: overall compliance % (rounded). */
        private double overallCompliancePercent;

        public OverallSummary() {}

        // ---- getters / setters ----

        public long getTotalEmployees() { return totalEmployees; }
        public void setTotalEmployees(long v) { this.totalEmployees = v; }

        public long getActiveEmployees() { return activeEmployees; }
        public void setActiveEmployees(long v) { this.activeEmployees = v; }

        public long getAbsentEmployees() { return absentEmployees; }
        public void setAbsentEmployees(long v) { this.absentEmployees = v; }

        public double getAvgPerformanceScore() {
            return Math.round(avgPerformanceScore * 100.0) / 100.0;
        }
        public void setAvgPerformanceScore(double v) {
            this.avgPerformanceScore = Math.round(v * 100.0) / 100.0;
        }

        public long getTotalCompliant() { return totalCompliant; }
        public void setTotalCompliant(long v) { this.totalCompliant = v; }

        public long getTotalNonCompliant() { return totalNonCompliant; }
        public void setTotalNonCompliant(long v) { this.totalNonCompliant = v; }

        public double getOverallCompliancePercent() {
            return Math.round(overallCompliancePercent * 100.0) / 100.0;
        }
        public void setOverallCompliancePercent(double v) {
            this.overallCompliancePercent = Math.round(v * 100.0) / 100.0;
        }
    }

    // ---- getters / setters ----

    public String getFrom() { return from; }
    public void setFrom(String v) { this.from = v; }

    public String getTo() { return to; }
    public void setTo(String v) { this.to = v; }

    public String getLocation() { return location; }
    public void setLocation(String v) { this.location = v; }

    public int getPage() { return page; }
    public void setPage(int v) { this.page = v; }

    public int getPageSize() { return pageSize; }
    public void setPageSize(int v) { this.pageSize = v; }

    public long getTotalRecords() { return totalRecords; }
    public void setTotalRecords(long v) { this.totalRecords = v; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int v) { this.totalPages = v; }

    public boolean isHasPrevious() { return hasPrevious; }
    public void setHasPrevious(boolean v) { this.hasPrevious = v; }

    public boolean isHasNext() { return hasNext; }
    public void setHasNext(boolean v) { this.hasNext = v; }

    public OverallSummary getSummary() { return summary; }
    public void setSummary(OverallSummary v) { this.summary = v; }

    public List<T> getData() { return data; }
    public void setData(List<T> v) { this.data = v; }
}













































/*

import java.util.List;

import com.itextpdf.text.Meta;

public class PagedResponse<T> {
    private List<T> data;
    private Meta meta;

    public PagedResponse() {}

    public PagedResponse(List<T> data, Meta meta) {
        this.data = data;
        this.meta = meta;
    }

    public List<T> getData() { return data; }
    public void setData(List<T> data) { this.data = data; }

    public Meta getMeta() { return meta; }
    public void setMeta(Meta meta) { this.meta = meta; }
}
*/

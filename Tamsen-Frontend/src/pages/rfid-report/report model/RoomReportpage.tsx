import React, {
  useState,
  useEffect,
  useCallback,
  useRef,
  useMemo,
} from "react";
import baseApi from "../../../components/common-api/apiClient";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { ToastContainer } from "react-toastify";
import "react-toastify/dist/ReactToastify.css";
import { useLocationTower } from "../../../hooks/useLocationTower";
import { ReportPagination, showToast } from "../../../components/report-shared";
import { MASTER_SCOPE_CHANGED_EVENT } from "../../../core/auth/authStorage";
import { todayIST, toISTDate } from "../../../utils/helpers/date";

// ─────────────────────────────────────────────────────────────────────────────
// TYPES
// ─────────────────────────────────────────────────────────────────────────────
interface RoomPunchSummary {
  sNo:              number;
  employeeNo:       string | null;
  name:             string;
  designation:      string;
  roomNo:           string;
  date:             string;
  firstPunchDevice: string | null;
  lastPunchDevice:  string | null;
  allPunch:         number;
  actualPunch:      number;
  expectedPunch:    number;
  totalMinutes:     number;
  totalHours:       number;
  intervalMinutes:  number;
  location:         string;
  reportUpdatedAt:  string | null;
}

interface PageMeta {
  page:        number;
  size:        number;
  totalItems:  number;
  totalPages:  number;
}

interface EmployeeSuggestion {
  employeeNo:  string;
  name:        string;
  designation?: string;
}

type DownloadFormat = "pdf" | "xlsx";

// ─────────────────────────────────────────────────────────────────────────────
// HELPERS
// ─────────────────────────────────────────────────────────────────────────────
const fmt  = (d: Date) => toISTDate(d);
const today     = () => todayIST();
const yesterday = () => { const d = new Date(); d.setDate(d.getDate() - 1); return fmt(d); };

const DEFAULT_PAGE_SIZE = 20;
const PAGE_SIZE_OPTIONS = [10, 20, 50, 100];
const SUGGEST_MIN_CHARS = 2;
const SUGGEST_DEBOUNCE_MS = 300;

function fmtMinutes(mins: number): string {
  if (!mins || mins <= 0) return "—";
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return h > 0 ? `${h}h ${m}m` : `${m}m`;
}

function fmtTime(iso: string | null | undefined): string {
  if (!iso) return "—";
  try {
    const d = new Date(iso);
    if (isNaN(d.getTime())) return iso;
    return d.toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", hour12: true });
  } catch { return iso; }
}

// ─────────────────────────────────────────────────────────────────────────────
// COMPONENT
// ─────────────────────────────────────────────────────────────────────────────
const RoomReportPage: React.FC = () => {

  // ── Auth (read once — never use manual Authorization header;
  //    apiClient interceptor already attaches the fresher token) ──────────

  // ── Date filters ───────────────────────────────────────────────────────
  type DateMode = "today" | "yesterday" | "custom";
  const [dateMode,  setDateMode]  = useState<DateMode>("today");
  const [fromDate,  setFromDate]  = useState<string>(today());
  const [toDate,    setToDate]    = useState<string>(today());

  const effectiveDate = useMemo(() => fromDate, [fromDate]);

  const applyDateMode = (mode: DateMode) => {
    setPage(1);
    setDateMode(mode);
    if (mode === "today") {
      const t = today();
      setFromDate(t); setToDate(t);
    } else if (mode === "yesterday") {
      const y = yesterday();
      setFromDate(y); setToDate(y);
    }
    // custom: user sets from/to manually
  };

  // ── Location / Tower (shared hook) ───────────────────────────────────────
  const {
    locations, location, setLocation, loadingLocations,
    towers, tower, setTower, loadingTowers,
  } = useLocationTower();

  // ── Employee filter ────────────────────────────────────────────────────
  const [employeeName, setEmployeeName] = useState<string>("");
  const [employeeId,   setEmployeeId]   = useState<string>("");

  // ── Employee autocomplete ──────────────────────────────────────────────
  const [suggestions,      setSuggestions]      = useState<EmployeeSuggestion[]>([]);
  const [showSuggestions,  setShowSuggestions]  = useState(false);
  const [suggestLoading,   setSuggestLoading]   = useState(false);
  const [highlightIndex,   setHighlightIndex]   = useState(-1);

  const employeeBoxRef      = useRef<HTMLDivElement>(null);
  const suggestAbortRef     = useRef<AbortController | null>(null);
  const suggestDebounceRef  = useRef<ReturnType<typeof setTimeout> | null>(null);
  const suppressNextSearch  = useRef(false); // set true right after picking a suggestion

  // ── Shift config ───────────────────────────────────────────────────────
  const [shiftHours, setShiftHours] = useState<number>(12);

  // ── Pagination ─────────────────────────────────────────────────────────
  const [page,     setPage]     = useState<number>(1);
  const [pageSize, setPageSize] = useState<number>(DEFAULT_PAGE_SIZE);
  const [pageMeta, setPageMeta] = useState<PageMeta | null>(null);

  // ── Table data ─────────────────────────────────────────────────────────
  const [rows,       setRows]       = useState<RoomPunchSummary[]>([]);
  const [loading,    setLoading]    = useState(false);
  const [tableError, setTableError] = useState<string>("");

  // ── Download ───────────────────────────────────────────────────────────
  const [downloading,     setDownloading]     = useState(false);
  const [downloadFormat,  setDownloadFormat]  = useState<DownloadFormat>("pdf");

  // ── Abort controllers ──────────────────────────────────────────────────
  const reportAbortRef = useRef<AbortController | null>(null);

  // ══════════════════════════════════════════════════════════════════════
  // MAIN FIX — fetchReport
  //
  // FIX 1 (AUTH):  Never pass Authorization manually. The apiClient
  //   interceptor already does it with the freshest token. A manual header
  //   wins over the interceptor → stale token → 401 on room report.
  //
  // FIX 2 (ALL LOCATIONS): When location === "All" omit the param entirely.
  //   Sending location="All" as a string makes the backend's resolveLocParam
  //   treat it as a real location name, find no match, and return nothing.
  //
  // FIX 3 (PAGINATION): The table always requests a bounded server-side page.
  //   Full-data retrieval remains limited to the dedicated export endpoint.
  //
  // FIX 4 (DATE RANGE): Send fromDate+toDate when they differ; send
  //   single date param otherwise to match backend's resolveReportDateRange.
  // ══════════════════════════════════════════════════════════════════════
  const fetchReport = useCallback(
    async (opts: { userTriggered?: boolean; goToPage?: number; pageSizeOverride?: number } = {}) => {
      const { userTriggered = false, goToPage, pageSizeOverride } = opts;

      setLoading(true);
      setTableError("");

      reportAbortRef.current?.abort();
      const ctrl = new AbortController();
      reportAbortRef.current = ctrl;

      const targetPage = goToPage ?? page;
      const targetPageSize = pageSizeOverride ?? pageSize;

      try {
        const params: Record<string, string | number> = {
          page:       targetPage,
          size:       targetPageSize,
          shiftHours,
        };

        // FIX 2: omit location when "All" — backend returns all locations
        if (location !== "All") params.location = location;
        if (tower    !== "All") params.tower    = tower;

        // FIX 4: prefer date range when from ≠ to
        if (fromDate && toDate && fromDate !== toDate) {
          params.fromDate = fromDate;
          params.toDate   = toDate;
        } else {
          params.date = effectiveDate;
        }

        // Employee filter
        if (employeeId.trim()) {
          params.employeeId = employeeId.trim();
        } else if (employeeName.trim()) {
          params.name = employeeName.trim();
        }

        // FIX 1: Only Accept header — NO Authorization — interceptor handles auth
        const res = await baseApi.get("/roomreport", {
          params,
          headers: { Accept: "application/json" },
          signal:  ctrl.signal as AbortSignal,
        });

        if (ctrl.signal.aborted) return;

        // Handle both paginated and flat-array responses
        const data = res.data;
        let fetchedRows: RoomPunchSummary[] = [];
        let meta: PageMeta | null = null;

        if (Array.isArray(data)) {
          fetchedRows = data;
        } else if (Array.isArray(data?.content)) {
          // Spring Page<T> format
          fetchedRows = data.content;
          meta = {
            page:       data.number + 1,
            size:       data.size,
            totalItems: data.totalElements,
            totalPages: data.totalPages,
          };
        } else if (Array.isArray(data?.data)) {
          fetchedRows = data.data;
          if (data.meta) {
            meta = {
              page: Number(data.meta.currentPage ?? data.meta.page ?? targetPage),
              size: Number(data.meta.pageSize ?? data.meta.per_page ?? targetPageSize),
              totalItems: Number(data.meta.totalElements ?? data.meta.totalRecords ?? data.meta.total ?? fetchedRows.length),
              totalPages: Number(data.meta.totalPages ?? data.meta.total_pages ?? 1),
            };
          }
        }

        setRows(fetchedRows);
        setPageMeta(meta);
        setPage(meta?.page ?? targetPage);

        if (userTriggered) {
          showToast(
            fetchedRows.length === 0
              ? "No records found for the selected filters"
              : `Loaded ${fetchedRows.length} record${fetchedRows.length !== 1 ? "s" : ""}`,
            fetchedRows.length === 0 ? "info" : "success"
          );
        }
      } catch (err: unknown) {
        if ((err as { name?: string })?.name === "AbortError") return;
        if (ctrl.signal.aborted) return;
        const msg =
          (err as { response?: { data?: { error?: string; message?: string } } })
            ?.response?.data?.error ??
          (err as { response?: { data?: { error?: string; message?: string } } })
            ?.response?.data?.message ??
          (err as Error)?.message ??
          "Failed to load room report";
        setTableError(msg);
        if (userTriggered) showToast(msg, "error");
        setRows([]);
        setPageMeta(null);
      } finally {
        if (!ctrl.signal.aborted) setLoading(false);
      }
    },
     
    [page, pageSize, shiftHours, location, tower, fromDate, toDate, effectiveDate, employeeId, employeeName]
  );

  // Auto-fetch on mount
  useEffect(() => {
    fetchReport({ userTriggered: false });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Cleanup on unmount
  useEffect(() => () => {
    reportAbortRef.current?.abort();
    suggestAbortRef.current?.abort();
    if (suggestDebounceRef.current) clearTimeout(suggestDebounceRef.current);
  }, []);

  useEffect(() => {
    const handleScopeChange = () => {
      setPage(1);
      fetchReport({ userTriggered: false, goToPage: 1 });
    };
    window.addEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
    return () => window.removeEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
  }, [fetchReport]);

  // ══════════════════════════════════════════════════════════════════════
  // EMPLOYEE AUTOCOMPLETE (Issue 2 fix)
  //
  // Previously there was no suggestion list at all — just a plain text
  // input. This adds a debounced fetch-as-you-type dropdown.
  //
  // NOTE: `/employees/search` below is a best-guess endpoint path/param
  // name. Swap it for whatever your actual employee-search API uses if
  // it differs (mirror however `useLocationTower` calls its endpoint).
  // ══════════════════════════════════════════════════════════════════════
  useEffect(() => {
    if (suppressNextSearch.current) {
      // We just programmatically set employeeName from a selected suggestion —
      // don't immediately re-open the dropdown for that value.
      suppressNextSearch.current = false;
      return;
    }

    const q = employeeName.trim();

    if (suggestDebounceRef.current) clearTimeout(suggestDebounceRef.current);

    if (q.length < SUGGEST_MIN_CHARS) {
      setSuggestions([]);
      setShowSuggestions(false);
      setSuggestLoading(false);
      return;
    }

    suggestDebounceRef.current = setTimeout(async () => {
      suggestAbortRef.current?.abort();
      const ctrl = new AbortController();
      suggestAbortRef.current = ctrl;
      setSuggestLoading(true);

      try {
        const res = await baseApi.get("/employees/search", {
          params: { query: q },
          headers: { Accept: "application/json" },
          signal: ctrl.signal as AbortSignal,
        });

        if (ctrl.signal.aborted) return;

        const data = res.data;
        const list: EmployeeSuggestion[] = Array.isArray(data)
          ? data
          : Array.isArray(data?.data)
            ? data.data
            : Array.isArray(data?.content)
              ? data.content
              : [];

        setSuggestions(list);
        setShowSuggestions(list.length > 0);
        setHighlightIndex(-1);
      } catch (err: unknown) {
        if ((err as { name?: string })?.name === "AbortError") return;
        setSuggestions([]);
        setShowSuggestions(false);
      } finally {
        if (!ctrl.signal.aborted) setSuggestLoading(false);
      }
    }, SUGGEST_DEBOUNCE_MS);

    return () => {
      if (suggestDebounceRef.current) clearTimeout(suggestDebounceRef.current);
    };
  }, [employeeName]);

  // Close dropdown on outside click
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (employeeBoxRef.current && !employeeBoxRef.current.contains(e.target as Node)) {
        setShowSuggestions(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  const selectSuggestion = (s: EmployeeSuggestion) => {
    suppressNextSearch.current = true;
    setEmployeeName(s.name);
    setEmployeeId(s.employeeNo ?? "");
    setShowSuggestions(false);
    setSuggestions([]);
    setHighlightIndex(-1);
    fetchReport({ userTriggered: true, goToPage: 1 });
  };

  // ══════════════════════════════════════════════════════════════════════
  // DOWNLOAD — FIX: same params as fetchReport + format
  // FIX 3 applies here too: size=0 for full download
  // FIX 1 applies: no manual Authorization header
  // ══════════════════════════════════════════════════════════════════════
  const handleDownload = async () => {
    setDownloading(true);
    try {
      const params: Record<string, string | number | boolean> = {
        page:       1,
        size:       0,
        all:        true,
        shiftHours,
        format:     downloadFormat === "xlsx" ? "xlsx" : "pdf",
      };

      if (location !== "All") params.location = location;
      if (tower    !== "All") params.tower    = tower;

      if (fromDate && toDate && fromDate !== toDate) {
        params.fromDate = fromDate;
        params.toDate   = toDate;
      } else {
        params.date = effectiveDate;
      }

      if (employeeId.trim()) {
        params.employeeId = employeeId.trim();
      } else if (employeeName.trim()) {
        params.name = employeeName.trim();
      }

      // FIX 1: no Authorization header — interceptor handles it
      const res = await baseApi.get("/roomreport/download", {
        params,
        responseType: "blob",
        headers: { Accept: downloadFormat === "xlsx" ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "application/pdf" },
      });

      const contentDisposition = res.headers["content-disposition"] ?? "";
      const nameMatch = contentDisposition.match(/filename\*?=['"]?(?:UTF-8'')?([^;"'\n]+)/i);
      const filename  = nameMatch?.[1]
        ? decodeURIComponent(nameMatch[1])
        : `Room_Report_${location}_${effectiveDate}.${downloadFormat === "xlsx" ? "xlsx" : "pdf"}`;

      const url  = URL.createObjectURL(new Blob([res.data]));
      const link = document.createElement("a");
      link.href     = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      URL.revokeObjectURL(url);

      showToast("Download started", "success");
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { error?: string } } })?.response?.data?.error ??
        (err as Error)?.message ??
        "Download failed";
      showToast(msg, "error");
    } finally {
      setDownloading(false);
    }
  };

  // ── Pagination helpers ─────────────────────────────────────────────────
  const goToPage = (p: number) => {
    setPage(p);
    fetchReport({ userTriggered: false, goToPage: p });
  };

  const changePageSize = (nextPageSize: number) => {
    setPageSize(nextPageSize);
    setPage(1);
    fetchReport({ userTriggered: false, goToPage: 1, pageSizeOverride: nextPageSize });
  };

  // ── Derived stats ──────────────────────────────────────────────────────
  const dataRows    = useMemo(() => rows.filter(r => r.roomNo !== "TOTAL" && r.roomNo !== "EXPECTED (sum)"), [rows]);
  const totalRow    = useMemo(() => rows.find(r => r.roomNo === "TOTAL"),          [rows]);
  const expectedRow = useMemo(() => rows.find(r => r.roomNo === "EXPECTED (sum)"), [rows]);

  const statCards = [
    { label: "Employees",        value: new Set(dataRows.map(r => r.employeeNo).filter(Boolean)).size, icon: "ti-users",        color: "var(--info)", bg: "var(--info-transparent)" },
    { label: "Rooms Visited",    value: new Set(dataRows.map(r => r.roomNo).filter(Boolean)).size,     icon: "ti-door",         color: "var(--indigo)", bg: "var(--indigo-transparent)" },
    { label: "Total Punches",    value: totalRow?.allPunch    ?? dataRows.reduce((s, r) => s + (r.allPunch    ?? 0), 0), icon: "ti-fingerprint", color: "var(--info)", bg: "var(--info-transparent)" },
    { label: "Actual Pairs",     value: totalRow?.actualPunch ?? dataRows.reduce((s, r) => s + (r.actualPunch ?? 0), 0), icon: "ti-circle-check",color: "var(--success)", bg: "var(--success-transparent)" },
    { label: "Expected Slots",   value: expectedRow?.allPunch ?? 0,                                                       icon: "ti-calendar",    color: "var(--warning)", bg: "var(--warning-transparent)" },
    { label: "Total Time",       value: fmtMinutes(totalRow?.totalMinutes ?? dataRows.reduce((s, r) => s + (r.totalMinutes ?? 0), 0)), icon: "ti-clock", color: "var(--pink)", bg: "var(--pink-transparent)" },
  ];

  // ── Shared styles ──────────────────────────────────────────────────────
  const labelStyle: React.CSSProperties = {
    fontSize: 11, color: "var(--gray-500)", textTransform: "uppercase",
    letterSpacing: "0.5px", fontWeight: 600, marginBottom: 4, display: "block",
  };
  const inputStyle: React.CSSProperties = { borderRadius: 8, fontSize: 13 };

  // ══════════════════════════════════════════════════════════════════════
  return (
    <>
      <ToastContainer position="top-right" autoClose={2800} hideProgressBar={false} theme="colored" limit={1} newestOnTop />

      <div className="page-wrapper" id="main-content">
        <div className="content" style={{ padding: "28px 24px" }}>

          {/* ── Page Header ──────────────────────────────────────────────── */}
          <div className="d-flex flex-wrap justify-content-between align-items-center mb-4 gap-3">
            <div>
              <h4 className="mb-1 fw-bold d-flex align-items-center gap-2" style={{ color: "var(--heading-color)", fontSize: 20 }}>
                <span className="d-flex align-items-center justify-content-center rounded-3" style={{ width: 38, height: 38, background: "var(--indigo-transparent)" }}>
                  <i className="ti ti-door" style={{ fontSize: 20, color: "var(--indigo)" }} />
                </span>
                Room Report
              </h4>
              <p className="text-muted mb-0" style={{ fontSize: 13, marginLeft: 50 }}>
                Employee room visits, punch pairs and time-in-room summary
              </p>
            </div>

            {/* Download controls */}
            <div className="d-flex align-items-center gap-2 flex-wrap">
              <select
                className="form-select form-select-sm"
                style={{ ...inputStyle, width: 100 }}
                value={downloadFormat}
                onChange={e => setDownloadFormat(e.target.value as DownloadFormat)}
              >
                <option value="pdf">PDF</option>
                <option value="xlsx">Excel</option>
              </select>
              <button
                className="btn btn-sm btn-outline-secondary d-flex align-items-center gap-2"
                style={{ borderRadius: 8, fontWeight: 600 }}
                onClick={handleDownload}
                disabled={downloading || loading || rows.length === 0}
              >
                {downloading ? (
                  <><span className="spinner-border spinner-border-sm" /> Downloading…</>
                ) : (
                  <><i className={`ti ti-file-${downloadFormat === "pdf" ? "type-pdf" : "spreadsheet"}`} /> Download</>
                )}
              </button>
            </div>
          </div>

          {/* ── Filter Card ──────────────────────────────────────────────── */}
          <div className="card border-0 mb-4" style={{ borderRadius: 14, boxShadow: "0 2px 16px rgba(0,0,0,0.07)" }}>
            <div className="card-body py-3 px-4">
              <div className="row g-3 align-items-end">

                {/* Date mode chips */}
                <div className="col-12 col-lg-4">
                  <label style={labelStyle}>Date Range</label>
                  <div className="d-flex gap-2 flex-wrap">
                    {(["today", "yesterday", "custom"] as DateMode[]).map(m => (
                      <button
                        key={m}
                        type="button"
                        className="btn btn-sm"
                        style={{
                          borderRadius: 7, fontWeight: 600, fontSize: 12,
                          padding: "6px 14px",
                          background:   dateMode === m ? "var(--indigo)"  : "var(--gray-100)",
                          color:        dateMode === m ? "var(--white)"     : "var(--gray-600)",
                          border:       dateMode === m ? "1.5px solid var(--indigo)" : "1.5px solid var(--gray-200)",
                        }}
                        onClick={() => applyDateMode(m)}
                      >
                        {m.charAt(0).toUpperCase() + m.slice(1)}
                      </button>
                    ))}
                  </div>
                  {dateMode === "custom" ? (
                    <div className="d-flex align-items-center gap-2 mt-2">
                      <input
                        type="date"
                        className="form-control form-control-sm"
                        style={inputStyle}
                        value={fromDate}
                        max={today()}
                        onChange={e => { setFromDate(e.target.value); setPage(1); }}
                      />
                      <span className="text-muted" style={{ fontSize: 12 }}>→</span>
                      <input
                        type="date"
                        className="form-control form-control-sm"
                        style={inputStyle}
                        value={toDate}
                        min={fromDate}
                        max={today()}
                        onChange={e => { setToDate(e.target.value); setPage(1); }}
                      />
                    </div>
                  ) : (
                    <div className="mt-2">
                      <input
                        type="date"
                        className="form-control form-control-sm"
                        style={inputStyle}
                        value={fromDate}
                        max={today()}
                        onChange={e => { setFromDate(e.target.value); setToDate(e.target.value); setDateMode("custom"); setPage(1); }}
                      />
                    </div>
                  )}
                </div>

                {/* Location */}
                <div className="col-6 col-sm-4 col-lg-2">
                  <label style={labelStyle}>
                    Location
                    {loadingLocations && <span className="spinner-border spinner-border-sm ms-1" style={{ width: 10, height: 10 }} />}
                  </label>
                  <select
                    className="form-select form-select-sm"
                    style={inputStyle}
                    value={location}
                    onChange={e => { setLocation(e.target.value); setPage(1); }}
                    disabled={loadingLocations}
                  >
                    {locations.map(l => <option key={l} value={l}>{l}</option>)}
                  </select>
                </div>

                {/* Tower */}
                <div className="col-6 col-sm-4 col-lg-2">
                  <label style={labelStyle}>
                    Tower
                    {loadingTowers && <span className="spinner-border spinner-border-sm ms-1" style={{ width: 10, height: 10 }} />}
                  </label>
                  <select
                    className="form-select form-select-sm"
                    style={inputStyle}
                    value={tower}
                    onChange={e => { setTower(e.target.value); setPage(1); }}
                    disabled={loadingTowers}
                  >
                    {towers.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>

                {/* Employee (with autocomplete) */}
                <div className="col-12 col-sm-4 col-lg-2 position-relative" ref={employeeBoxRef}>
                  <label style={labelStyle}>Employee</label>
                  <div className="position-relative">
                    <input
                      type="text"
                      className="form-control form-control-sm"
                      style={inputStyle}
                      placeholder="Name or ID…"
                      value={employeeName}
                      autoComplete="off"
                      onChange={e => {
                        const v = e.target.value;
                        setEmployeeName(v);
                        setPage(1);
                        // If it looks like a numeric ID, also treat it as one.
                        setEmployeeId(/^\d+$/.test(v.trim()) ? v.trim() : "");
                      }}
                      onFocus={() => { if (suggestions.length > 0) setShowSuggestions(true); }}
                      onKeyDown={e => {
                        if (showSuggestions && suggestions.length > 0) {
                          if (e.key === "ArrowDown") {
                            e.preventDefault();
                            setHighlightIndex(i => Math.min(i + 1, suggestions.length - 1));
                            return;
                          }
                          if (e.key === "ArrowUp") {
                            e.preventDefault();
                            setHighlightIndex(i => Math.max(i - 1, 0));
                            return;
                          }
                          if (e.key === "Enter" && highlightIndex >= 0) {
                            e.preventDefault();
                            selectSuggestion(suggestions[highlightIndex]);
                            return;
                          }
                          if (e.key === "Escape") {
                            setShowSuggestions(false);
                            return;
                          }
                        }
                        if (e.key === "Enter") fetchReport({ userTriggered: true, goToPage: 1 });
                      }}
                    />
                    {suggestLoading && (
                      <span
                        className="spinner-border spinner-border-sm position-absolute"
                        style={{ width: 12, height: 12, right: 10, top: 9, color: "var(--indigo)" }}
                      />
                    )}

                    {showSuggestions && (
                      <div
                        className="shadow-sm"
                        style={{
                          position: "absolute", zIndex: 30, top: "100%", left: 0, right: 0,
                          background: "var(--white)", border: "1px solid var(--gray-200)", borderRadius: 8,
                          marginTop: 4, maxHeight: 220, overflowY: "auto",
                        }}
                      >
                        {suggestions.length === 0 ? (
                          <div className="px-3 py-2 text-muted" style={{ fontSize: 12 }}>No matches</div>
                        ) : (
                          suggestions.map((s, i) => (
                            <div
                              key={`${s.employeeNo}-${i}`}
                              className="px-3 py-2"
                              style={{
                                fontSize: 13, cursor: "pointer",
                                background: i === highlightIndex ? "var(--indigo-transparent)" : "var(--white)",
                              }}
                              // onMouseDown (not onClick) fires before the input's
                              // onBlur, which is what actually made the old/naive
                              // version of this dropdown feel "broken" — blur closes
                              // the list before a click event has a chance to land.
                              onMouseDown={e => { e.preventDefault(); selectSuggestion(s); }}
                              onMouseEnter={() => setHighlightIndex(i)}
                            >
                              <div style={{ fontWeight: 600, color: "var(--heading-color)" }}>{s.name}</div>
                              <div className="text-muted" style={{ fontSize: 11 }}>
                                {s.employeeNo}{s.designation ? ` · ${s.designation}` : ""}
                              </div>
                            </div>
                          ))
                        )}
                      </div>
                    )}
                  </div>
                </div>

                {/* Shift hours */}
                <div className="col-6 col-sm-4 col-lg-1">
                  <label style={labelStyle}>Shift Hrs</label>
                  <select
                    className="form-select form-select-sm"
                    style={inputStyle}
                    value={shiftHours}
                    onChange={e => { setShiftHours(Number(e.target.value)); setPage(1); }}
                  >
                    {[8, 10, 12, 24].map(h => <option key={h} value={h}>{h}h</option>)}
                  </select>
                </div>

                {/* Actions */}
                <div className="col-12 col-sm-auto d-flex gap-2 align-items-end flex-wrap">
                  <button
                    className="btn btn-sm d-flex align-items-center gap-2"
                    style={{
                      borderRadius: 8, fontWeight: 600, padding: "8px 20px",
                      background: "var(--indigo)", color: "var(--white)", border: "none",
                      minWidth: 130,
                    }}
                    onClick={() => fetchReport({ userTriggered: true, goToPage: 1 })}
                    disabled={loading}
                  >
                    {loading ? (
                      <><span className="spinner-border spinner-border-sm" role="status" /> Loading…</>
                    ) : (
                      <><i className="ti ti-refresh" /> Get Report</>
                    )}
                  </button>
                </div>

              </div>
            </div>
          </div>

          {/* ── Stat Cards ───────────────────────────────────────────────── */}
          <div className="row g-3 mb-4">
            {statCards.map((s, i) => (
              <div key={i} className="col-6 col-md-4 col-xl-2">
                <div className="card border-0 h-100" style={{ borderRadius: 12, boxShadow: "0 1px 8px rgba(0,0,0,0.06)" }}>
                  <div className="card-body d-flex align-items-center gap-3 py-3 px-3">
                    <div className="rounded-3 d-flex align-items-center justify-content-center flex-shrink-0" style={{ width: 42, height: 42, background: s.bg }}>
                      <i className={`ti ${s.icon}`} style={{ fontSize: 19, color: s.color }} />
                    </div>
                    <div style={{ minWidth: 0 }}>
                      <div className="fw-bold" style={{ fontSize: 20, color: s.color, lineHeight: 1.1 }}>{s.value}</div>
                      <div className="text-muted text-truncate" style={{ fontSize: 11 }}>{s.label}</div>
                    </div>
                  </div>
                </div>
              </div>
            ))}
          </div>

          {/* ── Table ────────────────────────────────────────────────────── */}
          <div className="card border-0" style={{ borderRadius: 14, boxShadow: "0 2px 16px rgba(0,0,0,0.07)" }}>
            <div
              className="card-header bg-white border-bottom d-flex flex-wrap justify-content-between align-items-center gap-2 py-3 px-4"
              style={{ borderRadius: "14px 14px 0 0" }}
            >
              <div className="d-flex align-items-center gap-2">
                <i className="ti ti-table text-primary" style={{ fontSize: 16 }} />
                <span className="fw-semibold" style={{ fontSize: 14 }}>Room Punch Summary</span>
                <span className="badge" style={{ background: "var(--gray-100)", color: "var(--gray-600)", fontSize: 11 }}>{dataRows.length}</span>
              </div>
              <small className="text-muted" style={{ fontSize: 12 }}>
                {location !== "All" ? `Location: ${location}` : "All Locations"}
                {tower !== "All" ? ` · Tower: ${tower}` : ""}
                {" · "}
                {fromDate === toDate ? fromDate : `${fromDate} → ${toDate}`}
              </small>
            </div>

            {tableError && (
              <div className="alert alert-danger m-3 mb-0 py-2 d-flex align-items-center gap-2" style={{ borderRadius: 8, fontSize: 13 }}>
                <i className="ti ti-alert-circle flex-shrink-0" />
                <span>{tableError}</span>
              </div>
            )}

            <div className="table-responsive">
              <table className="table table-hover align-middle mb-0" style={{ fontSize: 13 }}>
                <thead style={{ background: "var(--gray-100)" }}>
                  <tr>
                    {[
                      { label: "#",            w: 50  },
                      { label: "Emp No",       w: 90  },
                      { label: "Name",         w: 160 },
                      { label: "Designation",  w: 150 },
                      { label: "Room",         w: 80  },
                      { label: "Location",     w: 90  },
                      { label: "In Time",      w: 100 },
                      { label: "Out Time",     w: 100 },
                      { label: "Duration",     w: 90  },
                      { label: "Punches",      w: 80  },
                      { label: "Pairs",        w: 70  },
                      { label: "Expected",     w: 80  },
                    ].map(h => (
                      <th
                        key={h.label}
                        className="py-3 fw-semibold border-0"
                        style={{
                          fontSize: 10, textTransform: "uppercase", letterSpacing: "0.6px",
                          color: "var(--gray-500)", width: h.w,
                          paddingLeft: h.label === "#" ? 20 : undefined,
                        }}
                      >
                        {h.label}
                      </th>
                    ))}
                  </tr>
                </thead>

                <tbody>
                  {loading ? (
                    <tr>
                      <td colSpan={12} className="text-center py-5">
                        <div className="spinner-border mb-2" style={{ width: 28, height: 28, color: "var(--indigo)" }} />
                        <div className="text-muted" style={{ fontSize: 13 }}>Loading room report…</div>
                      </td>
                    </tr>
                  ) : dataRows.length === 0 ? (
                    <tr>
                      <td colSpan={12} className="text-center py-5">
                        <i className="ti ti-door-off d-block mb-2" style={{ fontSize: 38, color: "var(--gray-400)" }} />
                        <div className="text-muted" style={{ fontSize: 14 }}>No room punch data found</div>
                        <div className="text-muted mt-1" style={{ fontSize: 12 }}>
                          Try adjusting the date, location, or employee filter
                        </div>
                      </td>
                    </tr>
                  ) : (
                    <>
                      {dataRows.map((row, i) => {
                        const isTotal    = row.roomNo === "TOTAL";
                        const isExpected = row.roomNo === "EXPECTED (sum)";
                        const isMeta     = isTotal || isExpected;
                        const duration   = fmtMinutes(row.totalMinutes ?? 0);
                        const hasOut     = !!row.lastPunchDevice && row.lastPunchDevice !== row.firstPunchDevice;

                        return (
                          <tr
                            key={`${row.employeeNo}-${row.roomNo}-${i}`}
                            style={{
                              borderBottom: "1px solid var(--gray-100)",
                              background: isMeta ? "var(--gray-100)" : undefined,
                            }}
                          >
                            <td className="text-muted" style={{ paddingLeft: 20, fontWeight: isMeta ? 700 : 400 }}>
                              {isMeta ? "" : row.sNo}
                            </td>
                            <td style={{ fontWeight: 500, color: "var(--heading-color)" }}>
                              {row.employeeNo ?? "—"}
                            </td>
                            <td style={{ color: "var(--heading-color)", fontWeight: isMeta ? 700 : 400 }}>
                              {isMeta ? row.roomNo : (row.name || "—")}
                            </td>
                            <td className="text-muted" style={{ fontSize: 12 }}>
                              {isMeta ? "" : (row.designation || "—")}
                            </td>
                            <td>
                              {!isMeta && (
                                <span
                                  className="badge rounded-pill px-2"
                                  style={{ background: "var(--indigo-transparent)", color: "var(--indigo)", fontSize: 11, fontWeight: 600 }}
                                >
                                  {row.roomNo || "—"}
                                </span>
                              )}
                            </td>
                            <td className="text-muted" style={{ fontSize: 12 }}>
                              {isMeta ? "" : (row.location || location !== "All" ? location : "—")}
                            </td>
                            <td style={{ fontVariantNumeric: "tabular-nums", fontSize: 12 }}>
                              {isMeta ? "" : fmtTime(row.firstPunchDevice)}
                            </td>
                            <td style={{ fontVariantNumeric: "tabular-nums", fontSize: 12 }}>
                              {isMeta ? "" : (hasOut ? fmtTime(row.lastPunchDevice) : <span className="text-muted">—</span>)}
                            </td>
                            <td>
                              {isMeta ? (
                                isTotal ? (
                                  <span className="fw-bold" style={{ color: "var(--indigo)" }}>{fmtMinutes(row.totalMinutes ?? 0)}</span>
                                ) : ""
                              ) : (
                                <span
                                  style={{
                                    fontSize: 12, fontWeight: 600,
                                    color: (row.totalMinutes ?? 0) > 0 ? "var(--success)" : "var(--gray-400)",
                                  }}
                                >
                                  {duration}
                                </span>
                              )}
                            </td>
                            <td className="text-center">
                              {(row.allPunch ?? 0) > 0 ? (
                                <span
                                  className="badge"
                                  style={{
                                    background: "var(--info-transparent)", color: "var(--info)",
                                    fontSize: 12, fontWeight: 600, minWidth: 28,
                                  }}
                                >
                                  {row.allPunch}
                                </span>
                              ) : (
                                <span className="text-muted" style={{ fontSize: 12 }}>—</span>
                              )}
                            </td>
                            <td className="text-center">
                              {(row.actualPunch ?? 0) > 0 ? (
                                <span
                                  className="badge"
                                  style={{
                                    background: "var(--success-transparent)", color: "var(--success)",
                                    fontSize: 12, fontWeight: 600, minWidth: 28,
                                  }}
                                >
                                  {row.actualPunch}
                                </span>
                              ) : (
                                <span className="text-muted" style={{ fontSize: 12 }}>—</span>
                              )}
                            </td>
                            <td className="text-center">
                              {(row.expectedPunch ?? 0) > 0 ? (
                                <span
                                  className="badge"
                                  style={{
                                    background: "var(--warning-transparent)", color: "var(--warning)",
                                    fontSize: 12, fontWeight: 600, minWidth: 28,
                                  }}
                                >
                                  {row.expectedPunch}
                                </span>
                              ) : (
                                <span className="text-muted" style={{ fontSize: 12 }}>—</span>
                              )}
                            </td>
                          </tr>
                        );
                      })}

                      {/* Inline TOTAL row if backend didn't include it */}
                      {!totalRow && dataRows.length > 0 && (
                        <tr style={{ background: "var(--gray-100)", borderTop: "2px solid var(--gray-200)" }}>
                          <td colSpan={2} style={{ paddingLeft: 20 }} />
                          <td className="fw-bold" style={{ color: "var(--heading-color)" }}>TOTAL</td>
                          <td colSpan={5} />
                          <td className="fw-bold" style={{ color: "var(--indigo)" }}>
                            {fmtMinutes(dataRows.reduce((s, r) => s + (r.totalMinutes ?? 0), 0))}
                          </td>
                          <td className="text-center fw-bold" style={{ color: "var(--info)" }}>
                            {dataRows.reduce((s, r) => s + (r.allPunch ?? 0), 0)}
                          </td>
                          <td className="text-center fw-bold" style={{ color: "var(--success)" }}>
                            {dataRows.reduce((s, r) => s + (r.actualPunch ?? 0), 0)}
                          </td>
                          <td />
                        </tr>
                      )}
                    </>
                  )}
                </tbody>
              </table>
            </div>

            {pageMeta && pageMeta.totalItems > 0 && (
              <div
                className="card-footer bg-white px-4 py-3"
                style={{ borderRadius: "0 0 14px 14px" }}
              >
                <ReportPagination
                  page={pageMeta.page}
                  totalPages={pageMeta.totalPages}
                  total={pageMeta.totalItems}
                  pageSize={pageMeta.size}
                  loading={loading}
                  onPageChange={goToPage}
                  pageSizeOptions={PAGE_SIZE_OPTIONS}
                  onPageSizeChange={changePageSize}
                  previousLabel="Previous"
                  nextLabel="Next"
                />
              </div>
            )}
          </div>

          {/* ── Report updated timestamp ──────────────────────────────────── */}
          {dataRows.length > 0 && dataRows[0]?.reportUpdatedAt && (
            <p className="text-muted mt-2 mb-0" style={{ fontSize: 11, textAlign: "right" }}>
              <i className="ti ti-clock me-1" />
              Report updated: {fmtTime(dataRows[0].reportUpdatedAt)}
            </p>
          )}

        </div>
        <CommonFooter />
      </div>
    </>
  );
};

export default RoomReportPage;

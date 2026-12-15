// src/pages/reports/DesignationRoomReportPage.tsx
import React, {
  useCallback, useEffect, useRef, useState,
} from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower }    from '../../../hooks/useLocationTower';
import {
  fetchDesignationList,
  fetchDesignationReport,
  fetchDesignationEmployeeSearch,
  downloadDesignationReport,
  type DesignationRoomRow,
  type DesignationRoomMeta,
  type DesignationEmployeeSuggestion,
} from '../../../service/adminApi';
import {
  DateRangePicker,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconDownload, IconMapPin, IconRefresh, IconSearch, IconUser, ReportPagination } from '../../../components/report-shared';

const IconBadge = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <rect x="2" y="4" width="20" height="16" rx="2"/><path d="M8 2v4M16 2v4"/>
  </svg>
);

// ── visitStatus badge ──────────────────────────────────────────
const VisitStatusBadge: React.FC<{ status: string }> = ({ status }) => {
  let bg: string, color: string, border: string;

  if (status === 'Met') {
    bg = 'var(--rpt-success-bg)'; color = 'var(--rpt-success)'; border = 'var(--rpt-success)';
  } else if (status === 'Not Visited') {
    bg = 'var(--rpt-surface-2)'; color = 'var(--rpt-text-muted)'; border = 'var(--rpt-border)';
  } else {
    // "Short by N visit(s)"
    bg = 'var(--rpt-danger-bg)'; color = 'var(--rpt-danger)'; border = 'var(--rpt-danger)';
  }

  return (
    <span style={{
      display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
      padding: '2px 10px', borderRadius: 5, fontSize: 11, fontWeight: 700,
      background: bg, color, border: `1px solid ${border}`,
      whiteSpace: 'nowrap',
    }}>
      {status}
    </span>
  );
};

// ── Page size (server-side pagination, same default as backend) ─
const PAGE_SIZE = 15;

// ══════════════════════════════════════════════════════════════
const DesignationRoomReportPage: React.FC = () => {

  // location hook — same as all other report pages
  const { locations, location, setLocation, loadingLocations } = useLocationTower();

  // filters
  const [dateRange,    setDateRange]    = useState<DateRange>(() => initDateRange('today'));
  const [designations, setDesignations] = useState<string[]>([]);          // dropdown options
  const [designation,  setDesignation]  = useState<string>('All');         // selected designation
  const [employeeId,   setEmployeeId]   = useState<string>('');            // selected employee id
  const [employeeName, setEmployeeName] = useState<string>('');            // display name
  const [searchQ,      setSearchQ]      = useState<string>('');            // live typeahead query
  const [suggestions,  setSuggestions]  = useState<DesignationEmployeeSuggestion[]>([]);
  const [showSuggest,  setShowSuggest]  = useState(false);

  // report data
  const [rows,      setRows]      = useState<DesignationRoomRow[]>([]);
  const [meta,      setMeta]      = useState<DesignationRoomMeta>({ total: 0, page: 1, per_page: PAGE_SIZE, total_pages: 0 });
  const [page,      setPage]      = useState(1);
  const [loading,   setLoading]   = useState(false);
  const [dlLoading, setDlLoading] = useState(false);
  const [error,     setError]     = useState('');
  const [pageFlash, setPageFlash] = useState(false);

  const abortRef        = useRef<AbortController | null>(null);
  const searchAbortRef  = useRef<AbortController | null>(null);
  const suggestRef      = useRef<HTMLDivElement | null>(null);
  const dateRangeRef    = useRef(dateRange);
  const locationRef     = useRef(location);
  const designationRef  = useRef(designation);
  const employeeIdRef   = useRef(employeeId);
  useEffect(() => { dateRangeRef.current   = dateRange;   }, [dateRange]);
  useEffect(() => { locationRef.current    = location;    }, [location]);
  useEffect(() => { designationRef.current  = designation;  }, [designation]);
  useEffect(() => { employeeIdRef.current   = employeeId;   }, [employeeId]);

  // ── 1. Load designation dropdown list once on mount ──────────
  useEffect(() => {
    fetchDesignationList()
      .then((list) => setDesignations(['All', ...list]))
      .catch(() => setDesignations(['All']));
  }, []);

  // ── 2. Close suggestion dropdown on outside click ────────────
  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (suggestRef.current && !suggestRef.current.contains(e.target as Node)) {
        setShowSuggest(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  // ── 3. Employee typeahead (API 4) ─────────────────────────────
  useEffect(() => {
    if (!searchQ.trim()) { setSuggestions([]); setShowSuggest(false); return; }

    if (searchAbortRef.current) searchAbortRef.current.abort();
    const ctrl = new AbortController();
    searchAbortRef.current = ctrl;

    const timer = setTimeout(() => {
      fetchDesignationEmployeeSearch(
        searchQ,
        location !== 'All' ? location : undefined,
        designation !== 'All' ? designation : undefined,
        ctrl.signal,
      )
        .then((list) => { setSuggestions(list); setShowSuggest(list.length > 0); })
        .catch(() => {});
    }, 250); // 250ms debounce

    return () => { clearTimeout(timer); ctrl.abort(); };
  }, [searchQ, location, designation]);

  // ── 4. Load report (API 2) ────────────────────────────────────
  const loadReport = useCallback(async (targetPage = 1) => {
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    const dr    = dateRangeRef.current;
    const loc   = locationRef.current;
    const desig = designationRef.current;
    const empId = employeeIdRef.current;

    setLoading(true);
    setError('');
    try {
      const res = await fetchDesignationReport({
        fromDate:    dr.fromDate,
        toDate:      dr.toDate,
        date:        dr.date,
        location:    loc   !== 'All' ? loc   : undefined,
        designation: desig !== 'All' ? desig : undefined,
        employeeId:  empId || undefined,
        page:        targetPage,
        size:        PAGE_SIZE,
        signal:      ctrl.signal,
      });

      if (ctrl.signal.aborted) return;

      setRows(res.data ?? []);
      setMeta(res.meta ?? { total: 0, page: targetPage, per_page: PAGE_SIZE, total_pages: 0 });
      setPage(targetPage);

      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);

      if ((res.data ?? []).length === 0) {
        // No toast for empty data — empty state shown in table
      }
    } catch (err: any) {
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      const msg = err?.response?.data?.message ?? err?.message ?? 'Failed to load report';
      setError(msg);
      setRows([]);
      showToast(msg, 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  }, []); // intentionally empty — reads from refs

  // Auto-load when filters change
  useEffect(() => {
    loadReport(1);
    return () => { abortRef.current?.abort(); };
  }, [dateRange, location, designation, employeeId]); // eslint-disable-line

  // ── 5. Download PDF (API 3) ───────────────────────────────────
  const handleDownload = async () => {
    if (rows.length === 0) return;
    setDlLoading(true);
    try {
      const dr    = dateRangeRef.current;
      const loc   = locationRef.current;
      const desig = designationRef.current;
      const empId = employeeIdRef.current;
      const res = await downloadDesignationReport({
        fromDate:    dr.fromDate,
        toDate:      dr.toDate,
        date:        dr.date,
        location:    loc     !== 'All' ? loc     : undefined,
        designation: desig   !== 'All' ? desig   : undefined,
        employeeId:  empId   || undefined,
      });

 const contentType = String(res.headers['content-type'] ?? '');

if (contentType.includes('application/json')) {
  const text = await (res.data as Blob).text();
  throw new Error(JSON.parse(text).message ?? 'Server error');
}

      const safeLoc   = (loc   || 'All').replace(/[^a-zA-Z0-9_-]/g, '');
      const safeDesig = (desig || 'All').replace(/[^a-zA-Z0-9_-]/g, '');
      const url       = URL.createObjectURL(new Blob([res.data], { type: contentType }));
      const a         = Object.assign(document.createElement('a'), {
        href:     url,
        download: `Designation_Room_Report_${safeDesig}_${safeLoc}_${dr.date}.pdf`,
      });
      document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch (err: any) {
      showToast(err?.message ?? 'Download failed. Please try again.', 'error');
    } finally {
      setDlLoading(false);
    }
  };

  // ── Helpers ───────────────────────────────────────────────────
  const goToPage = (p: number) => {
    if (p < 1 || p > meta.total_pages || loading) return;
    loadReport(p);
  };

  const selectEmployee = (s: DesignationEmployeeSuggestion) => {
    setEmployeeId(s.employeeId);
    setEmployeeName(s.employeeName);
    setSearchQ(s.employeeName);
    setShowSuggest(false);
  };

  const clearEmployee = () => {
    setEmployeeId('');
    setEmployeeName('');
    setSearchQ('');
    setSuggestions([]);
    setShowSuggest(false);
  };

  const dateLabel = dateRange.mode === 'custom' && dateRange.fromDate !== dateRange.toDate
    ? `${dateRange.fromDate} → ${dateRange.toDate}`
    : dateRange.date;

  // ── Render ────────────────────────────────────────────────────
  return (
    <div className="page-wrapper">
    
      <div className="content">

        {/* ── Page Header ─────────────────────────────────────── */}
        <div className="report-page-header">
          <h4>Designation Room Report</h4>
          <div className="actions">
            <button
              className="btn btn-outline-secondary btn-sm"
              onClick={() => loadReport(page)}
              disabled={loading}
            >
              <IconRefresh /> Refresh
            </button>
            <button
              className="btn btn-success btn-sm"
              onClick={handleDownload}
              disabled={dlLoading || loading || rows.length === 0}
            >
              {dlLoading
                ? <><span className="btn-spinner" /> Preparing…</>
                : <><IconDownload /> Download PDF</>}
            </button>
          </div>
        </div>

        {/* ── Filters ─────────────────────────────────────────── */}
        <div className="report-filters">
          <div className="card-body">
            <div className="row g-3 align-items-end">

              {/* Date */}
              <div className="col-12">
                <label className="form-label">Date</label>
                <DateRangePicker value={dateRange} onChange={setDateRange} />
              </div>

              {/* Location */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label">
                  <IconMapPin /> Location
                  {loadingLocations && (
                    <span className="spinner-border spinner-border-sm ms-1" />
                  )}
                </label>
                <select
                  className="form-select"
                  value={location}
                  onChange={(e) => setLocation(e.target.value)}
                  disabled={loadingLocations}
                >
                  {locations.map((loc) => (
                    <option key={loc} value={loc}>{loc}</option>
                  ))}
                </select>
              </div>

              {/* Designation filter (API 1 powers this dropdown) */}
              <div className="col-md-3 col-sm-6">
                <label className="form-label">
                  <IconBadge /> Designation
                </label>
                <select
                  className="form-select"
                  value={designation}
                  onChange={(e) => { setDesignation(e.target.value); clearEmployee(); }}
                >
                  {designations.map((d) => (
                    <option key={d} value={d}>{d}</option>
                  ))}
                </select>
              </div>

              {/* Employee search (API 4) */}
              <div className="col-md-3 col-sm-6" ref={suggestRef} style={{ position: 'relative' }}>
                <label className="form-label">
                  <IconUser /> Employee
                  {employeeId && (
                    <span
                      className="dsr-clear-btn"
                      title="Clear employee filter"
                      onClick={clearEmployee}
                    >
                      ✕
                    </span>
                  )}
                </label>
                <div className="input-group input-group-sm">
                  <span className="input-group-text"><IconSearch /></span>
                  <input
                    type="text"
                    className="form-control"
                    placeholder={
                      designation !== 'All'
                        ? `Search ${designation}…`
                        : 'Search employee name…'
                    }
                    value={searchQ}
                    onChange={(e) => {
                      setSearchQ(e.target.value);
                      if (!e.target.value) clearEmployee();
                    }}
                    onFocus={() => suggestions.length > 0 && setShowSuggest(true)}
                    autoComplete="off"
                  />
                </div>

                {/* Suggestion dropdown */}
                {showSuggest && suggestions.length > 0 && (
                  <div className="dsr-suggest-list">
                    {suggestions.map((s) => (
                      <div
                        key={s.employeeId}
                        className="dsr-suggest-item"
                        onMouseDown={() => selectEmployee(s)}
                      >
                        <span className="dsr-suggest-name">{s.employeeName}</span>
                        <span className="dsr-suggest-meta">
                          {s.employeeId}
                          {s.designation ? ` · ${s.designation}` : ''}
                          {s.location    ? ` · ${s.location}`    : ''}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>

            </div>
          </div>
        </div>

        {/* ── Active filter summary pills ──────────────────────── */}
        {(designation !== 'All' || employeeId) && (
          <div className="dsr-filter-pills">
            {designation !== 'All' && (
              <span className="dsr-pill">
                Designation: <strong>{designation}</strong>
                <span onClick={() => { setDesignation('All'); clearEmployee(); }}>✕</span>
              </span>
            )}
            {employeeId && (
              <span className="dsr-pill">
                Employee: <strong>{employeeName}</strong>
                <span onClick={clearEmployee}>✕</span>
              </span>
            )}
          </div>
        )}

        {/* ── Table Card ───────────────────────────────────────── */}
        <div className="card">
          <div className="report-card-header">
            <h5>Designation Room Report</h5>
            <small>
              {location} &nbsp;·&nbsp; {dateLabel}
              {designation !== 'All' && <>&nbsp;·&nbsp; {designation}</>}
              {meta.total > 0 && <>&nbsp;·&nbsp; {meta.total} records</>}
            </small>
          </div>

          <div className="card-body">
            {error && <div className="alert alert-danger">{error}</div>}

            <div className={`rpt-table-wrap table-responsive ${pageFlash ? 'rpt-page-flash' : ''}`}>
              <table className="report-table">
                <thead>
                  <tr>
                    <th className="text-center report-col-sno">S.No</th>
                    <th>Designation</th>
                    <th style={{ width: 110 }}>Emp Code</th>
                    <th>Name</th>
                    <th style={{ width: 90 }}>Room</th>
                    <th style={{ width: 70 }}>Tower</th>
                    <th className="text-center" style={{ width: 90 }}>Visits Made</th>
                    <th className="text-center" style={{ width: 90 }}>Expected</th>
                    <th className="text-center" style={{ width: 90 }}>Missing</th>
                    <th className="text-center" style={{ width: 90 }}>First Entry</th>
                    <th className="text-center" style={{ width: 90 }}>Last Entry</th>
                    <th className="text-center" style={{ width: 160 }}>Visit Status</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 8 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 12 }).map((__, j) => (
                            <td key={j}>&nbsp;</td>
                          ))}
                        </tr>
                      ))
                    : rows.map((r, idx) => {
                        const isMissing  = (r.missingPunch ?? 0) > 0;
                        const isNotVisit = r.visitStatus === 'Not Visited';
                        return (
                          <tr
                            key={`${r.employeeId}-${r.roomNumber}-${idx}`}
                            className={isMissing ? 'dsr-row-warn' : isNotVisit ? 'dsr-row-muted' : ''}
                          >
                            <td className="text-center rpt-num">{r.sNo ?? (page - 1) * PAGE_SIZE + idx + 1}</td>
                            <td style={{ fontSize: 12.5, color: 'var(--rpt-text-secondary)' }}>{r.designation ?? '—'}</td>
                            <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>{r.employeeId ?? '—'}</td>
                            <td style={{ fontWeight: 500 }}>{r.employeeName ?? '—'}</td>
                            <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>{r.roomNumber ?? '—'}</td>
                            <td className="text-center">{r.tower ?? '—'}</td>
                            <td className="text-center rpt-num">{r.punchCount ?? 0}</td>
                            <td className="text-center rpt-num">{r.expectedPunch ?? 0}</td>
                            <td className="text-center">
                              {(r.missingPunch ?? 0) > 0
                                ? <span className="dsr-missing-num">{r.missingPunch}</span>
                                : <span className="dsr-zero">0</span>}
                            </td>
                            <td className="text-center" style={{ fontSize: 12, fontFamily: 'var(--rpt-mono)' }}>{r.firstPunch || '—'}</td>
                            <td className="text-center" style={{ fontSize: 12, fontFamily: 'var(--rpt-mono)' }}>{r.lastPunch  || '—'}</td>
                            <td className="text-center">
                              <VisitStatusBadge status={r.visitStatus ?? '—'} />
                            </td>
                          </tr>
                        );
                      })
                  }

                  {!loading && rows.length === 0 && (
                    <tr>
                      <td colSpan={12}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <path d="M3 2h13l4 4v17H3z"/><path d="M7 8h8M7 12h8M7 16h5"/>
                          </svg>
                          <p>
                            No designation room data for{' '}
                            <strong>{designation !== 'All' ? designation : 'all designations'}</strong>{' '}
                            at <strong>{location}</strong> on <strong>{dateLabel}</strong>
                          </p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>

                {/* Totals footer row */}
                {rows.length > 0 && (
                  <tfoot>
                    <tr className="tfoot-total">
                      <td colSpan={6} style={{ textAlign: 'right', paddingRight: 16 }}>
                        Page Total
                      </td>
                      <td className="text-center">
                        {rows.reduce((n, r) => n + (r.punchCount   ?? 0), 0)}
                      </td>
                      <td className="text-center">
                        {rows.reduce((n, r) => n + (r.expectedPunch ?? 0), 0)}
                      </td>
                      <td className="text-center">
                        {rows.reduce((n, r) => n + (r.missingPunch  ?? 0), 0)}
                      </td>
                      <td colSpan={3} />
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>

            {/* ── Pagination (server-side) ───────────────────── */}
            {meta.total_pages > 1 && (
              <ReportPagination
                page={page}
                totalPages={meta.total_pages}
                total={meta.total}
                pageSize={PAGE_SIZE}
                loading={loading}
                onPageChange={goToPage}
              />
            )}
          </div>
        </div>

      </div>

      <ToastContainer position="top-right" autoClose={2800} theme="colored" />
    </div>
  );
};

export default DesignationRoomReportPage;
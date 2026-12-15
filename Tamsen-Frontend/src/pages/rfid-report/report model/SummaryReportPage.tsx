// src/pages/reports/SummaryReportPage.tsx
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import {
  fetchSummaryReport,
  downloadSummaryReport,
  fetchEmployeeSuggestions,
} from '../../../service/adminApi';
import { useLocationTower } from '../../../hooks/useLocationTower';
import { type EmployeeSuggestion } from '../../../service/adminApi';
import {
  DateRangePicker,
  DATE_RANGE_CSS,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconCalendar, IconMapPin, IconUser, IconDownload, IconRefresh, IconFileText,  } from '../../../components/report-shared';

const FORMATS   = ['pdf', 'csv', 'excel'] as const;
const PAGE_SIZE = 15;

const debounce = <T extends (...args: any[]) => void>(fn: T, ms = 300) => {
  let t: ReturnType<typeof setTimeout> | null = null;
  return (...args: Parameters<T>) => {
    if (t) clearTimeout(t);
    t = setTimeout(() => fn(...args), ms);
  };
};

const SummaryReportPage: React.FC = () => {
  const { locations, location, setLocation, loadingLocations } = useLocationTower();

  const [dateRange, setDateRange] = useState<DateRange>(() => initDateRange('today'));
  const [employeeName, setEmpName] = useState('');
  const [selectedEmpId, setSelectedId] = useState<string | null>(null);
  const [rows,     setRows]     = useState<any[]>([]);
  const [meta,     setMeta]     = useState<any>(null);
  const [page,     setPage]     = useState(1);
  const [loading,  setLoading]  = useState(false);
  const [dlFormat, setDlFormat] = useState<typeof FORMATS[number]>('pdf');
  const [dlLoading,setDlLoading]= useState(false);
  const [pageFlash,setPageFlash]= useState(false);
  const [suggestions, setSugg]  = useState<EmployeeSuggestion[]>([]);
  const [showSugg, setShowSugg] = useState(false);
  const [hlIdx,    setHlIdx]    = useState(-1);

  const abortRef     = useRef<AbortController | null>(null);
  const suggestAbort = useRef<AbortController | null>(null);
  const wrapperRef   = useRef<HTMLDivElement | null>(null);
  const inputRef     = useRef<HTMLInputElement | null>(null);

  // ── Stable refs — ALWAYS current, never stale in callbacks ──
  const dateRangeRef   = useRef(dateRange);
  const locationRef    = useRef(location);
  const pageRef        = useRef(page);
  const empNameRef     = useRef(employeeName);
  const selectedEmpRef = useRef(selectedEmpId);

  useEffect(() => { dateRangeRef.current   = dateRange;     }, [dateRange]);
  useEffect(() => { locationRef.current    = location;      }, [location]);
  useEffect(() => { pageRef.current        = page;          }, [page]);
  useEffect(() => { empNameRef.current     = employeeName;  }, [employeeName]);
  useEffect(() => { selectedEmpRef.current = selectedEmpId; }, [selectedEmpId]);

  // ── Core fetch — reads ALL values from refs, never from closure ──
  // This means it's always safe to call from any useEffect or handler
  // without worrying about stale state captures.
  const loadSummary = useCallback(async (opts?: { name?: string; pageOverride?: number }) => {
    // Cancel any in-flight request
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    // Read from refs — guaranteed current regardless of when this closure was created
    const nameParam = opts?.name !== undefined
      ? opts.name
      : (selectedEmpRef.current ?? empNameRef.current ?? '');
    const pageParam = opts?.pageOverride ?? pageRef.current;
    const dr        = dateRangeRef.current;
    const loc       = locationRef.current;

    setLoading(true);
    try {
      const data = await fetchSummaryReport({
        fromDate: dr.fromDate,
        toDate:   dr.toDate,
        date:     dr.date,
        location: loc,
        page:     pageParam,
        size:     PAGE_SIZE,
        name:     nameParam || undefined,
        signal:   ctrl.signal,
      });

      if (ctrl.signal.aborted) return;

      const startIndex = (pageParam - 1) * PAGE_SIZE;
      const normalised = (data.data ?? []).map((r: any, idx: number) => ({
        sNo:          startIndex + idx + 1,
        employeeId:   r.employeeId   ?? '',
        employeeName: r.employeeName ?? '',
        designation:  r.designation  ?? '',
        towers: {
          A: r.towerPunches?.A ?? r.towerA ?? 0,
          B: r.towerPunches?.B ?? r.towerB ?? 0,
          C: r.towerPunches?.C ?? r.towerC ?? 0,
          D: r.towerPunches?.D ?? r.towerD ?? 0,
          E: r.towerPunches?.E ?? r.towerE ?? 0,
        },
        expectedPunch: r.expectedPunch ?? 0,
        total:         r.total         ?? 0,
        missingPunch:  r.missingPunch  ?? 0,
        rawCount:      r.rawCount      ?? 0,
      }));
      setRows(normalised);
      setMeta(data.meta ?? null);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);
    } catch (err: any) {
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      setRows([]); setMeta(null);
      showToast('Failed to load summary report', 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  }, []); // intentionally empty — all state read from refs

  // ── Debounced name search — 300ms ──────────────────────────
  const debouncedLoad = useRef(
    debounce((name: string) => {
      empNameRef.current = name;
      loadSummary({ name, pageOverride: 1 });
    }, 300)
  ).current;

  // ── FIX: Single unified filter effect ─────────────────────
  // OLD CODE had TWO separate effects for dateRange and location —
  // they both fired on mount and on filter changes, causing the
  // second effect to abort the first one's request. Result: only
  // one arbitrary request survived, and often neither did when
  // they fired within the same render cycle.
  //
  // FIX: Combine into ONE effect with a single stable trigger key.
  // We derive a string key from the values that should trigger a reload.
  // When this key changes, we reset to page 1 and reload once.
  const filterKey = `${dateRange.date}|${dateRange.fromDate}|${dateRange.toDate}|${dateRange.mode}|${location}`;
  const filterKeyRef    = useRef(filterKey);
  const isInitialMount  = useRef(true);

  useEffect(() => {
    // Skip the very first render — refs are set but we want explicit trigger
    if (isInitialMount.current) {
      isInitialMount.current = false;
      // Still load on mount
      loadSummary({ pageOverride: 1 });
      return;
    }
    // Filter changed — reset page and reload
    if (filterKey !== filterKeyRef.current) {
      filterKeyRef.current = filterKey;
      setPage(1);
      // Sync page ref immediately so loadSummary reads 1 not stale value
      pageRef.current = 1;
      loadSummary({ pageOverride: 1 });
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filterKey]);

  // ── Page change effect ─────────────────────────────────────
  useEffect(() => {
    // Don't double-fire on page reset — filterKey effect handles page=1
    if (page === 1) return;
    loadSummary({ pageOverride: page });
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [page]);

  // ── Employee name change ───────────────────────────────────
  useEffect(() => {
    debouncedFetchSugg(employeeName);
    if (!selectedEmpId) {
      debouncedLoad(employeeName);
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [employeeName]);

  // Outside click closes suggestions
  useEffect(() => {
    const onClick = (ev: MouseEvent) => {
      if (wrapperRef.current && !wrapperRef.current.contains(ev.target as Node)) {
        setShowSugg(false); setHlIdx(-1);
      }
    };
    document.addEventListener('click', onClick);
    return () => document.removeEventListener('click', onClick);
  }, []);

  // ── Suggestions ────────────────────────────────────────────
  // FIX: Always search ALL locations for suggestions (pass undefined).
  // Old code used locationRef.current which restricted results to current
  // location — typing "Senthil" with location=KKD would miss employees
  // in other locations. Suggestions should always be cross-location.
  const fetchSugg = useCallback(async (q: string) => {
    if (!q.trim()) { setSugg([]); setShowSugg(false); return; }
    if (suggestAbort.current) suggestAbort.current.abort();
    const ctrl = new AbortController();
    suggestAbort.current = ctrl;
    try {
      const list = await fetchEmployeeSuggestions(
        q,
        undefined, // FIX: always search all locations for suggestions
        ctrl.signal
      );
      if (ctrl.signal.aborted) return;
      setSugg(list);
      setShowSugg(list.length > 0);
      setHlIdx(list.length > 0 ? 0 : -1);
    } catch (e: any) {
      if (e?.name === 'AbortError') return;
      setSugg([]); setShowSugg(false);
    }
  }, []);

  const debouncedFetchSugg = useRef(debounce(fetchSugg, 100)).current;

  // ── Select suggestion ──────────────────────────────────────
  // FIX: Do NOT call setLocation(s.location) here.
  // Old code auto-switched the location dropdown to the employee's location,
  // which then triggered the filterKey effect → a second loadSummary call
  // that aborted the one we just fired. Since the backend supports location=All
  // (searches all locations), we keep the user's current location choice.
  // The summary report /api/summary already handles All → multi-location search.
  const handleSelect = (s: EmployeeSuggestion) => {
    setEmpName(s.name);
    setSelectedId(s.id);
    selectedEmpRef.current = s.id;
    empNameRef.current     = s.name;
    // NOTE: intentionally NOT calling setLocation(s.location)
    // to avoid triggering filterKey effect and double-loading.
    setShowSugg(false); setHlIdx(-1); setPage(1);
    pageRef.current = 1;
    loadSummary({ name: s.id, pageOverride: 1 });
    inputRef.current?.focus();
  };

  const clearEmployee = () => {
    setEmpName(''); setSelectedId(null);
    selectedEmpRef.current = null; empNameRef.current = '';
    setSugg([]); setShowSugg(false);
    setPage(1);
    pageRef.current = 1;
    loadSummary({ name: '', pageOverride: 1 });
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (!showSugg || !suggestions.length) return;
    if      (e.key === 'ArrowDown') { e.preventDefault(); setHlIdx(i => Math.min(i + 1, suggestions.length - 1)); }
    else if (e.key === 'ArrowUp')   { e.preventDefault(); setHlIdx(i => Math.max(i - 1, 0)); }
    else if (e.key === 'Enter')     { e.preventDefault(); const sel = suggestions[hlIdx >= 0 ? hlIdx : 0]; if (sel) handleSelect(sel); }
    else if (e.key === 'Escape')    { setShowSugg(false); setHlIdx(-1); }
  };

  // ── Download ───────────────────────────────────────────────
  const handleDownload = async () => {
    setDlLoading(true);
    try {
      const res = await downloadSummaryReport({
        fromDate: dateRangeRef.current.fromDate,
        toDate:   dateRangeRef.current.toDate,
        date:     dateRangeRef.current.date,
        location: locationRef.current,
        format:   dlFormat,
        name:     selectedEmpRef.current ?? empNameRef.current ?? undefined,
      });
      const ext = dlFormat === 'excel' ? 'xlsx' : dlFormat;
      const url = URL.createObjectURL(new Blob([res.data]));
      const a   = Object.assign(document.createElement('a'), {
        href:     url,
        download: `Summary_Report_${locationRef.current}_${dateRangeRef.current.date}.${ext}`,
      });
      document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch {
      showToast('Download failed. Please try again.', 'error');
    } finally {
      setDlLoading(false);
    }
  };

  const goToPage = (p: number) => {
    const total = meta?.total_pages ?? 1;
    if (p < 1 || p > total || loading) return;
    setPage(p);
  };

  const isEmpty    = !loading && rows.length === 0;
  const totalPages = meta?.total_pages ?? 1;
  const dateLabel  =
    dateRange.mode === 'custom' && dateRange.fromDate !== dateRange.toDate
      ? `${dateRange.fromDate} → ${dateRange.toDate}`
      : dateRange.date;

  return (
    <div className="page-wrapper">
      <style>{DATE_RANGE_CSS}</style>
      <div className="content">

        {/* Page Header */}
        <div className="report-page-header">
          <h4>Summary Report</h4>
          <div className="actions">
            <button
              className="btn btn-outline-secondary btn-sm"
              onClick={() => { setPage(1); pageRef.current = 1; loadSummary({ pageOverride: 1 }); }}
              disabled={loading}
            >
              <IconRefresh /> {loading ? 'Loading…' : 'Refresh'}
            </button>
            <button
              className="btn btn-success btn-sm"
              onClick={handleDownload}
              disabled={dlLoading || loading || rows.length === 0}
            >
              {dlLoading
                ? <><span className="btn-spinner" /> Downloading…</>
                : <><IconDownload /> Download {dlFormat.toUpperCase()}</>}
            </button>
          </div>
        </div>

        {/* Filters */}
        <div className="report-filters">
          <div className="card-body">
            <div className="row g-3 align-items-end">

              {/* Date range */}
              <div className="col-12">
                <label className="form-label"><IconCalendar /> Date</label>
                <DateRangePicker
                  value={dateRange}
                  onChange={(r) => {
                    setDateRange(r);
                    // Sync ref immediately so the filterKey effect
                    // reads the new value before the effect fires
                    dateRangeRef.current = r;
                    setPage(1);
                    pageRef.current = 1;
                  }}
                />
              </div>

              {/* Location */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label">
                  <IconMapPin /> Location
                  {loadingLocations && <span className="spinner-border spinner-border-sm ms-1" />}
                </label>
                <select
                  className="form-select"
                  value={location}
                  onChange={(e) => {
                    setLocation(e.target.value);
                    // Sync ref immediately
                    locationRef.current = e.target.value;
                    setPage(1);
                    pageRef.current = 1;
                  }}
                  disabled={loadingLocations}
                >
                  {locations.map((loc) => (
                    <option key={loc} value={loc}>{loc}</option>
                  ))}
                </select>
              </div>

              {/* Employee with autocomplete */}
              <div className="col-md-3 col-sm-12" ref={wrapperRef} style={{ position: 'relative' }}>
                <label className="form-label"><IconUser /> Employee Name / ID</label>
                <div style={{ position: 'relative' }}>
                  <input
                    ref={inputRef}
                    type="text"
                    className="form-control"
                    placeholder="Search by name or ID…"
                    value={employeeName}
                    onChange={(e) => {
                      setEmpName(e.target.value);
                      if (!e.target.value) {
                        setSelectedId(null);
                        selectedEmpRef.current = null;
                      }
                    }}
                    onKeyDown={onKeyDown}
                    autoComplete="off"
                    style={{ paddingRight: employeeName ? 32 : undefined }}
                  />
                  {employeeName && (
                    <button
                      onClick={clearEmployee}
                      style={{
                        position: 'absolute', right: 8, top: '50%',
                        transform: 'translateY(-50%)', background: 'none',
                        border: 'none', cursor: 'pointer',
                        color: 'var(--rpt-text-muted)', fontSize: 18, lineHeight: 1, padding: 0,
                      }}
                    >×</button>
                  )}
                </div>
                {showSugg && suggestions.length > 0 && (
                  <ul className="suggestions-dropdown">
                    {suggestions.map((s, i) => (
                      <li
                        key={`${s.id}-${i}`}
                        className={`list-group-item ${i === hlIdx ? 'active' : ''}`}
                        onMouseDown={(ev) => { ev.preventDefault(); handleSelect(s); }}
                      >
                        <strong>{s.name}</strong>
                        <span className="text-muted">
                          {s.id}{s.location ? ` · ${s.location}` : ''}
                        </span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>

              {/* Format */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label"><IconFileText /> Export Format</label>
                <select
                  className="form-select"
                  value={dlFormat}
                  onChange={(e) => setDlFormat(e.target.value as typeof FORMATS[number])}
                >
                  {FORMATS.map((f) => (
                    <option key={f} value={f}>{f.toUpperCase()}</option>
                  ))}
                </select>
              </div>

            </div>
          </div>
        </div>

        {/* Table Card */}
        <div className="card">
          <div className="report-card-header">
            <h5>Summary Report</h5>
            <small>{location} &nbsp;·&nbsp; {dateLabel}</small>
          </div>

          <div className="card-body">
            <div className={`rpt-table-wrap table-responsive ${pageFlash ? 'rpt-page-flash' : ''}`}>
              <table className="report-table">
                <thead>
                  <tr>
                    <th className="text-center report-col-sno">S.No</th>
                    <th>Employee No</th>
                    <th>Name</th>
                    <th>Designation</th>
                    <th className="text-center">A</th>
                    <th className="text-center">B</th>
                    <th className="text-center">C</th>
                    <th className="text-center">D</th>
                    <th className="text-center">E</th>
                    <th className="text-center">Expected</th>
                    <th className="text-center">Actual</th>
                    <th className="text-center">Missing</th>
                    <th className="text-center">Raw Count</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 8 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 13 }).map((__, j) => (
                            <td key={j}>&nbsp;</td>
                          ))}
                        </tr>
                      ))
                    : rows.map((r) => (
                        <tr key={r.employeeId ?? r.sNo}>
                          <td className="text-center rpt-num">{r.sNo}</td>
                          <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>{r.employeeId}</td>
                          <td style={{ fontWeight: 500 }}>{r.employeeName}</td>
                          <td style={{ color: 'var(--rpt-text-secondary)', fontSize: 12.5 }}>{r.designation}</td>
                          <td className="text-center rpt-num">{r.towers.A}</td>
                          <td className="text-center rpt-num">{r.towers.B}</td>
                          <td className="text-center rpt-num">{r.towers.C}</td>
                          <td className="text-center rpt-num">{r.towers.D}</td>
                          <td className="text-center rpt-num">{r.towers.E}</td>
                          <td className="text-center rpt-num">{r.expectedPunch}</td>
                          <td
                            className="text-center rpt-num"
                            style={{ fontWeight: 700, color: 'var(--rpt-accent)' }}
                          >{r.total}</td>
                          <td
                            className="text-center rpt-num"
                            style={{
                              color:      r.missingPunch > 0 ? 'var(--rpt-danger)' : undefined,
                              fontWeight: r.missingPunch > 0 ? 600 : undefined,
                            }}
                          >{r.missingPunch}</td>
                          <td className="text-center rpt-num">{r.rawCount}</td>
                        </tr>
                      ))
                  }
                  {isEmpty && (
                    <tr>
                      <td colSpan={13}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/>
                            <polyline points="14 2 14 8 20 8"/>
                          </svg>
                          <p>No summary data for <strong>{location}</strong> on <strong>{dateLabel}</strong></p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination */}
            {meta && meta.total > 0 && (
              <div className="report-pagination">
                <span className="page-info">
                  Page <strong>{meta.page}</strong> of <strong>{totalPages}</strong>
                  &nbsp;·&nbsp; Total <strong>{meta.total}</strong> records
                </span>
                <div className="btn-group">
                  <button
                    className="btn btn-outline-primary btn-sm"
                    disabled={meta.page <= 1 || loading}
                    onClick={() => goToPage(meta.page - 1)}
                  >← Prev</button>
                  {Array.from({ length: Math.min(5, totalPages) }, (_, i) => {
                    const start = Math.max(1, Math.min(meta.page - 2, totalPages - 4));
                    const p = start + i;
                    return (
                      <button
                        key={p}
                        className={`btn btn-sm ${p === meta.page ? 'btn-primary' : 'btn-outline-primary'}`}
                        onClick={() => goToPage(p)}
                        disabled={loading}
                      >{p}</button>
                    );
                  })}
                  <button
                    className="btn btn-outline-primary btn-sm"
                    disabled={meta.page >= totalPages || loading}
                    onClick={() => goToPage(meta.page + 1)}
                  >Next →</button>
                </div>
                <div className="rpt-page-jump">
                  Go to
                  <input
                    type="number" min={1} max={totalPages} value={page}
                    onChange={(e) => goToPage(Number(e.target.value))}
                  />
                </div>
              </div>
            )}
          </div>
        </div>

      </div>
      <ToastContainer position="top-right" autoClose={2800} theme="colored" />
    </div>
  );
};

export default SummaryReportPage;
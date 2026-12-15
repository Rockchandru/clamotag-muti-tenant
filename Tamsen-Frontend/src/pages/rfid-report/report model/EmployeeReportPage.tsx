// src/pages/reports/EmployeeReportPage.tsx
import React, { useEffect, useRef, useState } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower } from '../../../hooks/useLocationTower';
import { fetchEmployeeReport, downloadEmployeeReport } from '../../../service/adminApi';
import { fetchEmployeeSuggestions, type EmployeeSuggestion } from '../../../service/adminApi';
import {
  DateRangePicker,
  DATE_RANGE_CSS,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconSearch, IconDownload, IconMapPin, IconTower, IconUser, IconFileText } from '../../../components/report-shared';

const FORMATS = ['pdf', 'csv', 'excel'] as const;

const debounce = <T extends (...args: any[]) => void>(fn: T, ms = 300) => {
  let t: ReturnType<typeof setTimeout> | null = null;
  return (...args: Parameters<T>) => {
    if (t) clearTimeout(t);
    t = setTimeout(() => fn(...args), ms);
  };
};

const EmployeeReportPage: React.FC = () => {
  const {
    locations, location, setLocation, loadingLocations,
    towers,    tower,    setTower,    loadingTowers,
  } = useLocationTower();

  const [dateRange,     setDateRange]   = useState<DateRange>(() => initDateRange('today'));
  const [employeeName,  setEmployeeName]= useState('');
  const [selectedEmpId, setSelectedId]  = useState<string | null>(null);
  const [rows,          setRows]        = useState<any[]>([]);
  const [loading,       setLoading]     = useState(false);
  const [dlLoading,     setDlLoading]   = useState(false);
  const [error,         setError]       = useState('');
  const [dlFormat,      setDlFormat]    = useState<typeof FORMATS[number]>('pdf');
  const [pageFlash,     setPageFlash]   = useState(false);

  // Autocomplete
  const [suggestions, setSuggestions] = useState<EmployeeSuggestion[]>([]);
  const [showSugg,    setShowSugg]    = useState(false);
  const [hlIdx,       setHlIdx]       = useState(-1);

  const abortRef     = useRef<AbortController | null>(null);
  const suggestAbort = useRef<AbortController | null>(null);
  const wrapperRef   = useRef<HTMLDivElement | null>(null);
  const inputRef     = useRef<HTMLInputElement | null>(null);

  // ── Stable refs — prevent stale closures ──────────────────
  // loadReport and fetchSugg read from these instead of captured state
  const dateRangeRef    = useRef(dateRange);
  const locationRef     = useRef(location);
  const towerRef        = useRef(tower);
  const empNameRef      = useRef(employeeName);
  const selectedEmpRef  = useRef(selectedEmpId);

  useEffect(() => { dateRangeRef.current   = dateRange;    }, [dateRange]);
  useEffect(() => { locationRef.current    = location;     }, [location]);
  useEffect(() => { towerRef.current       = tower;        }, [tower]);
  useEffect(() => { empNameRef.current     = employeeName; }, [employeeName]);
  useEffect(() => { selectedEmpRef.current = selectedEmpId;}, [selectedEmpId]);

  // ── Fetch report ───────────────────────────────────────────
  // Accepts an optional empId override for direct-select from suggestions.
  // All other values read from stable refs so the closure never goes stale.
  const loadReport = async (empIdOverride?: string) => {
    const dr       = dateRangeRef.current;
    const loc      = locationRef.current;
    const twr      = towerRef.current;
    const empParam = empIdOverride ?? selectedEmpRef.current ?? empNameRef.current;

    if (!empParam || !empParam.trim()) {
      showToast('Please enter or select an employee', 'error');
      return;
    }

    // Cancel previous request silently
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    setError('');
    setLoading(true);
    try {
      const data = await fetchEmployeeReport({
        fromDate:   dr.fromDate,
        toDate:     dr.toDate,
        date:       dr.date,
        location:   loc,
        tower:      twr,
        employeeNo: empParam.trim(),
      });

      if (ctrl.signal.aborted) return;

      const raw: any[] = data?.data ?? [];
      // Deduplicate by employeeId
      const seen   = new Set<string>();
      const deduped: any[] = [];
      raw.forEach((r: any, i: number) => {
        const id = (r.employeeId ?? r.employeeNo ?? `__${i}`).toString();
        if (!seen.has(id)) {
          seen.add(id);
          deduped.push({ ...r, sNo: r.sNo ?? i + 1 });
        }
      });

      setRows(deduped);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);

      if (deduped.length === 0) {
        showToast(
          `No data found for ${empParam.trim()} on ${dr.date}`,
          'error'
        );
      }
    } catch (err: any) {
      // Silently ignore aborts — no toast
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      const msg =
        err?.response?.data?.message ??
        err?.message ??
        'Failed to load employee report';
      setError(msg);
      setRows([]);
      showToast(msg, 'error');
    } finally {
      // Only clear loading if this request was not aborted
      if (!ctrl.signal.aborted) setLoading(false);
    }
  };

  // ── Suggestions ────────────────────────────────────────────
  // fetchSugg reads location from locationRef so it never goes stale,
  // even though the debounced wrapper is created once at mount.
  const fetchSuggRaw = async (q: string) => {
    if (!q.trim()) { setSuggestions([]); setShowSugg(false); return; }
    if (suggestAbort.current) suggestAbort.current.abort();
    const ctrl = new AbortController();
    suggestAbort.current = ctrl;
    try {
      // AFTER — always pass undefined (= all locations) for suggestions
    // so typing "AE1492" always finds the employee regardless of location filter:
const list = await fetchEmployeeSuggestions(
  q,
  undefined,   // always search all locations for suggestions
  ctrl.signal
);
      if (ctrl.signal.aborted) return;
      setSuggestions(list);
      setShowSugg(list.length > 0);
      setHlIdx(list.length > 0 ? 0 : -1);
    } catch (e: any) {
      if (e?.name === 'AbortError') return;
      setSuggestions([]);
      setShowSugg(false);
    }
  };

  // Stable debounced wrapper — created once, reads locationRef internally
  const debouncedFetchSugg = useRef(debounce(fetchSuggRaw, 150)).current;

  // Trigger suggestions whenever employeeName changes
  useEffect(() => {
    debouncedFetchSugg(employeeName);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [employeeName]);

  // Close dropdown on outside click
  useEffect(() => {
    const onClick = (ev: MouseEvent) => {
      if (wrapperRef.current && !wrapperRef.current.contains(ev.target as Node)) {
        setShowSugg(false);
        setHlIdx(-1);
      }
    };
    document.addEventListener('click', onClick);
    return () => document.removeEventListener('click', onClick);
  }, []);

  const handleSelect = (s: EmployeeSuggestion) => {
  setEmployeeName(s.name);
  setSelectedId(s.id);
  empNameRef.current     = s.name;
  selectedEmpRef.current = s.id;
  // ── REMOVED: do NOT auto-switch location when user has "All" selected.
  //    Backend now searches all locations when location=All.
  //    Only switch if the user is already on a specific location AND
  //    the suggestion comes from a different one (optional UX nicety):
  // if (s.location && locationRef.current !== 'All') setLocation(s.location);
  setShowSugg(false);
  setHlIdx(-1);
  loadReport(s.id);
  inputRef.current?.focus();
};

  const clearEmployee = () => {
    setEmployeeName('');
    setSelectedId(null);
    empNameRef.current    = '';
    selectedEmpRef.current = null;
    setSuggestions([]);
    setShowSugg(false);
    setRows([]);
    setError('');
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
    const dr       = dateRangeRef.current;
    const loc      = locationRef.current;
    const twr      = towerRef.current;
    const empParam = selectedEmpRef.current ?? empNameRef.current;

    if (!empParam || !empParam.trim()) {
      showToast('Please enter or select an employee before downloading', 'error');
      return;
    }
    setDlLoading(true);
    try {
      const res = await downloadEmployeeReport({
        fromDate:   dr.fromDate,
        toDate:     dr.toDate,
        date:       dr.date,
        location:   loc,
        tower:      twr,
        employeeNo: empParam.trim(),
        format:     dlFormat,
      });

    const contentType = String(res.headers['content-type'] ?? '');

if (contentType.includes('application/json')) {
  const text = await (res.data as Blob).text();
  throw new Error(JSON.parse(text).message ?? 'Server error');
}
      const ext = dlFormat === 'excel' ? 'xlsx' : dlFormat;
      const url = URL.createObjectURL(new Blob([res.data], { type: contentType }));
      const a   = Object.assign(document.createElement('a'), {
        href:     url,
        download: `Employee_Report_${empParam.trim()}_${loc}_${dr.date}.${ext}`,
      });
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch (err: any) {
      showToast(err?.message ?? 'Download failed. Please try again.', 'error');
    } finally {
      setDlLoading(false);
    }
  };

  const isEmpty   = !loading && rows.length === 0;
  const dateLabel = dateRange.mode === 'custom' && dateRange.fromDate !== dateRange.toDate
    ? `${dateRange.fromDate} → ${dateRange.toDate}`
    : dateRange.date;
  const empLabel  = employeeName || selectedEmpId || '';

  return (
    <div className="page-wrapper">
      <style>{DATE_RANGE_CSS}</style>
      <div className="content">

        {/* Page Header */}
        <div className="report-page-header">
          <h4>Employee Report</h4>
          <div className="actions">
            <button
              className="btn btn-primary btn-sm"
              onClick={() => loadReport()}
              disabled={loading}
            >
              {loading
                ? <><span className="btn-spinner" /> Loading…</>
                : <><IconSearch /> Get Report</>}
            </button>
            <button
              className="btn btn-success btn-sm"
              onClick={handleDownload}
              disabled={dlLoading || loading || rows.length === 0}
            >
              {dlLoading
                ? <><span className="btn-spinner" /> Preparing…</>
                : <><IconDownload /> {dlFormat.toUpperCase()}</>}
            </button>
          </div>
        </div>

        {/* Filters */}
        <div className="report-filters">
          <div className="card-body">
            <div className="row g-3 align-items-end">

              {/* Date range */}
              <div className="col-12">
                <label className="form-label">Date</label>
                <DateRangePicker
                  value={dateRange}
                  onChange={(r) => setDateRange(r)}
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
                  onChange={(e) => setLocation(e.target.value)}
                  disabled={loadingLocations}
                >
                  {locations.map((loc) => (
                    <option key={loc} value={loc}>{loc}</option>
                  ))}
                </select>
              </div>

              {/* Tower */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label">
                  <IconTower /> Tower
                  {loadingTowers && <span className="spinner-border spinner-border-sm ms-1" />}
                </label>
                <select
                  className="form-select"
                  value={tower}
                  onChange={(e) => setTower(e.target.value)}
                  disabled={loadingTowers}
                >
                  {towers.map((t) => (
                    <option key={t} value={t}>{t}</option>
                  ))}
                </select>
              </div>

              {/* Employee search with autocomplete */}
              <div
                className="col-md-3 col-sm-12"
                ref={wrapperRef}
                style={{ position: 'relative' }}
              >
                <label className="form-label"><IconUser /> Employee Name / ID</label>
                <div style={{ position: 'relative' }}>
                  <input
                    ref={inputRef}
                    type="text"
                    className="form-control"
                    placeholder="Search by name or ID…"
                    value={employeeName}
                    onChange={(e) => {
                      setEmployeeName(e.target.value);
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
                        transform: 'translateY(-50%)',
                        background: 'none', border: 'none', cursor: 'pointer',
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
                <label className="form-label"><IconFileText /> Format</label>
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
            <h5>Employee Report</h5>
            <small>
              {location}
              {tower !== 'All' ? ` · Tower ${tower}` : ''}
              &nbsp;·&nbsp; {dateLabel}
              {empLabel ? ` · ${empLabel}` : ''}
            </small>
          </div>

          <div className="card-body">
            {error && !rows.length && (
              <div className="alert alert-danger">{error}</div>
            )}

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
                    ? Array.from({ length: 5 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 13 }).map((__, j) => (
                            <td key={j}>&nbsp;</td>
                          ))}
                        </tr>
                      ))
                    : rows.map((r, index) => (
                        <tr key={r.employeeId ?? `row-${index}`}>
                          <td className="text-center rpt-num">{r.sNo ?? index + 1}</td>
                          <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>
                            {r.employeeId ?? '—'}
                          </td>
                          <td style={{ fontWeight: 500 }}>{r.employeeName ?? '—'}</td>
                          <td style={{ color: 'var(--rpt-text-secondary)', fontSize: 12.5 }}>
                            {r.designation ?? '—'}
                          </td>
                          <td className="text-center rpt-num">{r.towerA ?? r.towerPunches?.A ?? 0}</td>
                          <td className="text-center rpt-num">{r.towerB ?? r.towerPunches?.B ?? 0}</td>
                          <td className="text-center rpt-num">{r.towerC ?? r.towerPunches?.C ?? 0}</td>
                          <td className="text-center rpt-num">{r.towerD ?? r.towerPunches?.D ?? 0}</td>
                          <td className="text-center rpt-num">{r.towerE ?? r.towerPunches?.E ?? 0}</td>
                          <td className="text-center rpt-num">
                            {r.expectedPunch ?? r.expected ?? 0}
                          </td>
                          <td
                            className="text-center rpt-num"
                            style={{ fontWeight: 700, color: 'var(--rpt-accent)' }}
                          >
                            {r.total ?? r.actual ?? 0}
                          </td>
                          <td
                            className="text-center rpt-num"
                            style={{
                              color:
                                (r.missingPunch ?? r.missing ?? 0) > 0
                                  ? 'var(--rpt-danger)'
                                  : undefined,
                              fontWeight:
                                (r.missingPunch ?? r.missing ?? 0) > 0 ? 600 : undefined,
                            }}
                          >
                            {r.missingPunch ?? r.missing ?? 0}
                          </td>
                          <td className="text-center rpt-num">{r.rawCount ?? 0}</td>
                        </tr>
                      ))
                  }
                  {isEmpty && (
                    <tr>
                      <td colSpan={13}>
                        <div className="rpt-empty-state">
                          <svg
                            width="40" height="40"
                            viewBox="0 0 24 24" fill="none"
                            stroke="currentColor" strokeWidth="1.5"
                          >
                            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/>
                            <circle cx="12" cy="7" r="4"/>
                          </svg>
                          <p>
                            {empLabel
                              ? <>No data for <strong>{empLabel}</strong> on <strong>{dateLabel}</strong></>
                              : <>Search for an employee above and click <strong>Get Report</strong></>}
                          </p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>

      </div>
      <ToastContainer position="top-right" autoClose={2800} theme="colored" />
    </div>
  );
};

export default EmployeeReportPage;
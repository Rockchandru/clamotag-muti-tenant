// src/pages/reports/TimingReportPage.tsx
import React, { useEffect, useRef, useState } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower } from '../../../hooks/useLocationTower';
import { fetchTimingReport, downloadTimingReport } from '../../../service/adminApi';
import {
  DateRangePicker,
  DATE_RANGE_CSS,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconSearch, IconDownload, IconMapPin, IconTower, IconFileText, ReportPagination } from '../../../components/report-shared';

const FORMATS   = ['pdf', 'csv', 'excel'] as const;
const PAGE_SIZE = 20;

const IconClock = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <circle cx="12" cy="12" r="10"/>
    <polyline points="12 6 12 12 16 14"/>
  </svg>
);

const TimingReportPage: React.FC = () => {
  const {
    locations, location, setLocation, loadingLocations,
    towers,    tower,    setTower,    loadingTowers,
  } = useLocationTower();

  const [dateRange,       setDateRange] = useState<DateRange>(() => initDateRange('today'));
  const [employeeNo,      setEmpNo]     = useState('');
  const [intervalMinutes, setInterval]  = useState(15);
  const [allRows,         setAllRows]   = useState<any[]>([]);
  const [page,            setPage]      = useState(1);
  const [loading,         setLoading]   = useState(false);
  const [dlLoading,       setDlLoading] = useState(false);
  const [error,           setError]     = useState('');
  const [dlFormat,        setDlFormat]  = useState<typeof FORMATS[number]>('pdf');
  const [pageFlash,       setPageFlash] = useState(false);

  const abortRef = useRef<AbortController | null>(null);

  // ── Stable refs — always current, never stale ──────────────
  // TimingReport is manual-fetch (no auto useEffect), but refs
  // still matter because loadReport closes over them at call time.
  // Without refs, a user who types an employee ID and immediately
  // clicks Get Report gets the previous render's state values.
  const dateRangeRef      = useRef(dateRange);
  const locationRef       = useRef(location);
  const towerRef          = useRef(tower);
  const employeeNoRef     = useRef(employeeNo);
  const intervalRef       = useRef(intervalMinutes);

  // Sync refs on every state change
  useEffect(() => { dateRangeRef.current  = dateRange;       }, [dateRange]);
  useEffect(() => { locationRef.current   = location;        }, [location]);
  useEffect(() => { towerRef.current      = tower;           }, [tower]);
  useEffect(() => { employeeNoRef.current = employeeNo;      }, [employeeNo]);
  useEffect(() => { intervalRef.current   = intervalMinutes; }, [intervalMinutes]);

  // ── Fetch — reads from refs, never stale ───────────────────
  const loadReport = async () => {
    setError('');

    // Read current values from refs — guaranteed fresh
    const dr       = dateRangeRef.current;
    const loc      = locationRef.current;
    const twr      = towerRef.current;
    const empNo    = employeeNoRef.current.trim();
    const interval = intervalRef.current;

    if (!empNo) {
      showToast('Please enter an employee number to search', 'error');
      setAllRows([]);
      return;
    }

    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    setLoading(true);
    try {
      const data = await fetchTimingReport({
        fromDate:        dr.fromDate,
        toDate:          dr.toDate,
        date:            dr.date,
        location:        loc,
        // FIX: pass tower only when not "All" — backend treats
        // missing tower param as "All" via normalizeTower()
        tower:           twr !== 'All' ? twr : undefined,
        employeeNo:      empNo,
        intervalMinutes: interval,
      });

      if (ctrl.signal.aborted) return;

      const raw    = data?.data ?? data ?? [];
      const result = Array.isArray(raw) ? raw : [];
      setAllRows(result);
      setPage(1);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);
    } catch (err: any) {
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      const msg = err?.response?.data?.message ?? err?.message ?? 'Failed to load timing report';
      setError(msg);
      setAllRows([]);
      showToast(msg, 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  };

  // ── Client-side pagination ─────────────────────────────────
  const totalPages = Math.max(1, Math.ceil(allRows.length / PAGE_SIZE));
  const startIdx   = (page - 1) * PAGE_SIZE;
  const rows       = allRows.slice(startIdx, startIdx + PAGE_SIZE);

  // ── Download ───────────────────────────────────────────────
  const handleDownload = async () => {
    const empNo = employeeNoRef.current.trim();
    if (!empNo) {
      showToast('Please enter an employee number before downloading', 'error');
      return;
    }
    const dr  = dateRangeRef.current;
    const loc = locationRef.current;
    const twr = towerRef.current;

    setDlLoading(true);
    try {
      const res = await downloadTimingReport({
        fromDate:        dr.fromDate,
        toDate:          dr.toDate,
        date:            dr.date,
        location:        loc,
        tower:           twr !== 'All' ? twr : undefined,
        employeeNo:      empNo,
        intervalMinutes: intervalRef.current,
        format:          dlFormat,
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
        download: `Timing_Report_${empNo}_${loc}_${dr.date}.${ext}`,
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

  const goToPage = (p: number) => {
    if (p < 1 || p > totalPages) return;
    setPage(p);
    setPageFlash(true);
    setTimeout(() => setPageFlash(false), 300);
  };

  const dateLabel =
    dateRange.mode === 'custom' && dateRange.fromDate !== dateRange.toDate
      ? `${dateRange.fromDate} → ${dateRange.toDate}`
      : dateRange.date;

  return (
    <div className="page-wrapper">
      <style>{DATE_RANGE_CSS}</style>
      <div className="content">

        {/* Page Header */}
        <div className="report-page-header">
          <h4>Timing Report</h4>
          <div className="actions">
            <button
              className="btn btn-primary btn-sm"
              onClick={loadReport}
              disabled={loading}
            >
              {loading
                ? <><span className="btn-spinner" /> Loading…</>
                : <><IconSearch /> Get Report</>}
            </button>
            <button
              className="btn btn-success btn-sm"
              onClick={handleDownload}
              disabled={dlLoading || loading || allRows.length === 0}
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

              {/* Date */}
              <div className="col-12">
                <label className="form-label">Date</label>
                <DateRangePicker
                  value={dateRange}
                  onChange={(r) => {
                    dateRangeRef.current = r;
                    setDateRange(r);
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
                    locationRef.current = e.target.value;
                    setLocation(e.target.value);
                  }}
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
                  onChange={(e) => {
                    towerRef.current = e.target.value;
                    setTower(e.target.value);
                  }}
                  disabled={loadingTowers}
                >
                  {towers.map((t) => (
                    <option key={t} value={t}>{t}</option>
                  ))}
                </select>
              </div>

              {/* Employee No */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label"><IconSearch /> Employee No</label>
                <input
                  type="text"
                  className="form-control"
                  value={employeeNo}
                  placeholder="e.g. AE0759"
                  onChange={(e) => {
                    employeeNoRef.current = e.target.value;
                    setEmpNo(e.target.value);
                  }}
                  onKeyDown={(e) => { if (e.key === 'Enter') loadReport(); }}
                />
              </div>

              {/* Interval */}
              <div className="col-md-1 col-sm-6">
                <label className="form-label"><IconClock /> Interval (min)</label>
                <input
                  type="number"
                  className="form-control"
                  value={intervalMinutes}
                  min={1}
                  onChange={(e) => {
                    const v = Number(e.target.value) || 15;
                    intervalRef.current = v;
                    setInterval(v);
                  }}
                />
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
            <h5>Timing Report</h5>
            <small>
              {location}
              {tower && tower !== 'All' ? ` · Tower ${tower}` : ''}
              &nbsp;·&nbsp; {dateLabel}
              {employeeNo ? ` · ${employeeNo}` : ''}
            </small>
          </div>

          <div className="card-body">
            {error && <div className="alert alert-danger">{error}</div>}

            <div className={`rpt-table-wrap table-responsive ${pageFlash ? 'rpt-page-flash' : ''}`}>
              <table className="report-table">
                <thead>
                  <tr>
                    <th className="text-center" style={{ width: 60 }}>S.No</th>
                    <th className="text-center" style={{ width: 80 }}>Bucket</th>
                    <th className="text-center" style={{ width: 120 }}>Time</th>
                    <th>Employee No</th>
                    <th>Location</th>
                    <th>Towers</th>
                    <th className="text-center" style={{ width: 80 }}>Count</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 8 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 7 }).map((__, j) => (
                            <td key={j}>&nbsp;</td>
                          ))}
                        </tr>
                      ))
                    : rows.map((r, idx) => (
                        <tr key={`${r.employeeNo ?? employeeNo}-${r.bucket ?? idx}-${idx}`}>
                          <td className="text-center rpt-num">{startIdx + idx + 1}</td>
                          <td className="text-center rpt-num">{r.bucket ?? '—'}</td>
                          <td className="text-center" style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>
                            {r.time ? new Date(r.time).toLocaleTimeString() : '—'}
                          </td>
                          <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>
                            {r.employeeNo ?? employeeNo}
                          </td>
                          <td style={{ color: 'var(--rpt-text-secondary)' }}>
                            {r.location ?? location}
                          </td>
                          <td>
                            {Array.isArray(r.towers)
                              ? r.towers.join(', ')
                              : (r.towers ?? '—')}
                          </td>
                          <td
                            className="text-center rpt-num"
                            style={{ fontWeight: 700, color: 'var(--rpt-accent)' }}
                          >
                            {r.count ?? 0}
                          </td>
                        </tr>
                      ))
                  }
                  {!loading && allRows.length === 0 && (
                    <tr>
                      <td colSpan={7}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <circle cx="12" cy="12" r="10"/>
                            <polyline points="12 6 12 12 16 14"/>
                          </svg>
                          <p>
                            {employeeNo
                              ? <>No timing data for <strong>{employeeNo}</strong> on <strong>{dateLabel}</strong></>
                              : <>Enter an employee number above and click <strong>Get Report</strong></>}
                          </p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination */}
            {allRows.length > PAGE_SIZE && (
              <ReportPagination
                page={page}
                totalPages={totalPages}
                total={allRows.length}
                pageSize={PAGE_SIZE}
                loading={false}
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

export default TimingReportPage;
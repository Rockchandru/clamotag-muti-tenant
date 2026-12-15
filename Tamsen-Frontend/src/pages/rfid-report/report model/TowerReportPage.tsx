// src/pages/reports/TowerReportPage.tsx
import React, { useState, useEffect, useRef, useCallback } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower } from '../../../hooks/useLocationTower';
import baseApi from '../../../components/common-api/apiClient';
import { getAcceptHeader, extractFilename } from '../../../utils/reportUtils';
import {
  DateRangePicker,
  DATE_RANGE_CSS,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconRefresh, IconDownload, IconMapPin, IconTower, ReportPagination } from '../../../components/report-shared';

const FORMATS   = ['pdf', 'csv', 'excel'] as const;
const PAGE_SIZE = 15;

function buildParams(opts: {
  dateRange: DateRange;
  location?: string;
  tower?:    string;
  format?:   string;
}): Record<string, any> {
  const p: Record<string, any> = {};
  if (
    opts.dateRange.fromDate &&
    opts.dateRange.toDate &&
    opts.dateRange.fromDate !== opts.dateRange.toDate
  ) {
    p.fromDate = opts.dateRange.fromDate;
    p.toDate   = opts.dateRange.toDate;
  } else {
    p.date = opts.dateRange.date;
  }
  if (opts.location && opts.location !== 'All') p.location = opts.location;
  if (opts.tower    && opts.tower    !== 'All') p.tower    = opts.tower;
  if (opts.format)                              p.format   = opts.format;
  return p;
}

const TowerReportPage: React.FC = () => {
  const {
    locations, location, setLocation, loadingLocations,
    towers,    tower,    setTower,    loadingTowers,
  } = useLocationTower();

  const [dateRange,       setDateRange]  = useState<DateRange>(() => initDateRange('today'));
  const [allRows,         setAllRows]    = useState<any[]>([]);
  const [page,            setPage]       = useState(1);
  const [loading,         setLoading]    = useState(false);
  const [downloadLoading, setDlLoading]  = useState(false);
  const [error,           setError]      = useState('');
  const [downloadFormat,  setDlFormat]   = useState<typeof FORMATS[number]>('pdf');
  const [pageFlash,       setPageFlash]  = useState(false);

  const abortRef = useRef<AbortController | null>(null);

  // ── Stable refs — always current, never stale in callbacks ──
  const dateRangeRef    = useRef(dateRange);
  const locationRef     = useRef(location);
  const towerRef        = useRef(tower);
  const isInitialMount  = useRef(true);

  // Keep refs in sync after every render
  useEffect(() => { dateRangeRef.current = dateRange; }, [dateRange]);
  useEffect(() => { locationRef.current  = location;  }, [location]);
  useEffect(() => { towerRef.current     = tower;     }, [tower]);

  // ── Core fetch — reads ALL values from refs ────────────────
  const fetchTowerReport = useCallback(async () => {
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    setError('');
    setLoading(true);

    try {
      const res = await baseApi.get('/tower-report', {
        params:  buildParams({
          dateRange: dateRangeRef.current,
          location:  locationRef.current,
          tower:     towerRef.current,
        }),
        headers: { Accept: 'application/json' },
        signal:  ctrl.signal as any,
      });

      if (ctrl.signal.aborted) return;

      const data      = res.data?.data ?? res.data ?? [];
      const arrayData = Array.isArray(data) ? data : [];
      setAllRows(arrayData.map((r: any, idx: number) => ({ ...r, sNo: idx + 1 })));
      setPage(1);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);
    } catch (err: any) {
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      const msg = err?.response?.data?.message || err?.message || 'Failed to load tower report';
      setError(msg);
      setAllRows([]);
      showToast(msg, 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  }, []); // stable — reads from refs

  // ── FIX: Single filterKey effect — prevents double-fire race ──
  // OLD: useEffect([dateRange, location, tower]) fired once per
  // changed dependency — so switching Yesterday triggered TWO effects
  // (dateRange changed AND sometimes tower/location re-initialized),
  // the second aborted the first, and the backend received a stale
  // or no request. Also: dateRange state lagged one render behind
  // its ref, so fetchTowerReport read the OLD date from refs.
  //
  // FIX: Derive a single string key from all filter values.
  // One key change = one effect fire = one fetch. No races.
  const filterKey = `${dateRange.date}|${dateRange.fromDate}|${dateRange.toDate}|${dateRange.mode}|${location}|${tower}`;
  const filterKeyRef = useRef(filterKey);

  useEffect(() => {
    if (isInitialMount.current) {
      isInitialMount.current = false;
      fetchTowerReport();
      return;
    }
    if (filterKey !== filterKeyRef.current) {
      filterKeyRef.current = filterKey;
      setPage(1);
      fetchTowerReport();
    }
    return () => { abortRef.current?.abort(); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filterKey]);

  // ── Client-side pagination ─────────────────────────────────
  const totalPages = Math.max(1, Math.ceil(allRows.length / PAGE_SIZE));
  const startIdx   = (page - 1) * PAGE_SIZE;
  const rows       = allRows.slice(startIdx, startIdx + PAGE_SIZE);

  const goToPage = (p: number) => {
    if (p < 1 || p > totalPages) return;
    setPage(p);
    setPageFlash(true);
    setTimeout(() => setPageFlash(false), 300);
  };

  // ── Download ───────────────────────────────────────────────
  const handleDownload = async () => {
    setError('');
    setDlLoading(true);
    try {
      const res = await baseApi.post('/tower/download', null, {
        params: buildParams({
          dateRange: dateRangeRef.current,
          location:  locationRef.current,
          tower:     towerRef.current,
          format:    downloadFormat,
        }),
        responseType: 'blob',
        headers: { Accept: getAcceptHeader(downloadFormat) },
      });

const contentType = String(res.headers['content-type'] ?? '');

if (contentType.includes('application/json')) {
  const text = await (res.data as Blob).text();
  throw new Error(JSON.parse(text).message ?? 'Server error');
}

      const cd       = res.headers['content-disposition'] || '';
      const ext      = downloadFormat === 'excel' ? 'xlsx' : downloadFormat;
      const fallback = `Tower_Report_${locationRef.current}_${towerRef.current === 'All' ? 'All' : towerRef.current}_${dateRangeRef.current.date}.${ext}`;
      const filename = extractFilename(cd, fallback);

      const blob = new Blob([res.data], { type: contentType || getAcceptHeader(downloadFormat) });
      const url  = window.URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', filename);
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch (err: any) {
      showToast(err?.message || 'Failed to download tower report', 'error');
    } finally {
      setDlLoading(false);
    }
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
          <h4>Tower Report</h4>
          <div className="actions">
            <button
              className="btn btn-outline-secondary btn-sm"
              onClick={fetchTowerReport}
              disabled={loading}
            >
              <IconRefresh /> {loading ? 'Loading…' : 'Refresh'}
            </button>
            <button
              className="btn btn-success btn-sm"
              onClick={handleDownload}
              disabled={downloadLoading || loading || allRows.length === 0}
            >
              {downloadLoading
                ? <><span className="btn-spinner" /> Preparing…</>
                : <><IconDownload /> {downloadFormat.toUpperCase()}</>}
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
                  onChange={(r) => {
                    // FIX: sync ref immediately so fetchTowerReport
                    // reads the new date before the effect fires
                    dateRangeRef.current = r;
                    setDateRange(r);
                    setPage(1);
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
                    // FIX: sync ref immediately
                    locationRef.current = e.target.value;
                    setLocation(e.target.value);
                    setPage(1);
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
                    // FIX: sync ref immediately
                    towerRef.current = e.target.value;
                    setTower(e.target.value);
                    setPage(1);
                  }}
                  disabled={loadingTowers}
                >
                  {towers.map((t) => (
                    <option key={t} value={t}>{t}</option>
                  ))}
                </select>
              </div>

              {/* Format */}
              <div className="col-md-2 col-sm-6">
                <label className="form-label">Format</label>
                <select
                  className="form-select"
                  value={downloadFormat}
                  onChange={(e) => setDlFormat(e.target.value as typeof FORMATS[number])}
                >
                  {FORMATS.map((fmt) => (
                    <option key={fmt} value={fmt}>{fmt.toUpperCase()}</option>
                  ))}
                </select>
              </div>

            </div>
          </div>
        </div>

        {/* Table Card */}
        <div className="card">
          <div className="report-card-header">
            <h5>Tower Report</h5>
            <small>
              {location} &nbsp;·&nbsp;
              {tower !== 'All' ? `Tower ${tower} · ` : ''}
              {dateLabel}
            </small>
          </div>

          <div className="card-body">
            {!loading && error && <div className="alert alert-danger">{error}</div>}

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
                    : rows.map((r, index) => (
                        <tr key={r.employeeId ?? `row-${startIdx + index}`}>
                          <td className="text-center rpt-num">{r.sNo ?? startIdx + index + 1}</td>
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
                          <td className="text-center rpt-num">{r.expectedPunch ?? r.expected ?? 0}</td>
                          <td
                            className="text-center rpt-num"
                            style={{ fontWeight: 700, color: 'var(--rpt-accent)' }}
                          >
                            {r.total ?? r.actual ?? 0}
                          </td>
                          <td
                            className="text-center rpt-num"
                            style={{
                              color:      (r.missingPunch ?? r.missing ?? 0) > 0 ? 'var(--rpt-danger)' : undefined,
                              fontWeight: (r.missingPunch ?? r.missing ?? 0) > 0 ? 600 : undefined,
                            }}
                          >
                            {r.missingPunch ?? r.missing ?? 0}
                          </td>
                          <td className="text-center rpt-num">{r.rawCount ?? 0}</td>
                        </tr>
                      ))
                  }
                  {!loading && allRows.length === 0 && (
                    <tr>
                      <td colSpan={13}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/>
                            <polyline points="14 2 14 8 20 8"/>
                          </svg>
                          <p>
                            No tower data for <strong>{location}</strong>
                            {tower !== 'All' ? <> · Tower <strong>{tower}</strong></> : ''}
                            &nbsp;on <strong>{dateLabel}</strong>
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

export default TowerReportPage;
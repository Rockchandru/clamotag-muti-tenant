// src/pages/reports/NonPunchingReportPage.tsx
import React, { useEffect, useRef, useState } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower } from '../../../hooks/useLocationTower';
import { fetchNonPunchingReport, downloadNonPunchingReport } from '../../../service/adminApi';
import {
  DateRangePicker,
  DATE_RANGE_CSS,
  initDateRange,
  type DateRange,
} from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconMapPin, IconDownload, IconRefresh, IconFileText, ReportPagination } from '../../../components/report-shared';
import { MASTER_SCOPE_CHANGED_EVENT } from '../../../core/auth/authStorage';

const FORMATS   = ['pdf', 'csv', 'excel'] as const;
const PAGE_SIZE = 15;

const NonPunchingReportPage: React.FC = () => {
  const { locations, location, setLocation, loadingLocations } = useLocationTower();

  const [dateRange, setDateRange] = useState<DateRange>(() => initDateRange('today'));
  const [page,      setPage]      = useState(1);
  const [rows,      setRows]      = useState<any[]>([]);
  const [meta,      setMeta]      = useState<any>(null);
  const [loading,   setLoading]   = useState(false);
  const [dlLoading, setDlLoad]    = useState(false);
  const [dlFormat,  setDlFormat]  = useState<typeof FORMATS[number]>('pdf');
  const [pageFlash, setPageFlash] = useState(false);
  const [scopeVersion, setScopeVersion] = useState(0);

  const abortRef = useRef<AbortController | null>(null);

  // Stable refs to avoid stale closure in loadReport
  const dateRangeRef = useRef(dateRange);
  const locationRef  = useRef(location);
  const pageRef      = useRef(page);
  useEffect(() => { dateRangeRef.current = dateRange; }, [dateRange]);
  useEffect(() => { locationRef.current  = location;  }, [location]);
  useEffect(() => { pageRef.current      = page;      }, [page]);

  useEffect(() => {
    const handleScopeChange = () => setScopeVersion((value) => value + 1);
    window.addEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
    return () => window.removeEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
  }, []);

  const loadReport = async (pageOverride?: number) => {
    const pageParam = pageOverride ?? pageRef.current;
    const dr        = dateRangeRef.current;
    const loc       = locationRef.current;

    // Cancel previous request silently — do NOT toast for aborts
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    setLoading(true);
    try {
      const data = await fetchNonPunchingReport({
        fromDate: dr.fromDate,
        toDate:   dr.toDate,
        date:     dr.date,
        location: loc,
        page:     pageParam,
        size:     PAGE_SIZE,
        signal:   ctrl.signal,
      });

      if (ctrl.signal.aborted) return;

      setRows(data.data ?? []);
      setMeta(data.meta ?? null);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);
    } catch (err: any) {
      // Silently ignore aborted requests — no toast
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      setRows([]); setMeta(null);
      showToast('Failed to load non-punching report', 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  };

  // Reload when filters change
  useEffect(() => {
    setPage(1);
    loadReport(1);
    return () => { abortRef.current?.abort(); };
     
  }, [dateRange, location, scopeVersion]);

  // Reload when page changes (skip page=1 to avoid double-fire with filter effect)
  useEffect(() => {
    if (page === 1) return;
    loadReport(page);
     
  }, [page]);

  const handleDownload = async () => {
    setDlLoad(true);
    try {
      const dr  = dateRangeRef.current;
      const loc = locationRef.current;
      const res = await downloadNonPunchingReport({
        fromDate: dr.fromDate,
        toDate:   dr.toDate,
        date:     dr.date,
        location: loc,
        format:   dlFormat,
      });

const contentType = String(res.headers['content-type'] ?? '');

if (contentType.includes('application/json')) {
  const text = await (res.data as Blob).text();
  throw new Error(JSON.parse(text).message ?? 'Server error');
}
      const ext = dlFormat === 'excel' ? 'xlsx' : dlFormat;
      const url = URL.createObjectURL(new Blob([res.data]));
      const a   = Object.assign(document.createElement('a'), {
        href:     url,
        download: `NonPunching_Report_${loc}_${dr.date}.${ext}`,
      });
      document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch (err: any) {
      showToast(err?.message ?? 'Download failed', 'error');
    } finally {
      setDlLoad(false);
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

        <div className="report-page-header">
          <h4>Non-Punching Report</h4>
          <div className="actions">
            <button
              className="btn btn-outline-secondary btn-sm"
              onClick={() => { setPage(1); loadReport(1); }}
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

              <div className="col-12">
                <label className="form-label">Date</label>
                <DateRangePicker
                  value={dateRange}
                  onChange={(r) => { setDateRange(r); setPage(1); }}
                />
              </div>

              <div className="col-md-2 col-sm-6">
                <label className="form-label">
                  <IconMapPin /> Location
                  {loadingLocations && <span className="spinner-border spinner-border-sm ms-1" />}
                </label>
                <select
                  className="form-select"
                  value={location}
                  onChange={(e) => { setLocation(e.target.value); setPage(1); }}
                  disabled={loadingLocations}
                >
                  {locations.map((loc) => (
                    <option key={loc} value={loc}>{loc}</option>
                  ))}
                </select>
              </div>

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
            <h5>RFID Non-Punching Report</h5>
            <small>{location} &nbsp;·&nbsp; {dateLabel}</small>
          </div>

          <div className="card-body">
            <div className={`rpt-table-wrap table-responsive ${pageFlash ? 'rpt-page-flash' : ''}`}>
              <table className="report-table">
                <thead>
                  <tr>
                    <th className="text-center report-col-sno">S.No</th>
                    <th>Employee ID</th>
                    <th>Name</th>
                    <th>Designation</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 8 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 4 }).map((__, j) => (
                            <td key={j}>&nbsp;</td>
                          ))}
                        </tr>
                      ))
                    : rows.map((r, idx) => (
                        <tr key={`${r.employeeId ?? 'emp'}-${idx}`}>
                          <td className="text-center rpt-num">
                            {(page - 1) * PAGE_SIZE + idx + 1}
                          </td>
                          <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>
                            {r.employeeId ?? '—'}
                          </td>
                          <td style={{ fontWeight: 500 }}>{r.employeeName ?? '—'}</td>
                          <td style={{ color: 'var(--rpt-text-secondary)', fontSize: 12.5 }}>
                            {r.designation ?? '—'}
                          </td>
                        </tr>
                      ))
                  }
                  {isEmpty && (
                    <tr>
                      <td colSpan={4}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/>
                            <circle cx="12" cy="7" r="4"/>
                          </svg>
                          <p>
                            No non-punching employees for{' '}
                            <strong>{location}</strong> on <strong>{dateLabel}</strong>
                          </p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>

            {/* Pagination */}
            {meta && meta.total > 0 && (
              <ReportPagination
                page={page}
                totalPages={totalPages}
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

export default NonPunchingReportPage;

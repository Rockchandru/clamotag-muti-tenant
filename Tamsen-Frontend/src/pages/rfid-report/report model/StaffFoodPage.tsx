// src/pages/reports/StaffFoodReportPage.tsx
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import '../../../assets/css/style.css';

import { useLocationTower } from '../../../hooks/useLocationTower';
import { fetchStaffFoodReport, downloadStaffFoodReport } from '../../../service/adminApi';
import { DateRangePicker, DATE_RANGE_CSS, initDateRange, type DateRange } from '../../../components/reports-datePicker-filter/DateRangePicker';
import { showToast, IconDownload, IconMapPin, IconFileText, IconRefresh, ReportPagination } from '../../../components/report-shared';
import { MASTER_SCOPE_CHANGED_EVENT } from '../../../core/auth/authStorage';

const FORMATS   = ['pdf', 'csv', 'excel'] as const;
const DEFAULT_PAGE_SIZE = 20;
const PAGE_SIZE_OPTIONS = [10, 20, 50, 100];

interface PageMeta {
  page: number;
  pageSize: number;
  totalRecords: number;
  totalPages: number;
}

const isYes = (val: any): boolean => {
  if (val === true) return true;
  if (!val) return false;
  return String(val).trim().toUpperCase() === 'Y';
};

const MealBadge: React.FC<{ value: any }> = ({ value }) => {
  const yes = isYes(value);
  return (
    <span style={{
      display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
      width: 28, height: 22, borderRadius: 5, fontSize: 11, fontWeight: 700,
      background: yes ? 'var(--rpt-success-bg)' : 'var(--rpt-surface-2)',
      color: yes ? 'var(--rpt-success)' : 'var(--rpt-text-muted)',
      border: `1px solid ${yes ? 'var(--rpt-success)' : 'var(--rpt-border)'}`,
    }}>
      {yes ? 'Y' : 'N'}
    </span>
  );
};

const StaffFoodReportPage: React.FC = () => {
  const { locations, location, setLocation, loadingLocations } = useLocationTower();

  const [dateRange, setDateRange] = useState<DateRange>(() => initDateRange('today'));
  const [rows, setRows]           = useState<any[]>([]);
  const [page, setPage]           = useState(1);
  const [pageSize, setPageSize]   = useState(DEFAULT_PAGE_SIZE);
  const [pageMeta, setPageMeta]   = useState<PageMeta | null>(null);
  const [loading, setLoading]     = useState(false);
  const [dlLoading, setDlLoad]    = useState(false);
  const [dlFormat, setDlFormat]   = useState<typeof FORMATS[number]>('pdf');
  const [pageFlash, setPageFlash] = useState(false);
  const [scopeVersion, setScopeVersion] = useState(0);

  const abortRef    = useRef<AbortController | null>(null);
  const dateRangeRef = useRef(dateRange);
  const locationRef  = useRef(location);
  useEffect(() => { dateRangeRef.current = dateRange; }, [dateRange]);
  useEffect(() => { locationRef.current  = location;  }, [location]);

  useEffect(() => {
    const handleScopeChange = () => {
      setPage(1);
      setScopeVersion((value) => value + 1);
    };
    window.addEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
    return () => window.removeEventListener(MASTER_SCOPE_CHANGED_EVENT, handleScopeChange);
  }, []);

  const loadReport = useCallback(async (targetPage: number, targetPageSize: number) => {
    if (abortRef.current) abortRef.current.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;

    const dr  = dateRangeRef.current;
    const loc = locationRef.current;

    setLoading(true);
    try {
      const data = await fetchStaffFoodReport({
        fromDate: dr.fromDate,
        toDate:   dr.toDate,
        date:     dr.date,
        location: loc !== 'All' ? loc : undefined,
        page:     targetPage,
        size:     targetPageSize,
        signal:   ctrl.signal,
      });
      if (ctrl.signal.aborted) return;
      let raw: any[] = [];
      if      (Array.isArray(data))               raw = data;
      else if (Array.isArray(data?.data))         raw = data.data;
      else if (Array.isArray(data?.report?.data)) raw = data.report.data;
      else {
        for (const v of Object.values(data ?? {})) {
          if (Array.isArray(v)) { raw = v; break; }
        }
      }
      const responseMeta = data?.meta ?? {};
      const resolvedPage = Number(responseMeta.currentPage ?? responseMeta.page ?? targetPage);
      const resolvedSize = Number(responseMeta.pageSize ?? responseMeta.per_page ?? targetPageSize);
      const totalRecords = Number(responseMeta.totalElements ?? responseMeta.totalRecords ?? responseMeta.total ?? raw.length);
      const totalPages = Number(responseMeta.totalPages ?? responseMeta.total_pages ?? Math.ceil(totalRecords / Math.max(resolvedSize, 1)));
      setRows(raw.map((r: any, i: number) => ({
        ...r,
        sNo: r.sNo ?? (resolvedPage - 1) * resolvedSize + i + 1,
      })));
      setPageMeta({ page: resolvedPage, pageSize: resolvedSize, totalRecords, totalPages });
      setPage(resolvedPage);
      setPageFlash(true);
      setTimeout(() => setPageFlash(false), 350);
    } catch (err: any) {
      if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
      const msg = err?.response?.data?.message ?? err?.message ?? 'Failed to load staff food report';
      setRows([]);
      setPageMeta(null);
      showToast(msg, 'error');
    } finally {
      if (!ctrl.signal.aborted) setLoading(false);
    }
  }, []);

  useEffect(() => {
    setPage(1);
    loadReport(1, pageSize);
    return () => { abortRef.current?.abort(); };
  }, [dateRange, location, scopeVersion, pageSize, loadReport]);

  // ── Server-side pagination ─────────────────────────────────
  const startIdx = ((pageMeta?.page ?? page) - 1) * (pageMeta?.pageSize ?? pageSize);
  const pageRows = rows;

  // ── Page totals ────────────────────────────────────────────
  const totals = useMemo(() => {
    const get = (r: any, key: string) => r[key] ?? r[key[0].toUpperCase() + key.slice(1)] ?? r[key.toUpperCase()];
    return {
      breakfast: pageRows.reduce((n, r) => n + (isYes(get(r, 'breakfast')) ? 1 : 0), 0),
      lunch:     pageRows.reduce((n, r) => n + (isYes(get(r, 'lunch'))     ? 1 : 0), 0),
      dinner:    pageRows.reduce((n, r) => n + (isYes(get(r, 'dinner'))    ? 1 : 0), 0),
    };
  }, [pageRows]);

  // ── Download ───────────────────────────────────────────────
  const handleDownload = async () => {
    setDlLoad(true);
    try {
      const res = await downloadStaffFoodReport({
        fromDate: dateRange.fromDate,
        toDate:   dateRange.toDate,
        date:     dateRange.date,
        location: location !== 'All' ? location : undefined,
        format:   dlFormat,
      });
const contentType = String(res.headers['content-type'] ?? '');

if (contentType.includes('application/json')) {
  const text = await (res.data as Blob).text();
  throw new Error(JSON.parse(text).message ?? 'Server error');
}
      const ext     = dlFormat === 'excel' ? 'xlsx' : dlFormat;
      const safeLoc = (location || 'All').replace(/[^a-zA-Z0-9_-]/g, '');
      const url     = URL.createObjectURL(new Blob([res.data], { type: contentType }));
      const a       = Object.assign(document.createElement('a'), {
        href: url, download: `StaffFoodReport_${safeLoc}_${dateRange.date}.${ext}`,
      });
      document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
      showToast('Report downloaded successfully', 'success');
    } catch (err: any) {
      showToast(err?.message ?? 'Download failed. Please try again.', 'error');
    } finally {
      setDlLoad(false);
    }
  };

  const goToPage = (p: number) => {
    if (p < 1 || p > (pageMeta?.totalPages ?? 1)) return;
    setPage(p);
    loadReport(p, pageSize);
  };

  const changePageSize = (nextPageSize: number) => {
    setPage(1);
    setPageSize(nextPageSize);
  };

  const dateLabel = dateRange.mode === 'custom' && dateRange.fromDate !== dateRange.toDate
    ? `${dateRange.fromDate} → ${dateRange.toDate}` : dateRange.date;

  return (
    <div className="page-wrapper">
      <style>{DATE_RANGE_CSS}</style>
      <div className="content">

        {/* Page Header */}
        <div className="report-page-header">
          <h4>Staff Food Report</h4>
          <div className="actions">
            <button className="btn btn-outline-secondary btn-sm" onClick={() => loadReport(page, pageSize)} disabled={loading}>
              <IconRefresh /> Refresh
            </button>
            <button className="btn btn-success btn-sm" onClick={handleDownload} disabled={dlLoading || loading || rows.length === 0}>
              {dlLoading ? <><span className="btn-spinner" /> Preparing…</> : <><IconDownload /> Download {dlFormat.toUpperCase()}</>}
            </button>
          </div>
        </div>

        {/* Filters */}
        <div className="report-filters">
          <div className="card-body">
            <div className="row g-3 align-items-end">

              <div className="col-12">
                <label className="form-label">Date</label>
                <DateRangePicker value={dateRange} onChange={(r) => { setPage(1); setDateRange(r); }} />
              </div>

              <div className="col-md-2 col-sm-6">
                <label className="form-label">
                  <IconMapPin /> Location
                  {loadingLocations && <span className="spinner-border spinner-border-sm ms-1" />}
                </label>
                <select className="form-select" value={location} onChange={(e) => { setPage(1); setLocation(e.target.value); }} disabled={loadingLocations}>
                  {locations.map((loc) => <option key={loc} value={loc}>{loc}</option>)}
                </select>
              </div>

              <div className="col-md-2 col-sm-6">
                <label className="form-label"><IconFileText /> Format</label>
                <select className="form-select" value={dlFormat} onChange={(e) => setDlFormat(e.target.value as typeof FORMATS[number])}>
                  {FORMATS.map((f) => <option key={f} value={f}>{f.toUpperCase()}</option>)}
                </select>
              </div>

            </div>
          </div>
        </div>

        {/* Table Card */}
        <div className="card">
          <div className="report-card-header">
            <h5>Staff Food Report</h5>
            <small>{location} &nbsp;·&nbsp; {dateLabel}</small>
          </div>

          <div className="card-body">
            <div className={`rpt-table-wrap table-responsive ${pageFlash ? 'rpt-page-flash' : ''}`}>
              <table className="report-table">
                <thead>
                  <tr>
                    <th className="text-center report-col-sno">S.No</th>
                    <th style={{ width: 115 }}>Emp Code</th>
                    <th>Name</th>
                    <th style={{ width: 115 }}>Location</th>
                    <th>Designation</th>
                    <th style={{ width: 120 }}>Place Type</th>
                    <th className="text-center" style={{ width: 90 }}>Breakfast</th>
                    <th className="text-center" style={{ width: 80 }}>Lunch</th>
                    <th className="text-center" style={{ width: 80 }}>Dinner</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 8 }).map((_, i) => (
                        <tr key={i} className="rpt-loading-row">
                          {Array.from({ length: 9 }).map((__, j) => <td key={j}>&nbsp;</td>)}
                        </tr>
                      ))
                    : pageRows.map((r, idx) => {
                        const get = (key: string) => r[key] ?? r[key[0].toUpperCase() + key.slice(1)] ?? r[key.toUpperCase()];
                        return (
                          <tr key={r.employeeNo ?? r.empCode ?? `row-${startIdx + idx}`}>
                            <td className="text-center rpt-num">{r.sNo ?? startIdx + idx + 1}</td>
                            <td style={{ fontFamily: 'var(--rpt-mono)', fontSize: 12.5 }}>{r.employeeNo ?? r.empCode ?? '—'}</td>
                            <td style={{ fontWeight: 500 }}>{r.name ?? r.employeeName ?? '—'}</td>
                            <td style={{ color: 'var(--rpt-text-secondary)', fontSize: 12.5 }}>{r.location ?? '—'}</td>
                            <td style={{ color: 'var(--rpt-text-secondary)', fontSize: 12.5 }}>{r.designation ?? '—'}</td>
                            <td style={{ fontSize: 12.5 }}>{r.placeType ?? '—'}</td>
                            <td className="text-center"><MealBadge value={get('breakfast')} /></td>
                            <td className="text-center"><MealBadge value={get('lunch')} /></td>
                            <td className="text-center"><MealBadge value={get('dinner')} /></td>
                          </tr>
                        );
                      })
                  }
                  {!loading && rows.length === 0 && (
                    <tr>
                      <td colSpan={9}>
                        <div className="rpt-empty-state">
                          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
                            <path d="M3 2h13l4 4v17H3z"/><path d="M7 8h8M7 12h8M7 16h5"/>
                          </svg>
                          <p>
                            No staff food data for <strong>{location}</strong> on <strong>{dateLabel}</strong>
                          </p>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>

                {/* Page totals footer */}
                {pageRows.length > 0 && (
                  <tfoot>
                    <tr className="tfoot-total">
                      <td colSpan={6} style={{ textAlign: 'right', paddingRight: 16 }}>Page Total</td>
                      <td className="text-center">{totals.breakfast}</td>
                      <td className="text-center">{totals.lunch}</td>
                      <td className="text-center">{totals.dinner}</td>
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>

            {/* Pagination */}
            {pageMeta && pageMeta.totalRecords > 0 && (
              <ReportPagination
                page={pageMeta.page}
                totalPages={pageMeta.totalPages}
                total={pageMeta.totalRecords}
                pageSize={pageMeta.pageSize}
                loading={loading}
                onPageChange={goToPage}
                pageSizeOptions={PAGE_SIZE_OPTIONS}
                onPageSizeChange={changePageSize}
                previousLabel="Previous"
                nextLabel="Next"
              />
            )}
          </div>
        </div>

      </div>
      <ToastContainer position="top-right" autoClose={2800} theme="colored" />
    </div>
  );
};

export default StaffFoodReportPage;

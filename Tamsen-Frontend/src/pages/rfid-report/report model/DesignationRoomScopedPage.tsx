import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import baseApi from "../../../components/common-api/apiClient";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";
import { getEffectiveClientCode, getStoredAuth } from "../../../core/auth/authStorage";
import { useAppSelector } from "../../../core/redux/store";

const REPORT = "/report-designation-rooms";
const OPTIONS = "/report-location-scope";
const CONFIG = "/report-location-config";
const CHOICE_SIZE = 100;
const MAX_EXPORT = 5000;
type Format = "pdf" | "xlsx" | "csv";
type Choice = { id: number; label: string };
type Page<T> = { rows: T[]; total: number; page: number; size: number };
type Room = {
  location: string; designation: string; employeeId: string; employeeName: string;
  roomNumber: string; tower: string; punchCount: number; expectedPunch: number;
  missingPunch: number; firstPunch: string; lastPunch: string; visitStatus: string;
};
type Result = {
  rows: Room[]; total: number; page: number; size: number;
  fromDate: string; toDate: string; timeZone: string;
};
type Filters = {
  fromDate: string; toDate: string; company: Choice | null; branch: Choice | null;
  location: Choice | null; tower: Choice | null; employeeSearch: string; designationSearch: string;
};
type Scope = { tenantId: number; clientCode: string; actorKey: string; username: string; canSelectHierarchy: boolean };

function todayIST() {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Kolkata", year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(new Date());
  return ["year", "month", "day"].map(type => parts.find(part => part.type === type)?.value ?? "").join("-");
}

function yesterdayIST() {
  const date = new Date(todayIST() + "T00:00:00Z");
  date.setUTCDate(date.getUTCDate() - 1);
  return date.toISOString().slice(0, 10);
}

function initialFilters(): Filters {
  const date = yesterdayIST();
  return { fromDate: date, toDate: date, company: null, branch: null, location: null, tower: null, employeeSearch: "", designationSearch: "" };
}

function validDateRange(from: string, to: string) {
  if (!from || !to || to > todayIST() || from > to) return false;
  const days = (Date.parse(to + "T00:00:00Z") - Date.parse(from + "T00:00:00Z")) / 86400000;
  return Number.isFinite(days) && days >= 0 && days <= 30;
}

function params(scope: Scope, filters: Filters) {
  return {
    tenantId: scope.tenantId,
    companyId: filters.company?.id, branchId: filters.branch?.id,
    locationId: filters.location?.id, towerId: filters.tower?.id,
    fromDate: filters.fromDate, toDate: filters.toDate, employeeSearch: filters.employeeSearch.trim(), designationSearch: filters.designationSearch.trim(),
  };
}

function keyFor(scope: Scope) {
  return ["designation-room-report", scope.actorKey, scope.tenantId, scope.clientCode] as const;
}

async function message(error: unknown, fallback: string) {
  const value = error as { response?: { data?: unknown }; message?: string } | null;
  let data = value?.response?.data;
  if (data instanceof Blob) {
    try { data = JSON.parse(await data.text()); } catch { data = undefined; }
  }
  const response = data as { message?: string } | null;
  return response?.message || value?.message || fallback;
}

function readError(error: unknown) {
  const value = error as { response?: { data?: { message?: string }; status?: number }; message?: string } | null;
  if (value?.response?.status === 503) return "RFID location ownership is not configured or the report schema is unavailable. Contact your administrator.";
  return value?.response?.data?.message || value?.message || "Unable to load report data.";
}

function ChoicePicker({ scope, label, path, request, value, onChange, enabled = true }: {
  scope: Scope; label: string; path: string; request: Record<string, unknown>;
  value: Choice | null; onChange: (choice: Choice | null) => void; enabled?: boolean;
}) {
  const [page, setPage] = useState(0);
  const query = useQuery({
    queryKey: [...keyFor(scope), "choices", path, request, page],
    queryFn: async ({ signal }) => (await baseApi.get<Page<Choice>>(path, {
      params: { ...request, tenantId: scope.tenantId, page, size: CHOICE_SIZE }, signal,
    })).data,
    enabled, retry: false, gcTime: 0, refetchOnWindowFocus: false,
  });
  const rows = query.data?.rows ?? [];
  const plural = label === "Company" ? "companies" : label === "Branch" ? "branches" : label.toLowerCase() + "s";
  return <div className="col-lg-3 col-md-6">
    <label className="form-label" htmlFor={"designation-" + label.toLowerCase()}>{label}</label>
    <select id={"designation-" + label.toLowerCase()} className="form-select" value={value?.id ?? ""}
      disabled={!enabled || query.isFetching || query.isError}
      onChange={event => onChange(rows.find(row => String(row.id) === event.target.value)
        ?? (String(value?.id) === event.target.value ? value : null))}>
      <option value="">{!enabled ? (label === "Tower" ? "Select a location first" : label === "Branch" ? "Select a company first" : "All") : "All " + plural}</option>
      {value && !rows.some(row => row.id === value.id) && <option value={value.id}>{value.label}</option>}
      {rows.map(row => <option key={row.id} value={row.id}>{row.label}</option>)}
    </select>
    {enabled && query.isFetching && <small className="text-muted">Loading {plural}…</small>}
    {enabled && query.isError && <div className="small text-danger mt-1" role="alert">{readError(query.error)} <button type="button" className="btn btn-link btn-sm p-0" onClick={() => void query.refetch()}>Retry</button></div>}
    {enabled && !query.isError && (query.data?.total ?? 0) > CHOICE_SIZE && <div className="d-flex gap-2 align-items-center mt-1">
      <button type="button" className="btn btn-sm btn-outline-secondary" disabled={!page || query.isFetching}
        onClick={() => setPage(page - 1)}>Previous</button>
      <small className="text-muted">{page * CHOICE_SIZE + 1}–{Math.min((page + 1) * CHOICE_SIZE, query.data?.total ?? 0)}</small>
      <button type="button" className="btn btn-sm btn-outline-secondary" disabled={query.isFetching || page >= 10000 || (page + 1) * CHOICE_SIZE >= (query.data?.total ?? 0)}
        onClick={() => setPage(page + 1)}>Next</button>
    </div>}
  </div>;
}

function ScopedDesignationReport({ scope }: { scope: Scope }) {
  const [draft, setDraft] = useState<Filters>(initialFilters);
  const [applied, setApplied] = useState<Filters | null>(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(25);
  const [run, setRun] = useState(0);
  const [format, setFormat] = useState<Format>("pdf");
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState("");
  const exportAbort = useRef<AbortController | null>(null);
  useEffect(() => () => exportAbort.current?.abort(), []);

  const update = (patch: Partial<Filters>) => {
    exportAbort.current?.abort();
    exportAbort.current = null;
    setExporting(false);
    setExportError("");
    setDraft(previous => ({ ...previous, ...patch }));
    setApplied(null);
    setPage(0);
  };
  const datesValid = validDateRange(draft.fromDate, draft.toDate);
  const hierarchy = { companyId: draft.company?.id, branchId: draft.branch?.id };
  const locationParams = { ...hierarchy, businessDate: draft.fromDate, activeOnly: false };
  const report = useQuery({
    queryKey: [...keyFor(scope), "rows", applied && params(scope, applied), page, size, run],
    queryFn: async ({ signal }) => (await baseApi.get<Result>(REPORT, {
      params: { ...params(scope, applied!), page, size }, signal,
    })).data,
    enabled: applied !== null,
    retry: false, gcTime: 0, refetchOnWindowFocus: false, refetchOnReconnect: false,
  });
  const apply = (event: FormEvent) => {
    event.preventDefault();
    if (!datesValid) return;
    setExportError("");
    setPage(0);
    setApplied({ ...draft });
    setRun(value => value + 1);
  };
  const download = async () => {
    if (!applied || !report.data || report.isFetching || report.isError || exporting
      || report.data.total > MAX_EXPORT) return;
    const controller = new AbortController();
    exportAbort.current = controller;
    setExporting(true);
    setExportError("");
    try {
      const response = await baseApi.get<Blob>(REPORT + "/export", {
        params: { ...params(scope, applied), format }, responseType: "blob", signal: controller.signal,
        timeout: 120_000,
      });
      // Do not trigger a download if login or master-selected tenant changes mid-request.
      if (controller.signal.aborted || getEffectiveClientCode() !== scope.clientCode
        || getStoredAuth()?.username !== scope.username) return;
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = `designation-room-report_${applied.fromDate}_${applied.toDate}.${format}`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) {
      if (!controller.signal.aborted) {
        const errorText = await message(error, "Unable to export report.");
        if (!controller.signal.aborted) setExportError(errorText);
      }
    } finally {
      if (exportAbort.current === controller) {
        exportAbort.current = null;
        setExporting(false);
      }
    }
  };
  const total = report.data?.total ?? 0;
  const hasResults = applied !== null && report.data !== undefined && !report.isError;
  return <>
    <div className="card mb-3">
      <div className="card-body">
        <form onSubmit={apply}>
          <div className="row g-3 align-items-end">
            <div className="col-lg-3 col-md-6">
              <label className="form-label" htmlFor="designation-from">From date (IST)</label>
              <input id="designation-from" type="date" className="form-control" required max={todayIST()} value={draft.fromDate}
                onChange={e => update({ fromDate: e.target.value, location: null, tower: null })} />
            </div>
            <div className="col-lg-3 col-md-6">
              <label className="form-label" htmlFor="designation-to">To date (IST)</label>
              <input id="designation-to" type="date" className="form-control" required max={todayIST()} min={draft.fromDate} value={draft.toDate}
                onChange={e => update({ toDate: e.target.value, location: null, tower: null })} />
            </div>
            {scope.canSelectHierarchy && <>
              <ChoicePicker scope={scope} label="Company" path={CONFIG + "/companies"} request={{}} value={draft.company}
                onChange={company => update({ company, branch: null, location: null, tower: null })} />
              <ChoicePicker key={draft.company?.id ?? "no-company"} scope={scope} label="Branch" path={CONFIG + "/branches"}
                request={{ companyId: draft.company?.id }} enabled={draft.company !== null} value={draft.branch}
                onChange={branch => update({ branch, location: null, tower: null })} />
            </>}
            <ChoicePicker key={`locations:${draft.company?.id}:${draft.branch?.id}:${draft.fromDate}`}
              scope={scope} label="Location" path={OPTIONS + "/locations"} request={locationParams} enabled={datesValid}
              value={draft.location} onChange={location => update({ location, tower: null })} />
            <ChoicePicker key={`towers:${draft.location?.id}:${draft.fromDate}`} scope={scope} label="Tower"
              path={OPTIONS + `/locations/${draft.location?.id ?? 0}/towers`} request={locationParams}
              enabled={datesValid && draft.location !== null} value={draft.tower} onChange={tower => update({ tower })} />
            <div className="col-lg-3 col-md-6">
              <label className="form-label" htmlFor="designation-employee-search">Employee ID or name</label>
              <input id="designation-employee-search" className="form-control" placeholder="Starts with…" value={draft.employeeSearch}
                maxLength={100} onChange={e => update({ employeeSearch: e.target.value })} />
            </div>
            <div className="col-lg-3 col-md-6">
              <label className="form-label" htmlFor="designation-search">Designation</label>
              <input id="designation-search" className="form-control" placeholder="Starts with…" value={draft.designationSearch}
                maxLength={100} onChange={e => update({ designationSearch: e.target.value })} />
            </div>
            <div className="col-lg-3 col-md-6 d-flex gap-2">
              <button type="submit" className="btn btn-primary" disabled={!datesValid || exporting || (applied !== null && report.isFetching)}>
                <i className="ti ti-search me-1" />Apply filters
              </button>
              <button type="button" className="btn btn-outline-secondary" onClick={() => update(initialFilters())}>Reset</button>
            </div>
          </div>
          {!datesValid && <div className="text-danger small mt-2" role="alert">Choose up to 31 inclusive days, ending no later than today.</div>}
        </form>
      </div>
    </div>

    <div className="card">
      <div className="card-header d-flex flex-wrap align-items-center gap-2 justify-content-between">
        <div>
          <h5 className="mb-1">Designation room visits</h5>
          {applied && <small className="text-muted">{applied.fromDate} to {applied.toDate} (IST)</small>}
        </div>
        <div className="d-flex flex-wrap gap-2 align-items-center">
          <label className="visually-hidden" htmlFor="designation-format">Export format</label>
          <select id="designation-format" className="form-select form-select-sm" style={{ width: 105 }}
            value={format} disabled={exporting} onChange={e => setFormat(e.target.value as Format)}>
            <option value="pdf">PDF</option><option value="xlsx">Excel</option><option value="csv">CSV</option>
          </select>
          <button className="btn btn-sm btn-outline-primary" type="button" disabled={!hasResults || total > MAX_EXPORT || report.isFetching || exporting}
            onClick={() => void download()}><i className="ti ti-download me-1" />{exporting ? "Exporting..." : "Export all"}</button>
        </div>
      </div>
      <div className="card-body">
        {exportError && <div className="alert alert-danger" role="alert">{exportError}</div>}
        {hasResults && total > MAX_EXPORT && <div className="alert alert-warning">Export is limited to {MAX_EXPORT.toLocaleString("en-IN")} rows. Narrow the filters to export all matching rows.</div>}
        {!applied ? <div className="text-muted py-4 text-center">Choose filters and apply them to load the report.</div>
          : report.isFetching ? <div className="py-4 text-center" role="status"><span className="spinner-border spinner-border-sm me-2" />Loading report...</div>
          : report.isError ? <div className="alert alert-danger" role="alert">{readError(report.error)} <button type="button" className="btn btn-sm btn-outline-secondary ms-2" onClick={() => void report.refetch()}>Retry</button></div>
          : hasResults ? <>
            <div className="table-responsive">
              <table className="table table-hover align-middle mb-0">
                <thead className="table-light"><tr>
                  {["Location", "Designation", "Employee ID", "Name", "Room", "Tower", "Actual", "Expected", "Missing", "First entry (time)", "Last entry (time)", "Visit status"].map(label => <th key={label}>{label}</th>)}
                </tr></thead>
                <tbody>
                  {(report.data?.rows ?? []).map((room, index) => <tr key={page * size + index}>
                    <td>{room.location}</td><td>{room.designation}</td><td>{room.employeeId}</td>
                    <td className="fw-medium">{room.employeeName}</td><td>{room.roomNumber}</td>
                    <td>{room.tower || "Unknown"}</td><td>{room.punchCount}</td><td>{room.expectedPunch}</td>
                    <td>{room.missingPunch}</td><td>{room.firstPunch || "Unknown"}</td><td>{room.lastPunch || "Unknown"}</td>
                    <td><span className={room.missingPunch > 0 ? "badge bg-danger-transparent text-danger" : "badge bg-success-transparent text-success"}>{room.visitStatus}</span></td>
                  </tr>)}
                  {!report.data?.rows.length && <tr><td colSpan={12} className="text-center text-muted py-4">
                    {total === 0 ? "No matching visits with verified ownership for the full selected period." : "No records on this page."}
                  </td></tr>}
                </tbody>
              </table>
            </div>
            <div className="d-flex flex-wrap align-items-center justify-content-between gap-2 mt-3">
              <div className="d-flex align-items-center gap-2">
                <label className="small" htmlFor="designation-page-size">Rows per page</label>
                <select id="designation-page-size" className="form-select form-select-sm" style={{ width: 80 }} value={size}
                  onChange={e => { setSize(Number(e.target.value)); setPage(0); }}>
                  {[10, 25, 50, 100].map(n => <option key={n} value={n}>{n}</option>)}
                </select>
                <small className="text-muted">{total === 0 || page * size >= total ? "0 records" : `${page * size + 1}–${Math.min((page + 1) * size, total)} of ${total}`}</small>
              </div>
              <div className="btn-group">
                <button type="button" className="btn btn-sm btn-outline-secondary" disabled={page === 0 || report.isFetching}
                  onClick={() => setPage(page - 1)}>Previous</button>
                <button type="button" className="btn btn-sm btn-outline-secondary" disabled={(page + 1) * size >= total || page >= 10000 || report.isFetching}
                  onClick={() => setPage(page + 1)}>Next</button>
              </div>
            </div>
          </> : null}
      </div>
      <div className="card-footer small text-muted">Actual is the recorded punch count for each employee and room; expected uses the existing designation interval across the inclusive date range. First and last entry are times of day, not full timestamps. Only locations verified for the entire selected period are included.</div>
    </div>
  </>;
}

export default function DesignationRoomScopedPage() {
  const user = useAppSelector(state => state.auth.user);
  const { isMasterAdmin, tenantId, clientCode, tenants, selectTenant, isLoadingTenants } = useAdministrativeTenantScope();
  const actorKey = JSON.stringify([user?.username, user?.userType, user?.selectedRoleId, user?.companyId, user?.branchId]);
  const activeTenants = tenants.filter(tenant => !!tenant.clientCode && (!tenant.status || tenant.status.toUpperCase() === "ACTIVE"));
  return <div className="page-wrapper" id="main-content">
    <div className="content">
      <div className="mb-3">
        <h2 className="mb-1">Designation Room Report</h2>
        <p className="text-muted mb-0">Review employee room visits, expected punches and missing visits by designation.</p>
      </div>
      {isMasterAdmin && <MasterTenantSelector tenantRequired tenantId={tenantId} tenants={activeTenants} onChange={selectTenant} isLoading={isLoadingTenants} />}
      {user && tenantId && clientCode ? <ScopedDesignationReport key={actorKey + ":" + tenantId + ":" + clientCode}
        scope={{ tenantId, clientCode, actorKey, username: user.username,
          canSelectHierarchy: user.userType === "MASTERADMIN" || user.userType === "SUPERADMIN" }} />
        : <div className="alert alert-info">{isMasterAdmin ? "Select a tenant to view its designation room visits." : "Tenant session context is missing. Please log in again."}</div>}
    </div>
    <CommonFooter />
  </div>;
}

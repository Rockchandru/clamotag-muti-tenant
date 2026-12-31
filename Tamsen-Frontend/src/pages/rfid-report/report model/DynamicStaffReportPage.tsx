import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import baseApi from "../../../components/common-api/apiClient";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { Link } from "react-router-dom";
import { useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";
import { getEffectiveClientCode, getStoredAuth } from "../../../core/auth/authStorage";
import { useAppSelector } from "../../../core/redux/store";

const REPORT = "/report-dynamic-summary";
const OPTIONS = "/report-location-scope";
const CHOICE_SIZE = 100;
const MAX_EXPORT = 5000;
type Format = "pdf" | "xlsx" | "csv";
type Choice = { id: number; label: string };
type Page<T> = { rows: T[]; total: number; page: number; size: number };
type TowerCount = { towerId: number; label: string; count: number | null; coveredDays: number };
type StaffRow = { locationId: number; location: string; employeeId: string; employeeName: string; designation: string;
  employeeDays: number; total: number; expected: number; missing: number; rawCount: number; towers: TowerCount[] };
type Result = { rows: StaffRow[]; total: number | null; page: number; size: number; ready: boolean;
  coverage: { plannedLocationDays: number; preparedLocationDays: number }; fromDate: string; toDate: string; timeZone: string };
type Mode = "summary" | "employee" | "tower";
const TITLES: Record<Mode, string> = {summary:"Summary Report",employee:"Employee Report",tower:"Tower Report"};
type Filters = {
  fromDate: string; toDate: string;
  location: Choice | null; tower: Choice | null; employeeSearch: string; employeeId: string;
};
type Scope = { tenantId: number; clientCode: string; actorKey: string; username: string };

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
  return { fromDate: date, toDate: date, location: null, tower: null, employeeSearch: "", employeeId: "" };
}

function validDateRange(from: string, to: string) {
  if (!from || !to || to >= todayIST() || from > to) return false;
  const days = (Date.parse(to + "T00:00:00Z") - Date.parse(from + "T00:00:00Z")) / 86400000;
  return Number.isFinite(days) && days >= 0 && days <= 30;
}

function params(scope: Scope, filters: Filters) {
  return {
    tenantId: scope.tenantId,
    locationId: filters.location?.id, towerId: filters.tower?.id,
    fromDate: filters.fromDate, toDate: filters.toDate, employeeSearch: filters.employeeSearch.trim(), employeeId: filters.employeeId.trim(),
  };
}

function keyFor(scope: Scope) {
  return ["dynamic-staff-report", scope.actorKey, scope.tenantId, scope.clientCode] as const;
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
  if (value?.response?.status === 503) return "Dynamic report schema or RFID location ownership is unavailable. Contact your administrator.";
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
  const plural = label.toLowerCase() + "s";
  return <div className="col-lg-3 col-md-6">
    <label className="form-label" htmlFor={"dynamic-staff-" + label.toLowerCase()}>{label}</label>
    <select id={"dynamic-staff-" + label.toLowerCase()} className="form-select" value={value?.id ?? ""}
      disabled={!enabled || query.isFetching || query.isError}
      onChange={event => onChange(rows.find(row => String(row.id) === event.target.value)
        ?? (String(value?.id) === event.target.value ? value : null))}>
      <option value="">{!enabled ? (label === "Tower" ? "Select a location first" : "All") : "All " + plural}</option>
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

function ScopedDynamicReport({scope, mode}: {scope: Scope; mode: Mode}) {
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
    setExporting(false); setExportError("");
    setDraft(previous => ({ ...previous, ...patch }));
    setApplied(null); setPage(0);
  };
  const datesValid = validDateRange(draft.fromDate, draft.toDate);
  const searchValid = mode !== "employee" || !!(draft.employeeId.trim() || draft.employeeSearch.trim());
  const locationParams = { businessDate: draft.fromDate, activeOnly: false };
  const report = useQuery({
    queryKey: [...keyFor(scope), mode, "rows", applied && params(scope, applied), page, size, run],
    queryFn: async ({signal}) => (await baseApi.get<Result>(REPORT, {
      params: {...params(scope, applied!), page, size}, signal, timeout: 120_000,
    })).data,
    enabled: applied !== null, retry: false, gcTime: 0, refetchOnWindowFocus: false, refetchOnReconnect: false,
  });
  // Current/historical master choices only define display columns. Counts come
  // exclusively from prepared payloads; a missing tower is not an invented zero.
  const towerColumns = useQuery({
    queryKey: [...keyFor(scope), "columns", applied?.location?.id, applied?.fromDate],
    queryFn: async ({signal}) => (await baseApi.get<Page<Choice>>(
      OPTIONS + "/locations/" + applied!.location!.id + "/towers",
      {params:{tenantId:scope.tenantId,businessDate:applied!.fromDate,activeOnly:false,page:0,size:CHOICE_SIZE},signal})).data,
    enabled: !!(applied?.location && !applied.tower && report.data?.ready),
    retry:false,gcTime:0,refetchOnWindowFocus:false,
  });
  const data = report.data;
  const rows = data?.rows ?? [];
  const total = data?.total ?? 0;
  const ready = applied !== null && data?.ready === true && typeof data.total === "number" && !report.isError;
  const candidates = applied?.tower ? [applied.tower] :
    towerColumns.data && towerColumns.data.total <= CHOICE_SIZE && !towerColumns.isError ? towerColumns.data.rows : [];
  const columns = applied?.location && candidates.length > 0 &&
    rows.every(r => r.towers.every(t => candidates.some(c => c.id === t.towerId))) ? candidates : [];
  const breakdown = columns.length === 0;
  const apply = (event: FormEvent) => {
    event.preventDefault();
    if (!datesValid || !searchValid) return;
    setExportError(""); setPage(0); setApplied({...draft}); setRun(n=>n+1);
  };
  const download = async () => {
    if (!applied || !ready || total > MAX_EXPORT || report.isFetching || exporting) return;
    const controller = new AbortController();
    exportAbort.current = controller; setExporting(true); setExportError("");
    try {
      const response = await baseApi.get<Blob>(REPORT + "/export", {
        params:{...params(scope,applied),format},responseType:"blob",signal:controller.signal,timeout:120_000,
      });
      if (controller.signal.aborted || getEffectiveClientCode() !== scope.clientCode ||
          getStoredAuth()?.username !== scope.username) return;
      const href = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = href; link.download = `${mode}-report_${applied.fromDate}_${applied.toDate}.${format}`;
      document.body.appendChild(link); link.click(); link.remove();
      window.setTimeout(()=>URL.revokeObjectURL(href),1000);
    } catch (err) {
      if (!controller.signal.aborted) {
        const msg = await message(err,"Unable to export report.");
        if (!controller.signal.aborted) setExportError(msg);
      }
    } finally {
      if (exportAbort.current === controller) { exportAbort.current=null;setExporting(false); }
    }
  };

  return <>
    <div className="card mb-3"><div className="card-body">
      <form onSubmit={apply}>
        <div className="row g-3 align-items-end">
          <div className="col-lg-3 col-md-6"><label className="form-label" htmlFor="dynamic-staff-from">From date (IST)</label>
            <input id="dynamic-staff-from" type="date" className="form-control" required max={yesterdayIST()} value={draft.fromDate}
              onChange={e=>update({fromDate:e.target.value,location:null,tower:null})}/></div>
          <div className="col-lg-3 col-md-6"><label className="form-label" htmlFor="dynamic-staff-to">To date (IST)</label>
            <input id="dynamic-staff-to" type="date" className="form-control" required max={yesterdayIST()} min={draft.fromDate} value={draft.toDate}
              onChange={e=>update({toDate:e.target.value,location:null,tower:null})}/></div>
          <ChoicePicker key={`locations:${draft.fromDate}`} scope={scope} label="Location" path={OPTIONS+"/locations"}
            request={locationParams} enabled={datesValid} value={draft.location} onChange={location=>update({location,tower:null})}/>
          <ChoicePicker key={`towers:${draft.location?.id}:${draft.fromDate}`} scope={scope} label="Tower"
            path={OPTIONS+`/locations/${draft.location?.id ?? 0}/towers`} request={locationParams}
            enabled={datesValid && draft.location!==null} value={draft.tower} onChange={tower=>update({tower})}/>
          <div className="col-lg-3 col-md-6"><label className="form-label" htmlFor="dynamic-staff-employee">Employee ID or name</label>
            <input id="dynamic-staff-employee" className="form-control" placeholder="Starts with…" maxLength={100}
              value={draft.employeeSearch} onChange={e=>update({employeeSearch:e.target.value,employeeId:""})}/></div>
          <div className="col-lg-3 col-md-6"><label className="form-label" htmlFor="dynamic-staff-exact">Exact employee ID</label>
            <input id="dynamic-staff-exact" className="form-control" placeholder="Optional" maxLength={50}
              value={draft.employeeId} onChange={e=>update({employeeId:e.target.value,employeeSearch:""})}/></div>
          <div className="col-lg-3 col-md-6 d-flex gap-2">
            <button type="submit" className="btn btn-primary" disabled={!datesValid || !searchValid || exporting || (applied!==null && report.isFetching)}>
              <i className="ti ti-search me-1"/>Apply filters</button>
            <button type="button" className="btn btn-outline-secondary" onClick={()=>update(initialFilters())}>Reset</button>
          </div>
        </div>
        {!datesValid && <p className="text-danger small mt-2 mb-0" role="alert">Choose up to 31 completed business days.</p>}
        {!searchValid && <p className="small text-muted mt-2 mb-0">Enter an employee ID or name to run the Employee Report.</p>}
      </form>
    </div></div>
    <div className="card">
      <div className="card-header d-flex flex-wrap align-items-center justify-content-between gap-2">
        <div><h5 className="mb-1">Employee punch results</h5>{applied && <small className="text-muted">{applied.fromDate} to {applied.toDate} (IST)</small>}</div>
        <div className="d-flex gap-2 align-items-center">
          <label className="visually-hidden" htmlFor="dynamic-staff-format">Export format</label>
          <select id="dynamic-staff-format" className="form-select form-select-sm" style={{width:105}} value={format}
            disabled={exporting} onChange={e=>setFormat(e.target.value as Format)}><option value="pdf">PDF</option><option value="xlsx">Excel</option><option value="csv">CSV</option></select>
          <button type="button" className="btn btn-outline-primary btn-sm" disabled={!ready || report.isFetching || exporting || total>MAX_EXPORT}
            onClick={()=>void download()}><i className="ti ti-download me-1"/>{exporting?"Exporting…":"Export all"}</button>
        </div>
      </div>
      <div className="card-body">
        {exportError && <div className="alert alert-danger" role="alert">{exportError}</div>}
        {ready && total>MAX_EXPORT && <div className="alert alert-warning">Export is limited to {MAX_EXPORT.toLocaleString("en-IN")} rows. Narrow the filters.</div>}
        {!applied ? <div className="text-center py-4 text-muted">Choose filters and apply them to load the report.</div>
        : report.isFetching ? <div className="text-center py-4" role="status"><span className="spinner-border spinner-border-sm me-2"/>Loading report…</div>
        : report.isError ? <div className="alert alert-danger" role="alert">{readError(report.error)} <button type="button" className="btn btn-sm btn-outline-secondary ms-2" onClick={()=>void report.refetch()}>Retry</button></div>
        : data && !data.ready ? <div className="alert alert-warning mb-0" role="status">
           <strong>Report history is not fully prepared.</strong>
           <div>{data.coverage.preparedLocationDays} of {data.coverage.plannedLocationDays} location-days are ready. Narrow the period or ask your administrator to prepare the verified history. Missing history is not zero.</div>
           <button type="button" className="btn btn-sm btn-outline-secondary mt-2" onClick={()=>void report.refetch()}>Check again</button>
          </div>
        : ready ? <>
          <div className="table-responsive">
            <table className="table table-hover align-middle mb-0">
              <thead className="table-light"><tr>
                {["Location","Employee ID","Name","Designation","Days"].map(label=><th key={label}>{label}</th>)}
                {breakdown?<th>Tower counts</th>:columns.map(c=><th key={c.id}>{c.label}</th>)}
                {["Actual","Expected","Missing","Raw"].map(label=><th key={label}>{label}</th>)}
              </tr></thead>
              <tbody>
                {rows.map(r=><tr key={JSON.stringify([r.locationId,r.employeeId])}>
                  <td>{r.location}</td><td>{r.employeeId}</td><td className="fw-medium">{r.employeeName}</td>
                  <td>{r.designation}</td><td>{r.employeeDays}</td>
                  {breakdown?<td>{r.towers.map(t=><span className="d-inline-block me-3" key={t.towerId}>{t.label}: {t.count??"—"}</span>)}</td>:
                    columns.map(c=><td key={c.id}>{r.towers.find(t=>t.towerId===c.id)?.count??"—"}</td>)}
                  <td>{r.total}</td><td>{r.expected}</td><td className={r.missing>0?"text-danger":""}>{r.missing}</td><td>{r.rawCount}</td>
                </tr>)}
                {!rows.length && <tr><td colSpan={9+(breakdown?1:columns.length)} className="text-center text-muted py-4">No matching employee records in the prepared history.</td></tr>}
              </tbody>
            </table>
          </div>
          <div className="d-flex flex-wrap align-items-center justify-content-between gap-2 mt-3">
            <div className="d-flex align-items-center gap-2"><label htmlFor="dynamic-staff-size" className="small">Rows per page</label>
              <select id="dynamic-staff-size" className="form-select form-select-sm" style={{width:80}} value={size} onChange={e=>{setSize(Number(e.target.value));setPage(0);}}>
                {[10,25,50,100].map(n=><option value={n} key={n}>{n}</option>)}</select>
              <small className="text-muted">{total===0||page*size>=total?"0 records":`${page*size+1}–${Math.min((page+1)*size,total)} of ${total}`}</small></div>
            <div className="btn-group">
              <button type="button" className="btn btn-sm btn-outline-secondary" disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</button>
              <button type="button" className="btn btn-sm btn-outline-secondary" disabled={(page+1)*size>=total||page>=10000} onClick={()=>setPage(p=>p+1)}>Next</button>
            </div>
          </div>
        </>:null}
      </div>
      <div className="card-footer small text-muted">Each row represents one employee at one verified location. “—” means a tower has incomplete or unavailable history, not zero punches.</div>
    </div>
  </>;
}

export default function DynamicStaffReportPage({mode}:{mode:Mode}) {
  const user=useAppSelector(state=>state.auth.user);
  const {isMasterAdmin,tenantId,clientCode}=useAdministrativeTenantScope();
  const actorKey=JSON.stringify([user?.username,user?.userType,user?.selectedRoleId,user?.companyId,user?.branchId]);
  return <div className="page-wrapper" id="main-content"><div className="content">
    <div className="mb-3"><h2 className="mb-1">{TITLES[mode]}</h2></div>
    {user && tenantId && clientCode ? <ScopedDynamicReport key={actorKey+":"+tenantId+":"+clientCode+":"+mode}
      scope={{tenantId,clientCode,actorKey,username:user.username}} mode={mode}/>
      : <div className="alert alert-info">{isMasterAdmin?<>Select a tenant on the <Link to="/index">Dashboard</Link> first.</>:"Tenant session context is missing. Please log in again."}</div>}
    </div><CommonFooter/></div>;
}

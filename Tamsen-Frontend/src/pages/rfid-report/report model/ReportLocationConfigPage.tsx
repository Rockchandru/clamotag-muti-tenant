import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Modal } from "react-bootstrap";
import baseApi from "../../../components/common-api/apiClient";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";
import { useAppSelector } from "../../../core/redux/store";
import Error403 from "../../authentication/error-403/error403";

const API = "/report-location-config";
const DEFAULT_SIZE = 25;

type ConfigStatus = { tenantId: number; clientCode: string; schemaReady: boolean; writesEnabled: boolean };
type Page<T> = { rows: T[]; total: number; page: number; size: number };
type Choice = { id: number; label: string };
type LocationRow = {
  id: number; location: string; status: "ACTIVE" | "INACTIVE" | "UNMAPPED" | "CONFLICT";
  masterActive: boolean; configActive: boolean; companyId: number | null; companyName: string | null;
  branchId: number | null; branchName: string | null; verifiedFrom: string | null; activeTowerCount: number;
};
type TowerRow = { id: number; tower: string; active: boolean };
type SourceRow = { location: string };
type ScopeProps = { tenantId: number; clientCode: string };

function scopeKey(scope: ScopeProps) {
  return ["report-location-config", scope.tenantId, scope.clientCode] as const;
}

async function get<T>(path: string, tenantId: number, params: Record<string, unknown>, signal: AbortSignal) {
  const response = await baseApi.get<T>(API + path, { params: { ...params, tenantId }, signal });
  return response.data;
}

function errorMessage(error: unknown, fallback = "Unable to load RFID configuration.") {
  const value = error as { response?: { data?: { message?: string } }; message?: string } | null;
  return value?.response?.data?.message || value?.message || fallback;
}

function todayIST() {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Kolkata", year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(new Date());
  const part = (type: string) => parts.find(p => p.type === type)?.value ?? "";
  return [part("year"), part("month"), part("day")].join("-");
}

function previousDays(days: number) {
  const date = new Date(todayIST() + "T00:00:00Z");
  date.setUTCDate(date.getUTCDate() - days);
  return date.toISOString().slice(0, 10);
}

function useDebounced(value: string) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timeout = window.setTimeout(() => setDebounced(value), 300);
    return () => window.clearTimeout(timeout);
  }, [value]);
  return debounced;
}

function Pager({ page, size, total, onPage, busy }: {
  page: number; size: number; total: number; onPage: (page: number) => void; busy?: boolean;
}) {
  return (
    <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 py-2">
      <small className="text-muted">
        {total === 0 ? "0 records" : `${page * size + 1}–${Math.min((page + 1) * size, total)} of ${total}`}
      </small>
      <div className="btn-group">
        <button className="btn btn-sm btn-outline-secondary" type="button"
          disabled={busy || page === 0} onClick={() => onPage(page - 1)}>Previous</button>
        <button className="btn btn-sm btn-outline-secondary" type="button"
          disabled={busy || (page + 1) * size >= total || page >= 10000}
          onClick={() => onPage(page + 1)}>Next</button>
      </div>
    </div>
  );
}

function ChoicePicker({ scope, kind, companyId, value, onChange, disabled }: {
  scope: ScopeProps; kind: "companies" | "branches"; companyId?: number;
  value: Choice | null; onChange: (choice: Choice | null) => void; disabled: boolean;
}) {
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const q = useDebounced(search);
  const enabled = kind === "companies" || companyId !== undefined;
  const query = useQuery({
    queryKey: [...scopeKey(scope), kind, companyId, q, page],
    queryFn: ({ signal }) => get<Page<Choice>>("/" + kind, scope.tenantId, { companyId, q, page, size: 100 }, signal),
    enabled,
  });
  const rows = query.data?.rows ?? [];
  const label = kind === "companies" ? "Company" : "Branch";
  return (
    <div className="mb-3">
      <label className="form-label" htmlFor={kind + "-select"}>{label}</label>
      <input className="form-control form-control-sm mb-2" placeholder={`Search ${label.toLowerCase()}`}
        aria-label={`Search ${label.toLowerCase()}`} maxLength={100} value={search}
        disabled={disabled || !enabled}
        onChange={e => { setPage(0); setSearch(e.target.value); }} />
      <select className="form-select" id={kind + "-select"} value={value?.id ?? ""}
        disabled={disabled || !enabled || query.isFetching || query.isError} required
        onChange={e => onChange(rows.find(row => String(row.id) === e.target.value) ?? (String(value?.id) === e.target.value ? value : null))}>
        <option value="">{!enabled ? "Select a company first" : query.isFetching ? "Loading..." : `Select ${label.toLowerCase()}`}</option>
        {value && !rows.some(row => row.id === value.id) && <option value={value.id}>{value.label}</option>}
        {rows.map(row => <option key={row.id} value={row.id}>{row.label}</option>)}
      </select>
      {query.isError && <div role="alert" className="text-danger small mt-1">{errorMessage(query.error)}</div>}
      {(query.data?.total ?? 0) > 100 &&
        <Pager page={page} size={100} total={query.data?.total ?? 0} onPage={setPage} busy={disabled || query.isFetching} />}
    </div>
  );
}

function CreateMappingModal({ scope, initialLocation, onClose, onSaved }: {
  scope: ScopeProps; initialLocation: string | null; onClose: () => void; onSaved: () => void;
}) {
  const [company, setCompany] = useState<Choice | null>(null);
  const [branch, setBranch] = useState<Choice | null>(null);
  const [location, setLocation] = useState(initialLocation ?? "");
  const [verifiedFrom, setVerifiedFrom] = useState("");
  const [towerText, setTowerText] = useState("");
  const [confirmed, setConfirmed] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const save = async (event: FormEvent) => {
    event.preventDefault();
    if (!company || !branch || !location || !confirmed || !verifiedFrom || saving) return;
    setSaving(true);
    setError("");
    try {
      const towers = towerText.split(/\r?\n/).filter(line => line.length > 0);
      await baseApi.post(API + "/locations", {
        companyId: company.id, branchId: branch.id, location, verifiedFrom, confirmed, towers,
      }, { params: { tenantId: scope.tenantId } });
      onSaved();
    } catch (err) {
      setError(errorMessage(err, "Unable to create mapping."));
    } finally {
      setSaving(false);
    }
  };
  return (
    <Modal show onHide={() => { if (!saving) onClose(); }} backdrop={saving ? "static" : true} keyboard={!saving} centered size="lg">
      <Modal.Header closeButton={!saving}><Modal.Title>Configure RFID location</Modal.Title></Modal.Header>
      <form onSubmit={save}>
        <Modal.Body>
          <div className="alert alert-info py-2 small">
            Select the actual owner of this source location. Company, branch, source label and verified history start cannot be reassigned by normal edits.
          </div>
          <div className="row">
            <div className="col-md-6">
              <ChoicePicker scope={scope} kind="companies" value={company} disabled={saving}
                onChange={value => { setCompany(value); setBranch(null); setConfirmed(false); }} />
            </div>
            <div className="col-md-6">
              <ChoicePicker key={company?.id ?? "none"} scope={scope} kind="branches"
                companyId={company?.id} value={branch} disabled={saving}
                onChange={value => { setBranch(value); setConfirmed(false); }} />
            </div>
          </div>
          <div className="mb-3">
            <label htmlFor="mapping-location" className="form-label">Exact RFID source location</label>
            <input className="form-control" id="mapping-location" required maxLength={100} value={location}
              readOnly={initialLocation !== null} disabled={saving}
              onChange={e => { setLocation(e.target.value); setConfirmed(false); }} />
            <div className="form-text">Use the exact source spelling. Do not rename or merge existing site labels.</div>
          </div>
          <div className="mb-3">
            <label htmlFor="mapping-verified-date" className="form-label">Ownership verified from (IST)</label>
            <input id="mapping-verified-date" className="form-control" type="date" max={todayIST()} required
              value={verifiedFrom} disabled={saving}
              onChange={e => { setVerifiedFrom(e.target.value); setConfirmed(false); }} />
            <div className="form-text">Earlier data stays unresolved. Select only the earliest date you have confirmed.</div>
          </div>
          <div className="mb-3">
            <label htmlFor="mapping-towers" className="form-label">New tower names (optional)</label>
            <textarea id="mapping-towers" className="form-control" rows={3} value={towerText} disabled={saving}
              placeholder={"T1\nNorth"} onChange={e => setTowerText(e.target.value)} />
            <div className="form-text">One new name per line, maximum 10 characters each. Existing tower masters are retained.</div>
          </div>
          <div className="form-check">
            <input id="mapping-confirm" className="form-check-input" required type="checkbox" checked={confirmed}
              disabled={saving} onChange={e => setConfirmed(e.target.checked)} />
            <label className="form-check-label" htmlFor="mapping-confirm">
              I have verified that this source location belongs to the selected company and branch from the date above.
            </label>
          </div>
          {error && <div className="alert alert-danger mt-3 mb-0" role="alert">{error}</div>}
        </Modal.Body>
        <Modal.Footer>
          <button type="button" className="btn btn-outline-secondary" disabled={saving} onClick={onClose}>Cancel</button>
          <button type="submit" className="btn btn-primary"
            disabled={saving || !company || !branch || !confirmed || !verifiedFrom || !location}>
            {saving ? "Saving..." : "Save configuration"}
          </button>
        </Modal.Footer>
      </form>
    </Modal>
  );
}

function TowerModal({ scope, row, writable, onClose }: {
  scope: ScopeProps; row: LocationRow; writable: boolean; onClose: () => void;
}) {
  const client = useQueryClient();
  const [page, setPage] = useState(0);
  const [tower, setTower] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const mayEdit = writable && row.status !== "CONFLICT" && row.status !== "UNMAPPED";
  const key = [...scopeKey(scope), "towers", row.id];
  const list = useQuery({
    queryKey: [...key, page],
    queryFn: ({ signal }) => get<Page<TowerRow>>(`/locations/${row.id}/towers`, scope.tenantId, { page, size: DEFAULT_SIZE }, signal),
  });
  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: key }),
      client.invalidateQueries({ queryKey: [...scopeKey(scope), "locations"] }),
    ]);
  };
  const add = async (event: FormEvent) => {
    event.preventDefault();
    if (!mayEdit || !tower || busy) return;
    setBusy(true); setError("");
    try {
      await baseApi.post(API + `/locations/${row.id}/towers`, { tower }, { params: { tenantId: scope.tenantId } });
      setTower(""); setPage(0); await refresh();
    } catch (err) {
      setError(errorMessage(err, "Unable to add tower."));
    } finally { setBusy(false); }
  };
  const toggle = async (item: TowerRow) => {
    if (!mayEdit || busy || !window.confirm(`${item.active ? "Deactivate" : "Activate"} tower ${item.tower}? Historical records are retained.`)) return;
    setBusy(true); setError("");
    try {
      await baseApi.patch(API + `/locations/${row.id}/towers/${item.id}`, { active: !item.active }, { params: { tenantId: scope.tenantId } });
      await refresh();
    } catch (err) { setError(errorMessage(err)); }
    finally { setBusy(false); }
  };
  return (
    <Modal show onHide={() => { if (!busy) onClose(); }} backdrop={busy ? "static" : true} keyboard={!busy} centered>
      <Modal.Header closeButton={!busy}><Modal.Title>Towers · {row.location}</Modal.Title></Modal.Header>
      <Modal.Body>
        {mayEdit ? <form className="d-flex gap-2 mb-3" onSubmit={add}>
          <input className="form-control" aria-label="New tower name" placeholder="Exact tower name" maxLength={10}
            required value={tower} disabled={busy} onChange={e => setTower(e.target.value)} />
          <button className="btn btn-primary text-nowrap" type="submit" disabled={!tower || busy}>Add tower</button>
        </form> : <div className="text-muted small mb-3">Read-only until location ownership is verified and writes are enabled.</div>}
        {error && <div className="alert alert-danger" role="alert">{error}</div>}
        {list.isFetching ? <div role="status" className="text-muted">Loading towers...</div>
          : list.isError ? <div className="alert alert-danger" role="alert">{errorMessage(list.error)}</div>
          : <div className="table-responsive">
            <table className="table align-middle mb-0">
              <thead><tr><th>Tower</th><th>Status</th><th>Action</th></tr></thead>
              <tbody>
                {(list.data?.rows ?? []).map(item => <tr key={item.id}>
                  <td>{item.tower}</td>
                  <td><span className={`badge ${item.active ? "bg-success" : "bg-secondary"}`}>{item.active ? "Active" : "Inactive"}</span></td>
                  <td><button type="button" className="btn btn-sm btn-outline-secondary" disabled={!mayEdit || busy}
                    onClick={() => void toggle(item)}>{item.active ? "Deactivate" : "Activate"}</button></td>
                </tr>)}
                {!list.data?.rows.length && <tr><td colSpan={3} className="text-center text-muted py-3">No towers configured.</td></tr>}
              </tbody>
            </table>
            <Pager page={page} size={DEFAULT_SIZE} total={list.data?.total ?? 0} onPage={setPage} busy={busy} />
          </div>}
      </Modal.Body>
      <Modal.Footer><button className="btn btn-outline-secondary" disabled={busy} onClick={onClose}>Close</button></Modal.Footer>
    </Modal>
  );
}

function DiscoverModal({ scope, writable, onClose, onSelect }: {
  scope: ScopeProps; writable: boolean; onClose: () => void; onSelect: (location: string) => void;
}) {
  const [from, setFrom] = useState(previousDays(6));
  const [to, setTo] = useState(todayIST());
  const [search, setSearch] = useState("");
  const [filters, setFilters] = useState<{ from: string; to: string; q: string } | null>(null);
  const [page, setPage] = useState(0);
  const query = useQuery({
    queryKey: [...scopeKey(scope), "sources", filters, page],
    queryFn: ({ signal }) => get<Page<SourceRow>>("/sources", scope.tenantId, { ...filters, page, size: DEFAULT_SIZE }, signal),
    enabled: filters !== null,
    retry: false,
  });
  return (
    <Modal show onHide={onClose} centered size="lg">
      <Modal.Header closeButton><Modal.Title>Discover unmapped source locations</Modal.Title></Modal.Header>
      <Modal.Body>
        <p className="text-muted small">Search an explicit interval of up to 31 business days. Only exact source labels without a matching master are listed.</p>
        <form className="row g-2 mb-3" onSubmit={e => { e.preventDefault(); setPage(0); setFilters({ from, to, q: search }); }}>
          <div className="col-md-3"><label htmlFor="discover-from" className="form-label">From</label>
            <input id="discover-from" type="date" className="form-control" max={to} required value={from} onChange={e => setFrom(e.target.value)} /></div>
          <div className="col-md-3"><label htmlFor="discover-to" className="form-label">To</label>
            <input id="discover-to" type="date" className="form-control" min={from} max={todayIST()} required value={to} onChange={e => setTo(e.target.value)} /></div>
          <div className="col-md-4"><label htmlFor="discover-search" className="form-label">Location prefix</label>
            <input id="discover-search" className="form-control" maxLength={100} value={search} onChange={e => setSearch(e.target.value)} /></div>
          <div className="col-md-2 d-flex align-items-end"><button className="btn btn-primary w-100" type="submit" disabled={query.isFetching}>Search</button></div>
        </form>
        {query.isFetching ? <div role="status" className="text-muted">Searching source locations...</div>
          : query.isError ? <div role="alert" className="alert alert-danger">{errorMessage(query.error)}</div>
          : query.data && <div className="table-responsive">
            <table className="table align-middle mb-0"><thead><tr><th>RFID source location</th><th>Action</th></tr></thead>
              <tbody>
                {query.data.rows.map(row => <tr key={row.location}><td>{row.location}</td>
                  <td><button className="btn btn-sm btn-outline-primary" type="button" disabled={!writable}
                    onClick={() => onSelect(row.location)}>Configure</button></td></tr>)}
                {!query.data.rows.length && <tr><td colSpan={2} className="text-center text-muted py-3">No unmatched source labels.</td></tr>}
              </tbody>
            </table>
            <Pager page={page} size={DEFAULT_SIZE} total={query.data.total} onPage={setPage} />
          </div>}
      </Modal.Body>
      <Modal.Footer><button className="btn btn-outline-secondary" onClick={onClose}>Close</button></Modal.Footer>
    </Modal>
  );
}

function ScopedLocationConfig(scope: ScopeProps) {
  const cache = useQueryClient();
  const [search, setSearch] = useState("");
  const q = useDebounced(search);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(DEFAULT_SIZE);
  const [create, setCreate] = useState<{ location: string | null } | null>(null);
  const [towerRow, setTowerRow] = useState<LocationRow | null>(null);
  const [discover, setDiscover] = useState(false);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ text: string; success: boolean } | null>(null);
  const key = scopeKey(scope);
  const status = useQuery({
    queryKey: [...key, "status"],
    queryFn: ({ signal }) => get<ConfigStatus>("/status", scope.tenantId, {}, signal),
    retry: false, staleTime: 0,
  });
  const ready = status.data?.schemaReady === true && !status.isError;
  const writable = ready && status.data?.writesEnabled === true;
  const list = useQuery({
    queryKey: [...key, "locations", q, page, size],
    queryFn: ({ signal }) => get<Page<LocationRow>>("/locations", scope.tenantId, { q, page, size }, signal),
    enabled: ready, retry: false,
  });
  const toggle = async (row: LocationRow) => {
    if (!writable || busy || !window.confirm(`${row.configActive ? "Deactivate" : "Activate"} configuration for ${row.location}? Verified historical ownership will be retained.`)) return;
    setBusy(true); setFeedback(null);
    try {
      await baseApi.patch(API + `/locations/${row.id}/status`, { active: !row.configActive }, { params: { tenantId: scope.tenantId } });
      setFeedback({ text: "Configuration status updated.", success: true });
      await cache.invalidateQueries({ queryKey: [...key, "locations"] });
    } catch (err) { setFeedback({ text: errorMessage(err), success: false }); }
    finally { setBusy(false); }
  };
  const badgeClass = (state: LocationRow["status"]) =>
    state === "ACTIVE" ? "bg-success" : state === "CONFLICT" ? "bg-danger" : state === "UNMAPPED" ? "bg-warning text-dark" : "bg-secondary";
  return (
    <>
      {status.isPending ? <div role="status" className="alert alert-info">Checking location configuration...</div>
        : status.isError ? <div role="alert" className="alert alert-danger d-flex justify-content-between align-items-center gap-2">
          <span>{errorMessage(status.error)}</span>
          <button className="btn btn-sm btn-outline-danger" onClick={() => void status.refetch()}>Retry</button>
        </div> : !ready ? <div className="alert alert-warning" role="status">
          The ownership schema is not installed. Review the migration on an isolated database before configuring locations.
        </div> : !writable && <div className="alert alert-info" role="status">
          Read-only configuration. Writes are locked until the isolated migration and report-scope verification are approved.
        </div>}
      {feedback && <div role="status" className={`alert ${feedback.success ? "alert-success" : "alert-danger"}`}>{feedback.text}</div>}
      {ready && <div className="card">
        <div className="card-header d-flex flex-wrap align-items-center justify-content-between gap-3">
          <div><h5 className="mb-1">Location ownership</h5>
            <small className="text-muted">Client: {scope.clientCode} · {list.data?.total ?? 0} locations</small></div>
          <div className="d-flex flex-wrap gap-2">
            <button className="btn btn-outline-secondary" onClick={() => setDiscover(true)} disabled={busy}>
              <i className="ti ti-search me-1" /> Discover sources
            </button>
            <button className="btn btn-primary" disabled={!writable || busy} onClick={() => setCreate({ location: null })}>
              <i className="ti ti-plus me-1" /> Add location
            </button>
          </div>
        </div>
        <div className="card-body">
          <p className="small text-muted mb-3">For an existing UNMAPPED location, choose Configure, select its verified company and branch, and confirm the first verified date. Existing towers are reused. Unmapped locations are excluded from scoped reports.</p>
          <div className="d-flex flex-wrap gap-2 justify-content-between mb-3">
            <input className="form-control" style={{ maxWidth: 320 }} aria-label="Search locations" placeholder="Search source location prefix..."
              maxLength={100} value={search} onChange={e => { setPage(0); setSearch(e.target.value); }} />
            <div className="d-flex gap-2 align-items-center">
              <label htmlFor="config-page-size" className="text-muted small text-nowrap">Rows per page</label>
              <select id="config-page-size" className="form-select" value={size}
                onChange={e => { setPage(0); setSize(Number(e.target.value)); }}>
                {[10, 25, 50, 100].map(n => <option key={n} value={n}>{n}</option>)}
              </select>
            </div>
          </div>
          {list.isFetching ? <div className="py-5 text-center text-muted" role="status">Loading locations...</div>
            : list.isError ? <div className="alert alert-danger" role="alert">{errorMessage(list.error)}</div>
            : <div className="table-responsive">
              <table className="table table-hover align-middle mb-0">
                <thead className="table-light"><tr>
                  <th>Source location</th><th>Company</th><th>Branch</th><th>Towers</th><th>Verified from</th><th>Status</th><th>Actions</th>
                </tr></thead>
                <tbody>
                  {(list.data?.rows ?? []).map(row => <tr key={row.id}>
                    <td className="fw-medium">{row.location}</td><td>{row.companyName ?? "—"}</td><td>{row.branchName ?? "—"}</td>
                    <td><button type="button" className="btn btn-sm btn-link px-0" onClick={() => setTowerRow(row)}>
                      {row.activeTowerCount} active
                    </button></td>
                    <td>{row.verifiedFrom ?? "—"}</td>
                    <td><span className={`badge ${badgeClass(row.status)}`}>{row.status}</span>
                      {!row.masterActive && <small className="text-muted d-block">Source master inactive</small>}</td>
                    <td><div className="d-flex flex-wrap gap-1">
                      {row.status === "UNMAPPED" ? <button className="btn btn-sm btn-outline-primary" disabled={!writable || busy || !row.masterActive}
                        onClick={() => setCreate({ location: row.location })}>Configure</button>
                        : row.status === "CONFLICT" ? <span className="small text-danger">Review identity / parent</span>
                        : <button className="btn btn-sm btn-outline-secondary"
                          disabled={!writable || busy || (!row.masterActive && !row.configActive)}
                          onClick={() => void toggle(row)}>{row.configActive ? "Deactivate" : "Activate"}</button>}
                    </div></td>
                  </tr>)}
                  {!list.data?.rows.length && <tr><td colSpan={7} className="text-center text-muted py-4">No matching locations.</td></tr>}
                </tbody>
              </table>
              <Pager page={page} size={size} total={list.data?.total ?? 0} onPage={setPage} busy={busy} />
            </div>}
        </div>
      </div>}
      {create && writable && <CreateMappingModal scope={scope} initialLocation={create.location}
        onClose={() => setCreate(null)} onSaved={() => {
          setCreate(null); setPage(0); setSearch("");
          setFeedback({ text: "Location ownership saved.", success: true });
          void cache.invalidateQueries({ queryKey: [...key, "locations"] });
          void cache.invalidateQueries({ queryKey: [...key, "sources"] });
        }} />}
      {towerRow && <TowerModal scope={scope} row={towerRow} writable={writable} onClose={() => setTowerRow(null)} />}
      {discover && <DiscoverModal scope={scope} writable={writable} onClose={() => setDiscover(false)}
        onSelect={location => { setDiscover(false); setCreate({ location }); }} />}
    </>
  );
}

export default function ReportLocationConfigPage() {
  const userType = useAppSelector(state => state.auth.user?.userType);
  const { isMasterAdmin, tenantId, clientCode, tenants, selectTenant, isLoadingTenants } = useAdministrativeTenantScope();
  if (userType !== "MASTERADMIN" && userType !== "SUPERADMIN") return <Error403 />;
  const activeTenants = tenants.filter(t => !!t.clientCode && (!t.status || t.status.toUpperCase() === "ACTIVE"));
  return (
    <div className="page-wrapper" id="main-content">
      <div className="content">
        <div className="d-flex flex-wrap justify-content-between align-items-center mb-4 gap-2">
          <div>
            <h2 className="mb-1">RFID Location Configuration</h2>
            <p className="text-muted mb-0">Map each RFID source location to its company, branch and configured towers.</p>
          </div>
        </div>
        {isMasterAdmin && <MasterTenantSelector tenantRequired tenantId={tenantId} tenants={activeTenants} onChange={selectTenant} isLoading={isLoadingTenants} />}
        {tenantId && clientCode ? <ScopedLocationConfig key={`${tenantId}:${clientCode}`} tenantId={tenantId} clientCode={clientCode} />
          : <div className="alert alert-info">{isMasterAdmin ? "Select a tenant to manage its RFID locations." : "Tenant session context is missing. Please log in again."}</div>}
      </div>
      <CommonFooter />
    </div>
  );
}

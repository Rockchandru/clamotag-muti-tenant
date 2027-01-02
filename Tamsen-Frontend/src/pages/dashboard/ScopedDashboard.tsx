import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import dayjs from "dayjs";
import api from "../../api";
import { useAppSelector } from "../../core/redux/store";
import CommonFooter from "../../components/common-footer/commonFooter";
import { formatNumberIndian } from "./utils/DashboardUtils";

interface LocationRow {
  id: number;
  location: string;
  verifiedFrom: string;
  punches: number;
  punchingStaff: number;
  devices: number | null;
  snapshotDate: string | null;
}

interface ScopedSummary {
  from: string;
  to: string;
  locations: number;
  punches: number;
  punchingStaff: number;
  configuredDevices: number | null;
  locationsWithSnapshot: number;
  rows: LocationRow[];
  page: number;
  size: number;
}

export default function ScopedDashboard() {
  const user = useAppSelector((state) => state.auth.user);
  const today = dayjs().format("YYYY-MM-DD");
  const [range, setRange] = useState({ start: today, end: today });
  const [draft, setDraft] = useState({ start: today, end: today });
  const [page, setPage] = useState(0);
  const size = 10;
  const query = useQuery({
    // Identity plus hierarchy in the key, not just client code. Never display
    // previous account or previous date data while another scope is loading.
    queryKey: ["dashboard-company-branch", user?.username, user?.tenantId, user?.clientCode,
      user?.userType, user?.companyId, user?.branchId, user?.selectedRoleId, range.start, range.end, page, size],
    queryFn: async ({ signal }) => {
      const response = await api.get<ScopedSummary>("/dashboard-summary/scoped", {
        params: { from: range.start, to: range.end, page, size }, signal,
      });
      return response.data;
    },
    enabled: Boolean(user),
    retry: false,
    staleTime: 0,
    gcTime: 0,
    refetchOnMount: "always",
  });
  const data = query.isError || query.isFetching ? undefined : query.data;
  const number = (value: number | null) => value === null ? "—" : formatNumberIndian(value);
  const scopeLabel = user?.userType === "COMPANY_ADMIN" ? "Company dashboard" : "Branch dashboard";
  const cards = data ? [
    { label: "Verified locations", value: number(data.locations), icon: "ti-map-pin" },
    { label: "Configured devices", value: number(data.configuredDevices), icon: "ti-device-mobile",
      detail: `Snapshots available for ${data.locationsWithSnapshot} of ${data.locations} locations` },
    { label: "Recorded punches", value: number(data.punches), icon: "ti-fingerprint" },
    { label: "Staff with punches", value: number(data.punchingStaff), icon: "ti-users" },
  ] : [];

  return (
    <div className="page-wrapper" id="main-content">
      <div className="content">
        <div className="d-flex flex-wrap justify-content-between align-items-center gap-3 mb-3">
          <div>
            <h4 className="mb-1">{scopeLabel}</h4>
            <p className="text-muted mb-0">Verified RFID locations · {range.start} to {range.end}</p>
          </div>
          <div className="d-flex align-items-center gap-2">
            <form className="d-flex flex-wrap align-items-end gap-2" onSubmit={(event) => {
              event.preventDefault(); setRange(draft); setPage(0);
            }}>
              <div><label htmlFor="scoped-dashboard-from" className="form-label mb-1">From</label>
                <input id="scoped-dashboard-from" className="form-control" type="date" required
                  max={today} value={draft.start} onChange={(e) => setDraft((d) => ({ ...d, start: e.target.value }))} /></div>
              <div><label htmlFor="scoped-dashboard-to" className="form-label mb-1">To</label>
                <input id="scoped-dashboard-to" className="form-control" type="date" required
                  min={draft.start} max={today} value={draft.end} onChange={(e) => setDraft((d) => ({ ...d, end: e.target.value }))} /></div>
              <button type="submit" className="btn btn-primary" disabled={query.isFetching}>Apply</button>
            </form>
            <button className="btn btn-outline-secondary" type="button" aria-label="Refresh scoped dashboard"
              onClick={() => void query.refetch()} disabled={query.isFetching}>
              <i className="ti ti-refresh" />
            </button>
          </div>
        </div>
        {query.isFetching && <div role="status" className="card card-body text-center">Loading scoped dashboard…</div>}
        {query.isError && <div className="alert alert-warning" role="alert">
          Unable to load your verified dashboard. Check your access and select a date range of up to 31 days.
        </div>}
        {data && <>
          {data.locations === 0 ? <div className="alert alert-info" role="status">
            No verified RFID location is available for your company or branch in this period.
            Ask your administrator to confirm the location ownership.
          </div> : <>
            <div className="row">
              {cards.map((card) => <div className="col-xl-3 col-md-6 d-flex" key={card.label}>
                <div className="card flex-fill"><div className="card-body">
                  <div className="d-flex align-items-center justify-content-between mb-2">
                    <span className="text-muted">{card.label}</span><i className={`ti ${card.icon} fs-4 text-primary`} />
                  </div>
                  <h3 className="mb-1">{card.value}</h3>
                  {card.detail && <small className="text-muted">{card.detail}</small>}
                </div></div>
              </div>)}
            </div>
            <div className="card">
              <div className="card-header d-flex justify-content-between align-items-center">
                <h5 className="mb-0">Location overview</h5><span className="text-muted">{data.locations} locations</span>
              </div>
              <div className="table-responsive">
                <table className="table table-nowrap mb-0">
                  <thead><tr><th>Location</th><th>Verified from</th><th>Recorded punches</th>
                    <th>Staff with punches</th><th>Configured devices</th><th>Snapshot date</th></tr></thead>
                  <tbody>
                    {data.rows.map((row) => <tr key={row.id}><td>{row.location}</td><td>{row.verifiedFrom}</td>
                      <td>{number(row.punches)}</td><td>{number(row.punchingStaff)}</td>
                      <td>{number(row.devices)}</td><td>{row.snapshotDate ?? "—"}</td></tr>)}
                    {!data.rows.length && <tr><td colSpan={6} className="text-center py-4">No locations on this page.</td></tr>}
                  </tbody>
                </table>
              </div>
              <div className="card-footer d-flex justify-content-end align-items-center gap-3">
                <button type="button" className="btn btn-outline-secondary btn-sm" disabled={page === 0}
                  onClick={() => setPage((p) => p - 1)}>Previous</button>
                <span>Page {page + 1} of {Math.max(1, Math.ceil(data.locations / size))}</span>
                <button type="button" className="btn btn-outline-secondary btn-sm"
                  disabled={(page + 1) * size >= data.locations} onClick={() => setPage((p) => p + 1)}>Next</button>
              </div>
            </div>
          </>}
          <div className="alert alert-light border">
            Attendance, device connection status and performance rankings are not yet available for restricted accounts.
            Tenant-wide totals are not used for these metrics.
          </div>
        </>}
      </div>
      <CommonFooter />
    </div>
  );
}

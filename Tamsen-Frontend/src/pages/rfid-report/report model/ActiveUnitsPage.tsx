import React, {
  useState,
  useEffect,
  useCallback,
  useRef,
} from "react";
import baseApi from "../../../components/common-api/apiClient";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { toast, ToastContainer } from "react-toastify";
import "react-toastify/dist/ReactToastify.css";
import { useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

// ─────────────────────────────────────────────────────────────────────────────
// Filter dropdowns remain API-driven and tenant-scoped. The form uses the
// complete Indian state list while City and Tower are entered manually.
// ─────────────────────────────────────────────────────────────────────────────

// ── Roles allowed to Add / Edit / Delete ─────────────────────────────────────
// Active Units CRUD is intentionally restricted to MASTERADMIN.

// ─────────────────────────────────────────────────────────────────────────────
// TYPES
// ─────────────────────────────────────────────────────────────────────────────
interface ActiveUnitRow {
  id:             number;
  location:       string;   // city code / name stored in backend
  tower:          string;
  noOfDevices:    number;
  no_of_devices?: number;
  status:         string;
  clientCode?:    string;
  date?:          string;
  createdAt?:     string;
  updatedAt?:     string;
  city?:          string;
  state?:         string;
  // soft-delete fields
  deleted?:       boolean;
  active?:        boolean;
  isDeleted?:     boolean;
}

interface FormData {
  id:          number | null;
  state:       string;
  city:        string;   // manually entered city → this becomes "location" on save
  tower:       string;
  noOfDevices: string;
  date:        string;
}

// What the API returns for locations endpoint
interface LocationApiItem {
  location?: string;
  city?:     string;
  state?:    string;
  name?:     string;
  code?:     string;
}

// What the API returns for towers endpoint
interface TowerApiItem {
  tower?: string;
  name?:  string;
  code?:  string;
}

type ModalMode = "add" | "edit" | null;

const INDIAN_STATES = [
  "Andhra Pradesh",
  "Arunachal Pradesh",
  "Assam",
  "Bihar",
  "Chhattisgarh",
  "Goa",
  "Gujarat",
  "Haryana",
  "Himachal Pradesh",
  "Jharkhand",
  "Karnataka",
  "Kerala",
  "Madhya Pradesh",
  "Maharashtra",
  "Manipur",
  "Meghalaya",
  "Mizoram",
  "Nagaland",
  "Odisha",
  "Punjab",
  "Rajasthan",
  "Sikkim",
  "Tamil Nadu",
  "Telangana",
  "Tripura",
  "Uttar Pradesh",
  "Uttarakhand",
  "West Bengal",
] as const;

// ─────────────────────────────────────────────────────────────────────────────
// HELPERS
// ─────────────────────────────────────────────────────────────────────────────
const todayISO = () => new Date().toISOString().split("T")[0];

function fmtDate(iso: string | undefined | null): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleDateString("en-IN", {
      day: "2-digit", month: "short", year: "numeric",
    });
  } catch { return iso; }
}

/** Extract a plain string list from various API response shapes */
function extractStringList(data: unknown): string[] {
  if (!data) return [];

  // Array of strings directly: ["HYD", "KSV", ...]
  if (Array.isArray(data) && typeof data[0] === "string") return data as string[];

  // Array of objects: [{location:"HYD"}, {city:"KSV"}, ...]
  if (Array.isArray(data) && typeof data[0] === "object") {
    return (data as LocationApiItem[]).map(
      item => item.location ?? item.city ?? item.name ?? item.code ?? ""
    ).filter(Boolean);
  }

  // Object with a named array: { locations: [...] } or { data: [...] }
  if (typeof data === "object" && data !== null) {
    const obj = data as Record<string, unknown>;
    const candidate =
      obj.locations ?? obj.cities ?? obj.towers ?? obj.data ?? obj.items ?? [];
    return extractStringList(candidate);
  }

  return [];
}

/** Extract tower list from API response */
function extractTowerList(data: unknown): string[] {
  if (!data) return [];
  if (Array.isArray(data) && typeof data[0] === "string") return data as string[];
  if (Array.isArray(data) && typeof data[0] === "object") {
    return (data as TowerApiItem[]).map(
      item => item.tower ?? item.name ?? item.code ?? ""
    ).filter(Boolean);
  }
  if (typeof data === "object" && data !== null) {
    const obj = data as Record<string, unknown>;
    const candidate = obj.towers ?? obj.data ?? obj.items ?? [];
    return extractTowerList(candidate);
  }
  return [];
}

/** Deduplicate + sort, always prepend "All" for filter dropdowns */
function normalise(raw: string[], prependAll = true): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const item of raw) {
    const t = (item ?? "").trim();
    if (!t) continue;
    const k = t.toLowerCase();
    if (seen.has(k)) continue;
    seen.add(k);
    out.push(t);
  }
  const sorted = out
    .filter(s => s.toLowerCase() !== "all")
    .sort((a, b) => a.localeCompare(b));
  return prependAll ? ["All", ...sorted] : sorted;
}

function extractError(err: unknown, fallback = "Something went wrong"): string {
  return (
    (err as { response?: { data?: { error?: string; message?: string } } })
      ?.response?.data?.error ??
    (err as { response?: { data?: { error?: string; message?: string } } })
      ?.response?.data?.message ??
    (err as Error)?.message ??
    fallback
  );
}

let _tid: string | number | null = null;
const showToast = (msg: string, type: "success" | "error" | "info" | "warning") => {
  if (_tid !== null) toast.dismiss(_tid);
  switch (type) {
    case "success": _tid = toast.success(msg); break;
    case "error":   _tid = toast.error(msg);   break;
    case "info":    _tid = toast.info(msg);    break;
    case "warning": _tid = toast.warning(msg); break;
  }
};

// ─────────────────────────────────────────────────────────────────────────────
// COMPONENT
// ─────────────────────────────────────────────────────────────────────────────
const ActiveUnitsPage: React.FC = () => {

  // ══════════════════════════════════════════════════════════════════════
  // AUTH — read from localStorage. NEVER pass as a manual Authorization
  // header — the apiClient interceptor already attaches Bearer token on
  // every request with the freshest value. Manual headers override the
  // interceptor and cause 401 errors when the token refreshes.
  // ══════════════════════════════════════════════════════════════════════
  const {
    tenantId: selectedTenantId,
    clientCode: selectedClientCode,
    tenants,
    selectTenant,
    isLoadingTenants,
  } = useAdministrativeTenantScope();
  const clientCode = selectedClientCode ?? "";
  const isMasterAdmin = (localStorage.getItem("userType") ?? "").toUpperCase() === "MASTERADMIN";
  const canWrite = isMasterAdmin;

  // ── Session guard ──────────────────────────────────────────────────────
  const [sessionError] = useState<string>(() =>
    (!clientCode || clientCode.trim() === "") && !isMasterAdmin
      ? "Session error: clientCode not found. Please log out and log back in."
      : ""
  );

  // ── Filter bar state ───────────────────────────────────────────────────
  const [filterDate,     setFilterDate]     = useState(todayISO());
  const [filterLocation, setFilterLocation] = useState("All"); // city code
  const [filterTower,    setFilterTower]    = useState("All");

  // ── Filter dropdown lists — fetched from API, scoped to clientCode ─────
  // These lists are for the FILTER BAR only (include "All")
  const [filterLocations, setFilterLocations] = useState<string[]>(["All"]);
  const [filterTowers,    setFilterTowers]    = useState<string[]>(["All"]);
  const [loadingFLoc,     setLoadingFLoc]     = useState(false);
  const [loadingFTow,     setLoadingFTow]     = useState(false);

  // ── Table state ────────────────────────────────────────────────────────
  const [rows,       setRows]       = useState<ActiveUnitRow[]>([]);
  const [loading,    setLoading]    = useState(false);
  const [tableError, setTableError] = useState("");

  // ── Modal ──────────────────────────────────────────────────────────────
  const [modalMode, setModalMode] = useState<ModalMode>(null);
  const [formData,  setFormData]  = useState<FormData>({
    id: null, state: "", city: "", tower: "", noOfDevices: "", date: todayISO(),
  });
  const [saving,    setSaving]    = useState(false);
  const [formError, setFormError] = useState("");

  // ── Delete ─────────────────────────────────────────────────────────────
  const [deleteTarget, setDeleteTarget] = useState<ActiveUnitRow | null>(null);
  const [deleting,     setDeleting]     = useState(false);

  // ── Abort refs ─────────────────────────────────────────────────────────
  const abortReport  = useRef<AbortController | null>(null);
  const abortFLoc    = useRef<AbortController | null>(null);
  const abortFTow    = useRef<AbortController | null>(null);

  // ══════════════════════════════════════════════════════════════════════
  // FILTER BAR — fetch all locations (cities) for the logged-in client
  // Called once on mount. Scoped entirely to clientCode from localStorage.
  // Client 1001 sees 1001 locations. Client 1004 sees 1004 locations.
  // Zero hardcoded values.
  // ══════════════════════════════════════════════════════════════════════
  useEffect(() => {
    if (sessionError) return;
    abortFLoc.current?.abort();
    const ctrl = new AbortController();
    abortFLoc.current = ctrl;

    setLoadingFLoc(true);
    baseApi
      .get("/locations", {
        // Pass clientCode so backend scopes results to this client only
        headers: { Accept: "application/json" },
        signal:  ctrl.signal as AbortSignal,
      })
      .then(res => {
        if (ctrl.signal.aborted) return;
        const list = extractStringList(res.data);
        // normalise with "All" prepended for the filter bar
        setFilterLocations(normalise(list, true));
      })
      .catch(err => {
        if (err?.name === "AbortError" || ctrl.signal.aborted) return;
        console.warn("[ActiveUnits] filter locations load failed:", err?.message);
        // Silent failure — leave ["All"] as fallback; user can still filter by date/tower
      })
      .finally(() => { if (!ctrl.signal.aborted) setLoadingFLoc(false); });

    return () => ctrl.abort();
  }, [clientCode, sessionError]);

  // ── Filter bar towers — cascade off filterLocation ────────────────────
  useEffect(() => {
    if (sessionError) return;
    abortFTow.current?.abort();
    const ctrl = new AbortController();
    abortFTow.current = ctrl;

    setLoadingFTow(true);
    setFilterTower("All");

    const params: Record<string, string> = {};
    // Omit location when "All" → backend returns all towers for this client
    if (filterLocation !== "All") params.location = filterLocation;

    baseApi
      .get("/towers", {
        params,
        headers: { Accept: "application/json" },
        signal:  ctrl.signal as AbortSignal,
      })
      .then(res => {
        if (ctrl.signal.aborted) return;
        const list = extractTowerList(res.data);
        setFilterTowers(normalise(list, true));
      })
      .catch(err => {
        if (err?.name === "AbortError" || ctrl.signal.aborted) return;
        setFilterTowers(["All"]);
      })
      .finally(() => { if (!ctrl.signal.aborted) setLoadingFTow(false); });

    return () => ctrl.abort();
  }, [filterLocation, clientCode, sessionError]);

  // ══════════════════════════════════════════════════════════════════════
  // FETCH REPORT
  // • Always sends clientCode → backend returns only this client's units
  // • Omits location/tower when "All" → backend returns all
  // • No manual Authorization header — interceptor handles it
  // ══════════════════════════════════════════════════════════════════════
  const fetchReport = useCallback(
    async (userTriggered = false) => {
      if (sessionError) return;

      setLoading(true);
      setTableError("");

      abortReport.current?.abort();
      const ctrl = new AbortController();
      abortReport.current = ctrl;

      try {
        const params: Record<string, string> = { date: filterDate };
        if (filterLocation !== "All") params.location = filterLocation;
        if (filterTower    !== "All") params.tower    = filterTower;

        const res = await baseApi.get("/active-units-report", {
          params,
          headers: { Accept: "application/json" },
          signal:  ctrl.signal as AbortSignal,
        });

        if (ctrl.signal.aborted) return;

        const data: ActiveUnitRow[] =
          Array.isArray(res.data?.data) ? res.data.data :
          Array.isArray(res.data)       ? res.data      : [];

        // Strip soft-deleted rows — backend should already exclude them but
        // guard here in case the response includes stale records
        const visible = data.filter(r =>
          r.deleted   !== true &&
          r.isDeleted !== true &&
          r.active    !== false
        );

        setRows(visible);
        if (userTriggered) {
          showToast(
            visible.length === 0
              ? "No active units found for these filters"
              : `Loaded ${visible.length} unit${visible.length !== 1 ? "s" : ""}`,
            visible.length === 0 ? "info" : "success"
          );
        }
      } catch (err: unknown) {
        if ((err as { name?: string })?.name === "AbortError" || ctrl.signal.aborted) return;
        const msg = extractError(err, "Failed to load report");
        setTableError(msg);
        if (userTriggered) showToast(msg, "error");
        setRows([]);
      } finally {
        if (!ctrl.signal.aborted) setLoading(false);
      }
    },
    [filterDate, filterLocation, filterTower, sessionError]
  );

  // Auto-fetch on mount
  useEffect(() => {
    fetchReport(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Cleanup all aborts on unmount
  useEffect(() => () => {
    abortReport.current?.abort();
    abortFLoc.current?.abort();
    abortFTow.current?.abort();
  }, []);

  // ══════════════════════════════════════════════════════════════════════
  // DUPLICATE CHECK (frontend-side)
  // Checks if any existing row has same city (location) + tower.
  // Backend must ALSO enforce this via a unique constraint.
  // excludeId: skip the row being edited (so edit doesn't flag itself)
  // ══════════════════════════════════════════════════════════════════════
  const isDuplicate = useCallback(
    (city: string, tower: string, excludeId: number | null = null): boolean => {
      if (!city || !tower) return false;
      return rows.some(
        r =>
          r.location.toLowerCase() === city.toLowerCase() &&
          r.tower.toLowerCase()    === tower.toLowerCase() &&
          r.id !== excludeId
      );
    },
    [rows]
  );

  // ══════════════════════════════════════════════════════════════════════
  // MODAL OPEN / CLOSE
  // ══════════════════════════════════════════════════════════════════════
  const openAdd = () => {
    if (!canWrite) { showToast("You don't have permission to add units.", "warning"); return; }
    setFormData({ id: null, state: "", city: "", tower: "", noOfDevices: "", date: filterDate });
    setFormError("");
    setModalMode("add");
  };

  const openEdit = (row: ActiveUnitRow) => {
    if (!canWrite) { showToast("You don't have permission to edit units.", "warning"); return; }
    // If row has a state field use it; otherwise leave blank and let user pick
    const rowState = row.state ?? "";
    const rowCity  = row.city  ?? row.location ?? "";

    setFormData({
      id:          row.id,
      state:       rowState,
      city:        rowCity,
      tower:       row.tower ?? "",
      noOfDevices: String(row.noOfDevices ?? row.no_of_devices ?? ""),
      date:        row.date ?? row.createdAt?.slice(0, 10) ?? filterDate,
    });
    setFormError("");
    setModalMode("edit");
  };

  const closeModal = () => {
    if (saving) return;
    setModalMode(null);
    setFormError("");
  };

  // ── Validation ─────────────────────────────────────────────────────────
  const validate = (): boolean => {
    if (!clientCode || clientCode.toUpperCase() === "MASTER") {
      setFormError("Please select a real tenant/client before saving.");
      return false;
    }
    if (!isEditMode && !formData.state.trim()) {
      setFormError("Please select a State.");
      return false;
    }
    if (!formData.city.trim()) {
      setFormError("Please enter a City.");
      return false;
    }
    if (!formData.tower.trim()) {
      setFormError("Please enter a Tower.");
      return false;
    }
    const dev = parseInt(formData.noOfDevices, 10);
    if (isNaN(dev) || dev < 1) {
      setFormError("Number of devices must be 1 or more.");
      return false;
    }
    if (!isEditMode && !formData.date) {
      setFormError("Date is required.");
      return false;
    }
    if (isDuplicate(formData.city, formData.tower, formData.id)) {
      setFormError(
        `A unit for City "${formData.city}" / Tower "${formData.tower}" already exists. ` +
        `Edit the existing unit instead.`
      );
      return false;
    }
    return true;
  };

  // ══════════════════════════════════════════════════════════════════════
  // ADD — POST /active-units
  // clientCode comes from localStorage of the LOGGED-IN user.
  // A user logged in as 1003 creates units under 1003 automatically.
  // ══════════════════════════════════════════════════════════════════════
  const submitAdd = async () => {
    if (!canWrite) { showToast("Permission denied.", "error"); return; }
    if (!validate()) return;

    setSaving(true);
    setFormError("");
    try {
      await baseApi.post(
        "/active-units",
        {
          location:    formData.city.trim(),    // city = location stored in DB
          city:        formData.city.trim(),
          state:       formData.state.trim(),
          tower:       formData.tower.trim(),
          noOfDevices: parseInt(formData.noOfDevices, 10),
          date:        formData.date,
          clientCode,                            // ← from localStorage, not hardcoded
        },
        { headers: { Accept: "application/json" } }
      );
      closeModal();
      showToast("Unit added successfully", "success");
      await fetchReport(false);
    } catch (err: unknown) {
      const msg = extractError(err, "Add failed");
      const isDup =
        msg.toLowerCase().includes("duplicate") ||
        msg.toLowerCase().includes("exists") ||
        msg.toLowerCase().includes("conflict") ||
        msg.toLowerCase().includes("unique");
      setFormError(
        isDup
          ? `A unit for City "${formData.city}" / Tower "${formData.tower}" already exists.`
          : msg
      );
    } finally {
      setSaving(false);
    }
  };

  // ══════════════════════════════════════════════════════════════════════
  // EDIT — PUT /active-units/:id
  // Does not re-send clientCode — ownership set at create time.
  // Backend should verify the record belongs to the logged-in client.
  // ══════════════════════════════════════════════════════════════════════
  const submitEdit = async () => {
    if (!canWrite) { showToast("Permission denied.", "error"); return; }
    if (formData.id === null) return;
    if (!validate()) return;

    setSaving(true);
    setFormError("");
    try {
      const res = await baseApi.put(
        `/active-units/${formData.id}`,
        {
          location:    formData.city.trim(),
          city:        formData.city.trim(),
          state:       formData.state.trim(),
          tower:       formData.tower.trim(),
          noOfDevices: parseInt(formData.noOfDevices, 10),
          date:        formData.date,
          clientCode,
        },
        { headers: { Accept: "application/json" } }
      );

      const saved     = (res.data?.data ?? {}) as Partial<ActiveUnitRow>;
      const newDevices =
        saved.noOfDevices != null
          ? saved.noOfDevices
          : parseInt(formData.noOfDevices, 10);

      // Optimistic update — patch the row in local state immediately
      setRows(prev =>
        prev.map(r =>
          r.id === formData.id
            ? {
                ...r,
                location:    saved.location    ?? formData.city.trim(),
                city:        saved.city        ?? formData.city.trim(),
                state:       saved.state       ?? formData.state.trim(),
                tower:       saved.tower       ?? formData.tower.trim(),
                noOfDevices: newDevices,
                date:        saved.date        ?? formData.date,
                status:      newDevices > 0 ? "completed" : "pending",
              }
            : r
        )
      );
      closeModal();
      showToast("Unit updated successfully", "success");
    } catch (err: unknown) {
      const msg = extractError(err, "Update failed");
      const isDup =
        msg.toLowerCase().includes("duplicate") ||
        msg.toLowerCase().includes("exists") ||
        msg.toLowerCase().includes("conflict") ||
        msg.toLowerCase().includes("unique");
      setFormError(
        isDup
          ? `A unit for City "${formData.city}" / Tower "${formData.tower}" already exists.`
          : msg
      );
    } finally {
      setSaving(false);
    }
  };

  // ══════════════════════════════════════════════════════════════════════
  // DELETE — soft delete
  // The backend marks the record as deleted=true / active=false.
  // We optimistically remove from UI, rollback on error, then refresh.
  // ══════════════════════════════════════════════════════════════════════
  const confirmDelete = (row: ActiveUnitRow) => {
    if (!canWrite) { showToast("You don't have permission to delete units.", "warning"); return; }
    setDeleteTarget(row);
  };

  const executeDelete = async () => {
    if (!deleteTarget || !canWrite) return;
    setDeleting(true);

    const snapshot = [...rows];
    setRows(prev => prev.filter(r => r.id !== deleteTarget.id)); // optimistic remove

    try {
      await baseApi.delete(`/active-units/${deleteTarget.id}`, {
        headers: { Accept: "application/json" },
      });
      setDeleteTarget(null);
      showToast("Unit deactivated successfully", "success");
      await fetchReport(false); // sync with backend soft-delete state
    } catch (err: unknown) {
      setRows(snapshot); // rollback
      showToast(extractError(err, "Delete failed"), "error");
    } finally {
      setDeleting(false);
    }
  };

  // ── Stats ───────────────────────────────────────────────────────────────
  const totalDevices   = rows.reduce((s, r) => s + (r.noOfDevices ?? 0), 0);
  const completedCount = rows.filter(r => r.status === "completed").length;
  const pendingCount   = rows.filter(r => r.status === "pending").length;
  const isEditMode     = modalMode === "edit";

  // Live duplicate warning (shown inside the form as the user types)
  const liveDuplicate =
    !!formData.city &&
    !!formData.tower &&
    isDuplicate(formData.city, formData.tower, formData.id);

  // ── Shared styles ───────────────────────────────────────────────────────
  const overlayStyle: React.CSSProperties = {
    position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)",
    zIndex: 9999, display: "flex", alignItems: "center", justifyContent: "center",
    padding: 20, backdropFilter: "blur(2px)",
  };
  const modalBoxStyle: React.CSSProperties = {
    width: "100%", maxWidth: 520, background: "var(--white)", borderRadius: 18,
    overflow: "hidden", boxShadow: "0 24px 64px rgba(0,0,0,0.18)",
    display: "flex", flexDirection: "column",
  };
  const lblStyle: React.CSSProperties = {
    fontSize: 12, color: "var(--gray-700)", fontWeight: 600,
    marginBottom: 4, display: "block",
  };
  const filterLblStyle: React.CSSProperties = {
    ...lblStyle, color: "var(--gray-500)",
    textTransform: "uppercase", letterSpacing: "0.5px",
  };

  // ══════════════════════════════════════════════════════════════════════
  // SESSION ERROR SCREEN
  // ══════════════════════════════════════════════════════════════════════
  if (sessionError) {
    return (
      <div className="page-wrapper" id="main-content">
        <div className="content d-flex align-items-center justify-content-center" style={{ minHeight: "60vh" }}>
          <div className="text-center p-4">
            <div className="d-inline-flex align-items-center justify-content-center rounded-circle mb-3"
              style={{ width: 64, height: 64, background: "var(--danger-transparent)" }}>
              <i className="ti ti-lock" style={{ fontSize: 28, color: "var(--danger)" }} />
            </div>
            <h5 className="fw-bold mb-2" style={{ color: "var(--heading-color)" }}>Session Error</h5>
            <p className="text-muted" style={{ fontSize: 14, maxWidth: 320, margin: "0 auto" }}>
              {sessionError}
            </p>
          </div>
        </div>
        <CommonFooter />
      </div>
    );
  }

  // ══════════════════════════════════════════════════════════════════════
  return (
    <>
      <ToastContainer position="top-right" autoClose={2800} hideProgressBar={false} theme="colored" limit={1} newestOnTop />

      <div className="page-wrapper" id="main-content">
        <div className="content" style={{ padding: "28px 24px" }}>

          {/* ── Page Header ──────────────────────────────────────────────── */}
          <div className="d-flex flex-wrap justify-content-between align-items-center mb-4 gap-3">
            <div>
              <h4 className="mb-1 fw-bold d-flex align-items-center gap-2" style={{ color: "var(--heading-color)", fontSize: 20 }}>
                <span className="d-flex align-items-center justify-content-center rounded-3"
                  style={{ width: 38, height: 38, background: "var(--info-transparent)" }}>
                  <i className="ti ti-device-desktop" style={{ fontSize: 20, color: "var(--info)" }} />
                </span>
                Active Units
              </h4>
              <p className="text-muted mb-0" style={{ fontSize: 13, marginLeft: 50 }}>
                Monitor and manage active RFID units by location and tower
                <span className="badge ms-2"
                  style={{ background: "var(--info-transparent)", color: "var(--info)", fontSize: 11, fontWeight: 600 }}>
                  Client: {clientCode}
                </span>
                {!canWrite && (
                  <span className="badge ms-2"
                    style={{ background: "var(--warning-transparent)", color: "var(--warning)", fontSize: 11, fontWeight: 600 }}>
                    <i className="ti ti-eye me-1" style={{ fontSize: 10 }} />View Only
                  </span>
                )}
              </p>
            </div>
          </div>

          {/* ── Filter Card ──────────────────────────────────────────────── */}
          <div className="card border-0 mb-4"
            style={{ borderRadius: 14, boxShadow: "0 2px 16px rgba(0,0,0,0.07)" }}>
            <div className="card-body py-3 px-4">
              <div className="row g-3 align-items-end">

                {/* Date */}
                <div className="col-12 col-sm-6 col-lg-3">
                  <label style={filterLblStyle}>Date</label>
                  <input
                    type="date"
                    className="form-control form-control-sm"
                    style={{ borderRadius: 8 }}
                    value={filterDate}
                    onChange={e => setFilterDate(e.target.value)}
                  />
                </div>

                {/* Location (City) — dynamic from API */}
                <div className="col-12 col-sm-6 col-lg-3">
                  <label style={filterLblStyle}>
                    Location (City)
                    {loadingFLoc && (
                      <span className="spinner-border spinner-border-sm ms-1"
                        style={{ width: 10, height: 10 }} />
                    )}
                  </label>
                  <select
                    className="form-select form-select-sm"
                    style={{ borderRadius: 8 }}
                    value={filterLocation}
                    onChange={e => setFilterLocation(e.target.value)}
                    disabled={loadingFLoc}
                  >
                    {filterLocations.map(l => (
                      <option key={l} value={l}>{l}</option>
                    ))}
                  </select>
                </div>

                {/* Tower — cascades off filterLocation, dynamic from API */}
                <div className="col-12 col-sm-6 col-lg-2">
                  <label style={filterLblStyle}>
                    Tower
                    {loadingFTow && (
                      <span className="spinner-border spinner-border-sm ms-1"
                        style={{ width: 10, height: 10 }} />
                    )}
                  </label>
                  <select
                    className="form-select form-select-sm"
                    style={{ borderRadius: 8 }}
                    value={filterTower}
                    onChange={e => setFilterTower(e.target.value)}
                    disabled={loadingFTow}
                  >
                    {filterTowers.map(t => (
                      <option key={t} value={t}>{t}</option>
                    ))}
                  </select>
                </div>

                {/* Actions */}
                <div className="col-12 col-sm-6 col-lg-4 d-flex gap-2">
                  <button
                    className="btn btn-primary btn-sm d-flex align-items-center gap-2 flex-fill"
                    style={{ borderRadius: 8, fontWeight: 600, padding: "8px 16px" }}
                    onClick={() => fetchReport(true)}
                    disabled={loading}
                  >
                    {loading ? (
                      <><span className="spinner-border spinner-border-sm" role="status" /> Loading…</>
                    ) : (
                      <><i className="ti ti-refresh" /> Get Report</>
                    )}
                  </button>
                  {canWrite && (
                    <button
                      className="btn btn-success btn-sm d-flex align-items-center gap-2 flex-fill"
                      style={{ borderRadius: 8, fontWeight: 600, padding: "8px 16px" }}
                      onClick={openAdd}
                    >
                      <i className="ti ti-plus" /> Add Unit
                    </button>
                  )}
                </div>

              </div>
            </div>
          </div>

          {/* ── Stats Cards ──────────────────────────────────────────────── */}
          <div className="row g-3 mb-4">
            {[
              { label: "Total Units",   value: rows.length,                   icon: "ti-device-desktop", color: "var(--info)", bg: "var(--info-transparent)" },
              { label: "Total Devices", value: totalDevices.toLocaleString(), icon: "ti-cpu",            color: "var(--info)", bg: "var(--info-transparent)" },
              { label: "Completed",     value: completedCount,                icon: "ti-circle-check",   color: "var(--success)", bg: "var(--success-transparent)" },
              { label: "Pending",       value: pendingCount,                  icon: "ti-clock",          color: "var(--warning)", bg: "var(--warning-transparent)" },
            ].map((s, i) => (
              <div key={i} className="col-6 col-md-3">
                <div className="card border-0 h-100"
                  style={{ borderRadius: 12, boxShadow: "0 1px 8px rgba(0,0,0,0.06)" }}>
                  <div className="card-body d-flex align-items-center gap-3 py-3 px-3">
                    <div className="rounded-3 d-flex align-items-center justify-content-center flex-shrink-0"
                      style={{ width: 46, height: 46, background: s.bg }}>
                      <i className={`ti ${s.icon}`} style={{ fontSize: 21, color: s.color }} />
                    </div>
                    <div>
                      <div className="fw-bold mb-0" style={{ fontSize: 22, color: s.color, lineHeight: 1.1 }}>{s.value}</div>
                      <div className="text-muted" style={{ fontSize: 12 }}>{s.label}</div>
                    </div>
                  </div>
                </div>
              </div>
            ))}
          </div>

          {/* ── Table ────────────────────────────────────────────────────── */}
          <div className="card border-0" style={{ borderRadius: 14, boxShadow: "0 2px 16px rgba(0,0,0,0.07)" }}>
            <div
              className="card-header bg-white border-bottom d-flex flex-wrap justify-content-between align-items-center gap-2 py-3 px-4"
              style={{ borderRadius: "14px 14px 0 0" }}>
              <div className="d-flex align-items-center gap-2">
                <i className="ti ti-list text-primary" style={{ fontSize: 16 }} />
                <span className="fw-semibold" style={{ fontSize: 14 }}>Active Units Report</span>
                <span className="badge" style={{ background: "var(--gray-100)", color: "var(--gray-600)", fontSize: 11 }}>
                  {rows.length}
                </span>
              </div>
              <small className="text-muted" style={{ fontSize: 12 }}>
                {filterDate} · {filterLocation} · Tower: {filterTower}
              </small>
            </div>

            {tableError && (
              <div className="alert alert-danger m-3 mb-0 py-2 d-flex align-items-center gap-2"
                style={{ borderRadius: 8, fontSize: 13 }}>
                <i className="ti ti-alert-circle flex-shrink-0" />
                <span>{tableError}</span>
              </div>
            )}

            <div className="table-responsive">
              <table className="table table-hover align-middle mb-0" style={{ fontSize: 13 }}>
                <thead style={{ background: "var(--gray-100)" }}>
                  <tr>
                    {[
                      { label: "#",              w: 50  },
                      { label: "State",          w: 100 },
                      { label: "City",           w: 100 },
                      { label: "Tower",          w: 80  },
                      { label: "No. of Devices", w: 120 },
                      { label: "Date",           w: 110 },
                      { label: "Status",         w: 110 },
                      ...(canWrite ? [{ label: "Actions", w: 150 }] : []),
                    ].map(h => (
                      <th key={h.label} className="py-3 fw-semibold border-0"
                        style={{
                          fontSize: 10, textTransform: "uppercase", letterSpacing: "0.6px",
                          color: "var(--gray-500)", width: h.w,
                          paddingLeft: h.label === "#" ? 24 : undefined,
                        }}>
                        {h.label}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {loading ? (
                    <tr>
                      <td colSpan={canWrite ? 8 : 7} className="text-center py-5">
                        <div className="spinner-border text-primary mb-2" style={{ width: 28, height: 28 }} />
                        <div className="text-muted" style={{ fontSize: 13 }}>Loading units…</div>
                      </td>
                    </tr>
                  ) : rows.length === 0 ? (
                    <tr>
                      <td colSpan={canWrite ? 8 : 7} className="text-center py-5">
                        <i className="ti ti-device-desktop-off d-block mb-2"
                          style={{ fontSize: 38, color: "var(--gray-400)" }} />
                        <div className="text-muted mb-3" style={{ fontSize: 14 }}>No active units found</div>
                        {canWrite && (
                          <button className="btn btn-sm btn-primary"
                            style={{ borderRadius: 8 }} onClick={openAdd}>
                            <i className="ti ti-plus me-1" />Add First Unit
                          </button>
                        )}
                      </td>
                    </tr>
                  ) : (
                    rows.map((row, i) => (
                      <tr key={row.id} style={{ borderBottom: "1px solid var(--gray-100)" }}>
                        <td className="text-muted" style={{ paddingLeft: 24 }}>{i + 1}</td>
                        <td className="text-muted" style={{ fontSize: 12 }}>
                          {row.state || "—"}
                        </td>
                        <td>
                          <span className="badge rounded-pill px-3"
                            style={{ background: "var(--info-transparent)", color: "var(--info)", fontSize: 12, fontWeight: 500 }}>
                            {row.city ?? row.location ?? "—"}
                          </span>
                        </td>
                        <td style={{ fontWeight: 500, color: "var(--heading-color)" }}>{row.tower || "—"}</td>
                        <td style={{ fontVariantNumeric: "tabular-nums", fontWeight: 500 }}>
                          {(row.noOfDevices ?? row.no_of_devices ?? 0).toLocaleString()}
                        </td>
                        <td className="text-muted" style={{ fontSize: 12 }}>
                          {fmtDate(row.date ?? row.createdAt)}
                        </td>
                        <td>
                          <span className="badge rounded-pill px-3 py-1 d-inline-flex align-items-center gap-1"
                            style={{
                              background: row.status === "completed" ? "var(--success-transparent)" : "var(--warning-transparent)",
                              color:      row.status === "completed" ? "var(--success)" : "var(--warning)",
                              fontSize: 12, fontWeight: 500,
                            }}>
                            <i className={`ti ${row.status === "completed" ? "ti-circle-check" : "ti-clock"}`} />
                            {row.status || "pending"}
                          </span>
                        </td>
                        {canWrite && (
                          <td>
                            <div className="d-flex gap-1">
                              <button
                                className="btn btn-sm btn-outline-primary d-flex align-items-center gap-1"
                                style={{ borderRadius: 7, fontSize: 12, padding: "5px 12px" }}
                                onClick={() => openEdit(row)}
                              >
                                <i className="ti ti-edit" style={{ fontSize: 12 }} /> Edit
                              </button>
                              <button
                                className="btn btn-sm btn-outline-danger d-flex align-items-center gap-1"
                                style={{ borderRadius: 7, fontSize: 12, padding: "5px 12px" }}
                                onClick={() => confirmDelete(row)}
                              >
                                <i className="ti ti-trash" style={{ fontSize: 12 }} /> Delete
                              </button>
                            </div>
                          </td>
                        )}
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

        </div>
        <CommonFooter />
      </div>

      {/* ════════════════════════════════════════════════════════════════════
          ADD / EDIT MODAL
          State dropdown with manually entered City and Tower
      ════════════════════════════════════════════════════════════════════ */}
      {modalMode !== null && (
        <div style={overlayStyle} onClick={closeModal}>
          <div style={modalBoxStyle} onClick={e => e.stopPropagation()}>

            {/* Header */}
            <div style={{
              background: isEditMode
                ? "linear-gradient(135deg,var(--info),var(--info))"
                : "linear-gradient(135deg,var(--info),var(--info))",
              padding: "18px 24px", display: "flex", alignItems: "center",
              justifyContent: "space-between", flexShrink: 0,
            }}>
              <div className="d-flex align-items-center gap-2">
                <div className="d-flex align-items-center justify-content-center rounded-3"
                  style={{ width: 36, height: 36, background: "rgba(255,255,255,0.18)" }}>
                  <i className={`ti ${isEditMode ? "ti-edit" : "ti-plus"}`}
                    style={{ fontSize: 18, color: "var(--white)" }} />
                </div>
                <h5 className="mb-0 fw-bold text-white" style={{ fontSize: 17 }}>
                  {isEditMode ? "Edit Unit" : "Add New Unit"}
                </h5>
              </div>
              <button type="button" className="btn-close btn-close-white"
                onClick={closeModal} disabled={saving} style={{ opacity: 0.85 }} />
            </div>

            {/* Body */}
            <div style={{ padding: "24px 28px", overflowY: "auto" }}>

              {/* Client ownership selector */}
              <div className="d-flex align-items-center gap-2 rounded-3 px-3 py-2 mb-3"
                style={{ background: "var(--info-transparent)", border: "1px solid var(--info-transparent)", fontSize: 12 }}>
                <i className="ti ti-building" style={{ color: "var(--info)" }} />
                <label htmlFor="active-unit-client" className="mb-0 flex-shrink-0" style={{ color: "var(--info)" }}>
                  Saving under
                </label>
                <select
                  id="active-unit-client"
                  className="form-select form-select-sm"
                  style={{ borderRadius: 8, fontSize: 12 }}
                  value={selectedTenantId ?? ""}
                  disabled={saving || isLoadingTenants}
                  onChange={event => selectTenant(event.target.value ? Number(event.target.value) : null)}
                  aria-label="Select Active Unit client"
                >
                  <option value="">Select Client / Tenant</option>
                  {tenants
                    .filter(tenant => !tenant.status || tenant.status.toUpperCase() === "ACTIVE")
                    .map(tenant => {
                      const id = tenant.tenantId ?? tenant.id;
                      return (
                        <option key={id} value={id}>
                          {tenant.hospitalName} ({tenant.clientCode})
                        </option>
                      );
                    })}
                </select>
              </div>

              {/* Error */}
              {formError && (
                <div className="alert alert-danger py-2 mb-3 d-flex align-items-start gap-2"
                  style={{ borderRadius: 10, fontSize: 13 }}>
                  <i className="ti ti-alert-circle flex-shrink-0 mt-1" />
                  <span>{formError}</span>
                </div>
              )}

              <div className="row g-3">

                {/* State */}
                <div className="col-12">
                  <label style={lblStyle}>
                    <i className="ti ti-map-2 me-1 text-primary" />
                    State <span className="text-danger">*</span>
                  </label>
                  <select
                    className="form-select"
                    style={{ borderRadius: 10, fontSize: 14 }}
                    value={formData.state}
                    onChange={e => {
                      setFormData(p => ({ ...p, state: e.target.value, city: "", tower: "" }));
                      setFormError("");
                    }}
                  >
                    <option value="">— Select State —</option>
                    {INDIAN_STATES.map(state => (
                      <option key={state} value={state}>{state}</option>
                    ))}
                  </select>
                </div>

                {/* City */}
                <div className="col-6">
                  <label style={lblStyle}>
                    <i className="ti ti-map-pin me-1 text-primary" />
                    City <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    className="form-control"
                    style={{ borderRadius: 10, fontSize: 14 }}
                    placeholder="Enter City"
                    value={formData.city}
                    onChange={e => {
                      setFormData(p => ({ ...p, city: e.target.value }));
                      setFormError("");
                    }}
                  />
                </div>

                {/* Tower */}
                <div className="col-6">
                  <label style={lblStyle}>
                    <i className="ti ti-tower me-1 text-primary" />
                    Tower <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    className="form-control"
                    style={{ borderRadius: 10, fontSize: 14 }}
                    placeholder="Enter Tower"
                    value={formData.tower}
                    onChange={e => {
                      setFormData(p => ({ ...p, tower: e.target.value }));
                      setFormError("");
                    }}
                  />
                </div>

                {/* Number of Devices */}
                <div className="col-6">
                  <label style={lblStyle}>
                    <i className="ti ti-cpu me-1 text-primary" />
                    No. of Devices <span className="text-danger">*</span>
                  </label>
                  <input
                    type="number"
                    className="form-control"
                    style={{ borderRadius: 10, fontSize: 14 }}
                    min={1}
                    step={1}
                    placeholder="e.g. 150"
                    value={formData.noOfDevices}
                    onChange={e => {
                      const v = e.target.value;
                      if (v === "") { setFormData(p => ({ ...p, noOfDevices: "" })); return; }
                      const n = Number(v);
                      if (!isNaN(n) && n >= 1) {
                        setFormData(p => ({ ...p, noOfDevices: Math.floor(n).toString() }));
                      }
                    }}
                    // eslint-disable-next-line @typescript-eslint/no-unused-expressions
                    onKeyDown={e => { if (e.key === "Enter") isEditMode ? submitEdit() : submitAdd(); }}
                  />
                </div>

                {/* Date */}
                <div className="col-12">
                  <label style={lblStyle}>
                    <i className="ti ti-calendar me-1 text-primary" />
                    Date <span className="text-danger">*</span>
                  </label>
                  <input
                    type="date"
                    className="form-control"
                    style={{ borderRadius: 10, fontSize: 14 }}
                    value={formData.date}
                    onChange={e => setFormData(p => ({ ...p, date: e.target.value }))}
                  />
                </div>

                {/* Live duplicate warning */}
                {liveDuplicate && (
                  <div className="col-12">
                    <div className="d-flex align-items-start gap-2 rounded-3 px-3 py-2"
                      style={{ background: "var(--orange-transparent)", border: "1px solid var(--orange-transparent)", fontSize: 12 }}>
                      <i className="ti ti-alert-triangle mt-1 flex-shrink-0"
                        style={{ color: "var(--orange)" }} />
                      <span style={{ color: "var(--orange)" }}>
                        A unit for <strong>{formData.city}</strong> / Tower{" "}
                        <strong>{formData.tower}</strong> already exists.
                        Edit the existing unit instead.
                      </span>
                    </div>
                  </div>
                )}

              </div>
            </div>

            {/* Footer */}
            <div style={{
              background: "var(--gray-100)", padding: "16px 28px", borderTop: "1px solid var(--gray-200)",
              display: "flex", justifyContent: "flex-end", gap: 12, flexShrink: 0,
            }}>
              <button type="button"
                className="btn btn-outline-secondary d-flex align-items-center gap-2"
                onClick={closeModal} disabled={saving}
                style={{ borderRadius: 10, minWidth: 110, fontWeight: 600 }}>
                <i className="ti ti-x" /> Cancel
              </button>
              <button type="button"
                className={`btn d-flex align-items-center gap-2 ${isEditMode ? "btn-warning" : "btn-primary"}`}
                onClick={isEditMode ? submitEdit : submitAdd}
                disabled={saving || liveDuplicate}
                style={{ borderRadius: 10, minWidth: 140, fontWeight: 600 }}>
                {saving ? (
                  <><span className="spinner-border spinner-border-sm" />
                    {isEditMode ? "Saving…" : "Adding…"}</>
                ) : (
                  <><i className={`ti ${isEditMode ? "ti-device-floppy" : "ti-plus"}`} />
                    {isEditMode ? "Save Changes" : "Add Unit"}</>
                )}
              </button>
            </div>

          </div>
        </div>
      )}

      {/* ════════════════════════════════════════════════════════════════════
          DELETE CONFIRM MODAL
      ════════════════════════════════════════════════════════════════════ */}
      {deleteTarget && (
        <div style={overlayStyle} onClick={() => { if (!deleting) setDeleteTarget(null); }}>
          <div style={{ ...modalBoxStyle, maxWidth: 420 }} onClick={e => e.stopPropagation()}>

            {/* Header */}
            <div style={{
              background: "linear-gradient(135deg,var(--danger),var(--danger))",
              padding: "18px 24px", display: "flex", alignItems: "center",
              justifyContent: "space-between", flexShrink: 0,
            }}>
              <div className="d-flex align-items-center gap-2">
                <div className="d-flex align-items-center justify-content-center rounded-3"
                  style={{ width: 36, height: 36, background: "rgba(255,255,255,0.18)" }}>
                  <i className="ti ti-alert-triangle" style={{ fontSize: 18, color: "var(--white)" }} />
                </div>
                <h5 className="mb-0 fw-bold text-white" style={{ fontSize: 17 }}>Confirm Delete</h5>
              </div>
              <button type="button" className="btn-close btn-close-white"
                onClick={() => setDeleteTarget(null)} disabled={deleting} style={{ opacity: 0.85 }} />
            </div>

            {/* Body */}
            <div style={{ padding: "24px 28px", textAlign: "center" }}>
              <div className="d-inline-flex align-items-center justify-content-center rounded-circle mb-3"
                style={{ width: 64, height: 64, background: "var(--danger-transparent)" }}>
                <i className="ti ti-trash" style={{ fontSize: 28, color: "var(--danger)" }} />
              </div>
              <h5 className="fw-bold mb-2" style={{ color: "var(--heading-color)", fontSize: 16 }}>Are you sure?</h5>
              <p className="text-muted mb-3" style={{ fontSize: 14 }}>You are about to deactivate this unit:</p>

              <div className="rounded-3 p-3 mb-3"
                style={{ background: "var(--gray-100)", border: "1px solid var(--gray-200)", textAlign: "left", fontSize: 13, lineHeight: 1.9 }}>
                {deleteTarget.state && (
                  <div>
                    <strong style={{ color: "var(--gray-600)" }}>State:</strong>{" "}
                    <span style={{ color: "var(--heading-color)", fontWeight: 500 }}>{deleteTarget.state}</span>
                  </div>
                )}
                <div>
                  <strong style={{ color: "var(--gray-600)" }}>City:</strong>{" "}
                  <span style={{ color: "var(--heading-color)", fontWeight: 500 }}>
                    {deleteTarget.city ?? deleteTarget.location}
                  </span>
                </div>
                <div>
                  <strong style={{ color: "var(--gray-600)" }}>Tower:</strong>{" "}
                  <span style={{ color: "var(--heading-color)", fontWeight: 500 }}>{deleteTarget.tower}</span>
                </div>
                <div>
                  <strong style={{ color: "var(--gray-600)" }}>Devices:</strong>{" "}
                  <span style={{ color: "var(--heading-color)", fontWeight: 500 }}>
                    {(deleteTarget.noOfDevices ?? 0).toLocaleString()}
                  </span>
                </div>
                <div>
                  <strong style={{ color: "var(--gray-600)" }}>Date:</strong>{" "}
                  <span style={{ color: "var(--heading-color)", fontWeight: 500 }}>
                    {fmtDate(deleteTarget.date ?? deleteTarget.createdAt)}
                  </span>
                </div>
              </div>

              <div className="alert alert-warning d-flex align-items-start gap-2 mb-0"
                style={{ borderRadius: 10, fontSize: 13, textAlign: "left" }}>
                <i className="ti ti-info-circle mt-1 flex-shrink-0" />
                <span>
                  This unit will be <strong>soft-deleted</strong> (deactivated).
                  It disappears from reports but the record is preserved in the database.
                </span>
              </div>
            </div>

            {/* Footer */}
            <div style={{ background: "var(--gray-100)", padding: "16px 28px", borderTop: "1px solid var(--gray-200)", display: "flex", justifyContent: "center", gap: 12, flexShrink: 0 }}>
              <button type="button"
                className="btn btn-outline-secondary d-flex align-items-center gap-2"
                onClick={() => setDeleteTarget(null)} disabled={deleting}
                style={{ borderRadius: 10, minWidth: 110, fontWeight: 600 }}>
                <i className="ti ti-x" /> Cancel
              </button>
              <button type="button"
                className="btn btn-danger d-flex align-items-center gap-2"
                onClick={executeDelete} disabled={deleting}
                style={{ borderRadius: 10, minWidth: 160, fontWeight: 600 }}>
                {deleting ? (
                  <><span className="spinner-border spinner-border-sm" /> Deactivating…</>
                ) : (
                  <><i className="ti ti-trash" /> Yes, Deactivate</>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default ActiveUnitsPage;

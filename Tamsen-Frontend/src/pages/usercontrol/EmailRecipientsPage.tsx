// src/pages/reports/EmailRecipientsPage.tsx
import React, { useEffect, useState, useCallback, useMemo } from "react";
import baseApi from "./../../components/common-api/apiClient";
import { toast, ToastContainer } from "react-toastify";
import "react-toastify/dist/ReactToastify.css";
import "./EmailRecipientsPage.scss";
import { Globe2, Mail, MapPin, Plus, RefreshCw, Trash2 } from "lucide-react";

/* =========================
   Types
   ========================= */
type LocationToMap = Record<string, string[]>;
type LocationCcMap = Record<string, string[]>;

type FlatRecipient = {
  email: string;
  location: string;
};

/* =========================
   Helpers
   ========================= */
const emailRegex = /.+@.+\..+/;

const showToast = (
  message: string,
  type: "success" | "error" | "info" | "warning"
) => {
  const toastId = `email-management-${type}-${message}`;
  if (toast.isActive(toastId)) return;
  if (type === "success") toast.success(message, { toastId });
  if (type === "error") toast.error(message, { toastId });
  if (type === "info") toast.info(message, { toastId });
  if (type === "warning") toast.warning(message, { toastId });
};

const handleEmailError = (error: any, fallback: string) => {
  if (error?.response?.status === 401) {
    showToast("Session expired. Please sign in again to continue.", "warning");
    return;
  }
  showToast(error?.response?.data || error?.message || fallback, "error");
};

/* =========================
   Main Component
   ========================= */
const EmailRecipientsPage: React.FC = () => {
  const token = localStorage.getItem("authToken") || "";
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const headers = useMemo(() => ({
    Authorization: token ? `Bearer ${token}` : "",
    "X-Skip-Auth-Redirect": "true",
  }), [token]);

  // ─── Active Tab ───────────────────────────────────────────
  type TabKey = "to" | "cc" | "global" | "summary";
  const [activeTab, setActiveTab] = useState<TabKey>("to");

  // ─── TO Recipients ────────────────────────────────────────
  const [locationToMap, setLocationToMap] = useState<LocationToMap>({});
  const [selectedLocationTo, setSelectedLocationTo] = useState<string>("");
  const [newToEmail, setNewToEmail] = useState<string>("");
  const [toFilterLoc, setToFilterLoc] = useState<string>("");
  const [selectedToEmails, setSelectedToEmails] = useState<Set<string>>(new Set());
  const [currentPage, setCurrentPage] = useState<number>(1);
  const itemsPerPage = 5;

  // ─── CC by Location ───────────────────────────────────────
  const [locationCcMap, setLocationCcMap] = useState<LocationCcMap>({});
  const [selectedLocationCc, setSelectedLocationCc] = useState<string>("");
  const [newCcEmail, setNewCcEmail] = useState<string>("");
  const [ccFilterLoc, setCcFilterLoc] = useState<string>("");

  // ─── Global CC ────────────────────────────────────────────
  const [ccGlobal, setCcGlobal] = useState<string[]>([]);
  const [newGlobalCcEmail, setNewGlobalCcEmail] = useState<string>("");

  // ─── Misc ─────────────────────────────────────────────────
  const [cronEnabled, setCronEnabled] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(false);
  const [refreshTrigger, setRefreshTrigger] = useState<number>(0);

  /* ──────────────────────────────────────────────────────────
     Derived
  ────────────────────────────────────────────────────────── */
  const allLocations = Array.from(
    new Set([...Object.keys(locationToMap), ...Object.keys(locationCcMap)])
  );

  const flatRecipients: FlatRecipient[] = Object.entries(locationToMap).flatMap(
    ([loc, emails]) => emails.map((email) => ({ email, location: loc }))
  );

  const filteredRecipients = toFilterLoc
    ? flatRecipients.filter((r) => r.location === toFilterLoc)
    : flatRecipients;

  const totalItems = filteredRecipients.length;
  const totalPages = Math.max(1, Math.ceil(totalItems / itemsPerPage));
  const startIndex = (currentPage - 1) * itemsPerPage;
  const paginatedRecipients = filteredRecipients.slice(
    startIndex,
    startIndex + itemsPerPage
  );

  const flatCcList: FlatRecipient[] = Object.entries(locationCcMap).flatMap(
    ([loc, emails]) => emails.map((email) => ({ email, location: loc }))
  );
  const filteredCcList = ccFilterLoc
    ? flatCcList.filter((r) => r.location === ccFilterLoc)
    : flatCcList;

  /* ──────────────────────────────────────────────────────────
     API Loaders
  ────────────────────────────────────────────────────────── */
  const loadLocationToMap = useCallback(async () => {
    try {
      const res = await baseApi.get("/recipients/to", { headers });
      const map: LocationToMap = res.data ?? {};
      setLocationToMap(map);
      if (!selectedLocationTo && Object.keys(map).length) {
        setSelectedLocationTo(Object.keys(map)[0]);
      }
    } catch (error) {
      handleEmailError(error, "Failed to load TO recipients");
    }
  }, [headers, selectedLocationTo]);

  const loadLocationCcMap = useCallback(async () => {
    try {
      const res = await baseApi.get("/cc/locations", { headers });
      const map: LocationCcMap = res.data ?? {};
      setLocationCcMap(map);
      if (!selectedLocationCc && Object.keys(map).length) {
        setSelectedLocationCc(Object.keys(map)[0]);
      }
    } catch (error) {
      handleEmailError(error, "Failed to load CC by location");
    }
  }, [headers, selectedLocationCc]);

  const loadCcGlobal = useCallback(async () => {
    try {
      const res = await baseApi.get("/cc", { headers });
      setCcGlobal(res.data ?? []);
    } catch (error) {
      handleEmailError(error, "Failed to load global CCs");
    }
  }, [headers]);

  const loadCronStatus = useCallback(async () => {
    try {
      const res = await baseApi.get("/cron/status", { headers });
      setCronEnabled(!!res.data?.enabled);
    } catch (error) {
      // silent fallback - keep current state
      handleEmailError(error, "Failed to load cron status");
    }
  }, [headers]);

  const refreshAll = () => {
    setRefreshTrigger((p) => p + 1);
    setCurrentPage(1);
    setSelectedToEmails(new Set());
  };

  useEffect(() => {
    loadLocationToMap();
    loadLocationCcMap();
    loadCcGlobal();
    loadCronStatus();
  }, [loadCcGlobal, loadCronStatus, loadLocationCcMap, loadLocationToMap, refreshTrigger]);

  /* ──────────────────────────────────────────────────────────
     TO Recipients Actions
  ────────────────────────────────────────────────────────── */
  const addToRecipient = async () => {
    if (!selectedLocationTo || !newToEmail.trim()) {
      return showToast("Location and email are required", "warning");
    }
    if (!emailRegex.test(newToEmail.trim())) {
      return showToast("Invalid email format", "warning");
    }
    setLoading(true);
    try {
      await baseApi.post(
        `/recipients/to/add?location=${encodeURIComponent(
          selectedLocationTo
        )}&email=${encodeURIComponent(newToEmail.trim())}`,
        null,
        { headers }
      );
      showToast(`Added ${newToEmail.trim()} → ${selectedLocationTo}`, "success");
      setNewToEmail("");
      await loadLocationToMap();
    } catch (err: any) {
      handleEmailError(err, "Failed to add");
    } finally {
      setLoading(false);
    }
  };

  const removeToRecipient = async (location: string, email: string) => {
    setLoading(true);
    try {
      await baseApi.delete(
        `/recipients/to/remove?location=${encodeURIComponent(
          location
        )}&email=${encodeURIComponent(email)}`,
        { headers }
      );
      showToast(`Removed ${email}`, "success");
      const key = `${email}|${location}`;
      if (selectedToEmails.has(key)) {
        const s = new Set(selectedToEmails);
        s.delete(key);
        setSelectedToEmails(s);
      }
      await loadLocationToMap();
    } catch (err: any) {
      handleEmailError(err, "Failed to remove");
    } finally {
      setLoading(false);
    }
  };

  const removeSelectedTos = async () => {
    if (selectedToEmails.size === 0)
      return showToast("Nothing selected", "info");
    if (!confirm(`Remove ${selectedToEmails.size} selected recipient(s)?`)) return;
    setLoading(true);
    for (const key of Array.from(selectedToEmails)) {
      const [email, loc] = key.split("|");
      try {
        await baseApi.delete(
          `/recipients/to/remove?location=${encodeURIComponent(
            loc
          )}&email=${encodeURIComponent(email)}`,
          { headers }
        );
      } catch (e) {
        console.warn("Failed to remove", email, loc, e);
        handleEmailError(e, "Failed to remove selected recipient");
      }
    }
    showToast(`Removed ${selectedToEmails.size} recipient(s)`, "success");
    setSelectedToEmails(new Set());
    await loadLocationToMap();
    setLoading(false);
  };

  const toggleSelectTo = (email: string, loc: string) => {
    const key = `${email}|${loc}`;
    const s = new Set(selectedToEmails);
    // eslint-disable-next-line @typescript-eslint/no-unused-expressions
    s.has(key) ? s.delete(key) : s.add(key);
    setSelectedToEmails(s);
  };

  const toggleSelectAll = (checked: boolean) => {
    const s = new Set(selectedToEmails);
    paginatedRecipients.forEach(({ email, location }) => {
      const key = `${email}|${location}`;
      // eslint-disable-next-line @typescript-eslint/no-unused-expressions
      checked ? s.add(key) : s.delete(key);
    });
    setSelectedToEmails(s);
  };

  /* ──────────────────────────────────────────────────────────
     CC by Location Actions
  ────────────────────────────────────────────────────────── */
  const addCcForLocation = async () => {
    if (!selectedLocationCc || !newCcEmail.trim()) {
      return showToast("Location and email are required", "warning");
    }
    if (!emailRegex.test(newCcEmail.trim())) {
      return showToast("Invalid email format", "warning");
    }
    setLoading(true);
    try {
      await baseApi.post(
        `/cc/locations/add?location=${encodeURIComponent(
          selectedLocationCc
        )}&email=${encodeURIComponent(newCcEmail.trim())}`,
        null,
        { headers }
      );
      showToast(`CC ${newCcEmail.trim()} added for ${selectedLocationCc}`, "success");
      setNewCcEmail("");
      await loadLocationCcMap();
    } catch (err: any) {
      handleEmailError(err, "Failed to add CC");
    } finally {
      setLoading(false);
    }
  };

  const removeCcForLocation = async (location: string, email: string) => {
    setLoading(true);
    try {
      await baseApi.delete(
        `/cc/locations/remove?location=${encodeURIComponent(
          location
        )}&email=${encodeURIComponent(email)}`,
        { headers }
      );
      showToast(`Removed CC ${email}`, "success");
      await loadLocationCcMap();
    } catch (err: any) {
      handleEmailError(err, "Failed to remove CC");
    } finally {
      setLoading(false);
    }
  };

  const clearCcForLocation = async (location: string) => {
    if (!location) return showToast("Select a location first", "warning");
    if (!confirm(`Clear all CCs for ${location}?`)) return;
    setLoading(true);
    try {
      await baseApi.delete(
        `/cc/locations/clear?location=${encodeURIComponent(location)}`,
        { headers }
      );
      showToast(`Cleared CCs for ${location}`, "success");
      await loadLocationCcMap();
    } catch (err: any) {
      handleEmailError(err, "Failed to clear");
    } finally {
      setLoading(false);
    }
  };

  /* ──────────────────────────────────────────────────────────
     Global CC Actions
  ────────────────────────────────────────────────────────── */
  const addGlobalCc = async () => {
    if (!newGlobalCcEmail.trim())
      return showToast("Email required", "warning");
    if (!emailRegex.test(newGlobalCcEmail.trim()))
      return showToast("Invalid email format", "warning");
    setLoading(true);
    try {
      await baseApi.post(
        `/cc/add?email=${encodeURIComponent(newGlobalCcEmail.trim())}`,
        null,
        { headers }
      );
      showToast(`Global CC ${newGlobalCcEmail.trim()} added`, "success");
      setNewGlobalCcEmail("");
      await loadCcGlobal();
    } catch (err: any) {
      handleEmailError(err, "Failed to add global CC");
    } finally {
      setLoading(false);
    }
  };

  const removeGlobalCc = async (email: string) => {
    setLoading(true);
    try {
      await baseApi.delete(`/cc/remove?email=${encodeURIComponent(email)}`, {
        headers,
      });
      showToast(`Removed global CC ${email}`, "success");
      await loadCcGlobal();
    } catch (err: any) {
      handleEmailError(err, "Failed to remove");
    } finally {
      setLoading(false);
    }
  };

  /* ──────────────────────────────────────────────────────────
     Cron
  ────────────────────────────────────────────────────────── */
  const toggleCron = async (enable: boolean) => {
    setLoading(true);
    try {
      await baseApi.post(`/cron/toggle?enable=${enable}`, null, { headers });
      setCronEnabled(enable);
      showToast(`Cron job ${enable ? "enabled" : "disabled"}`, "success");
    } catch (err: any) {
      handleEmailError(err, "Failed to toggle cron");
    } finally {
      setLoading(false);
    }
  };

  /* ──────────────────────────────────────────────────────────
     Helpers for filter + page
  ────────────────────────────────────────────────────────── */
  const handleToFilterLoc = (loc: string) => {
    setToFilterLoc(loc);
    setCurrentPage(1);
  };

  /* ──────────────────────────────────────────────────────────
     Render helpers
  ────────────────────────────────────────────────────────── */
  const TabButton: React.FC<{
    id: TabKey;
    label: string;
    count?: number;
  }> = ({ id, label, count }) => (
    <button
      onClick={() => setActiveTab(id)}
      style={{
        padding: "10px 24px",
        border: "none",
        borderBottom: activeTab === id ? "2px solid var(--bs-primary)" : "2px solid transparent",
        background: "transparent",
        cursor: "pointer",
        fontWeight: activeTab === id ? 600 : 500,
        fontSize: "0.9rem",
        color: activeTab === id ? "var(--bs-primary)" : "var(--bs-secondary-color)",
        display: "inline-flex",
        alignItems: "center",
        gap: "8px",
        transition: "all 0.2s ease",
        whiteSpace: "nowrap",
      }}
    >
      {label}
      {count !== undefined && (
        <span
          style={{
            background: activeTab === id ? "var(--bs-primary-bg-subtle)" : "var(--bs-tertiary-bg)",
            color: activeTab === id ? "var(--bs-primary-text-emphasis)" : "var(--bs-secondary-color)",
            borderRadius: "40px",
            padding: "2px 10px",
            fontSize: "0.7rem",
            fontWeight: 600,
          }}
        >
          {count}
        </span>
      )}
    </button>
  );

  const Badge: React.FC<{ type: "TO" | "CC" | "GLOBAL CC" }> = ({ type }) => {
    const variant = type === "TO" ? "primary" : type === "CC" ? "success" : "warning";
    return (
      <span className={`badge rounded-pill text-bg-${variant}`}>
        {type}
      </span>
    );
  };

  const SectionCard: React.FC<{
    title: string;
    children: React.ReactNode;
    action?: React.ReactNode;
  }> = ({ title, children, action }) => (
    <div className="card border-0 shadow-sm rounded-4 mb-4">
      <div className="card-body p-4">
        <div className="d-flex justify-content-between align-items-center mb-4 flex-wrap gap-3">
          <h3 className="h6 fw-semibold mb-0 d-flex align-items-center gap-2">
            <span className="border-start border-3 border-primary ps-3">{title}</span>
          </h3>
          {action}
        </div>
        {children}
      </div>
    </div>
  );

  const AddForm: React.FC<{
    emailValue: string;
    onEmailChange: (v: string) => void;
    onSubmit: () => void;
    loading: boolean;
    locationSelect?: React.ReactNode;
    submitLabel?: string;
    placeholder?: string;
  }> = ({
    emailValue,
    onEmailChange,
    onSubmit,
    loading,
    locationSelect,
    submitLabel = "Add",
    placeholder = "Email address",
  }) => (
    <div className="row g-3 align-items-end">
      <div className="col-md-6">
        <input
          type="email"
          placeholder={placeholder}
          value={emailValue}
          onChange={(e) => onEmailChange(e.target.value)}
          onKeyDown={(e) => e.key === "Enter" && onSubmit()}
          className="form-control"
        />
      </div>
      {locationSelect && (
        <div className="col-md-3">{locationSelect}</div>
      )}
      <button
        onClick={onSubmit}
        disabled={loading}
        className="col-md-3 btn btn-primary"
      >
        <Plus size={16} className="me-1" /> {submitLabel}
      </button>
    </div>
  );

  const EmptyRow: React.FC<{ colSpan: number; message?: string }> = ({
    colSpan,
    message = "No records",
  }) => (
    <tr>
      <td
        colSpan={colSpan}
          className="text-center text-muted py-5"
      >
        {message}
      </td>
    </tr>
  );

  const ActionBtn: React.FC<{
    onClick: () => void;
    disabled?: boolean;
    variant?: "danger" | "default";
    size?: "sm" | "md";
    children: React.ReactNode;
  }> = ({
    onClick,
    disabled,
    variant = "default",
    size = "sm",
    children,
  }) => (
    <button
      onClick={onClick}
      disabled={disabled}
      className={`btn btn-${variant === "danger" ? "outline-danger" : "outline-secondary"} ${size === "sm" ? "btn-sm" : ""}`}
    >
      {variant === "danger" && <Trash2 size={14} className="me-1" />}{children}
    </button>
  );

  /* ──────────────────────────────────────────────────────────
     Render
  ────────────────────────────────────────────────────────── */
  return (
    <div className="page-wrapper email-management-page">
      <div className="content">
        <div className="min-vh-100 bg-light p-3 p-lg-4">
      <ToastContainer position="top-right" autoClose={300} />

      {/* Main container with side lift and balanced spacing */}

      <div className="container-fluid px-lg-4">
     {/* <divnpm 
        style={{
          maxWidth: "1500px",
          margin: "0 auto",
          width: "100%",
        }}
      >
        */}
        {/* ── Header Card ── */}
        <div className="email-page-header"
          style={{
            background: "var(--bs-body-bg)",
            borderRadius: "20px",
            border: "1px solid var(--bs-border-color)",
            boxShadow: "var(--bs-box-shadow-sm)",
            padding: "1.25rem 1.75rem",
            marginBottom: "1.75rem",
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            flexWrap: "wrap",
            gap: "1rem",
          }}
        >
          <div>
            <h1 className="h4 fw-bold mb-0 text-body d-flex align-items-center">
              <><Mail size={22} className="text-primary me-2" /> Email Recipients &amp; CC Management</>
            </h1>

           {/*<p style={{ margin: "4px 0 0", fontSize: "0.8rem", color: "#64748b" }}>
              Manage TO recipients, CC by location, and global CC settings
            </p>*/}

          </div>
          <div style={{ display: "flex", gap: "12px", alignItems: "center" }}>
            <label
              style={{
                display: "flex",
                alignItems: "center",
                gap: "10px",
                cursor: "pointer",
                fontSize: "0.85rem",
                fontWeight: 500,
                color: "#334155",
                background: "#f8fafc",
                padding: "6px 14px",
                borderRadius: "40px",
                border: "1px solid #e2e8f0",
              }}
            >
              <div
                onClick={() => !loading && toggleCron(!cronEnabled)}
                style={{
                  width: "42px",
                  height: "24px",
                  borderRadius: "999px",
                  background: cronEnabled ? "#2563eb" : "#cbd5e1",
                  position: "relative",
                  cursor: loading ? "not-allowed" : "pointer",
                  transition: "background 0.2s",
                  flexShrink: 0,
                }}
              >
                <div
                  style={{
                    width: "18px",
                    height: "18px",
                    background: "#fff",
                    borderRadius: "50%",
                    position: "absolute",
                    top: "3px",
                    left: cronEnabled ? "21px" : "3px",
                    transition: "left 0.2s",
                    boxShadow: "0 1px 3px rgba(0,0,0,0.2)",
                  }}
                />
              </div>
              <span style={{ fontSize: "0.8rem" }}>Cron Job {cronEnabled ? "ON" : "OFF"}</span>
            </label>
            <ActionBtn onClick={refreshAll} disabled={loading} size="md">
              <RefreshCw size={15} className="me-1" /> Refresh
            </ActionBtn>
          </div>
        </div>

        {/* ── Metrics Row ── */}
        <div className="email-metrics-grid"
          style={{
            display: "grid",
            gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))",
            gap: "1rem",
            marginBottom: "1.75rem",
          }}
        >
          {[
            { label: "TO Recipients", value: flatRecipients.length, tone: "primary", icon: <Mail size={24} /> },
            { label: "CC by Location", value: flatCcList.length, tone: "success", icon: <MapPin size={24} /> },
            { label: "Global CC", value: ccGlobal.length, tone: "warning", icon: <Globe2 size={24} /> },
          ].map((m) => (
            <div className="email-metric-card"
              key={m.label}
              style={{
                background: "#fff",
                border: "1px solid #e9eef3",
                borderRadius: "20px",
                padding: "1rem 1.25rem",
                boxShadow: "0 1px 2px rgba(0,0,0,0.02)",
                transition: "transform 0.1s",
                display: "flex",
                alignItems: "center",
                justifyContent: "space-between",
              }}
            >
              <div>
                <div className={`fs-2 fw-bold text-${m.tone}`}>
                  {m.value}
                </div>
                <div className="small text-body-secondary fw-medium">
                  {m.label}
                </div>
              </div>
              <div className={`text-${m.tone} opacity-50`}>{m.icon}</div>
            </div>
          ))}
        </div>

        {/* ── Tabs Container ── */}
        <div className="email-tabs-shell"
          style={{
            background: "#fff",
            border: "1px solid #e9eef3",
            borderRadius: "20px",
            overflow: "hidden",
            boxShadow: "0 4px 12px rgba(0,0,0,0.02)",
          }}
        >
          <div className="email-tabs-nav"
            style={{
              display: "flex",
              borderBottom: "1px solid #e9eef3",
              overflowX: "auto",
              padding: "0 0.5rem",
              background: "#fff",
              gap: "0.25rem",
            }}
          >
            <TabButton id="to" label="TO Recipients" count={flatRecipients.length} />
            <TabButton id="cc" label="CC by Location" count={flatCcList.length} />
            <TabButton id="global" label="Global CC" count={ccGlobal.length} />
            <TabButton id="summary" label="Full Summary" />
          </div>

          <div style={{ padding: "1.75rem" }}>
            {/* ════════════════════════════════════════
                TAB: TO Recipients
            ════════════════════════════════════════ */}
            {activeTab === "to" && (
              <>
                <SectionCard title="Add Recipient">
                  <AddForm
                    emailValue={newToEmail}
                    onEmailChange={setNewToEmail}
                    onSubmit={addToRecipient}
                    loading={loading}
                    submitLabel="Add Recipient"
                    placeholder="Enter email address"
                    locationSelect={
                      <select
                        value={selectedLocationTo}
                        onChange={(e) => setSelectedLocationTo(e.target.value)}
                        style={{
                          width: "100%",
                          padding: "10px 14px",
                          borderRadius: "10px",
                          border: "1px solid #cbd5e1",
                          fontSize: "0.875rem",
                          background: "#fff",
                          outline: "none",
                          cursor: "pointer",
                        }}
                      >
                        <option value="">Select Location</option>
                        {allLocations.map((loc) => (
                          <option key={loc} value={loc}>{loc}</option>
                        ))}
                      </select>
                    }
                  />
                </SectionCard>

                <SectionCard
                  title="Recipients List"
                  action={
                    <ActionBtn
                      onClick={removeSelectedTos}
                      disabled={loading || selectedToEmails.size === 0}
                      variant="danger"
                      size="sm"
                    >
                      Remove Selected ({selectedToEmails.size})
                    </ActionBtn>
                  }
                >
                  {/* Location Filter Chips */}
                  <div style={{ display: "flex", gap: "8px", flexWrap: "wrap", marginBottom: "1.5rem" }}>
                    {["", ...allLocations].map((loc) => (
                      <button
                        key={loc || "all"}
                        onClick={() => handleToFilterLoc(loc)}
                        style={{
                          padding: "5px 16px",
                          borderRadius: "40px",
                          border: "1px solid",
                          borderColor: toFilterLoc === loc ? "#2563eb" : "#e2e8f0",
                          background: toFilterLoc === loc ? "#eff6ff" : "#fff",
                          color: toFilterLoc === loc ? "#1e40af" : "#475569",
                          fontSize: "0.8rem",
                          cursor: "pointer",
                          fontWeight: toFilterLoc === loc ? 600 : 500,
                          transition: "all 0.2s",
                        }}
                      >
                        {loc || "All Locations"}
                      </button>
                    ))}
                  </div>

                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse", minWidth: "500px" }}>
                      <thead>
                        <tr style={{ background: "#f8fafc", borderBottom: "1px solid #e2e8f0" }}>
                          <th style={thStyle}><input type="checkbox" checked={paginatedRecipients.length > 0 && paginatedRecipients.every((r) => selectedToEmails.has(`${r.email}|${r.location}`))} onChange={(e) => toggleSelectAll(e.target.checked)} /></th>
                          <th style={thStyle}>Email Address</th>
                          <th style={thStyle}>Location</th>
                          <th style={thStyle}>Type</th>
                          <th style={thStyle}>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        {paginatedRecipients.length === 0 ? (
                          <EmptyRow colSpan={5} message="No recipients found" />
                        ) : (
                          paginatedRecipients.map(({ email, location }) => (
                            <tr key={`${email}-${location}`} style={{ borderBottom: "1px solid #f1f5f9", background: selectedToEmails.has(`${email}|${location}`) ? "#f0f9ff" : "transparent", transition: "background 0.1s" }}>
                              <td style={tdStyle}><input type="checkbox" checked={selectedToEmails.has(`${email}|${location}`)} onChange={() => toggleSelectTo(email, location)} /></td>
                              <td style={{ ...tdStyle, fontWeight: 500, color: "#0f172a" }}>{email}</td>
                              <td style={tdStyle}>{location}</td>
                              <td style={tdStyle}><Badge type="TO" /></td>
                              <td style={tdStyle}><ActionBtn onClick={() => removeToRecipient(location, email)} disabled={loading} variant="danger">Remove</ActionBtn></td>
                            </tr>
                          ))
                        )}
                      </tbody>
                    </table>
                  </div>

                  {totalItems > 0 && (
                    <div style={{ display: "flex", justifyContent: "flex-end", alignItems: "center", gap: "12px", marginTop: "1.25rem" }}>
                      <span style={{ fontSize: "0.8rem", color: "#475569" }}>{startIndex + 1}–{Math.min(startIndex + itemsPerPage, totalItems)} of {totalItems}</span>
                      <ActionBtn onClick={() => setCurrentPage((p) => Math.max(1, p - 1))} disabled={currentPage === 1 || loading}>← Prev</ActionBtn>
                      <span style={{ fontSize: "0.8rem", fontWeight: 500, color: "#1e293b" }}>{currentPage} / {totalPages}</span>
                      <ActionBtn onClick={() => setCurrentPage((p) => Math.min(totalPages, p + 1))} disabled={currentPage === totalPages || loading}>Next →</ActionBtn>
                    </div>
                  )}
                </SectionCard>
              </>
            )}

            {/* ════════════════════════════════════════
                TAB: CC by Location
            ════════════════════════════════════════ */}
            {activeTab === "cc" && (
              <>
                <SectionCard title="Add CC for Location">
                  <AddForm
                    emailValue={newCcEmail}
                    onEmailChange={setNewCcEmail}
                    onSubmit={addCcForLocation}
                    loading={loading}
                    submitLabel="Add CC"
                    placeholder="Enter CC email address"
                    locationSelect={
                      <select
                        value={selectedLocationCc}
                        onChange={(e) => setSelectedLocationCc(e.target.value)}
                        style={{
                          width: "100%",
                          padding: "10px 14px",
                          borderRadius: "10px",
                          border: "1px solid #cbd5e1",
                          fontSize: "0.875rem",
                          background: "#fff",
                          outline: "none",
                        }}
                      >
                        <option value="">Select Location</option>
                        {allLocations.map((loc) => (
                          <option key={loc} value={loc}>{loc}</option>
                        ))}
                      </select>
                    }
                  />
                </SectionCard>

                <SectionCard
                  title="CC List by Location"
                  action={
                    <div style={{ display: "flex", gap: "10px", alignItems: "center", flexWrap: "wrap" }}>
                      <select
                        value={ccFilterLoc}
                        onChange={(e) => setCcFilterLoc(e.target.value)}
                        style={{
                          padding: "6px 12px",
                          borderRadius: "8px",
                          border: "1px solid #cbd5e1",
                          fontSize: "0.8rem",
                          background: "#fff",
                          outline: "none",
                        }}
                      >
                        <option value="">All locations</option>
                        {allLocations.map((loc) => (
                          <option key={loc} value={loc}>{loc}</option>
                        ))}
                      </select>
                      <ActionBtn onClick={() => clearCcForLocation(ccFilterLoc || selectedLocationCc)} disabled={loading || !ccFilterLoc} variant="danger">Clear Location</ActionBtn>
                    </div>
                  }
                >
                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse", minWidth: "450px" }}>
                      <thead>
                        <tr style={{ background: "#f8fafc" }}>
                          <th style={thStyle}>Email Address</th>
                          <th style={thStyle}>Location</th>
                          <th style={thStyle}>Type</th>
                          <th style={thStyle}>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        {filteredCcList.length === 0 ? (
                          <EmptyRow colSpan={4} message="No CC recipients found" />
                        ) : (
                          filteredCcList.map(({ email, location }) => (
                            <tr key={`${email}-${location}`} style={{ borderBottom: "1px solid #f1f5f9" }}>
                              <td style={{ ...tdStyle, fontWeight: 500 }}>{email}</td>
                              <td style={tdStyle}>{location}</td>
                              <td style={tdStyle}><Badge type="CC" /></td>
                              <td style={tdStyle}><ActionBtn onClick={() => removeCcForLocation(location, email)} disabled={loading} variant="danger">Remove</ActionBtn></td>
                            </tr>
                          ))
                        )}
                      </tbody>
                    </table>
                  </div>
                </SectionCard>
              </>
            )}

            {/* ════════════════════════════════════════
                TAB: Global CC
            ════════════════════════════════════════ */}
            {activeTab === "global" && (
              <>
                <SectionCard title="Add Global CC">
                  <AddForm
                    emailValue={newGlobalCcEmail}
                    onEmailChange={setNewGlobalCcEmail}
                    onSubmit={addGlobalCc}
                    loading={loading}
                    submitLabel="Add Global CC"
                    placeholder="Enter global CC email"
                  />
                </SectionCard>

                <SectionCard title="Global CC List">
                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse", minWidth: "350px" }}>
                      <thead>
                        <tr style={{ background: "#f8fafc" }}>
                          <th style={thStyle}>Email Address</th>
                          <th style={thStyle}>Type</th>
                          <th style={thStyle}>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        {ccGlobal.length === 0 ? (
                          <EmptyRow colSpan={3} message="No global CC recipients" />
                        ) : (
                          ccGlobal.map((email) => (
                            <tr key={email} style={{ borderBottom: "1px solid #f1f5f9" }}>
                              <td style={{ ...tdStyle, fontWeight: 500 }}>{email}</td>
                              <td style={tdStyle}><Badge type="GLOBAL CC" /></td>
                              <td style={tdStyle}><ActionBtn onClick={() => removeGlobalCc(email)} disabled={loading} variant="danger">Remove</ActionBtn></td>
                            </tr>
                          ))
                        )}
                      </tbody>
                    </table>
                  </div>
                </SectionCard>
              </>
            )}

            {/* ════════════════════════════════════════
                TAB: Full Summary
            ════════════════════════════════════════ */}
            {activeTab === "summary" && (
              <SectionCard title="Full Recipients & CC Summary">
                <div style={{ marginBottom: "2rem" }}>
                  <div style={{ fontSize: "0.7rem", fontWeight: 600, textTransform: "uppercase", letterSpacing: "1px", color: "#64748b", marginBottom: "0.75rem" }}>TO Recipients ({flatRecipients.length})</div>
                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse" }}>
                      <thead><tr style={{ background: "#f8fafc" }}><th style={thStyle}>Email Address</th><th style={thStyle}>Location</th><th style={thStyle}>Type</th></tr></thead>
                      <tbody>{flatRecipients.length === 0 ? <EmptyRow colSpan={3} message="No TO recipients" /> : flatRecipients.map(({ email, location }) => (<tr key={`${email}-${location}`} style={{ borderBottom: "1px solid #f1f5f9" }}><td style={{ ...tdStyle, fontWeight: 500 }}>{email}</td><td style={tdStyle}>{location}</td><td style={tdStyle}><Badge type="TO" /></td></tr>))}</tbody>
                    </table>
                  </div>
                </div>
                <hr style={{ border: "none", borderTop: "1px solid #eef2f6", margin: "1.5rem 0" }} />
                <div style={{ marginBottom: "2rem" }}>
                  <div style={{ fontSize: "0.7rem", fontWeight: 600, textTransform: "uppercase", letterSpacing: "1px", color: "#64748b", marginBottom: "0.75rem" }}>CC by Location ({flatCcList.length})</div>
                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse" }}>
                      <thead><tr style={{ background: "#f8fafc" }}><th style={thStyle}>Email Address</th><th style={thStyle}>Location</th><th style={thStyle}>Type</th></tr></thead>
                      <tbody>{flatCcList.length === 0 ? <EmptyRow colSpan={3} message="No CC recipients" /> : flatCcList.map(({ email, location }) => (<tr key={`${email}-${location}`} style={{ borderBottom: "1px solid #f1f5f9" }}><td style={{ ...tdStyle, fontWeight: 500 }}>{email}</td><td style={tdStyle}>{location}</td><td style={tdStyle}><Badge type="CC" /></td></tr>))}</tbody>
                    </table>
                  </div>
                </div>
                <hr style={{ border: "none", borderTop: "1px solid #eef2f6", margin: "1.5rem 0" }} />
                <div>
                  <div style={{ fontSize: "0.7rem", fontWeight: 600, textTransform: "uppercase", letterSpacing: "1px", color: "#64748b", marginBottom: "0.75rem" }}>Global CC ({ccGlobal.length})</div>
                  <div style={{ overflowX: "auto", borderRadius: "12px", border: "1px solid #eef2f6" }}>
                    <table style={{ width: "100%", borderCollapse: "collapse" }}>
                      <thead><tr style={{ background: "#f8fafc" }}><th style={thStyle}>Email Address</th><th style={thStyle}>Type</th></tr></thead>
                      <tbody>{ccGlobal.length === 0 ? <EmptyRow colSpan={2} message="No global CC recipients" /> : ccGlobal.map((email) => (<tr key={email} style={{ borderBottom: "1px solid #f1f5f9" }}><td style={{ ...tdStyle, fontWeight: 500 }}>{email}</td><td style={tdStyle}><Badge type="GLOBAL CC" /></td></tr>))}</tbody>
                    </table>
                  </div>
                </div>
              </SectionCard>
            )}
          </div>
        </div>
      </div>
        </div>
      </div>
    </div>
  );
};

/* ──────────────────────────────────────────────────────────
   Shared table styles (professional spacing)
────────────────────────────────────────────────────────── */
const thStyle: React.CSSProperties = {
  textAlign: "left",
  padding: "14px 16px",
  fontSize: "0.7rem",
  fontWeight: 600,
  textTransform: "uppercase",
  letterSpacing: "0.6px",
  color: "var(--bs-secondary-color)",
  borderBottom: "1px solid var(--bs-border-color)",
  backgroundColor: "var(--bs-tertiary-bg)",
};

const tdStyle: React.CSSProperties = {
  padding: "12px 16px",
  fontSize: "0.85rem",
  color: "var(--bs-emphasis-color)",
  verticalAlign: "middle",
};

export default EmailRecipientsPage;

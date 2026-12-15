import { useQuery } from "@tanstack/react-query";
import { Spin } from "antd";
import { motion } from "framer-motion";
import { useEffect, useMemo, useState } from "react";
import CountUp from "react-countup";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";

import { all_routes } from "../../../routes/all_routes";
import {
  getAssessmentAnalytics,
  getAssessmentIdForSession,
  getDashboardStats,
  listSessionsForDashboard,
} from "./dashboard.api";
import "./AssessmentDashboard.scss";

/* ========================================================================== */
/*                                   TYPES                                    */
/* ========================================================================== */

interface DashboardCard {
  title: string;
  value: number;
  icon: string;
  variant: "primary" | "success" | "info" | "warning" | "danger";
  /** True only for the 3 fields the backend actually filters by
   *  fromDate/toDate (recentRegistrations, recentPassed, recentFailed).
   *  Everything else is an all-time total per API 9.1 and never changes
   *  when the date filter changes -- shown so that's obvious, not hidden. */
  dateFiltered?: boolean;
}

interface CardGroup {
  title: string;
  icon: string;
  cards: DashboardCard[];
}

/* ========================================================================== */
/*                                  HELPERS                                   */
/* ========================================================================== */

const getErrorMessage = (error: unknown, fallback = "Something went wrong."): string => {
  if (error instanceof Error && error.message.trim()) return error.message;
  return fallback;
};

const formatDate = (date: Date) => date.toISOString().split("T")[0];

/* ========================================================================== */
/*                              KPI CARD                                     */
/* ========================================================================== */

const KpiCard = ({ card }: { card: DashboardCard }) => (
  <div className="col-xxl-3 col-xl-4 col-lg-6 col-md-6">
    <motion.div
      whileHover={{ y: -4 }}
      transition={{ duration: 0.15 }}
      className={`card border-0 shadow-sm rounded-4 h-100 position-relative ${
        card.dateFiltered ? "border-start border-4 border-warning" : ""
      }`}
    >
      {card.dateFiltered && (
        <span className="badge bg-warning text-dark position-absolute" style={{ top: 10, right: 10, fontSize: 10 }}>
          Date filtered
        </span>
      )}
      <div className="card-body p-4">
        <div className="d-flex justify-content-between align-items-center">
          <div>
            <p className="text-muted text-uppercase fw-semibold small mb-2" style={{ letterSpacing: "0.03em" }}>
              {card.title}
            </p>
            <h2 className="fw-bold mb-0">
              <CountUp end={card.value} duration={1.2} separator="," />
            </h2>
          </div>
          <div
            className={`rounded-circle d-flex align-items-center justify-content-center flex-shrink-0 bg-${card.variant}`}
            style={{ width: 64, height: 64 }}
          >
            <i className={`ti ${card.icon} text-white fs-3`}></i>
          </div>
        </div>
      </div>
    </motion.div>
  </div>
);

/* ========================================================================== */
/*                          DEPENDENCY-FREE DONUT CHART                       */
/* ========================================================================== */

const PassFailDonut = ({ passRate, failRate }: { passRate: number; failRate: number }) => {
  const safePassRate = Number.isFinite(passRate) ? Math.max(0, Math.min(100, passRate)) : 0;

  return (
    <div
      className="rounded-circle d-flex align-items-center justify-content-center mx-auto"
      style={{
        width: 180,
        height: 180,
        background: `conic-gradient(var(--bs-success) 0% ${safePassRate}%, var(--bs-danger) ${safePassRate}% 100%)`,
      }}
    >
      <div
        className="rounded-circle bg-white d-flex flex-column align-items-center justify-content-center"
        style={{ width: 130, height: 130 }}
      >
        <h3 className="fw-bold mb-0">{safePassRate.toFixed(0)}%</h3>
        <small className="text-muted">Pass Rate</small>
        <small className="text-danger mt-1">{failRate.toFixed(0)}% Fail</small>
      </div>
    </div>
  );
};

/* ========================================================================== */
/*                                DASHBOARD                                   */
/* ========================================================================== */

const AssessmentDashboard: React.FC = () => {
  /* ====================================================================== */
  /*                              DATE FILTERS                              */
  /* ====================================================================== */

  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");

  const handleToday = () => {
    const today = formatDate(new Date());
    setFromDate(today);
    setToDate(today);
  };

  const handleYesterday = () => {
    const date = new Date();
    date.setDate(date.getDate() - 1);
    const value = formatDate(date);
    setFromDate(value);
    setToDate(value);
  };

  const handleLast7Days = () => {
    const today = new Date();
    const from = new Date();
    from.setDate(today.getDate() - 7);
    setFromDate(formatDate(from));
    setToDate(formatDate(today));
  };

  const handleLast30Days = () => {
    const today = new Date();
    const from = new Date();
    from.setDate(today.getDate() - 30);
    setFromDate(formatDate(from));
    setToDate(formatDate(today));
  };

  const clearFilters = () => {
    setFromDate("");
    setToDate("");
  };

  /* ====================================================================== */
  /*                             DASHBOARD STATS                            */
  /* ====================================================================== */

  const {
    data: stats,
    isLoading,
    isError,
    error,
    refetch,
    isFetching,
  } = useQuery({
    queryKey: ["dashboard", "stats", fromDate, toDate],
    queryFn: () => getDashboardStats(fromDate || undefined, toDate || undefined),
    placeholderData: (prev) => prev,
    retry: 1,
  });

  useEffect(() => {
    if (isError) {
      toast.error(getErrorMessage(error, "Unable to load dashboard stats."), {
        toastId: "dashboard-stats-error",
      });
    }
  }, [isError, error]);

  /* ====================================================================== */
  /*         ASSESSMENT ANALYTICS -- via a real session picker              */
  /*   (no "list all assessments" endpoint exists; must resolve through a   */
  /*    session, exactly like AssessmentResults.tsx does)                   */
  /* ====================================================================== */

  const [sessionSearch, setSessionSearch] = useState("");
  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);

  const sessionsQuery = useQuery({
    queryKey: ["dashboard", "sessions", sessionSearch],
    queryFn: () => listSessionsForDashboard(sessionSearch || undefined),
    staleTime: 30_000,
  });

  const assessmentQuery = useQuery({
    queryKey: ["dashboard", "assessment-for-session", selectedSessionId],
    queryFn: () => {
      if (!selectedSessionId) throw new Error("No session selected.");
      return getAssessmentIdForSession(selectedSessionId);
    },
    enabled: Boolean(selectedSessionId),
    retry: false,
  });

  const assessmentId = assessmentQuery.data?.id ?? null;

  const analyticsQuery = useQuery({
    queryKey: ["dashboard", "assessment-analytics", assessmentId],
    queryFn: () => {
      if (!assessmentId) throw new Error("No assessment resolved for this session.");
      return getAssessmentAnalytics(assessmentId);
    },
    enabled: Boolean(assessmentId),
    retry: 1,
  });

  useEffect(() => {
    if (analyticsQuery.isError) {
      toast.error(getErrorMessage(analyticsQuery.error, "Unable to load analytics."), {
        toastId: `dashboard-analytics-error-${assessmentId}`,
      });
    }
  }, [analyticsQuery.isError, analyticsQuery.error, assessmentId]);

  /* Auto-select the first session once the list loads, so the widget
	   isn't blank on first paint. */
  useEffect(() => {
    if (!selectedSessionId && sessionsQuery.data && sessionsQuery.data.length > 0) {
      setSelectedSessionId(sessionsQuery.data[0].id);
    }
  }, [sessionsQuery.data, selectedSessionId]);

  /* ====================================================================== */
  /*                              CARD GROUPS                               */
  /* ====================================================================== */

  const cardGroups: CardGroup[] = useMemo(
    () => [
      {
        title: "Sessions (All-Time)",
        icon: "ti-calendar-event",
        cards: [
          {
            title: "Total Sessions",
            value: stats?.totalSessions ?? 0,
            icon: "ti-calendar-event",
            variant: "primary",
          },
          {
            title: "Active Sessions",
            value: stats?.activeSessions ?? 0,
            icon: "ti-player-play",
            variant: "success",
          },
          {
            title: "Completed Sessions",
            value: stats?.completedSessions ?? 0,
            icon: "ti-circle-check",
            variant: "info",
          },
        ],
      },
      {
        title: "Registrations & Attendance (All-Time)",
        icon: "ti-users",
        cards: [
          {
            title: "Registrations",
            value: stats?.totalRegistrations ?? 0,
            icon: "ti-users",
            variant: "warning",
          },
          {
            title: "Present",
            value: stats?.totalPresent ?? 0,
            icon: "ti-user-check",
            variant: "success",
          },
          {
            title: "Absent",
            value: stats?.totalAbsent ?? 0,
            icon: "ti-user-x",
            variant: "danger",
          },
        ],
      },
      {
        title: "Assessments & Results (All-Time)",
        icon: "ti-clipboard-check",
        cards: [
          {
            title: "Assessments",
            value: stats?.totalAssessments ?? 0,
            icon: "ti-file-text",
            variant: "primary",
          },
          {
            title: "Active Assessments",
            value: stats?.activeAssessments ?? 0,
            icon: "ti-activity",
            variant: "success",
          },
          {
            title: "Passed",
            value: stats?.totalPassed ?? 0,
            icon: "ti-award",
            variant: "success",
          },
          {
            title: "Failed",
            value: stats?.totalFailed ?? 0,
            icon: "ti-alert-circle",
            variant: "danger",
          },
        ],
      },
      {
        title: "Certificates (All-Time)",
        icon: "ti-certificate",
        cards: [
          {
            title: "Certificates Issued",
            value: stats?.totalCertificates ?? 0,
            icon: "ti-certificate",
            variant: "warning",
          },
        ],
      },
    ],
    [stats],
  );

  /** The ONLY 3 fields the backend actually filters by fromDate/toDate
   *  (per API 9.1's field table). Kept in their own section, badged, so
   *  it's obvious which numbers move when you pick a date range and
   *  which ones never do. */
  const dateFilteredCards: DashboardCard[] = useMemo(
    () => [
      {
        title: "Recent Registrations",
        value: stats?.recentRegistrations ?? 0,
        icon: "ti-user-plus",
        variant: "primary",
        dateFiltered: true,
      },
      {
        title: "Recent Passed",
        value: stats?.recentPassed ?? 0,
        icon: "ti-trending-up",
        variant: "info",
        dateFiltered: true,
      },
      {
        title: "Recent Failed",
        value: stats?.recentFailed ?? 0,
        icon: "ti-trending-down",
        variant: "danger",
        dateFiltered: true,
      },
    ],
    [stats],
  );

  const allValuesZero = stats ? Object.values(stats).every((v) => v === 0) : false;

  /* ====================================================================== */
  /*                                LOADING                                 */
  /* ====================================================================== */

  if (isLoading) {
    return (
      <div className="page-wrapper assessment-dashboard-page">
        <div className="content">
          <div className="d-md-flex d-block align-items-center justify-content-between mb-4">
            <div className="breadcrumb-arrow">
              <h3 className="fw-bold mb-1">
                <i className="ti ti-layout-dashboard me-2"></i>
                Assessment Dashboard
              </h3>
              <ol className="breadcrumb m-0 py-0">
                <li className="breadcrumb-item">
                  <Link to={all_routes.dashboard}>Home</Link>
                </li>
                <li className="breadcrumb-item active">Assessment Sessions</li>
              </ol>
            </div>
          </div>
          <div className="row g-3">
            {Array.from({ length: 14 }).map((_, index) => (
              <div key={index} className="col-xl-3 col-md-6">
                <div className="card border-0 shadow-sm rounded-4">
                  <div className="card-body">
                    <div className="placeholder-glow">
                      <span className="placeholder col-12 mb-2"></span>
                      <span className="placeholder col-6"></span>
                    </div>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    );
  }

  /* ====================================================================== */
  /*                                 ERROR                                  */
  /* ====================================================================== */

  if (isError) {
    return (
      <div className="page-wrapper assessment-dashboard-page">
        <div className="content">
          <div className="alert alert-danger d-flex justify-content-between align-items-center">
            <div>
              <h5 className="mb-1">Unable to load dashboard</h5>
              <p className="mb-0">{getErrorMessage(error)}</p>
            </div>
            <button className="btn btn-danger" onClick={() => refetch()}>
              Retry
            </button>
          </div>
        </div>
      </div>
    );
  }

  /* ====================================================================== */
  /*                                  UI                                    */
  /* ====================================================================== */

  return (
    <div className="page-wrapper assessment-dashboard-page">
      <div className="content">
        {/* ========================================================== */}
        {/*                        HERO HEADER                         */}
        {/* ========================================================== */}

        <motion.div
          initial={{ opacity: 0, y: -10 }}
          animate={{ opacity: 1, y: 0 }}
          className="assessment-dashboard-hero rounded-4 p-4 p-md-5 mb-4 position-relative overflow-hidden bg-primary"
        >
          <div className="d-md-flex d-block align-items-center justify-content-between position-relative">
            <div>
              <ol className="breadcrumb m-0 py-0 mb-2">
                <li className="breadcrumb-item ">
                  <Link to={all_routes.dashboard}  >
                    Home
                  </Link>
                </li>
                <li className="breadcrumb-item active text-white-50">Assessment Sessions</li>
              </ol>
              <h2 className="fw-bold mb-1 text-white">
                <i className="ti ti-layout-dashboard me-2"></i>
                Assessment Dashboard
              </h2>
              <p className="text-white-50 mb-0">
                {fromDate && toDate
                  ? `Showing data from ${fromDate} to ${toDate}`
                  : "Showing all-time totals across every session"}
              </p>
            </div>

            <div className="d-flex flex-wrap gap-2 mt-3 mt-md-0">
              <button className="btn btn-light btn-sm fw-semibold" onClick={handleToday}>
                Today
              </button>
              <button className="btn btn-light btn-sm fw-semibold" onClick={handleYesterday}>
                Yesterday
              </button>
              <button className="btn btn-light btn-sm fw-semibold" onClick={handleLast7Days}>
                Last 7 Days
              </button>
              <button className="btn btn-light btn-sm fw-semibold" onClick={handleLast30Days}>
                Last 30 Days
              </button>
              <button className="btn btn-outline-light btn-sm fw-semibold" onClick={clearFilters}>
                <i className="ti ti-x me-1" />
                Clear
              </button>
            </div>
          </div>

          {isFetching && (
            <div className="d-flex align-items-center text-white-50 small mt-3 position-relative">
              <i className="ti ti-refresh me-2 rotate-refresh"></i>
              Updating dashboard...
            </div>
          )}
        </motion.div>

        <div className="container-fluid px-0">
          {/* ========================================================== */}
          {/*                       DATE FILTER CARD                     */}
          {/* ========================================================== */}

          <div className="card border-0 shadow-sm rounded-4 mb-4">
            <div className="card-body">
              <div className="row align-items-end g-3">
                <div className="col-lg-3">
                  <label className="form-label fw-semibold">From Date</label>
                  <input
                    type="date"
                    className="form-control"
                    value={fromDate}
                    max={toDate || undefined}
                    onChange={(e) => setFromDate(e.target.value)}
                  />
                </div>
                <div className="col-lg-3">
                  <label className="form-label fw-semibold">To Date</label>
                  <input
                    type="date"
                    className="form-control"
                    value={toDate}
                    min={fromDate || undefined}
                    onChange={(e) => setToDate(e.target.value)}
                  />
                </div>
                <div className="col-lg-3">
                  <button className="btn btn-primary w-100" onClick={() => refetch()} disabled={isFetching}>
                    {isFetching ? (
                      <>
                        <span className="spinner-border spinner-border-sm me-2"></span>
                        Loading...
                      </>
                    ) : (
                      <>
                        <i className="ti ti-search me-2"></i>
                        Apply Filter
                      </>
                    )}
                  </button>
                </div>
                <div className="col-lg-3">
                  <button className="btn btn-light w-100" onClick={clearFilters}>
                    <i className="ti ti-refresh me-2"></i>
                    Reset
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* ========================================================== */}
          {/*                       EMPTY STATE                          */}
          {/* ========================================================== */}

          {allValuesZero ? (
            <div className="card border-0 shadow-sm rounded-4">
              <div className="card-body text-center py-5">
                <i className="ti ti-database-off fs-1 text-secondary"></i>
                <h4 className="mt-3">No Dashboard Data</h4>
                <p className="text-muted mb-0">
                  {fromDate || toDate
                    ? "Nothing happened in this date range -- try clearing the filter to see all-time totals."
                    : "No sessions, registrations, or assessments exist yet."}
                </p>
              </div>
            </div>
          ) : (
            <>
              {/* ====================================================== */}
              {/*        RECENT ACTIVITY -- the ONLY date-filtered cards  */}
              {/* ====================================================== */}

              <div className="mb-4">
                <div className="d-flex align-items-center gap-2 mb-2">
                  <i className="ti ti-calendar-time text-warning fs-4" />
                  <h5 className="mb-0">Recent Activity</h5>
                  <span className="badge bg-warning text-dark">Responds to date filter</span>
                </div>
                <p className="text-muted small mb-3">
                  {fromDate || toDate
                    ? `These 3 cards only reflect ${fromDate || "the start"} through ${toDate || "today"}. Every other card below is an all-time total and won't change with the date filter.`
                    : "These 3 cards will change when you pick a date range above. Every other card below is always an all-time total, by design of the backend."}
                </p>
                <div className="row g-3">
                  {dateFilteredCards.map((card) => (
                    <KpiCard key={card.title} card={card} />
                  ))}
                </div>
              </div>

              {/* ====================================================== */}
              {/*                    KPI CARD GROUPS                     */}
              {/* ====================================================== */}

              {cardGroups.map((group) => (
                <div key={group.title} className="mb-4">
                  <div className="d-flex align-items-center gap-2 mb-3">
                    <i className={`ti ${group.icon} text-primary fs-4`} />
                    <h5 className="mb-0">{group.title}</h5>
                  </div>
                  <div className="row g-3">
                    {group.cards.map((card) => (
                      <KpiCard key={card.title} card={card} />
                    ))}
                  </div>
                </div>
              ))}

              {/* ====================================================== */}
              {/*                 ASSESSMENT ANALYTICS                   */}
              {/* ====================================================== */}

              <div className="card border-0 shadow-sm rounded-4">
                <div className="card-header bg-white rounded-top-4">
                  <div className="d-flex justify-content-between align-items-center flex-wrap gap-2">
                    <h5 className="mb-0">
                      <i className="ti ti-chart-pie me-2 text-primary"></i>
                      Assessment Analytics
                    </h5>
                    <span className="badge bg-primary">Live</span>
                  </div>
                </div>

                <div className="card-body">
                  {/* Session picker -- resolves the REAL assessment for
									    the chosen session, since no "list all assessments"
									    endpoint exists. */}
                  <div className="row g-3 mb-4">
                    <div className="col-md-6">
                      <label className="form-label fw-semibold">Session</label>
                      <select
                        className="form-select"
                        value={selectedSessionId ?? ""}
                        onChange={(e) => setSelectedSessionId(e.target.value ? Number(e.target.value) : null)}
                        disabled={sessionsQuery.isLoading}
                      >
                        {sessionsQuery.isLoading && <option value="">Loading sessions...</option>}
                        {!sessionsQuery.isLoading && (sessionsQuery.data?.length ?? 0) === 0 && (
                          <option value="">No sessions found</option>
                        )}
                        {sessionsQuery.data?.map((s) => (
                          <option key={s.id} value={s.id}>
                            {s.sessionName} — {s.sessionCode}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div className="col-md-6">
                      <label className="form-label fw-semibold">Search Sessions</label>
                      <input
                        type="text"
                        className="form-control"
                        placeholder="Type session name..."
                        value={sessionSearch}
                        onChange={(e) => setSessionSearch(e.target.value)}
                      />
                    </div>
                  </div>

                  {!selectedSessionId ? (
                    <div className="text-center py-5">
                      <i className="ti ti-chart-bar-off fs-1 text-secondary"></i>
                      <h5 className="mt-3">Pick a Session</h5>
                      <p className="text-muted mb-0">Select a session above to see its analytics.</p>
                    </div>
                  ) : assessmentQuery.isLoading ? (
                    <div className="d-flex justify-content-center align-items-center py-5">
                      <Spin size="large" />
                    </div>
                  ) : assessmentQuery.isError ? (
                    <div className="text-center py-5">
                      <i className="ti ti-clipboard-off fs-1 text-secondary"></i>
                      <h5 className="mt-3">No Assessment For This Session</h5>
                      <p className="text-muted mb-0">{getErrorMessage(assessmentQuery.error)}</p>
                    </div>
                  ) : analyticsQuery.isLoading ? (
                    <div className="d-flex justify-content-center align-items-center py-5">
                      <Spin size="large" />
                    </div>
                  ) : analyticsQuery.isError ? (
                    <div className="text-center py-5">
                      <i className="ti ti-alert-circle fs-1 text-danger"></i>
                      <h5 className="mt-3">Unable to Load Analytics</h5>
                      <p className="text-muted mb-0">{getErrorMessage(analyticsQuery.error)}</p>
                      <button
                        type="button"
                        className="btn btn-outline-primary mt-2"
                        onClick={() => analyticsQuery.refetch()}
                      >
                        Retry
                      </button>
                    </div>
                  ) : analyticsQuery.data ? (
                    <div className="row g-4 align-items-center">
                      <div className="col-lg-4 text-center">
                        <PassFailDonut
                          passRate={analyticsQuery.data.passRatePercent ?? 0}
                          failRate={analyticsQuery.data.failRatePercent ?? 0}
                        />
                        <p className="text-muted small mt-3 mb-0">{assessmentQuery.data?.title ?? "Assessment"}</p>
                      </div>

                      <div className="col-lg-8">
                        <div className="table-responsive">
                          <table className="table table-borderless mb-0">
                            <tbody>
                              <tr>
                                <td className="text-muted">Total Attempts</td>
                                <td className="text-end fw-bold">{analyticsQuery.data.totalAttempts ?? 0}</td>
                              </tr>
                              <tr>
                                <td className="text-muted">Passed</td>
                                <td className="text-end fw-bold text-success">{analyticsQuery.data.passed ?? 0}</td>
                              </tr>
                              <tr>
                                <td className="text-muted">Failed</td>
                                <td className="text-end fw-bold text-danger">{analyticsQuery.data.failed ?? 0}</td>
                              </tr>
                              <tr>
                                <td className="text-muted">Average Score</td>
                                <td className="text-end fw-bold">
                                  {(analyticsQuery.data.averageScore ?? 0).toFixed(2)}%
                                </td>
                              </tr>
                              <tr>
                                <td className="text-muted">Highest Score</td>
                                <td className="text-end fw-bold text-success">
                                  {(analyticsQuery.data.highestScore ?? 0).toFixed(2)}%
                                </td>
                              </tr>
                              <tr>
                                <td className="text-muted">Lowest Score</td>
                                <td className="text-end fw-bold text-danger">
                                  {(analyticsQuery.data.lowestScore ?? 0).toFixed(2)}%
                                </td>
                              </tr>
                            </tbody>
                          </table>
                        </div>
                      </div>
                    </div>
                  ) : null}
                </div>
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
};

export default AssessmentDashboard;

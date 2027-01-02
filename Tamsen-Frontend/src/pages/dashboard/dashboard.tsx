import dayjs from "dayjs";
import ScopedDashboard from "./ScopedDashboard";
import { Suspense, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import api, { setNavigateToLogin } from "../../api";
import CommonDatePicker from "../../components/common-date-picker/commonDatePicker";
import PredefinedDatePicker from "../../components/common-date-range-picker/PredefinedDatePicker";
import CommonFooter from "../../components/common-footer/commonFooter";
import CommonSelect from "../../components/common-select/commonSelect";

import { useIsFetching, useQuery, useQueryClient } from "@tanstack/react-query";
import { Popover, Spin } from "antd";
import { useAppSelector } from "../../core/redux/store";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../core/rbac/AdministrativeTenantScope";
import LowPerformersStaff from "./ProgressBars/LowPerformersStaff";
import TopPerformersStaff from "./ProgressBars/TopPerformersStaff";
import type { DashboardFastSummaryResponse, LocationsResponse } from "./ProgressBars/dashboardTypes";
import ComplianceTrendChart from "./chart/ComplianceTrendChart";
import DeviceStatusChart from "./chart/DeviceStatusChart";
import HourlyPunchTrend from "./chart/HourlyPunchTrend";
import PunchSummaryBarChart from "./chart/PunchSummaryBarChart";
import StaffRollCompliance from "./chart/StaffRollCompliance";
import StaffStatusChart from "./chart/StaffStatusChart";
import ChartOne from "./chart/chart1";
import ChartTwo from "./chart/chart2";
import ChartThree from "./chart/chart3";
import ChartFour from "./chart/chart4";
import { formatNumberIndian } from "./utils/DashboardUtils";

const Dashboard = () => {
  const user = useAppSelector((state) => state.auth.user);
  const navigate = useNavigate();
  /* ------------------ UnAuthorized handle --------------- */
  useEffect(() => {
    setNavigateToLogin(() => {
      navigate("/login", {
        replace: true,
      });
    });
  }, [navigate]);

  if (!user) return null;
  const wide = user.userType === "MASTERADMIN" || user.userType === "SUPERADMIN";
  return wide ? <TenantWideDashboard /> : <ScopedDashboard
    key={JSON.stringify([user.username, user.tenantId, user.companyId, user.branchId, user.selectedRoleId])} />;
};

const TenantWideDashboard = () => {
  /* Theme */
  const theme = useAppSelector((state: any) => {
    return state.theme.themeSettings["data-bs-theme"];
  });

  /* States */

  const [dateRange, setDateRange] = useState({
    start: dayjs().format("YYYY-MM-DD"),
    end: dayjs().format("YYYY-MM-DD"),
  });

  /* ---- UserName ------ */
  const userName = useAppSelector((State) => State.auth.user?.username);
  const displayName = userName?.includes("@") ? userName.split("@")[0] : userName;

  /* ---- ClientCode ------ */
  const {
    clientCode,
    tenantId: scopedTenantId,
    tenants: scopedTenants,
    selectTenant,
    isLoadingTenants,
  } = useAdministrativeTenantScope();

  /*---------------------------  handleDatePicker --------------------------- */
  const handleDateChange = (dates: { start: string; end: string }) => {
    setDateRange(dates);
  };

  /* ---------------- Location ---------------------------- */

  const performanceScopeKey = `${scopedTenantId ?? "all"}:${clientCode ?? ""}`;
  const [performanceSelection, setPerformanceSelection] = useState({ scope: performanceScopeKey, location: "All" });
  const selectLoction = performanceSelection.scope === performanceScopeKey ? performanceSelection.location : "All";
  const [fromDate, setFromDate] = useState<string>(dayjs().subtract(1, "month").startOf("month").format("YYYY-MM-DD"));

  const [toDate, setToDate] = useState<string>(dayjs().subtract(1, "month").endOf("month").format("YYYY-MM-DD"));

  /* "All" is a UI-only pseudo-location (prepended by the /locations API).
     The performance APIs treat an empty location as all-locations, so the
     forwarded location maps "All" to "" while the dropdown label stays "All". */
  const performanceLocation = selectLoction === "All" ? "" : selectLoction;

  /* ----------- Fetch Location --------------- */
  const { data: Authloctions = [] } = useQuery({
    queryKey: ["locations", clientCode],

    queryFn: async () => {
      const response = await api.get<LocationsResponse>("/locations");
      return response?.data?.locations || [];
    },
  });

  /* =====================================================================
	   ONE call for everything the top cards / popovers / location table /
	   staff-in-out-late cards need — default "today" view AND custom date
	   range both hit this same fast endpoint.
	   Backend: GET /api/dashboard-summary/fast?start=...&end=...&clientCode=...
	   ===================================================================== */
  const { data: fastSummary, isLoading: isFastSummaryLoading } = useQuery({
    queryKey: ["dashboard-summary-fast", dateRange.start, dateRange.end, clientCode],

    queryFn: async () => {
      const { data } = await api.get<DashboardFastSummaryResponse>("/dashboard-summary/fast", {
        params: {
          start: dateRange.start,
          end: dateRange.end,
          clientCode,
        },
      });
      return data;
    },
    retry: false,
  });

  /* ------------- Locations Overview ---------------- */
  const [currentPage, setCurrentPage] = useState(1);

  const pageSize = 5;

  const locationOverview = fastSummary?.locationOverview ?? [];

  const paginatedLocations = locationOverview.slice((currentPage - 1) * pageSize, currentPage * pageSize);

  const [searchLocation, setSearchLocation] = useState("");

  const filteredLocations = locationOverview.filter((item) =>
    item.location.toLowerCase().includes(searchLocation.toLowerCase()),
  );

  /*------- onlineDevices ------------- */
  const onlineDevices = fastSummary?.deviceOnline;

  /*------- offlineDevices ------------- */
  const offlineDevices = fastSummary?.deviceOffline;

  /*------- maintenanceDevices ------------- */
  const maintenanceDevices = fastSummary?.deviceMaintenance;

  /* ------------- punches -------------------- */
  const totalCheckIns = fastSummary?.staffIn ?? 0;
  /* ------------- totalCheckOuts -------------------- */
  const totalCheckOuts = fastSummary?.staffOut ?? 0;

  /* ------------- totalLateEntries -------------------- */
  const totalLateEntries = fastSummary?.lateStaff ?? 0;

  /* --------------------------- Staff-Summary ----------------------------- */
  const presentStaff = fastSummary?.presentStaff ?? 0;
  /* ----------- absentStaff  ------------------- */
  const absentStaff = fastSummary?.absentStaff ?? 0;

  /* ----------- onLeaveStaff  ------------------- */
  const onLeaveStaff = fastSummary?.onLeaveStaff ?? 0;

  /* ---------------- Refetch ----------------- */
  const dashboardFetching = useIsFetching({
    queryKey: ["dashboard-summary-fast", dateRange.start, dateRange.end, clientCode],
  });

  const queryClient = useQueryClient();
  const isRefreshing = dashboardFetching > 0;
  const handleRefresh = async () => {
    await queryClient.invalidateQueries({
      queryKey: ["dashboard-summary-fast", dateRange.start, dateRange.end, clientCode],
    });
  };

  return (
    <div className="page-wrapper" id="main-content">
      <div className="content">
        <MasterTenantSelector
          tenantId={scopedTenantId}
          tenants={scopedTenants}
          onChange={selectTenant}
          isLoading={isLoadingTenants}
        />
        {/* Header */}
        <div className="d-flex justify-content-between align-items-center mb-3">
          <div>
            <h4 className="text-capitalize">Welcome, {displayName}</h4>
            <p className="text-muted mb-0">
              {dateRange.start === dateRange.end
                ? `Showing data for ${dateRange.start}`
                : `Showing data from ${dateRange.start} to ${dateRange.end}`}
            </p>
          </div>
          {/* Date Picker and Refresh */}
          <div className="d-flex gap-2">
            <PredefinedDatePicker onChange={handleDateChange} />
            <button className="btn btn-outline-light border-2" onClick={handleRefresh} disabled={isRefreshing}>
              <i className={`ti ti-refresh fs-6 ${isRefreshing ? "rotate-refresh" : ""}`} />
            </button>
          </div>
        </div>
        {/* ------------------- Dashboard Summary ----------------------*/}
        {/* row start */}
        <div className="row" style={{ cursor: "pointer" }}>
          {/* col start */}
          <div className="col-xl-3 col-md-6 d-flex">
            <Popover
              zIndex={100}
              trigger="click"
              arrow={false}
              placement="bottom"
              classNames={{
                body: theme === "dark" ? "bg-body-secondary text-light" : "bg-white text-dark",
              }}
              align={{
                offset: [0, 12],
              }}
              autoAdjustOverflow={false}
              content={
                isFastSummaryLoading ? (
                  <div
                    className="d-flex text-dark justify-content-center align-items-center"
                    style={{ width: "280px", height: "150px" }}
                  >
                    <Spin size="default" />
                  </div>
                ) : (
                  <div style={{ width: "280px" }}>
                    <div className="d-flex align-items-center gap-2 border-bottom pb-3 mb-3">
                      <span
                        className="bg-primary rounded-circle"
                        style={{
                          width: 10,
                          height: 10,
                        }}
                      />

                      <h6 className="mb-0 fw-semibold">Location Summary</h6>
                    </div>

                    {paginatedLocations.length > 0 ? (
                      paginatedLocations.map((item) => (
                        <div
                          key={item.location}
                          className="d-flex justify-content-between align-items-center py-2 border-bottom"
                        >
                          <div className="d-flex align-items-center gap-2">
                            <span
                              className="bg-success rounded-circle"
                              style={{
                                width: 10,
                                height: 10,
                              }}
                            />

                            <span className="text-dark">{item.location}</span>
                          </div>

                          <span
                            className={`badge ${item.status === "Active" ? "badge-soft-success" : "badge-soft-danger"}`}
                          >
                            {item.status}
                          </span>
                        </div>
                      ))
                    ) : (
                      <div className="d-flex flex-column align-items-center justify-content-center py-4 text-muted">
                        <i
                          className="ti ti-map-off"
                          style={{
                            fontSize: "40px",
                          }}
                        />

                        <span className="mt-2">No Locations Found</span>
                      </div>
                    )}

                    {paginatedLocations.length > 0 && (
                      <div className="d-flex justify-content-between align-items-center mt-3">
                        <span
                          style={{
                            cursor: currentPage === 1 ? "not-allowed" : "pointer",
                          }}
                        >
                          <button
                            className="btn btn-sm btn-primary "
                            disabled={currentPage === 1}
                            onClick={() => setCurrentPage((prev) => prev - 1)}
                          >
                            <i className="ti ti-chevron-left" />
                          </button>
                        </span>

                        <small className="text-muted">{locationOverview.length} total</small>

                        <span
                          style={{
                            cursor:
                              currentPage === Math.ceil(locationOverview.length / pageSize) ? "not-allowed" : "pointer",
                          }}
                        >
                          <button
                            className="btn btn-sm btn-primary"
                            disabled={currentPage === Math.ceil(locationOverview.length / pageSize)}
                            onClick={() => setCurrentPage((prev) => prev + 1)}
                          >
                            <i className="ti ti-chevron-right" />
                          </button>
                        </span>
                      </div>
                    )}
                  </div>
                )
              }
            >
              <div className="card pb-2 flex-fill">
                <div className="d-flex align-items-center justify-content-between gap-1 card-body pb-0 mb-1">
                  <div className="d-flex align-items-center overflow-hidden">
                    <span className="avatar bg-primary rounded-circle flex-shrink-0">
                      <i className="ti ti-map-pin fs-20" />
                    </span>
                    <div className="ms-2 overflow-hidden">
                      <p className="mb-1 text-truncate">Locations</p>
                      <h5 className="mb-0 ">
                        {isFastSummaryLoading ? (
                          <Spin style={{ color: "#3b82f6" }} size="small" />
                        ) : (
                          (fastSummary?.totalDeployedLocations ?? 0)
                        )}
                      </h5>
                    </div>
                  </div>
                  <div className="text-end">
                    <span className="badge badge-soft-success"> Active</span>
                  </div>
                </div>
                <Suspense fallback={<div />}>
                  <ChartOne />
                </Suspense>
              </div>
            </Popover>
          </div>
          {/* col end */}
          {/* col start */}
          <div className="col-xl-3 col-md-6 d-flex">
            <Popover
              zIndex={100}
              trigger="click"
              arrow={false}
              placement="bottom"
              classNames={{
                body: theme === "dark" ? "bg-body-secondary text-light" : "bg-white text-dark",
              }}
              align={{
                offset: [0, 12],
              }}
              autoAdjustOverflow={false}
              destroyOnHidden
              content={
                isFastSummaryLoading ? (
                  <div
                    className="d-flex text-dark justify-content-center align-items-center"
                    style={{ width: "280px", height: "150px" }}
                  >
                    <Spin size="default" />
                  </div>
                ) : (
                  <div className="text-dark bg-body-secondary text-dark" style={{ width: 280 }}>
                    <div className="d-flex align-items-center gap-2 border-bottom pb-3 mb-3">
                      <span
                        className="bg-orange rounded-circle"
                        style={{
                          width: 10,
                          height: 10,
                        }}
                      />

                      <h6 className="mb-0 fw-semibold">Device Status</h6>
                    </div>

                    <div className="d-flex justify-content-between align-items-center py-2 border-bottom">
                      <div className="d-flex align-items-center gap-2">
                        <span
                          className="bg-success rounded-circle"
                          style={{
                            width: 8,
                            height: 8,
                          }}
                        />
                        <span>Online</span>
                      </div>

                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(onlineDevices ?? 0)}
                      </strong>
                    </div>

                    <div className="d-flex justify-content-between align-items-center py-2 border-bottom">
                      <div className="d-flex align-items-center gap-2">
                        <span
                          className="bg-danger rounded-circle"
                          style={{
                            width: 8,
                            height: 8,
                          }}
                        />
                        <span>Offline</span>
                      </div>

                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(offlineDevices ?? 0)}
                      </strong>
                    </div>

                    <div className="d-flex justify-content-between align-items-center py-2">
                      <div className="d-flex align-items-center gap-2">
                        <span
                          className="bg-warning rounded-circle"
                          style={{
                            width: 8,
                            height: 8,
                          }}
                        />
                        <span>Maintenance</span>
                      </div>

                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(maintenanceDevices ?? 0)}
                      </strong>
                    </div>

                    <div className="text-center ">
                      <DeviceStatusChart
                        onlineDevices={onlineDevices ?? 0}
                        offlineDevices={offlineDevices ?? 0}
                        maintenanceDevices={maintenanceDevices ?? 0}
                        theme={theme}
                      />
                    </div>
                  </div>
                )
              }
            >
              <div className="card pb-2 flex-fill">
                <div className="d-flex align-items-center justify-content-between gap-1 card-body pb-0 mb-1">
                  <div className="d-flex align-items-center overflow-hidden">
                    <span className="avatar bg-orange rounded-circle flex-shrink-0">
                      <i className="ti ti-device-desktop fs-20" />
                    </span>
                    <div className="ms-2 overflow-hidden">
                      <p className="mb-1 text-truncate">Active Devices</p>
                      <h5 className="mb-0">
                        {isFastSummaryLoading ? (
                          <Spin size="small" />
                        ) : (
                          formatNumberIndian(fastSummary?.totalActiveDevices ?? 0)
                        )}
                      </h5>
                    </div>
                  </div>
                  <div className="text-end">
                    <span className="badge badge-soft-success"> Active</span>
                  </div>
                </div>
                <Suspense fallback={<div />}>
                  <ChartTwo />
                </Suspense>
              </div>
            </Popover>
          </div>
          {/* col end */}
          {/* col start */}
          <div className="col-xl-3 col-md-6 d-flex">
            <Popover
              zIndex={100}
              trigger="click"
              arrow={false}
              placement="bottom"
              classNames={{
                body: theme === "dark" ? "bg-body-secondary text-light" : "bg-white text-dark",
              }}
              align={{
                offset: [0, 12],
              }}
              autoAdjustOverflow={false}
              destroyOnHidden
              content={
                isFastSummaryLoading ? (
                  <div
                    className="d-flex text-dark justify-content-center align-items-center"
                    style={{ width: "280px", height: "120px" }}
                  >
                    <Spin size="default" />
                  </div>
                ) : (
                  <div className="text-dark" style={{ width: 280, maxHeight: "300px" }}>
                    <div className="d-flex align-items-center gap-2 border-bottom pb-3 mb-3">
                      <span
                        className="bg-purple rounded-circle"
                        style={{
                          width: 10,
                          height: 10,
                        }}
                      />

                      <h6 className="mb-0 fw-semibold">Punch Summary</h6>
                    </div>

                    <div className="d-flex justify-content-between py-2 border-bottom">
                      <span>Check In</span>
                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(totalCheckIns)}
                      </strong>
                    </div>

                    <div className="d-flex justify-content-between py-2 border-bottom">
                      <span>Check Out</span>
                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(totalCheckOuts)}
                      </strong>
                    </div>

                    <div className="d-flex justify-content-between py-2">
                      <span>Late Entries</span>
                      <strong>
                        {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(totalLateEntries)}
                      </strong>
                    </div>

                    <div>
                      <PunchSummaryBarChart
                        totalCheckIns={totalCheckIns}
                        totalCheckOuts={totalCheckOuts}
                        totalLateEntries={totalLateEntries}
                        theme={theme}
                      />
                    </div>
                  </div>
                )
              }
            >
              <div className="card pb-2 flex-fill">
                <div className="d-flex align-items-center justify-content-between gap-1 card-body pb-0 mb-1">
                  <div className="d-flex align-items-center overflow-hidden">
                    <span className="avatar bg-purple rounded-circle flex-shrink-0">
                      <i className="ti ti-fingerprint fs-20" />
                    </span>
                    <div className="ms-2 overflow-hidden">
                      <p className="mb-1 text-truncate">Punches</p>
                      <h5 className="mb-0">
                        {isFastSummaryLoading ? (
                          <Spin size="small" />
                        ) : (
                          formatNumberIndian(fastSummary?.totalPunches ?? 0)
                        )}
                      </h5>
                    </div>
                  </div>
                  <div className="text-end">
                    <span className="badge badge-soft-success">Live</span>
                  </div>
                </div>
                <Suspense fallback={<div />}>
                  <ChartThree />
                </Suspense>
              </div>
            </Popover>
          </div>
          {/* col end */}
          {/* col start */}
          <div className="col-xl-3 col-md-6 d-flex">
            <Popover
              zIndex={100}
              trigger="click"
              arrow={false}
              placement="bottom"
              classNames={{
                body: theme === "dark" ? "bg-body-secondary text-light" : "bg-white text-dark",
              }}
              align={{
                offset: [0, 12],
              }}
              autoAdjustOverflow={false}
              destroyOnHidden
              content={
                <div className="text-dark" style={{ width: 280 }}>
                  {isFastSummaryLoading ? (
                    <div
                      className="d-flex text-dark justify-content-center align-items-center"
                      style={{ width: "280px", height: "120px" }}
                    >
                      <Spin size="default" />
                    </div>
                  ) : (
                    <div>
                      <div className="d-flex align-items-center gap-2 border-bottom pb-3 mb-3">
                        <span
                          className="bg-pink rounded-circle"
                          style={{
                            width: 10,
                            height: 10,
                          }}
                        />

                        <h6 className="mb-0 fw-semibold">Staff Summary</h6>
                      </div>

                      <div className="d-flex justify-content-between align-items-center py-2 border-bottom">
                        <div className="d-flex align-items-center gap-2">
                          <span
                            className="bg-success rounded-circle"
                            style={{
                              width: 8,
                              height: 8,
                            }}
                          />
                          <span>Present (Punched today)</span>
                        </div>

                        <strong>
                          {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(presentStaff)}
                        </strong>
                      </div>

                      <div className="d-flex justify-content-between align-items-center py-2 border-bottom">
                        <div className="d-flex align-items-center gap-2">
                          <span
                            className="bg-danger rounded-circle"
                            style={{
                              width: 8,
                              height: 8,
                            }}
                          />
                          <span>Absent (No punch)</span>
                        </div>

                        <strong>
                          {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(absentStaff)}
                        </strong>
                      </div>

                      <div className="d-flex justify-content-between align-items-center py-2">
                        <div className="d-flex align-items-center gap-2">
                          <span
                            className="bg-warning rounded-circle"
                            style={{
                              width: 8,
                              height: 8,
                            }}
                          />
                          <span>On Leave</span>
                        </div>

                        <strong>
                          {isFastSummaryLoading ? <Spin size="small" /> : formatNumberIndian(onLeaveStaff)}
                        </strong>
                      </div>
                      <div>
                        <StaffStatusChart
                          presentStaff={presentStaff}
                          absentStaff={absentStaff}
                          onLeaveStaff={onLeaveStaff}
                          theme={theme}
                        />
                      </div>
                    </div>
                  )}
                </div>
              }
            >
              <div className="card pb-2 flex-fill">
                <div className="d-flex align-items-center justify-content-between gap-1 card-body pb-0 mb-1">
                  <div className="d-flex align-items-center overflow-hidden">
                    <span className="avatar bg-pink rounded-circle flex-shrink-0">
                      <i className="ti ti-users-group fs-20" />
                    </span>
                    <div className="ms-2 overflow-hidden">
                      <p className="mb-1 text-truncate">Staffs</p>
                      <h5 className="mb-0">
                        {isFastSummaryLoading ? (
                          <Spin size="small" />
                        ) : (
                          formatNumberIndian(fastSummary?.overallActiveStaff ?? 0)
                        )}
                      </h5>
                    </div>
                  </div>
                  <div className="text-end">
                    <span className="badge badge-soft-success">Live</span>
                  </div>
                </div>
                <Suspense fallback={<div />}>
                  <ChartFour />
                </Suspense>
              </div>
            </Popover>
          </div>
          {/* col end */}
        </div>
        {/* row end */}

        {/* ================= Location Overview ================= */}
        <div className="card border-0 shadow-sm">
          <div className="card-header bg-transparent border-bottom">
            <div className="d-flex flex-wrap gap-3 justify-content-between align-items-center">
              <h5 className="mb-0 fw-semibold">Location Overview</h5>

              <div
                className="position-relative"
                style={{
                  width: "300px",
                }}
              >
                {/* Search Icon */}
                <i
                  className="ti ti-search position-absolute text-muted"
                  style={{
                    left: 12,
                    top: "50%",
                    transform: "translateY(-50%)",
                    zIndex: 1,
                  }}
                />

                <input
                  type="text"
                  className="form-control ps-5 pe-5"
                  placeholder="Search location..."
                  value={searchLocation}
                  onChange={(e) => setSearchLocation(e.target.value)}
                />

                {/* Clear Icon */}
                {searchLocation && (
                  <i
                    className="ti ti-x position-absolute text-muted"
                    style={{
                      right: 12,
                      top: "50%",
                      transform: "translateY(-50%)",
                      cursor: "pointer",
                      fontSize: "18px",
                    }}
                    onClick={() => setSearchLocation("")}
                  />
                )}
              </div>
            </div>
          </div>

          {/* ================= Table ================= */}
          <div className="table-responsive">
            <table className="table  table-hover align-middle mb-0">
              <thead className="table-light">
                <tr>
                  <th>Location</th>
                  <th>Status</th>
                  <th>Connection</th>
                  <th className="text-center">Devices</th>
                  <th className="text-center">Check In</th>
                  <th className="text-center">Check Out</th>
                  <th className="text-center">Late</th>
                  <th className="text-center">Present</th>
                  <th className="text-center">Relieved</th>
                </tr>
              </thead>

              <tbody>
                {/* ================= Data Rows ================= */}
                {isFastSummaryLoading ? (
                  <tr>
                    <td colSpan={10} className="text-center" style={{ height: "300px" }}>
                      <div className="d-flex flex-column align-items-center gap-4">
                        <Spin size="large" />

                        <span className="text-muted">Loading locations...</span>
                      </div>
                    </td>
                  </tr>
                ) : filteredLocations.length > 0 ? (
                  filteredLocations.map((item) => (
                    <tr key={item.location}>
                      {/* Location */}
                      <td>
                        <div className="d-flex align-items-center gap-2">
                          <span
                            className="bg-primary rounded-circle"
                            style={{
                              width: 8,
                              height: 8,
                            }}
                          />

                          <span className="fw-semibold">{item.location}</span>
                        </div>
                      </td>

                      {/* Status */}
                      <td>
                        <span
                          className={`badge ${item.status === "Active" ? "badge-soft-success" : "badge-soft-danger"}`}
                        >
                          {item.status}
                        </span>
                      </td>

                      {/* Connection */}
                      <td>
                        <span
                          className={`badge ${
                            item.connection === "Online" ? "badge-soft-success" : "badge-soft-danger"
                          }`}
                        >
                          {item.connection}
                        </span>
                      </td>

                      {/* Devices */}
                      <td className="text-center fw-medium">{formatNumberIndian(item.activeDevices)}</td>

                      {/* Check In */}
                      <td className="text-center">{formatNumberIndian(item.checkIns)}</td>

                      {/* Check Out */}
                      <td className="text-center">{formatNumberIndian(item.checkOuts)}</td>

                      {/* Late Entries */}
                      <td className="text-center">
                        <span className="text-warning fw-semibold">{formatNumberIndian(item.lateEntries)}</span>
                      </td>

                      {/* Present Staff */}
                      <td className="text-center">
                        <span className="text-success fw-semibold">{formatNumberIndian(item.presentStaff)}</span>
                      </td>

                      {/* Absent Staff */}
                      <td className="text-center">
                        <span className="text-danger fw-semibold">{formatNumberIndian(item.absentStaff)}</span>
                      </td>
                    </tr>
                  ))
                ) : (
                  /* ================= Empty State ================= */
                  <tr>
                    <td colSpan={10} className="text-center py-5" style={{ height: "300px" }}>
                      <i
                        className="ti ti-map-off text-muted"
                        style={{
                          fontSize: 40,
                        }}
                      />

                      <div className="mt-2 text-muted">No Locations Found</div>
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>

          {/* ================= Footer ================= */}
          <div className="card-footer bg-transparent border-top">
            <div className="d-flex justify-content-between align-items-center">
              <small className="text-muted">Showing {filteredLocations.length} locations</small>

              <small className="text-muted">
                Last updated:{" "}
                {fastSummary?.dataAsOf
                  ? dayjs(fastSummary.dataAsOf).format("DD MMM YYYY, hh:mm A")
                  : dayjs().format("DD MMM YYYY")}
              </small>
            </div>
          </div>
        </div>

        {/* Component-2 */}

        {/* -------------------- Hour Punch ----------- */}
        <div className="my-4  d-flex justify-content-around  flex-wrap flex-xl-nowrap align-items-center   rounded-2  gap-3">
          <div className="bg-body-secondary p-2 rounded border shadow-sm" style={{ flexGrow: 1, width: "100%" }}>
            <HourlyPunchTrend clientCode={clientCode} />
          </div>
          {/* -------  Compliance Trend Graph  ----------- */}
          <div className="bg-body-secondary p-2 rounded border shadow-sm" style={{ flexGrow: 1, width: "100%" }}>
            <ComplianceTrendChart clientCode={clientCode} />
          </div>
        </div>
        {/* Component-3 */}
        <div className="border pt-4 mb-2  rounded">
          {/* Select box */}
          <div className="container mb-3">
            <div className="row g-3 align-items-end">
              {/* Location */}
              <div className="col-12 col-md-4">
                <label className="form-label fw-semibold">Location</label>

                <CommonSelect
                  className="bg-body-secondary rounded"
                  key={selectLoction}
                  defaultValue={{
                    value: selectLoction,
                    label: selectLoction || "Select Location",
                  }}
                  options={[
                   
                    ...Array.from(new Set(["All", ...(Authloctions ?? []).filter((location) => location.toLowerCase() !== "all")])).map((location) => ({
                      value: location,
                      label: location,
                    })),
                  ]}
                  onChange={(value) => {
                    setPerformanceSelection({ scope: performanceScopeKey, location: value?.value ?? "All" });
                  }}
                />
              </div>

              {/* Month Picker */}
              <div className="col-12 col-md-4">
                <label className="form-label fw-semibold">Month</label>

                <CommonDatePicker
                  className={`w-100  bg-body-secondary  rounded `}
                  format="MMMM"
                  picker="month"
                  value={fromDate ? dayjs(fromDate) : null}
                  onChange={(date) => {
                    setFromDate(date?.startOf("month").format("YYYY-MM-DD") ?? "");

                    setToDate(
                      date
                        ? dayjs().isBefore(date.endOf("month"))
                          ? dayjs().format("YYYY-MM-DD")
                          : date.endOf("month").format("YYYY-MM-DD")
                        : "",
                    );
                  }}
                />
              </div>
            </div>
          </div>

          {/* -------  TOP/LOW/Compliance  ----------- */}
          <div className="container mb-3  ">
            <div className="row g-3">
              <div className="col-12 col-md-6 col-xxl-4">
                <TopPerformersStaff
                  key={performanceScopeKey}
                  location={performanceLocation}
                  fromDate={fromDate}
                  toDate={toDate}
                  clientCode={clientCode}
                />
              </div>

              <div className="col-12 col-md-6 col-xxl-4">
                <LowPerformersStaff
                  key={performanceScopeKey}
                  location={performanceLocation}
                  fromDate={fromDate}
                  toDate={toDate}
                  clientCode={clientCode}
                />
              </div>

              <div className="col-12 col-md-7 col-lg-6  col-xxl-4">
                <StaffRollCompliance
                  key={performanceScopeKey}
                  location={performanceLocation}
                  fromDate={fromDate}
                  toDate={toDate}
                  clientCode={clientCode}
                />
              </div>
            </div>
          </div>
        </div>
        {/* ------------------ Staff in , Out , late  ---------------------- */}
        <div className="row">
          {/*------------------ Staff in-----------  */}
          <div className="col-md-4">
            <div className="card border-0 shadow-sm text-center">
              <div className="card-body py-5">
                <div
                  className="mx-auto mb-3 d-flex align-items-center justify-content-center rounded"
                  style={{
                    width: 60,
                    height: 60,
                    background: "var(--primary-transparent)",
                  }}
                >
                  <i className="ti ti-login text-primary" style={{ fontSize: 30 }} />
                </div>

                <h6 className="text-muted">Staff In</h6>

                <h1 className="fw-bold mb-2">
                  {isFastSummaryLoading ? <Spin /> : formatNumberIndian(fastSummary?.staffIn ?? 0)}
                </h1>

                <small className="text-muted">
                  {dateRange.start === dateRange.end
                    ? dayjs(dateRange.start).format("DD-MM-YYYY")
                    : `${dayjs(dateRange.start).format("DD-MM-YYYY")} - ${dayjs(dateRange.end).format("DD-MM-YYYY")}`}
                </small>
              </div>
            </div>
          </div>
          {/*------------------ Staff out-----------  */}
          <div className="col-md-4">
            <div className="card border-0 shadow-sm text-center">
              <div className="card-body py-5">
                <div
                  className="mx-auto mb-3 d-flex align-items-center justify-content-center rounded"
                  style={{
                    width: 60,
                    height: 60,
                    background: "var(--success-transparent)",
                  }}
                >
                  <i className="ti ti-logout text-success" style={{ fontSize: 30 }} />
                </div>

                <h6 className="text-muted">Staff Out</h6>

                <h1 className="fw-bold mb-2">
                  {isFastSummaryLoading ? <Spin /> : formatNumberIndian(fastSummary?.staffOut ?? 0)}
                </h1>

                <small className="text-muted">
                  {dateRange.start === dateRange.end
                    ? dayjs(dateRange.start).format("DD-MM-YYYY")
                    : `${dayjs(dateRange.start).format("DD-MM-YYYY")} - ${dayjs(dateRange.end).format("DD-MM-YYYY")}`}
                </small>
              </div>
            </div>
          </div>
          {/* ------------- Staff late ----------- */}
          <div className="col-md-4">
            <div className="card border-0 shadow-sm text-center">
              <div className="card-body py-5">
                <div
                  className="mx-auto mb-3 d-flex align-items-center justify-content-center rounded"
                  style={{
                    width: 60,
                    height: 60,
                    background: "var(--warning-transparent)",
                  }}
                >
                  <i className="ti ti-clock text-warning" style={{ fontSize: 30 }} />
                </div>

                <h6 className="text-muted">Late Staff</h6>

                <div>
                  <h1 className="fw-bold mb-2">
                    {isFastSummaryLoading ? <Spin /> : formatNumberIndian(fastSummary?.lateStaff ?? 0)}
                  </h1>
                </div>

                <small className="text-muted">
                  {dateRange.start === dateRange.end
                    ? dayjs(dateRange.start).format("DD-MM-YYYY")
                    : `${dayjs(dateRange.start).format("DD-MM-YYYY")} - ${dayjs(dateRange.end).format("DD-MM-YYYY")}`}
                </small>
              </div>
            </div>
          </div>
        </div>

        {/* Start Footer */}
        <CommonFooter />
        {/* End Footer */}
      </div>
    </div>
  );
};

export default Dashboard;

export interface DashboardSummaryResponse {
  totalDeployedLocations: number;
  totalActiveDevices: number;
  totalPunches: number;
  overallActiveStaff: number;
}

export interface LocationOverviewItem {
  location: string;
  status: string;
  connection: string;
  activeDevices: number;
  checkIns: number;
  checkOuts: number;
  lateEntries: number;
  presentStaff: number;
  absentStaff: number;
  onLeave: number;
}

export interface DeviceStatusSummaryResponse {
  online: number | undefined;
  offline: number | undefined;
  maintenance: number | undefined;
}

export interface PunchSummaryResponse {
  checkIn: number;
  checkOut: number;
  lateEntries: number;
}

export interface LocationsResponse {
  locations: string[];
}

export interface StaffSummaryResponse {
  staffIn: number;
  staffOut: number;
  lateStaff: number;
  date: string;
  present: number;
  absent: number;
  onLeave: number;
}

/**
 * NEW — matches backend DashboardSummaryRangeDto.
 * Returned by GET /dashboard-summary/fast for BOTH the default "today"
 * view and a custom date range (pass start/end, or omit them for today).
 * This single shape replaces DashboardSummaryResponse, DeviceStatusSummaryResponse,
 * PunchSummaryResponse and StaffSummaryResponse for the main dashboard page —
 * those types are kept above only in case other screens still use the
 * individual legacy endpoints directly.
 */
export interface DashboardFastSummaryResponse {
  clientCode: string;
  rangeStart: string;
  rangeEnd: string;
  dataAsOf: string;
  selfHealed: boolean;

  totalDeployedLocations: number;
  totalActiveDevices: number;
  totalPunches: number;
  overallActiveStaff: number;

  staffIn: number;
  staffOut: number;
  lateStaff: number;

  presentStaff: number;
  absentStaff: number;
  onLeaveStaff: number;

  deviceOnline: number;
  deviceOffline: number;
  deviceMaintenance: number;

  locationOverview: LocationOverviewItem[];
}

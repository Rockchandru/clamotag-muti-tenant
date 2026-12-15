// src/service/adminApi.ts
// ─────────────────────────────────────────────────────────────────────────────
// Single source of truth for all API calls.
// Auth header is now injected automatically by the axios interceptor in
// apiClient.ts — individual h() calls are REMOVED to avoid duplication.
// ─────────────────────────────────────────────────────────────────────────────

import baseApi from '../components/common-api/apiClient';
import { todayIST } from '../utils/helpers/date';


const getAuthHeaders = () => {
  const token = localStorage.getItem('authToken');
  return { Authorization: `Bearer ${token}` };
};

// ─────────────────────────────────────────────────────────────────────────────
// LOCALSTORAGE AUTH HELPERS
// ─────────────────────────────────────────────────────────────────────────────
export const isMasterAdminLocal = (): boolean => {
  const userType   = localStorage.getItem('userType')   || '';
  const clientCode = localStorage.getItem('clientCode') || '';
  return userType === 'MASTERADMIN' || clientCode === 'MASTER';
};

export const isSuperAdminLocal = (): boolean => {
  if (isMasterAdminLocal()) return false;
  const userType     = localStorage.getItem('userType')     || '';
  const isSuperAdmin = localStorage.getItem('isSuperAdmin') || '';
  return userType === 'SUPERADMIN' || isSuperAdmin === 'true';
};

export const isCompanyAdminLocal  = (): boolean =>
  (localStorage.getItem('userType') || '') === 'COMPANY_ADMIN';

export const isBranchManagerLocal = (): boolean =>
  (localStorage.getItem('userType') || '') === 'BRANCH_MANAGER';

export const getTenantIdFromStorage = (): number | null => {
  if (isMasterAdminLocal()) return null;
  const tid = localStorage.getItem('tenantId');
  return tid && tid !== 'null' && tid !== '' ? Number(tid) : null;
};

export const getCompanyIdFromStorage = (): number | null => {
  const cid = localStorage.getItem('companyId');
  return cid && cid !== 'null' && cid !== '' ? Number(cid) : null;
};

export const getBranchIdFromStorage = (): number | null => {
  const bid = localStorage.getItem('branchId');
  return bid && bid !== 'null' && bid !== '' ? Number(bid) : null;
};

// Legacy aliases
export const isMasterAdmin        = isMasterAdminLocal;
export const isSuperAdmin         = isSuperAdminLocal;
export const isCompanyAdmin       = isCompanyAdminLocal;
export const isBranchManager      = isBranchManagerLocal;
export const getTenantIdFromToken  = getTenantIdFromStorage;
export const getCompanyIdFromToken = getCompanyIdFromStorage;
export const getBranchIdFromToken  = getBranchIdFromStorage;
export const getUserTypeFromToken  = (): string =>
  localStorage.getItem('userType') || 'USER';

export const getTokenPayload = (): any => {
  const token = localStorage.getItem('authToken');
  if (!token) return null;
  try { return JSON.parse(atob(token.split('.')[1])); } catch { return null; }
};

// ─────────────────────────────────────────────────────────────────────────────
// AUTH
// ─────────────────────────────────────────────────────────────────────────────
export const loginApi        = (data: any)           => baseApi.post('/auth/login', data);
export const refreshTokenApi = (data: any)           => baseApi.post('/auth/refresh-token', data);
export const logoutApi       = (refreshToken: string) =>
  baseApi.post('/auth/logout', { refreshToken });
export const logoutAllApi    = ()                    => baseApi.post('/auth/logout-all', {});
export const getClientsApi   = ()                    => baseApi.get('/auth/clients');
export const getActiveSessionsApi = ()               => baseApi.get('/auth/sessions');
export const validateTokenApi     = ()               => baseApi.get('/auth/validate');

// ─────────────────────────────────────────────────────────────────────────────
// TENANTS
// ─────────────────────────────────────────────────────────────────────────────
// REPLACE this:
//
//   export const getTenants = (page = 0, size = 50, paginate = false) =>
//     baseApi.get('/tenants', {
//       params: paginate ? { page, size, paginate } : undefined,
//     });
//
// WITH this:
 
export const getTenants = (
  page     = 0,
  size     = 20,
  paginate = false,
  keyword?: string,
  status?:  string,
) =>
  baseApi.get('/tenants', {
    params: {
      page,
      size,
      paginate,
      ...(keyword && keyword.trim() ? { keyword: keyword.trim() } : {}),
      ...(status  && status.trim()  ? { status:  status.trim()  } : {}),
    },
  });

export const getTenantById    = (id: number)                    => baseApi.get(`/tenants/${id}`);
export const createTenant     = (data: any)                     => baseApi.post('/tenants', data);
export const updateTenant     = (id: number, data: any)         => baseApi.put(`/tenants/${id}`, data);
export const deleteTenant     = (id: number)                    => baseApi.delete(`/tenants/${id}`);
export const activateTenant   = (id: number)                    => baseApi.patch(`/tenants/${id}/activate`, {});
export const deactivateTenant = (id: number)                    => baseApi.patch(`/tenants/${id}/deactivate`, {});
export const getSuperAdmins   = ()                              => baseApi.get('/tenants/super-admins');
export const getSuperAdminForTenant = (tenantId: number)        => baseApi.get(`/tenants/${tenantId}/super-admin`);

// ─────────────────────────────────────────────────────────────────────────────
// REGIONS
// ─────────────────────────────────────────────────────────────────────────────
export const getRegions = (tenantId: number) =>
  baseApi.get(`/tenants/${tenantId}/regions`);

export const getRegionById = (tenantId: number, regionId: number) =>
  baseApi.get(`/tenants/${tenantId}/regions/${regionId}`);

export const getCompaniesByRegion = (tenantId: number, regionId: number) =>
  baseApi.get(`/tenants/${tenantId}/regions/${regionId}/companies`);

export const createRegion = (tenantId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/regions`, data);

export const updateRegion = (tenantId: number, regionId: number, data: any) =>
  baseApi.put(`/tenants/${tenantId}/regions/${regionId}`, data);

export const activateRegion = (tenantId: number, regionId: number) =>
  baseApi.patch(`/tenants/${tenantId}/regions/${regionId}/activate`, {});

export const deactivateRegion = (tenantId: number, regionId: number) =>
  baseApi.patch(`/tenants/${tenantId}/regions/${regionId}/deactivate`, {});

export const deleteRegion = (tenantId: number, regionId: number) =>
  baseApi.delete(`/tenants/${tenantId}/regions/${regionId}`);

// ─────────────────────────────────────────────────────────────────────────────
// COMPANIES
// ─────────────────────────────────────────────────────────────────────────────
export const getCompanies = (tenantId: number, regionId?: number) =>
  baseApi.get(`/tenants/${tenantId}/companies`, {
    params: regionId ? { regionId } : undefined,
  });

export const getUnassignedCompanies = (tenantId: number) =>
  baseApi.get(`/tenants/${tenantId}/companies/unassigned`);

export const getCompanyById = (tenantId: number, companyId: number) =>
  baseApi.get(`/tenants/${tenantId}/companies/${companyId}`);

export const createCompany = (tenantId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/companies`, data);

export const updateCompany = (tenantId: number, companyId: number, data: any) =>
  baseApi.put(`/tenants/${tenantId}/companies/${companyId}`, data);

export const unlinkCompanyRegion = (tenantId: number, companyId: number) =>
  baseApi.patch(`/tenants/${tenantId}/companies/${companyId}/unlink-region`, {});

export const activateCompany = (tenantId: number, companyId: number) =>
  baseApi.patch(`/tenants/${tenantId}/companies/${companyId}/activate`, {});

export const deactivateCompany = (tenantId: number, companyId: number) =>
  baseApi.patch(`/tenants/${tenantId}/companies/${companyId}/deactivate`, {});

export const deleteCompany = (tenantId: number, companyId: number) =>
  baseApi.delete(`/tenants/${tenantId}/companies/${companyId}`);

// ─────────────────────────────────────────────────────────────────────────────
// BRANCHES — always company-scoped
// ─────────────────────────────────────────────────────────────────────────────
export const getBranchesByCompany = (
  tenantId: number,
  companyId: number,
  params?: { page?: number; size?: number; paginate?: boolean }
) =>
  baseApi.get(`/tenants/${tenantId}/companies/${companyId}/branches`, { params });

export const getBranchById = (tenantId: number, companyId: number, branchId: number) =>
  baseApi.get(`/tenants/${tenantId}/companies/${companyId}/branches/${branchId}`);

export const createBranchUnderCompany = (tenantId: number, companyId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/companies/${companyId}/branches`, data);

export const updateBranchUnderCompany = (
  tenantId: number,
  companyId: number,
  branchId: number,
  data: any
) =>
  baseApi.put(`/tenants/${tenantId}/companies/${companyId}/branches/${branchId}`, data);

export const deleteBranchUnderCompany = (
  tenantId: number,
  companyId: number,
  branchId: number
) =>
  baseApi.delete(`/tenants/${tenantId}/companies/${companyId}/branches/${branchId}`);

// Legacy (backward compat only — do not use for new code)
export const getBranches  = (tenantId?: number | null) =>
  baseApi.get('/tenant-branches', { params: tenantId ? { tenantId } : undefined });
export const createBranch = (data: any)                     => baseApi.post('/tenant-branches', data);
export const updateBranch = (branchId: number, data: any)   => baseApi.put(`/tenant-branches/${branchId}`, data);
export const deleteBranch = (branchId: number)              => baseApi.delete(`/tenant-branches/${branchId}`);

// ─────────────────────────────────────────────────────────────────────────────
// USERS — always company-scoped
// ─────────────────────────────────────────────────────────────────────────────
export const getUsersByCompany = (
  tenantId: number,
  companyId: number,
  branchId?: number,
  params?: { page?: number; size?: number; paginate?: boolean }
) =>
  baseApi.get(`/tenants/${tenantId}/companies/${companyId}/users`, {
    params: { ...(branchId ? { branchId } : {}), ...params },
  });

export const createUserUnderCompany = (tenantId: number, companyId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/companies/${companyId}/users`, data);

export const updateUserUnderCompany = (
  tenantId: number,
  companyId: number,
  userId: number,
  data: any
) =>
  baseApi.put(`/tenants/${tenantId}/companies/${companyId}/users/${userId}`, data);

export const deleteUserUnderCompany = (tenantId: number, companyId: number, userId: number) =>
  baseApi.delete(`/tenants/${tenantId}/companies/${companyId}/users/${userId}`);

// Tenant-level (MASTERADMIN / SUPERADMIN global overview)
export const getUsersByTenant = (
  tenantId: number,
  params?: { page?: number; size?: number; paginate?: boolean }
) =>
  baseApi.get(`/tenants/${tenantId}/users`, { params });

export const createTenantUser = (tenantId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/users`, data);

export const updateTenantUser = (tenantId: number, userId: number, data: any) =>
  baseApi.put(`/tenants/${tenantId}/users/${userId}`, data);

export const deleteTenantUser = (tenantId: number, userId: number) =>
  baseApi.delete(`/tenants/${tenantId}/users/${userId}`);

// User preferences
export const updateUserPreferences = (userId: number, data: { selectedRoleId?: number; hideScreen?: boolean }) =>
  baseApi.put(`/auth/preferences/${userId}`, data);

// ─────────────────────────────────────────────────────────────────────────────
// ROLES
// ─────────────────────────────────────────────────────────────────────────────
export const getRoles = () => baseApi.get('/auth/Allrole');

export const getRolesByTenant = (tenantId: number) =>
  baseApi.get(`/tenants/${tenantId}/roles`);

export const getAssignableRoles = (tenantId: number, companyId?: number) =>
  baseApi.get(`/tenants/${tenantId}/roles/assignable`, {
    params: companyId ? { companyId } : undefined,
  });

export const getAssignableRolesByCompany = (tenantId: number, companyId: number) =>
  baseApi.get(`/tenants/${tenantId}/companies/${companyId}/roles/assignable`);

// Create role — uses tenant-scoped endpoint per API doc section 10.1
export const createRole = (data: any) => baseApi.post('/auth/createRole', data);

export const createRoleForTenant = (tenantId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/roles`, data);

export const createCompanyRole = (tenantId: number, companyId: number, data: any) =>
  baseApi.post(`/tenants/${tenantId}/companies/${companyId}/roles`, data);

// ─────────────────────────────────────────────────────────────────────────────
// FIX: updateRole now uses tenant-scoped endpoint per API doc §10.5:
//   PUT /api/tenants/{tenantId}/roles/{roleId}
// The old /api/auth/roles/${id} route does not exist in the API documentation.
// ─────────────────────────────────────────────────────────────────────────────
export const updateRole = (tenantId: number, roleId: number, data: any) =>
  baseApi.put(`/tenants/${tenantId}/roles/${roleId}`, data);

export const updateRoleStatus = (id: number, status: string) =>
  baseApi.put(`/auth/roles/${id}/status`, { status });

// ─────────────────────────────────────────────────────────────────────────────
// FIX: softDeleteRole now uses tenant-scoped endpoint per API doc §10.6:
//   DELETE /api/tenants/{tenantId}/roles/{roleId}
// The old /api/auth/roles/${id} route does not exist in the API documentation.
// ─────────────────────────────────────────────────────────────────────────────
export const softDeleteRole = (tenantId: number, roleId: number) =>
  baseApi.delete(`/tenants/${tenantId}/roles/${roleId}`);

// FIX: restoreRole now uses tenant-scoped endpoint — same pattern as softDeleteRole
//   PATCH /api/tenants/{tenantId}/roles/{roleId}/restore
export const restoreRole = (tenantId: number, roleId: number) =>
  baseApi.patch(`/tenants/${tenantId}/roles/${roleId}/restore`, {});

// ─────────────────────────────────────────────────────────────────────────────
// ROLE PERMISSIONS
// ─────────────────────────────────────────────────────────────────────────────
export const getRolePermissions = (roleId: number) =>
  baseApi.get(`/auth/roles/${roleId}/permissions`);

export const updateRolePermissions = (roleId: number, updates: any[]) =>
  baseApi.post(`/auth/roles/${roleId}/permissions`, updates);

// ─────────────────────────────────────────────────────────────────────────────
// MODULES
// ─────────────────────────────────────────────────────────────────────────────
export const getModulesWithPermissions   = () => baseApi.get('/module/allmodulespermissions');
export const getAllModules                = () => baseApi.get('/module/allmodules');
export const addModule                   = (data: any)          => baseApi.post('/module/add-module', data);
export const updateModule                = (id: number, data: any) => baseApi.put(`/module/update-module/${id}`, data);
export const deleteModule                = (id: number)         => baseApi.delete(`/module/delete-module/${id}`);
export const updateAllModulesPermissions = (data: any)          => baseApi.put('/module/permissions', data);

// ─────────────────────────────────────────────────────────────────────────────
// SEARCH — backend-powered, auto-scoped by JWT per API doc section 13
// ─────────────────────────────────────────────────────────────────────────────
export interface SearchParams {
  keyword?:   string;
  tenantId?:  number;
  companyId?: number;
  status?:    string;
  page?:      number;
  size?:      number;
}

export const searchUsers = (params: SearchParams) =>
  baseApi.get('/search/users', { params: { ...params, size: params.size || 20 } });

export const searchCompanies = (params: SearchParams) =>
  baseApi.get('/search/companies', { params: { ...params, size: params.size || 20 } });

export const searchBranches = (params: SearchParams) =>
  baseApi.get('/search/branches', { params: { ...params, size: params.size || 20 } });

export const searchRoles = (params: SearchParams) =>
  baseApi.get('/search/roles', { params: { ...params, size: params.size || 20 } });

export const searchRegions = (params: SearchParams) =>
  baseApi.get('/search/regions', { params: { ...params, size: params.size || 20 } });

// ─────────────────────────────────────────────────────────────────────────────
// AUDIT TRAIL — read-only, section 14
// ─────────────────────────────────────────────────────────────────────────────
export interface AuditParams {
  page?: number;
  size?: number;
}

/** GET /api/audit — all logs (MASTERADMIN=global, SUPERADMIN=tenant) */
export const getAuditLogs = (params: AuditParams = {}) =>
  baseApi.get('/audit', { params: { page: 0, size: 20, ...params } });

/** GET /api/audit/entity/{entityType}/{entityId} */
export const getEntityAuditHistory = (
  entityType: string,
  entityId: number,
  params: AuditParams = {}
) =>
  baseApi.get(`/audit/entity/${entityType}/${entityId}`, {
    params: { page: 0, size: 20, ...params },
  });

/** GET /api/audit/user/{userId} */
export const getUserAuditLog = (userId: number, params: AuditParams = {}) =>
  baseApi.get(`/audit/user/${userId}`, { params: { page: 0, size: 20, ...params } });

/** GET /api/audit/range?from=...&to=... */
export const getAuditByDateRange = (from: string, to: string, params: AuditParams = {}) =>
  baseApi.get('/audit/range', { params: { from, to, page: 0, size: 20, ...params } });

// ─────────────────────────────────────────────────────────────────────────────
// ERROR MESSAGE HELPER
// Extracts the backend message from standard error response format:
// { success: false, errorCode: "COMPANY-409", message: "..." }
// Falls back to a user-friendly default per error code family.
// ─────────────────────────────────────────────────────────────────────────────
export function extractApiError(err: any, fallback = 'An unexpected error occurred'): string {
  const data = err?.response?.data;
  if (!data) return fallback;

  // Backend sends { message: "..." } for all error responses
  if (data.message) return data.message;

  // Map errorCode prefixes to readable defaults
  const code: string = data.errorCode || '';
  if (code.startsWith('AUTH-401'))     return 'Session expired. Please log in again.';
  if (code.startsWith('AUTH-403'))     return 'Access denied. You do not have permission.';
  if (code.startsWith('TENANT-404'))   return 'Tenant not found.';
  if (code.startsWith('TENANT-409'))   return 'Tenant has active dependencies — remove them first.';
  if (code.startsWith('REGION-404'))   return 'Region not found.';
  if (code.startsWith('REGION-409'))   return 'Region still has linked companies.';
  if (code.startsWith('COMPANY-404'))  return 'Company not found.';
  if (code.startsWith('COMPANY-409'))  return 'Company has existing users, branches, or roles.';
  if (code.startsWith('BRANCH-404'))   return 'Branch not found.';
  if (code.startsWith('BRANCH-409'))   return 'Branch still has users assigned.';
  if (code.startsWith('USER-404'))     return 'User not found.';
  if (code.startsWith('USER-409'))     return 'Email or username already exists.';
  if (code.startsWith('ROLE-403'))     return 'Role belongs to a different tenant or cannot be modified.';
  if (code.startsWith('ROLE-404'))     return 'Role not found.';
  if (code.startsWith('ROLE-409'))     return 'Clear role permissions before deleting.';
  if (code.startsWith('TOKEN-401'))    return 'Session expired. Please log in again.';
  if (code.startsWith('LOGIN-401'))    return 'Invalid username, password, or client code.';

  return fallback;
}


// =============================================================
//  REPORT SECTION — all functions below are used by report pages
//  Pages import from '../../../service/adminApi'
// =============================================================

// =============================================================================
//  REPORT SECTION
// =============================================================================
 
export type DownloadFormat = 'pdf' | 'csv' | 'excel';
 
export type EmployeeSuggestion = {
  id:        string;
  name:      string;
  location?: string;
};
 
// ─────────────────────────────────────────────────────────────
// LOCATION & TOWER MASTER
// ─────────────────────────────────────────────────────────────
export interface LocationsResponse { locations: string[]; }
export interface TowersResponse    { towers: string[]; selectedLocation: string; }
 
export const fetchLocations = (): Promise<LocationsResponse> =>
  baseApi.get<LocationsResponse>('/locations', { headers: getAuthHeaders() }).then((r) => r.data);
 
export const fetchTowers = (location?: string): Promise<TowersResponse> =>
  baseApi
    .get<TowersResponse>('/towers', {
      params:  location && location !== 'All' ? { location } : undefined,
      headers: getAuthHeaders(),
    })
    .then((r) => r.data);
 
// ─────────────────────────────────────────────────────────────
// EMPLOYEE SUGGESTIONS
// ─────────────────────────────────────────────────────────────
export const fetchEmployeeSuggestions = (
  q:         string,
  location?: string,
  signal?:   AbortSignal,
): Promise<EmployeeSuggestion[]> =>
  baseApi
    .get('/employees/search', {
      params:  { q: q.trim(), limit: 8, ...(location && location !== 'All' ? { location } : {}) },
      headers: getAuthHeaders(),
      signal:  signal as any,
    })
    .then((r) => {
      const list: any[] = r.data?.data ?? r.data ?? [];
      const seen        = new Set<string>();
      const result: EmployeeSuggestion[] = [];
      for (const it of list) {
        const id   = String(it.id ?? it.employeeId ?? '');
        const name = String(it.name ?? it.employeeName ?? '');
        if (!id && !name) continue;
        if (!seen.has(id)) {
          seen.add(id);
          result.push({ id, name, location: it.location });
        }
        if (result.length >= 8) break;
      }
      return result;
    });
 
// ─────────────────────────────────────────────────────────────
// ROOM REPORT
// FIX: `all` must be sent as string "true"/"false" not 1/0
//      because Spring @RequestParam boolean all uses string parsing.
//      downloadRoomReport uses GET /roomreport/download (not POST).
// ─────────────────────────────────────────────────────────────
/*
export interface RoomReportParams {
  date?:       string;
  fromDate?:   string;
  toDate?:     string;
  location:    string;
  page:        number;
  size:        number;
  name?:       string;
  employeeId?: string;
  shiftHours?: number;
  all?:        boolean;
  signal?:     AbortSignal;
}
 
export const fetchRoomReport = ({
  date, fromDate, toDate,
  location, page, size, name, employeeId,
  shiftHours = 12, all = true, signal,
}: RoomReportParams) => {
  const params: Record<string, any> = {
    // Spring reads @RequestParam boolean all — must be "true"/"false"
    all:        String(all),
    page,
    size,
    shiftHours,
  };
 
  // Only send location when it is a real location
  if (location && location !== 'All') params.location = location;
 
  // Employee filter: employeeId takes priority over name
  if (employeeId) {
    params.employeeId = employeeId;
  } else if (name) {
    params.name = name;
  }
 
  // Date params: prefer range when from ≠ to
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
 
  return baseApi
    .get('/roomreport', {
      params,
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};
 
export const downloadRoomReport = (params: {
  date?:       string;
  fromDate?:   string;
  toDate?:     string;
  location:    string;
  page:        number;
  size:        number;
  format:      DownloadFormat;
  shiftHours:  number;
  all:         boolean;
  employeeId?: string;
}) => {
  const p: Record<string, any> = {
    all:        String(params.all),
    page:       params.page,
    size:       params.size,
    format:     params.format,
    shiftHours: params.shiftHours,
  };
 
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.employeeId) p.employeeId = params.employeeId;
 
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
 
  // Backend endpoint: GET /api/roomreport/download
  return baseApi.get('/roomreport/download', {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 */


// ─────────────────────────────────────────────────────────────────────────────
// FIXES for adminApi.ts — Room Report section only
//
// Bug 1: getAuthHeaders() was overwriting the interceptor's Authorization header.
//        Since apiClient.ts already attaches the token via interceptor, we must
//        NOT pass Authorization again via getAuthHeaders() — it causes a header
//        conflict where the explicit header wins over the interceptor's fresher token.
//        FIX: Removed Authorization from manual headers. Only pass Accept header.
//
// Bug 2: downloadRoomReport was using GET. The backend endpoint is @GetMapping
//        but @InternalOnly may require extra headers. More critically, responseType:'blob'
//        with GET and dynamic params is fine — but we must NOT pass getAuthHeaders()
//        manually for the same reason as Bug 1. The interceptor handles it.
//        FIX: Removed getAuthHeaders() from download call headers.
//
// Bug 3: showAll=true but size was always PAGE_SIZE (10).
//        Backend logic: returnAll = (size != null && size == 0)
//        The 'all' query param is NOT read by the backend for the JSON endpoint.
//        FIX: When all=true, send size=0. Backend then returns everything.
//
// Bug 4: fetchRoomReport was sending both `all` and `size` params inconsistently.
//        FIX: size is now derived from the `all` flag before sending.
// ─────────────────────────────────────────────────────────────────────────────
export interface RoomReportParams {
  date?:       string;
  fromDate?:   string;
  toDate?:     string;
  location:    string;
  page:        number;
  size:        number;
  name?:       string;
  employeeId?: string;
  shiftHours?: number;
  all?:        boolean;
  signal?:     AbortSignal;
}

// ─────────────────────────────────────────────────────────────────────────────
// fetchRoomReport — FIXED
// ─────────────────────────────────────────────────────────────────────────────
export const fetchRoomReport = ({
  date, fromDate, toDate,
  location, page, size, name, employeeId,
  shiftHours = 12, all = true, signal,
}: RoomReportParams) => {
  const params: Record<string, any> = {
    page,
    // FIX Bug 3: when all=true, backend needs size=0 to trigger returnAll logic.
    // Backend: boolean returnAll = (size != null && size == 0)
    // The `all` query param is ignored by the JSON endpoint — only size=0 matters.
    size: all ? 0 : size,
    shiftHours,
  };

  // Only send location when it is a real location (not "All")
  if (location && location !== 'All') params.location = location;

  // Employee filter: employeeId takes priority over name
  if (employeeId) {
    params.employeeId = employeeId;
  } else if (name) {
    params.name = name;
  }

  // Date params: prefer range when from ≠ to
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }

  return baseApi
    .get('/roomreport', {
      params,
      // FIX Bug 1: DO NOT spread getAuthHeaders() here.
      // The interceptor in apiClient.ts already attaches Authorization: Bearer <token>
      // on every request. Passing getAuthHeaders() manually creates a second
      // Authorization header that axios merges — and the explicit one wins,
      // potentially sending a stale/wrong token that causes AUTH-401.
      // Only pass Accept to tell Spring to return JSON (not HTML fallback).
      headers: { Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};

// ─────────────────────────────────────────────────────────────────────────────
// downloadRoomReport — FIXED
// ─────────────────────────────────────────────────────────────────────────────
export const downloadRoomReport = (params: {
  date?:       string;
  fromDate?:   string;
  toDate?:     string;
  location:    string;
  page:        number;
  size:        number;
  format:      DownloadFormat;
  shiftHours:  number;
  all:         boolean;
  employeeId?: string;
}) => {
  const p: Record<string, any> = {
    // FIX Bug 3 (download): same size=0 logic for full download
    size:       params.all ? 0 : params.size,
    all:        String(params.all),
    page:       params.page,
    format:     params.format === 'excel' ? 'xlsx' : params.format, // backend expects 'xlsx' not 'excel'
    shiftHours: params.shiftHours,
  };

  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.employeeId) p.employeeId = params.employeeId;

  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }

  return baseApi.get('/roomreport/download', {
    params:       p,
    responseType: 'blob',
    // FIX Bug 1 (download): same fix — do not pass getAuthHeaders() manually.
    // The request interceptor in apiClient.ts handles Authorization automatically.
    // Explicitly passing it here causes the manual header to override the
    // interceptor's freshly-read token, sending a stale token that causes 401.
  });
};


// ─────────────────────────────────────────────────────────────
// SUMMARY REPORT
// ─────────────────────────────────────────────────────────────
export interface SummaryReportParams {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  page:      number;
  size:      number;
  name?:     string;
  signal?:   AbortSignal;
}
 
export const fetchSummaryReport = ({
  date, fromDate, toDate, location, page, size, name, signal,
}: SummaryReportParams) => {
  const params: Record<string, any> = {
    page,
    size,
    name: name || undefined,
  };
  if (location && location !== 'All') params.location = location;
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
  return baseApi
    .get('/summary', { params, headers: getAuthHeaders(), signal: signal as any })
    .then((r) => r.data);
};
 
export const downloadSummaryReport = (params: {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  format:    DownloadFormat;
  name?:     string;
}) => {
  const p: Record<string, any> = {
    format: params.format,
    name:   params.name || undefined,
  };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.post('/summary/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// ─────────────────────────────────────────────────────────────
// EMPLOYEE REPORT
// ─────────────────────────────────────────────────────────────
export interface EmployeeReportParams {
  date?:      string;
  fromDate?:  string;
  toDate?:    string;
  location:   string;
  tower:      string;
  employeeNo: string;
}
 
export const fetchEmployeeReport = (params: EmployeeReportParams) => {
  const p: Record<string, any> = {
    tower:      params.tower,
    employeeNo: params.employeeNo,
  };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi
    .get('/employee-report', { params: p, headers: { ...getAuthHeaders(), Accept: 'application/json' } })
    .then((r) => r.data);
};
 
export const downloadEmployeeReport = (params: EmployeeReportParams & { format: DownloadFormat }) => {
  const p: Record<string, any> = {
    tower:      params.tower,
    employeeNo: params.employeeNo,
    format:     params.format,
  };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.post('/employee/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// ─────────────────────────────────────────────────────────────
// NON-PUNCHING REPORT
// ─────────────────────────────────────────────────────────────
export interface NonPunchingReportParams {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  page:      number;
  size:      number;
  signal?:   AbortSignal;
}
 
export const fetchNonPunchingReport = ({
  date, fromDate, toDate, location, page, size, signal,
}: NonPunchingReportParams) => {
  const params: Record<string, any> = { page, size };
  if (location && location !== 'All') params.location = location;
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
  return baseApi
    .get('/nonpunching-summary', {
      params,
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};
 
export const downloadNonPunchingReport = (params: {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  format:    DownloadFormat;
}) => {
  const p: Record<string, any> = { format: params.format };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.post('/nonpunching/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// ─────────────────────────────────────────────────────────────
// OFFLINE DEVICE REPORT
// ─────────────────────────────────────────────────────────────
export interface OfflineReportParams {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  page:      number;
  size:      number;
  signal?:   AbortSignal;
}
 
export const fetchOfflineReport = ({
  date, fromDate, toDate, location, page, size, signal,
}: OfflineReportParams) => {
  const params: Record<string, any> = { page, size };
  // Pass "All" to backend — backend resolveLocParam converts blank/null to "All" and searches all locations.
  // When user selects a specific location, send it; otherwise omit so backend returns all.
  if (location && location !== 'All') params.location = location;
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
  return baseApi
    .get('/offline/summary', {
      params,
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};
 
// ─────────────────────────────────────────────────────────────
// STAFF FOOD REPORT
// ─────────────────────────────────────────────────────────────
export interface StaffFoodReportParams {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location?: string;
  page?:     number;
  size?:     number;
  signal?:   AbortSignal;
}
 
export const fetchStaffFoodReport = ({
  date, fromDate, toDate, location, page = 1, size = 20, signal,
}: StaffFoodReportParams) => {
  const params: Record<string, any> = { page, size };
  if (location && location !== 'All') params.location = location;
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
  return baseApi
    .get('/stafffood', {
      params,
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};
 
export const downloadStaffFoodReport = (params: {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location?: string;
  format:    DownloadFormat;
}) => {
  const p: Record<string, any> = { format: params.format };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.get('/stafffood/download', {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// ─────────────────────────────────────────────────────────────
// TIMING REPORT
// FIX: location "All" is passed to backend as-is (omitted from params).
//      Backend resolveLocParam("All") handles it correctly.
// ─────────────────────────────────────────────────────────────
export interface TimingReportParams {
  date?:            string;
  fromDate?:        string;
  toDate?:          string;
  location:         string;
  tower?:           string;
  employeeNo:       string;
  intervalMinutes?: number;
}
 
export const fetchTimingReport = (params: TimingReportParams) => {
  const p: Record<string, any> = {
    employeeNo:      params.employeeNo,
    intervalMinutes: params.intervalMinutes ?? 15,
  };
  // Only send location if a real location is selected
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.tower    && params.tower    !== 'All') p.tower    = params.tower;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi
    .get('/timing-report', { params: p, headers: { ...getAuthHeaders(), Accept: 'application/json' } })
    .then((r) => r.data);
};
 
export const downloadTimingReport = (params: TimingReportParams & { format: DownloadFormat }) => {
  const p: Record<string, any> = {
    employeeNo:      params.employeeNo,
    intervalMinutes: params.intervalMinutes ?? 15,
    format:          params.format,
  };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.tower    && params.tower    !== 'All') p.tower    = params.tower;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.post('/timing/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// ─────────────────────────────────────────────────────────────
// TOWER REPORT
// ─────────────────────────────────────────────────────────────
export interface TowerReportParams {
  date?:     string;
  fromDate?: string;
  toDate?:   string;
  location:  string;
  tower?:    string;
}
 
export const fetchTowerReport = (params: TowerReportParams) => {
  const p: Record<string, any> = {};
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.tower    && params.tower    !== 'All') p.tower    = params.tower;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi
    .get('/tower-report', { params: p, headers: { ...getAuthHeaders(), Accept: 'application/json' } })
    .then((r) => r.data);
};
 
export const downloadTowerReport = (params: TowerReportParams & { format: DownloadFormat }) => {
  const p: Record<string, any> = { format: params.format };
  if (params.location && params.location !== 'All') p.location = params.location;
  if (params.tower    && params.tower    !== 'All') p.tower    = params.tower;
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
  return baseApi.post('/tower/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};

  // Noted : this is the new report  designationreport here below add the api call for the designation report 

  
export interface DesignationRoomRow {
  sNo:            number;
  designation:    string;
  employeeId:     string;
  employeeName:   string;
  roomNumber:     string;
  tower:          string;
  location:       string;
  punchCount:     number;
  firstPunch:     string;
  lastPunch:      string;
  intervalMinutes:number;
  expectedPunch:  number;
  missingPunch:   number;
  visitStatus:    string; // "Met" | "Short by N visit(s)" | "Not Visited"
}
 
export interface DesignationRoomMeta {
  total:       number;
  page:        number;
  per_page:    number;
  total_pages: number;
}
 
export interface DesignationRoomResponse {
  data:        DesignationRoomRow[];
  meta:        DesignationRoomMeta;
  location:    string;
  designation: string;
  fromDate:    string;
  toDate:      string;
}
 
export interface DesignationEmployeeSuggestion {
  employeeId:  string;
  employeeName:string;
  designation: string;
  location:    string;
}
 
export interface DesignationReportParams {
  date?:        string;
  fromDate?:    string;
  toDate?:      string;
  location?:    string;
  designation?: string; // comma-separated, e.g. "Duty Medical Officer,Chief Medical Officer"
  employeeId?:  string;
  page:         number;
  size:         number;
  signal?:      AbortSignal;
}
 
// API 1 — GET /api/designation-summary/designations
// Returns all distinct designations for the client (dropdown list)
export const fetchDesignationList = (): Promise<string[]> =>
  baseApi
    .get('/designation-summary/designations', {
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
    })
    .then((r) => {
      const data = r.data?.data ?? r.data ?? [];
      return Array.isArray(data) ? data : [];
    });
 
// API 2 — GET /api/designation-summary
// Paginated designation room report (server-side pagination)
export const fetchDesignationReport = ({
  date, fromDate, toDate,
  location, designation, employeeId,
  page, size, signal,
}: DesignationReportParams): Promise<DesignationRoomResponse> => {
  const params: Record<string, any> = { page, size };
 
  if (location    && location    !== 'All') params.location    = location;
  if (designation && designation !== 'All') params.designation = designation;
  if (employeeId) params.employeeId = employeeId;
 
  if (fromDate && toDate && fromDate !== toDate) {
    params.fromDate = fromDate;
    params.toDate   = toDate;
  } else {
    params.date = date || todayIST();
  }
 
  return baseApi
    .get('/designation-summary', {
      params,
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => r.data);
};
 
// API 3 — POST /api/designation-summary/download
// Full PDF download — same filters as the list, no page/size
export const downloadDesignationReport = (params: {
  date?:        string;
  fromDate?:    string;
  toDate?:      string;
  location?:    string;
  designation?: string;
  employeeId?:  string;
}) => {
  const p: Record<string, any> = {};
 
  if (params.location    && params.location    !== 'All') p.location    = params.location;
  if (params.designation && params.designation !== 'All') p.designation = params.designation;
  if (params.employeeId) p.employeeId = params.employeeId;
 
  if (params.fromDate && params.toDate && params.fromDate !== params.toDate) {
    p.fromDate = params.fromDate;
    p.toDate   = params.toDate;
  } else {
    p.date = params.date || todayIST();
  }
 
  return baseApi.post('/designation-summary/download', null, {
    params:       p,
    responseType: 'blob',
    headers:      getAuthHeaders(),
  });
};
 
// API 4 — GET /api/designation-summary/employees/search
// Starts-with-letter employee search, scoped to selected designation(s)
export const fetchDesignationEmployeeSearch = (
  q:            string,
  location?:    string,
  designation?: string,
  signal?:      AbortSignal,
): Promise<DesignationEmployeeSuggestion[]> =>
  baseApi
    .get('/designation-summary/employees/search', {
      params: {
        q:     q.trim(),
        limit: 10,
        ...(location    && location    !== 'All' ? { location }    : {}),
        ...(designation && designation !== 'All' ? { designation } : {}),
      },
      headers: { ...getAuthHeaders(), Accept: 'application/json' },
      signal:  signal as any,
    })
    .then((r) => {
      const list: any[] = r.data?.data ?? r.data ?? [];
      return list.map((it: any) => ({
        employeeId:   String(it.employeeId   ?? it.id   ?? ''),
        employeeName: String(it.employeeName ?? it.name ?? ''),
        designation:  String(it.designation  ?? ''),
        location:     String(it.location     ?? ''),
      }));
    });

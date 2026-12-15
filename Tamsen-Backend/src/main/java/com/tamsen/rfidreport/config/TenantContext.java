package com.tamsen.rfidreport.config;

/**
 * TenantContext — FINAL complete version.
 *
 * Fixes applied:
 *  - Added branchId (item 1 + 2: branch-level isolation)
 *  - Added isBranchManager flag
 *  - All 5 scopes fully represented
 *
 * userType matrix:
 *  MASTERADMIN    → tenantId=null, companyId=null, branchId=null  , regionid=Null
 *  SUPERADMIN     → tenantId=X,    companyId=null, branchId=null  , regionid=Null
 *  COMPANY_ADMIN  → tenantId=X,    companyId=Y,    branchId=null  , regionid=x
 *  BRANCH_MANAGER → tenantId=X,    companyId=Y,    branchId=Z     ,regionid=x
 *  USER/STAFF     → tenantId=X,    companyId=Y,    branchId=Z (if branch-scoped)
 */
public class TenantContext {

    private static final ThreadLocal<Long>    tenantId         = new ThreadLocal<>();
    private static final ThreadLocal<Long>    companyId        = new ThreadLocal<>();
    private static final ThreadLocal<Long>    branchId         = new ThreadLocal<>();  // FIX #1 #2
    private static final ThreadLocal<Boolean> masterAdmin      = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> tenantSuperAdmin = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> companyAdmin     = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> branchManager    = new ThreadLocal<>();  // FIX #1
    private static final ThreadLocal<String>  clientCode       = new ThreadLocal<>();
    private static final ThreadLocal<String>  userType         = new ThreadLocal<>();
    private static final ThreadLocal<Long> userId           = new ThreadLocal<>();
    // Add one field after companyId
    private static final ThreadLocal<Long> regionId = new ThreadLocal<>();
    // RBAC-008: granular permissions embedded in the JWT (e.g. view_administration)
    private static final ThreadLocal<java.util.Set<String>> permissions = new ThreadLocal<>();
    private static final ThreadLocal<TenantScope> tenantScope = new ThreadLocal<>();
    // ── Tenant ────────────────────────────────────────────────────────
    public static void setTenantId(Long v)              { tenantId.set(v); }
    public static Long getTenantId()                    { return tenantId.get(); }

    // ── Company ───────────────────────────────────────────────────────
    public static void setCompanyId(Long v)             { companyId.set(v); }
    public static Long getCompanyId()                   { return companyId.get(); }

    // ── Branch (FIX #1 + #2) ─────────────────────────────────────────
    public static void setBranchId(Long v)              { branchId.set(v); }
    public static Long getBranchId()                    { return branchId.get(); }

    // ── Role flags ────────────────────────────────────────────────────
    public static void setMasterAdmin(boolean v)        { masterAdmin.set(v); }
    public static boolean isMasterAdmin()               { return Boolean.TRUE.equals(masterAdmin.get()); }

    public static void setTenantSuperAdmin(boolean v)   { tenantSuperAdmin.set(v); }
    public static boolean isTenantSuperAdmin()          { return Boolean.TRUE.equals(tenantSuperAdmin.get()); }

    public static void setCompanyAdmin(boolean v)       { companyAdmin.set(v); }
    public static boolean isCompanyAdmin()              { return Boolean.TRUE.equals(companyAdmin.get()); }

    public static void setBranchManager(boolean v)      { branchManager.set(v); }  // FIX #1
    public static boolean isBranchManager()             { return Boolean.TRUE.equals(branchManager.get()); }

    /** true for MASTERADMIN or SUPERADMIN */
    public static boolean isSuperAdmin()                { return isMasterAdmin() || isTenantSuperAdmin(); }

    // ── Other fields ──────────────────────────────────────────────────
    public static void setClientCode(String v)          { clientCode.set(v); }
    public static String getClientCode()                { return clientCode.get(); }

    public static void setTenantScope(TenantScope v)    { tenantScope.set(v); }
    public static TenantScope getTenantScope()          { return tenantScope.get(); }
    public static boolean isGlobalScope()               {
        TenantScope scope = tenantScope.get();
        return scope != null && scope.isGlobal();
    }

    public static void setUserType(String v)            { userType.set(v); }
    public static String getUserType()                  { return userType.get(); }

    public static void setUserId(Long v)                { userId.set(v); }
    public static Long getUserId()                      { return userId.get(); }

    public static void setRegionId(Long v) { regionId.set(v); }
    public static Long getRegionId()       { return regionId.get(); }

    // ── RBAC-008: granular permissions ────────────────────────────────
    public static void setPermissions(java.util.Set<String> v) { permissions.set(v); }
    public static java.util.Set<String> getPermissions()       { return permissions.get(); }

    /** Returns true if the caller holds the given permission name in their JWT. */
    public static boolean hasPermission(String permissionName) {
        java.util.Set<String> perms = permissions.get();
        if (perms == null || perms.isEmpty()) return false;
        return perms.contains(permissionName);
    }
    // ── End RBAC-008 ────────────────────────────────────────────────

    // ── Clear — MUST be called in JwtAuthFilter finally block ─────────
    public static void clear() {
        tenantId.remove();
        companyId.remove();
        branchId.remove();
        masterAdmin.remove();
        tenantSuperAdmin.remove();
        companyAdmin.remove();
        branchManager.remove();
        clientCode.remove();
        userType.remove();
        userId.remove();
        // Add to clear()
        regionId.remove();
        permissions.remove();
        tenantScope.remove();
    }
}




/*

package com.tamsen.rfidreport.config;

*/
/**
 * Thread-local tenant context.  Set by JwtAuthFilter, cleared in finally.
 *
 * userType matrix:
 *  MASTERADMIN  → tenantId=null, isMasterAdmin=true
 *  SUPERADMIN   → tenantId=X,    isTenantSuperAdmin=true
 *  USER         → tenantId=X,    both false
 *//*

public class TenantContext {

    private static final ThreadLocal<Long>    tenantId           = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> masterAdmin        = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> tenantSuperAdmin   = new ThreadLocal<>();
    private static final ThreadLocal<String>  clientCode         = new ThreadLocal<>();
    private static final ThreadLocal<String>  userType           = new ThreadLocal<>();
    private static final ThreadLocal<Long>    userId             = new ThreadLocal<>();

    public static void setTenantId(Long v)            {
        tenantId.set(v); }
    public static Long getTenantId()                  {
        return tenantId.get(); }

    public static void setMasterAdmin(boolean v)      {
        masterAdmin.set(v); }
    public static boolean isMasterAdmin()             {
        return Boolean.TRUE.equals(masterAdmin.get()); }

    public static void setTenantSuperAdmin(boolean v) {
        tenantSuperAdmin.set(v); }
    public static boolean isTenantSuperAdmin()        {
        return Boolean.TRUE.equals(tenantSuperAdmin.get()); }

    */
/** Backward compat — true for both MASTERADMIN and SUPERADMIN *//*

    public static boolean isSuperAdmin()              {
        return isMasterAdmin() || isTenantSuperAdmin(); }

    public static void setClientCode(String v)        {
        clientCode.set(v); }
    public static String getClientCode()              {
        return clientCode.get(); }

    public static void setUserType(String v)          {
        userType.set(v); }
    public static String getUserType()                {
        return userType.get(); }

    public static void setUserId(Long v)              {
        userId.set(v); }
    public static Long getUserId()                    {
        return userId.get(); }

    public static String getRole() {
        return userType.get();
    }

    public static void clear() {
        tenantId.remove();
        masterAdmin.remove();
        tenantSuperAdmin.remove();
        clientCode.remove();
        userType.remove();
        userId.remove();
    }
}
*/






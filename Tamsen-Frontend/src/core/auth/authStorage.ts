import type { LoginResponse } from "../../pages/authentication/Login/loginTypes";

const AUTH_KEYS = [
	"AuthState",
	"authToken",
	"refreshToken",
	"clientCode",
	"userType",
	"isSuperAdmin",
	"tenantId",
	"companyId",
	"regionId",
	"branchId",
	"selectedRoleId",
	"masterTenantId",
	"masterClientCode",
] as const;

export const MASTER_SCOPE_CHANGED_EVENT = "masteradmin-scope-changed";

const setOptionalValue = (key: string, value: unknown) => {
	if (value === null || value === undefined || value === "") {
		localStorage.removeItem(key);
		return;
	}

	localStorage.setItem(key, String(value));
};

export const persistAuth = (auth: LoginResponse) => {
	// A new login must never inherit a previous MASTERADMIN operating scope.
	localStorage.removeItem("masterTenantId");
	localStorage.removeItem("masterClientCode");
	localStorage.setItem("AuthState", JSON.stringify(auth));
	localStorage.setItem("authToken", auth.accessToken);
	setOptionalValue("refreshToken", auth.refreshToken);
	setOptionalValue("clientCode", auth.clientCode);
	setOptionalValue("userType", auth.userType);
	setOptionalValue("isSuperAdmin", auth.isSuperAdmin);
	setOptionalValue("tenantId", auth.tenantId);
	setOptionalValue("companyId", auth.companyId);
	setOptionalValue("regionId", auth.regionId);
	setOptionalValue("branchId", auth.branchId);
	setOptionalValue("selectedRoleId", auth.selectedRoleId);

};

export const setMasterAdminScope = (tenantId: number, clientCode: string) => {
	localStorage.setItem("masterTenantId", String(tenantId));
	localStorage.setItem("masterClientCode", clientCode);
	// Legacy report pages read this key directly. MASTERADMIN identity remains
	// authoritative in userType/AuthState; this value is only the operating scope.
	localStorage.setItem("clientCode", clientCode);
	window.dispatchEvent(new CustomEvent(MASTER_SCOPE_CHANGED_EVENT));
};

export const clearMasterAdminScope = () => {
	localStorage.removeItem("masterTenantId");
	localStorage.removeItem("masterClientCode");
	// Keep the login response's MASTER identity marker out of API filtering.
	if (localStorage.getItem("userType") === "MASTERADMIN") {
		localStorage.setItem("clientCode", "MASTER");
	}
	window.dispatchEvent(new CustomEvent(MASTER_SCOPE_CHANGED_EVENT));
};

export const getEffectiveClientCode = (): string | null => {
	const userType = localStorage.getItem("userType");
	if (userType === "MASTERADMIN") {
		return localStorage.getItem("masterClientCode");
	}
	return localStorage.getItem("clientCode");
};

export const clearAuthStorage = () => {
	AUTH_KEYS.forEach((key) => localStorage.removeItem(key));
};

export const getStoredAuth = (): LoginResponse | null => {
	const value = localStorage.getItem("AuthState");
	if (!value) return null;

	try {
		return JSON.parse(value) as LoginResponse;
	} catch {
		clearAuthStorage();
		return null;
	}
};

export const hasValidAccessToken = (): boolean => {
	const token = localStorage.getItem("authToken");
	if (!token) return false;

	try {
		const payloadSegment = token.split(".")[1];
		if (!payloadSegment) return false;

		const base64 = payloadSegment.replace(/-/g, "+").replace(/_/g, "/");
		const paddedBase64 = base64.padEnd(Math.ceil(base64.length / 4) * 4, "=");
		const payload = JSON.parse(atob(paddedBase64)) as { exp?: number };
		return typeof payload.exp === "number" && payload.exp * 1000 > Date.now();
	} catch {
		return false;
	}
};

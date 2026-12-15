import type { ModuleAccessData } from "../../../core/rbac/modules";

export interface ApiResponse<T> {
	success: boolean;
	message: string;
	data: T;
}

export interface LoginResponse {
	accessToken: string;
	refreshToken?: string | null;
	tokenType: string;
	message: string;

	clientCode?: string | null;
	selectedRoleId?: number | null;

	roles: Role[];
	permissions: string[];

	hideScreen: boolean;
	isSuperAdmin: boolean;

	userType: string;
	username: string;

	tenantId?: number | null;

	hospitalName: string;

	companyId?: number | null;
	companyName?: string | null;

	regionId?: number | null;
	regionName?: string | null;

	branchId?: number | null;

	modules: ModuleAccessData[];
}

export interface Role {
	id: number;
	roleName: string;
}


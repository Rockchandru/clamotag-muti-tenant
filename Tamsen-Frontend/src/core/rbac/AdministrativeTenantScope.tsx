import { useQuery } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import api from "../../api";
import { clearMasterAdminScope, MASTER_SCOPE_CHANGED_EVENT, setMasterAdminScope } from "../auth/authStorage";
import { useAppSelector } from "../redux/store";

interface TenantOption {
	id: number;
	tenantId?: number;
	hospitalName: string;
	tenantCode?: string;
	clientCode?: string;
	status?: string;
}

const MASTER_TENANT_KEY = "masterTenantId";

export const useAdministrativeTenantScope = () => {
	const authUser = useAppSelector((state) => state.auth.user);
	const isMasterAdmin = authUser?.userType === "MASTERADMIN";
	const [masterTenantId, setMasterTenantId] = useState<number | null>(() => {
		const stored = localStorage.getItem(MASTER_TENANT_KEY);
		return stored && Number.isFinite(Number(stored)) ? Number(stored) : null;
	});

	useEffect(() => {
		const syncScope = () => {
			const stored = localStorage.getItem(MASTER_TENANT_KEY);
			setMasterTenantId(stored && Number.isFinite(Number(stored)) ? Number(stored) : null);
		};
		window.addEventListener(MASTER_SCOPE_CHANGED_EVENT, syncScope);
		return () => window.removeEventListener(MASTER_SCOPE_CHANGED_EVENT, syncScope);
	}, []);

	const tenantsQuery = useQuery({
		queryKey: ["masteradmin-tenant-scope"],
		queryFn: async () => {
			const response = await api.get("/tenants", { params: { paginate: false } });
			return (response.data?.data ?? []) as TenantOption[];
		},
		enabled: isMasterAdmin,
		staleTime: 60_000,
	});

	const tenants = useMemo(() => tenantsQuery.data ?? [], [tenantsQuery.data]);

	const selectTenant = (tenantId: number | null) => {
		if (!isMasterAdmin) return;
		if (tenantId === null) {
			clearMasterAdminScope();
			setMasterTenantId(null);
			return;
		}
		const tenant = tenants.find((item) => (item.tenantId ?? item.id) === tenantId);
		if (!tenant?.clientCode) return;
		setMasterAdminScope(tenantId, tenant.clientCode);
		setMasterTenantId(tenantId);
	};

	return {
		isMasterAdmin,
		tenantId: isMasterAdmin ? masterTenantId : (authUser?.tenantId ?? null),
		clientCode: isMasterAdmin
			? (tenants.find((tenant) => (tenant.tenantId ?? tenant.id) === masterTenantId)?.clientCode ?? null)
			: (authUser?.clientCode ?? null),
		tenants,
		selectTenant,
		isLoadingTenants: tenantsQuery.isLoading,
	};
};

interface MasterTenantSelectorProps {
	tenantId: number | null;
	tenants: TenantOption[];
	onChange: (tenantId: number | null) => void;
	isLoading?: boolean;
	tenantRequired?: boolean;
}

export const MasterTenantSelector = ({
	tenantId,
	tenants,
	onChange,
	isLoading = false,
	tenantRequired = false,
}: MasterTenantSelectorProps) => {
	const isMasterAdmin = useAppSelector((state) => state.auth.user?.userType === "MASTERADMIN");
	if (!isMasterAdmin) return null;

	return (
		<div className="card border-primary-subtle mb-4">
			<div className="card-body py-3 d-flex align-items-center gap-3 flex-wrap">
				<div>
					<div className="fw-semibold">{tenantRequired ? "Report tenant" : "MASTERADMIN tenant scope"}</div>
					<small className="text-muted">{tenantRequired ? "Uses your selected dashboard tenant. Switch here when needed." : "Choose the tenant whose resources you want to manage."}</small>
				</div>
				<select
					className="form-select ms-lg-auto"
					style={{ maxWidth: 360 }}
					value={tenantId ?? ""}
					disabled={isLoading || tenants.length === 0}
					onChange={(event) => onChange(event.target.value === "" ? null : Number(event.target.value))}
					aria-label="Select tenant scope"
				>
					<option value="">{tenantRequired ? "Select tenant" : "All Tenants"}</option>
					{isLoading && <option disabled>Loading tenants...</option>}
					{tenants.map((tenant) => {
						const id = tenant.tenantId ?? tenant.id;
						return (
							<option key={id} value={id}>
								{tenant.hospitalName} {tenant.tenantCode ? `(${tenant.tenantCode})` : ""}
							</option>
						);
					})}
				</select>
			</div>
		</div>
	);
};

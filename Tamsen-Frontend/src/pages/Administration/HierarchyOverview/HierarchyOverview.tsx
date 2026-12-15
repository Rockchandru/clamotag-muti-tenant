import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import api from "../../../api";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

/* ---------------------------------- Types --------------------------------- */
interface HierarchyStats {
	tenants: number;
	activeTenants: number;
	inactiveTenants: number;
	regions: number;
	activeRegions: number;
	companies: number;
	activeCompanies: number;
	branches: number;
	activeBranches: number;
	users: number;
	activeUsers: number;
	roles: number;
	activeRoles: number;
	modules: number;
}

/* -------------------------------- Skeleton -------------------------------- */
const StatCardSkeleton = () => (
	<div className="card border shadow-sm h-100">
		<div className="card-body text-center placeholder-glow">
			<div className="placeholder rounded-circle mx-auto mb-2" style={{ width: 48, height: 48 }} />
			<div className="placeholder col-4 mb-1 d-block mx-auto" style={{ height: 28 }} />
			<div className="placeholder col-6 d-block mx-auto" style={{ height: 14 }} />
		</div>
	</div>
);

const SummaryCardSkeleton = () => (
	<div className="col-lg-4 mb-3">
		<div className="card border placeholder-glow p-3" style={{ height: 60 }}>
			<div className="placeholder col-8" style={{ height: 18 }} />
		</div>
	</div>
);

/* ----------------------------- Stat Card ---------------------------------- */
interface StatCardProps {
	icon: string;
	iconColor: string;
	count: number;
	label: string;
	active?: number;
	inactive?: number;
}

const StatCard = ({ icon, iconColor, count, label, active, inactive }: StatCardProps) => (
	<div className="card border shadow-sm h-100">
		<div className="card-body text-center">
			<i className={`${icon} fs-1 ${iconColor}`}></i>
			<h3 className="mt-2 mb-1 fw-bold">{count}</h3>
			<p className="mb-0 text-muted small fw-semibold text-uppercase">{label}</p>
			{(active !== undefined || inactive !== undefined) && (
				<div className="d-flex justify-content-center gap-2 mt-2 flex-wrap">
					{active !== undefined && (
						<span className="badge badge-soft-success" style={{ fontSize: "11px" }}>
							✓ {active} Active
						</span>
					)}
					{inactive !== undefined && (
						<span className="badge badge-soft-danger" style={{ fontSize: "11px" }}>
							✗ {inactive} Inactive
						</span>
					)}
				</div>
			)}
		</div>
	</div>
);

/* =============================== Component ================================ */
const HierarchyOverview = () => {
	const { tenantId, tenants: tenantOptions, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

	/* ------------------------------ Fetch Tenants ----------------------------- */
	const { data: tenantsData, isLoading: tenantsLoading } = useQuery({
		queryKey: ["hierarchy-tenants"],
		queryFn: async () => {
			const res = await api.get("/tenants");
			return res.data;
		},
		enabled: isMasterAdmin,
	});

	/* ------------------------------ Fetch Regions ----------------------------- */
	const { data: regionsData, isLoading: regionsLoading } = useQuery({
		queryKey: ["hierarchy-regions", tenantId, isMasterAdmin, tenantOptions.map((t) => t.tenantId ?? t.id).join(",")],
		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenantOptions.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/regions`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) };
			}
			const res = await api.get(`/tenants/${tenantId}/regions`);
			return res.data;
		},
		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	/* ----------------------------- Fetch Companies ---------------------------- */
	const { data: companiesData, isLoading: companiesLoading } = useQuery({
		queryKey: ["hierarchy-companies", tenantId, isMasterAdmin, tenantOptions.map((t) => t.tenantId ?? t.id).join(",")],
		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenantOptions.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/companies`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) };
			}
			const res = await api.get(`/tenants/${tenantId}/companies`);
			return res.data;
		},
		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	/* ------------------------------ Fetch Roles ------------------------------ */
	const { data: rolesData, isLoading: rolesLoading } = useQuery({
		queryKey: ["hierarchy-roles", tenantId, isMasterAdmin, tenantOptions.map((t) => t.tenantId ?? t.id).join(",")],
		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenantOptions.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/roles`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) };
			}
			const res = await api.get(`/tenants/${tenantId}/roles`);
			return res.data;
		},
		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	/* ----------------------------- Fetch Modules ----------------------------- */
	const { data: modulesData, isLoading: modulesLoading } = useQuery({
		queryKey: ["hierarchy-modules"],
		queryFn: async () => {
			const res = await api.get("/module/allmodules");
			return res.data;
		},
		enabled: isMasterAdmin || !!tenantId,
	});

	/* ----------------------- Fetch Users (by tenant) ------------------------- */
	const { data: usersData, isLoading: usersLoading } = useQuery({
		queryKey: ["hierarchy-users", tenantId, isMasterAdmin, tenantOptions.map((t) => t.tenantId ?? t.id).join(",")],
		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenantOptions.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/users`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) };
			}
			const res = await api.get(`/tenants/${tenantId}/users`);
			return res.data;
		},
		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	/* ---------------------- Fetch Branches (all companies) ------------------- */
	const companies: any[] = companiesData?.data ?? [];

	const { data: branchesResults, isLoading: branchesLoading } = useQuery({
		queryKey: ["hierarchy-branches", tenantId, companies.map((c) => `${c.tenantId ?? tenantId}:${c.id}`).join(",")],
		queryFn: async () => {
			const results = await Promise.all(
				companies.map((company) =>
					api.get(`/tenants/${company.tenantId ?? tenantId}/companies/${company.id}/branches`).then((r) => r.data?.data ?? [])
				)
			);
			return results.flat();
		},
		enabled: companies.length > 0,
	});

	/* ----------------------------- Derived Stats ----------------------------- */
	const tenants: any[] = tenantsData?.data ?? [];
	const regions: any[] = regionsData?.data ?? [];
	const roles: any[] = rolesData?.data ?? [];
	const modules: any[] = modulesData?.data ?? [];
	const users: any[] = usersData?.data ?? [];
	const branches: any[] = branchesResults ?? [];

	const stats: HierarchyStats = {
		tenants: tenants.length,
		activeTenants: tenants.filter((t) => t.status === "ACTIVE").length,
		inactiveTenants: tenants.filter((t) => t.status === "INACTIVE").length,

		regions: regions.length,
		activeRegions: regions.filter((r) => r.status === "ACTIVE").length,

		companies: companies.length,
		activeCompanies: companies.filter((c) => c.status === "ACTIVE").length,

		branches: branches.length,
		activeBranches: branches.filter((b) => b.status === "ACTIVE").length,

		users: users.length,
		activeUsers: users.filter((u) => u.status === "ACTIVE").length,

		roles: roles.length,
		activeRoles: roles.filter((r) => r.status === "Active").length,

		modules: modules.length,
	};

	const isAnyLoading =
		tenantsLoading || regionsLoading || companiesLoading || rolesLoading || modulesLoading || usersLoading || branchesLoading;

	/* ----------------------------- Stat Cards Config ------------------------- */
	const statCards = [
		...(isMasterAdmin
			? [
					{
						icon: "ti ti-building-hospital",
						iconColor: "text-primary",
						count: stats.tenants,
						label: "Tenants",
						active: stats.activeTenants,
						inactive: stats.inactiveTenants,
					},
				]
			: []),
		{
			icon: "ti ti-world",
			iconColor: "text-success",
			count: stats.regions,
			label: "Regions",
			active: stats.activeRegions,
			inactive: stats.regions - stats.activeRegions,
		},
		{
			icon: "ti ti-building-community",
			iconColor: "text-warning",
			count: stats.companies,
			label: "Companies",
			active: stats.activeCompanies,
			inactive: stats.companies - stats.activeCompanies,
		},
		{
			icon: "ti ti-building-store",
			iconColor: "text-danger",
			count: stats.branches,
			label: "Branches",
			active: stats.activeBranches,
			inactive: stats.branches - stats.activeBranches,
		},
		{
			icon: "ti ti-users",
			iconColor: "text-info",
			count: stats.users,
			label: "Users",
			active: stats.activeUsers,
			inactive: stats.users - stats.activeUsers,
		},
		{
			icon: "ti ti-shield-lock",
			iconColor: "text-secondary",
			count: stats.roles,
			label: "Roles",
			active: stats.activeRoles,
			inactive: stats.roles - stats.activeRoles,
		},
		{
			icon: "ti ti-apps",
			iconColor: "text-purple",
			count: stats.modules,
			label: "Modules",
		},
	];

	const colClass = isMasterAdmin ? "col-xl-3 col-lg-4 col-md-6" : "col-xl-2 col-lg-4 col-md-6";

	/* =============================== Render ================================== */
	return (
		<>
			<div className="page-wrapper">
				<div className="content">
					{/* Page Header */}
					<div className="d-flex align-items-center justify-content-between gap-2 mb-4 flex-wrap">
						<div className="breadcrumb-arrow">
							<h4 className="mb-1">Administration</h4>
							<div className="text-end">
								<ol className="breadcrumb m-0 py-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>
									<li className="breadcrumb-item active">Hierarchy Overview</li>
								</ol>
							</div>
						</div>
					</div>

					<AdminTabs />
					<MasterTenantSelector tenantId={tenantId} tenants={tenantOptions} onChange={selectTenant} isLoading={isLoadingTenants} />

					<form>
						<div className="card mb-0">
							{/* Header */}
							<div className="card-header border-0">
								<div className="d-flex align-items-center justify-content-between flex-wrap gap-2 pt-3">
									<h5 className="mb-0">
										<i className="ti ti-sitemap me-2"></i>
										Hierarchy Overview
									</h5>

									{isAnyLoading && (
										<div className="d-flex align-items-center gap-2 text-muted small">
											<span className="spinner-border spinner-border-sm text-primary" />
											Refreshing data...
										</div>
									)}
								</div>
							</div>

							<div className="card-body">
								{/* -------------------- KPI Stats -------------------- */}
								<div className="row mb-4">
									{isAnyLoading
										? Array.from({ length: isMasterAdmin ? 7 : 6 }).map((_, i) => (
												<div className={`${colClass} mb-3`} key={i}>
													<StatCardSkeleton />
												</div>
											))
										: statCards.map((card, i) => (
												<div className={`${colClass} mb-3`} key={i}>
													<StatCard {...card} />
												</div>
											))}
								</div>

								{/* -------------------- Hierarchy Tree -------------------- */}
								<div className="card border shadow-sm mb-4">
									<div className="card-header">
										<h5 className="mb-0">
											<i className="ti ti-sitemap me-2"></i>
											Hierarchy Structure
										</h5>
									</div>

									<div className="card-body">
										<div className="hierarchy-tree">
											{/* Level 1 */}
											<div className="d-flex align-items-center gap-2 mb-3">
												<div
													className="avatar avatar-sm bg-warning rounded-circle d-flex align-items-center justify-content-center"
													style={{ width: 32, height: 32 }}
												>
													<i className="ti ti-crown text-white" style={{ fontSize: 14 }}></i>
												</div>
												<strong>MASTER ADMIN</strong>
												<span className="badge badge-soft-warning ms-1">Global</span>
											</div>

											{/* Connector */}
											<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
												{/* Level 2 */}
												<div className="d-flex align-items-center gap-2 mb-3 mt-1">
													<i className="ti ti-corner-down-right text-muted"></i>
													<div
														className="avatar avatar-sm bg-primary rounded-circle d-flex align-items-center justify-content-center"
														style={{ width: 32, height: 32 }}
													>
														<i className="ti ti-building-hospital text-white" style={{ fontSize: 14 }}></i>
													</div>
													<span className="fw-semibold">Tenant</span>
													{isMasterAdmin && (
														<span className="badge bg-primary ms-1">{stats.tenants} Total</span>
													)}
												</div>

												<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
													{/* Level 3 */}
													<div className="d-flex align-items-center gap-2 mb-3 mt-1">
														<i className="ti ti-corner-down-right text-muted"></i>
														<div
															className="avatar avatar-sm bg-success rounded-circle d-flex align-items-center justify-content-center"
															style={{ width: 32, height: 32 }}
														>
															<i className="ti ti-world text-white" style={{ fontSize: 14 }}></i>
														</div>
														<span className="fw-semibold">Region</span>
														<span className="badge bg-success ms-1">{stats.regions} Total</span>
													</div>

													<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
														{/* Level 4 */}
														<div className="d-flex align-items-center gap-2 mb-3 mt-1">
															<i className="ti ti-corner-down-right text-muted"></i>
															<div
																className="avatar avatar-sm bg-warning rounded-circle d-flex align-items-center justify-content-center"
																style={{ width: 32, height: 32 }}
															>
																<i className="ti ti-building-community text-white" style={{ fontSize: 14 }}></i>
															</div>
															<span className="fw-semibold">Company</span>
															<span className="badge bg-warning text-dark ms-1">{stats.companies} Total</span>
														</div>

														<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
															{/* Level 5 */}
															<div className="d-flex align-items-center gap-2 mb-3 mt-1">
																<i className="ti ti-corner-down-right text-muted"></i>
																<div
																	className="avatar avatar-sm bg-danger rounded-circle d-flex align-items-center justify-content-center"
																	style={{ width: 32, height: 32 }}
																>
																	<i className="ti ti-building-store text-white" style={{ fontSize: 14 }}></i>
																</div>
																<span className="fw-semibold">Branch</span>
																<span className="badge bg-danger ms-1">{stats.branches} Total</span>
															</div>

															<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
																{/* Level 6 */}
																<div className="d-flex align-items-center gap-2 mb-3 mt-1">
																	<i className="ti ti-corner-down-right text-muted"></i>
																	<div
																		className="avatar avatar-sm bg-info rounded-circle d-flex align-items-center justify-content-center"
																		style={{ width: 32, height: 32 }}
																	>
																		<i className="ti ti-users text-white" style={{ fontSize: 14 }}></i>
																	</div>
																	<span className="fw-semibold">User</span>
																	<span className="badge bg-info ms-1">{stats.users} Total</span>
																</div>

																<div className="ms-4 ps-2 border-start border-2" style={{ borderColor: "var(--border-color)" }}>
																	{/* Level 7 */}
																	<div className="d-flex align-items-center gap-2 mb-2 mt-1">
																		<i className="ti ti-corner-down-right text-muted"></i>
																		<div
																			className="avatar avatar-sm bg-secondary rounded-circle d-flex align-items-center justify-content-center"
																			style={{ width: 32, height: 32 }}
																		>
																			<i className="ti ti-shield-lock text-white" style={{ fontSize: 14 }}></i>
																		</div>
																		<span className="fw-semibold">Role & Permissions</span>
																		<span className="badge bg-secondary ms-1">{stats.roles} Total</span>
																	</div>
																</div>
															</div>
														</div>
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>

								{/* -------------------- Summary -------------------- */}
								<div className="card border shadow-sm">
									<div className="card-header">
										<h5 className="mb-0">
											<i className="ti ti-report-analytics me-2"></i>
											Hierarchy Summary
										</h5>
									</div>

									<div className="card-body">
										{isAnyLoading ? (
											<div className="row">
												{Array.from({ length: 6 }).map((_, i) => (
													<SummaryCardSkeleton key={i} />
												))}
											</div>
										) : (
											<div className="row">
												{isMasterAdmin && (
													<div className="col-lg-4 mb-3">
														<div className="alert alert-primary mb-0 d-flex justify-content-between align-items-center">
															<div>
																<i className="ti ti-building-hospital me-2"></i>
																Total Tenants
															</div>
															<strong className="fs-5">{stats.tenants}</strong>
														</div>
													</div>
												)}

												<div className="col-lg-4 mb-3">
													<div className="alert alert-success mb-0 d-flex justify-content-between align-items-center">
														<div>
															<i className="ti ti-user-check me-2"></i>
															Active Users
														</div>
														<strong className="fs-5">{stats.activeUsers}</strong>
													</div>
												</div>

												<div className="col-lg-4 mb-3">
													<div className="alert alert-warning mb-0 d-flex justify-content-between align-items-center">
														<div>
															<i className="ti ti-shield-lock me-2"></i>
															Total Roles
														</div>
														<strong className="fs-5">{stats.roles}</strong>
													</div>
												</div>

												<div className="col-lg-4 mb-3">
													<div className="alert alert-info mb-0 d-flex justify-content-between align-items-center">
														<div>
															<i className="ti ti-world me-2"></i>
															Active Regions
														</div>
														<strong className="fs-5">{stats.activeRegions}</strong>
													</div>
												</div>

												<div className="col-lg-4 mb-3">
													<div
														className="alert mb-0 bg-soft-pink d-flex justify-content-between align-items-center"
														style={{ }}
													>
														<div>
															<i className="ti ti-building-community me-2"></i>
															Active Companies
														</div>
														<strong className="fs-5">{stats.activeCompanies}</strong>
													</div>
												</div>

												<div className="col-lg-4 mb-3">
													<div className="alert alert-secondary mb-0 d-flex justify-content-between align-items-center">
														<div>
															<i className="ti ti-building-store me-2"></i>
															Active Branches
														</div>
														<strong className="fs-5">{stats.activeBranches}</strong>
													</div>
												</div>

												<div className="col-lg-4 mb-3">
													<div
														className="alert mb-0 d-flex bg-soft-indigo justify-content-between align-items-center"
														
													>
														<div>
															<i className="ti ti-apps me-2"></i>
															Total Modules
														</div>
														<strong className="fs-5">{stats.modules}</strong>
													</div>
												</div>
											</div>
										)}
									</div>
								</div>
							</div>
						</div>
					</form>
				</div>

				<CommonFooter />
			</div>
		</>
	);
};

export default HierarchyOverview;

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import type { RegionResponse } from "../Regions/RegionManagement";
import Can from "../../../core/rbac/Can";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

/* ---------------------------------- Types --------------------------------- */
export interface Company {
	id: number;
	companyCode: string;
	companyName: string;
	description: string | null;
	email: string;
	contactPhone: string | null;
	address: string | null;
	status: "ACTIVE" | "INACTIVE";
	tenantId: number;
	tenantCode: string;
	hospitalName: string;
	branchCount: number | null;
	userCount: number | null;
	regionId: number;
	regionName: string;
	createdAt: string;
}

export interface CompanyResponse {
	success: boolean;
	message: string;
	data: Company[];
}

export interface CreateCompanyPayload {
	companyCode: string;
	companyName: string;
	regionId: number | "";
	email: string;
	contactPhone: string;
	address: string;
	description: string;
}

export interface CompanyErrors {
	companyCode: string;
	companyName: string;
	regionId: string;
	email: string;
	contactPhone: string;
	address: string;
	description: string;
}

export interface UpdateCompanyPayload {
	companyName: string;
	regionId: number | "";
	email: string;
	address: string;
	status: "ACTIVE" | "INACTIVE";
}

/* ---------------------------------- Types --------------------------------- */

const CompanyManagement = () => {
	/* -------------------------------- tenantId -------------------------------- */
	const { tenantId, tenants, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

	/* -------------------------------- API Query ------------------------------- */

	const { data, isLoading, isError } = useQuery<CompanyResponse>({
		queryKey: ["companies", tenantId],

		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenants.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/companies`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) } as CompanyResponse;
			}
			const response = await api.get(`/tenants/${tenantId}/companies`);

			return response.data;
		},

		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	useEffect(() => {
		if (isError) {
			toast.error("Failed to load companies.", {
				toastId: "company-fetch-error",
			});
		}
	}, [isError]);

	const companies = useMemo(() => data?.data ?? [], [data]);

	const activeCompanies = useMemo(() => companies.filter((company) => company.status === "ACTIVE"), [companies]);

	const inactiveCompanies = useMemo(() => companies.filter((company) => company.status === "INACTIVE"), [companies]);

	/* ----------------------------- Search & Filter ---------------------------- */

	const [search, setSearch] = useState("");

	const [statusFilter, setStatusFilter] = useState("ALL");

	const filteredCompanies = useMemo(() => {
		return companies.filter((company) => {
			const matchesSearch =
				company.companyName.toLowerCase().includes(search.trim().toLowerCase()) ||
				company.companyCode.toLowerCase().includes(search.trim().toLowerCase());

			const matchesStatus = statusFilter === "ALL" ? true : company.status === statusFilter;

			return matchesSearch && matchesStatus;
		});
	}, [companies, search, statusFilter]);

	/* ---------------------------------- State --------------------------------- */
	const [formData, setFormData] = useState<CreateCompanyPayload>({
		companyCode: "",
		companyName: "",
		regionId: "",
		email: "",
		contactPhone: "",
		address: "",
		description: "",
	});

	const [errors, setErrors] = useState<CompanyErrors>({
		companyCode: "",
		companyName: "",
		regionId: "",
		email: "",
		contactPhone: "",
		address: "",
		description: "",
	});

	/* ------------------------------- updateState ------------------------------ */
	const [selectedCompany, setSelectedCompany] = useState<Company | null>(null);

	const [updateFormData, setUpdateFormData] = useState<UpdateCompanyPayload>({
		companyName: "",
		regionId: "",
		email: "",
		address: "",
		status: "ACTIVE",
	});

	const [updateErrors, setUpdateErrors] = useState({
		companyName: "",
		regionId: "",
		email: "",
		address: "",
		status: "",
	});

	const {
		data: regionData,
		isLoading: isRegionsLoading,
		isError: isRegionsError,
	} = useQuery<RegionResponse>({
		queryKey: ["regions", tenantId],

		queryFn: async () => {
			const response = await api.get(`/tenants/${tenantId}/regions`);

			return response.data;
		},

		enabled: !!tenantId,
	});

	useEffect(() => {
		if (isRegionsError) {
			toast.error("Failed to load Regions.", {
				toastId: "region-fetch-error",
			});
		}
	}, [isRegionsError]);

	const regions = useMemo(() => regionData?.data ?? [], [regionData]);

	/* ----------------------------- Live Validation ---------------------------- */
	const validateField = (field: keyof CreateCompanyPayload, value: string | number) => {
		let error = "";

		switch (field) {
			case "companyCode":
				if (!String(value).trim()) {
					error = "Company Code is required";
				}
				break;

			case "companyName":
				if (!String(value).trim()) {
					error = "Company Name is required";
				}
				break;

			case "regionId":
				if (!value) {
					error = "Region is required";
				}
				break;

			case "email":
				if (!String(value).trim()) {
					error = "Email is required";
				} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(String(value))) {
					error = "Please enter valid email";
				}
				break;
			case "contactPhone":
				if (!String(value).trim()) {
					error = "Phone Number is required";
				} else if (!/^\d+$/.test(String(value))) {
					error = "Only numbers allowed";
				}
				break;

			case "address":
				if (!String(value).trim()) {
					error = "Address is required";
				}
				break;

			case "description":
				if (!String(value).trim()) {
					error = "Description is required";
				} else if (String(value).trim().length < 5) {
					error = "Description must be at least 5 characters";
				}
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* ------------------------------ Handle Change ----------------------------- */

	const handleChange = (field: keyof CreateCompanyPayload, value: string | number) => {
		setFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateField(field, value);
	};

	/* ---------------------------------- Reset --------------------------------- */
	const resetCreateForm = () => {
		setFormData({
			companyCode: "",
			companyName: "",
			regionId: "",
			email: "",
			contactPhone: "",
			address: "",
			description: "",
		});

		setErrors({
			companyCode: "",
			companyName: "",
			regionId: "",
			email: "",
			contactPhone: "",
			address: "",
			description: "",
		});
	};

	/* ----------------------------- Form Validation ---------------------------- */

	const validateForm = () => {
		const newErrors: CompanyErrors = {
			companyCode: "",
			companyName: "",
			regionId: "",
			email: "",
			contactPhone: "",
			address: "",
			description: "",
		};

		let isValid = true;

		if (!formData.companyCode.trim()) {
			newErrors.companyCode = "Company Code is required";
			isValid = false;
		}

		if (!formData.companyName.trim()) {
			newErrors.companyName = "Company Name is required";
			isValid = false;
		}

		if (!formData.regionId) {
			newErrors.regionId = "Region is required";
			isValid = false;
		}

		if (!formData.email.trim()) {
			newErrors.email = "Email is required";
			isValid = false;
		} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(formData.email)) {
			newErrors.email = "Please enter valid email";
			isValid = false;
		}

		if (!formData.contactPhone.trim()) {
			newErrors.contactPhone = "Phone Number is required";
			isValid = false;
		} else if (!/^\d+$/.test(formData.contactPhone)) {
			newErrors.contactPhone = "Only numbers allowed";
			isValid = false;
		}

		if (!formData.address.trim()) {
			newErrors.address = "Address is required";
			isValid = false;
		}

		if (!formData.description.trim()) {
			newErrors.description = "Description is required";
			isValid = false;
		} else if (formData.description.trim().length < 5) {
			newErrors.description = "Description must be at least 5 characters";
			isValid = false;
		}

		setErrors(newErrors);

		if (!isValid) {
			toast.error("Please fix validation errors.", {
				toastId: "company-validation",
			});
		}

		return isValid;
	};

	/* -------------------------- createCompanyMutation ------------------------- */

	const queryClient = useQueryClient();

	const createCompanyMutation = useMutation({
		mutationFn: async (payload: CreateCompanyPayload) => {
			const response = await api.post(`/tenants/${tenantId}/companies`, payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: "create-company-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["companies", tenantId],
			});

			resetCreateForm();

			const modal = document.getElementById("createCompanyModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to create company", {
				toastId: "create-company-error",
			});
		},
	});

	/* ---------------------------- Update Validation --------------------------- */
	const validateUpdateField = (field: keyof UpdateCompanyPayload, value: string | number) => {
		let error = "";

		switch (field) {
			case "companyName":
				if (!String(value).trim()) {
					error = "Company Name is required";
				}
				break;

			case "regionId":
				if (!value) {
					error = "Region is required";
				}
				break;

			case "email":
				if (!String(value).trim()) {
					error = "Email is required";
				} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(String(value))) {
					error = "Please enter a valid email";
				}
				break;

			case "address":
				if (!String(value).trim()) {
					error = "Address is required";
				}
				break;
		}

		setUpdateErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* -------------------------- handleUpdateChange -------------------------- */
	const handleUpdateChange = (field: keyof UpdateCompanyPayload, value: string | number) => {
		setUpdateFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateUpdateField(field, value);
	};

	/* --------------------------- validateUpdateForm --------------------------- */
	const validateUpdateForm = () => {
		const newErrors = {
			companyName: "",
			regionId: "",
			email: "",
			address: "",
			status: "",
		};

		let isValid = true;

		if (!(updateFormData.companyName ?? "").trim()) {
			newErrors.companyName = "Company Name is required";
			isValid = false;
		}

		if (!updateFormData.regionId) {
			newErrors.regionId = "Region is required";
			isValid = false;
		}

		if (!(updateFormData.email ?? "").trim()) {
			newErrors.email = "Email is required";
			isValid = false;
		} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(updateFormData.email ?? "")) {
			newErrors.email = "Please enter a valid email";
			isValid = false;
		}

		if (!(updateFormData.address ?? "").trim()) {
			newErrors.address = "Address is required";
			isValid = false;
		}

		setUpdateErrors(newErrors);

		if (!isValid) {
			toast.error("Please fix validation errors.", {
				toastId: "update-company-validation",
			});
		}

		return isValid;
	};

	/* ----------------------------- resetUpdateForm ---------------------------- */
	const resetUpdateForm = () => {
		setSelectedCompany(null);

		setUpdateFormData({
			companyName: "",
			regionId: "",
			email: "",
			address: "",
			status: "ACTIVE",
		});

		setUpdateErrors({
			companyName: "",
			regionId: "",
			email: "",
			address: "",
			status: "",
		});
	};

	/* -------------------------- updateCompanyMutation ------------------------- */
	const updateCompanyMutation = useMutation({
		mutationFn: async ({ companyId, payload }: { companyId: number; payload: UpdateCompanyPayload }) => {
			const response = await api.put(`/tenants/${tenantId}/companies/${companyId}`, payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: "update-company-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["companies", tenantId],
			});

			resetUpdateForm();

			const modalElement = document.getElementById("updateCompanyModal");

			if (modalElement) {
				const modal = (window as any).bootstrap?.Modal.getInstance(modalElement);

				modal?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 409) {
				toast.error("Company name already exists.", {
					toastId: "company-name-exists",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to update company.", {
				toastId: "update-company-error",
			});
		},
	});

	/* ------------------------- UnlinkCompanyToReligion ------------------------ */
	const [companyToUnlink, setCompanyToUnlink] = useState<Company | null>(null);

	/* -------------------------- unlinkRegionMutation -------------------------- */
	const unlinkRegionMutation = useMutation({
		mutationFn: async (companyId: number) => {
			const response = await api.patch(`/tenants/${tenantId}/companies/${companyId}/unlink-region`);

			return response.data;
		},

		onSuccess: () => {
			toast.success("Company unlinked from region.", {
				toastId: "unlink-region-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["companies", tenantId],
			});

			queryClient.invalidateQueries({
				queryKey: ["regions", tenantId],
			});

			setCompanyToUnlink(null);

			const modal = document.getElementById("unlinkRegionModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap?.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to unlink region.", {
				toastId: "unlink-region-error",
			});
		},
	});

	/* ------------------------------ DeleteCompany ----------------------------- */
	const [companyToDelete, setCompanyToDelete] = useState<Company | null>(null);

	/* ----------------------------- Delete Mutation ---------------------------- */
	const deleteCompanyMutation = useMutation({
		mutationFn: async (companyId: number) => {
			const response = await api.delete(`/tenants/${tenantId}/companies/${companyId}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Company deleted successfully.", {
				toastId: "delete-company-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["companies", tenantId],
			});

			setCompanyToDelete(null);

			const modal = document.getElementById("deleteCompanyModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap?.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 409) {
				toast.error("Active branches, users or roles still exist. Remove them before deleting company.", {
					toastId: "company-delete-blocked",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to delete company.", {
				toastId: "delete-company-error",
			});
		},
	});

	return (
		<>
			{/* ========================
			Start Page Content
		========================= */}
			<div className="page-wrapper">
				{/* Start Content */}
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
									<li className="breadcrumb-item active">Company Management</li>
								</ol>
							</div>
						</div>
					</div>
					{/* End Page Header */}
					{/* Start Tabs */}
					<AdminTabs />
					<MasterTenantSelector tenantId={tenantId} tenants={tenants} onChange={selectTenant} isLoading={isLoadingTenants} />
					{/* End Tabs */}
					{/* Start form */}
					<form>
						<div className="card mb-0">
							{/* --------------------------------- header --------------------------------- */}
							<div className="card-header border-0  mt-3">
								<div className="d-flex align-items-center">
									<i className="ti ti-building-skyscraper me-2 fs-5" />
									<h5 className="mb-0">Company Management</h5>
								</div>
							</div>
							{/* --------------------------------- header-end --------------------------------- */}
							{/*-------------------------------- card-body ------------------------------- */}
							<div className="card-body  px-3 py-0 pt-3">
								<div className="row">
									<div className="col-lg-4 col-md-6 mb-3">
										<div className="card border">
											<div className="card-body">
												<div className="d-flex justify-content-between">
													<div>
														<p className="text-muted mb-1">Total Companies</p>

														<h3>{companies.length}</h3>
													</div>

													<i className="ti ti-building-skyscraper fs-1 text-primary"></i>
												</div>
											</div>
										</div>
									</div>

									<div className="col-lg-4 col-md-6 mb-3">
										<div className="card border">
											<div className="card-body">
												<div className="d-flex justify-content-between">
													<div>
														<p className="text-muted mb-1">Active Companies</p>

														<h3 className="text-success">{activeCompanies.length}</h3>
													</div>

													<i className="ti ti-circle-check fs-1 text-success"></i>
												</div>
											</div>
										</div>
									</div>

									<div className="col-lg-4 col-md-6 mb-3">
										<div className="card border">
											<div className="card-body">
												<div className="d-flex justify-content-between">
													<div>
														<p className="text-muted mb-1">Inactive Companies</p>

														<h3 className="text-danger">{inactiveCompanies.length}</h3>
													</div>

													<i className="ti ti-circle-x fs-1 text-danger"></i>
												</div>
											</div>
										</div>
									</div>
								</div>

								{/* -------------------------------- card-body ------------------------------- */}

								{/* ----------------------------- Search & Filter ---------------------------- */}
								<div className="row mb-4 px-3 ">
									<div className="d-flex gap-3 align-items-center justify-content-end">
										<div className=" ">
											<div className="position-relative">
												<input
													type="text"
													className="form-control"
													placeholder="Search Company"
													value={search}
													onChange={(e) => setSearch(e.target.value)}
												/>

												<i
													className="ti ti-search position-absolute"
													style={{ right: "12px", top: "12px" }}
												/>
											</div>
										</div>

										<div style={{ width: "170px" }}>
											<select
												disabled={isRegionsLoading}
												className="form-select h-100"
												value={statusFilter}
												onChange={(e) => setStatusFilter(e.target.value)}
											>
												<option value="ALL">All</option>

												<option value="ACTIVE">Active</option>

												<option value="INACTIVE">Inactive</option>
											</select>
										</div>

										<div className=" text-md-end">
											<Can action="create" module="administration" fallback={<div></div>} >
												<button
												type="button"
												className="btn btn-lg btn-primary"
												data-bs-toggle="modal"
												data-bs-target="#createCompanyModal"
											>
												<i className="ti ti-plus me-1"></i>
												Create Company
											</button>
											</Can>
										</div>
									</div>
								</div>
								{/* ----------------------------- Search & Filter ---------------------------- */}
								{/* -------------------------------- Accodions ------------------------------- */}
								{isLoading && (
									<div className="text-center py-4">
										<div className="spinner-border text-primary" />
										<h5 className="mt-3 fw-normal">Loading Companies...</h5>
									</div>
								)}
								{!isLoading && filteredCompanies.length === 0 && (
									<div className="text-center py-5">
										<div className="mb-3">
											<i
												className="ti ti-building-skyscraper text-muted"
												style={{ fontSize: "60px" }}
											/>
										</div>

										<h5 className="mb-2">No Companies Found</h5>
									</div>
								)}
								<div className="accordion mb-4" id="companyAccordion">
									{filteredCompanies.map((company) => (
										<div className="accordion-item" key={company.id}>
											<h2 className="accordion-header rajesh">
												<button
													className="accordion-button collapsed"
													type="button"
													data-bs-toggle="collapse"
													data-bs-target={`#company-${company.id}`}
												>
													<div className="d-flex justify-content-between w-100 me-3">
														<div className="d-flex gap-3">
															<strong>{company.companyName}</strong>

															<div className="badge badge-soft-info">{company.companyCode}</div>
														</div>

														<span
															style={{ width: "85px" }}
															className={`badge ${company.status === "ACTIVE" ? "bg-success" : "bg-danger"}`}
														>
															{company.status}
														</span>
													</div>
												</button>
											</h2>
											<div id={`company-${company.id}`} className="accordion-collapse collapse">
												<div className="accordion-body">
													<div className="row">
														<div className="col-md-6 mb-3">
															<strong>Company ID :</strong> {company.id}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Company Code :</strong> {company.companyCode}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Company Name :</strong> {company.companyName}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Status :</strong>{" "}
															<span
																className={`badge ${
																	company.status === "ACTIVE" ? "badge-outline-success" : "badge-outline-danger"
																}`}
															>
																{company.status}
															</span>
														</div>

														<div className="col-md-6 mb-3">
															<strong>Email :</strong> {company.email ?? "-"}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Region :</strong> {company.regionName ?? "-"}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Tenant :</strong> {company.hospitalName ?? "-"}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Branch Count :</strong> {company.branchCount ?? 0}
														</div>

														<div className="col-md-6 mb-3">
															<strong>User Count :</strong> {company.userCount ?? 0}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Region ID :</strong> {company.regionId ?? "-"}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Phone :</strong> {company.contactPhone ?? "-"}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Created At :</strong>{" "}
															{company.createdAt ? dayjs(company.createdAt).format("DD MMM YYYY hh:mm A") : "-"}
														</div>

														<div className="col-12 mb-3">
															<strong>Address :</strong> {company.address ?? "-"}
														</div>

														<div className="col-12 mb-3">
															<strong>Description :</strong> {company.description ?? "-"}
														</div>
													</div>
													<hr />

													<div className="d-flex flex-wrap gap-2 justify-content-between">
														<div>Actions :</div>
														<div className="d-flex gap-3">
															<button
																type="button"
																className="btn btn-warning"
																data-bs-toggle="modal"
																data-bs-target="#updateCompanyModal"
																onClick={() => {
																	setSelectedCompany(company);

																	setUpdateFormData({
																		companyName: company.companyName ?? "",
																		regionId: company.regionId,
																		email: company.email ?? "",
																		address: company.address ?? "",
																		status: company.status,
																	});

																	setUpdateErrors({
																		companyName: "",
																		regionId: "",
																		email: "",
																		address: "",
																		status: "",
																	});
																}}
															>
																<i className="ti ti-edit me-1"></i>
																Update
															</button>

														{/* 	{company.regionId && (
																<button
																	type="button"
																	className="btn btn-secondary"
																	data-bs-toggle="modal"
																	data-bs-target="#unlinkRegionModal"
																	onClick={() => setCompanyToUnlink(company)}
																>
																	<i className="ti ti-link-off me-1"></i>
																	Unlink Region
																</button>
															)} */}

															<button
																type="button"
																className="btn btn-danger"
																data-bs-toggle="modal"
																data-bs-target="#deleteCompanyModal"
																onClick={() => setCompanyToDelete(company)}
															>
																<i className="ti ti-trash me-1"></i>
																Delete
															</button>
														</div>
													</div>
												</div>
											</div>
										</div>
									))}
								</div>
								{/* -------------------------------- Accodions ------------------------------- */}
							</div>
						</div>
					</form>
					{/* End form */}
				</div>
				{/* End Content */}

				{/* --------------------------- CreateCompanyModal --------------------------- */}
				<div
					className="modal fade"
					id="createCompanyModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-primary text-white">
								<h5 className="modal-title">
									<i className="ti ti-building-skyscraper me-2"></i>
									Create Company
								</h5>

								<button
									type="button"
									className="btn-close btn-close-white"
									data-bs-dismiss="modal"
									onClick={resetCreateForm}
								/>
							</div>

							<div className="modal-body">
								<div className="row">
									{/* Company Code */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Company Code <span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.companyCode ? "is-invalid" : ""}`}
											value={formData.companyCode}
											onChange={(e) => handleChange("companyCode", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.companyCode}</div>
									</div>

									{/* Company Name */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Company Name <span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.companyName ? "is-invalid" : ""}`}
											value={formData.companyName}
											onChange={(e) => handleChange("companyName", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.companyName}</div>
									</div>

									{/* Region */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Region <span className="text-danger">*</span>
										</label>

										{isRegionsLoading ? (
											<div className="form-control d-flex align-items-center">
												<span className="spinner-border text-primary spinner-border-sm me-2" />
												Loading Regions...
											</div>
										) : (
											<select
												className="form-select"
												value={formData.regionId}
												onChange={(e) => handleChange("regionId", Number(e.target.value))}
											>
												<option value="">Select Region</option>

												{regions.map((region) => (
													<option key={region.id} value={region.id}>
														{region.regionName}
													</option>
												))}
											</select>
										)}

										<div className="invalid-feedback">{errors.regionId}</div>
									</div>

									{/* Email */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Email <span className="text-danger">*</span>
										</label>

										<input
											type="email"
											className={`form-control ${errors.email ? "is-invalid" : ""}`}
											value={formData.email}
											onChange={(e) => handleChange("email", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.email}</div>
									</div>

									{/* Contact Phone */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Contact Phone <span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.contactPhone ? "is-invalid" : ""}`}
											value={formData.contactPhone}
											onChange={(e) => handleChange("contactPhone", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.contactPhone}</div>
									</div>

									{/* Address */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Address <span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.address ? "is-invalid" : ""}`}
											value={formData.address}
											onChange={(e) => handleChange("address", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.address}</div>
									</div>

									{/* Description */}
									<div className="col-12 mb-3">
										<label className="form-label">
											Description <span className="text-danger">*</span>
										</label>

										<textarea
											rows={4}
											className={`form-control ${errors.description ? "is-invalid" : ""}`}
											value={formData.description}
											onChange={(e) => handleChange("description", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.description}</div>
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-danger" data-bs-dismiss="modal" onClick={resetCreateForm}>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-primary"
									disabled={createCompanyMutation.isPending}
									onClick={() => {
										if (!validateForm()) return;

										createCompanyMutation.mutate(formData);
									}}
								>
									{createCompanyMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Creating...
										</>
									) : (
										<>
											<i className="ti me-1 ti-building-skyscraper"></i>
											Create Company
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* -------------------------------- updateModal ------------------------------- */}
				<div
					className="modal fade"
					id="updateCompanyModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-warning">
								<h5 className="modal-title">
									<i className="ti ti-edit me-2"></i>
									Update Company
									<span className="badge bg-primary ms-2">Company ID #{selectedCompany?.id}</span>
								</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal" onClick={resetUpdateForm} />
							</div>

							<div className="modal-body">
								<div className="row">
									{/* Company Code */}
									<div className="col-md-6 mb-3">
										<label className="form-label">Company Code</label>

										<input
											disabled
											type="text"
											className="form-control "
											value={selectedCompany?.companyCode ?? ""}
											readOnly
										/>
										<small className="text-muted fs-11">Company Code cannot be modified after creation.</small>
									</div>

									{/* Company Name */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Company Name
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.companyName ? "is-invalid" : ""}`}
											value={updateFormData.companyName}
											onChange={(e) => handleUpdateChange("companyName", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.companyName}</div>
									</div>

									{/* Region */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Region
											<span className="text-danger">*</span>
										</label>

										<select
											className={`form-select ${updateErrors.regionId ? "is-invalid" : ""}`}
											value={updateFormData.regionId}
											onChange={(e) => handleUpdateChange("regionId", Number(e.target.value))}
										>
											<option value="">Select Region</option>

											{regions.map((region) => (
												<option key={region.id} value={region.id}>
													{region.regionName}
												</option>
											))}
										</select>

										<div className="invalid-feedback">{updateErrors.regionId}</div>
									</div>

									{/* Email */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Email
											<span className="text-danger">*</span>
										</label>

										<input
											type="email"
											className={`form-control ${updateErrors.email ? "is-invalid" : ""}`}
											value={updateFormData.email}
											onChange={(e) => handleUpdateChange("email", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.email}</div>
									</div>

									{/* Address */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Address
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.address ? "is-invalid" : ""}`}
											value={updateFormData.address}
											onChange={(e) => handleUpdateChange("address", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.address}</div>
									</div>

									{/* Status */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Status
											<span className="text-danger">*</span>
										</label>

										<select
											className="form-select"
											value={updateFormData.status}
											onChange={(e) => handleUpdateChange("status", e.target.value)}
										>
											<option value="ACTIVE">ACTIVE</option>

											<option value="INACTIVE">INACTIVE</option>
										</select>
									</div>

									{/* Info */}
									<div className="col-12">
										<div className="alert alert-info mb-0">
											<i className="ti ti-info-circle me-2"></i>
											Company Code cannot be modified after creation.
										</div>
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-danger" data-bs-dismiss="modal" onClick={resetUpdateForm}>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-warning"
									disabled={updateCompanyMutation.isPending}
									onClick={() => {
										if (!validateUpdateForm()) return;

										if (!selectedCompany) return;

										updateCompanyMutation.mutate({
											companyId: selectedCompany.id,
											payload: updateFormData,
										});
									}}
								>
									{updateCompanyMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Updating...
										</>
									) : (
										<>
											<i className="ti ti-device-floppy me-1"></i>
											Update Company
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- updateModal ------------------------------- */}

				{/* -------------------------------- UnlinkReligionforCompany ------------------------------- */}
				<div className="modal fade" id="unlinkRegionModal" tabIndex={-1} data-bs-backdrop="static">
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-secondary text-white">
								<h5 className="modal-title">
									<i className="ti ti-link-off me-2"></i>
									Unlink Region
								</h5>
							</div>

							<div className="modal-body">
								<div className="alert alert-warning">This company will no longer belong to any region.</div>

								<p>
									<strong>Company :</strong> {companyToUnlink?.companyName}
								</p>

								<p>
									<strong>Region :</strong> {companyToUnlink?.regionName}
								</p>
							</div>

							<div className="modal-footer">
								<button
									type="button"
									className="btn btn-danger"
									data-bs-dismiss="modal"
									onClick={() => setCompanyToUnlink(null)}
								>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-secondary"
									onClick={() => {
										if (!companyToUnlink) return;

										unlinkRegionMutation.mutate(companyToUnlink.id);
									}}
								>
									<i className="ti ti-link-off me-1"></i>
									Unlink Region
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- UnlinkReligionforCompany ------------------------------- */}

				{/* -------------------------------- DeleteModal ------------------------------- */}

				<div
					className="modal fade"
					id="deleteCompanyModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-danger text-white">
								<h5 className="modal-title">
									<i className="ti ti-trash me-2"></i>
									Delete Company
									<span className="badge bg-dark ms-2">Company ID #{companyToDelete?.id}</span>
								</h5>

								<button
									type="button"
									className="btn-close btn-close-white"
									data-bs-dismiss="modal"
									onClick={() => setCompanyToDelete(null)}
								/>
							</div>

							<div className="modal-body">
								<div className="alert alert-danger">
									<i className="ti ti-alert-triangle me-2"></i>
									Are you sure you want to delete this company?
								</div>

								<div className="border rounded p-3">
									<div className="mb-2">
										<strong>Company Name :</strong> {companyToDelete?.companyName}
									</div>

									<div className="mb-2">
										<strong>Company Code :</strong> {companyToDelete?.companyCode}
									</div>

									<div>
										<strong>Region :</strong> {companyToDelete?.regionName}
									</div>
								</div>

								<div className="mt-3 text-danger small">
									<i className="ti ti-info-circle me-1"></i>
									All branches, users and roles must be removed before deleting this company.
								</div>
							</div>

							<div className="modal-footer">
								<button
									type="button"
									className="btn btn-outline-success"
									data-bs-dismiss="modal"
									onClick={() => setCompanyToDelete(null)}
								>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-danger"
									disabled={deleteCompanyMutation.isPending}
									onClick={() => {
										if (!companyToDelete) return;

										deleteCompanyMutation.mutate(companyToDelete.id);
									}}
								>
									{deleteCompanyMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Deleting...
										</>
									) : (
										<>
											<i className="ti ti-trash me-1"></i>
											Delete Company
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- DeleteModal ------------------------------- */}

				{/* Start Footer */}
				<CommonFooter />
				{/* End Footer */}
			</div>
			{/* ========================
			End Page Content
		========================= */}
		</>
	);
};

export default CompanyManagement;

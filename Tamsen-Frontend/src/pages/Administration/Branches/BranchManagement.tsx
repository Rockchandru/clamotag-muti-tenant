import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

/* ---------------------------------- Types --------------------------------- */

export interface Branch {
	id: number;
	branchName: string;
	city: string;
	state: string;
	address: string;
	contactPhone: string;
	tenantId: number;
	hospitalName: string;
	status: "ACTIVE" | "INACTIVE";
	createdAt: string;
}

export interface BranchResponse {
	success: boolean;
	message: string;
	data: Branch[];
}

/* --------------------------- CreateBranchPayload -------------------------- */
export interface CreateBranchPayload {
	branchName: string;
	city: string;
	state: string;
	address: string;
	contactPhone: string;
}

/* ------------------------------- Update Type ------------------------------ */

export interface UpdateBranchPayload {
	branchName: string;
	city: string;
	state: string;
	address: string;
	contactPhone: string;
	status: "ACTIVE" | "INACTIVE";
}

/* ---------------------------------- Types --------------------------------- */

const BranchManagement = () => {
	/* -------------------------------- Tenant -------------------------------- */

	const { tenantId, tenants, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

	const queryClient = useQueryClient();

	/* -------------------------------- Company -------------------------------- */

	const [selectedCompanyId, setSelectedCompanyId] = useState<number | null>(null);

	/* ----------------------------- Get Companies ----------------------------- */

	const {
		data: companyData,
		isLoading: isCompaniesLoading,
		isError: isCompaniesError,
	} = useQuery({
		queryKey: ["companies", tenantId],

		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenants.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/companies`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) };
			}
			const response = await api.get(`/tenants/${tenantId}/companies`);

			return response.data;
		},

		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});

	useEffect(() => {
		if (isCompaniesError) {
			toast.error("Failed to load companies.", {
				toastId: "company-fetch-error",
			});
		}
	}, [isCompaniesError]);

	const companies = companyData?.data ?? [];

	/* ------------------------------ Get Branches ----------------------------- */

	const { data, isLoading, isError } = useQuery<BranchResponse>({
		queryKey: ["branches", tenantId, selectedCompanyId],

		queryFn: async () => {
			if (!selectedCompanyId) {
				const responses = await Promise.all(
					companies.map((company: { id: number; tenantId: number }) =>
						api.get(`/tenants/${company.tenantId}/companies/${company.id}/branches`),
					),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) } as BranchResponse;
			}
			const selectedCompany = companies.find((company: { id: number }) => company.id === selectedCompanyId);
			const effectiveTenantId = selectedCompany?.tenantId ?? tenantId;
			const response = await api.get(`/tenants/${effectiveTenantId}/companies/${selectedCompanyId}/branches`);

			return response.data;
		},

		enabled: !!companyData,

		retry: false,
	});

	useEffect(() => {
		if (isError) {
			toast.error("Failed to load branches.", {
				toastId: "branch-fetch-error",
			});
		}
	}, [isError]);

	/* ---------------------------- Branch Variables ---------------------------- */

	const branches = data?.data ?? [];

	const activeBranches = branches.filter((branch) => branch.status === "ACTIVE");

	const inactiveBranches = branches.filter((branch) => branch.status === "INACTIVE");

	/* ----------------------------- Search&Fillters ---------------------------- */
	const [search, setSearch] = useState("");

	const [statusFilter, setStatusFilter] = useState("ALL");

	/* ------------------------- Create Branch ------------------------- */

	const [createFormData, setCreateFormData] = useState<CreateBranchPayload>({
		branchName: "",
		city: "",
		state: "",
		address: "",
		contactPhone: "",
	});

	/* ------------------------------- Error State ------------------------------ */
	const [errors, setErrors] = useState({
		branchName: "",
		city: "",
		state: "",
		address: "",
		contactPhone: "",
	});

	/* ------------------------- Update Branch ------------------------- */

	const [selectedBranch, setSelectedBranch] = useState<Branch | null>(null);

	const [updateFormData, setUpdateFormData] = useState<UpdateBranchPayload>({
		branchName: "",
		city: "",
		state: "",
		address: "",
		contactPhone: "",
		status: "ACTIVE",
	});

	const [updateErrors, setUpdateErrors] = useState({
		branchName: "",
		city: "",
		state: "",
		address: "",
		contactPhone: "",
		status: "",
	});

	/* ------------------------------ Delete State ------------------------------ */
	const [branchToDelete, setBranchToDelete] = useState<Branch | null>(null);

	/* --------------------------- Filter Branches --------------------------- */

	const filteredBranches = branches.filter((branch) => {
		const matchesSearch =
			branch.branchName.toLowerCase().includes(search.trim().toLowerCase()) ||
			branch.city.toLowerCase().includes(search.trim().toLowerCase()) ||
			branch.state.toLowerCase().includes(search.trim().toLowerCase());

		const matchesStatus = statusFilter === "ALL" ? true : branch.status === statusFilter;

		return matchesSearch && matchesStatus;
	});

	/* ----------------------- Create Branch Mutation ----------------------- */

	const createBranchMutation = useMutation({
		mutationFn: async (payload: CreateBranchPayload) => {
			const response = await api.post(`/tenants/${tenantId}/companies/${selectedCompanyId}/branches`, payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Branch created successfully", {
				toastId: "create-branch-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["branches", tenantId, selectedCompanyId],
			});

			resetCreateForm();

			const modalElement = document.getElementById("createBranchModal");

			if (modalElement) {
				const modal = (window as any).bootstrap?.Modal.getInstance(modalElement);

				modal?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 409) {
				toast.error("Branch name already exists under this company.", {
					toastId: "branch-exists",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to create branch.", {
				toastId: "create-branch-error",
			});
		},
	});

	/* ----------------------------- Update Mutation ---------------------------- */
	const updateBranchMutation = useMutation({
		mutationFn: async ({ branchId, payload }: { branchId: number; payload: UpdateBranchPayload }) => {
			const response = await api.put(
				`/tenants/${tenantId}/companies/${selectedCompanyId}/branches/${branchId}`,
				payload
			);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Branch updated successfully", {
				toastId: "update-branch-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["branches", tenantId, selectedCompanyId],
			});

			resetUpdateForm();

			const modal = document.getElementById("updateBranchModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap?.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 404) {
				toast.error("Branch not found.", {
					toastId: "branch-not-found",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to update branch.", {
				toastId: "update-branch-error",
			});
		},
	});

	/* ----------------------------- Delete Mutation ---------------------------- */

	/* ----------------------- Delete Branch Mutation ----------------------- */

	const deleteBranchMutation = useMutation({
		mutationFn: async (branchId: number) => {
			const response = await api.delete(`/tenants/${tenantId}/companies/${selectedCompanyId}/branches/${branchId}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Branch deactivated successfully", {
				toastId: "delete-branch-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["branches", tenantId, selectedCompanyId],
			});

			setBranchToDelete(null);

			const modal = document.getElementById("deleteBranchModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap?.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 409) {
				toast.error("Active users are still assigned to this branch.", {
					toastId: "branch-users-exist",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to delete branch.", {
				toastId: "delete-branch-error",
			});
		},
	});

	/* ----------------------------- Live Validation ---------------------------- */

	const validateField = (field: keyof CreateBranchPayload, value: string) => {
		let error = "";

		switch (field) {
			case "branchName":
				if (!value.trim()) {
					error = "Branch Name is required";
				}
				break;

			case "city":
				if (!value.trim()) {
					error = "City is required";
				}
				break;

			case "state":
				if (!value.trim()) {
					error = "State is required";
				}
				break;

			case "address":
				if (!value.trim()) {
					error = "Address is required";
				} else if (value.trim().length < 5) {
					error = "Address must be at least 5 characters";
				}
				break;

			case "contactPhone":
				if (!value.trim()) {
					error = "Contact Phone is required";
				} else if (!/^[0-9+\-\s]{10,15}$/.test(value.trim())) {
					error = "Please enter a valid phone number";
				}
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* ------------------------------ handleChange ------------------------------ */

	const handleChange = (field: keyof CreateBranchPayload, value: string) => {
		setCreateFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateField(field, value);
	};

	/* ------------------------------ validateForm ------------------------------ */
	const validateForm = () => {
		let isValid = true;

		const newErrors = {
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
		};

		if (!createFormData.branchName.trim()) {
			newErrors.branchName = "Branch Name is required";

			isValid = false;
		}

		if (!createFormData.city.trim()) {
			newErrors.city = "City is required";

			isValid = false;
		}

		if (!createFormData.state.trim()) {
			newErrors.state = "State is required";

			isValid = false;
		}

		if (!createFormData.address.trim()) {
			newErrors.address = "Address is required";

			isValid = false;
		} else if (createFormData.address.trim().length < 5) {
			newErrors.address = "Address must be at least 5 characters";

			isValid = false;
		}

		if (!createFormData.contactPhone.trim()) {
			newErrors.contactPhone = "Contact Phone is required";

			isValid = false;
		} else if (!/^[0-9+\-\s]{10,15}$/.test(createFormData.contactPhone.trim())) {
			newErrors.contactPhone = "Please enter a valid phone number";

			isValid = false;
		}

		setErrors(newErrors);

		return isValid;
	};

	/* ---------------------------------- Reset --------------------------------- */
	const resetCreateForm = () => {
		setCreateFormData({
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
		});

		setErrors({
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
		});
	};

	/* ---------------------------- Update Validation --------------------------- */
	const validateUpdateField = (field: keyof UpdateBranchPayload, value: string) => {
		let error = "";

		switch (field) {
			case "branchName":
				if (!value.trim()) {
					error = "Branch Name is required";
				}
				break;

			case "city":
				if (!value.trim()) {
					error = "City is required";
				}
				break;

			case "state":
				if (!value.trim()) {
					error = "State is required";
				}
				break;

			case "address":
				if (!value.trim()) {
					error = "Address is required";
				} else if (value.trim().length < 5) {
					error = "Address must be at least 5 characters";
				}
				break;

			case "contactPhone":
				if (!value.trim()) {
					error = "Contact Phone is required";
				}
				break;
		}

		setUpdateErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* -------------------------- Update Handle Change -------------------------- */
	const handleUpdateChange = (field: keyof UpdateBranchPayload, value: string) => {
		setUpdateFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateUpdateField(field, value);
	};

	/* ------------------------- Update Form Validation ------------------------- */

	const validateUpdateForm = () => {
		let isValid = true;

		const newErrors = {
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
			status: "",
		};

		if (!(updateFormData.branchName ?? "").trim()) {
			newErrors.branchName = "Branch Name is required";

			isValid = false;
		}

		if (!(updateFormData.city ?? "").trim()) {
			newErrors.city = "City is required";

			isValid = false;
		}

		if (!(updateFormData.state ?? "").trim()) {
			newErrors.state = "State is required";

			isValid = false;
		}

		if (!(updateFormData.address ?? "").trim()) {
			newErrors.address = "Address is required";

			isValid = false;
		}

		if (!(updateFormData.contactPhone ?? "").trim()) {
			newErrors.contactPhone = "Contact Phone is required";

			isValid = false;
		}

		setUpdateErrors(newErrors);

		return isValid;
	};

	/* ---------------------------- Reset Update Form --------------------------- */
	const resetUpdateForm = () => {
		setSelectedBranch(null);

		setUpdateFormData({
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
			status: "ACTIVE",
		});

		setUpdateErrors({
			branchName: "",
			city: "",
			state: "",
			address: "",
			contactPhone: "",
			status: "",
		});
	};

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
							<h4 className="mb-1 ">Administration</h4>
							<div className="text-end">
								<ol className="breadcrumb m-0 py-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>
									<li className="breadcrumb-item active">Branch Management</li>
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
							{/* -------------------------------- Header ------------------------------- */}
							<div className="card-header border-0 pb-1">
								<div className="d-flex align-items-center">
									<i className="ti ti-git-branch mt-3 me-2 fs-5" />
									<h5 className="mb-0 mt-3">Branch Management</h5>
								</div>
							</div>
							{/* -------------------------------- Body ------------------------------- */}
							{/* ------------------------- Company Selection ------------------------- */}

							<div className="card-body">
								<div className="row">
									<div className="col-md-6 my-2">
										<label className="form-label">
											Company
											<span className="text-danger">*</span>
										</label>

										{isCompaniesLoading ? (
											<div className="form-control d-flex align-items-center">
												<span className="spinner-border spinner-border-sm text-primary me-2" />
												Loading Companies...
											</div>
										) : (
											<select
												className="form-select py-2"
												value={selectedCompanyId ?? ""}
												onChange={(e) => setSelectedCompanyId(e.target.value ? Number(e.target.value) : null)}
											>
												<option value="">Select Company</option>

												{companies.map((company: any) => (
													<option key={company.id} value={company.id}>
														{company.companyName}
													</option>
												))}
											</select>
										)}

										{selectedCompanyId ? (
											""
										) : (
											<div className="text-danger mt-2 ms-1 fs-11 ">Kindly Select a company to view branches.</div>
										)}
									</div>
								</div>
							</div>
							{/* -------------------------------- Body ------------------------------- */}
							{/* --------------------------- choose company --------------------------- */}

							{!selectedCompanyId && (
								<div className="text-center py-5">
									<i
										className="ti ti-building-skyscraper text-muted mb-3 d-block"
										style={{ fontSize: "60px" }}
									/>

									<h5>Select a Company</h5>

									<p className="text-muted mb-0">Choose a company to view and manage branches.</p>
								</div>
							)}
							{/* -------------------------------- choose company ------------------------------- */}
							{/* --------------------------- KPI Cards --------------------------- */}

							{selectedCompanyId && (
								<div className="px-3 pb-3">
									<div className="row">
										<div className="col-lg-4 col-md-6 mb-3">
											<div className="card border">
												<div className="card-body">
													<div className="d-flex justify-content-between align-items-center">
														<div>
															<p className="text-muted mb-1">Total Branches</p>

															<h3 className="mb-0">{branches.length}</h3>
														</div>

														<div className="avatar avatar-lg bg-primary rounded-circle">
															<i className="ti ti-git-branch fs-4 text-white"></i>
														</div>
													</div>
												</div>
											</div>
										</div>

										<div className="col-lg-4 col-md-6 mb-3">
											<div className="card border">
												<div className="card-body">
													<div className="d-flex justify-content-between align-items-center">
														<div>
															<p className="text-muted mb-1">Active Branches</p>

															<h3 className="mb-0 text-success">{activeBranches.length}</h3>
														</div>

														<div className="avatar avatar-lg bg-success rounded-circle">
															<i className="ti ti-circle-check fs-4 text-white"></i>
														</div>
													</div>
												</div>
											</div>
										</div>

										<div className="col-lg-4 col-md-6 mb-3">
											<div className="card border">
												<div className="card-body">
													<div className="d-flex justify-content-between align-items-center">
														<div>
															<p className="text-muted mb-1">Inactive Branches</p>

															<h3 className="mb-0 text-danger">{inactiveBranches.length}</h3>
														</div>

														<div className="avatar avatar-lg bg-danger rounded-circle">
															<i className="ti ti-circle-x fs-4 text-white"></i>
														</div>
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>
							)}
							{/* --------------------------- Search Row --------------------------- */}

							<div className="d-flex justify-content-end ">
								{selectedCompanyId && (
									<div className="row px-3 mb-4">
									<div className=" d-flex gap-3 flex-wrap mb-2 ">
										<div className="position-relative">
												<input
													style={{ minWidth: "200px" }}
													type="text"
											className="form-control py-2"
													placeholder="Search Branch"
													value={search}
													onChange={(e) => setSearch(e.target.value)}
												/>

												<i
											className="ti ti-search position-absolute"
											style={{ right: "12px", top: "12px" }}
												/>
											</div>
										<div className=" mb-2 ">
											<select
													style={{ minWidth: "200px" }}
												className="form-select py-2"
													value={statusFilter}
													onChange={(e) => setStatusFilter(e.target.value)}
												>
													<option value="ALL">All</option>

													<option value="ACTIVE">Active</option>

													<option value="INACTIVE">Inactive</option>
												</select>
											</div>

											<div className=" text-md-end">
												<button
													type="button"
													className="btn btn-lg btn-primary"
													data-bs-toggle="modal"
													data-bs-target="#createBranchModal"
													onClick={resetCreateForm}
												>
													<i className="ti ti-plus me-1"></i>
													Create Branch
												</button>
											</div>
										</div>
									</div>
								)}
								{/* -------------------------------- SSearch Row ------------------------------- */}
							</div>
							{!isLoading && selectedCompanyId && filteredBranches.length === 0 && (
								<div className="text-center py-5">
									<i
										className="ti ti-git-branch-deleted text-muted mb-3 d-block"
										style={{ fontSize: "60px" }}
									/>

									<h5>No Branches Found</h5>

									<p className="text-muted">Get started by creating your first branch.</p>
								</div>
							)}
							{/* -------------------------------- Search Row end ------------------------------- */}
							{/* ------------------------- Branch Accordion ------------------------- */}

							{isLoading && (
								<div className=" d-flex justify-content-center align-items-center gap-3 flex-column py-4">
									<div className="spinner-border text-primary"></div>
									<p>Branches Loading...</p>
								</div>
							)}

							{!isLoading && filteredBranches.length > 0 && (
								<div className="accordion px-3 pb-3" id="branchAccordion">
									{filteredBranches.map((branch) => (
										<div className="accordion-item" key={branch.id}>
											<h2 className="accordion-header rajesh">
												<button
													className="accordion-button collapsed"
													type="button"
													data-bs-toggle="collapse"
													data-bs-target={`#branch-${branch.id}`}
												>
													<div className="d-flex justify-content-between w-100 me-3">
														<div className="d-flex gap-3 justify-content-center align-items-center">
															<strong>{branch.branchName}</strong>

															<div className="badge badge-soft-info ">
																{branch.city}, {branch.state}
															</div>
														</div>

														<span className={`badge ${branch.status === "ACTIVE" ? "bg-success" : "bg-danger"}`}>
															{branch.status}
														</span>
													</div>
												</button>
											</h2>{" "}
											<div id={`branch-${branch.id}`} className="accordion-collapse collapse">
												<div className="accordion-body">
													<div className="row">
														<div className="col-md-6 mb-3">
															<strong>Branch ID :</strong> {branch.id}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Branch Name :</strong> {branch.branchName}
														</div>

														<div className="col-md-6 mb-3">
															<strong>City :</strong> {branch.city}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Phone :</strong> {branch.contactPhone}
														</div>

														<div className="col-md-6 mb-3">
															<strong>State :</strong> {branch.state}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Status :</strong>{" "}
															<span
																className={`badge ${branch.status === "ACTIVE" ? "badge-outline-success" : "badge-outline-danger"}`}
															>
																{branch.status}
															</span>
														</div>

														<div className="col-md-6 mb-3">
															<strong>Address :</strong> {branch.address}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Hospital :</strong> {branch.hospitalName}
														</div>

														<div className="col-md-6 mb-3">
															<strong>Tenant ID :</strong> {branch.tenantId}
														</div>
														<div className="col-md-6 mb-3">
															<strong>Created At :</strong>{" "}
															{branch.createdAt ? dayjs(branch.createdAt).format("DD MMM YYYY hh:mm A") : "-"}
														</div>
													</div>{" "}
													<hr />
													<div className="d-flex justify-content-between gap-2">
														<strong>Actions :</strong>
														<div className="d-flex flex-wrap gap-3">
															<button
																type="button"
																className="btn btn-warning"
																data-bs-toggle="modal"
																data-bs-target="#updateBranchModal"
																onClick={() => {
																	setSelectedBranch(branch);

																	setUpdateFormData({
																		branchName: branch.branchName ?? "",
																		city: branch.city ?? "",
																		state: branch.state ?? "",
																		address: branch.address ?? "",
																		contactPhone: branch.contactPhone ?? "",
																		status: branch.status,
																	});

																	setUpdateErrors({
																		branchName: "",
																		city: "",
																		state: "",
																		address: "",
																		contactPhone: "",
																		status: "",
																	});
																}}
															>
																<i className="ti ti-edit me-1"></i>
																Update
															</button>

															<button
																type="button"
																className="btn btn-danger"
																data-bs-toggle="modal"
																data-bs-target="#deleteBranchModal"
																onClick={() => setBranchToDelete(branch)}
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
							)}
						</div>
					</form>
					{/* End form */}
				</div>
				{/* End Content */}

				{/* -------------------------------- Craete branch Modal ------------------------------- */}
				<div
					className="modal fade"
					id="createBranchModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-primary">
								<h5 className="modal-title text-white">
									<i className="ti ti-plus me-2"></i>
									Create Branch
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
									{/* Branch Name */}

									<div className="col-md-6 mb-3">
										<label className="form-label">
											Branch Name
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.branchName ? "is-invalid" : ""}`}
											value={createFormData.branchName}
											onChange={(e) => handleChange("branchName", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.branchName}</div>
									</div>

									{/* City */}

									<div className="col-md-6 mb-3">
										<label className="form-label">
											City
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.city ? "is-invalid" : ""}`}
											value={createFormData.city}
											onChange={(e) => handleChange("city", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.city}</div>
									</div>

									{/* State */}

									<div className="col-md-6 mb-3">
										<label className="form-label">
											State
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.state ? "is-invalid" : ""}`}
											value={createFormData.state}
											onChange={(e) => handleChange("state", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.state}</div>
									</div>

									{/* Contact Phone */}

									<div className="col-md-6 mb-3">
										<label className="form-label">
											Contact Phone
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${errors.contactPhone ? "is-invalid" : ""}`}
											value={createFormData.contactPhone}
											onChange={(e) => handleChange("contactPhone", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.contactPhone}</div>
									</div>

									{/* Address */}

									<div className="col-12 mb-3">
										<label className="form-label">
											Address
											<span className="text-danger">*</span>
										</label>

										<textarea
											rows={3}
											className={`form-control ${errors.address ? "is-invalid" : ""}`}
											value={createFormData.address}
											onChange={(e) => handleChange("address", e.target.value)}
										/>

										<div className="invalid-feedback">{errors.address}</div>
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-danger" data-bs-dismiss="modal" onClick={resetCreateForm}>
									Cancel
								</button>

								<button
									type="button"
									onClick={() => {
										if (!validateForm()) {
											toast.error("Please fix the validation errors.", {
												toastId: "create-validation-error",
											});

											return;
										}

										createBranchMutation.mutate(createFormData);
									}}
									className="btn btn-primary"
									disabled={createBranchMutation.isPending}
								>
									{createBranchMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Creating...
										</>
									) : (
										"Create Branch"
									)}
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- Craete branch Modal ------------------------------- */}
				{/* -------------------------------- Update branch Modal ------------------------------- */}

				<div
					className="modal fade"
					id="updateBranchModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-warning">
								<h5 className="modal-title">
									<i className="ti ti-edit me-2"></i>
									Update Branch
									<span className="badge bg-dark ms-2">Branch ID #{selectedBranch?.id}</span>
								</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal" onClick={resetUpdateForm} />
							</div>

							<div className="modal-body">
								<div className="row">
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Branch Name
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className="form-control bg-light"
											value={updateFormData.branchName}
											disabled
											readOnly
										/>

										<small className="text-muted">Branch Name cannot be modified after creation.</small>

										<div className="invalid-feedback">{updateErrors.branchName}</div>
									</div>

									<div className="col-md-6 mb-3">
										<label className="form-label">
											City
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.city ? "is-invalid" : ""}`}
											value={updateFormData.city}
											onChange={(e) => handleUpdateChange("city", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.city}</div>
									</div>

									<div className="col-md-6 mb-3">
										<label className="form-label">
											State
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.state ? "is-invalid" : ""}`}
											value={updateFormData.state}
											onChange={(e) => handleUpdateChange("state", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.state}</div>
									</div>

									<div className="col-md-6 mb-3">
										<label className="form-label">
											Contact Phone
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.contactPhone ? "is-invalid" : ""}`}
											value={updateFormData.contactPhone}
											onChange={(e) => handleUpdateChange("contactPhone", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.contactPhone}</div>
									</div>

									<div className="col-12 mb-3">
										<label className="form-label">
											Address
											<span className="text-danger">*</span>
										</label>

										<textarea
											rows={3}
											className={`form-control ${updateErrors.address ? "is-invalid" : ""}`}
											value={updateFormData.address}
											onChange={(e) => handleUpdateChange("address", e.target.value)}
										/>

										<div className="invalid-feedback">{updateErrors.address}</div>
									</div>

									<div className="col-md-6">
										<label className="form-label">Status</label>

										<select
											className="form-select"
											value={updateFormData.status}
											onChange={(e) =>
												setUpdateFormData((prev) => ({
													...prev,
													status: e.target.value as "ACTIVE" | "INACTIVE",
												}))
											}
										>
											<option value="ACTIVE">ACTIVE</option>

											<option value="INACTIVE">INACTIVE</option>
										</select>
									</div>
								</div>{" "}
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-light" data-bs-dismiss="modal" onClick={resetUpdateForm}>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-warning"
									disabled={updateBranchMutation.isPending}
									onClick={() => {
										if (!validateUpdateForm()) {
											toast.error("Please fix the validation errors.", {
												toastId: "update-validation-error",
											});

											return;
										}

										if (!selectedBranch) {
											toast.error("Branch not selected.", {
												toastId: "branch-not-selected",
											});

											return;
										}

										updateBranchMutation.mutate({
											branchId: selectedBranch.id,
											payload: updateFormData,
										});
									}}
								>
									{updateBranchMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Updating...
										</>
									) : (
										<>
											<i className="ti ti-device-floppy me-1"></i>
											Update Branch
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- Update branch Modal ------------------------------- */}
				{/* -------------------------------- deleteBranchModal ------------------------------- */}
				<div
					className="modal fade"
					id="deleteBranchModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-danger">
								<h5 className="modal-title text-white">Delete Branch</h5>

								<button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal" />
							</div>

							<div className="modal-body text-center">
								<i
									className="ti ti-alert-triangle text-danger"
									style={{
										fontSize: "60px",
									}}
								/>

								<h5 className="mt-3">Are you sure?</h5>

								<p className="text-muted mb-0">You are about to deactivate this branch.</p>

								{branchToDelete && (
									<div className="mt-3">
										<strong>{branchToDelete.branchName}</strong>
									</div>
								)}
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-outline-success" data-bs-dismiss="modal">
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-danger"
									disabled={deleteBranchMutation.isPending}
									onClick={() => {
										if (!branchToDelete) return;

										deleteBranchMutation.mutate(branchToDelete.id);
									}}
								>
									{deleteBranchMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Deleting...
										</>
									) : (
										<>
											<i className="ti ti-trash me-1"></i>
											Delete Branch
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* -------------------------------- deleteBranchModal ------------------------------- */}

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

export default BranchManagement;

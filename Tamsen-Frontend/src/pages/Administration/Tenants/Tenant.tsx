import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { useAppSelector } from "../../../core/redux/store";
import { useDebouncedValue } from "../../../hooks/useDebouncedValue";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import Can from "../../../core/rbac/Can";

// Types

export interface response {
	data: Tenant[];
}

export interface SuperAdmin {
	userId: number;
	username: string;
	email: string;
	fullName: string;
	status: string;
	tenantId: number;
	tenantCode: string;
	hospitalName: string;
	createdAt: string;
}

export interface Tenant {
	tenantId: number;
	tenantCode: string;
	hospitalName: string;
	email: string;
	contactPhone: string | null;
	address: string | null;
	clientCode: string;
	status: "ACTIVE" | "INACTIVE";
	primaryBranchName: string | null;
	createdAt: string;
	superAdmin: SuperAdmin | null;
	hasSuperAdmin: boolean;
	id?: number;
}

export interface CreateTenantResponse {
	success: boolean;
	message: string;
	data: TenantCredentials;
}

export interface TenantCredentials {
	tenantId: number;
	tenantCode: string;
	hospitalName: string;
	clientCode: string;
	status: string;
	superAdminUsername: string;
	superAdminPassword: string;
	superAdminRole: string;
	branchId: number;
	branchName: string;
	message: string;
}

const Tenant = () => {
	/* ------------theme ------------- */

	const theme = useAppSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});
	/* ------------------------- getTenants ------------------------------ */

	const {
		data,
		error,
		isError,
		isLoading: istenantsLoading,
	} = useQuery({
		queryKey: ["tenants"],
		queryFn: async () => {
			const response = await api.get<response>("/tenants");
			return response.data;
		},
	});

	/* ------------------------- tenants ------------------------------ */

	const [formData, setFormData] = useState({
		tenantCode: "",
		hospitalName: "",
		primaryBranchName: "",
		email: "",
		contactPhone: "",
		address: "",
	});

	const [errors, setErrors] = useState({
		tenantCode: "",
		hospitalName: "",
		primaryBranchName: "",
		email: "",
		contactPhone: "",
		address: "",
	});

	/* ------------------------------ validateField ----------------------------- */
	const validateField = (field: keyof typeof formData, value: string) => {
		let error = "";

		switch (field) {
			case "tenantCode":
				if (!value.trim()) {
					error = "Tenant Code is required";
				}
				break;

			case "hospitalName":
				if (!value.trim()) {
					error = "Hospital Name is required";
				}
				break;

			case "primaryBranchName":
				if (!value.trim()) {
					error = "Branch Name is required";
				}
				break;

			case "email":
				if (!value.trim()) {
					error = "Email is required";
				} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) {
					error = "Please enter valid email";
				}
				break;

			case "contactPhone":
				if (!value.trim()) {
					error = "Phone Number is required";
				} else if (!/^\d+$/.test(value)) {
					error = "Only numbers allowed";
				}
				break;

			case "address":
				if (!value.trim()) {
					error = "Address is required";
				} else if (value.trim().length < 5) {
					error = "Address must contain at least 5 characters";
				}
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	const [searchTenantId, setSearchTenantId] = useState("");

	const debouncedTenantId = useDebouncedValue(searchTenantId, 700);

	const [statusFilter, setStatusFilter] = useState<"ALL" | "ACTIVE" | "INACTIVE">("ALL");

	const {
		data: singleTenant,
		isLoading: isSingleTenantLoading,
		error: singleTenantError,
	} = useQuery({
		queryKey: ["tenant", debouncedTenantId],
		queryFn: async () => {
			const response = await api.get(`/tenants/${debouncedTenantId}`);

			return response.data;
		},
		enabled: !!debouncedTenantId,
	});

	useEffect(() => {
		if (isError) {
			toast.error(error.message);
		}
	}, [isError, error]);

	useEffect(() => {
		if (singleTenantError) {
			toast.error((singleTenantError as any)?.response?.data?.message || "Tenant Not Found");
		}
	}, [singleTenantError]);

	/* Validation */
	const validateForm = () => {
		const newErrors = {
			tenantCode: "",
			hospitalName: "",
			primaryBranchName: "",
			email: "",
			contactPhone: "",
			address: "",
		};

		let isValid = true;

		if (!formData.tenantCode.trim()) {
			newErrors.tenantCode = "Tenant Code is required";
			isValid = false;
		}

		if (!formData.hospitalName.trim()) {
			newErrors.hospitalName = "Hospital Name is required";
			isValid = false;
		}

		if (!formData.primaryBranchName.trim()) {
			newErrors.primaryBranchName = "Branch Name is required";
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
			newErrors.contactPhone = "Phone Number must contain only numbers";
			isValid = false;
		}

		if (!formData.address.trim()) {
			newErrors.address = "Address is required";
			isValid = false;
		} else if (formData.address.trim().length < 5) {
			newErrors.address = "Address must contain at least 5 characters";
			isValid = false;
		}

		setErrors(newErrors);

		if (!isValid) {
			toast.error("Kindly fix the validation errors!", { toastId: "validation-tenats" });
		}

		return isValid;
	};

	const queryClient = useQueryClient();

	/* Create Tenant */
	const createTenantMutation = useMutation({
		mutationFn: async (payload: typeof formData) => {
			const response = await api.post("tenants", payload);
			return response.data;
		},

		onSuccess: (data) => {
			toast.success(data.message || "Tenant created successfully");

			queryClient.invalidateQueries({
				queryKey: ["tenants"],
			});

			const modal = document.getElementById("createTenantModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}

			setFormData({
				tenantCode: "",
				hospitalName: "",
				primaryBranchName: "",
				email: "",
				contactPhone: "",
				address: "",
			});

			/* -------------------- Super admin credentialsModal  ---------------------- */

			setCreatedTenant(data.data);

			setTimeout(() => {
				const credentialsModal = new (window as any).bootstrap.Modal(document.getElementById("tenantCredentialsModal"));

				credentialsModal.show();
			}, 300);
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Unable to create tenant. Please try again.", {
				toastId: "tenant-failed",
			});
		},
	});

	/* ------------------------------ handleChange ------------------------------ */
	const handleChange = (field: keyof typeof formData, value: string) => {
		setFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateField(field, value);
	};

	const handleCreateTenant = (e: React.FormEvent<HTMLFormElement>) => {
		e.preventDefault();
		if (!validateForm()) return;
		createTenantMutation.mutate(formData);
	};

	/* ------------------------------------ */
	const [createdTenant, setCreatedTenant] = useState<TenantCredentials | null>(null);

	const [showPassword, setShowPassword] = useState(false);

	const copyCredentials = async () => {
		if (!createdTenant) return;

		const text = `Username: ${createdTenant.superAdminUsername}  Password: ${createdTenant.superAdminPassword} ClientCode: ${createdTenant.clientCode}`;

		try {
			if (navigator.clipboard?.writeText) {
				await navigator.clipboard.writeText(text);
			} else {
				const textarea = document.createElement("textarea");
				textarea.value = text;
				textarea.style.position = "fixed";
				textarea.style.opacity = "0";
				document.body.appendChild(textarea);
				textarea.select();
				document.execCommand("copy");
				document.body.removeChild(textarea);
			}

			toast.success("Credentials copied successfully.", { toastId: "Copy-Credentials" });
		} catch {
			toast.error("Unable to copy credentials. Please copy manually.", {
				toastId: "Copy-Credentials-Error",
			});
		}
	};

	/* Sort List */
	const tenants = searchTenantId ? (singleTenant?.data ? [singleTenant.data] : []) : data?.data || [];

	const tenantsToRender = statusFilter === "ALL" ? tenants : tenants.filter((tenant) => tenant.status === statusFilter);

	const totalTenants = tenantsToRender.length ?? 0;

	const activeTenants = tenantsToRender.filter((tenant) => tenant.status === "ACTIVE").length ?? 0;

	const inactiveTenants = tenantsToRender.filter((tenant) => tenant.status === "INACTIVE").length ?? 0;

	const superAdminTenants = tenantsToRender.filter((tenant) => tenant.hasSuperAdmin).length ?? 0;

	/* ------------------Update Tenants ------------------- */

	const [selectedTenant, setSelectedTenant] = useState<Tenant | null>(null);

	const [tenantToDeactivate, setTenantToDeactivate] = useState<Tenant | null>(null);

	const [updateFormData, setUpdateFormData] = useState({
		hospitalName: "",
		email: "",
		contactPhone: "",
		address: "",
		primaryBranchName: "",
		tenantCode: "",
		status: "",
	});

	const [updateErrors, setUpdateErrors] = useState({
		hospitalName: "",
		email: "",
		contactPhone: "",
		address: "",
		primaryBranchName: "",
		status: "",
	});

	const validateUpdateForm = () => {
		const newErrors = {
			hospitalName: "",
			email: "",
			contactPhone: "",
			address: "",
			primaryBranchName: "",
			status: "",
		};

		let isValid = true;

		if (!updateFormData.hospitalName.trim()) {
			newErrors.hospitalName = "Please enter Hospital Name.";
			isValid = false;
		}

		if (!updateFormData.primaryBranchName.trim()) {
			newErrors.primaryBranchName = "Please enter Branch Name.";
			isValid = false;
		}

		if (!updateFormData.email.trim()) {
			newErrors.email = "Please enter Email Address.";
			isValid = false;
		} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(updateFormData.email)) {
			newErrors.email = "Please enter a valid Email Address.";
			isValid = false;
		}

		if (!updateFormData.contactPhone.trim()) {
			newErrors.contactPhone = "Please enter Contact Number.";
			isValid = false;
		} else if (!/^\d+$/.test(updateFormData.contactPhone)) {
			newErrors.contactPhone = "Only numbers are allowed.";
			isValid = false;
		}

		if (!updateFormData.address.trim()) {
			newErrors.address = "Please enter Address.";
			isValid = false;
		} else if (updateFormData.address.trim().length < 5) {
			newErrors.address = "Address must contain at least 5 characters.";
			isValid = false;
		}

		if (!updateFormData.status) {
			newErrors.status = "Please select Status.";
			isValid = false;
		}

		setUpdateErrors(newErrors);

		return isValid;
	};

	useEffect(() => {
		if (selectedTenant) {
			setUpdateFormData({
				hospitalName: selectedTenant.hospitalName || "",

				email: selectedTenant.email || "",

				contactPhone: selectedTenant.contactPhone || "",

				address: selectedTenant.address || "",

				primaryBranchName: selectedTenant.primaryBranchName || "",
				tenantCode: selectedTenant.tenantCode || "",
				status: selectedTenant.status || "",
			});
		}
	}, [selectedTenant]);

	/* Update Tenant Mutation */
	const updateTenantMutation = useMutation({
		mutationFn: async () => {
			const response = await api.put(
				`/tenants/${selectedTenant?.tenantId ? selectedTenant?.tenantId : selectedTenant?.id}`,
				updateFormData
			);

			return response.data;
		},

		onSuccess: () => {
			toast.success("Tenant updated successfully.");

			queryClient.invalidateQueries({
				queryKey: ["tenants"],
			});
			queryClient.invalidateQueries({
				queryKey: ["tenant", debouncedTenantId],
			});

			const modal = document.getElementById("updateTenantModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Unable to update tenant.");
		},
	});

	/* Update Tenants Fun */
	const handleUpdateTenant = () => {
		if (!validateUpdateForm()) {
			toast.error("Please correct the highlighted fields.");

			return;
		}

		updateTenantMutation.mutate();
	};

	/* ----------------- deactivate Tenants ----------------------- */

	const deactivateTenantMutation = useMutation({
		mutationFn: async (tenantId: number) => {
			const response = await api.delete(`/tenants/${tenantId}`);

			return response.data;
		},

		onSuccess: (data) => {
			toast.success(data.message || "Tenant deactivated successfully.");

			queryClient.invalidateQueries({
				queryKey: ["tenants"],
			});

			const modal = document.getElementById("deactivateTenantModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Unable to delete tenant.", { toastId: "tenant-delete" });
		},
	});

	/* ------------handleDeactivateTenant---------------------------- */
	const handleDeactivateTenant = () => {
		if (!tenantToDeactivate) return;

		deactivateTenantMutation.mutate(
			tenantToDeactivate.tenantId ? tenantToDeactivate.tenantId : (tenantToDeactivate.id ?? 0)
		);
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
							<h4 className="mb-1">Administartion</h4>
							<div className="text-end">
								<ol className="breadcrumb m-0 py-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>
									<li className="breadcrumb-item active">Tenant Management </li>
								</ol>
							</div>
						</div>
					</div>
					{/* End Page Header */}
					{/* Start Tabs */}
					<AdminTabs />
					{/* End Tabs */}
					{/* Start form */}
					<form>
						<div className="card  mb-0">
							<div className="card-header d-flex justify-content-between align-items-center flex-wrap gap-3 border-0 pt-4">
								<h5 className="mb-0 d-flex align-items-center mt-3 gap-2">
									<i className="ti ti-building  fs-5"></i>
									Tenant Overview
								</h5>
							</div>
							{/* Tenant Counts */}
							<div className="row mx-3 mt-4">
								<div className="col-lg-3 col-md-6 mb-3">
									<div className="card border-1 shadow-sm">
										<div className="card-body">
											<div className="d-flex justify-content-between align-items-center">
												<div>
													<p className="text-muted mb-1">Total Tenants</p>

													<h3 className="mb-0">{totalTenants}</h3>
												</div>

												<div className="avatar avatar-lg bg-primary rounded-circle">
													<i className="ti ti-building fs-4 text-white"></i>
												</div>
											</div>
										</div>
									</div>
								</div>

								<div className="col-lg-3 col-md-6 mb-3">
									<div className="card border-1 shadow-sm">
										<div className="card-body">
											<div className="d-flex justify-content-between align-items-center">
												<div>
													<p className="text-muted mb-1">Active Tenants</p>

													<h3 className="mb-0 text-success">{activeTenants}</h3>
												</div>

												<div className="avatar avatar-lg bg-success rounded-circle">
													<i className="ti ti-circle-check fs-4 text-white"></i>
												</div>
											</div>
										</div>
									</div>
								</div>

								<div className="col-lg-3 col-md-6 mb-3">
									<div className="card border-1 shadow-sm">
										<div className="card-body">
											<div className="d-flex justify-content-between align-items-center">
												<div>
													<p className="text-muted mb-1">Inactive Tenants</p>

													<h3 className="mb-0 text-danger">{inactiveTenants}</h3>
												</div>

												<div className="avatar avatar-lg bg-danger rounded-circle">
													<i className="ti ti-circle-x fs-4 text-white"></i>
												</div>
											</div>
										</div>
									</div>
								</div>

								<div className="col-lg-3 col-md-6 mb-3">
									<div className="card border-1 shadow-sm">
										<div className="card-body">
											<div className="d-flex justify-content-between align-items-center">
												<div>
													<p className="text-muted mb-1">Super Admin</p>

													<h3 className="mb-0 text-info">{superAdminTenants}</h3>
												</div>

												<div className="avatar avatar-lg bg-info rounded-circle">
													<i className="ti ti-user-star fs-4 text-white"></i>
												</div>
											</div>
										</div>
									</div>
								</div>
							</div>
							{/*--------------------- Tenant Counts end----------------------------- */}
							<div className="card-header d-flex justify-content-end flex-wrap gap-4 border-0 ">
								{/* Create & Search */}
								<div className="d-flex gap-3 flex-wrap">
									{/* Search */}

									<div className="position-relative">
										<input
											type="number"
										className="form-control ps-5 pe-5"
											placeholder="Search Tenant ID"
											value={searchTenantId}
											onChange={(e) => setSearchTenantId(e.target.value)}
										/>

										{/* Search Icon */}
										<i
										className="ti ti-search position-absolute"
										style={{ left: "15px", top: "50%", transform: "translateY(-50%)", fontSize: "18px", color: "var(--gray-500)" }}
										></i>

										{/* Clear Icon */}
										{searchTenantId && (
											<i
											className="ti ti-x position-absolute"
											style={{ right: "15px", top: "50%", transform: "translateY(-50%)", fontSize: "18px", color: "#dc3545", cursor: "pointer" }}
												onClick={() => setSearchTenantId("")}
											></i>
										)}
									</div>

									{/* Search */}
									{/* Select Box start */}
									<select
									className="form-select"
									style={{ width: "150px" }}
										value={statusFilter}
										onChange={(e) => setStatusFilter(e.target.value as "ALL" | "ACTIVE" | "INACTIVE")}
									>
										<option value="ALL">All</option>
										<option value="ACTIVE">Active</option>
										<option value="INACTIVE">Inactive</option>
									</select>
									{/* Select Box end*/}
									<Can action="create" module="administration" fallback={<div></div>} >
											<button
										type="button"
										data-bs-toggle="modal"
										data-bs-target="#createTenantModal"
										className="btn btn-lg btn-primary"
									>
										<i className="ti ti-plus me-1"></i>
										Create Tenant
									</button>
										</Can>
								</div>
							</div>

							{/* Card - Body */}
							<div className="card-body">
								{istenantsLoading || isSingleTenantLoading ? (
									<div className="text-center py-5">
										<div className="spinner-border text-primary" role="status">
											<span className="visually-hidden">Loading...</span>
										</div>

										<h5 className="mt-3 mb-0 fw-normal">Loading tenants...</h5>
									</div>
								) : tenantsToRender.length === 0 ? (
									<div className="text-center py-5">
										<i className="ti ti-building-off text-primary display-1"></i>

										<h5 className="mt-3 mb-2">No Tenant Found</h5>
									</div>
								) : (
									<div className="accordion" id="tenantAccordion">
										{tenantsToRender?.map((tenant) => (
											<div className="accordion-item" key={tenant.tenantId ?? tenant.id}>
												<h2 className="accordion-header rajesh" id={`heading-${tenant.tenantId}`}>
													<button
														className=" accordion-button  collapsed"
														type="button"
														data-bs-toggle="collapse"
														data-bs-target={`#collapse-${tenant.tenantId}`}
													>
														<div className="d-flex justify-content-between w-100 me-3">
															<div className="d-flex gap-3">
																<div className="text-capitalize">{tenant.hospitalName}</div>
																<div>
																	<span
																		className={`badge ${theme === "dark" ? "badge-soft-info" : "badge-soft-info"} `}
																	>
																		Tenant Id : {"   "}
																		{tenant.tenantId ? tenant.tenantId : tenant.id}
																	</span>
																</div>
															</div>

															<span
																style={{ width: "75px" }}
																className={`badge  ${tenant.status === "ACTIVE" ? "bg-success" : "bg-danger"}`}
															>
																{tenant.status}
															</span>
														</div>
													</button>
												</h2>

												<div
													id={`collapse-${tenant.tenantId}`}
													className="accordion-collapse collapse"
													data-bs-parent="#tenantAccordion"
												>
													<div className="accordion-body">
														<div className="row">
															<div className="col-md-6 mb-2">
																<strong>Tenant Code:</strong> {tenant.tenantCode}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Tenant Id:</strong> {tenant.tenantId ? tenant.tenantId : tenant.id}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Hospital Name:</strong> {tenant.hospitalName || "-"}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Branch:</strong> {tenant.primaryBranchName || "-"}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Email:</strong> {tenant.email}
															</div>
															<div className="col-md-6 mb-2">
																<strong>Client Code:</strong> {tenant.clientCode}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Phone:</strong> {tenant.contactPhone || "-"}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Status:</strong>{" "}
																<span
																	className={`badge ms-1   ${tenant.status === "ACTIVE" ? "badge-outline-success" : "badge-outline-danger"}`}
																>
																	{tenant.status}
																</span>
															</div>

															<div className="col-md-6  mb-2">
																<strong>Address:</strong> {tenant.address || "-"}
															</div>

															<div className="col-md-6 mb-2">
																<strong>Created:</strong>{" "}
																<span className="badge  text-dark ">
																	<i className="ti ti-calendar-event me-1"></i>

																	{dayjs(tenant.createdAt).format("DD MMM YYYY hh:mm A")}
																</span>
															</div>

															<hr />

															<div className="col-6">
																<h6>Super Admin</h6>

																{tenant.superAdmin ? (
																	<>
																		<p>
																			<strong>Name:</strong> {tenant.superAdmin.fullName}
																		</p>

																		<p>
																			<strong>Email:</strong> {tenant.superAdmin.email}
																		</p>

																		<p>
																			<strong>Username:</strong> {tenant.superAdmin.username}
																		</p>
																	</>
																) : tenant.hasSuperAdmin ? (
																	<p className="my-4">
																		<strong>SuperAdmin:</strong>{" "}
																		<span className="badge badge-soft-success">Available</span>
																	</p>
																) : (
																	<span className="text-danger">No Super Admin Assigned</span>
																)}
															</div>
															<div className="col-6">
																{/* Edit & Delete */}
																<div className="d-flex  gap-2 justify-content-end">
																	<div className="d-flex justify-content-center align-items-center gap-3">
																		<button
																			type="button"
																			className="btn btn-warning btn-md"
																			data-bs-toggle="modal"
																			data-bs-target="#updateTenantModal"
																			onClick={() => {
																				setSelectedTenant(tenant);
																			}}
																		>
																			<i className="ti ti-edit me-1"></i>
																			Update
																		</button>

																		<button
																			type="button"
																			className="btn btn-danger btn-md"
																			data-bs-toggle="modal"
																			data-bs-target="#deactivateTenantModal"
																			onClick={() => setTenantToDeactivate(tenant)}
																		>
																			<i className="ti ti-trash me-1"></i>
																			Delete
																		</button>
																	</div>
																</div>
																{/* Edit & Delete */}
															</div>
														</div>
													</div>
												</div>
											</div>
										))}
									</div>
								)}
							</div>
							{/* Card - Body */}
						</div>
					</form>
					{/* End form */}
				</div>
				{/* End Content */}

				{/* ----------------------tenant Create Modal start ----------------------------*/}
				<div
					className="modal fade"
					id="createTenantModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<form onSubmit={handleCreateTenant}>
								<div className="modal-header bg-primary text-light">
									<h5 className="modal-title" id="createTenantModalLabel">
										<i className="ti ti-building-hospital me-2"></i>
										Create Tenant
									</h5>

									<button type="button" className="btn-close" data-bs-dismiss="modal"></button>
								</div>

								<div className="modal-body">
									<div className="row">
										<div className="col-md-12 col-lg-4 mb-3">
											<label className="form-label">
												Tenant Code <span className="text-danger ms-1">*</span>
											</label>

											<input
												type="text"
												placeholder="Enter Tenant Code"
												className={`form-control ${errors.tenantCode ? "is-invalid" : ""}`}
												value={formData.tenantCode}
												onChange={(e) => handleChange("tenantCode", e.target.value)}
											/>

											{errors.tenantCode && <div className="invalid-feedback">{errors.tenantCode}</div>}
										</div>

										<div className="col-md-12 col-lg-4 mb-3">
											<label className="form-label">
												Hospital Name<span className="text-danger ms-1">*</span>
											</label>
											<input
												placeholder="Enter Hospital Name"
												type="text"
												className={`form-control ${errors.hospitalName ? "is-invalid" : ""}`}
												value={formData.hospitalName}
												onChange={(e) => handleChange("hospitalName", e.target.value)}
											/>

											{errors.hospitalName && <div className="invalid-feedback">{errors.hospitalName}</div>}
										</div>

										<div className="col-md-12 col-lg-4 mb-3">
											<label className="form-label">
												Branch Name<span className="text-danger ms-1">*</span>
											</label>

											<input
												placeholder="Enter Branch Name"
												type="text"
												className={`form-control ${errors.primaryBranchName ? "is-invalid" : ""}`}
												value={formData.primaryBranchName}
												onChange={(e) => handleChange("primaryBranchName", e.target.value)}
											/>

											{errors.primaryBranchName && <div className="invalid-feedback">{errors.primaryBranchName}</div>}
										</div>

										<div className="col-md-12 col-lg-6 mb-3">
											<label className="form-label">
												Email<span className="text-danger ms-1">*</span>
											</label>

											<input
												placeholder="Enter  Email"
												type="email"
												className={`form-control ${errors.email ? "is-invalid" : ""}`}
												value={formData.email}
												onChange={(e) => handleChange("email", e.target.value)}
											/>

											{errors.email && <div className="invalid-feedback">{errors.email}</div>}
										</div>

										<div className="col-md-12 col-lg-6 mb-3">
											<label className="form-label">
												Contact Phone<span className="text-danger ms-1">*</span>
											</label>

											<input
												placeholder="Enter  Contact Phone"
												type="text"
												className={`form-control ${errors.contactPhone ? "is-invalid" : ""}`}
												value={formData.contactPhone}
												onChange={(e) => handleChange("contactPhone", e.target.value)}
											/>

											{errors.contactPhone && <div className="invalid-feedback">{errors.contactPhone}</div>}
										</div>

										<div className="col-12 mb-3">
											<label className="form-label">
												Address<span className="text-danger ms-1">*</span>
											</label>

											<textarea
												className={`form-control ${errors.address ? "is-invalid" : ""}`}
												rows={3}
												placeholder="Enter Address"
												value={formData.address}
												onChange={(e) => handleChange("address", e.target.value)}
											/>

											{errors.address && <div className="invalid-feedback">{errors.address}</div>}
										</div>
									</div>
								</div>

								<div className="modal-footer">
									<button
										type="button"
										className="btn btn-outline-danger"
										onClick={() => {
											setErrors({
												tenantCode: "",
												hospitalName: "",
												primaryBranchName: "",
												email: "",
												contactPhone: "",
												address: "",
											});
											setFormData({
												tenantCode: "",
												hospitalName: "",
												primaryBranchName: "",
												email: "",
												contactPhone: "",
												address: "",
											});
										}}
										// data-bs-dismiss="modal"
									>
										Reset
									</button>

									<button type="submit" className="btn btn-outline-primary" disabled={createTenantMutation.isPending}>
										{createTenantMutation.isPending ? (
											<>
												<span className="spinner-border spinner-border-sm me-2" />
												Saving...
											</>
										) : (
											<>
												<i className="ti ti-device-floppy me-1"></i>
												Save Tenant
											</>
										)}
									</button>
								</div>
							</form>
						</div>
					</div>
				</div>
				{/*--------------------------------- tenant  Modal create end ------------------- */}

				{/* ------------------------- tenantCredentialsModal start ---------------------------- */}
				<div
					className="modal fade"
					id="tenantCredentialsModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-success text-white">
								<h5 className="modal-title">
									<i className="ti ti-circle-check me-2"></i>
									Tenant Created Successfully
								</h5>
							</div>

							<div className="modal-body">
								<div className="alert alert-warning">
									<i className="ti ti-alert-triangle me-2"></i>
									The password will not be shown again.
								</div>

								<div className="mb-3">
									<label className="form-label">
										<i className="ti ti-user me-1"></i>
										Super Admin Username
									</label>

									<div className="input-group">
										<input
											type={showPassword ? "text" : "password"}
											readOnly
											className="form-control"
											value={createdTenant?.superAdminUsername || ""}
										/>

										<button
											type="button"
											className="btn btn-outline-secondary"
											onClick={() => setShowPassword(!showPassword)}
										>
											<i className={`ti ${showPassword ? "ti-eye-off" : "ti-eye"}`} />
										</button>
									</div>
								</div>

								<div className="mb-3">
									<label className="form-label">
										<i className="ti ti-lock me-1"></i>
										Super Admin Password
									</label>

									<div className="input-group">
										<input
											type={showPassword ? "text" : "password"}
											readOnly
											className="form-control"
											value={createdTenant?.superAdminPassword || ""}
										/>

										<button
											type="button"
											className="btn btn-outline-secondary"
											onClick={() => setShowPassword(!showPassword)}
										>
											<i className={`ti ${showPassword ? "ti-eye-off" : "ti-eye"}`} />
										</button>
									</div>
								</div>

								{/* Client Code */}
								<div className="mb-3">
									<label className="form-label">
										<i className="ti ti-hash me-1"></i>
										Client Code
									</label>

									<div className="input-group">
										<input
											type={showPassword ? "text" : "password"}
											readOnly
											className="form-control"
											value={createdTenant?.clientCode || ""}
										/>

										<button
											type="button"
											className="btn btn-outline-secondary"
											onClick={() => setShowPassword(!showPassword)}
										>
											<i className={`ti ${showPassword ? "ti-eye-off" : "ti-eye"}`} />
										</button>
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-primary" onClick={copyCredentials}>
									<i className="ti ti-copy me-1"></i>
									Copy Credentials
								</button>

								<button type="button" className="btn btn-success" data-bs-dismiss="modal">
									<i className="ti ti-check me-1"></i>
									Done
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* ------------------------- tenantCredentialsModal ---------------------------- */}

				{/* ----------------------Update tenant Modal------------------------------ */}
				<div
					className="modal fade"
					id="updateTenantModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-warning">
								<h5 className="modal-title text-white">
									<i className="ti ti-edit me-2"></i>
									Update Tenant
									<span className="badge bg-primary ms-2">
										Tenant ID #{selectedTenant?.tenantId ? selectedTenant?.tenantId : selectedTenant?.id}
									</span>
								</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal"></button>
							</div>

							<div className="modal-body">
								<div className="row">
									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label ">Tenant Code</label>

										<input
											style={{ cursor: "not-allowed" }}
											type="text"
											disabled
											className="form-control"
											value={updateFormData.tenantCode}
											readOnly
										/>
									</div>

									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label">Hospital Name</label>

										<input
											type="text"
											className={`form-control ${updateErrors.hospitalName ? "is-invalid" : ""}`}
											value={updateFormData.hospitalName}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													hospitalName: e.target.value,
												});

												setUpdateErrors((prev) => ({
													...prev,
													hospitalName: "",
												}));
											}}
										/>

										{updateErrors.hospitalName && <div className="invalid-feedback">{updateErrors.hospitalName}</div>}
									</div>

									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label">Branch Name</label>

										<input
											type="text"
											className={`form-control ${updateErrors.primaryBranchName ? "is-invalid" : ""}`}
											value={updateFormData.primaryBranchName}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													primaryBranchName: e.target.value,
												});

												setUpdateErrors((prev) => ({
													...prev,
													primaryBranchName: "",
												}));
											}}
										/>

										{updateErrors.primaryBranchName && (
											<div className="invalid-feedback">{updateErrors.primaryBranchName}</div>
										)}
									</div>

									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label">Email</label>

										<input
											type="email"
											className={`form-control ${updateErrors.email ? "is-invalid" : ""}`}
											value={updateFormData.email}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													email: e.target.value,
												});

												setUpdateErrors((prev) => ({
													...prev,
													email: "",
												}));
											}}
										/>

										{updateErrors.email && <div className="invalid-feedback">{updateErrors.email}</div>}
									</div>

									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label">Contact Number</label>

										<input
											type="text"
											className={`form-control ${updateErrors.contactPhone ? "is-invalid" : ""}`}
											value={updateFormData.contactPhone}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													contactPhone: e.target.value,
												});

												setUpdateErrors((prev) => ({
													...prev,
													contactPhone: "",
												}));
											}}
										/>

										{updateErrors.contactPhone && <div className="invalid-feedback">{updateErrors.contactPhone}</div>}
									</div>

									<div className="col-md-12 col-lg-4 mb-3">
										<label className="form-label">Status</label>

										<select
											className={`form-select ${updateErrors.status ? "is-invalid" : ""}`}
											value={updateFormData.status}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													status: e.target.value as "ACTIVE" | "INACTIVE",
												});

												setUpdateErrors((prev) => ({
													...prev,
													status: "",
												}));
											}}
										>
											<option value="">Select Status</option>
											<option value="ACTIVE">ACTIVE</option>
											<option value="INACTIVE">INACTIVE</option>
										</select>

										{updateErrors.status && <div className="invalid-feedback">{updateErrors.status}</div>}
									</div>

									<div className="col-12 mb-3">
										<label className="form-label">Address</label>

										<textarea
											className={`form-control ${updateErrors.address ? "is-invalid" : ""}`}
											rows={3}
											value={updateFormData.address}
											onChange={(e) => {
												setUpdateFormData({
													...updateFormData,
													address: e.target.value,
												});

												setUpdateErrors((prev) => ({
													...prev,
													address: "",
												}));
											}}
										/>

										{updateErrors.address && <div className="invalid-feedback">{updateErrors.address}</div>}
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-outline-danger" data-bs-dismiss="modal">
									<i className="ti ti-x me-1"></i>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-outline-primary"
									onClick={handleUpdateTenant}
									disabled={updateTenantMutation.isPending}
								>
									<i className="ti ti-device-floppy me-1"></i>

									{updateTenantMutation.isPending ? "Updating..." : "Update Tenant"}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* --------------------------- Update Tenant Modal end------------------------- */}
				{/* --------------------------- delete Tenant Modal start------------------------- */}
				<div
					className="modal fade"
					id="deactivateTenantModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-danger text-white">
								<h5 className="modal-title mb-0">
									<i className="ti ti-alert-triangle me-2"></i>
									<span className="">Delete Tenant</span>{" "}
									<span className=" bg-primary ms-2 badge">
										Tenant Id : #
										{tenantToDeactivate?.tenantId ? tenantToDeactivate?.tenantId : (tenantToDeactivate?.id ?? 0)}
									</span>
								</h5>

								<button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
							</div>

							<div className="modal-body text-center">
								<div className="mb-4">
									<div
										className="rounded-circle bg-danger-subtle d-inline-flex align-items-center justify-content-center"
										style={{
											width: "90px",
											height: "90px",
										}}
									>
										<i className="ti ti-alert-triangle text-danger fs-1"></i>
									</div>
								</div>

								<h3>Are you sure to delete?</h3>

								<p className="text-muted">You are about to delete :</p>

								<h5 className="text-capitalize">{tenantToDeactivate?.hospitalName}</h5>

								<div className="alert alert-warning mt-4 text-start">
									<i className="ti ti-info-circle me-2"></i>
									All users under this tenant will lose access immediately.
								</div>
							</div>

							<div className="modal-footer justify-content-center">
								<button type="button" className="btn btn-outline-success" data-bs-dismiss="modal">
									<i className="ti ti-x me-1"></i>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-danger"
									onClick={handleDeactivateTenant}
									disabled={deactivateTenantMutation.isPending}
								>
									<i className="ti ti-trash me-1"></i>

									{deactivateTenantMutation.isPending ? "Deactivating..." : "Delete"}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* --------------------------- delete Tenant Modal end------------------------- */}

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

export default Tenant;

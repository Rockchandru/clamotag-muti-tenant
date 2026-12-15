import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import CommonSelect from "../../../components/common-select/commonSelect";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import { COUNTRY_OPTIONS } from "./RegionsList";
import Can from "../../../core/rbac/Can";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";
import "./RegionManagement.scss";

/* ----------------- Types ------------------------- */

export interface Region {
	id: number;
	regionCode: string;
	regionName: string;
	description: string | null;
	status: "ACTIVE" | "INACTIVE";
	tenantId: number;
	tenantCode?: string;
	hospitalName?: string;
	createdAt?: string;
}

export interface RegionResponse {
	success: boolean;
	message: string;
	data: Region[];
}

export interface CreateRegionPayload {
	regionCode: string;
	regionName: string;
	description: string;
}

export interface UpdateRegionPayload {
	regionName: string;
	description: string;
	status: "ACTIVE" | "INACTIVE";
}
/* ----------------- Types ------------------------- */

const RegionManagement = () => {
	/* ------------------------- GetRegion --------------------------- */

	const { tenantId, tenants, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

	const {
		data,
		isLoading: isRegionsLoading,
		error: regionError,
	} = useQuery<RegionResponse>({
		queryKey: ["regions", tenantId],

		queryFn: async () => {
			if (isMasterAdmin && !tenantId) {
				const responses = await Promise.all(
					tenants.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/regions`)),
				);
				return { data: responses.flatMap((response) => response.data?.data ?? []) } as RegionResponse;
			}
			const response = await api.get(`/tenants/${tenantId}/regions`);

			return response.data;
		},

		enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
	});
	useEffect(() => {
		if (!regionError) return;

		if (regionError instanceof Error) {
			toast.error(regionError.message, {
				toastId: "region-load-error",
			});
			return;
		}

		toast.error("Failed to load regions. Please try again.", {
			toastId: "region-load-error",
		});
	}, [regionError]);

	/* Filters & Search */

	// eslint-disable-next-line react-hooks/exhaustive-deps
	const regions = data?.data ?? [];

	const activeRegions = regions.filter((region) => region.status === "ACTIVE");

	const inactiveRegions = regions.filter((region) => region.status === "INACTIVE");

	const [search, setSearch] = useState("");

	const [statusFilter, setStatusFilter] = useState("ALL");

	/* ------------------- Sort & Filter & search ---------------------------- */
	const filteredRegions = useMemo(() => {
		return regions
			.filter((region) => {
				const matchesSearch =
					region.regionName.toLowerCase().includes(search.trim().toLowerCase()) ||
					region.regionCode.toLowerCase().includes(search.trim().toLowerCase());

				const matchesStatus = statusFilter === "ALL" ? true : region.status === statusFilter;

				return matchesSearch && matchesStatus;
			})
			.sort((a, b) => b.id - a.id);
	}, [regions, search, statusFilter]);

	/* ------------------------------ create Regions State ------------------------------ */
	const [formData, setFormData] = useState({
		regionCode: "",
		regionName: "",
		description: "",
	});

	const [errors, setErrors] = useState({
		regionCode: "",
		regionName: "",
		description: "",
	});

	/* ------------------------------ updateRegion ------------------------------ */
	const [selectedRegion, setSelectedRegion] = useState<Region | null>(null);

	const [updateFormData, setUpdateFormData] = useState<UpdateRegionPayload>({
		regionName: "",
		description: "",
		status: "ACTIVE",
	});

	const [updateErrors, setUpdateErrors] = useState({
		regionName: "",
		description: "",
		status: "",
	});

	/* ----------------------------- regionToDelete ----------------------------- */

	const [regionToDelete, setRegionToDelete] = useState<Region | null>(null);

	/* ----------------------------- form Validation ---------------------------- */

	const validateForm = () => {
		const newErrors = {
			regionCode: "",
			regionName: "",
			description: "",
		};

		let isValid = true;

		if (!formData.regionCode.trim()) {
			newErrors.regionCode = "Region Code is required";
			isValid = false;
		}

		if (!formData.regionName.trim()) {
			newErrors.regionName = "Region Name is required";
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
			toast.error("Please fix validation errors.", { toastId: "region-validation-error" });
		}

		return isValid;
	};
	/* --------------------------- validateUpdateField -------------------------- */
	const validateUpdateField = (field: keyof UpdateRegionPayload, value: string) => {
		let error = "";

		switch (field) {
			case "regionName":
				if (!value.trim()) {
					error = "Region Name is required";
				}
				break;

			case "description":
				if (!value.trim()) {
					error = "Description is required";
				} else if (value.trim().length < 5) {
					error = "Description must be at least 5 characters";
				}
				break;
		}

		setUpdateErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* ------------------------- create RegionMutation funtion ------------------------- */

	const queryClient = useQueryClient();

	const createRegionMutation = useMutation({
		mutationFn: async (payload: CreateRegionPayload) => {
			const response = await api.post(`/tenants/${tenantId}/regions`, payload);

			return response.data;
		},

		onSuccess: (data) => {
			toast.success(data?.message || "Region created successfully.", { toastId: "regionCreateSuccess" });

			queryClient.invalidateQueries({
				queryKey: ["regions", tenantId],
			});

			setFormData({
				regionCode: "",
				regionName: "",
				description: "",
			});

			const modal = document.getElementById("createRegionModal");

			if (modal) {
				const bootstrapModal = (window as any).bootstrap.Modal.getInstance(modal);

				bootstrapModal?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Failed to create region.", { toastId: "create-region-eror" });
		},
	});

	/* -------------------------- updateRegionMutation -------------------------- */
	const updateRegionMutation = useMutation({
		mutationFn: async ({ regionId, payload }: { regionId: number; payload: UpdateRegionPayload }) => {
			const response = await api.put(`/tenants/${tenantId}/regions/${regionId}`, payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: "update-region-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["regions", tenantId],
			});

			const modalElement = document.getElementById("updateRegionModal");

			if (modalElement) {
				const modal = (window as any).bootstrap?.Modal.getInstance(modalElement);

				modal?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to update region", {
				toastId: "update-region-error",
			});
		},
	});

	/* ------------------------------ Handle Submit ----------------------------- */
	const handleCreateRegion = () => {
		if (!validateForm()) return;

		createRegionMutation.mutate(formData);
	};

	/* --------------------------- handleUpdateChange --------------------------- */

	const handleUpdateChange = (field: keyof UpdateRegionPayload, value: string) => {
		setUpdateFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateUpdateField(field, value);
	};

	const validateUpdateForm = () => {
		const newErrors = {
			regionName: "",
			description: "",
			status: "",
		};

		let isValid = true;

		if (!updateFormData.regionName.trim()) {
			newErrors.regionName = "Region Name is required";
			isValid = false;
		}

		if (!updateFormData.description.trim()) {
			newErrors.description = "Description is required";
			isValid = false;
		} else if (updateFormData.description.trim().length < 5) {
			newErrors.description = "Description must be at least 5 characters";
			isValid = false;
		}

		setUpdateErrors(newErrors);

		if (!isValid) {
			toast.error("Please fix validation errors.", {
				toastId: "update-region-validation",
			});
		}

		return isValid;
	};

	/* -------------------------- deleteRegionMutation -------------------------- */
	const deleteRegionMutation = useMutation({
		mutationFn: async (regionId: number) => {
			const response = await api.delete(`/tenants/${tenantId}/regions/${regionId}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message || "Region deleted successfully.", {
				toastId: "delete-region-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["regions", tenantId],
			});

			setRegionToDelete(null);

			const modal = document.getElementById("deleteRegionModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap?.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			if (error.response?.status === 409) {
				toast.error("Region still has active companies linked.", {
					toastId: "region-company-linked",
				});

				return;
			}

			toast.error(error.response?.data?.message ?? "Failed to delete region.", {
				toastId: "delete-region-error",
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
									<li className="breadcrumb-item active">Region Management</li>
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
							<div className="card-header border-0 pb-1">
								<div className="d-flex mt-3 align-items-center">
									<i className="ti ti-world me-2 fs-5" />
									<h5 className="mb-0">Region Overview</h5>
								</div>
							</div>
							{isRegionsLoading ? (
								<div
									className="card-body d-flex justify-content-center align-items-center"
									style={{ minHeight: "300px" }}
								>
									<div className="text-center">
										<div className="spinner-border text-primary mb-3" role="status" />
										<h5 className="fw-normal">Loading Regions...</h5>
									</div>
								</div>
							) : (
								<div className="card-body">
									{/*------------------- KPI Cards ------------------- */}
									<div className="">
										<div className="row">
											<div className="col-lg-4 col-md-6 mb-3">
											<div className="card border">
													<div className="card-body">
														<div className="d-flex justify-content-between">
															<div>
																<p className="text-muted mb-1">Total Regions</p>

																<h3 className="">{regions.length}</h3>
															</div>

															<i className="ti ti-world fs-1 text-primary"></i>
														</div>
													</div>
												</div>
											</div>

											<div className="col-lg-4 col-md-6 mb-3">
											<div className="card border">
													<div className="card-body">
														<div className="d-flex justify-content-between">
															<div>
																<p className="text-muted mb-1">Active Regions</p>

																<h3 className="text-success">{activeRegions.length}</h3>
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
																<p className="text-muted mb-1">Inactive Regions</p>

																<h3 className="text-danger">{inactiveRegions.length}</h3>
															</div>

															<i className="ti ti-circle-x fs-1 text-danger"></i>
														</div>
													</div>
												</div>
											</div>
										</div>
									</div>
									{/*------------------- KPI Cards ------------------- */}
									{/* ------------------- search---------------- */}
									<div className="region-toolbar mb-4">
										<div className="position-relative region-toolbar__search">
												<input
													type="text"
													className="form-control"
													placeholder="Search Region"
													value={search}
													onChange={(e) => setSearch(e.target.value)}
												/>

												<i
													className="ti ti-search position-absolute"
													style={{ right: "12px", top: "12px" }}
												/>
											</div>

											<select
												className="form-select region-toolbar__status"
												value={statusFilter}
												onChange={(e) => setStatusFilter(e.target.value)}
											>
												<option value="ALL">All</option>

												<option value="ACTIVE">Active</option>

												<option value="INACTIVE">Inactive</option>
											</select>

											<Can action="create" module="administration">
												<button
													type="button"
													className="btn btn-primary region-toolbar__create"
													data-bs-toggle="modal"
													data-bs-target="#createRegionModal"
												>
													<i className="ti ti-plus me-1"></i>
													Create Region
												</button>
											</Can>
									</div>
									{/* ------------------- search---------------- */}

									{/* ----------------------- Accordion ---------------------------- */}
									<div className="accordion" id="regionAccordion">
										{filteredRegions.length === 0 ? (
											<div className="card border-0 shadow-sm">
												<div className="card-body text-center py-5">
													<i className="ti ti-world-off fs-1 text-muted"></i>

													<h5 className="mt-3">No Regions Found</h5>
												</div>
											</div>
										) : (
											filteredRegions.map((region) => (
												<div className="accordion-item" key={region.id}>
													<h2 className="accordion-header rajesh">
														<button
															className="accordion-button collapsed "
															type="button"
															data-bs-toggle="collapse"
															data-bs-target={`#region-${region.id}`}
														>
															<div className="d-flex justify-content-between w-100 me-3">
																<div className="d-flex gap-3 justify-content-center align-items-center">
																	<strong>{region.regionName}</strong>

																	<div className="badge badge-soft-info">{region.regionCode}</div>
																</div>

																<span
																	style={{ width: "80px" }}
																	className={`badge ${region.status === "ACTIVE" ? "bg-success" : "bg-danger"}`}
																>
																	{region.status}
																</span>
															</div>
														</button>
													</h2>
													<div id={`region-${region.id}`} className="accordion-collapse collapse">
														<div className="accordion-body">
															<div className="row">
																<div className="col-md-6 mb-3">
																	<strong>Region ID :</strong> {region.id}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Tenant ID :</strong> {region.tenantId}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Region Code :</strong> {region.regionCode}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Region Name :</strong> {region.regionName}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Tenant Code :</strong> {region.tenantCode ?? "-"}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Hospital Name :</strong> {region.hospitalName ?? "-"}
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Status :</strong>{" "}
																	<span
																		className={`badge ${region.status === "ACTIVE" ? "badge-outline-success" : "badge-outline-danger"}`}
																	>
																		{region.status}
																	</span>
																</div>

																<div className="col-md-6 mb-3">
																	<strong>Created At :</strong>{" "}
																	{region.createdAt ? dayjs(region.createdAt).format("DD MMM YYYY hh:mm A") : "-"}
																</div>

																<div className="col-12 mb-3">
																	<strong>Description :</strong> {region.description || "-"}
																</div>

																<hr />

																<div className="d-flex justify-content-between gap-2">
																	<strong>Actions :</strong>
																	<div className="d-flex gap-3">
																		<button
																			type="button"
																			className="btn btn-warning"
																			data-bs-toggle="modal"
																			data-bs-target="#updateRegionModal"
																			onClick={() => {
																				setSelectedRegion(region);

																				setUpdateFormData({
																					regionName: region.regionName,
																					description: region.description ?? "",
																					status: region.status,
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
																			data-bs-target="#deleteRegionModal"
																			onClick={() => setRegionToDelete(region)}
																		>
																			<i className="ti ti-trash me-1"></i>
																			Delete
																		</button>
																	</div>
																</div>
															</div>
														</div>
													</div>
												</div>
											))
										)}
									</div>
									{/* ----------------------- Accordion ---------------------------- */}
								</div>
							)}
						</div>
					</form>
					{/* End form */}
				</div>
				{/* End Content */}
				{/* ---------------------------- createRegionModal --------------------------- */}
				<div
					className="modal fade"
					id="createRegionModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-primary text-white">
								<h5 className="modal-title">
									<i className="ti ti-world-plus me-2"></i>
									Create Region
								</h5>

								<button
									onClick={() => {
										setFormData({
											regionCode: "",
											regionName: "",
											description: "",
										});

										setErrors({
											regionCode: "",
											regionName: "",
											description: "",
										});
									}}
									type="button"
									className="btn-close btn-close-white"
									data-bs-dismiss="modal"
								/>
							</div>

							<div className="modal-body">
								<div className="row">
									<div className="col-md-12 mb-3">
										<label className="form-label">
											Region Code <span className="text-danger">*</span>
										</label>
										<CommonSelect
											key={formData.regionCode || "empty"}
											className={errors.regionCode ? "is-invalid" : ""}
											placeholder="Select Region Code"
											options={COUNTRY_OPTIONS.map((country) => ({
												value: country.code,
												label: `${country.name} (${country.code})`,
											}))}
											defaultValue={
												formData.regionCode
													? {
															value: formData.regionCode,
															label: `${formData.regionName} (${formData.regionCode})`,
														}
													: undefined
											}
											onChange={(option) => {
												const selected = COUNTRY_OPTIONS.find((country) => country.code === option?.value);

												setFormData({
													...formData,
													regionCode: selected?.code || "",
													regionName: selected?.name || "",
												});
											}}
										/>

										{errors.regionCode && <div className="invalid-feedback d-block">{errors.regionCode}</div>}
									</div>

									<div className="col-12">
										<label className="form-label">
											Description <span className="text-danger">*</span>
										</label>

										<textarea
											className={`form-control ${errors.description ? "is-invalid" : ""}`}
											rows={3}
											value={formData.description}
											onChange={(e) => {
												const value = e.target.value;

												setFormData({
													...formData,
													description: value,
												});

												if (!value.trim()) {
													setErrors((prev) => ({
														...prev,
														description: "Description is required",
													}));
												} else if (value.trim().length < 5) {
													setErrors((prev) => ({
														...prev,
														description: "Description must be at least 5 characters",
													}));
												} else {
													setErrors((prev) => ({
														...prev,
														description: "",
													}));
												}
											}}
										/>

										{errors.description && <div className="invalid-feedback">{errors.description}</div>}
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button
									onClick={() => {
										setFormData({
											regionCode: "",
											regionName: "",
											description: "",
										});

										setErrors({
											regionCode: "",
											regionName: "",
											description: "",
										});
									}}
									type="button"
									className="btn btn-danger"
									// data-bs-dismiss="modal"
								>
									Reset
								</button>

								<button
									type="button"
									className="btn btn-primary"
									onClick={handleCreateRegion}
									disabled={createRegionMutation.isPending}
								>
									{createRegionMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" />
											Creating...
										</>
									) : (
										<>
											<i className="ti ti-device-floppy me-1"></i>
											Create Region
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* ------------------------------- updateModal ------------------------------ */}
				<div
					className="modal fade"
					id="updateRegionModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-lg modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-warning">
								<h5 className="modal-title">
									<i className="ti ti-edit me-2"></i>
									Update Region
									<span className="badge bg-primary ms-2">Region ID #{selectedRegion?.id}</span>
								</h5>

								<button
									type="button"
									className="btn-close"
									data-bs-dismiss="modal"
									onClick={() => {
										setSelectedRegion(null);

										setUpdateFormData({
											regionName: "",
											description: "",
											status: "ACTIVE",
										});

										setUpdateErrors({
											regionName: "",
											description: "",
											status: "",
										});
									}}
								/>
							</div>

							<div className="modal-body">
								<div className="row">
									{/* Region Name */}
									<div className="col-md-6 mb-3">
										<label className="form-label">
											Region Name
											<span className="text-danger">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${updateErrors.regionName ? "is-invalid" : ""}`}
											value={updateFormData.regionName}
											onChange={(e) => handleUpdateChange("regionName", e.target.value)}
										/>

										{updateErrors.regionName && <div className="invalid-feedback">{updateErrors.regionName}</div>}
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

									{/* Description */}
									<div className="col-12 mb-3">
										<label className="form-label">
											Description
											<span className="text-danger">*</span>
										</label>

										<textarea
											rows={4}
											className={`form-control ${updateErrors.description ? "is-invalid" : ""}`}
											value={updateFormData.description}
											onChange={(e) => handleUpdateChange("description", e.target.value)}
										/>

										{updateErrors.description && <div className="invalid-feedback">{updateErrors.description}</div>}
									</div>

									{/* Read Only Region Code */}
									<div className="col-md-6">
										<label className="form-label">Region Code</label>

										<input
											style={{ cursor: "not-allowed" }}
											disabled
											type="text"
											className="form-control"
											value={selectedRegion?.regionCode ?? ""}
											readOnly
										/>
										<small className="text-muted fs-11 ms-1">
											The region code is permanent and cannot be modified after creation.
										</small>
									</div>
								</div>
							</div>

							<div className="modal-footer">
								<button
									type="button"
									className="btn btn-danger"
									data-bs-dismiss="modal"
									onClick={() => {
										setSelectedRegion(null);

										setUpdateFormData({
											regionName: "",
											description: "",
											status: "ACTIVE",
										});

										setUpdateErrors({
											regionName: "",
											description: "",
											status: "",
										});
									}}
								>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-warning"
									onClick={() => {
										if (!validateUpdateForm()) return;

										if (!selectedRegion) {
											toast.error("Region not found");
											return;
										}

										updateRegionMutation.mutate({
											regionId: selectedRegion.id,
											payload: updateFormData,
										});
									}}
									disabled={updateRegionMutation.isPending}
								>
									{updateRegionMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Updating...
										</>
									) : (
										<>
											<i className="ti ti-device-floppy me-1"></i>
											Update Region
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* ------------------------------- deleteModal ------------------------------ */}
				<div
					className="modal fade"
					id="deleteRegionModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-danger text-white">
								<h5 className="modal-title">
									<i className="ti ti-trash me-2"></i>
									Delete Region
									<span className="badge bg-dark ms-2">Region ID #{regionToDelete?.id}</span>
								</h5>
							</div>

							<div className="modal-body">
								<div className="alert alert-danger">
									<i className="ti ti-alert-triangle me-2"></i>
									Are you sure you want to delete this region?
								</div>

								<div className="border rounded p-3">
									<p>
										<strong>Region Name :</strong> {regionToDelete?.regionName}
									</p>

									<p>
										<strong>Region Code :</strong> {regionToDelete?.regionCode}
									</p>
								</div>

								<div className="mt-3 text-danger small">Region cannot be deleted if active companies are linked.</div>
							</div>

							<div className="modal-footer">
								<button
									type="button"
									className="btn btn-outline-success"
									data-bs-dismiss="modal"
									onClick={() => setRegionToDelete(null)}
								>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-danger"
									disabled={deleteRegionMutation.isPending}
									onClick={() => {
										if (!regionToDelete) return;

										deleteRegionMutation.mutate(regionToDelete.id);
									}}
								>
									{deleteRegionMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2"></span>
											Deleting...
										</>
									) : (
										<>
											<i className="ti ti-trash me-1"></i>
											Delete Region
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* ------------------------------- deleteModalEnd ------------------------------ */}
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

export default RegionManagement;

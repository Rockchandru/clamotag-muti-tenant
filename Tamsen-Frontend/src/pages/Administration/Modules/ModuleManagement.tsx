import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { MODULE } from "../../../core/rbac/modules";
import { useModuleAccess } from "../../../core/rbac/useModuleAccess";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";

/* ---------------------------------- types --------------------------------- */
export interface Module {
	id: number;
	module_name: string;
	description: string;
}

export interface ModuleResponse {
	success: boolean;
	message?: string;
	data: Module[];
}

export interface CreateModulePayload {
	description: string;
}

export interface ModuleErrors {
	description: string;
}

/* ---------------------------------- types --------------------------------- */

/* ------------------------------- Getallmodules ------------------------------- */
const ModuleManagement = () => {
	// RBAC-009: gate lifecycle actions by authenticated RBAC permissions,
	// not a hard-coded boolean.
	const access = useModuleAccess();
	const canCreate = access.canCreate(MODULE.ADMINISTRATION);
	const canEdit = access.canEdit(MODULE.ADMINISTRATION);
	const canDelete = access.canDelete(MODULE.ADMINISTRATION);
	const isRajesh = canCreate || canEdit || canDelete;

	const { data, isLoading, isError } = useQuery<ModuleResponse>({
		queryKey: ["modules"],

		queryFn: async () => {
			const response = await api.get("/module/allmodules");

			return response.data;
		},
	});

	useEffect(() => {
		if (isError) {
			toast.error("Failed to load modules.", {
				toastId: "module-fetch-error",
			});
		}
	}, [isError]);

	const modules = useMemo(() => data?.data ?? [], [data]);

	/* --------------------------------- Search --------------------------------- */
	const [search, setSearch] = useState("");

	const filteredModules = useMemo(() => {
		return modules.filter(
			(module) =>
				module.description.toLowerCase().includes(search.trim().toLowerCase()) ||
				module.module_name.toLowerCase().includes(search.trim().toLowerCase())
		);
	}, [modules, search]);
	/* ---------------------------- Create Form State --------------------------- */
	const [formData, setFormData] = useState<CreateModulePayload>({
		description: "",
	});

	const [errors, setErrors] = useState<ModuleErrors>({
		description: "",
	});

	/* ------------------------------ editFormData ------------------------------ */
	const [selectedModule, setSelectedModule] = useState<Module | null>(null);

	const [editFormData, setEditFormData] = useState<CreateModulePayload>({
		description: "",
	});

	const [editErrors, setEditErrors] = useState<ModuleErrors>({
		description: "",
	});

	/* ------------------------------ delete module ----------------------------- */
	const [moduleToDelete, setModuleToDelete] = useState<Module | null>(null);

	/* ------------------------------ validateField ----------------------------- */
	const validateField = (field: keyof CreateModulePayload, value: string) => {
		let error = "";

		switch (field) {
			case "description":
				if (!value.trim()) {
					error = "Module name is required";
				} else if (value.trim().length < 3) {
					error = "Module name  must be at least 3 characters";
				}
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* ------------------------------ handleChange ------------------------------ */
	const handleChange = (field: keyof CreateModulePayload, value: string) => {
		setFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateField(field, value);
	};

	/* ------------------------------ Validate Form ----------------------------- */
	const validateForm = () => {
		const newErrors = {
			description: "",
		};

		let isValid = true;

		if (!formData.description.trim()) {
			newErrors.description = "Module name is required";
			isValid = false;
		} else if (formData.description.trim().length < 3) {
			newErrors.description = "Module name must be at least 3 characters";

			isValid = false;
		}

		setErrors(newErrors);

		if (!isValid) {
			toast.error("Please fix validation errors.", {
				toastId: "module-validation",
			});
		}

		return isValid;
	};

	/* ----------------------------- Edit Validation ---------------------------- */
	const validateEditForm = () => {
		const newErrors = {
			description: "",
		};

		let isValid = true;

		if (!editFormData.description.trim()) {
			newErrors.description = "Module name is required";
			isValid = false;
		} else if (editFormData.description.trim().length < 3) {
			newErrors.description = "Module name must be at least 3 characters";
			isValid = false;
		}

		setEditErrors(newErrors);

		if (!isValid) {
			toast.error("Please fix validation errors.", {
				toastId: "module-update-validation",
			});
		}

		return isValid;
	};

	const validateEditField = (field: keyof CreateModulePayload, value: string) => {
		let error = "";

		switch (field) {
			case "description":
				if (!value.trim()) {
					error = "Module name is required";
				} else if (value.trim().length < 3) {
					error = "Module name must be at least 3 characters";
				}
				break;
		}

		setEditErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};
	const handleEditChange = (field: keyof CreateModulePayload, value: string) => {
		setEditFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		validateEditField(field, value);
	};

	/* -------------------------- createModuleMutation -------------------------- */
	const queryClient = useQueryClient();

	const createModuleMutation = useMutation({
		mutationFn: async (payload: CreateModulePayload) => {
			const response = await api.post("/module/add-module", payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Module created successfully", {
				toastId: "create-module-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["modules"],
			});

			resetCreateForm();

			const modal = document.getElementById("createModuleModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to create module", {
				toastId: "create-module-error",
			});
		},
	});

	/* ----------------------------- Update Mutation ---------------------------- */
	const updateModuleMutation = useMutation({
		mutationFn: async ({ id, payload }: { id: number; payload: CreateModulePayload }) => {
			const response = await api.put(`/module/update-module/${id}`, payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Module updated successfully", {
				toastId: "update-module-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["modules"],
			});

			const modal = document.getElementById("editModuleModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to update module", {
				toastId: "update-module-error",
			});
		},
	});

	/* ----------------------------- DeleteMutation ----------------------------- */
	const deleteModuleMutation = useMutation({
		mutationFn: async (id: number) => {
			const response = await api.delete(`/module/delete-module/${id}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message ?? "Module deleted successfully", {
				toastId: "delete-module-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["modules"],
			});

			setModuleToDelete(null);

			const modal = document.getElementById("deleteModuleModal");

			if (modal) {
				const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

				modalInstance?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error.response?.data?.message ?? "Failed to delete module", {
				toastId: "delete-module-error",
			});
		},
	});

	/* ----------------------------- resetCreateForm ---------------------------- */
	const resetCreateForm = () => {
		setFormData({
			description: "",
		});

		setErrors({
			description: "",
		});
	};

	/* --------------------------- handleCreateModule --------------------------- */

	const handleCreateModule = (e: React.FormEvent<HTMLFormElement>) => {
		e.preventDefault();

		if (!validateForm()) return;

		createModuleMutation.mutate(formData);
	};

	/* --------------------------- handleUpdateModule --------------------------- */
	const handleUpdateModule = (e: React.FormEvent<HTMLFormElement>) => {
		e.preventDefault();

		if (!validateEditForm()) return;

		if (!selectedModule) return;

		updateModuleMutation.mutate({
			id: selectedModule.id,
			payload: editFormData,
		});
	};

	const resetEditForm = () => {
		setSelectedModule(null);

		setEditFormData({
			description: "",
		});

		setEditErrors({
			description: "",
		});
	};
	/* ------------------------------ HandleDelete ------------------------------ */
	const handleDeleteModule = () => {
		if (!moduleToDelete) {
			toast.error("Unable to delete module. No module selected.", {
				toastId: "module-delete-selection",
			});

			return;
		}

		deleteModuleMutation.mutate(moduleToDelete.id);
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
							<h4 className="mb-1">Administration</h4>
							<div className="text-end">
								<ol className="breadcrumb m-0 py-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>
									<li className="breadcrumb-item active">Module Management</li>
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
						<div className="card mb-0">
							<div className="card-header py-3">
								<div className="d-flex flex-column flex-md-row justify-content-between align-items-md-center gap-3">
									{/* Title */}
									<div>
										<h5 className="mb-0">
											<i className="ti ti-apps me-2"></i>
											Module Management
										</h5>
									</div>

									{/* Actions */}
									<div className="d-flex flex-column flex-sm-row gap-3 align-items-stretch">
										<div className="position-relative">
											<input
												type="text"
												className="form-control pe-5"
												placeholder="Search modules..."
												value={search}
												onChange={(e) => setSearch(e.target.value)}
												style={{ minWidth: "280px" }}
											/>

											<i
												className="ti ti-search position-absolute end-0 top-50 translate-middle-y me-3 text-muted"
												style={{ pointerEvents: "none" }}
											/>
										</div>

										{canCreate && (
											<button
												type="button"
												className="btn btn-lg btn-primary"
												data-bs-toggle="modal"
												data-bs-target="#createModuleModal"
											>
												<i className="ti ti-plus me-1"></i>
												Add Module
											</button>
										)}
									</div>
								</div>
							</div>
							<div className="card-body d-flex align-items-center justify-content-center">
								{isLoading ? (
									<div className="d-flex justify-content-center align-items-center flex-column gap-3 py-4">
										<span className=" spinner-border text-primary  me-2" />
										<h5 className="fw-normal">Loading modules...</h5>
									</div>
								) : (
									<div className="w-100 h-100">
										<div className="table-responsive">
											<table className="table table-hover  text-center table-bordered align-middle mb-0">
												<thead className="table-light">
													<tr>
															<th className="text-center text-uppercase fw-semibold" style={{ width: "80px" }}>
															S.No
														</th>

														<th className="fw-semibold text-uppercase">
															{/* <i className="ti ti-apps me-1"></i> */}
															Module Name
														</th>

														<th className="fw-semibold text-uppercase">Description</th>

														{isRajesh && (
															<th className="text-center text-uppercase fw-semibold">
																Actions
															</th>
														)}
													</tr>
												</thead>

												<tbody>
													{filteredModules.length > 0 ? (
														filteredModules?.map((module, index) => (
															<tr key={module.id}>
																<td className="text-center fw-semibold">{index + 1}.</td>

																<td>
																	<div className="fw-semibold">{module.module_name}</div>
																</td>

																<td className="text-muted">{module.description || "-"}</td>

																{isRajesh && (
																	<td>
																		<div className="d-flex justify-content-center gap-3">
																			{canEdit && (
																				<button
																					type="button"
																					onClick={() => {
																						setSelectedModule(module);

																						setEditFormData({
																							description: module.description,
																						});
																					}}
																					data-bs-toggle="modal"
																					data-bs-target="#editModuleModal"
																					className="btn btn-lg btn-outline-primary"
																					title="Edit Module"
																				>
																					<i className="ti ti-edit"></i>
																				</button>
																			)}

																			{canDelete && (
																				<button
																					type="button"
																					className="btn btn-lg btn-outline-danger"
																					data-bs-toggle="modal"
																					data-bs-target="#deleteModuleModal"
																					onClick={() => setModuleToDelete(module)}
																				>
																					<i className="ti ti-trash" />
																				</button>
																			)}
																		</div>
																	</td>
																)}
															</tr>
														))
													) : (
														<tr>
															<td colSpan={4}>
																<div className="text-center py-5">
																	<div className="d-inline-flex align-items-center justify-content-center rounded-circle bg-light mb-3" style={{ width: "70px", height: "70px" }}>
																		<i className="ti ti-package-off text-secondary" style={{ fontSize: "32px" }} />
																	</div>

																	<h6 className="fw-semibold mb-1">No Modules Found</h6>
																</div>
															</td>
														</tr>
													)}
												</tbody>
											</table>
										</div>
									</div>
								)}
							</div>
						</div>
					</form>
					{/* End form */}
				</div>
				{/* End Content */}

				{/* -------------------------------- Create Modal ------------------------------- */}
				<div
					className="modal fade "
					id="createModuleModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<form onSubmit={handleCreateModule}>
								<div className="modal-header">
									<h5 className="modal-title">Add Module</h5>

									<button type="button" className="btn-close" data-bs-dismiss="modal" />
								</div>

								<div className="modal-body">
									<label className="form-label">
										Module Name <span className="text-danger">*</span>
									</label>

									<input
										type="text"
										className={`form-control ${errors.description ? "is-invalid" : ""}`}
										value={formData.description}
										onChange={(e) => handleChange("description", e.target.value)}
									/>

									<div className="invalid-feedback">{errors.description}</div>
								</div>

								<div className="modal-footer">
									<button type="button" onClick={resetCreateForm} className="btn btn-danger" data-bs-dismiss="modal">
										Cancel
									</button>

									<button type="submit" className="btn btn-primary" disabled={createModuleMutation.isPending}>
										{createModuleMutation.isPending ? "Saving..." : "Save"}
									</button>
								</div>
							</form>
						</div>
					</div>
				</div>

				{/* -------------------------------- Create Modal ------------------------------- */}

				{/* -------------------------------- Edit Modal ------------------------------- */}
				{/* Edit Module Modal */}
				<div
					className="modal fade"
					id="editModuleModal"
					tabIndex={-1}
					aria-labelledby="editModuleModalLabel"
					aria-hidden="true"
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<form onSubmit={handleUpdateModule}>
								<div className="modal-header bg-warning text-white">
									<h5 className="modal-title" id="editModuleModalLabel">
										<i className="ti ti-edit me-2" />
										Edit Module
									</h5>

									<button type="button" className="btn-close" data-bs-dismiss="modal" aria-label="Close" />
								</div>

								<div className="modal-body">
									<div className="mb-3">
										<label className="form-label">
											Module Name
											<span className="text-danger ms-1">*</span>
										</label>

										<input
											type="text"
											className={`form-control ${editErrors.description ? "is-invalid" : ""}`}
											value={editFormData.description}
											onChange={(e) => handleEditChange("description", e.target.value)}
											placeholder="Enter module name"
										/>

										<div className="invalid-feedback">{editErrors.description}</div>
									</div>
								</div>

								<div className="modal-footer">
									<button type="button" className="btn btn-danger" onClick={resetEditForm} data-bs-dismiss="modal">
										Cancel
									</button>

									<button type="submit" className="btn btn-primary" disabled={updateModuleMutation.isPending}>
										{updateModuleMutation.isPending ? (
											<>
												<span className="spinner-border spinner-border-sm me-2" role="status" />
												Updating...
											</>
										) : (
											<>
												<i className="ti ti-device-floppy me-1" />
												Update Module
											</>
										)}
									</button>
								</div>
							</form>
						</div>
					</div>
				</div>
				{/* -------------------------------- Edit Modal ------------------------------- */}

				{/* -------------------------------- Delete Modal ------------------------------- */}
				<div
					className="modal fade"
					id="deleteModuleModal"
					tabIndex={-1}
					data-bs-backdrop="static"
					data-bs-keyboard="false"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-danger text-light">
								<h5 className="modal-title">Delete Module</h5>

								<button
									type="button"
									className="btn-close"
									data-bs-dismiss="modal"
									onClick={() => setModuleToDelete(null)}
								/>
							</div>

							<div className="modal-body text-center">
								<div className="mb-3">
									<i
										className="ti ti-trash text-danger"
										style={{
											fontSize: "60px",
										}}
									/>
								</div>

								<h5>Are you sure?</h5>

								<p className="text-muted mb-0">
									Do you want to delete module
									<strong> {moduleToDelete?.description}</strong>?
								</p>
							</div>

							<div className="modal-footer">
								<button
									type="button"
									className="btn btn-success"
									data-bs-dismiss="modal"
									onClick={() => setModuleToDelete(null)}
								>
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-danger"
									onClick={handleDeleteModule}
									disabled={deleteModuleMutation.isPending}
								>
									{deleteModuleMutation.isPending ? "Deleting..." : "Delete"}
								</button>
							</div>
						</div>
					</div>
				</div>
				{/* -------------------------------- Delete Modal ------------------------------- */}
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

export default ModuleManagement;

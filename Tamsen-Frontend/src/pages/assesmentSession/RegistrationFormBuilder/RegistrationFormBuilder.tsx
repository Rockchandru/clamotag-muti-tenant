import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";
/* ---------------------------------- types --------------------------------- */
export type FormFieldType =
	| "TEXT"
	| "EMAIL"
	| "MOBILE_NUMBER"
	| "DROPDOWN"
	| "RADIO_BUTTON"
	| "CHECKBOX"
	| "DATE"
	| "TEXTAREA";

export interface RegistrationFormField {
	id: number;
	fieldLabel: string;
	fieldKey: string;
	fieldType: FormFieldType;
	optionsJson: string | null;
	isRequired: boolean;
	placeholder: string | null;
	displayOrder: number;
}

export interface RegistrationForm {
	id: number;
	formTitle: string;
	isPublished: boolean;
	createdAt: string;
	updatedAt: string;
	formFields: RegistrationFormField[] | null;
}

export interface RegistrationFormResponse {
	success: boolean;
	message: string;
	data: RegistrationForm;
}

const RegistrationFormBuilder = () => {
	const { sessionId } = useParams();
	const navigate = useNavigate();
	const { state } = useLocation();

	const sessionTitle = state?.sessionTitle;
	const [formTitle, setFormTitle] = useState(
		sessionTitle ? `${sessionTitle} - Registration Form` : "Registration Form"
	);

	/* ---------------------------------- state --------------------------------- */
	const [fieldLabel, setFieldLabel] = useState("");

	const [fieldKey, setFieldKey] = useState("");

	const [fieldType, setFieldType] = useState<FormFieldType>("TEXT");

	const [placeholder, setPlaceholder] = useState("");

	const [isRequired, setIsRequired] = useState(false);

	const [options, setOptions] = useState<string[]>([]);
	const [optionInput, setOptionInput] = useState("");

	const [editingFieldId, setEditingFieldId] = useState<number | null>(null);

	/* ---------------------------------- Error --------------------------------- */
	const [errors, setErrors] = useState({
		fieldLabel: "",
		fieldKey: "",
		options: "",
	});

	/* ------------------------------- Validation ------------------------------- */

	const queryClient = useQueryClient();

	/* ------------------------ Create Registration Form ------------------------ */
	const createRegistrationFormMutation = useMutation({
		mutationFn: async () => {
			const response = await api.post("/registration-forms", {
				sessionId: Number(sessionId),
				formTitle,
			});

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);
			queryClient.invalidateQueries({
				queryKey: ["registration-form", sessionId],
			});
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to create registration form.", {
				toastId: "Failed to create registration form",
			});
		},
	});

	const handleCreateRegistrationForm = () => {
		if (!formTitle.trim()) {
			toast.error("Form title is required");
			return;
		}

		createRegistrationFormMutation.mutate();
	};

	/* --------------------------- Get Form by Session ID --------------------------- */
	const {
		data: formData,
		isPending: formDataIsPending,
		// error: formDataError,
	} = useQuery<RegistrationFormResponse>({
		queryKey: ["registration-form", sessionId],

		queryFn: async () => {
			const response = await api.get(`/registration-forms/session/${sessionId}`);

			return response.data;
		},
		retry: false,
		enabled: !!sessionId,
	});

	/* -------------------------- hasRegistrationFormID ------------------------- */
	const hasRegistrationForm = !!formData?.data?.id;

	/* ------------------------------ Add Mutation ------------------------------ */
	const addFieldMutation = useMutation({
		mutationFn: async () => {
			const response = await api.post(`/registration-forms/${formData?.data?.id}/fields`, {
				fieldLabel,
				fieldKey,
				fieldType,
				placeholder: ["DROPDOWN", "RADIO_BUTTON", "CHECKBOX", "DATE"].includes(fieldType) ? "" : placeholder.trim(),
				isRequired,
				displayOrder: formData?.data?.formFields?.length ?? 0,

				options: hasOptionField ? options : undefined,
			});

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["registration-form", sessionId],
			});

			resetForm();
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to add field.", { toastId: "Failed to add field." });
		},
	});

	const generateFieldKey = (label: string) => {
		return label
			.trim()
			.replace(/[^a-zA-Z0-9\s]/g, "") // Special chars remove
			.split(/\s+/)
			.map((word, index) =>
				index === 0 ? word.charAt(0).toLowerCase() + word.slice(1) : word.charAt(0).toUpperCase() + word.slice(1)
			)
			.join("");
	};
	/* --------------------------------- Options -------------------------------- */
	const hasOptionField = ["DROPDOWN", "RADIO_BUTTON", "CHECKBOX"].includes(fieldType);

	const handleAddOption = () => {
		const normalizedOption = optionInput.trim();

		if (!normalizedOption) {
			setErrors((previousErrors) => ({
				...previousErrors,
				options: "Please enter an option.",
			}));

			return;
		}

		const isDuplicateOption = options.some((option) => option.toLowerCase() === normalizedOption.toLowerCase());

		if (isDuplicateOption) {
			setErrors((previousErrors) => ({
				...previousErrors,
				options: "This option already exists.",
			}));

			return;
		}

		setOptions((previousOptions) => [...previousOptions, normalizedOption]);

		setOptionInput("");

		setErrors((previousErrors) => ({
			...previousErrors,
			options: "",
		}));
	};

	const handleRemoveOption = (optionIndex: number) => {
		setOptions((previousOptions) => previousOptions.filter((_, index) => index !== optionIndex));

		setErrors((previousErrors) => ({
			...previousErrors,
			options: "",
		}));
	};

	const handleOptionKeyDown = (event: React.KeyboardEvent<HTMLInputElement>) => {
		if (event.key === "Enter") {
			event.preventDefault();
			handleAddOption();
		}
	};
	/* --------------------------- Validation Function -------------------------- */
	const handleSubmit = () => {
		const newErrors = {
			fieldLabel: "",
			fieldKey: "",
			options: "",
		};

		if (!fieldLabel.trim()) {
			newErrors.fieldLabel = "Field Label is required";
		}

		if (!fieldKey.trim()) {
			newErrors.fieldKey = "Field Key is required";
		}

		if (["DROPDOWN", "RADIO_BUTTON", "CHECKBOX"].includes(fieldType) && options.length === 0) {
			newErrors.options = "Add at least one option.";
		}

		setErrors(newErrors);

		if (newErrors.fieldLabel) {
			toast.error(newErrors.fieldLabel, {
				toastId: "field-label-required",
			});
			return;
		}

		if (newErrors.fieldKey) {
			toast.error(newErrors.fieldKey, {
				toastId: "field-key-required",
			});
			return;
		}

		if (newErrors.options) {
			toast.error(newErrors.options, {
				toastId: "options-required",
			});
			return;
		}

		// Add / Update
		if (editingFieldId) {
			updateFieldMutation.mutate();
		} else {
			addFieldMutation.mutate();
		}
	};
	/* -------------------------  Update Mutation ------------------------- */
	const updateFieldMutation = useMutation({
		mutationFn: async () => {
			const response = await api.put(`/registration-forms/${formData?.data.id}/fields/${editingFieldId}`, {
				fieldLabel,
				fieldKey,
				fieldType,
				placeholder: ["DROPDOWN", "RADIO_BUTTON", "CHECKBOX", "DATE"].includes(fieldType) ? "" : placeholder.trim(),
				isRequired,
				options: hasOptionField ? options : undefined,
			});

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["registration-form", sessionId],
			});

			resetForm();
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message);
		},
	});

	const resetForm = () => {
		setFieldLabel("");
		setFieldKey("");
		setFieldType("TEXT");
		setPlaceholder("");
		setOptions([]);
		setOptionInput("");
		setIsRequired(false);
		setEditingFieldId(null);

		setErrors({
			fieldLabel: "",
			fieldKey: "",
			options: "",
		});
	};

	const handleEdit = (field: RegistrationFormField) => {
		setEditingFieldId(field.id);

		setFieldLabel(field.fieldLabel);
		setFieldKey(field.fieldKey);
		setFieldType(field.fieldType);
		setPlaceholder(field.placeholder ?? "");
		setIsRequired(field.isRequired);

		try {
			const parsedOptions: unknown = field.optionsJson ? JSON.parse(field.optionsJson) : [];

			setOptions(
				Array.isArray(parsedOptions)
					? parsedOptions.filter((option): option is string => typeof option === "string")
					: []
			);
		} catch {
			setOptions([]);
		}

		setOptionInput("");

		setErrors({
			fieldLabel: "",
			fieldKey: "",
			options: "",
		});
	};

	/* --------------------------- deleteFieldMutation -------------------------- */
	const deleteFieldMutation = useMutation({
		mutationFn: async (fieldId: number) => {
			const response = await api.delete(`/registration-forms/${formData?.data.id}/fields/${fieldId}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["registration-form", sessionId],
			});
		},

		onError: (error: any) => {
			toast.error(error.response.data.message);
		},
	});

	/* -------------------------- Publish Form -------------------------- */

	const publishFormMutation = useMutation({
		mutationFn: async () => {
			const response = await api.patch(`/registration-forms/${formData?.data.id}/publish`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: "publish-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["registration-form", sessionId],
			});

			const modalElement = document.getElementById("publishModal");

			if (modalElement) {
				const modal = (window.bootstrap as any).Modal.getInstance(modalElement);

				modal?.hide();
			}
		},
		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to publish form.", {
				toastId: "publish-error",
			});
		},
	});

	/* ----------------------------- Publish Handler ---------------------------- */
	const handlePublishClick = (event: React.MouseEvent<HTMLButtonElement>) => {
		if (!formData?.data?.formFields?.length) {
			event.preventDefault();

			toast.error("Add at least one field before publishing the form.", {
				toastId: "publish-form-empty",
			});
		}
	};

	if (formDataIsPending) {
		return (
			<div className="page-wrapper">
				<div className="content">
					{/* Header */}
					<div className="d-md-flex d-block align-items-center justify-content-between mb-4">
						<div className="breadcrumb-arrow">
							<h4 className="mb-1">Registration Form Builder</h4>

							<ol className="breadcrumb m-0 py-0">
								<li className="breadcrumb-item">
									<Link to={all_routes.dashboard}>Home</Link>
								</li>

								<li className="breadcrumb-item">
									<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
								</li>

								<li className="breadcrumb-item active">Registration Form</li>
							</ol>
						</div>
					</div>
					<div className="card shadow-sm">
						<div className="card-body text-center py-5">
							<span className="spinner-border text-primary" role="status" />
							<p className="mt-3 mb-0">Loading registration form...</p>
						</div>
					</div>
				</div>
			</div>
		);
	}

	return (
		<div className="page-wrapper">
			<div className="content">
				{/* Header */}
				<div className="d-flex flex-column flex-md-row align-items-start align-items-md-center justify-content-between gap-3 mb-4">
					<div className="breadcrumb-arrow">
						<h4 className="mb-1">Registration Form Builder</h4>

						<ol className="breadcrumb m-0 py-0">
							<li className="breadcrumb-item">
								<Link to={all_routes.dashboard}>Home</Link>
							</li>

							<li className="breadcrumb-item">
								<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
							</li>

							<li className="breadcrumb-item active">Registration Form</li>
						</ol>
					</div>

					<button type="button" className="btn btn-light" onClick={() => navigate(-1)}>
						<i className="ti ti-arrow-left me-2"></i>
						Back
					</button>
				</div>
				{/* -------------------------------- Card Register Title ------------------------------- */}

				{!hasRegistrationForm && (
					<div className="card shadow-sm border-0">
						<div className="card-header bg-primary d-flex align-items-center justify-content-between">
							<div>
								<h5 className="mb-1 text-white">Create Registration Form</h5>
								<p className="text-white mb-0 small">Configure the basic details before adding form fields.</p>
							</div>

							<i className="ti ti-forms fs-24 text-light"></i>
						</div>

						<div className="card-body">
							<div className="mb-3">
								<label className="form-label fw-semibold">
									Form Title <span className="text-danger">*</span>
								</label>

								<input
									type="text"
									className="form-control"
									placeholder="e.g. Safety Training 2026 - Registration Form"
									value={formTitle}
									onChange={(e) => setFormTitle(e.target.value)}
								/>

								<div className="form-text">This title will be displayed to participants on the registration page.</div>
							</div>
						</div>

						<div className="card-footer border-0 bg-white d-flex justify-content-end">
							<button
								className="btn btn-primary"
								onClick={handleCreateRegistrationForm}
								disabled={createRegistrationFormMutation.isPending}
							>
								{createRegistrationFormMutation.isPending ? (
									<>
										<span className="spinner-border spinner-border-sm me-2" role="status" />
										Creating...
									</>
								) : (
									<>
										<i className="ti ti-device-floppy me-2"></i>
										Create Registration Form
									</>
								)}
							</button>
						</div>
					</div>
				)}

				{/* -------------------------------- Card ------------------------------- */}

				{hasRegistrationForm && (
					<AnimatePresence mode="wait">
						{!formData?.data?.isPublished ? (
							<motion.div
								key="builder"
								className="row"
								initial={{
									opacity: 0,
									scale: 1,
									y: 0,
								}}
								animate={{
									opacity: 1,
									scale: 1,
									y: 0,
								}}
								exit={{
									opacity: 0,
									scale: 0.94,
									y: -40,
								}}
								transition={{
									duration: 0.45,
									ease: "easeInOut",
								}}
							>
								{/* Left */}
								<div className="col-lg-4">
									<div
										className="card shadow-sm border-0 sticky-top"
										style={{
											top: "90px",
											zIndex: 1,
										}}
									>
										{/* ============================== HEADER ============================== */}

										<div className="card-header bg-white py-3">
											<div className="d-flex align-items-center">
												<i className="ti ti-layout-grid-add text-primary fs-22 me-2" />

												<div>
													<h5 className="mb-0 fw-semibold">{editingFieldId ? "Edit Field" : "Add New Field"}</h5>

													<small className="text-muted">
														{editingFieldId
															? "Update the selected assessment form field."
															: "Create a custom field for your assessment form."}
													</small>
												</div>
											</div>
										</div>

										{/* =============================== BODY =============================== */}

										<div className="card-body">
											{/* =========================== FIELD LABEL =========================== */}

											<div className="mb-3">
												<label className="form-label fw-semibold">
													Field Label
													<span className="text-danger ms-1">*</span>
												</label>

												<input
													type="text"
													className={`form-control ${errors.fieldLabel ? "is-invalid" : ""}`}
													placeholder="Ex : Department"
													value={fieldLabel}
													onChange={(event) => {
														const value = event.target.value;

														setFieldLabel(value);

														/* ---------------- Auto Generate Field Key ---------------- */

														if (!editingFieldId) {
															setFieldKey(generateFieldKey(value));
														}

														/* --------------------- Clear Error --------------------- */

														if (errors.fieldLabel) {
															setErrors((previousErrors) => ({
																...previousErrors,
																fieldLabel: "",
															}));
														}
													}}
												/>

												<div className="invalid-feedback">{errors.fieldLabel}</div>
											</div>

											{/* ============================ FIELD KEY ============================ */}

											<div className="mb-3">
												<label className="form-label fw-semibold">
													Field Key
													<span className="text-danger ms-1">*</span>
												</label>

												<input
													type="text"
													className={`form-control ${errors.fieldKey ? "is-invalid" : ""}`}
													placeholder="Ex : department"
													value={fieldKey}
													onChange={(event) => {
														setFieldKey(event.target.value);

														if (errors.fieldKey) {
															setErrors((previousErrors) => ({
																...previousErrors,
																fieldKey: "",
															}));
														}
													}}
												/>

												<div className="form-text">Unique API key.</div>

												<div className="invalid-feedback">{errors.fieldKey}</div>
											</div>

											{/* =========================== FIELD TYPE ============================ */}

											<div className="mb-3">
												<label className="form-label fw-semibold">
													Field Type
													<span className="text-danger ms-1">*</span>
												</label>

												<select
													className="form-select"
													value={fieldType}
													onChange={(event) => {
														const nextFieldType = event.target.value as FormFieldType;

														setFieldType(nextFieldType);

														const nextHasOptions = ["DROPDOWN", "RADIO_BUTTON", "CHECKBOX"].includes(nextFieldType);

														if (!nextHasOptions) {
															setOptions([]);
															setOptionInput("");
														}

														setErrors((previousErrors) => ({
															...previousErrors,
															options: "",
														}));
													}}
												>
													<option value="TEXT">Text</option>

													<option value="EMAIL">Email</option>

													<option value="MOBILE_NUMBER">Mobile Number</option>

													<option value="TEXTAREA">Textarea</option>

													<option value="DATE">Date</option>

													<option value="DROPDOWN">Dropdown</option>

													<option value="RADIO_BUTTON">Radio Button</option>

													<option value="CHECKBOX">Checkbox</option>
												</select>
											</div>

											{/* =========================== PLACEHOLDER =========================== */}

											<AnimatePresence initial={false}>
												{!["DROPDOWN", "RADIO_BUTTON", "CHECKBOX", "DATE"].includes(fieldType) && (
													<motion.div
														key="placeholder-field"
														initial={{
															opacity: 0,
															height: 0,
															y: -8,
														}}
														animate={{
															opacity: 1,
															height: "auto",
															y: 0,
														}}
														exit={{
															opacity: 0,
															height: 0,
															y: -8,
														}}
														transition={{
															duration: 0.22,
															ease: "easeOut",
														}}
														style={{
															overflow: "hidden",
														}}
													>
														<div className="mb-3">
															<label className="form-label fw-semibold">Placeholder</label>

															<input
																type="text"
																className="form-control"
																placeholder="Enter placeholder"
																value={placeholder}
																onChange={(event) => setPlaceholder(event.target.value)}
															/>
														</div>
													</motion.div>
												)}
											</AnimatePresence>

											{/* =========================== OPTIONS BUILDER =========================== */}

											<AnimatePresence initial={false}>
												{hasOptionField && (
													<motion.div
														key="options-builder"
														initial={{
															opacity: 0,
															height: 0,
															y: -10,
														}}
														animate={{
															opacity: 1,
															height: "auto",
															y: 0,
														}}
														exit={{
															opacity: 0,
															height: 0,
															y: -10,
														}}
														transition={{
															duration: 0.25,
															ease: "easeOut",
														}}
														style={{
															overflow: "hidden",
														}}
													>
														<div className="mb-4">
															{/* ----------------------- Options Label ----------------------- */}

															<div className="d-flex align-items-center justify-content-between gap-2 mb-2">
																<label className="form-label fw-semibold mb-0">
																	Options
																	<span className="text-danger ms-1">*</span>
																</label>

																{options.length > 0 && (
																	<span className="badge bg-primary-subtle text-primary">
																		{options.length} {options.length === 1 ? "Option" : "Options"}
																	</span>
																)}
															</div>

															{/* --------------------- Option Input Row --------------------- */}

															<div className="d-flex align-items-start gap-2">
																<div className="flex-grow-1">
																	<input
																		type="text"
																		className={`form-control ${errors.options ? "is-invalid" : ""}`}
																		placeholder="Ex : Chennai"
																		value={optionInput}
																		onChange={(event) => {
																			setOptionInput(event.target.value);

																			if (errors.options) {
																				setErrors((previousErrors) => ({
																					...previousErrors,
																					options: "",
																				}));
																			}
																		}}
																		onKeyDown={handleOptionKeyDown}
																	/>

																	{errors.options && <div className="invalid-feedback d-block">{errors.options}</div>}
																</div>

																<motion.button
																	type="button"
																	className="btn btn-primary flex-shrink-0"
																	onClick={handleAddOption}
																	whileHover={{
																		scale: 1.03,
																	}}
																	whileTap={{
																		scale: 0.96,
																	}}
																	transition={{
																		duration: 0.15,
																	}}
																>
																	<i className="ti ti-plus me-1" />
																	Add
																</motion.button>
															</div>

															<div className="form-text mt-2">Type an option and press Enter or click Add.</div>

															{/* ---------------------- Options List ---------------------- */}

															<AnimatePresence initial={false} mode="popLayout">
																{options.length > 0 && (
																	<motion.div
																		key="options-list"
																		initial={{
																			opacity: 0,
																			height: 0,
																		}}
																		animate={{
																			opacity: 1,
																			height: "auto",
																		}}
																		exit={{
																			opacity: 0,
																			height: 0,
																		}}
																		transition={{
																			duration: 0.2,
																		}}
																		style={{
																			overflow: "hidden",
																		}}
																	>
																		<div className="d-flex flex-column gap-2 mt-3">
																			<AnimatePresence initial={false} mode="popLayout">
																				{options.map((option, optionIndex) => (
																					<motion.div
																						key={`${option}-${optionIndex}`}
																						layout
																						initial={{
																							opacity: 0,
																							x: -16,
																							scale: 0.97,
																						}}
																						animate={{
																							opacity: 1,
																							x: 0,
																							scale: 1,
																						}}
																						exit={{
																							opacity: 0,
																							x: 16,
																							scale: 0.95,
																						}}
																						transition={{
																							duration: 0.2,
																							ease: "easeOut",
																						}}
																						className="d-flex align-items-center justify-content-between gap-3 border rounded-3 p-2"
																					>
																						<div className="d-flex align-items-center gap-2 overflow-hidden">
																							<div
																								className="bg-primary-subtle text-primary rounded-circle d-flex align-items-center justify-content-center flex-shrink-0"
																								style={{
																									width: "30px",
																									height: "30px",
																								}}
																							>
																								<span className="small fw-semibold">{optionIndex + 1}</span>
																							</div>

																							<span className="fw-medium text-truncate">{option}</span>
																						</div>

																						<motion.button
																							type="button"
																							className="btn  btn-outline-danger   flex-shrink-0"
																							onClick={() => handleRemoveOption(optionIndex)}
																							whileHover={{
																								scale: 1.08,
																							}}
																							whileTap={{
																								scale: 0.9,
																							}}
																							aria-label={`Remove ${option}`}
																							title={`Remove ${option}`}
																						>
																							<i className="ti ti-trash" />
																						</motion.button>
																					</motion.div>
																				))}
																			</AnimatePresence>
																		</div>
																	</motion.div>
																)}
															</AnimatePresence>

															{/* ---------------------- Empty State ---------------------- */}

															<AnimatePresence initial={false}>
																{options.length === 0 && (
																	<motion.div
																		key="empty-options"
																		initial={{
																			opacity: 0,
																			scale: 0.98,
																		}}
																		animate={{
																			opacity: 1,
																			scale: 1,
																		}}
																		exit={{
																			opacity: 0,
																			scale: 0.98,
																		}}
																		transition={{
																			duration: 0.2,
																		}}
																		className="border rounded-3 text-center p-3 mt-3 bg-light"
																	>
																		<i className="ti ti-list-details fs-3 text-muted d-block mb-2" />

																		<p className="small fw-medium mb-1">No options added yet</p>

																		<p className="text-muted small mb-0">Add at least one option for this field.</p>
																	</motion.div>
																)}
															</AnimatePresence>
														</div>
													</motion.div>
												)}
											</AnimatePresence>

											{/* ========================= REQUIRED FIELD ========================= */}

											<div className="form-check form-switch mb-4">
												<input
													id="required-field-switch"
													className="form-check-input"
													type="checkbox"
													checked={isRequired}
													onChange={(event) => setIsRequired(event.target.checked)}
												/>

												<label htmlFor="required-field-switch" className="form-check-label fw-medium">
													Required Field
												</label>
											</div>

											{/* ========================= SUBMIT BUTTON ========================== */}

											<div className="d-grid">
												<button
													type="button"
													className="btn btn-primary"
													onClick={handleSubmit}
													disabled={addFieldMutation.isPending || updateFieldMutation.isPending}
												>
													{editingFieldId ? (
														updateFieldMutation.isPending ? (
															<>
																<span
																	className="spinner-border spinner-border-sm me-2"
																	role="status"
																	aria-hidden="true"
																/>
																Updating...
															</>
														) : (
															<>
																<i className="ti ti-edit me-2" />
																Update Field
															</>
														)
													) : addFieldMutation.isPending ? (
														<>
															<span
																className="spinner-border spinner-border-sm me-2"
																role="status"
																aria-hidden="true"
															/>
															Adding...
														</>
													) : (
														<>
															<i className="ti ti-plus me-2" />
															Add Field
														</>
													)}
												</button>
											</div>
										</div>
									</div>
								</div>
								{/* Right */}

								<div className="col-lg-8">
									<div className="card shadow-sm border-0">
										<div className="card-header bg-white">
											<div className="d-flex justify-content-between align-items-center">
												<div>
													<h4 className="mb-1 fw-semibold">{formData?.data?.formTitle}</h4>

													<div className="d-flex align-items-center gap-3 mt-3 text-muted small">
														<span className="badge badge-soft-success">Live Preview</span>

														<span className="badge badge-outline-purple">
															<i className="ti ti-list-details me-1"></i>
															{formData?.data?.formFields?.length ?? 0} Fields
														</span>
													</div>
												</div>

												<button
													type="button"
													className={`btn ${formData?.data?.isPublished ? "btn-purple" : "btn-primary"}`}
													data-bs-toggle={!formData?.data?.isPublished ? "modal" : undefined}
													data-bs-target={!formData?.data?.isPublished ? "#publishModal" : undefined}
													onClick={!formData?.data?.isPublished ? handlePublishClick : undefined}
													disabled={publishFormMutation.isPending}
												>
													{publishFormMutation.isPending ? (
														<>
															<span className="spinner-border spinner-border-sm me-2" />
															Publishing...
														</>
													) : formData?.data?.isPublished ? (
														<>
															<i className="ti ti-file-text-spark me-1"></i>
															Published
														</>
													) : (
														<>
															<i className="ti ti-send me-2"></i>
															Publish
														</>
													)}
												</button>
											</div>
										</div>

										<div className="card-body bg-light">
											<div className="bg-white border rounded-3 p-4">
												{(formData?.data?.formFields?.length ?? 0) > 0 ? (
													formData?.data?.formFields?.map((field: RegistrationFormField) => {
														let fieldOptions: string[] = [];

														try {
															fieldOptions = field.optionsJson ? JSON.parse(field.optionsJson) : [];
														} catch {
															fieldOptions = [];
														}

														return (
															<div key={field.id} className="mb-4">
																<div className="d-flex justify-content-between align-items-start mb-2">
																	<label className="form-label fw-semibold mb-0">
																		{field.fieldLabel}

																		{field.isRequired && <span className="text-danger ms-1">*</span>}
																	</label>

																	<div className="d-flex gap-2">
																		<button
																			type="button"
																			disabled={formData?.data?.isPublished}
																			className="btn btn-lg btn-outline-primary"
																			onClick={() => handleEdit(field)}
																		>
																			<i className="ti ti-edit"></i>
																		</button>

																		<button
																			type="button"
																			className="btn btn-lg btn-outline-danger"
																			disabled={deleteFieldMutation.isPending || formData?.data?.isPublished}
																			onClick={() => deleteFieldMutation.mutate(field.id)}
																		>
																			<i className="ti ti-trash"></i>
																		</button>
																	</div>
																</div>

																{/* =========================
						    TEXT
						========================= */}

																{field.fieldType === "TEXT" && (
																	<input
																		type="text"
																		className="form-control"
																		placeholder={field.placeholder ?? ""}
																		disabled
																	/>
																)}

																{/* =========================
						    EMAIL
						========================= */}

																{field.fieldType === "EMAIL" && (
																	<input
																		type="email"
																		className="form-control"
																		placeholder={field.placeholder ?? ""}
																		disabled
																	/>
																)}

																{/* =========================
						    MOBILE NUMBER
						========================= */}

																{field.fieldType === "MOBILE_NUMBER" && (
																	<input
																		type="tel"
																		className="form-control"
																		placeholder={field.placeholder ?? ""}
																		disabled
																	/>
																)}

																{/* =========================
						    DATE
						========================= */}

																{field.fieldType === "DATE" && (
																	<input type="date" className="form-control" disabled={formData?.data?.isPublished} />
																)}

																{/* =========================
						    TEXTAREA
						========================= */}

																{field.fieldType === "TEXTAREA" && (
																	<textarea
																		className="form-control"
																		rows={4}
																		placeholder={field.placeholder ?? ""}
																		disabled
																	/>
																)}

																{/* =========================
						    DROPDOWN
						========================= */}

																{field.fieldType === "DROPDOWN" && (
																	<select className="form-select" disabled={formData?.data?.isPublished}>
																		<option value="">Select</option>

																		{fieldOptions.map((option) => (
																			<option key={option} value={option}>
																				{option}
																			</option>
																		))}
																	</select>
																)}

																{/* =========================
						    RADIO BUTTON
						========================= */}

																{field.fieldType === "RADIO_BUTTON" &&
																	fieldOptions.map((option, index) => (
																		<div className="form-check" key={`${field.id}-${option}-${index}`}>
																			<input
																				type="radio"
																				className="form-check-input"
																				name={`field-${field.id}`}
																				value={option}
																				disabled
																			/>

																			<label className="form-check-label">{option}</label>
																		</div>
																	))}

																{/* =========================
						    CHECKBOX
						========================= */}

																{field.fieldType === "CHECKBOX" &&
																	fieldOptions.map((option, index) => (
																		<div className="form-check" key={`${field.id}-${option}-${index}`}>
																			<input type="checkbox" className="form-check-input" value={option} disabled />

																			<label className="form-check-label">{option}</label>
																		</div>
																	))}
															</div>
														);
													})
												) : (
													<div className="text-center py-5">
														<i className="ti ti-layout-grid-add fs-48 text-muted"></i>

														<h5 className="mt-3">No Fields Added</h5>

														<p className="text-muted mb-0">Add a field from the left panel to preview your form.</p>
													</div>
												)}
											</div>
										</div>
									</div>
								</div>
							</motion.div>
						) : (
							<motion.div
								key="registration-form"
								initial={{
									opacity: 0,
									scale: 0.9,
									y: 60,
								}}
								animate={{
									opacity: 1,
									scale: 1,
									y: 0,
								}}
								transition={{
									duration: 0.6,
									type: "spring",
									bounce: 0.3,
								}}
								className="d-flex justify-content-center"
							>
								<div className="w-100 mx-auto" style={{ maxWidth: "900px" }}>
									{/* -------------------------------- Toast ------------------------------- */}
									{formData?.data?.isPublished && (
										<div className="alert alert-success border border-success mb-4">
											<div className="d-flex flex-column flex-md-row align-items-md-center justify-content-between gap-3">
												<div className="d-flex align-items-start">
													<i className="ti ti-rosette-discount-check fs-20 me-2 mt-1"></i>

													<div>
														<h6 className="mb-1 fw-semibold">Registration Form Published</h6>

														<p className="mb-0">This registration form is published and available to participants.</p>
													</div>
												</div>

												<a
													href={`/assessment/registration/${sessionId}`}
													type="button"
													target="_blank"
													className="btn btn-success flex-shrink-0"
													// onClick={() => navigate(`/assessment/registration/${sessionId}`)}
												>
													View Form
													<i className="ti ti-arrow-right ms-2"></i>
												</a>
											</div>
										</div>
									)}
									{/* -------------------------------- Toast ------------------------------- */}
									<div className="card shadow-sm border">
										{/* Header */}

										<div className="card-header bg-white py-3">
											<div className="d-flex flex-column flex-md-row justify-content-between align-items-md-center gap-3">
												<div>
													<h4 className="fw-semibold mb-2">{formData?.data?.formTitle}</h4>

													<div className="d-flex flex-wrap gap-2">
														<span className="badge badge-soft-primary">
															<i className="ti ti-list-details me-1"></i>
															{formData?.data?.formFields?.length ?? 0} Fields
														</span>

														<span
															className={`badge ${
																formData?.data?.isPublished ? "badge-soft-success" : "badge-soft-warning"
															}`}
														>
															<i
																className={`ti ${
																	formData?.data?.isPublished ? "ti-circle-check-filled" : "ti-alert-circle-filled"
																} me-1`}
															/>

															{formData?.data?.isPublished ? "Published" : "Draft"}
														</span>
													</div>
												</div>

												<button
													type="button"
													className={`btn ${formData?.data?.isPublished ? "btn-purple" : "btn-primary"}`}
													data-bs-toggle={!formData?.data?.isPublished ? "modal" : undefined}
													data-bs-target={!formData?.data?.isPublished ? "#publishModal" : undefined}
													onClick={!formData?.data?.isPublished ? handlePublishClick : undefined}
													disabled={publishFormMutation.isPending}
												>
													{publishFormMutation.isPending ? (
														<>
															<span className="spinner-border spinner-border-sm me-2" />
															Publishing...
														</>
													) : formData?.data?.isPublished ? (
														<>
															<i className="ti ti-rosette-discount-check me-2" style={{ fontSize: "1rem" }}></i>
															Published
														</>
													) : (
														<>
															<i className="ti ti-send me-2"></i>
															Publish
														</>
													)}
												</button>
											</div>
										</div>

										{/* Body */}

										<div className="card-body p-4">
											{formData?.data?.formFields?.length ? (
												formData.data.formFields.map((field: RegistrationFormField, index) => {
													let fieldOptions: string[] = [];

													try {
														fieldOptions = field.optionsJson ? JSON.parse(field.optionsJson) : [];
													} catch {
														fieldOptions = [];
													}

													return (
														<div
															key={field.id}
															className={`${
																index !== (formData?.data?.formFields?.length ?? 0) - 1 ? "border-bottom pb-4 mb-4" : ""
															}`}
														>
															<label className="form-label fw-semibold">
																{field.fieldLabel}

																{field.isRequired && <span className="text-danger ms-1">*</span>}
															</label>

															{/* TEXT */}

															{field.fieldType === "TEXT" && (
																<input
																	type="text"
																	className="form-control form-control-lg"
																	placeholder={field.placeholder ?? `Enter ${field.fieldLabel}`}
																	disabled
																/>
															)}

															{/* EMAIL */}

															{field.fieldType === "EMAIL" && (
																<input
																	type="email"
																	className="form-control form-control-lg"
																	placeholder={field.placeholder ?? "Enter email"}
																	disabled
																/>
															)}

															{/* MOBILE */}

															{field.fieldType === "MOBILE_NUMBER" && (
																<input
																	type="tel"
																	className="form-control form-control-lg"
																	placeholder={field.placeholder ?? "Enter mobile number"}
																	disabled
																/>
															)}

															{/* DATE */}

															{field.fieldType === "DATE" && (
																<input type="date" className="form-control form-control-lg" disabled />
															)}

															{/* TEXTAREA */}

															{field.fieldType === "TEXTAREA" && (
																<textarea
																	rows={4}
																	className="form-control"
																	placeholder={field.placeholder ?? `Enter ${field.fieldLabel}`}
																	disabled
																/>
															)}

															{/* DROPDOWN */}

															{field.fieldType === "DROPDOWN" && (
																<select className="form-select form-select-lg" disabled>
																	<option>Select</option>

																	{fieldOptions.map((option) => (
																		<option key={option}>{option}</option>
																	))}
																</select>
															)}

															{/* RADIO */}

															{field.fieldType === "RADIO_BUTTON" &&
																fieldOptions.map((option) => (
																	<div className="form-check border rounded px-3 py-2 mb-2" key={option}>
																		<input
																			type="radio"
																			name={field.fieldKey}
																			className="form-check-input  ms-1 "
																			disabled
																		/>

																		<label className="form-check-label ms-2">{option}</label>
																	</div>
																))}

															{/* CHECKBOX */}

															{field.fieldType === "CHECKBOX" &&
																fieldOptions.map((option) => (
																	<div className="form-check border rounded px-3 py-2 mb-2" key={option}>
																		<input type="checkbox" className="form-check-input ms-1" disabled />

																		<label className="form-check-label ms-2 fw-medium">{option}</label>
																	</div>
																))}
														</div>
													);
												})
											) : (
												<div className="text-center py-5">
													<div className="avatar avatar-xl bg-light rounded-circle mx-auto mb-3">
														<i className="ti ti-layout-grid-add fs-32 text-primary"></i>
													</div>

													<h5 className="fw-semibold">No Fields Added</h5>

													<p className="text-muted mb-0">
														Start building your registration form by adding your first field.
													</p>
												</div>
											)}
										</div>
									</div>
								</div>
							</motion.div>
						)}
					</AnimatePresence>
				)}

				{/* -------------------------------- Publish Modal ------------------------------- */}
				<div
					className="modal fade"
					id="publishModal"
					tabIndex={-1}
					aria-labelledby="publishModalLabel"
					aria-hidden="true"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-purple text-light">
								<h5 className="modal-title" id="publishModalLabel">
									Publish Registration Form
								</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal" />
							</div>

							<div className="modal-body">
								<p className="mb-2">Are you sure you want to publish this registration form?</p>

								<div className="alert alert-warning mb-0">
									<i className="ti ti-alert-triangle me-2"></i>
									After publishing, this form cannot be edited.
								</div>
							</div>

							<div className="modal-footer border-0">
								<button type="button" className="btn btn-danger" data-bs-dismiss="modal">
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-success"
									onClick={() => publishFormMutation.mutate()}
									disabled={publishFormMutation.isPending}
								>
									{publishFormMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true" />
											Publishing...
										</>
									) : (
										<>
											<i className="ti ti-send me-2"></i>
											Publish Form
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* -------------------------------- Publish Modal ------------------------------- */}
			</div>
		</div>
	);
};

export default RegistrationFormBuilder;

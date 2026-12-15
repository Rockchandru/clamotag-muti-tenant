import { useMutation, useQuery } from "@tanstack/react-query";
import axios from "axios";
import { useState } from "react";
import { useParams } from "react-router-dom";
import { toast, ToastContainer } from "react-toastify";
import api from "../../../api";

/* ---------------------------- Field Type Union ---------------------------- */

export type FormFieldType =
	| "TEXT"
	| "EMAIL"
	| "MOBILE_NUMBER"
	| "DATE"
	| "TEXTAREA"
	| "DROPDOWN"
	| "RADIO_BUTTON"
	| "CHECKBOX";

/* ---------------------- Registration Form Field Type ---------------------- */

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

/* ------------------------- Registration Form Type ------------------------- */

export interface RegistrationForm {
	id: number;
	formTitle: string;
	isPublished: boolean;
	createdAt: string;
	updatedAt: string;
	formFields: RegistrationFormField[];
}

/* ---------------------------- API Response Type --------------------------- */

export interface RegistrationFormResponse {
	success: boolean;
	message: string;
	data: RegistrationForm;
}

/* ------------------------- Registration Request --------------------------- */

export interface RegistrationRequest {
	sessionId: number;
	fullName: string;
	email: string;
	formData: Record<string, string>;
}

/* ---------------------- Registration Success Response --------------------- */

export interface RegistrationSuccessResponse {
	success: boolean;
	message: string;
	data: unknown;
}

/* ----------------------- Registration Error Response ---------------------- */

export interface RegistrationErrorResponse {
	success: false;
	message: string;
	data?: Record<string, string>;
}

/* -------------------------------------------------------------------------- */
/*                          Public Registration Form                          */
/* -------------------------------------------------------------------------- */

const PublicRegistrationForm = () => {
	const { sessionId } = useParams<{ sessionId: string }>();

	/* ---------------------- Mandatory System Fields ---------------------- */

	const [fullName, setFullName] = useState("");
	const [email, setEmail] = useState("");

	/* -------------------------- Dynamic Form Values ------------------------- */

	const [formValues, setFormValues] = useState<Record<string, string | string[]>>({});

	/* ---------------- Get Registration Form by Session ID ---------------- */

	const {
		data: formData,
		isPending,
		isError,
	} = useQuery<RegistrationFormResponse>({
		queryKey: ["public-registration-form", sessionId],

		queryFn: async () => {
			const response = await api.get<RegistrationFormResponse>(`/registration-forms/session/${sessionId}`);

			return response.data;
		},

		enabled: Boolean(sessionId),
		retry: false,
	});

	/* -------------------------- Handle Field Change ------------------------- */

	const handleFieldChange = (fieldKey: string, value: string | string[]) => {
		setFormValues((previousValues) => ({
			...previousValues,
			[fieldKey]: value,
		}));
	};

	/* ------------------------ Handle Checkbox Change ------------------------ */

	const handleCheckboxChange = (fieldKey: string, option: string, checked: boolean) => {
		setFormValues((previousValues) => {
			const currentValue = previousValues[fieldKey];

			const currentValues = Array.isArray(currentValue) ? currentValue : [];

			return {
				...previousValues,

				[fieldKey]: checked ? [...currentValues, option] : currentValues.filter((value) => value !== option),
			};
		});
	};

	/* ------------------------- Registration Mutation ------------------------ */

	const registrationMutation = useMutation<RegistrationSuccessResponse, unknown, RegistrationRequest>({
		mutationFn: async (payload) => {
			const response = await api.post<RegistrationSuccessResponse>("/registrations", payload);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: response.message,
			});

			/* ------------------------- Reset All Fields ------------------------- */

			setFullName("");
			setEmail("");
			setFormValues({});
		},

		onError: (error) => {
			if (axios.isAxiosError<RegistrationErrorResponse>(error)) {
				const responseData = error.response?.data;

				if (responseData?.data) {
					const validationMessage = Object.values(responseData.data)[0];

					const errorMessage = validationMessage ?? responseData.message ?? "Registration failed.";

					toast.error(errorMessage, {
						toastId: errorMessage,
					});

					return;
				}

				const errorMessage = responseData?.message ?? "Unable to submit registration. Please try again.";

				toast.error(errorMessage, {
					toastId: errorMessage,
				});

				return;
			}

			toast.error("An unexpected error occurred. Please try again.", {
				toastId: "An unexpected error occurred. Please try again.",
			});
		},
	});

	/* ------------------------------ Loading UI ------------------------------ */

	if (isPending) {
		return (
			<div className="d-flex align-items-center justify-content-center" style={{ minHeight: "100vh" }}>
				<div className="text-center">
					<span className="spinner-border text-primary" role="status" aria-hidden="true" />

					<p className="text-muted mt-3 mb-0">Loading registration form...</p>
				</div>
			</div>
		);
	}

	/* ------------------------------- Error UI ------------------------------- */

	if (isError || !formData?.data) {
		return (
			<div className="container d-flex align-items-center justify-content-center py-5" style={{ minHeight: "100vh" }}>
				<div className="card border-0 shadow-sm text-center w-100" style={{ maxWidth: "520px" }}>
					<div className="card-body p-4 p-md-5">
						<div className="mb-3">
							<i className="ti ti-alert-triangle fs-1 text-danger" />
						</div>

						<h4 className="fw-semibold mb-2">Registration Form Unavailable</h4>

						<p className="text-muted mb-0">
							Unable to load this registration form. Please check the link and try again.
						</p>
					</div>
				</div>
			</div>
		);
	}

	const registrationForm = formData.data;

	/* --------------------------- Published Check --------------------------- */

	if (!registrationForm.isPublished) {
		return (
			<div className="container d-flex align-items-center justify-content-center py-5" style={{ minHeight: "100vh" }}>
				<div className="card border-0 shadow-sm text-center w-100" style={{ maxWidth: "520px" }}>
					<div className="card-body p-4 p-md-5">
						<div className="mb-3">
							<i className="ti ti-lock fs-1 text-warning" />
						</div>

						<h4 className="fw-semibold mb-2">Registration Not Available</h4>

						<p className="text-muted mb-0">This registration form has not been published yet.</p>
					</div>
				</div>
			</div>
		);
	}

	/* ----------------------- Sort Fields by Display Order ------------------- */

	const sortedFields = [...registrationForm.formFields].sort(
		(firstField, secondField) => firstField.displayOrder - secondField.displayOrder
	);

	/* ----------------------------- Handle Submit ---------------------------- */

	const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
		event.preventDefault();

		if (registrationMutation.isPending) {
			return;
		}

		/* -------------------------- Validate Session -------------------------- */

		if (!sessionId) {
			toast.error("Invalid registration session.", {
				toastId: "invalid-registration-session",
			});

			return;
		}

		const parsedSessionId = Number(sessionId);

		if (!Number.isInteger(parsedSessionId) || parsedSessionId <= 0) {
			toast.error("Invalid registration session.", {
				toastId: "invalid-registration-session",
			});

			return;
		}

		/* -------------------- Validate Mandatory Full Name -------------------- */

		const trimmedFullName = fullName.trim();

		if (!trimmedFullName) {
			toast.error("Full Name is required.", {
				toastId: "full-name-required",
			});

			return;
		}

		/* ---------------------- Validate Mandatory Email ---------------------- */

		const trimmedEmail = email.trim();

		if (!trimmedEmail) {
			toast.error("Email address is required.", {
				toastId: "email-required",
			});

			return;
		}

		/* ----------------------- Validate Email Format ------------------------ */

		const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

		if (!emailPattern.test(trimmedEmail)) {
			toast.error("Please enter a valid email address.", {
				toastId: "invalid-email-address",
			});

			return;
		}

		/* ---------------- Validate Dynamic Required Fields ---------------- */

		const missingRequiredField = registrationForm.formFields.find((field) => {
			if (!field.isRequired) {
				return false;
			}

			const value = formValues[field.fieldKey];

			if (Array.isArray(value)) {
				return value.length === 0;
			}

			return !value?.trim();
		});

		if (missingRequiredField) {
			const errorMessage = `${missingRequiredField.fieldLabel} is required!`;

			toast.error(errorMessage, {
				toastId: errorMessage,
			});

			return;
		}

		/* -------------------- Normalize Dynamic Values -------------------- */

		const normalizedFormData = Object.entries(formValues).reduce<Record<string, string>>(
			(accumulator, [fieldKey, value]) => {
				accumulator[fieldKey] = Array.isArray(value) ? value.join(", ") : value.trim();

				return accumulator;
			},
			{}
		);

		/* ------------------------- Create Payload ------------------------- */

		const payload: RegistrationRequest = {
			sessionId: parsedSessionId,
			fullName: trimmedFullName,
			email: trimmedEmail,
			formData: normalizedFormData,
		};

		/* --------------------------- Submit API --------------------------- */

		registrationMutation.mutate(payload);
	};

	/* ------------------------------- Main UI -------------------------------- */

	return (
		<div
			className="py-4 py-md-5"
			style={{
				minHeight: "100vh",
				backgroundColor: "#f8f9fa",
			}}
		>
			<div className="container">
				<div
					className="card border-0 shadow-sm mx-auto overflow-hidden"
					style={{
						maxWidth: "850px",
						borderRadius: "16px",
					}}
				>
					{/* ----------------------------- Header ----------------------------- */}

					<div className="card-header bg-primary border-0 p-4 p-md-5">
						<div className="d-flex align-items-start justify-content-between gap-3">
							<div>
								<div className="d-flex align-items-center gap-2 mb-3">
									<span className="badge bg-white text-primary">Registration Form</span>
								</div>

								<h2 className="text-white fw-semibold mb-2">{registrationForm.formTitle}</h2>

								<p className="text-white opacity-75 mb-0">
									Please complete all required fields before submitting your registration.
								</p>
							</div>

							<div className="d-none d-md-block">
								<i className="ti ti-forms fs-1 text-white opacity-75" />
							</div>
						</div>
					</div>

					{/* ------------------------------ Body ------------------------------ */}

					<div className="card-body p-4 p-md-5">
						<form onSubmit={handleSubmit}>
							{/* ========================================================== */}
							{/*            DEFAULT MANDATORY SYSTEM FIELDS                 */}
							{/* ========================================================== */}

							<div className="border-bottom pb-4 mb-4">
								<label htmlFor="registration-full-name" className="form-label fw-semibold mb-2">
									Full Name
									<span className="text-danger ms-1">*</span>
								</label>

								<input
									id="registration-full-name"
									type="text"
									name="fullName"
									className="form-control form-control-lg"
									placeholder="Enter your full name"
									required
									autoComplete="name"
									value={fullName}
									onChange={(event) => setFullName(event.target.value)}
								/>
							</div>

							<div className="border-bottom pb-4 mb-4">
								<label htmlFor="registration-email" className="form-label fw-semibold mb-2">
									Email Address
									<span className="text-danger ms-1">*</span>
								</label>

								<input
									id="registration-email"
									type="email"
									name="email"
									className="form-control form-control-lg"
									placeholder="Enter your email address"
									required
									autoComplete="email"
									value={email}
									onChange={(event) => setEmail(event.target.value)}
								/>
							</div>

							{/* ========================================================== */}
							{/*                    DYNAMIC API FIELDS                      */}
							{/* ========================================================== */}

							{sortedFields.map((field, index) => {
								let fieldOptions: string[] = [];

								try {
									const parsedOptions = field.optionsJson ? JSON.parse(field.optionsJson) : [];

									fieldOptions = Array.isArray(parsedOptions) ? parsedOptions : [];
								} catch {
									fieldOptions = [];
								}

								return (
									<div
										key={field.id}
										className={index !== sortedFields.length - 1 ? "border-bottom pb-4 mb-4" : "mb-4"}
									>
										{/* ---------------- Field Label ---------------- */}

										<label htmlFor={`field-${field.id}`} className="form-label fw-semibold mb-2">
											{field.fieldLabel}

											{field.isRequired && <span className="text-danger ms-1">*</span>}
										</label>

										{/* ---------------- TEXT ---------------- */}

										{field.fieldType === "TEXT" && (
											<input
												id={`field-${field.id}`}
												type="text"
												name={field.fieldKey}
												className="form-control form-control-lg"
												placeholder={field.placeholder ?? `Enter ${field.fieldLabel}`}
												required={field.isRequired}
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
											/>
										)}

										{/* ---------------- EMAIL ---------------- */}

										{field.fieldType === "EMAIL" && (
											<input
												id={`field-${field.id}`}
												type="email"
												name={field.fieldKey}
												className="form-control form-control-lg"
												placeholder={field.placeholder ?? "Enter email address"}
												required={field.isRequired}
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
											/>
										)}

										{/* ---------------- MOBILE NUMBER ---------------- */}

										{field.fieldType === "MOBILE_NUMBER" && (
											<input
												id={`field-${field.id}`}
												type="tel"
												name={field.fieldKey}
												className="form-control form-control-lg"
												placeholder={field.placeholder ?? "Enter your mobile number"}
												required={field.isRequired}
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
											/>
										)}

										{/* ---------------- DATE ---------------- */}

										{field.fieldType === "DATE" && (
											<input
												id={`field-${field.id}`}
												type="date"
												name={field.fieldKey}
												className="form-control form-control-lg"
												required={field.isRequired}
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
											/>
										)}

										{/* ---------------- TEXTAREA ---------------- */}

										{field.fieldType === "TEXTAREA" && (
											<textarea
												id={`field-${field.id}`}
												name={field.fieldKey}
												rows={4}
												className="form-control"
												placeholder={field.placeholder ?? `Enter ${field.fieldLabel}`}
												required={field.isRequired}
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
											/>
										)}

										{/* ---------------- DROPDOWN ---------------- */}

										{field.fieldType === "DROPDOWN" && (
											<select
												id={`field-${field.id}`}
												name={field.fieldKey}
												className="form-select form-select-lg"
												value={(formValues[field.fieldKey] as string) ?? ""}
												onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
												required={field.isRequired}
											>
												<option value="" disabled>
													{field.placeholder?.trim() || `Select ${field.fieldLabel}`}
												</option>

												{fieldOptions.map((option, optionIndex) => (
													<option key={`${field.id}-${optionIndex}`} value={option}>
														{option}
													</option>
												))}
											</select>
										)}

										{/* ---------------- RADIO BUTTON ---------------- */}

										{field.fieldType === "RADIO_BUTTON" && (
											<div className="d-flex flex-column gap-2" role="radiogroup" aria-label={field.fieldLabel}>
												{fieldOptions.map((option, optionIndex) => {
													const optionId = `field-${field.id}-radio-${optionIndex}`;

													return (
														<label
															key={optionId}
															htmlFor={optionId}
															className="border rounded-3 p-3 d-flex align-items-center"
															style={{
																cursor: "pointer",
															}}
														>
															<input
																id={optionId}
																type="radio"
																name={field.fieldKey}
																value={option}
																className="form-check-input mt-0 me-3"
																checked={formValues[field.fieldKey] === option}
																onChange={(event) => handleFieldChange(field.fieldKey, event.target.value)}
																required={field.isRequired}
															/>

															<span className="fw-medium">{option}</span>
														</label>
													);
												})}
											</div>
										)}

										{/* ---------------- CHECKBOX ---------------- */}

										{field.fieldType === "CHECKBOX" && (
											<div className="d-flex flex-column gap-2">
												{fieldOptions.map((option, optionIndex) => {
													const optionId = `field-${field.id}-checkbox-${optionIndex}`;

													const currentValue = formValues[field.fieldKey];

													const isChecked = Array.isArray(currentValue) && currentValue.includes(option);

													return (
														<label
															key={optionId}
															htmlFor={optionId}
															className="border rounded-3 p-3 d-flex align-items-center"
															style={{
																cursor: "pointer",
															}}
														>
															<input
																id={optionId}
																type="checkbox"
																name={field.fieldKey}
																value={option}
																className="form-check-input mt-0 me-3"
																checked={isChecked}
																onChange={(event) => handleCheckboxChange(field.fieldKey, option, event.target.checked)}
															/>

															<span className="fw-medium">{option}</span>
														</label>
													);
												})}
											</div>
										)}
									</div>
								);
							})}

							{/* ---------------- Submit Section ---------------- */}

							<div className="d-flex flex-column flex-sm-row align-items-sm-center justify-content-between gap-3 pt-3">
								<p className="text-muted small mb-0">
									<span className="text-danger">*</span> Required fields
								</p>

								<button type="submit" className="btn btn-primary btn-lg px-4" disabled={registrationMutation.isPending}>
									{registrationMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />
											Submitting...
										</>
									) : (
										<>
											Submit Registration
											<i className="ti ti-arrow-right ms-2" />
										</>
									)}
								</button>
							</div>
						</form>
					</div>
				</div>

				{/* ----------------------------- Footer ----------------------------- */}

				<p className="text-center text-muted small mt-4 mb-0">
					Please review your information carefully before submitting.
				</p>
			</div>

			<ToastContainer
				position="top-right"
				autoClose={4000}
				newestOnTop
				closeOnClick
				rtl={false}
				pauseOnFocusLoss
				draggable
				pauseOnHover
				theme="colored"
				limit={3}
			/>
		</div>
	);
};

export default PublicRegistrationForm;

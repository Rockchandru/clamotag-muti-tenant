import { ReloadOutlined, UserAddOutlined } from "@ant-design/icons";
import { Button, ConfigProvider, Input, Select, theme as antdTheme } from "antd";
import { useState } from "react";
import { useSelector } from "react-redux";
import api from "../../../api";

import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import DESIGNATION_OPTIONS from "./DESIGNATION_OPTIONS.json";
import { LOCATION_OPTIONS } from "./LOCATION_OPTIONS";
import Can from "../../../core/rbac/Can";

interface StaffForm {
	employeeNumber: string;
	cardNumber: string;
	name: string;
	clientCode: string;
	designation: string;
	location: string;
	state: string;
	country: string;
	status: string;
}

const STATE_OPTIONS = [
	"Andhra Pradesh",
	"Arunachal Pradesh",
	"Assam",
	"Bihar",
	"Chhattisgarh",
	"Goa",
	"Gujarat",
	"Haryana",
	"Himachal Pradesh",
	"Jharkhand",
	"Karnataka",
	"Kerala",
	"Madhya Pradesh",
	"Maharashtra",
	"Manipur",
	"Meghalaya",
	"Mizoram",
	"Nagaland",
	"Odisha",
	"Punjab",
	"Rajasthan",
	"Sikkim",
	"Tamil Nadu",
	"Telangana",
	"Tripura",
	"Uttar Pradesh",
	"Uttarakhand",
	"West Bengal",
];

const COUNTRY_OPTIONS = ["India", "USA", "UK", "Canada"];

const AddStaff = () => {
	const [loading, setLoading] = useState(false);

	const [designationOptions, setDesignationOptions] = useState<string[]>([
		...new Set(DESIGNATION_OPTIONS.DESIGNATION_OPTIONS),
	]);

	const [formData, setFormData] = useState<StaffForm>({
		employeeNumber: "",
		cardNumber: "",
		name: "",
		clientCode: "",
		designation: "",
		location: "",
		state: "",
		country: "",
		status: "",
	});
	const [errors, setErrors] = useState<Partial<StaffForm>>({});

	// theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	/* navigate */
	const navigate = useNavigate();

	/* HandleChange Funtion */
	const handleChange = (field: keyof StaffForm, value: string) => {
		setFormData((prev) => ({
			...prev,
			[field]: value,
		}));

		// Live Validation
		validateField(field, value);
	};

	// live Field Validate
	const validateField = (field: keyof StaffForm, value: string) => {
		let error = "";

		switch (field) {
			case "employeeNumber":
				if (!value.trim()) {
					error = "Employee Number is required!";
				}
				break;

			case "cardNumber":
				if (!value.trim()) {
					error = "Card Number is required!";
				}
				break;

			case "name":
				if (!value.trim()) {
					error = "Name is required!";
				}
				break;

			case "clientCode": {
				const clientCode = value.trim();

				if (!clientCode) {
					error = "Client Code is required!";
				} else if (!/^\d+$/.test(clientCode)) {
					error = "Client Code must contain numbers only!";
				} else if (clientCode.length > 6) {
					error = "Client Code must not exceed 6 digits!";
				}
				break;
			}

			case "designation":
				if (!value.trim()) {
					error = "Please select a designation!";
				}
				break;

			case "location":
				if (!value.trim()) {
					error = "Location is required!";
				}
				break;

			case "state":
				if (!value.trim()) {
					error = "Please select a state!";
				}
				break;

			case "country":
				if (!value.trim()) {
					error = "Please select a country!";
				}
				break;

			default:
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* submit Validation Funtions */
	const validateForm = () => {
		const newErrors: Partial<Record<keyof StaffForm, string>> = {};

		// Employee Number
		if (!formData.employeeNumber.trim()) {
			newErrors.employeeNumber = "Employee Number is required!";
		}

		// Card Number
		if (!formData.cardNumber.trim()) {
			newErrors.cardNumber = "Card Number is required!";
		}

		// Name
		if (!formData.name.trim()) {
			newErrors.name = "Name is required!";
		}

		// Client Code
		const clientCode = formData.clientCode.trim();

		if (!clientCode) {
			newErrors.clientCode = "Client Code is required!";
		} else if (!/^\d+$/.test(clientCode)) {
			newErrors.clientCode = "Client Code must contain numbers only!";
		} else if (clientCode.length > 6) {
			newErrors.clientCode = "Client Code must not exceed 6 digits!";
		}

		// Designation
		if (!formData.designation.trim()) {
			newErrors.designation = "Please select a designation!";
		}

		// Location
		if (!formData.location.trim()) {
			newErrors.location = "Location is required!";
		}

		// State
		if (!formData.state.trim()) {
			newErrors.state = "Please select a state!";
		}

		// Country
		if (!formData.country.trim()) {
			newErrors.country = "Please select a country!";
		}

		setErrors(newErrors);

		if (Object.keys(newErrors).length > 0) {
			toast.error(Object.values(newErrors)[0], {
				toastId: "validation-error",
			});
			return false;
		}

		return true;
	};
	/* Handle Submit */
	const handleSubmit = async (e: React.FormEvent<HTMLFormElement>) => {
		e.preventDefault();

		if (!validateForm()) {
			return;
		}

		try {
			setLoading(true);

			// API CALL
			const response = await api.post("/staffs", formData);

			if (response?.status === 200 || response?.status === 201) {
				toast.success("Staff updated successfully", {
					autoClose: 2000,
				});
				setTimeout(() => {
					navigate(`/staffs/view/${formData.employeeNumber}`);
				}, 2000);

				setFormData({
					employeeNumber: "",
					cardNumber: "",
					name: "",
					clientCode: "",
					designation: "",
					location: "",
					state: "",
					country: "",
					status: "",
				});
				setErrors({});
			}
		} catch (err: any) {
			toast.error(err?.response?.data?.error || "Failed to add staff");
		} finally {
			setLoading(false);
		}
	};

	// Reset Function

	const handleReset = () => {
		setFormData({
			employeeNumber: "",
			cardNumber: "",
			name: "",
			clientCode: "",
			designation: "",
			location: "",
			state: "",
			country: "",
			status: "",
		});

		setErrors({});
	};

	return (
		<div>
			<div className="card border-1 shadow-sm mt-3 bg-body">
				<div className="card-header bg-transparent border-0 pt-4 px-4">
					<h4 className="mb-0 fw-medium">
						{" "}
						<UserAddOutlined className="pe-1" /> Add Staff
					</h4>
				</div>

				<div className="card-body p-4">
					<form onSubmit={handleSubmit}>
						<div className="card px-4 py-3">
							<div className="row g-4">
								{/* Employee Number */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Employee Number <span className="text-danger">*</span>
									</label>

									<input
										type="text"
										className={`form-control ${errors.employeeNumber ? "is-invalid" : ""}`}
										placeholder="Enter employee number"
										value={formData.employeeNumber}
										onChange={(e) => handleChange("employeeNumber", e.target.value)}
									/>
									{errors.employeeNumber && <div className="invalid-feedback d-block">{errors.employeeNumber}</div>}
								</div>

								{/* Card Number */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Card Number <span className="text-danger">*</span>
									</label>

									<input
										type="text"
										className={`form-control ${errors.cardNumber ? "is-invalid" : ""}`}
										placeholder="Enter card number"
										value={formData.cardNumber}
										onChange={(e) => handleChange("cardNumber", e.target.value)}
									/>
									{errors.cardNumber && <div className="invalid-feedback d-block">{errors.cardNumber}</div>}
								</div>

								{/* Name */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Employee Name <span className="text-danger">*</span>
									</label>

									<input
										type="text"
										className={`form-control ${errors.name ? "is-invalid" : ""}`}
										placeholder="Enter employee name"
										value={formData.name}
										onChange={(e) => handleChange("name", e.target.value)}
									/>
									{errors.name && <div className="invalid-feedback d-block">{errors.name}</div>}
								</div>

								{/* Client Code */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Client Code <span className="text-danger">*</span>
									</label>

									<input
										type="text"
										className={`form-control ${errors.clientCode ? "is-invalid" : ""}`}
										placeholder="Enter client code"
										value={formData.clientCode}
										onChange={(e) => handleChange("clientCode", e.target.value)}
									/>
									{errors.clientCode && <div className="invalid-feedback d-block">{errors.clientCode}</div>}
								</div>

								{/* Designation */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Designation <span className="text-danger">*</span>
									</label>

									<Select
										size="large"
										showSearch
										allowClear
										placeholder="Select Designation"
										className="w-100"
										value={formData.designation || undefined}
										onChange={(value) => handleChange("designation", value || "")}
										optionFilterProp="label"
										status={errors.designation ? "error" : ""}
										popupRender={(menu) => (
											<>
												{menu}

												<div className="border-top p-2">
													<Input
														className="bg-body-tertiary text-dark"
														placeholder="Add New Designation"
														onPressEnter={(e) => {
															const newDesignation = e.currentTarget.value.trim();

															if (!newDesignation) return;

															const exists = designationOptions.some(
																(item) => item.toLowerCase() === newDesignation.toLowerCase()
															);

															if (!exists) {
																setDesignationOptions((prev) => {
																	const updated = [...prev, newDesignation];
																	setTimeout(() => {
																		handleChange("designation", newDesignation);
																	}, 0);

																	return updated;
																});
															} else {
																handleChange("designation", newDesignation);
															}

															e.currentTarget.value = "";
														}}
													/>
												</div>
											</>
										)}
										options={designationOptions.map((designation) => ({
											label: designation,
											value: designation,
										}))}
									/>
									{errors.designation && <div className="invalid-feedback d-block">{errors.designation}</div>}
								</div>

								{/* Location */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Location <span className="text-danger">*</span>
									</label>
									<Select
										size="large"
										showSearch
										allowClear
										placeholder="Select Location"
										className="w-100"
										value={formData.location || undefined}
										onChange={(value) => handleChange("location", value || "")}
										status={errors.location ? "error" : undefined}
										options={[...new Set(LOCATION_OPTIONS)].map((location) => ({
											label: location,
											value: location,
										}))}
									/>

									{errors.location && <div className="invalid-feedback d-block">{errors.location}</div>}
								</div>

								{/* State */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										State <span className="text-danger">*</span>
									</label>

									<ConfigProvider
										theme={{
											algorithm: theme === "light" ? antdTheme.defaultAlgorithm : antdTheme.darkAlgorithm,
										}}
									>
										<Select
											size="large"
											placeholder="Select State"
											showSearch
											allowClear
											optionFilterProp="label"
											className="w-100"
											status={errors.state ? "error" : ""}
											value={formData.state || undefined}
											onChange={(value) => handleChange("state", value || "")}
											options={STATE_OPTIONS.map((state) => ({
												label: state,
												value: state,
											}))}
										/>
										{errors.state && <div className="invalid-feedback d-block">{errors.state}</div>}
									</ConfigProvider>
								</div>

								{/* Country */}
								<div className="col-md-6">
									<label className="form-label fw-semibold">
										Country <span className="text-danger">*</span>
									</label>

									<ConfigProvider
										theme={{
											algorithm: theme === "light" ? antdTheme.defaultAlgorithm : antdTheme.darkAlgorithm,
										}}
									>
										<Select
											size="large"
											placeholder="Select Country"
											className="w-100"
											showSearch
											allowClear
											optionFilterProp="label"
											value={formData.country || undefined}
											status={errors.country ? "error" : ""}
											onChange={(value) => handleChange("country", value || "")}
											options={COUNTRY_OPTIONS.map((country) => ({
												label: country,
												value: country,
											}))}
										/>
										{errors.country && <div className="invalid-feedback d-block">{errors.country}</div>}
									</ConfigProvider>
								</div>
							</div>
						</div>

						{/* Submit Button */}

						<div className="d-flex justify-content-end gap-2 mt-3">
							<button type="reset" className="btn btn-danger btn-lg " disabled={loading} onClick={handleReset}>
								<ReloadOutlined className="me-1" />
								Reset
							</button>
							{/* Reset Button */}
							<Can action="create" module="staff_management" >
								<Button type="primary" size="large" htmlType="submit" loading={loading} disabled={loading}>
								<UserAddOutlined />
								Add Staff
							</Button>
							</Can>
						</div>
					</form>
				</div>
			</div>
		</div>
	);
};

export default AddStaff;

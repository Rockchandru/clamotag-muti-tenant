import { UserSwitchOutlined } from "@ant-design/icons";
import { Button, ConfigProvider, Input, Select, Spin, theme as antdTheme } from "antd";
import { useEffect, useState } from "react";
import { useSelector } from "react-redux";
import { useNavigate, useParams } from "react-router-dom";
import api from "../../../api";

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
	statusOfTheEmp: string;
	statusLabel: string;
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

const EditStaff = () => {
	/* Params */
	const { employeeNumber } = useParams();

	/* Navigate */
	const navigate = useNavigate();

	/* States */
	const [loading, setLoading] = useState(false);
	const [updateLoading, setUpdateLoading] = useState(false);

	const [designationOptions, setDesignationOptions] = useState<string[]>([
		...new Set(DESIGNATION_OPTIONS.DESIGNATION_OPTIONS),
	]);

	const [errors, setErrors] = useState<Partial<Record<keyof StaffForm, string>>>({});

	/* Form State */
	const [formData, setFormData] = useState<StaffForm>({
		employeeNumber: "",
		cardNumber: "",
		name: "",
		clientCode: "",
		designation: "",
		location: "",
		state: "",
		country: "",
		statusOfTheEmp: "",
		statusLabel: "",
	});

	// theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	/* Handle Change */
	const handleChange = (field: keyof StaffForm, value: string) => {
		setFormData((prev) => ({
			...prev,
			[field]: value,
		}));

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

	/* Fetch Staff */
	const fetchStaff = async () => {
		try {
			setLoading(true);

			const res = await api.get("/staffs/search", {
				params: {
					employeeNumber,
				},
			});
			const staff = res.data?.[0];

			if (!staff) {
				toast.error("Staff not found",{toastId:"Staff Not found!"});
				navigate("/staffs");
				return;
			}
			setFormData({
				employeeNumber: staff.employeeNumber || "",
				cardNumber: staff.cardNumber || "",
				name: staff.name || "",
				clientCode: staff.clientCode || "",
				designation: staff.designation || "",
				location: staff.location || "",
				state: staff.state || "",
				country: staff.country || "",
				statusOfTheEmp: staff.statusOfTheEmp || "",
				statusLabel: "",
			});
		} catch (err: any) {
			console.error(err);
		} finally {
			setLoading(false);
		}
	};

	/* Initial Load */
	useEffect(() => {
		if (employeeNumber) {
			fetchStaff();
		}
		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [employeeNumber]);

	/* Update Staff */
	const handleUpdate = async (e: React.FormEvent<HTMLFormElement>) => {
		e.preventDefault();
		if (!formData.employeeNumber.trim()) {
			toast.error("Employee Number is required", {
				toastId: "employee-number-required",
			});
			return;
		}

		if (!formData.cardNumber.trim()) {
			toast.error("Card Number is required", {
				toastId: "card-number-required",
			});
			return;
		}

		if (!formData.name.trim()) {
			toast.error("EmployeeName is required", {
				toastId: "employeename-required",
			});
			return;
		}

		if (!formData.clientCode.trim()) {
			toast.error("Client Code is required", {
				toastId: "client-code-required",
			});
			return;
		}

		if (!/^\d+$/.test(formData.clientCode.trim())) {
			toast.error("Client Code must contain numbers only", {
				toastId: "client-code-numbers-only",
			});
			return;
		}

		if (formData.clientCode.trim().length > 6) {
			toast.error("Client Code must not exceed 6 digits", {
				toastId: "client-code-max-length",
			});
			return;
		}

		if (!formData.designation.trim()) {
			toast.error("Please select a designation", {
				toastId: "designation-required",
			});
			return;
		}

		if (!formData.location.trim()) {
			toast.error("Location is required", {
				toastId: "location-required",
			});
			return;
		}

		if (!formData.state) {
			toast.error("Please select a state", {
				toastId: "state-required",
			});
			return;
		}

		if (!formData.country) {
			toast.error("Please select a country", {
				toastId: "country-required",
			});
			return;
		}

		if (!formData.statusOfTheEmp && formData.statusOfTheEmp !== "") {
			toast.error("Please select a status", {
				toastId: "status-required",
			});
			return;
		}
		try {
			setUpdateLoading(true);

			await api.put(`/staffs`, formData);
			toast.success("Staff updated successfully");
			setTimeout(() => {
				navigate(`/staffs/view/${formData.employeeNumber}`);
			}, 1000);
		} catch (err: any) {
			console.log("🚀 ~ handleUpdate ~ err:", err);
			toast.error(err?.response?.data?.error || "Failed to add staff");
		} finally {
			setUpdateLoading(false);
		}
	};

	if (loading) {
		return (
			<div
				className="d-flex justify-content-center flex-column gap-3 align-items-center"
				style={{ minHeight: "300px" }}
			>
				<Spin size="large" />
				<span>Loading ...</span>
			</div>
		);
	}

	return (
		<div className="card border-1 shadow-sm mt-3 bg-body">
			<div className="card-header bg-transparent border-0 pt-4 px-4">
				<h4 className="mb-0 fw-medium">
					<UserSwitchOutlined className="pe-1" />
					Update Staff
				</h4>
			</div>

			<div className="card-body">
				<form onSubmit={handleUpdate}>
					<div className="row g-4">
						{/* Employee Number */}
						<div className="col-md-6">
							<label className="form-label fw-semibold">
								Employee Number <span className="text-danger">*</span>
							</label>

							<input
								type="text"
								disabled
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
								disabled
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
								placeholder="Enter Employee name"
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
						{/* Status */}
						<div className="col-md-6">
							<label className="form-label fw-semibold">
								Status <span className="text-danger">*</span>
							</label>

							<select
								className="form-select"
								value={formData.statusOfTheEmp === "" ? "ACTIVE" : "INACTIVE"}
								onChange={(e) => handleChange("statusOfTheEmp", e.target.value === "INACTIVE" ? "Relieved" : "")}
								required
							>
								<option value="ACTIVE">ACTIVE</option>

								<option value="INACTIVE">INACTIVE</option>
							</select>
						</div>
					</div>

					{/* Submit Button */}
					<div className="d-flex justify-content-end mt-4 gap-3">
						<Button type="primary" danger onClick={() => navigate(-1)} size="large" htmlType="button">
							Cancel
						</Button>
						<Can action="edit" module="staff_management" >
							<Button type="primary" size="large" htmlType="submit" loading={updateLoading} disabled={updateLoading}>
							Update Staff
						</Button>
						</Can>
					</div>
				</form>
			</div>
		</div>
	);
};

export default EditStaff;

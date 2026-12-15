import { useQueryClient } from "@tanstack/react-query";
import axios from "axios";
import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import ImageWithBasePath from "../../../components/image-with-base-path";
import { setAuth } from "../../../core/redux/AuthState/AuthSlice";
import { useAppDispatch } from "../../../core/redux/store";
import { all_routes } from "../../../routes/all_routes";
import type { ApiResponse, LoginResponse } from "./loginTypes";
import nurseImg from "../../../assets/img/nurselogin/nurse-img.jpg";
import ClamotagLogo from "../../../assets/img/clamotagLogo/clamotag-Lightmode.png"
import "./login.scss";
import {
	getStoredAuth,
	hasValidAccessToken,
} from "../../../core/auth/authStorage";

type LoginType = "tenant" | "master";

/* -------------------------------- Toast IDs -------------------------------- */

const TOAST_IDS = {
	EMAIL_REQUIRED: "login-email-required",
	PASSWORD_REQUIRED: "login-password-required",
	CLIENT_CODE_REQUIRED: "login-client-code-required",
	LOGIN_SUCCESS: "login-success",
	LOGIN_ERROR: "login-error",
	ACCESS_TOKEN_MISSING: "access-token-missing",
} as const;

const Login = () => {
	const [showPassword, setShowPassword] = useState(false);
	const [email, setEmail] = useState("");
	const [password, setPassword] = useState("");
	const [clientCode, setClientCode] = useState("");
	const [isLoading, setIsLoading] = useState(false);
	const [loginType, setLoginType] = useState<LoginType>("tenant");
	const [clientCodeError, setClientCodeError] = useState("");

	const dispatch = useAppDispatch();

	/* ---------------------------------- Base ---------------------------------- */

	const BASE_API = import.meta.env.VITE_API_BASE;

	/* -------------------------------- Navigate -------------------------------- */

	const navigate = useNavigate();

	/* ------------------------------- QueryClient ------------------------------ */

	const queryClient = useQueryClient();

	/* ------------------------------- Validation ------------------------------- */

	const validateForm = () => {
		if (!email.trim()) {
			toast.error("Email is required", {
				toastId: TOAST_IDS.EMAIL_REQUIRED,
			});

			return false;
		}

		if (!password.trim()) {
			toast.error("Password is required", {
				toastId: TOAST_IDS.PASSWORD_REQUIRED,
			});

			return false;
		}

		if (loginType === "tenant" && !clientCode.trim()) {
			setClientCodeError("Client Code is required for Tenant Login");

			toast.error("Client Code is required for Tenant Login", {
				toastId: TOAST_IDS.CLIENT_CODE_REQUIRED,
			});

			return false;
		}

		return true;
	};

	/* ---------------------------------- Login --------------------------------- */

	const handleLogin = async () => {
		if (!validateForm()) return;

		try {
			setIsLoading(true);

			const credentials = {
				username: email.trim(),
				password,
				...(loginType === "tenant"
					? {
						clientCode: clientCode.trim(),
					}
					: {}),
			};

			const response = await axios.post<ApiResponse<LoginResponse>>(
				`${BASE_API}/auth/login`,
				credentials
			);

			const loginData = response.data.data;

			if (!loginData?.accessToken) {
				throw new Error("Access token missing");
			}

			/*
             * Clear previous cached API data before
             * storing the newly authenticated user.
             */
			queryClient.clear();

			dispatch(setAuth(loginData));

			toast.success("Login successful", {
				toastId: TOAST_IDS.LOGIN_SUCCESS,
			});

			navigate(
				loginData.userType === "MASTERADMIN"
					? all_routes.hierarchyOverview
					: all_routes.dashboard,
				{
					replace: true,
				}
			);
		} catch (error: any) {
			const errorMessage =
				error?.response?.data?.message ||
				error?.message ||
				"Invalid email or password";

			toast.error(errorMessage, {
				toastId:
					errorMessage === "Access token missing"
						? TOAST_IDS.ACCESS_TOKEN_MISSING
						: TOAST_IDS.LOGIN_ERROR,
			});
		} finally {
			setIsLoading(false);
		}
	};

	/* ---------------------------- Existing Session ---------------------------- */

	useEffect(() => {
		if (hasValidAccessToken()) {
			const storedAuth = getStoredAuth();

			navigate(
				storedAuth?.userType === "MASTERADMIN"
					? all_routes.hierarchyOverview
					: all_routes.dashboard,
				{
					replace: true,
				}
			);
		}
	}, [navigate]);

	/* ---------------------------- Login Type Switch --------------------------- */

	const selectLoginType = (type: LoginType) => {
		setLoginType(type);

		if (type === "master") {
			setClientCodeError("");
		}
	};

	return (
		<div className="container-fluid vh-100 login-page">
			<div className="row h-100">
				{/* Left Side */}
				<div className="col-lg-6 d-flex align-items-center h-100 justify-content-center login-panel">
					<form
						className="login-card"
						onSubmit={(event) => {
							event.preventDefault();
							handleLogin();
						}}
						noValidate
					>
						{/* Logo */}
						<div style={{scale:1.9}} className="login-logo">
							<ImageWithBasePath
							
								src={ClamotagLogo}
								className="img-fluid"
								alt="TAMSEN"
							/>
						</div>

						<h1>Welcome back</h1>

						<p className="login-subtitle">
							Sign in to your RFID management portal
						</p>

						{/* Login Type */}
						<div
							className="login-type-switch"
							role="tablist"
							aria-label="Login type"
						>
							<button
								type="button"
								role="tab"
								aria-selected={loginType === "tenant"}
								className={loginType === "tenant" ? "active" : ""}
								onClick={() => selectLoginType("tenant")}
							>
								Tenant Login
							</button>

							<button
								type="button"
								role="tab"
								aria-selected={loginType === "master"}
								className={loginType === "master" ? "active" : ""}
								onClick={() => selectLoginType("master")}
							>
								Master Admin
							</button>
						</div>

						{/* Login Information */}
						<div className="login-info" role="status">
							<i
								className="ti ti-info-circle"
								aria-hidden="true"
							/>

							<span>
                        {loginType === "tenant"
							? "Enter your hospital client code to sign in"
							: "Sign in with your Master Admin credentials"}
                     </span>
						</div>

						{/* Email / Username */}
						<div className="login-field">
							<label htmlFor="login-email">
								Email / Username
							</label>

							<div className="login-input-wrap">
								<i
									className="ti ti-mail"
									aria-hidden="true"
								/>

								<input
									id="login-email"
									type="text"
									autoComplete="username"
									placeholder="Enter your email or username"
									value={email}
									onChange={(e) => setEmail(e.target.value)}
								/>
							</div>
						</div>

						{/* Password */}
						<div className="login-field">
							<label htmlFor="login-password">
								Password
							</label>

							<div className="login-input-wrap">
								<i
									className="ti ti-lock"
									aria-hidden="true"
								/>

								<input
									id="login-password"
									type={showPassword ? "text" : "password"}
									autoComplete="current-password"
									placeholder="Enter your password"
									value={password}
									onChange={(e) => setPassword(e.target.value)}
								/>

								<button
									type="button"
									className="password-toggle"
									onClick={() =>
										setShowPassword((prev) => !prev)
									}
									aria-label={
										showPassword
											? "Hide password"
											: "Show password"
									}
								>
									<i
										className={
											showPassword
												? "ti ti-eye-off"
												: "ti ti-eye"
										}
										aria-hidden="true"
									/>
								</button>
							</div>
						</div>

						{/* Client Code */}
						{loginType === "tenant" && (
							<div className="login-field">
								<label htmlFor="client-code">
									Client Code <span>*</span>
								</label>

								<div
									className={`login-input-wrap ${
										clientCodeError ? "has-error" : ""
									}`}
								>
									<i
										className="ti ti-building-hospital"
										aria-hidden="true"
									/>

									<input
										id="client-code"
										type="text"
										autoComplete="organization"
										placeholder="e.g. 1001"
										value={clientCode}
										aria-invalid={Boolean(clientCodeError)}
										aria-describedby={
											clientCodeError
												? "client-code-error"
												: "client-code-help"
										}
										onChange={(e) => {
											setClientCode(e.target.value);

											if (clientCodeError) {
												setClientCodeError("");
											}
										}}
									/>
								</div>

								<small
									id={
										clientCodeError
											? "client-code-error"
											: "client-code-help"
									}
									className={
										clientCodeError
											? "field-error"
											: "field-help"
									}
								>
									{clientCodeError ||
										"Provided by your hospital administrator"}
								</small>
							</div>
						)}

						{/* Forgot Password */}
						<div className="forgot-password">
							<Link to={all_routes.comingSoon}>
								Forgot password?
							</Link>
						</div>

						{/* Submit */}
						<button
							type="submit"
							className="login-submit"
							disabled={isLoading}
						>
							{isLoading ? (
								<>
                           <span
							   className="spinner-border spinner-border-sm me-2"
	                           role="status"
	                           aria-hidden="true"
						   />
									Signing In...
								</>
							) : (
								<>
									<i
										className="ti ti-login-2"
										aria-hidden="true"
									/>
									Sign In
								</>
							)}
						</button>

						{/* Support */}
						<p className="login-support">
							Need an account?

							<a
								href="https://www.tamsen.in/"
								target="_blank"
								rel="noreferrer"
							>
								Contact Support
							</a>
						</p>
					</form>
				</div>

				{/* Right Side */}
				<div className="col-lg-6 d-none p-0 border-start border-2 d-lg-flex">
					<div className="position-relative w-100 h-100">
						<ImageWithBasePath
							src={nurseImg}
							alt="doctor"
							className="w-100 h-100 object-fit-cover"
						/>

						<div
							style={{
								top: "55px",
							}}
							className="w-100 opacity-75 position-absolute start-50 translate-middle text-center px-4"
						>
							<h3 className="fw-bold mb-3">
								Your Wellness Journey Starts Here
							</h3>

							<h6
								style={{
									fontSize: "16px",
								}}
								className="mb-0 fw-medium"
							>
								Delivering smarter workforce management for
								healthcare organizations through real-time
								monitoring, attendance tracking, and operational
								insights.
							</h6>
						</div>
					</div>
				</div>
			</div>
		</div>
	);
};

export default Login;
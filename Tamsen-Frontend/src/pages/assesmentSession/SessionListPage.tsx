import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { toast } from "react-toastify";

import { Tooltip } from "antd";
import dayjs from "dayjs";
import api from "../../api";
import { all_routes } from "../../routes/all_routes";

import CountUp from "react-countup";
import "../../assets/css/FormBuilder.css";
import { useDebouncedValue } from "../../hooks/useDebouncedValue";
import Can from "../../core/rbac/Can";

interface Session {
	id: number;
	sessionName: string;
	sessionCode: string;
	sessionDate: string;
	assessmentDurationMinutes: number;
	description: string;
	location: string;
	maximumParticipants: number;
	sessionStatus: "DRAFT" | "PUBLISHED" | "REGISTRATION_CLOSED" | "ACTIVE" | "COMPLETED" | "CANCELLED";
	createdBy: string;
	passingPercentage: number;
	registrationStartDate: string;
	registrationEndDate: string;
	startTime: string;
	endTime: string;
}

export interface SessionResponse {
	success: boolean;
	message: string;
	data: {
		content: Session[];
		totalElements: number;
		totalPages: number;
		currentPage: number;
		pageSize: number;
	};
}

/* ==================== FORM TYPES ==================== */

interface CreateSessionPayload {
	sessionName: string;
	description: string;
	sessionDate: string;
	startTime: string;
	endTime: string;
	location: string;
	maximumParticipants: number;
	registrationStartDate: string;
	registrationEndDate: string;
	assessmentDurationMinutes: number;
	passingPercentage: number | "";
	createdBy: string;
}

const SessionListPage = () => {
	//Navigator
	const navigate = useNavigate();

	/* ==================== STATES ==================== */

	const [keyword, setKeyword] = useState("");
	const [status, setStatus] = useState("");
	const [sessionDate, setSessionDate] = useState("");
	const [page, setPage] = useState(0);

	/* ==================== API ==================== */

	const debouncedKeyword = useDebouncedValue(keyword, 800);

	const fetchSessions = async () => {
		const { data } = await api.get<SessionResponse>("/sessions", {
			params: {
				keyword: debouncedKeyword || undefined,
				status: status || undefined,
				fromDate: sessionDate || undefined,
				toDate: sessionDate || undefined,
				page,
				size: 10,
				sort: "createdAt,desc",
			},
		});

		return data.data;
	};

	/* ==================== QUERY ==================== */

	const { data, isLoading, isError, error, refetch } = useQuery({
		queryKey: ["sessions", debouncedKeyword, status, sessionDate, page],

		queryFn: fetchSessions,

		placeholderData: (prev) => prev,

		retry: 1,
	});

	/* ==================== ERROR TOAST ==================== */

	useEffect(() => {
		if (isError) {
			toast.error(error instanceof Error ? error.message : "Unable to load sessions");
		}
	}, [isError, error]);

	/* ==================== RESET ==================== */

	const handleReset = () => {
		setKeyword("");
		setStatus("");
		setSessionDate("");
		setPage(0);

		refetch();
	};

	/* ==================== STATUS COLOR ==================== */

	const getStatusClass = (status: string) => {
		switch (status) {
			case "DRAFT":
				return "bg-orange";

			case "PUBLISHED":
				return "bg-success";

			case "ACTIVE":
				return "bg-purple";

			case "COMPLETED":
				return "bg-info";

			case "CANCELLED":
				return "bg-danger";

			default:
				return "bg-secondary";
		}
	};

	/* ----------------------------- createSesssion ----------------------------- */
	/* ==================== FORM STATE ==================== */

	const initialValues: CreateSessionPayload = {
		sessionName: "",
		description: "",
		sessionDate: "",
		startTime: "",
		endTime: "",
		location: "",
		maximumParticipants: 20,
		registrationStartDate: "",
		registrationEndDate: "",
		assessmentDurationMinutes: 30,
		passingPercentage: 70,
		createdBy: "",
	};

	const [formData, setFormData] = useState<CreateSessionPayload>(initialValues);

	const [errors, setErrors] = useState<Partial<Record<keyof CreateSessionPayload, string>>>({});

	/* ==================== HANDLE CHANGE ==================== */

	const handleChange = (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
		const { name, value } = e.target;
		const numericFields = ["maximumParticipants", "assessmentDurationMinutes", "passingPercentage"];

		setFormData((prev) => ({
			...prev,
			[name]: numericFields.includes(name) ? (value === "" ? "" : Number(value)) : value,
		}));

		// live validation

		validateField(name as keyof CreateSessionPayload, value);
	};

	/* ==================== LIVE VALIDATION ==================== */

	const validateField = (field: keyof CreateSessionPayload, value: any) => {
		let error = "";

		switch (field) {
			case "sessionName":
				if (!value.trim()) error = "Session name is required";
				break;

			case "description":
				if (!value.trim()) error = "Description is required";
				break;

			case "location":
				if (!value.trim()) error = "Location is required";
				break;

			case "sessionDate":
				if (!value) {
					error = "Session date is required";
				}
				break;

			case "startTime":
				if (!value) error = "Start time is required";
				break;

			case "endTime":
				if (!value) {
					error = "End time is required";
				} else if (formData.startTime) {
					const start = new Date(`1970-01-01T${formData.startTime}`);

					const end = new Date(`1970-01-01T${value}`);

					if (end <= start) {
						error = "End time must be after start time";
					}
				}
				break;

			case "registrationStartDate":
				if (!value) error = "Registration start date is required";
				break;

			case "registrationEndDate":
				if (!value) {
					error = "Registration end date is required";
				} else if (formData.registrationStartDate && new Date(value) < new Date(formData.registrationStartDate)) {
					error = "Registration end date must be after registration start date";
				}
				break;
			case "maximumParticipants":
				if (+value < 10) error = "Maximum participants must be at least 10";
				break;

			case "assessmentDurationMinutes":
				if (+value < 10) error = "Assessment duration must be at least 10 minute";
				break;

			case "passingPercentage":
				if (value === "") error = "Passing percentage is required";
				else if (+value > 100 || +value < 0) error = "Passing percentage must be between 0 and 100";
				break;

			case "createdBy":
				if (!value.trim()) {
					error = "Email is required";
				} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) {
					error = "Invalid email address";
				}
				break;
		}

		setErrors((prev) => ({
			...prev,
			[field]: error,
		}));
	};

	/* ==================== VALIDATE FORM ==================== */

	const validateForm = () => {
		const newErrors: typeof errors = {};

		// Session Name
		if (!formData.sessionName.trim()) {
			newErrors.sessionName = "Session name is required";
		}

		// Location
		if (!formData.location.trim()) {
			newErrors.location = "Location is required";
		}

		// Description
		if (!formData.description.trim()) {
			newErrors.description = "Description is required";
		}

		// Start Time
		if (!formData.startTime) {
			newErrors.startTime = "Start time is required";
		}

		// End Time
		if (!formData.endTime) {
			newErrors.endTime = "End time is required";
		} else if (formData.startTime) {
			const start = new Date(`1970-01-01T${formData.startTime}`);

			const end = new Date(`1970-01-01T${formData.endTime}`);

			if (end <= start) {
				newErrors.endTime = "End time must be after start time";
			}
		}

		// Registration Start Date
		if (!formData.registrationStartDate) {
			newErrors.registrationStartDate = "Registration start date is required";
		} else {
			const today = new Date();
			today.setHours(0, 0, 0, 0);

			const regStart = new Date(formData.registrationStartDate);

			if (regStart < today) {
				newErrors.registrationStartDate = "Registration start date cannot be in the past";
			}
		}

		// Registration End Date
		if (!formData.registrationEndDate) {
			newErrors.registrationEndDate = "Registration end date is required";
		} else if (
			formData.registrationStartDate &&
			new Date(formData.registrationEndDate) < new Date(formData.registrationStartDate)
		) {
			newErrors.registrationEndDate = "Registration end date must be after registration start date";
		}

		// Session Date
		if (!formData.sessionDate) {
			newErrors.sessionDate = "Session date is required";
		}

		// Maximum Participants
		if (formData.maximumParticipants < 10) {
			newErrors.maximumParticipants = "Minimum 10 participant required";
		}

		// Assessment Duration
		if (formData.assessmentDurationMinutes < 10) {
			newErrors.assessmentDurationMinutes = "Assessment duration must be at least 10 minute";
		}

		// Passing Percentage
		if (
			formData.passingPercentage === "" ||
			formData.passingPercentage === null ||
			formData.passingPercentage === undefined
		) {
			newErrors.passingPercentage = "Passing percentage is required";
		} else if (Number(formData.passingPercentage) < 0 || Number(formData.passingPercentage) > 100) {
			newErrors.passingPercentage = "Percentage must be between 0-100";
		}

		// Created By (Email Required + Format)
		if (!formData.createdBy.trim()) {
			newErrors.createdBy = "Email is required";
		} else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(formData.createdBy)) {
			newErrors.createdBy = "Please enter a valid email";
		}

		setErrors(newErrors);

		if (Object.keys(newErrors).length > 0) {
			toast.error(Object.values(newErrors)[0]);
			return false;
		}

		return true;
	};

	/* ==================== CREATE API ==================== */

	const createSession = async (payload: CreateSessionPayload) => {
		const { data } = await api.post("/sessions", payload);

		return data;
	};

	/* ==================== CREATE MUTATION ==================== */

	const queryClient = useQueryClient();

	const { mutate, isPending } = useMutation({
		mutationFn: createSession,

		onSuccess: (data) => {
			toast.success(data.message || "Session created successfully");

			queryClient.invalidateQueries({
				queryKey: ["sessions"],
			});

			setFormData(initialValues);

			const modal = document.getElementById("create_session");

			if (modal) {
				const bsModal = (window.bootstrap as any).Modal.getInstance(modal);

				bsModal?.hide();
			}
		},

		onError: (error: any) => {
			const message = error?.response?.data?.message || "Unable to create session";

			// backend validation errors

			if (error?.response?.data?.data) {
				setErrors(error.response.data.data);
			}

			toast.error(message);
		},
	});

	/* ==================== SUBMIT ==================== */

	const handleSubmit = (e: React.FormEvent) => {
		e.preventDefault();

		if (!validateForm()) {
			return;
		}

		mutate(formData);
	};

	const getInputClass = (field: keyof CreateSessionPayload) => `form-control ${errors[field] ? "is-invalid" : ""}`;

	const handleModalClose = () => {
		setFormData(initialValues);

		setErrors({});
	};

	/* ------------------------------- viewsession ------------------------------ */
	const [selectedSession, setSelectedSession] = useState<Session | null>(null);

	/* ------------------------------- EditSession ------------------------------ */
	const [editingSessionId, setEditingSessionId] = useState<number | null>(null);

	const handleEdit = (session: Session) => {
		setEditingSessionId(session.id);

		setFormData({
			sessionName: session.sessionName,
			description: session.description,
			sessionDate: session.sessionDate,
			startTime: session.startTime,
			endTime: session.endTime,
			location: session.location,
			maximumParticipants: session.maximumParticipants,
			registrationStartDate: session.registrationStartDate,
			registrationEndDate: session.registrationEndDate,
			assessmentDurationMinutes: session.assessmentDurationMinutes,
			passingPercentage: session.passingPercentage,
			createdBy: session.createdBy,
		});

		setErrors({});
	};

	/* ------------------------------ updateSession ----------------------------- */

	const updateSession = async (payload: CreateSessionPayload) => {
		const { data } = await api.put(`/sessions/${editingSessionId}`, payload);

		return data;
	};

	const { mutate: updateMutate, isPending: isUpdating } = useMutation({
		mutationFn: updateSession,

		onSuccess: (data) => {
			toast.success(data.message);

			queryClient.invalidateQueries({
				queryKey: ["sessions"],
			});

			const modal = document.getElementById("edit_session");

			if (modal) {
				const bsModal = (window.bootstrap as any).Modal.getInstance(modal);

				bsModal?.hide();
			}

			setFormData(initialValues);
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Unable to update session", {
				toastId: "Unable to update session",
			});
		},
	});

	const handleUpdate = (e: React.FormEvent) => {
		e.preventDefault();

		if (!validateForm()) return;

		updateMutate(formData);
	};

	/* ----------------------------- Publishsession ----------------------------- */
	const publishSession = async (id: number, performedBy: string) => {
		console.log("🚀 ~ publishSession ~ performedBy:", performedBy);
		const { data } = await api.patch(`/sessions/${id}/publish`);
		// const { data } = await api.patch(`/sessions/${id}/publish?performedBy=${performedBy}`);

		return data;
	};

	/* ------------------------------ publishMutate ----------------------------- */
	const { mutate: publishMutate, isPending: isPublishing } = useMutation({
		mutationFn: ({ id, performedBy }: { id: number; performedBy: string }) => publishSession(id, performedBy),

		onSuccess: (data) => {
			toast.success(data.message);

			queryClient.invalidateQueries({
				queryKey: ["sessions"],
			});
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message || "Failed to publish session");
		},
	});

	/* ------------------------------ cancelSession ----------------------------- */
	const [selectedCancelSession, setSelectedCancelSession] = useState<Session | null>(null);

	/* ------------------------------ cancelSession ----------------------------- */
	const cancelSession = async (id: number, performedBy: string) => {
		const { data } = await api.delete(`/sessions/${id}/cancel`, {
			params: {
				performedBy,
			},
		});

		return data;
	};

	/* ----------------------------- Cancel Mutation ---------------------------- */

	const { mutate: cancelMutate, isPending: isCancelling } = useMutation({
		mutationFn: ({ id, performedBy }: { id: number; performedBy: string }) => cancelSession(id, performedBy),

		onSuccess: (data) => {
			toast.success(data.message);

			queryClient.invalidateQueries({
				queryKey: ["sessions"],
			});

			const modalElement = document.getElementById("cancel_session_modal");

			if (modalElement) {
				const modal = (window.bootstrap as any).Modal.getInstance(modalElement);

				modal?.hide();
			}

			setSelectedCancelSession(null);
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to cancel session", {
				toastId: "Failed to cancel session",
			});
		},
	});

	const handleCancelSession = (session: Session) => {
		setSelectedCancelSession(session);
	};

	const confirmCancelSession = () => {
		if (!selectedCancelSession) return;

		cancelMutate({
			id: selectedCancelSession.id,
			performedBy: selectedCancelSession.createdBy,
		});
	};

	/* --------------------------- changesessionStatus -------------------------- */
	const [selectedStatusSession, setSelectedStatusSession] = useState<Session | null>(null);

	const [newStatus, setNewStatus] = useState<"REGISTRATION_CLOSED" | "ACTIVE">("REGISTRATION_CLOSED");

	const updateSessionStatus = async (id: number, status: "REGISTRATION_CLOSED" | "ACTIVE", performedBy: string) => {
		const { data } = await api.patch(`/sessions/${id}/status?status=${status}&performedBy=${performedBy}`);

		return data;
	};

	const handleStatusChange = (session: Session) => {
		setSelectedStatusSession(session);

		setNewStatus(session.sessionStatus === "ACTIVE" ? "ACTIVE" : "REGISTRATION_CLOSED");
	};

	const { mutate: statusMutate, isPending: isUpdatingStatus } = useMutation({
		mutationFn: ({
			id,
			status,
			performedBy,
		}: {
			id: number;
			status: "REGISTRATION_CLOSED" | "ACTIVE";
			performedBy: string;
		}) => updateSessionStatus(id, status, performedBy),

		onSuccess: (data) => {
			toast.success(data.message);

			queryClient.invalidateQueries({
				queryKey: ["sessions"],
			});

			const modal = document.getElementById("change_status_modal");

			if (modal) {
				(window.bootstrap as any).Modal.getInstance(modal)?.hide();
			}

			setSelectedStatusSession(null);
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Unable to update status", { toastId: "Unable to update status" });
		},
	});

	const confirmStatusChange = () => {
		if (!selectedStatusSession) return;

		statusMutate({
			id: selectedStatusSession.id,
			status: newStatus,
			performedBy: selectedStatusSession.createdBy,
		});
	};

	return (
		<div className="page-wrapper">
			<div className="content">
				{/* ==================== HEADER ==================== */}

				<div className="d-md-flex d-block align-items-center justify-content-between mb-4">
					<div className="breadcrumb-arrow">
						<h4 className="mb-1">Assessment Sessions</h4>

						<ol className="breadcrumb m-0 py-0">
							<li className="breadcrumb-item">
								<Link to={all_routes.dashboard}>Home</Link>
							</li>

							<li className="breadcrumb-item active">Assessment Sessions</li>
						</ol>
					</div>

					<div className="d-flex align-items-center gap-2 mt-md-0 mt-3">
						<button
							onClick={() => {
								setFormData(initialValues);
								setErrors({});
							}}
							className="btn btn-primary btn-lg"
							data-bs-toggle="modal"
							data-bs-target="#create_session"
						>
							<i className="ti ti-plus me-2"></i>
							Create Session
						</button>
					</div>
				</div>

				{/* ==================== STATS ==================== */}

				<div className="row">
					{[
						{
							title: "Total Sessions",
							count: data?.totalElements || 0,
							icon: "calendar-event",
							color: "primary",
						},
						{
							title: "Draft",
							count: data?.content.filter((s) => s.sessionStatus === "DRAFT").length || 0,
							icon: "edit",
							color: "orange",
						},
						{
							title: "Published",
							count: data?.content.filter((s) => s.sessionStatus === "PUBLISHED").length || 0,
							icon: "send",
							color: "success",
						},
						{
							title: "Active",
							count: data?.content.filter((s) => s.sessionStatus === "ACTIVE").length || 0,
							icon: "checks",
							color: "purple",
						},
					].map((item) => (
						<div className="col-xl-3 col-md-6 d-flex" key={item.title}>
							<div className="card flex-fill">
								<div className="card-body">
									<div className="d-flex align-items-center justify-content-between">
										<div>
											<p className="text-muted mb-1">{item.title}</p>
											<h3 className="mb-0">{data && <CountUp start={0} end={item.count || 0} duration={2} />}</h3>
										</div>

										<div className={`avatar avatar-xl rounded-circle bg-${item.color}`}>
											<i className={`ti ti-${item.icon} fs-22`}></i>
										</div>
									</div>
								</div>
							</div>
						</div>
					))}
				</div>

				{/* ==================== FILTER ==================== */}

				<div className="card">
					<div className="card-body">
						<div className="row align-items-end">
							<div className="col-lg-4">
								<label className="form-label">Search</label>

								<div className="position-relative">
									<span className="position-absolute top-50 start-0 translate-middle-y ms-3">
										<i className="ti ti-search"></i>
									</span>

									<input
										type="text"
										className="form-control ps-5"
										placeholder="Search..."
										value={keyword}
										onChange={(e) => setKeyword(e.target.value)}
									/>
								</div>
							</div>

							<div className="col-lg-3">
								<label className="form-label">Status</label>

								<select className="form-select" value={status} onChange={(e) => setStatus(e.target.value)}>
									<option value="">All</option>

									<option value="DRAFT">Draft</option>

									<option value="PUBLISHED">Published</option>

									<option value="ACTIVE">Active</option>

									<option value="COMPLETED">Completed</option>

									<option value="CANCELLED">Cancelled</option>
								</select>
							</div>

							<div className="col-lg-3">
								<label className="form-label">Date</label>

								<input
									type="date"
									className="form-control"
									value={sessionDate}
									onChange={(e) => setSessionDate(e.target.value)}
								/>
							</div>

							<div className="col-lg-2">
								<button onClick={handleReset} className="btn btn-light w-100">
									Reset
								</button>
							</div>
						</div>
					</div>
				</div>

				{/* ==================== TABLE ==================== */}

				<div className="card">
					<div className="card-header d-flex justify-content-between">
						<div>
							<h5>Session List</h5>

							<p className="text-muted mb-0">Manage all sessions</p>
						</div>

						<div>
							<span className="badge badge-lg badge-outline-primary">{data?.totalElements || 0} Sessions</span>
						</div>
					</div>
					<div className="card-body p-0 ">
						{/* ==================== LOADING ==================== */}
						{isLoading ? (
							<div
								className="d-flex flex-column align-items-center justify-content-center"
								style={{ minHeight: "400px" }}
							>
								<div className="spinner-border text-primary" role="status">
									<span className="visually-hidden">Loading...</span>
								</div>

								<h6 className="mt-3 text-muted">Loading...</h6>
							</div>
						) : /* ==================== ERROR ==================== */

						isError ? (
							<div className="text-center py-5 px-3">
								<div
									className="avatar avatar-xxl bg-danger-transparent rounded-circle mx-auto mb-4"
									style={{
										width: "90px",
										height: "90px",
									}}
								>
									<i className="ti ti-cloud-off fs-1 text-danger"></i>
								</div>

								<h4 className="fw-semibold mb-2">Unable to Load Sessions</h4>

								<p className="text-muted mb-4">
									Something went wrong while fetching session data.
									<br />
									Please try again.
								</p>

								<button className="btn btn-primary" onClick={() => refetch()}>
									<i className="ti ti-refresh me-2"></i>
									Retry
								</button>
							</div>
						) : /* ==================== EMPTY ==================== */

						data?.content?.length === 0 ? (
							<div className="text-center py-5 px-3">
								<div
									className="avatar avatar-xxl bg-light rounded-circle mx-auto mb-4"
									style={{
										width: "90px",
										height: "90px",
									}}
								>
									<i className="ti ti-calendar-off fs-1 text-primary"></i>
								</div>

								<h4 className="fw-semibold mb-2">No Sessions Found</h4>

								<p className="text-muted mb-4">
									There are currently no assessment sessions available.
									<br />
									Create your first session to get started.
								</p>

								<button
									onClick={() => {
										setFormData(initialValues);
										setErrors({});
									}}
									className="btn btn-primary "
									data-bs-toggle="modal"
									data-bs-target="#create_session"
								>
									<i className="ti ti-plus me-2"></i>
									Create Session
								</button>
							</div>
						) : (
							/* ==================== TABLE ==================== */

							<div
								className="table-responsive custom-scroll scrollable"
								style={{
									maxHeight: "650px",
									overflowY: "auto",
								}}
							>
								<table className="table table-hover text-center table-bordered align-middle mb-0">
									<thead className="table-light sticky-top" style={{ zIndex: "1" }}>
										<tr className="text-center">
											<th style={{ width: "70px" }}>S.No</th>
											<th style={{ minWidth: "220px" }}>Session Details</th>
											<th style={{ minWidth: "160px" }}>Status</th>
											<th style={{ minWidth: "180px" }}>Date & Time</th>
											<th style={{ minWidth: "180px" }}>Registration Period</th>
											<th style={{ minWidth: "190px" }}>Location</th>
											<th style={{ minWidth: "120px" }}>Participants</th>
											<th style={{ minWidth: "160px" }}>Assessment</th>
											<th style={{ minWidth: "180px" }}>Created By</th>
											<th style={{ width: "100px" }}></th>
										</tr>
									</thead>

									<tbody>
										{data?.content?.map((session, index) => (
											<tr key={session.id}>
												<td className="text-center fw-semibold">{page * 10 + index + 1}.</td>

												{/* Session */}
												<td>
													<div className="d-flex flex-column gap-2 justify-content-center align-items-center">
														<Tooltip title={session.sessionName}>
															<h6 className="mb-1 fw-semibold text-truncate w-100" style={{ maxWidth: "200px" }}>
																{session.sessionName}
															</h6>
														</Tooltip>

														<span className="badge bg-light text-dark border">{session.sessionCode}</span>
													</div>
												</td>

												{/* Status */}
												<td className="text-center">
													<span
														className={`badge ${getStatusClass(session.sessionStatus)}`}
														style={{
															minWidth: "140px",
															padding: "8px 12px",
														}}
													>
														{session.sessionStatus}
													</span>
												</td>

												{/* Date */}
												<td>
													<div className="d-flex flex-column">
														<span className="fw-semibold">{dayjs(session.sessionDate).format("DD MMM YYYY")}</span>

														<small className="text-muted">{dayjs(session.sessionDate).format("dddd")}</small>

														<small className="text-primary">
															{dayjs(session.startTime, "HH:mm:ss").format("hh:mm A")}
															{" - "}
															{dayjs(session.endTime, "HH:mm:ss").format("hh:mm A")}
														</small>
													</div>
												</td>

												{/* Registration */}
												<td>
													<div className="d-flex flex-column">
														<small className="text-success">From:</small>

														<span>{dayjs(session.registrationStartDate).format("DD MMM YYYY")}</span>

														<small className="text-danger mt-1">To:</small>

														<span>{dayjs(session.registrationEndDate).format("DD MMM YYYY")}</span>
													</div>
												</td>

												{/* Location */}
												<td>
													<div className="d-flex align-items-center gap-2">
														<i className="ti ti-map-pin text-danger"></i>

														<Tooltip title={session.location}>
															<span className="text-truncate  ">{session.location}</span>
														</Tooltip>
													</div>
												</td>

												{/* Participants */}
												<td className="text-center">
													<span className="badge bg-info-subtle text-info">{session.maximumParticipants}</span>
												</td>

												{/* Assessment */}
												<td>
													<div className="d-flex flex-column align-items-center">
														<div className="d-flex align-items-center gap-1">
															<i className="ti ti-alarm fs-5"></i>

															<span>{session.assessmentDurationMinutes} mins</span>
														</div>

														<small className="text-success">Pass: {session.passingPercentage}%</small>
													</div>
												</td>

												{/* Created By */}
												<td>
													<span className="text-muted">{session.createdBy}</span>
												</td>

												{/* Actions */}
												{/* Actions */}
												<td className="text-end">
													<div className="dropdown">
														<button className="btn btn-light btn-lg" data-bs-toggle="dropdown">
															<i className="ti ti-dots-vertical"></i>
														</button>

														<ul className="dropdown-menu dropdown-menu-end">
															<li>
																<Can action="view" module="assessment_system" >
																	<button
																	className="dropdown-item"
																	data-bs-toggle="modal"
																	data-bs-target="#view_session"
																	onClick={() => setSelectedSession(session)}
																>
																	<i className="ti ti-eye me-2 text-primary"></i>
																	View
																</button>
																</Can>
															</li>

															{["DRAFT", "PUBLISHED"].includes(session.sessionStatus) && (
																<li>
																	<Can action="edit" module="assessment_system" >
																		<button
																		className="dropdown-item"
																		data-bs-toggle="modal"
																		data-bs-target="#edit_session"
																		onClick={() => handleEdit(session)}
																	>
																		<i className="ti ti-edit me-2 text-warning"></i>
																		Edit
																	</button>
																	</Can>
																</li>
															)}

															{session.sessionStatus === "DRAFT" && (
																<li>
																	<Can action="create" module="assessment_system" >
																		<button
																		className="dropdown-item"
																		disabled={isPublishing}
																		onClick={() =>
																			publishMutate({
																				id: session.id,
																				performedBy: session.createdBy,
																			})
																		}
																	>
																		<i className="ti ti-send me-2 text-success"></i>
																		{isPublishing ? "Publishing..." : "Publish"}
																	</button>
																	</Can>
																</li>
															)}

															{session.sessionStatus !== "CANCELLED" && (
																<li>
																	<Can action="edit" module="assessment_system" >
																		<button
																		type="button"
																		className="dropdown-item"
																		data-bs-toggle="modal"
																		data-bs-target="#change_status_modal"
																		onClick={() => handleStatusChange(session)}
																	>
																		<i className="ti ti-refresh me-2 text-primary"></i>
																		Change Status
																	</button>
																	</Can>
																</li>
															)}

															<li>
																<Can action="create" module="assessment_system">
																	<button
																	className="dropdown-item text-purple"
																	onClick={() =>
																		navigate(`/assessment/registration-forms/${session.id}`, {
																			state: {
																				sessionTitle: session.sessionName,
																			},
																		})
																	}
																>
																	<i className="ti ti-list-details me-2"></i>
																	Create Registration Form
																</button>
																</Can>
															</li>
															<li>
																<Can action="create" module="assessment_system">
																	<hr className="dropdown-divider" />
																</Can>
															</li>
															<li>
																<Can action="view" module="assessment_system" >
																	<button
																	type="button"
																	className="dropdown-item "
																	onClick={() =>
																		navigate(`/assessment/sessions/${session.id}/registrations`, {
																			state: {
																				sessionTitle: session.sessionName,
																				sessionCode: session.sessionCode,
																			},
																		})
																	}
																>
																	<i className="ti ti-user-check text-primary me-2"></i>
																	<span>Registrations</span>
																</button>
																</Can>
															</li>
															<li>
																<Can action="edit" module="assessment_system">
																	<button
																	type="button"
																	className="dropdown-item"
																	onClick={() =>
																		navigate(`/attendance/${session.id}`, {
																			state: {
																				sessionTitle: session.sessionName,
																				sessionCode: session.sessionCode,
																				createdBy: session.createdBy,
																			},
																		})
																	}
																>
																	<i className="ti ti-calendar-user text-success me-2"></i>
																	<span>Attendance</span>
																</button>
																</Can>
															</li>
															<li>
																<Can action="create" module="assessment_system" >
																	<button
																	type="button"
																	className="dropdown-item"
																	onClick={() =>
																		navigate(`/assessment/form-builder/${session.id}`, {
																			state: {
																				sessionTitle: session.sessionName,
																				sessionCode: session.sessionCode,
																				createdBy: session.createdBy,
																			},
																		})
																	}
																>
																	<i className="ti ti-forms text-primary me-2"></i>
																	<span>Assessment Form Builder</span>
																</button>
																</Can>
															</li>
															<li>
																<button
																	type="button"
																	className="dropdown-item"
																	onClick={() =>
																		navigate(all_routes.assessmentResults.replace(":sessionId", String(session.id)), {
																			state: {
																				sessionTitle: session.sessionName,
																				sessionCode: session.sessionCode,
																			},
																		})
																	}
																>
																	<i className="ti ti-chart-bar text-pink me-2" />
																	Results
																</button>
															</li>
															<li>
																<Can action="edit" module="assessment_system" >
																	<button
																	type="button"
																	className="dropdown-item"
																	onClick={() =>
																		navigate(`/assessment/reassess/${session.id}`, {
																			state: {
																				sessionId: session.id,
																				sessionTitle: session.sessionName,
																				sessionCode: session.sessionCode,
																				activatedBy: session.createdBy,
																			},
																		})
																	}
																>
																	<i className="ti ti-refresh text-warning me-2"></i>
																	<span>Create Re-Assessment</span>
																</button>
																</Can>
															</li>

															{session.sessionStatus !== "CANCELLED" && (
																<li>
																	<Can action="delete" module="assessment_system" >
																		<hr className="dropdown-divider" />
																	</Can>
																</li>
															)}

															{session.sessionStatus !== "CANCELLED" && (
																<li>
																	<Can action="delete" module="assessment_system" >
																		<button
																		className="dropdown-item text-danger"
																		disabled={isCancelling}
																		onClick={() => handleCancelSession(session)}
																		data-bs-toggle="modal"
																		data-bs-target="#cancel_session_modal"
																	>
																		<i className="ti ti-ban me-2"></i>

																		{isCancelling ? "Cancelling..." : "Cancel Session"}
																	</button>
																	</Can>
																</li>
															)}
														</ul>
													</div>
												</td>
											</tr>
										))}
									</tbody>
								</table>
							</div>
						)}
					</div>

					{/* ==================== PAGINATION ==================== */}

					<div className="card-footer d-flex justify-content-between align-items-center">
						<p className="mb-0">
							Page {page + 1} of {data?.totalPages || 1}
						</p>

						<div className="d-flex gap-2">
							<button className="btn btn-primary " disabled={page === 0} onClick={() => setPage((prev) => prev - 1)}>
								Previous
							</button>

							<button
								className="btn btn-primary "
								disabled={page + 1 >= (data?.totalPages || 1)}
								onClick={() => setPage((prev) => prev + 1)}
							>
								Next
							</button>
						</div>
					</div>
				</div>
			</div>

			{/* -------------------------------- Create Session Modal ------------------------------- */}

			<div className="modal fade" id="create_session" tabIndex={-1} data-bs-backdrop="static" data-bs-keyboard="false">
				<div className="modal-dialog modal-xl modal-dialog-centered  modal-dialog-scrollable">
					<form className="w-100 h-100" onSubmit={handleSubmit}>
						<div className="modal-content border-0 shadow-lg">
							{" "}
							{/* style={{ maxHeight: "690px" }} */}
							{/* Header */}
							<div className="modal-header text-white bg-primary border-bottom">
								<div className="d-flex align-items-center gap-3">
									<div
										className="  rounded-circle d-flex align-items-center justify-content-center"
										style={{ width: 50, height: 50 }}
									>
										<i className="ti ti-calendar-plus  fs-3"></i>
									</div>

									<div>
										<h4 className="mb-1 text-white">Create Session</h4>

										<p className="text-white mb-0">Create a new assessment session</p>
									</div>
								</div>

								<button type="button" className="btn-close" data-bs-dismiss="modal"></button>
							</div>
							{/* Body */}
							<div className="modal-body  scrollable">
								{/* Basic Information */}

								<div className="card border mb-4">
									<div className="card-header bg-light">
										<h6 className="mb-0 d-flex align-items-center gap-2">
											<i className="ti ti-info-circle text-primary fs-3"></i>
											<span>Basic Information</span>
										</h6>
									</div>

									<div className="card-body">
										<div className="row">
											<div className="col-md-6 mb-3">
												<label className="form-label">
													Session Name <span className="text-danger">*</span>
												</label>

												<div className="input-group ">
													<span className="input-group-text">
														<i className="ti ti-book"></i>
													</span>

													<input
														type="text"
														name="sessionName"
														value={formData.sessionName}
														onChange={handleChange}
														className={getInputClass("sessionName")}
														placeholder="Session Name"
													/>
												</div>

												<div className="invalid-feedback d-block">{errors.sessionName}</div>
											</div>

											<div className="col-md-6 mb-3">
												<label className="form-label">
													Location <span className="text-danger">*</span>
												</label>

												<div className="input-group">
													<span className="input-group-text">
														<i className="ti ti-map-pin"></i>
													</span>

													<input
														type="text"
														name="location"
														value={formData.location}
														onChange={handleChange}
														className={getInputClass("location")}
														placeholder="Chennai"
													/>
												</div>

												<div className="invalid-feedback d-block">{errors.location}</div>
											</div>

											<div className="col-12 mb-3">
												<label className="form-label">
													Description <span className="text-danger">*</span>
												</label>

												<textarea
													name="description"
													value={formData.description}
													onChange={handleChange}
													className={`form-control ${errors.description ? "is-invalid" : ""}`}
													rows={4}
													placeholder="Enter session description"
													style={{ resize: "none" }}
												/>

												<div className="invalid-feedback d-block">{errors.description}</div>
											</div>
										</div>
									</div>
								</div>

								{/* Schedule */}

								<div className="card border mb-4">
									<div className="card-header bg-light">
										<h6 className="mb-0 d-flex align-items-center gap-2">
											<i className="ti ti-calendar-event text-success fs-3"></i>
											<span>Schedule Details</span>
										</h6>
									</div>

									<div className="card-body">
										<div className="row">
											<div className="col-md-4 mb-3">
												<label className="form-label">
													Session Date <span className="text-danger">*</span>
												</label>

												<input
													type="date"
													name="sessionDate"
													value={formData.sessionDate}
													onChange={handleChange}
													className={getInputClass("sessionDate")}
													min={new Date().toISOString().split("T")[0]}
												/>

												<div className="invalid-feedback d-block">{errors.sessionDate}</div>
											</div>

											<div className="col-md-4 mb-3">
												<label className="form-label">
													Start Time <span className="text-danger">*</span>
												</label>

												<input
													type="time"
													name="startTime"
													value={formData.startTime}
													onChange={handleChange}
													className={getInputClass("startTime")}
												/>

												<div className="invalid-feedback d-block">{errors.startTime}</div>
											</div>

											<div className="col-md-4 mb-3">
												<label className="form-label">
													End Time <span className="text-danger">*</span>
												</label>

												<input
													type="time"
													name="endTime"
													value={formData.endTime}
													onChange={handleChange}
													className={getInputClass("endTime")}
												/>

												<div className="invalid-feedback d-block">{errors.endTime}</div>
											</div>
										</div>
									</div>
								</div>

								{/* Registration */}

								<div className="card border mb-4">
									<div className="card-header bg-light">
										<h6 className="mb-0 d-flex align-items-center gap-2">
											<i className="ti ti-user-plus text-purple fs-3"></i>
											<span>Registration Settings</span>
										</h6>
									</div>

									<div className="card-body">
										<div className="row">
											<div className="col-md-6 mb-3">
												<label className="form-label">
													Registration Start Date <span className="text-danger">*</span>
												</label>

												<input
													type="date"
													name="registrationStartDate"
													value={formData.registrationStartDate}
													onChange={handleChange}
													className={getInputClass("registrationStartDate")}
													min={new Date().toISOString().split("T")[0]}
												/>

												<div className="invalid-feedback d-block">{errors.registrationStartDate}</div>
											</div>

											<div className="col-md-6 mb-3">
												<label className="form-label">
													Registration End Date <span className="text-danger">*</span>
												</label>

												<input
													type="date"
													name="registrationEndDate"
													value={formData.registrationEndDate}
													onChange={handleChange}
													className={getInputClass("registrationEndDate")}
													min={formData.registrationStartDate || new Date().toISOString().split("T")[0]}
												/>

												<div className="invalid-feedback d-block">{errors.registrationEndDate}</div>
											</div>

											<div className="col-md-6 mb-3">
												<label className="form-label">
													Maximum Participants <span className="text-danger">*</span>
												</label>

												<div className="input-group">
													<span className="input-group-text">
														<i className="ti ti-users"></i>
													</span>

													<input
														type="number"
														name="maximumParticipants"
														value={formData.maximumParticipants}
														onChange={handleChange}
														className={getInputClass("maximumParticipants")}
														min={1}
														placeholder="50"
													/>
												</div>

												{errors.maximumParticipants && (
													<div className="invalid-feedback d-block">{errors.maximumParticipants}</div>
												)}
											</div>
										</div>
									</div>
								</div>

								{/* Assessment */}

								<div className="card border">
									<div className="card-header bg-light">
										<h6 className="mb-0 d-flex align-items-center gap-2">
											<i className="ti ti-file-certificate text-warning fs-3"></i>
											<span>Assessment Configuration</span>
										</h6>
									</div>

									<div className="card-body">
										<div className="row">
											<div className="col-md-6 mb-3">
												<label className="form-label">
													Assessment Duration (Minutes)
													<span className="text-danger">*</span>
												</label>

												<div className="input-group">
													<span className="input-group-text">
														<i className="ti ti-clock-hour-3"></i>
													</span>

													<input
														type="number"
														name="assessmentDurationMinutes"
														value={formData.assessmentDurationMinutes}
														onChange={handleChange}
														className={getInputClass("assessmentDurationMinutes")}
														min={1}
														placeholder="30"
													/>
												</div>

												{errors.assessmentDurationMinutes && (
													<div className="invalid-feedback d-block">{errors.assessmentDurationMinutes}</div>
												)}
											</div>

											<div className="col-md-6 mb-3">
												<label className="form-label">
													Passing Percentage <span className="text-danger">*</span>
												</label>

												<div className="input-group">
													<input
														type="number"
														name="passingPercentage"
														value={formData.passingPercentage}
														onChange={handleChange}
														className={getInputClass("passingPercentage")}
														min={0}
														max={100}
														placeholder="70"
													/>

													<span className="input-group-text">%</span>
												</div>

												<div className="invalid-feedback d-block">{errors.passingPercentage}</div>
											</div>

											<div className="col-md-6 mb-3">
												<label className="form-label">
													Created By <span className="text-danger">*</span>
												</label>

												<div className="input-group">
													<span className="input-group-text">
														<i className="ti ti-mail"></i>
													</span>

													<input
														type="email"
														name="createdBy"
														value={formData.createdBy}
														onChange={handleChange}
														className={getInputClass("createdBy")}
														placeholder="admin@company.com"
													/>
												</div>

												<div className="invalid-feedback d-block">{errors.createdBy}</div>
											</div>
										</div>
									</div>
								</div>
							</div>
							{/* Footer */}
							<div className="modal-footer border-top">
								<button
									type="button"
									className="btn btn-danger"
									data-bs-dismiss="modal"
									disabled={isPending}
									onClick={handleModalClose}
								>
									Cancel
								</button>

								<button
									type="submit"
									className="btn btn-primary d-flex align-items-center justify-content-center"
									style={{ minWidth: "200px" }}
									disabled={isPending}
								>
									{isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" role="status"></span>
											Creating Session...
										</>
									) : (
										<span>
											<i className="ti ti-device-floppy  me-2"></i>
											Create Session
										</span>
									)}
								</button>
							</div>
						</div>
					</form>
				</div>
			</div>

			{/* -------------------------------- Create Session Modal ------------------------------- */}

			{/* -------------------------------- Edit Session Modal ------------------------------- */}
			{/* -------------------------------- Edit Session Modal ------------------------------- */}

			<div className="modal fade" id="edit_session" tabIndex={-1} data-bs-backdrop="static" data-bs-keyboard="false">
				<div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
					<form className="w-100 h-100" onSubmit={handleUpdate}>
						<div className="modal-content border-0 shadow-lg">
							{/* Header */}

							<div className="modal-header text-white bg-warning border-bottom">
								<div className="d-flex align-items-center gap-3">
									<div
										className="rounded-circle d-flex align-items-center justify-content-center"
										style={{ width: 50, height: 50 }}
									>
										<i className="ti ti-edit fs-3"></i>
									</div>

									<div>
										<h4 className="mb-1 text-white">Edit Session</h4>

										<p className="text-white mb-0">Update assessment session details</p>
									</div>
								</div>

								<button
									onClick={() => {
										setFormData(initialValues);
										setErrors({});
									}}
									type="button"
									className="btn-close"
									data-bs-dismiss="modal"
								></button>
							</div>

							{/* Body */}

							<div className="modal-body scrollable">
								{/* Body */}
								<div className="modal-body  scrollable">
									{/* Basic Information */}

									<div className="card border mb-4">
										<div className="card-header bg-light">
											<h6 className="mb-0 d-flex align-items-center gap-2">
												<i className="ti ti-info-circle text-primary fs-3"></i>
												<span>Basic Information</span>
											</h6>
										</div>

										<div className="card-body">
											<div className="row">
												<div className="col-md-6 mb-3">
													<label className="form-label">
														Session Name <span className="text-danger">*</span>
													</label>

													<div className="input-group ">
														<span className="input-group-text">
															<i className="ti ti-book"></i>
														</span>

														<input
															type="text"
															name="sessionName"
															value={formData.sessionName}
															onChange={handleChange}
															className={getInputClass("sessionName")}
															placeholder="Session Name"
														/>
													</div>

													<div className="invalid-feedback d-block">{errors.sessionName}</div>
												</div>

												<div className="col-md-6 mb-3">
													<label className="form-label">
														Location <span className="text-danger">*</span>
													</label>

													<div className="input-group">
														<span className="input-group-text">
															<i className="ti ti-map-pin"></i>
														</span>

														<input
															type="text"
															name="location"
															value={formData.location}
															onChange={handleChange}
															className={getInputClass("location")}
															placeholder="Chennai"
														/>
													</div>

													<div className="invalid-feedback d-block">{errors.location}</div>
												</div>

												<div className="col-12 mb-3">
													<label className="form-label">
														Description <span className="text-danger">*</span>
													</label>

													<textarea
														name="description"
														value={formData.description}
														onChange={handleChange}
														className={`form-control ${errors.description ? "is-invalid" : ""}`}
														rows={4}
														placeholder="Enter session description"
														style={{ resize: "none" }}
													/>

													<div className="invalid-feedback d-block">{errors.description}</div>
												</div>
											</div>
										</div>
									</div>

									{/* Schedule */}

									<div className="card border mb-4">
										<div className="card-header bg-light">
											<h6 className="mb-0 d-flex align-items-center gap-2">
												<i className="ti ti-calendar-event text-success fs-3"></i>
												<span>Schedule Details</span>
											</h6>
										</div>

										<div className="card-body">
											<div className="row">
												<div className="col-md-4 mb-3">
													<label className="form-label">
														Session Date <span className="text-danger">*</span>
													</label>

													<input
														type="date"
														name="sessionDate"
														value={formData.sessionDate}
														onChange={handleChange}
														className={getInputClass("sessionDate")}
														min={new Date().toISOString().split("T")[0]}
													/>

													<div className="invalid-feedback d-block">{errors.sessionDate}</div>
												</div>

												<div className="col-md-4 mb-3">
													<label className="form-label">
														Start Time <span className="text-danger">*</span>
													</label>

													<input
														type="time"
														name="startTime"
														value={formData.startTime}
														onChange={handleChange}
														className={getInputClass("startTime")}
													/>

													<div className="invalid-feedback d-block">{errors.startTime}</div>
												</div>

												<div className="col-md-4 mb-3">
													<label className="form-label">
														End Time <span className="text-danger">*</span>
													</label>

													<input
														type="time"
														name="endTime"
														value={formData.endTime}
														onChange={handleChange}
														className={getInputClass("endTime")}
													/>

													<div className="invalid-feedback d-block">{errors.endTime}</div>
												</div>
											</div>
										</div>
									</div>

									{/* Registration */}

									<div className="card border mb-4">
										<div className="card-header bg-light">
											<h6 className="mb-0 d-flex align-items-center gap-2">
												<i className="ti ti-user-plus text-purple fs-3"></i>
												<span>Registration Settings</span>
											</h6>
										</div>

										<div className="card-body">
											<div className="row">
												<div className="col-md-6 mb-3">
													<label className="form-label">
														Registration Start Date <span className="text-danger">*</span>
													</label>

													<input
														type="date"
														name="registrationStartDate"
														value={formData.registrationStartDate}
														onChange={handleChange}
														className={getInputClass("registrationStartDate")}
														min={new Date().toISOString().split("T")[0]}
													/>

													<div className="invalid-feedback d-block">{errors.registrationStartDate}</div>
												</div>

												<div className="col-md-6 mb-3">
													<label className="form-label">
														Registration End Date <span className="text-danger">*</span>
													</label>

													<input
														type="date"
														name="registrationEndDate"
														value={formData.registrationEndDate}
														onChange={handleChange}
														className={getInputClass("registrationEndDate")}
														min={formData.registrationStartDate || new Date().toISOString().split("T")[0]}
													/>

													<div className="invalid-feedback d-block">{errors.registrationEndDate}</div>
												</div>

												<div className="col-md-6 mb-3">
													<label className="form-label">
														Maximum Participants <span className="text-danger">*</span>
													</label>

													<div className="input-group">
														<span className="input-group-text">
															<i className="ti ti-users"></i>
														</span>

														<input
															type="number"
															name="maximumParticipants"
															value={formData.maximumParticipants}
															onChange={handleChange}
															className={getInputClass("maximumParticipants")}
															min={1}
															placeholder="50"
														/>
													</div>

													{errors.maximumParticipants && (
														<div className="invalid-feedback d-block">{errors.maximumParticipants}</div>
													)}
												</div>
											</div>
										</div>
									</div>

									{/* Assessment */}

									<div className="card border">
										<div className="card-header bg-light">
											<h6 className="mb-0 d-flex align-items-center gap-2">
												<i className="ti ti-file-certificate text-warning fs-3"></i>
												<span>Assessment Configuration</span>
											</h6>
										</div>

										<div className="card-body">
											<div className="row">
												<div className="col-md-6 mb-3">
													<label className="form-label">
														Assessment Duration (Minutes)
														<span className="text-danger">*</span>
													</label>

													<div className="input-group">
														<span className="input-group-text">
															<i className="ti ti-clock-hour-3"></i>
														</span>

														<input
															type="number"
															name="assessmentDurationMinutes"
															value={formData.assessmentDurationMinutes}
															onChange={handleChange}
															className={getInputClass("assessmentDurationMinutes")}
															min={1}
															placeholder="30"
														/>
													</div>

													{errors.assessmentDurationMinutes && (
														<div className="invalid-feedback d-block">{errors.assessmentDurationMinutes}</div>
													)}
												</div>

												<div className="col-md-6 mb-3">
													<label className="form-label">
														Passing Percentage <span className="text-danger">*</span>
													</label>

													<div className="input-group">
														<input
															type="number"
															name="passingPercentage"
															value={formData.passingPercentage}
															onChange={handleChange}
															className={getInputClass("passingPercentage")}
															min={0}
															max={100}
															placeholder="70"
														/>

														<span className="input-group-text">%</span>
													</div>

													<div className="invalid-feedback d-block">{errors.passingPercentage}</div>
												</div>

												<div className="col-md-6 mb-3">
													<label className="form-label">
														Created By <span className="text-danger">*</span>
													</label>

													<div className="input-group">
														<span className="input-group-text">
															<i className="ti ti-mail"></i>
														</span>

														<input
															disabled
															type="email"
															name="createdBy"
															value={formData.createdBy}
															onChange={handleChange}
															className={getInputClass("createdBy")}
															placeholder="admin@company.com"
														/>
													</div>

													<div className="invalid-feedback d-block">{errors.createdBy}</div>
												</div>
											</div>
										</div>
									</div>
								</div>
							</div>

							{/* Footer */}

							<div className="modal-footer border-top">
								<button
									type="button"
									className="btn btn-danger"
									data-bs-dismiss="modal"
									disabled={isUpdating}
									onClick={handleModalClose}
								>
									Cancel
								</button>

								<button
									type="submit"
									className="btn btn-warning d-flex align-items-center justify-content-center"
									style={{ minWidth: "200px" }}
									disabled={isUpdating}
								>
									{isUpdating ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" role="status"></span>
											Updating Session...
										</>
									) : (
										<>
											<i className="ti ti-device-floppy me-2"></i>
											Update Session
										</>
									)}
								</button>
							</div>
						</div>
					</form>
				</div>
			</div>

			{/* -------------------------------- Edit Session Modal ------------------------------- */}

			{/* -------------------------------- view Session Modal ------------------------------- */}
			<div className="modal fade" id="view_session" tabIndex={-1} data-bs-backdrop="static" data-bs-keyboard="false">
				<div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
					<div className="modal-content border-0 shadow-lg">
						{/* ================= Header ================= */}

						<div className="modal-header bg-primary text-white border-0 p-4">
							<div className="w-100">
								<div className="d-flex justify-content-between align-items-start">
									{/* Left Side */}
									<div className="d-flex align-items-center gap-3">
										<div
											className="bg-light rounded-circle d-flex align-items-center justify-content-center"
											style={{
												width: "65px",
												height: "65px",
											}}
										>
											<i className="ti text-purple ti-calendar-event fs-1 "></i>
										</div>

										<div>
											<h3 className="text-white fw-bold mb-2">{selectedSession?.sessionName}</h3>

											<div className="d-flex flex-wrap gap-2 mb-2">
												<span className="badge bg-light text-dark px-3 py-2">
													<i className="ti ti-hash me-1"></i>
													{selectedSession?.sessionCode}
												</span>

												<span className={`badge px-3 py-2 ${getStatusClass(selectedSession?.sessionStatus || "")}`}>
													{selectedSession?.sessionStatus}
												</span>
											</div>

											<div className="d-flex flex-wrap gap-3">
												<small className="d-flex align-items-center">
													<i className="ti ti-calendar me-1"></i>

													{dayjs(selectedSession?.sessionDate).format("DD MMM YYYY")}
												</small>

												<small className="d-flex align-items-center">
													<i className="ti ti-clock me-1"></i>

													{dayjs(selectedSession?.startTime, "HH:mm:ss").format("hh:mm A")}
												</small>
											</div>
										</div>
									</div>

									{/* Close Button */}
									<button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
								</div>

								{/* Description */}
								<div className="mt-4 p-3 rounded bg-light ">
									<h6 className=" mb-2">
										<i className="ti ti-file-text me-2"></i>
										Description
									</h6>

									<p className="mb-0 ">{selectedSession?.description || "No Description Available"}</p>
								</div>
							</div>
						</div>

						{/* ================= Body ================= */}

						<div className="modal-body p-4 scrollable">
							{/* ===== Overview Cards ===== */}

							<div className="row g-3 mb-4">
								<div className="col-md-4">
									<div className="card  shadow-sm h-100 bg-light">
										<div className="card-body text-center">
											<div className="avatar avatar-xl bg-primary rounded-circle mx-auto mb-3">
												<i className="ti ti-calendar fs-1"></i>
											</div>

											<h6>Session Date</h6>

											<p className="mb-0 fw-semibold">{dayjs(selectedSession?.sessionDate).format("DD MMM YYYY")}</p>
										</div>
									</div>
								</div>

								<div className="col-md-4">
									<div className="card  shadow-sm h-100 bg-light">
										<div className="card-body text-center">
											<div className="avatar avatar-xl bg-success rounded-circle mx-auto mb-3">
												<i className="ti ti-clock fs-1"></i>
											</div>

											<h6>Duration</h6>

											<p className="mb-0 fw-semibold">{selectedSession?.assessmentDurationMinutes} Minutes</p>
										</div>
									</div>
								</div>

								<div className="col-md-4">
									<div className="card  shadow-sm h-100 bg-light">
										<div className="card-body text-center">
											<div className="avatar avatar-xl bg-info rounded-circle mx-auto mb-3">
												<i className="ti ti-users fs-1"></i>
											</div>

											<h6>Participants</h6>

											<p className="mb-0 fw-semibold">{selectedSession?.maximumParticipants}</p>
										</div>
									</div>
								</div>
							</div>

							{/* ===== Schedule ===== */}

							<div className="card  shadow-sm mb-4">
								<div className="card-header  bg-light">
									<h5 className="mb-0">
										<i className="ti ti-clock me-2"></i>
										Schedule Timeline
									</h5>
								</div>

								<div className="card-body">
									<div className="d-flex justify-content-between align-items-center">
										<div className="text-center">
											<small className="text-muted">Start Time</small>

											<h6 className="mt-1">{dayjs(selectedSession?.startTime, "HH:mm:ss").format("hh:mm A")}</h6>
										</div>

										<div className="flex-grow-1 mx-4">
											<div className="progress" style={{ height: "10px" }}>
												<div className="progress-bar bg-primary progress-bar-striped" style={{ width: "100%" }}></div>
											</div>
										</div>

										<div className="text-center">
											<small className="text-muted">End Time</small>

											<h6 className="mt-1">{dayjs(selectedSession?.endTime, "HH:mm:ss").format("hh:mm A")}</h6>
										</div>
									</div>
								</div>
							</div>

							{/* ===== Registration & Assessment ===== */}

							<div className="row mb-4">
								<div className="col-lg-6 mb-3">
									<div className="card  shadow-sm h-100">
										<div className="card-header bg-light">
											<h5 className="mb-0">
												<i className="ti ti-users me-2"></i>
												Registration Details
											</h5>
										</div>

										<div className="card-body">
											<div className="row g-3">
												<div className="col-12">
													<div className="border rounded p-3 bg-light">
														<div className="d-flex align-items-center gap-3">
															<div className="avatar bg-success rounded-circle">
																<i className="ti ti-calendar-plus text-white"></i>
															</div>

															<div>
																<p className="text-muted mb-1 small">Registration Start</p>

																<h6 className="mb-0 fw-semibold">
																	{dayjs(selectedSession?.registrationStartDate).format("DD MMM YYYY")}
																</h6>
															</div>
														</div>
													</div>
												</div>

												<div className="col-12">
													<div className="border rounded p-3 bg-light">
														<div className="d-flex align-items-center gap-3">
															<div className="avatar bg-danger rounded-circle">
																<i className="ti ti-calendar-x text-white"></i>
															</div>

															<div>
																<p className="text-muted mb-1 small">Registration End</p>

																<h6 className="mb-0 fw-semibold">
																	{dayjs(selectedSession?.registrationEndDate).format("DD MMM YYYY")}
																</h6>
															</div>
														</div>
													</div>
												</div>

												<div className="col-12">
													<div className="border rounded p-3 bg-light">
														<div className="d-flex align-items-center gap-3">
															<div className="avatar bg-info rounded-circle">
																<i className="ti ti-users text-white"></i>
															</div>

															<div>
																<p className="text-muted mb-1 small">Maximum Participants</p>

																<h6 className="mb-0 fw-semibold">{selectedSession?.maximumParticipants}</h6>
															</div>
														</div>
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>

								<div className="col-lg-6 mb-3">
									<div className="card  shadow-sm h-100">
										<div className="card-header bg-light">
											<h5 className="mb-0">
												<i className="ti ti-file-certificate me-2"></i>
												Assessment Details
											</h5>
										</div>

										<div className="card-body">
											<div className="row g-3">
												{/* Passing Percentage */}

												<div className="col-12">
													<div className="border rounded p-3 bg-light">
														<div className="d-flex align-items-center gap-3 mb-3">
															<div className="avatar bg-success rounded-circle">
																<i className="ti ti-award text-white"></i>
															</div>

															<div className="flex-grow-1">
																<div className="d-flex justify-content-between align-items-center">
																	<div>
																		<p className="text-muted mb-1 small">Passing Percentage</p>

																		<h6 className="mb-0 fw-semibold">Minimum Pass Mark</h6>
																	</div>

																	<span className="badge bg-success fs-6">{selectedSession?.passingPercentage}%</span>
																</div>
															</div>
														</div>

														<div className="progress" style={{ height: "10px" }}>
															<div
																className="progress-bar progress-bar-striped bg-success"
																style={{
																	width: `${selectedSession?.passingPercentage}%`,
																}}
															/>
														</div>
													</div>
												</div>

												{/* Assessment Duration */}

												<div className="col-12">
													<div className="border rounded p-3 bg-light">
														<div className="d-flex align-items-center gap-3">
															<div className="avatar bg-primary rounded-circle">
																<i className="ti ti-clock-hour-3 text-white"></i>
															</div>

															<div>
																<p className="text-muted mb-1 small">Assessment Duration</p>

																<h6 className="mb-0 fw-semibold">
																	{selectedSession?.assessmentDurationMinutes} Minutes
																</h6>
															</div>
														</div>
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>
							</div>

							{/* ===== Footer Information ===== */}

							<div className="card  shadow-sm">
								<div className="card-body">
									<div className="row g-3">
										{/* Location */}

										<div className="col-lg-6">
											<div className="border rounded p-3 bg-light h-100">
												<div className="d-flex align-items-center gap-3">
													<div className="avatar bg-danger rounded-circle">
														<i className="ti ti-map-pin text-white"></i>
													</div>

													<div>
														<p className="text-muted mb-1 small">Location</p>

														<h6 className="mb-0 fw-semibold">{selectedSession?.location}</h6>
													</div>
												</div>
											</div>
										</div>

										{/* Created By */}

										<div className="col-lg-6">
											<div className="border rounded p-3 bg-light h-100">
												<div className="d-flex align-items-center gap-3">
													<div className="avatar avatar-lg bg-primary rounded-circle">
														<span className="fs-5">{selectedSession?.createdBy?.charAt(0).toUpperCase()}</span>
													</div>

													<div>
														<p className="text-muted mb-1 small">Created By</p>

														<h6 className="mb-0 fw-semibold">{selectedSession?.createdBy}</h6>
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>
							</div>
						</div>

						{/* ================= Footer ================= */}

						<div className="modal-footer ">
							<button type="button" className="btn btn-secondary" data-bs-dismiss="modal">
								Close
							</button>
						</div>
					</div>
				</div>
			</div>
			{/* -------------------------------- view Session Modal ------------------------------- */}
			{/* -------------------------------- Session Cancel ------------------------------- */}
			<div
				className="modal fade"
				id="cancel_session_modal"
				tabIndex={-1}
				data-bs-backdrop="static"
				data-bs-keyboard="false"
			>
				<div className="modal-dialog modal-dialog-centered">
					<div className="modal-content border-0 shadow-lg rounded-4">
						<div className="modal-body p-4">
							<div className="text-center">
								<div
									className="mx-auto mb-4 d-flex align-items-center justify-content-center rounded-circle bg-danger-subtle"
									style={{
										width: "72px",
										height: "72px",
									}}
								>
									<i className="ti ti-alert-triangle fs-1 text-danger"></i>
								</div>

								<h4 className="fw-bold mb-2">Cancel Session?</h4>

								<h5 className="fw-semibold text-primary mb-3">{selectedCancelSession?.sessionName}</h5>

								<p className="text-danger-emphasis small mb-0">
									This action will immediately cancel this session and participants will no longer be able to attend it.
								</p>
							</div>
						</div>

						<div className="modal-footer border-0 pt-0 px-4 pb-4">
							<button
								type="button"
								className="btn btn-success flex-fill"
								data-bs-dismiss="modal"
								disabled={isCancelling}
							>
								Keep Session
							</button>

							<button
								type="button"
								className="btn btn-danger flex-fill"
								onClick={confirmCancelSession}
								disabled={isCancelling}
							>
								{isCancelling ? (
									<>
										<span className="spinner-border spinner-border-sm me-2"></span>
										Cancelling...
									</>
								) : (
									<>
										<i className="ti ti-ban me-2"></i>
										Yes, Cancel
									</>
								)}
							</button>
						</div>
					</div>
				</div>
			</div>

			{/* -------------------------------- Session Cancel ------------------------------- */}

			{/* -------------------------------- Session Status Change ------------------------------- */}
			<div
				className="modal fade"
				id="change_status_modal"
				tabIndex={-1}
				data-bs-backdrop="static"
				data-bs-keyboard="false"
			>
				<div className="modal-dialog modal-dialog-centered modal-lg">
					<div className="modal-content border-0 shadow-lg rounded-4 overflow-hidden">
						{/* Header */}

						<div className="modal-header bg-primary text-white border-0 py-3">
							<div>
								<h4 className="modal-title d-flex align-items-center mb-1">
									<i className="ti ti-refresh me-2 fs-3"></i>
									Change Session Status
								</h4>

								<small className="opacity-75">Update the current session status</small>
							</div>

							<button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
						</div>

						{/* Body */}

						<div className="modal-body p-4">
							{/* Session Card */}

							<div className="card border-0 bg-light rounded-4 mb-4">
								<div className="card-body">
									<div className="d-flex align-items-center">
										<div
											className="rounded-circle bg-primary text-white d-flex align-items-center justify-content-center me-3"
											style={{
												width: 55,
												height: 55,
											}}
										>
											<i className="ti ti-calendar-event fs-3"></i>
										</div>

										<div>
											<h5 className="fw-semibold mb-1">{selectedStatusSession?.sessionName}</h5>

											<small className="text-muted">Session Information</small>
										</div>
									</div>
								</div>
							</div>

							{/* Current Status */}

							<div className="mb-4">
								<label className="form-label fw-semibold mb-2">
									<i className="ti ti-current-location me-2 text-primary"></i>
									Current Status
								</label>

								<div>
									<span className="badge bg-success fs-6 px-3 py-2 rounded-pill">
										{selectedStatusSession?.sessionStatus}
									</span>
								</div>
							</div>

							{/* New Status */}

							<div className="mb-4">
								<label className="form-label fw-semibold">
									<i className="ti ti-arrows-exchange me-2 text-primary"></i>
									New Status
								</label>

								<select
									className="form-select form-select-lg"
									value={newStatus}
									onChange={(e) => setNewStatus(e.target.value as "REGISTRATION_CLOSED" | "ACTIVE")}
								>
									<option value="REGISTRATION_CLOSED">Registration Closed</option>

									<option value="ACTIVE">Active</option>
								</select>
							</div>

							{/* Warning */}

							<div className="alert alert-warning border-0 rounded-4 d-flex">
								<div className="me-3">
									<i className="ti ti-alert-triangle-filled fs-2"></i>
								</div>

								<div>
									<h6 className="fw-bold mb-1">Important</h6>

									<p className="mb-0">
										Changing the session status will immediately affect participant registration and access.
									</p>
								</div>
							</div>
						</div>

						{/* Footer */}

						<div className="modal-footer border-0 px-4 pb-4">
							<button type="button" className="btn btn-light px-4" data-bs-dismiss="modal">
								<i className="ti ti-x me-2"></i>
								Cancel
							</button>

							<button
								type="button"
								className="btn btn-primary px-4"
								onClick={confirmStatusChange}
								disabled={isUpdatingStatus}
							>
								{isUpdatingStatus ? (
									<>
										<span className="spinner-border spinner-border-sm me-2"></span>
										Updating...
									</>
								) : (
									<>
										<i className="ti ti-check me-2"></i>
										Update Status
									</>
								)}
							</button>
						</div>
					</div>
				</div>
			</div>
			{/* -------------------------------- Session Status Change ------------------------------- */}
		</div>
	);
};

export default SessionListPage;

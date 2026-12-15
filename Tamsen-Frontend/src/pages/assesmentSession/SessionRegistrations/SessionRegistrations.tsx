import { useQuery } from "@tanstack/react-query";
import axios from "axios";
import dayjs from "dayjs";
import { useEffect, useState } from "react";
import CountUp from "react-countup";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";

import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";

/* ========================================================================== */
/*                                   TYPES                                    */
/* ========================================================================== */

interface Student {
	id: number;
	fullName: string;
	email: string;
	mobileNumber?: string | null;
	employeeId?: string | null;
}

interface Registration {
	id: number;
	registrationCode: string;
	student: Student;
	formDataJson: string | null;
	registeredAt: string;
	fullName: string;
	email: string;
}

interface RegistrationPageData {
	content: Registration[];
	totalElements: number;
	totalPages: number;
	currentPage: number;
	pageSize: number;
}

interface RegistrationResponse {
	success: boolean;
	message: string;
	data: RegistrationPageData;
}

interface RegistrationErrorResponse {
	success?: false;
	message?: string;
	data?: Record<string, string>;
}

interface LocationState {
	sessionTitle?: string;
	sessionCode?: string;
}

type DynamicFormValue = string | number | boolean | null | string[] | number[] | Record<string, unknown>;

type DynamicFormData = Record<string, DynamicFormValue>;

/* ========================================================================== */
/*                                 CONSTANTS                                  */
/* ========================================================================== */

const PAGE_SIZE = 20;

/* ========================================================================== */
/*                                  HELPERS                                   */
/* ========================================================================== */

const parseFormDataJson = (formDataJson: string | null | undefined): DynamicFormData => {
	if (!formDataJson?.trim()) {
		return {};
	}

	try {
		const parsedValue: unknown = JSON.parse(formDataJson);

		if (typeof parsedValue === "object" && parsedValue !== null && !Array.isArray(parsedValue)) {
			return parsedValue as DynamicFormData;
		}

		return {};
	} catch {
		return {};
	}
};

const formatFieldLabel = (fieldKey: string): string => {
	return fieldKey
		.replace(/([a-z0-9])([A-Z])/g, "$1 $2")
		.replace(/[_-]+/g, " ")
		.replace(/\s+/g, " ")
		.trim()
		.replace(/\b\w/g, (character) => character.toUpperCase());
};

const formatDynamicValue = (value: DynamicFormValue): string => {
	if (value === null || value === undefined) {
		return "—";
	}

	if (Array.isArray(value)) {
		return value.length > 0 ? value.join(", ") : "—";
	}

	if (typeof value === "object") {
		try {
			return JSON.stringify(value);
		} catch {
			return "—";
		}
	}

	const normalizedValue = String(value).trim();

	return normalizedValue || "—";
};

/* ========================================================================== */
/*                         SESSION REGISTRATIONS                              */
/* ========================================================================== */

const SessionRegistrations = () => {
	/* ====================================================================== */
	/*                                ROUTER                                  */
	/* ====================================================================== */

	const { sessionId } = useParams<{ sessionId: string }>();

	const location = useLocation();

	const navigate = useNavigate();

	const routeState = location.state as LocationState | null;

	/* ====================================================================== */
	/*                                 STATE                                  */
	/* ====================================================================== */

	const [page, setPage] = useState(0);

	const [selectedRegistration, setSelectedRegistration] = useState<Registration | null>(null);

	// Add this useEffect for cleanup
	useEffect(() => {
		const modalEl = document.getElementById("registrationDetailsModal");
		if (!modalEl) return;

		const handleHidden = () => setSelectedRegistration(null);
		modalEl.addEventListener("hidden.bs.modal", handleHidden);
		return () => modalEl.removeEventListener("hidden.bs.modal", handleHidden);
	}, []);

	/* ====================================================================== */
	/*                                  API                                   */
	/* ====================================================================== */

	const fetchRegistrations = async (): Promise<RegistrationPageData> => {
		if (!sessionId) {
			throw new Error("Session identifier is missing.");
		}

		const response = await api.get<RegistrationResponse>(`/registrations/session/${sessionId}`, {
			params: {
				page,
				size: PAGE_SIZE,
				sort: "registeredAt,desc",
			},
		});

		return response.data.data;
	};

	/* ====================================================================== */
	/*                                 QUERY                                  */
	/* ====================================================================== */

	const { data, isLoading, isFetching, isError, error, refetch } = useQuery<RegistrationPageData>({
		queryKey: ["session-registrations", sessionId, page],

		queryFn: fetchRegistrations,

		enabled: Boolean(sessionId),

		placeholderData: (previousData) => previousData,

		retry: 1,

		staleTime: 30 * 1000,
	});

	/* ====================================================================== */
	/*                            ERROR TOAST                                  */
	/* ====================================================================== */

	useEffect(() => {
		if (!isError) {
			return;
		}

		let errorMessage = "Registration records could not be loaded.";

		if (axios.isAxiosError<RegistrationErrorResponse>(error)) {
			errorMessage = error.response?.data?.message ?? error.message ?? errorMessage;
		} else if (error instanceof Error) {
			errorMessage = error.message;
		}

		toast.error(errorMessage, {
			toastId: `session-registrations-load-error-${sessionId}`,
		});
	}, [isError, error, sessionId]);

	/* ====================================================================== */
	/*                         INVALID SESSION TOAST                           */
	/* ====================================================================== */

	useEffect(() => {
		if (!sessionId) {
			toast.error("Unable to open registrations because the session reference is missing.", {
				toastId: "missing-registration-session-id",
			});
		}
	}, [sessionId]);

	/* ====================================================================== */
	/*                           DERIVED VALUES                                */
	/* ====================================================================== */

	const registrations = data?.content ?? [];

	const totalRegistrations = data?.totalElements ?? 0;

	const currentPage = data?.currentPage ?? page;

	const totalPages = data?.totalPages ?? 0;

	const pageSize = data?.pageSize ?? PAGE_SIZE;

	const startRecord = totalRegistrations === 0 ? 0 : currentPage * pageSize + 1;

	const endRecord = Math.min((currentPage + 1) * pageSize, totalRegistrations);

	const latestRegistration = registrations[0]?.registeredAt;

	const selectedDynamicFormData = selectedRegistration ? parseFormDataJson(selectedRegistration.formDataJson) : {};

	const selectedDynamicEntries = Object.entries(selectedDynamicFormData);

	/* ====================================================================== */
	/*                              PAGINATION                                 */
	/* ====================================================================== */

	const handlePreviousPage = () => {
		setPage((previousPage) => Math.max(previousPage - 1, 0));
	};

	const handleNextPage = () => {
		setPage((previousPage) => {
			if (previousPage + 1 >= totalPages) {
				return previousPage;
			}

			return previousPage + 1;
		});
	};

	/* ====================================================================== */
	/*                                RENDER                                  */
	/* ====================================================================== */

	return (
		<div className="page-wrapper">
			<div className="content">
				{/* ========================================================== */}
				{/*                           HEADER                           */}
				{/* ========================================================== */}

				<div className="d-md-flex d-block align-items-center justify-content-between mb-4">
					<div className="breadcrumb-arrow">
						<h4 className="mb-1">Session Registrations</h4>

						<ol className="breadcrumb m-0 py-0">
							<li className="breadcrumb-item">
								<Link to={all_routes.dashboard}>Home</Link>
							</li>

							<li className="breadcrumb-item">
								<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
							</li>

							<li className="breadcrumb-item active">Registrations</li>
						</ol>
					</div>

					<div className="d-flex align-items-center gap-2 mt-md-0 mt-3">
						<button type="button" className="btn btn-light border" onClick={() => navigate(-1)}>
							<i className="ti ti-arrow-left me-2" />
							Back
						</button>

						<button
							type="button"
							className="btn btn-primary"
							disabled={isFetching}
							onClick={() => {
								void refetch();
							}}
						>
							{isFetching ? (
								<>
									<span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true" />
									Refreshing...
								</>
							) : (
								<>
									<i className="ti ti-refresh me-2" />
									Refresh
								</>
							)}
						</button>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                     SESSION SUMMARY                        */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm mb-4 overflow-hidden">
					<div className="card-body p-4">
						<div className="d-flex flex-column flex-lg-row align-items-lg-center justify-content-between gap-4">
							<div className="d-flex align-items-center gap-3">
								<div className="avatar avatar-xl bg-primary rounded-circle flex-shrink-0">
									<i className="ti ti-users-group fs-2" />
								</div>

								<div>
									<div className="d-flex flex-wrap align-items-center gap-2 mb-1">
										<h4 className="mb-0 fw-semibold">{routeState?.sessionTitle || "Assessment Session"}</h4>

										{routeState?.sessionCode && (
											<span className="badge bg-light text-dark border px-3 py-2">{routeState.sessionCode}</span>
										)}
									</div>

									<p className="text-muted mb-0">Review and manage students registered for this assessment session.</p>
								</div>
							</div>

							<div className="d-flex align-items-center gap-2">
								<span className="badge badge-lg badge-outline-primary px-3 py-2">
									<i className="ti ti-hash me-1" />
									Session ID: {sessionId}
								</span>
							</div>
						</div>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                            STATS                           */}
				{/* ========================================================== */}

				<div className="row">
					<div className="col-xl-4 col-md-6 d-flex">
						<div className="card flex-fill border-0 shadow-sm">
							<div className="card-body">
								<div className="d-flex align-items-center justify-content-between">
									<div>
										<p className="text-muted mb-1">Total Registrations</p>

										<h3 className="mb-0">
											{data && <CountUp start={0} end={totalRegistrations} autoAnimate duration={2.75} />}
										</h3>
									</div>

									<div className="avatar avatar-xl rounded-circle bg-primary">
										<i className="ti ti-users fs-3" />
									</div>
								</div>
							</div>
						</div>
					</div>

					<div className="col-xl-4 col-md-6 d-flex">
						<div className="card flex-fill border-0 shadow-sm">
							<div className="card-body">
								<div className="d-flex align-items-center justify-content-between">
									<div>
										<p className="text-muted mb-1">Total Pages</p>

										<h3 className="mb-0">{data && <CountUp start={0} end={totalPages} autoAnimate duration={2} />}</h3>
									</div>

									<div className="avatar avatar-xl rounded-circle bg-success">
										<i className="ti ti-files fs-3" />
									</div>
								</div>
							</div>
						</div>
					</div>

					<div className="col-xl-4 col-md-6 d-flex">
						<div className="card flex-fill border-0 shadow-sm">
							<div className="card-body">
								<div className="d-flex align-items-center justify-content-between">
									<div className="overflow-hidden">
										<p className="text-muted mb-1">Latest Registration</p>

										<h6 className="mb-0 text-truncate">
											{latestRegistration
												? dayjs(latestRegistration).format("DD MMM YYYY, hh:mm A")
												: "No registrations yet"}
										</h6>
									</div>

									<div className="avatar avatar-xl rounded-circle bg-info">
										<i className="ti ti-clock-check fs-3" />
									</div>
								</div>
							</div>
						</div>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                    REGISTRATION LIST                       */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm">
					<div className="card-header d-flex flex-wrap align-items-center justify-content-between gap-3">
						<div>
							<h5 className="mb-1">Registered Students</h5>

							<p className="text-muted mb-0">Students who completed registration for this session</p>
						</div>

						<span className="badge badge-lg badge-outline-primary px-3 py-2">
							{totalRegistrations} {totalRegistrations === 1 ? "Registration" : "Registrations"}
						</span>
					</div>

					<div className="card-body p-0">
						{/* ================================================== */}
						{/*                   INITIAL LOADING                  */}
						{/* ================================================== */}

						{isLoading ? (
							<div
								className="d-flex flex-column align-items-center justify-content-center px-3"
								style={{ minHeight: "420px" }}
							>
								<div
									className="position-relative d-flex align-items-center justify-content-center mb-4"
									style={{
										width: "90px",
										height: "90px",
									}}
								>
									<div
										className="spinner-border text-primary"
										role="status"
										style={{
											width: "70px",
											height: "70px",
										}}
									>
										<span className="visually-hidden">Loading registrations...</span>
									</div>

									<i className="ti ti-users position-absolute fs-3 text-primary" />
								</div>

								<h5 className="fw-semibold mb-2">Loading Registrations</h5>

								<p className="text-muted text-center mb-0" style={{ maxWidth: "420px" }}>
									We&apos;re retrieving the latest student registration records for this assessment session.
								</p>
							</div>
						) : isError ? (
							/* ================================================== */
							/*                       ERROR                        */
							/* ================================================== */

							<div
								className="d-flex flex-column align-items-center justify-content-center text-center px-4 py-5"
								style={{ minHeight: "420px" }}
							>
								<div
									className="bg-danger-subtle rounded-circle d-flex align-items-center justify-content-center mb-4"
									style={{
										width: "96px",
										height: "96px",
									}}
								>
									<i className="ti ti-cloud-x fs-1 text-danger" />
								</div>

								<h4 className="fw-semibold mb-2">Registrations Couldn&apos;t Be Loaded</h4>

								<p className="text-muted mb-4" style={{ maxWidth: "520px" }}>
									We were unable to retrieve registration records for this session. The service may be temporarily
									unavailable or the request could not be completed.
								</p>

								<div className="d-flex flex-wrap justify-content-center gap-2">
									<button
										type="button"
										className="btn btn-primary"
										onClick={() => {
											void refetch();
										}}
									>
										<i className="ti ti-refresh me-2" />
										Try Again
									</button>

									<button type="button" className="btn btn-light border" onClick={() => navigate(-1)}>
										<i className="ti ti-arrow-left me-2" />
										Back to Sessions
									</button>
								</div>
							</div>
						) : registrations.length === 0 ? (
							/* ================================================== */
							/*                       EMPTY                        */
							/* ================================================== */

							<div
								className="d-flex flex-column align-items-center justify-content-center text-center px-4 py-5"
								style={{ minHeight: "420px" }}
							>
								<div
									className="bg-primary-subtle rounded-circle d-flex align-items-center justify-content-center mb-4"
									style={{
										width: "96px",
										height: "96px",
									}}
								>
									<i className="ti ti-user-search fs-1 text-primary" />
								</div>

								<h4 className="fw-semibold mb-2">No Registrations Yet</h4>

								<p className="text-muted mb-4" style={{ maxWidth: "520px" }}>
									No students have registered for this assessment session yet. New registrations will appear here
									automatically after the list is refreshed.
								</p>

								<button
									type="button"
									className="btn btn-primary"
									onClick={() => {
										void refetch();
									}}
								>
									<i className="ti ti-refresh me-2" />
									Check Again
								</button>
							</div>
						) : (
							/* ================================================== */
							/*                       TABLE                        */
							/* ================================================== */

							<div
								className="table-responsive custom-scroll scrollable"
								style={{
									maxHeight: "650px",
									overflowY: "auto",
								}}
							>
								<table className="table table-hover table-bordered align-middle mb-0">
									<thead className="table-light sticky-top" style={{ zIndex: 1 }}>
										<tr>
											<th className="text-center" style={{ width: "80px" }}>
												S.No
											</th>

											<th style={{ minWidth: "180px" }}>Registration Code</th>

											<th style={{ minWidth: "220px" }}>Full Name</th>

											<th style={{ minWidth: "260px" }}>Email</th>

											<th style={{ minWidth: "220px" }}>Registered At</th>

											<th className="text-center" style={{ width: "120px" }}>
												Action
											</th>
										</tr>
									</thead>

									<tbody>
										{registrations.map((registration, index) => (
											<tr key={registration.id}>
												<td className="text-center fw-semibold">{currentPage * pageSize + index + 1}.</td>

												<td>
													<span className="badge bg-light text-primary border border-primary px-3 py-2">
														<i className="ti ti-ticket me-1" />

														{registration.registrationCode}
													</span>
												</td>

												<td>
													<div className="d-flex align-items-center gap-2">
														<div className="avatar avatar-sm bg-primary-subtle text-primary rounded-circle flex-shrink-0">
															<i className="ti ti-user" />
														</div>

														<span className="fw-semibold">{registration.fullName || "—"}</span>
													</div>
												</td>

												<td>
													<div className="d-flex align-items-center gap-2">
														<div className="avatar avatar-sm bg-info-subtle text-info rounded-circle flex-shrink-0">
															<i className="ti ti-mail" />
														</div>

														<span className="text-break">{registration.email || "—"}</span>
													</div>
												</td>
												<td>
													<div className="d-flex flex-column">
														<span className="fw-semibold">
															{dayjs(registration.registeredAt).format("DD MMM YYYY")}
														</span>

														<small className="text-muted">
															<i className="ti ti-clock me-1" />

															{dayjs(registration.registeredAt).format("hh:mm A")}
														</small>
													</div>
												</td>

												<td className="text-center">
													<button
														type="button"
														className="btn btn-sm btn-primary"
														data-bs-toggle="modal"
														data-bs-target="#registrationDetailsModal"
														onClick={() => setSelectedRegistration(registration)}
													>
														<i className="ti ti-eye me-1" />
														View
													</button>
												</td>
											</tr>
										))}
									</tbody>
								</table>
							</div>
						)}
					</div>

					{/* ====================================================== */}
					{/*                        PAGINATION                      */}
					{/* ====================================================== */}

					{!isLoading && !isError && totalRegistrations > 0 && (
						<div className="card-footer">
							<div className="d-flex flex-column flex-md-row align-items-md-center justify-content-between gap-3">
								<div>
									<p className="mb-0 text-muted">
										Showing <span className="fw-semibold text-dark">{startRecord}</span> to{" "}
										<span className="fw-semibold text-dark">{endRecord}</span> of{" "}
										<span className="fw-semibold text-dark">{totalRegistrations}</span> registrations
									</p>
								</div>

								<div className="d-flex align-items-center gap-2">
									<span className="badge bg-light text-dark border px-3 py-2">
										Page {currentPage + 1} of {Math.max(totalPages, 1)}
									</span>

									<button
										type="button"
										className="btn btn-light border"
										disabled={page === 0 || isFetching}
										onClick={handlePreviousPage}
									>
										<i className="ti ti-chevron-left me-1" />
										Previous
									</button>

									<button
										type="button"
										className="btn btn-primary"
										disabled={page + 1 >= totalPages || isFetching}
										onClick={handleNextPage}
									>
										Next
										<i className="ti ti-chevron-right ms-1" />
									</button>
								</div>
							</div>
						</div>
					)}
				</div>

				{/* ========================================================== */}
				{/*                   REGISTRATION MODAL                       */}
				{/* ========================================================== */}

				{
					<div className="modal fade" id="registrationDetailsModal" tabIndex={-1} aria-hidden="true">
						<div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable">
							<div className="modal-content border-0 rounded-4 overflow-hidden">
								{/* ================================================== */}
								{/*                       HEADER                       */}
								{/* ================================================== */}

								<div className="modal-header bg-primary text-white border-0 px-4 px-md-5 py-4">
									<div>
										<span className="badge bg-white text-primary mb-2">{selectedRegistration?.registrationCode}</span>

										<h4 className="modal-title text-white fw-semibold mb-1">Registration Form Response</h4>

										<p className="mb-0 text-white-50">View student details and submitted dynamic form information.</p>
									</div>

									<button
										type="button"
										className="btn-close btn-close-white"
										data-bs-dismiss="modal"
										aria-label="Close"
									/>
								</div>

								{/* ================================================== */}
								{/*                        BODY                        */}
								{/* ================================================== */}

								<div className="modal-body scrollable bg-light p-3 p-md-5">
									<div
										className="bg-white border rounded-4 mx-auto overflow-hidden"
										style={{
											maxWidth: "850px",
										}}
									>
										{/* ========================================== */}
										{/*        MANDATORY STUDENT DETAILS           */}
										{/* ========================================== */}

										<div className="p-4 p-md-5 border-bottom">
											<div className="d-flex align-items-center gap-3 mb-4">
												<div className="avatar avatar-lg bg-primary-subtle text-primary rounded-circle flex-shrink-0">
													<i className="ti ti-user fs-4" />
												</div>

												<div>
													<h5 className="fw-semibold mb-1">Student Details</h5>

													<p className="text-muted small mb-0">Mandatory registration information</p>
												</div>
											</div>

											<div className="row g-4">
												<div className="col-12">
													<label htmlFor="modal-full-name" className="form-label fw-semibold mb-2">
														Full Name
													</label>

													<input
														id="modal-full-name"
														type="text"
														className="form-control form-control-lg bg-white"
														value={selectedRegistration?.fullName || ""}
														readOnly
													/>
												</div>

												<div className="col-12">
													<label htmlFor="modal-email" className="form-label fw-semibold mb-2">
														Email Address
													</label>

													<input
														id="modal-email"
														type="email"
														className="form-control form-control-lg bg-white"
														value={selectedRegistration?.email || ""}
														readOnly
													/>
												</div>

												{selectedRegistration?.student?.mobileNumber && (
													<div className="col-12">
														<label htmlFor="modal-mobile-number" className="form-label fw-semibold mb-2">
															Mobile Number
														</label>

														<input
															id="modal-mobile-number"
															type="text"
															className="form-control form-control-lg bg-white"
															value={selectedRegistration.student.mobileNumber}
															readOnly
														/>
													</div>
												)}

												{selectedRegistration?.student?.employeeId && (
													<div className="col-12">
														<label htmlFor="modal-employee-id" className="form-label fw-semibold mb-2">
															Employee ID
														</label>

														<input
															id="modal-employee-id"
															type="text"
															className="form-control form-control-lg bg-white"
															value={selectedRegistration.student.employeeId}
															readOnly
														/>
													</div>
												)}
											</div>
										</div>

										{/* ========================================== */}
										{/*            DYNAMIC FORM DETAILS            */}
										{/* ========================================== */}

										<div className="p-4 p-md-5">
											<div className="d-flex align-items-center gap-3 mb-4">
												<div className="avatar avatar-lg bg-info-subtle text-info rounded-circle flex-shrink-0">
													<i className="ti ti-forms fs-4" />
												</div>

												<div>
													<h5 className="fw-semibold mb-1">Form Responses</h5>

													<p className="text-muted small mb-0">Dynamic information submitted during registration</p>
												</div>
											</div>

											{selectedDynamicEntries.length > 0 ? (
												selectedDynamicEntries.map(([key, value], index) => (
													<div
														key={key}
														className={index !== selectedDynamicEntries.length - 1 ? "pb-4 mb-4 border-bottom" : ""}
													>
														<label htmlFor={`modal-dynamic-${key}`} className="form-label fw-semibold mb-2">
															{formatFieldLabel(key)}
														</label>

														<input
															id={`modal-dynamic-${key}`}
															type="text"
															className="form-control form-control-lg bg-white"
															value={formatDynamicValue(value)}
															readOnly
														/>
													</div>
												))
											) : (
												<div className="text-center py-4">
													<div
														className="bg-light rounded-circle d-flex align-items-center justify-content-center mx-auto mb-3"
														style={{
															width: "72px",
															height: "72px",
														}}
													>
														<i className="ti ti-file-off fs-2 text-muted" />
													</div>

													<h6 className="fw-semibold mb-1">No Dynamic Responses</h6>

													<p className="text-muted small mb-0">
														No additional form information was submitted for this registration.
													</p>
												</div>
											)}
										</div>
									</div>

									{/* ========================================== */}
									{/*           REGISTRATION META INFO           */}
									{/* ========================================== */}

									<div
										className="bg-white border rounded-4 mx-auto mt-4 p-4"
										style={{
											maxWidth: "850px",
										}}
									>
										<div className="row g-3">
											<div className="col-md-6">
												<p className="text-muted small mb-1">Registration Code</p>

												<p className="fw-semibold mb-0">{selectedRegistration?.registrationCode}</p>
											</div>

											<div className="col-md-6">
												<p className="text-muted small mb-1">Registered At</p>

												<p className="fw-semibold mb-0">
													{dayjs(selectedRegistration?.registeredAt).format("DD MMM YYYY, hh:mm A")}
												</p>
											</div>
										</div>
									</div>
								</div>

								{/* ================================================== */}
								{/*                       FOOTER                       */}
								{/* ================================================== */}

								<div className="modal-footer bg-white px-4 px-md-5 py-3">
									<button type="button" className="btn btn-danger px-4" data-bs-dismiss="modal">
										<i className="ti ti-x me-2" />
										Close
									</button>
								</div>
							</div>
						</div>
					</div>
				}
			</div>
		</div>
	);
};

export default SessionRegistrations;

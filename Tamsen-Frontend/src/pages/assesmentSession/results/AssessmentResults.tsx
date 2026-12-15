import { useQuery } from "@tanstack/react-query";
import axios from "axios";
import dayjs from "dayjs";
import { useEffect, useMemo, useState } from "react";
import CountUp from "react-countup";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";

import { all_routes } from "../../../routes/all_routes";

import { getAssessmentAnalytics, getAssessmentAttempts, getAssessmentBySession } from "./assessment-results.api";

import type { AssessmentAttempt, AttemptResult } from "./assessment-results.types";

/* ========================================================================== */
/*                                   TYPES                                    */
/* ========================================================================== */

interface LocationState {
	sessionTitle?: string;
	sessionCode?: string;
}

interface ApiErrorResponse {
	success?: boolean;
	message?: string;
	data?: unknown;
}

type ResultFilter = "ALL" | AttemptResult;

/* ========================================================================== */
/*                                 CONSTANTS                                  */
/* ========================================================================== */

const PAGE_SIZE = 20;

const RESULT_FILTER_OPTIONS: Array<{
	value: ResultFilter;
	label: string;
}> = [
	{
		value: "ALL",
		label: "All Results",
	},
	{
		value: "PASS",
		label: "Passed",
	},
	{
		value: "FAIL",
		label: "Failed",
	},
	{
		value: "IN_PROGRESS",
		label: "In Progress",
	},
	{
		value: "PENDING",
		label: "Pending",
	},
];

/* ========================================================================== */
/*                                  HELPERS                                   */
/* ========================================================================== */

const getErrorMessage = (error: unknown, fallbackMessage = "Something went wrong."): string => {
	if (axios.isAxiosError<ApiErrorResponse>(error)) {
		const responseMessage = error.response?.data?.message;

		if (typeof responseMessage === "string" && responseMessage.trim()) {
			return responseMessage;
		}

		if (error.message?.trim()) {
			return error.message;
		}
	}

	if (error instanceof Error && error.message.trim()) {
		return error.message;
	}

	return fallbackMessage;
};

const formatDateTime = (value?: string | null): string => {
	if (!value) {
		return "—";
	}

	const parsedDate = dayjs(value);

	if (!parsedDate.isValid()) {
		return "—";
	}

	return parsedDate.format("DD MMM YYYY, hh:mm A");
};

const formatPercentage = (value?: number | null): string => {
	if (value === null || value === undefined) {
		return "—";
	}

	return `${Number(value).toFixed(2)}%`;
};

const formatScore = (value?: number | null): string => {
	if (value === null || value === undefined) {
		return "—";
	}

	return Number(value).toFixed(2);
};

const formatMarks = (obtainedMarks?: number | null, totalMarks?: number | null): string => {
	if (obtainedMarks === null || obtainedMarks === undefined || totalMarks === null || totalMarks === undefined) {
		return "—";
	}

	return `${obtainedMarks} / ${totalMarks}`;
};

const formatTimeTaken = (seconds?: number | null): string => {
	if (seconds === null || seconds === undefined) {
		return "—";
	}

	const totalSeconds = Math.max(0, Number(seconds));

	const minutes = Math.floor(totalSeconds / 60);

	const remainingSeconds = totalSeconds % 60;

	return `${minutes}m ${remainingSeconds}s`;
};

const getResultBadgeClass = (result: AttemptResult): string => {
	switch (result) {
		case "PASS":
			return "badge-soft-success";

		case "FAIL":
			return "badge-soft-danger";

		case "IN_PROGRESS":
			return "badge-soft-warning";

		case "PENDING":
			return "badge-soft-info";

		default:
			return "badge-soft-secondary";
	}
};

const getResultLabel = (result: AttemptResult): string => {
	switch (result) {
		case "PASS":
			return "Passed";

		case "FAIL":
			return "Failed";

		case "IN_PROGRESS":
			return "In Progress";

		case "PENDING":
			return "Pending";

		default:
			return result;
	}
};

/* ========================================================================== */
/*                              SUMMARY CARD                                  */
/* ========================================================================== */

interface SummaryCardProps {
	title: string;

	value: number;

	icon: string;

	color: "primary" | "success" | "danger" | "warning" | "info";
}

const SummaryCard = ({ title, value, icon, color }: SummaryCardProps) => {
	return (
		<div className="col-xl-3 col-md-6">
			<div className="card shadow-sm border-0 h-100">
				<div className="card-body">
					<div className="d-flex align-items-center justify-content-between">
						<div>
							<p className="text-muted mb-1">{title}</p>

							<h3 className="mb-0">
								<CountUp end={value} duration={0.8} />
							</h3>
						</div>

						<div className={`avatar avatar-lg bg-${color}-transparent rounded-circle`}>
							<i className={`ti ${icon} fs-24 text-${color}`} />
						</div>
					</div>
				</div>
			</div>
		</div>
	);
};

/* ========================================================================== */
/*                           ASSESSMENT RESULTS                               */
/* ========================================================================== */

const AssessmentResults = () => {
	/* ====================================================================== */
	/*                                ROUTER                                  */
	/* ====================================================================== */

	const { sessionId: sessionIdParam } = useParams<{
		sessionId: string;
	}>();

	const location = useLocation();

	const navigate = useNavigate();

	const locationState = location.state as LocationState | null;

	/* ====================================================================== */
	/*                                 STATE                                  */
	/* ====================================================================== */

	const [page, setPage] = useState(0);

	const [resultFilter, setResultFilter] = useState<ResultFilter>("ALL");

	const [selectedAttempt, setSelectedAttempt] = useState<AssessmentAttempt | null>(null);

	/* ====================================================================== */
	/*                           DERIVED SESSION ID                            */
	/* ====================================================================== */

	const sessionId = useMemo(() => {
		const parsedSessionId = Number(sessionIdParam);

		if (!Number.isInteger(parsedSessionId) || parsedSessionId <= 0) {
			return null;
		}

		return parsedSessionId;
	}, [sessionIdParam]);

	/* ====================================================================== */
	/*                      GET ASSESSMENT BY SESSION                         */
	/* ====================================================================== */

	const {
		data: assessment,

		isLoading: assessmentIsLoading,

		isFetching: assessmentIsFetching,

		isError: assessmentIsError,

		error: assessmentError,

		refetch: refetchAssessment,
	} = useQuery({
		queryKey: ["assessment-results", "assessment", sessionId],

		queryFn: () => {
			if (!sessionId) {
				throw new Error("Invalid session ID.");
			}

			return getAssessmentBySession(sessionId);
		},

		enabled: Boolean(sessionId),

		retry: (failureCount, error) => {
			if (axios.isAxiosError(error)) {
				const status = error.response?.status;

				if (status === 400 || status === 404) {
					return false;
				}
			}

			return failureCount < 2;
		},

		staleTime: 30 * 1000,
	});

	/* ====================================================================== */
	/*                           ASSESSMENT ID                                 */
	/* ====================================================================== */

	const assessmentId = assessment?.id ?? null;

	/* ====================================================================== */
	/*                         GET ASSESSMENT ATTEMPTS                        */
	/* ====================================================================== */

	const {
		data: attemptsPage,

		isLoading: attemptsIsLoading,

		isFetching: attemptsIsFetching,

		isError: attemptsIsError,

		error: attemptsError,

		refetch: refetchAttempts,
	} = useQuery({
		queryKey: ["assessment-results", "attempts", assessmentId, page],

		queryFn: () => {
			if (!assessmentId) {
				throw new Error("Assessment ID is unavailable.");
			}

			return getAssessmentAttempts({
				assessmentId,
				page,
				size: PAGE_SIZE,
				sort: "startedAt,desc",
			});
		},

		enabled: Boolean(assessmentId),

		placeholderData: (previousData) => previousData,

		retry: 1,

		staleTime: 15 * 1000,
	});

	/* ====================================================================== */
	/*                         GET ASSESSMENT ANALYTICS                       */
	/* ====================================================================== */

	const {
		data: analytics,

		isLoading: analyticsIsLoading,

		isFetching: analyticsIsFetching,

		isError: analyticsIsError,

		error: analyticsError,

		refetch: refetchAnalytics,
	} = useQuery({
		queryKey: ["assessment-results", "analytics", assessmentId],

		queryFn: () => {
			if (!assessmentId) {
				throw new Error("Assessment ID is unavailable.");
			}

			return getAssessmentAnalytics(assessmentId);
		},

		enabled: Boolean(assessmentId),

		retry: 1,

		staleTime: 30 * 1000,
	});

	/* ====================================================================== */
	/*                              ATTEMPTS                                  */
	/* ====================================================================== */

	const attempts = useMemo(() => {
		return attemptsPage?.content ?? [];
	}, [attemptsPage?.content]);

	/* ====================================================================== */
	/*                         CLIENT RESULT FILTER                           */
	/* ====================================================================== */

	const filteredAttempts = useMemo(() => {
		if (resultFilter === "ALL") {
			return attempts;
		}

		return attempts.filter((attempt) => attempt.result === resultFilter);
	}, [attempts, resultFilter]);

	/* ====================================================================== */
	/*                         IN PROGRESS COUNT                              */
	/* ====================================================================== */

	const inProgressCount = useMemo(() => {
		return attempts.filter((attempt) => attempt.result === "IN_PROGRESS" || attempt.result === "PENDING").length;
	}, [attempts]);

	/* ====================================================================== */
	/*                              ERRORS                                    */
	/* ====================================================================== */

	useEffect(() => {
		if (!sessionId) {
			toast.error("Invalid session ID.", {
				toastId: "assessment-results-invalid-session",
			});
		}
	}, [sessionId]);

	useEffect(() => {
		if (!assessmentIsError) {
			return;
		}

		toast.error(getErrorMessage(assessmentError, "Unable to load assessment."), {
			toastId: `assessment-results-assessment-error-${sessionId}`,
		});
	}, [assessmentIsError, assessmentError, sessionId]);

	useEffect(() => {
		if (!attemptsIsError) {
			return;
		}

		toast.error(getErrorMessage(attemptsError, "Unable to load assessment attempts."), {
			toastId: `assessment-results-attempts-error-${assessmentId}`,
		});
	}, [attemptsIsError, attemptsError, assessmentId]);

	useEffect(() => {
		if (!analyticsIsError) {
			return;
		}

		toast.error(getErrorMessage(analyticsError, "Unable to load assessment analytics."), {
			toastId: `assessment-results-analytics-error-${assessmentId}`,
		});
	}, [analyticsIsError, analyticsError, assessmentId]);

	/* ====================================================================== */
	/*                      RESET WHEN ASSESSMENT CHANGES                     */
	/* ====================================================================== */

	useEffect(() => {
		setPage(0);

		setResultFilter("ALL");

		setSelectedAttempt(null);
	}, [assessmentId]);

	/* ====================================================================== */
	/*                          MODAL CLEANUP                                 */
	/* ====================================================================== */

	useEffect(() => {
		const modalElement = document.getElementById("attemptDetailsModal");

		if (!modalElement) {
			return;
		}

		const handleModalHidden = () => {
			setSelectedAttempt(null);
		};

		modalElement.addEventListener("hidden.bs.modal", handleModalHidden);

		return () => {
			modalElement.removeEventListener("hidden.bs.modal", handleModalHidden);
		};
	}, []);

	/* ====================================================================== */
	/*                            PAGINATION                                  */
	/* ====================================================================== */

	const totalPages = attemptsPage?.totalPages ?? 0;

	const currentPage = attemptsPage?.currentPage ?? page;

	const totalElements = attemptsPage?.totalElements ?? 0;

	const handlePreviousPage = () => {
		setPage((previousPage) => Math.max(previousPage - 1, 0));
	};

	const handleNextPage = () => {
		setPage((previousPage) => Math.min(previousPage + 1, Math.max(totalPages - 1, 0)));
	};

	/* ====================================================================== */
	/*                              REFRESH                                   */
	/* ====================================================================== */

	const handleRefresh = async () => {
		try {
			const refreshTasks: Array<Promise<unknown>> = [refetchAssessment()];

			if (assessmentId) {
				refreshTasks.push(refetchAttempts());

				refreshTasks.push(refetchAnalytics());
			}

			await Promise.all(refreshTasks);
		} catch {
			// Query-level errors are handled
			// by the existing error effects.
		}
	};

	/* ====================================================================== */
	/*                         REASSESS NAVIGATION                            */
	/* ====================================================================== */

	const handleReassessment = () => {
		if (!sessionId) {
			return;
		}

		navigate(all_routes.assessmentReassess.replace(":sessionId", String(sessionId)), {
			state: {
				sessionId,

				sessionTitle: locationState?.sessionTitle,

				sessionCode: locationState?.sessionCode,
			},
		});
	};

	/* ====================================================================== */
	/*                              LOADING                                   */
	/* ====================================================================== */

	const isInitialLoading = assessmentIsLoading || (Boolean(assessmentId) && attemptsIsLoading);

	const isRefreshing = assessmentIsFetching || attemptsIsFetching || analyticsIsFetching;

	if (isInitialLoading) {
		return (
			<div className="page-wrapper">
				<div className="content">
					<div
						className="d-flex align-items-center justify-content-center"
						style={{
							minHeight: "60vh",
						}}
					>
						<div className="text-center">
							<div className="spinner-border text-primary mb-3" role="status" />

							<p className="text-muted mb-0">Loading assessment results...</p>
						</div>
					</div>
				</div>
			</div>
		);
	}

	/* ====================================================================== */
	/*                          INVALID SESSION                               */
	/* ====================================================================== */

	if (!sessionId) {
		return (
			<div className="page-wrapper">
				<div className="content">
					<div className="card border-0 shadow-sm">
						<div className="card-body text-center py-5">
							<i className="ti ti-alert-triangle fs-1 text-danger" />

							<h4 className="mt-3">Invalid Session</h4>

							<p className="text-muted">The session identifier is invalid.</p>

							<Link to={all_routes.assessmentSessions} className="btn btn-primary">
								Back to Sessions
							</Link>
						</div>
					</div>
				</div>
			</div>
		);
	}

	/* ====================================================================== */
	/*                         ASSESSMENT ERROR                               */
	/* ====================================================================== */

	if (assessmentIsError || !assessment) {
		return (
			<div className="page-wrapper">
				<div className="content">
					<div className="card border-0 shadow-sm">
						<div className="card-body text-center py-5">
							<i className="ti ti-file-off fs-1 text-warning" />

							<h4 className="mt-3">Assessment Not Available</h4>

							<p className="text-muted">
								{getErrorMessage(assessmentError, "No assessment was found for this session.")}
							</p>

							<div className="d-flex justify-content-center gap-2">
								<button type="button" className="btn btn-outline-primary" onClick={() => refetchAssessment()}>
									Retry
								</button>

								<Link to={all_routes.assessmentSessions} className="btn btn-primary">
									Back to Sessions
								</Link>
							</div>
						</div>
					</div>
				</div>
			</div>
		);
	}

	/* ====================================================================== */
	/*                                  UI                                    */
	/* ====================================================================== */

	return (
		<div className="page-wrapper">
			<div className="content">
				{/* ========================================================== */}
				{/*                            HEADER                          */}
				{/* ========================================================== */}

				<div className="d-flex align-items-center justify-content-between flex-wrap gap-3 mb-4">
					<div>
						<h4 className="mb-1">Assessment Results</h4>

						<p className="text-muted mb-0">
							{locationState?.sessionTitle || assessment.session?.sessionName || assessment.title}

							{locationState?.sessionCode || assessment.session?.sessionCode
								? ` • ${locationState?.sessionCode || assessment.session?.sessionCode}`
								: ""}
						</p>
					</div>

					<div className="d-flex align-items-center gap-2 flex-wrap">
						{analytics && analytics.failed > 0 && assessment.assessmentStatus === "ACTIVE" && (
							<button type="button" className="btn btn-warning" onClick={handleReassessment}>
								<i className="ti ti-refresh-alert me-1" />
								Re-Assess Failed
							</button>
						)}

						<button type="button" className="btn btn-outline-primary" onClick={handleRefresh} disabled={isRefreshing}>
							<i className={`ti ti-refresh me-1 ${isRefreshing ? "spin" : ""}`} />
							Refresh
						</button>

						<button type="button" className="btn btn-light" onClick={() => navigate(-1)}>
							<i className="ti ti-arrow-left me-1" />
							Back
						</button>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                      ASSESSMENT INFO                       */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm mb-4">
					<div className="card-body">
						<div className="row align-items-center g-3">
							<div className="col-lg-8">
								<div className="d-flex align-items-center gap-3">
									<div className="avatar avatar-lg bg-primary-transparent rounded-circle">
										<i className="ti ti-clipboard-check fs-24 text-primary" />
									</div>

									<div>
										<h5 className="mb-1">{assessment.title}</h5>

										<div className="d-flex align-items-center gap-3 flex-wrap">
											<small className="text-muted">Assessment ID: {assessment.id}</small>

											{assessment.passPercentage !== null && assessment.passPercentage !== undefined && (
												<small className="text-muted">Pass: {assessment.passPercentage}%</small>
											)}

											{assessment.durationMinutes !== null && assessment.durationMinutes !== undefined && (
												<small className="text-muted">Duration: {assessment.durationMinutes} min</small>
											)}
										</div>
									</div>
								</div>
							</div>

							<div className="col-lg-4 text-lg-end">
								<span className="badge badge-soft-primary">{assessment.assessmentStatus}</span>
							</div>
						</div>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                       SUMMARY CARDS                        */}
				{/* ========================================================== */}

				<div className="row g-3 mb-4">
					<SummaryCard
						title="Total Attempts"
						value={analytics?.totalAttempts ?? totalElements}
						icon="ti-files"
						color="primary"
					/>

					<SummaryCard title="Passed" value={analytics?.passed ?? 0} icon="ti-circle-check" color="success" />

					<SummaryCard title="Failed" value={analytics?.failed ?? 0} icon="ti-circle-x" color="danger" />

					<SummaryCard title="In Progress" value={inProgressCount} icon="ti-clock" color="warning" />
				</div>

				{/* ========================================================== */}
				{/*                      ANALYTICS CARD                        */}
				{/* ========================================================== */}

				{analyticsIsLoading ? (
					<div className="card border-0 shadow-sm mb-4">
						<div className="card-body text-center py-4">
							<div className="spinner-border spinner-border-sm text-primary me-2" role="status" />

							<span className="text-muted">Loading analytics...</span>
						</div>
					</div>
				) : analytics ? (
					<div className="card border-0 shadow-sm mb-4">
						<div className="card-header bg-white">
							<h5 className="mb-0">Performance Analytics</h5>
						</div>

						<div className="card-body">
							<div className="row g-3">
								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Pass Rate</p>

									<h5 className="text-success mb-0">{formatPercentage(analytics.passRatePercent)}</h5>
								</div>

								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Fail Rate</p>

									<h5 className="text-danger mb-0">{formatPercentage(analytics.failRatePercent)}</h5>
								</div>

								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Average</p>

									<h5 className="mb-0">{formatScore(analytics.averageScore)}</h5>
								</div>

								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Highest</p>

									<h5 className="text-success mb-0">{formatScore(analytics.highestScore)}</h5>
								</div>

								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Lowest</p>

									<h5 className="text-danger mb-0">{formatScore(analytics.lowestScore)}</h5>
								</div>

								<div className="col-lg-2 col-md-4 col-6">
									<p className="text-muted mb-1">Attempts</p>

									<h5 className="mb-0">{analytics.totalAttempts}</h5>
								</div>
							</div>
						</div>
					</div>
				) : null}

				{/* ========================================================== */}
				{/*                         TABLE CARD                         */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm">
					<div className="card-header bg-white">
						<div className="d-flex align-items-center justify-content-between flex-wrap gap-3">
							<div>
								<h5 className="mb-1">Student Attempts</h5>

								<p className="text-muted mb-0">{totalElements} total attempt record(s)</p>
							</div>

							<div
								style={{
									minWidth: 180,
								}}
							>
								<select
									className="form-select"
									value={resultFilter}
									onChange={(event) => setResultFilter(event.target.value as ResultFilter)}
								>
									{RESULT_FILTER_OPTIONS.map((option) => (
										<option key={option.value} value={option.value}>
											{option.label}
										</option>
									))}
								</select>
							</div>
						</div>
					</div>

					<div className="card-body p-0">
						{attemptsIsError ? (
							<div className="text-center py-5 px-3">
								<i className="ti ti-alert-circle fs-1 text-danger" />

								<h5 className="mt-3">Unable to Load Attempts</h5>

								<p className="text-muted">
									{getErrorMessage(attemptsError, "Assessment attempts could not be loaded.")}
								</p>

								<button type="button" className="btn btn-primary" onClick={() => refetchAttempts()}>
									Try Again
								</button>
							</div>
						) : filteredAttempts.length === 0 ? (
							<div className="text-center py-5 px-3">
								<i className="ti ti-file-search fs-1 text-muted" />

								<h5 className="mt-3">No Attempts Found</h5>

								<p className="text-muted mb-0">No assessment attempts match the selected filter.</p>
							</div>
						) : (
							<div className="table-responsive">
								<table className="table table-hover align-middle mb-0">
									<thead className="table-light">
										<tr>
											<th>Student</th>

											<th>Attempt</th>

											<th>Result</th>

											<th>Score</th>

											<th>Marks</th>

											<th>Submitted At</th>
											<th>Certificate Number</th>

											<th className="text-end">Action</th>
										</tr>
									</thead>

									<tbody>
										{filteredAttempts.map((attempt) => (
											<tr key={attempt.id}>
												<td>
													<div>
														<h6 className="mb-1">{attempt?.student?.fullName ?? "-"}</h6>

														<small className="text-muted">
															{attempt?.student?.email || `Student ID: ${attempt?.student?.id}`}
														</small>
													</div>
												</td>

												<td>
													<span className="fw-medium">#{attempt.attemptNumber}</span>
												</td>

												<td>
													<span className={`badge ${getResultBadgeClass(attempt.result)}`}>
														{getResultLabel(attempt.result)}
													</span>
												</td>

												<td>
													<span className="fw-semibold">{formatPercentage(attempt.percentage)}</span>
												</td>

												<td>{formatMarks(attempt.obtainedMarks, attempt.totalMarks)}</td>

												<td>{formatDateTime(attempt.submittedAt)}</td>
												<td>{ `${attempt.result==="FAIL"||attempt.result==="IN_PROGRESS"?"":"CERT-2026-00001"}`}</td>

												<td className="text-end">
													<div className="dropdown">
														<button className="btn btn-light btn-lg" data-bs-toggle="dropdown">
															<i className="ti ti-dots-vertical"></i>
														</button>
														<ul className="dropdown-menu dropdown-menu-end">
															<li>
																<button
																	type="button"
																	className="dropdown-item "
																	data-bs-toggle="modal"
																	data-bs-target="#attemptDetailsModal"
																	onClick={() => setSelectedAttempt(attempt)}
																>
																	<i className="ti ti-eye text-info me-2" />
																	View Results
																</button>
															</li>

															<li>
																<button
																	type="button"
																	className="dropdown-item"
																	onClick={() => window.open("/sample/sample_response_report_attempt-5.pdf", "_blank")}
																>
																	<i className="ti ti-eye text-warning me-2" />
																	Response PDF
																</button>
															</li>
															<li>
																<button
																	type="button"
																	className="dropdown-item"
																	onClick={() =>
																		window.open("/sample/sample_certificate_CERT-2026-00001.pdf", "_blank")
																	}
																>
																	<i className="ti ti-eye text-warning me-2" />
																	View Certificate
																</button>
															</li>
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

					{/* ====================================================== */}
					{/*                       PAGINATION                       */}
					{/* ====================================================== */}

					{totalPages > 1 && (
						<div className="card-footer bg-white">
							<div className="d-flex align-items-center justify-content-between flex-wrap gap-2">
								<p className="text-muted mb-0">
									Page {currentPage + 1} of {totalPages}
								</p>

								<div className="d-flex gap-2">
									<button
										type="button"
										className="btn btn-sm btn-outline-primary"
										onClick={handlePreviousPage}
										disabled={currentPage <= 0 || attemptsIsFetching}
									>
										Previous
									</button>

									<button
										type="button"
										className="btn btn-sm btn-outline-primary"
										onClick={handleNextPage}
										disabled={currentPage >= totalPages - 1 || attemptsIsFetching}
									>
										Next
									</button>
								</div>
							</div>
						</div>
					)}
				</div>

				{/* ========================================================== */}
				{/*                    ATTEMPT DETAILS MODAL                    */}
				{/* ========================================================== */}

				<div className="modal fade" id="attemptDetailsModal" tabIndex={-1} aria-hidden="true">
					<div className="modal-dialog modal-dialog-centered modal-lg">
						<div className="modal-content">
							<div className="modal-header">
								<h5 className="modal-title">Attempt Details</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal" aria-label="Close" />
							</div>

							<div className="modal-body">
								{selectedAttempt && (
									<div className="row g-3">
										<div className="col-md-6">
											<label className="form-label text-muted">Student</label>

											<p className="fw-semibold mb-0">{selectedAttempt?.student?.fullName ?? "-"}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Email</label>

											<p className="fw-semibold mb-0">{selectedAttempt?.student?.email || "—"}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Attempt Number</label>

											<p className="fw-semibold mb-0">#{selectedAttempt.attemptNumber}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Result</label>

											<div>
												<span className={`badge ${getResultBadgeClass(selectedAttempt.result)}`}>
													{getResultLabel(selectedAttempt.result)}
												</span>
											</div>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Percentage</label>

											<p className="fw-semibold mb-0">{formatPercentage(selectedAttempt.percentage)}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Marks</label>

											<p className="fw-semibold mb-0">
												{formatMarks(selectedAttempt.obtainedMarks, selectedAttempt.totalMarks)}
											</p>
										</div>

										<div className="col-md-4">
											<label className="form-label text-muted">Correct</label>

											<p className="fw-semibold text-success mb-0">{selectedAttempt.correctAnswers ?? "—"}</p>
										</div>

										<div className="col-md-4">
											<label className="form-label text-muted">Wrong</label>

											<p className="fw-semibold text-danger mb-0">{selectedAttempt.wrongAnswers ?? "—"}</p>
										</div>

										<div className="col-md-4">
											<label className="form-label text-muted">Skipped</label>

											<p className="fw-semibold text-warning mb-0">{selectedAttempt.skippedQuestions ?? "—"}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Time Taken</label>

											<p className="fw-semibold mb-0">{formatTimeTaken(selectedAttempt.timeTakenSeconds)}</p>
										</div>

										<div className="col-md-6">
											<label className="form-label text-muted">Submitted At</label>

											<p className="fw-semibold mb-0">{formatDateTime(selectedAttempt.submittedAt)}</p>
										</div>
									</div>
								)}
							</div>

							<div className="modal-footer">
								<button type="button" className="btn btn-light" data-bs-dismiss="modal">
									Close
								</button>
							</div>
						</div>
					</div>
				</div>
			</div>
		</div>
	);
};

export default AssessmentResults;

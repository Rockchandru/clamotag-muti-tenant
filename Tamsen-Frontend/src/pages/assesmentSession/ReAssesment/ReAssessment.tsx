import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import axios from "axios";
import React, { useMemo, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";

/* =========================================================
   TYPES
========================================================= */

type AssessmentStatus = "DRAFT" | "ACTIVE" | "COMPLETED" | "CANCELLED";

interface SessionInfo {
	id: number;
	sessionName: string;
	sessionCode: string;
	createdBy?: string | null;
}

interface Assessment {
	id: number;
	title?: string | null;
	description?: string | null;
	status: AssessmentStatus;
	secureToken?: string | null;
	createdAt?: string | null;
	updatedAt?: string | null;
	session?: SessionInfo | null;
}

interface ApiResponse<T> {
	success: boolean;
	message: string;
	data: T;
}

interface ReassessmentResponse {
	attemptsCreated: number;
}

interface LocationState {
	sessionId?: number;
	sessionTitle?: string;
	sessionCode?: string;
	activatedBy?: string;
}

/* =========================================================
   API FUNCTIONS
========================================================= */

/**
 * Session ID -> Assessment
 *
 * GET /api/assessments/session/{sessionId}
 */
const getAssessmentBySession = async (sessionId: number): Promise<ApiResponse<Assessment>> => {
	const response = await api.get<ApiResponse<Assessment>>(`assessments/session/${sessionId}`);

	return response.data;
};

/**
 * Create Re-Assessment Attempts
 *
 * POST /api/assessments/{assessmentId}/reassess
 */
const createReassessmentAttempts = async ({
	assessmentId,
	activatedBy,
}: {
	assessmentId: number;
	activatedBy: string;
}): Promise<ApiResponse<ReassessmentResponse>> => {
	const response = await api.post<ApiResponse<ReassessmentResponse>>(`assessments/${assessmentId}/reassess`, null, {
		params: {
			activatedBy,
		},
	});

	return response.data;
};

/* =========================================================
   HELPERS
========================================================= */

const getApiErrorMessage = (error: unknown): string => {
	if (axios.isAxiosError(error)) {
		return error.response?.data?.message || error.message || "Something went wrong while processing the request.";
	}

	if (error instanceof Error) {
		return error.message;
	}

	return "Unexpected error occurred.";
};

const formatDate = (value?: string | null): string => {
	if (!value) return "—";

	const date = new Date(value);

	if (Number.isNaN(date.getTime())) {
		return "—";
	}

	return new Intl.DateTimeFormat("en-IN", {
		day: "2-digit",
		month: "short",
		year: "numeric",
		hour: "2-digit",
		minute: "2-digit",
	}).format(date);
};

/* =========================================================
   COMPONENT
========================================================= */

const ReAssessment: React.FC = () => {
	const navigate = useNavigate();
	const location = useLocation();
	const queryClient = useQueryClient();

	const { sessionId: sessionIdParam } = useParams<{
		sessionId: string;
	}>();

   
    
	const state = location.state as LocationState | null;

	const [showConfirmModal, setShowConfirmModal] = useState(false);
	const [lastAttemptsCreated, setLastAttemptsCreated] = useState<number | null>(null);

	/* =======================================================
     DERIVED VALUES
  ======================================================= */

	const sessionId = useMemo(() => {
		const parsedSessionId = Number(sessionIdParam);

		return Number.isInteger(parsedSessionId) && parsedSessionId > 0 ? parsedSessionId : null;
	}, [sessionIdParam]);

	const activatedBy = state?.activatedBy?.trim() || "admin@tamsen.in";

	/* =======================================================
     QUERY — GET ASSESSMENT BY SESSION
  ======================================================= */

	const {
		data: assessmentResponse,
		isLoading,
		isFetching,
		isError,
		error,
		refetch,
	} = useQuery({
		queryKey: ["assessment", "session", sessionId],

		queryFn: () => {
			if (!sessionId) {
				throw new Error("Invalid session ID.");
			}

			return getAssessmentBySession(sessionId);
		},

		enabled: Boolean(sessionId),

		staleTime: 30 * 1000,

		gcTime: 5 * 60 * 1000,

		retry: (failureCount, queryError) => {
			if (axios.isAxiosError(queryError)) {
				const status = queryError.response?.status;

				if (status === 400 || status === 404) {
					return false;
				}
			}

			return failureCount < 2;
		},

		refetchOnWindowFocus: false,
	});

	const assessment = assessmentResponse?.data;

	const isAssessmentActive = assessment?.status === "ACTIVE";

	/* =======================================================
     MUTATION — CREATE RE-ASSESSMENT
  ======================================================= */

	const reassessmentMutation = useMutation({
		mutationFn: createReassessmentAttempts,

		onSuccess: async (response) => {
			const attemptsCreated = response.data?.attemptsCreated ?? 0;

			setLastAttemptsCreated(attemptsCreated);
			setShowConfirmModal(false);

			toast.success(response.message || `${attemptsCreated} re-assessment attempt(s) created successfully.`);

			await Promise.all([
				queryClient.invalidateQueries({
					queryKey: ["assessment", "session", sessionId],
				}),

				assessment?.id
					? queryClient.invalidateQueries({
							queryKey: ["assessment", assessment.id, "attempts"],
						})
					: Promise.resolve(),
			]);
		},

		onError: (mutationError) => {
			const message = getApiErrorMessage(mutationError);

			toast.error(message);
		},
	});

	/* =======================================================
     HANDLERS
  ======================================================= */

	const handleOpenConfirmation = () => {
		if (!assessment) {
			toast.error("Assessment information is not available.");
			return;
		}

		if (assessment.status !== "ACTIVE") {
			toast.warning("Only ACTIVE assessments can have re-assessment attempts created.");
			return;
		}

		setShowConfirmModal(true);
	};

	const handleCloseConfirmation = () => {
		if (reassessmentMutation.isPending) {
			return;
		}

		setShowConfirmModal(false);
	};

	const handleCreateReassessment = () => {
		if (!assessment?.id) {
			toast.error("Assessment ID is missing.");
			return;
		}

		if (assessment.status !== "ACTIVE") {
			toast.warning("Only ACTIVE assessments can have re-assessment attempts created.");
			return;
		}

		reassessmentMutation.mutate({
			assessmentId: assessment.id,
			activatedBy,
		});
	};

	/* =======================================================
     INVALID SESSION
  ======================================================= */

	if (!sessionId) {
		return (
			<div className="content">
				<div className="container-fluid">
					<div className="card border-0 shadow-sm">
						<div className="card-body text-center py-5">
							<div
								className="d-inline-flex align-items-center justify-content-center rounded-circle bg-danger-subtle text-danger mb-3"
								style={{
									width: 64,
									height: 64,
								}}
							>
								<i className="ti ti-alert-triangle fs-2" />
							</div>

							<h4 className="mb-2">Invalid Session</h4>

							<p className="text-muted mb-4">The session ID provided in the URL is invalid.</p>

							<button type="button" className="btn btn-primary" onClick={() => navigate(-1)}>
								<i className="ti ti-arrow-left me-2" />
								Go Back
							</button>
						</div>
					</div>
				</div>
			</div>
		);
	}

	/* =======================================================
     UI
  ======================================================= */

	return (
		<>
			<div className="page-wrapper">
				<div className="content">
					{/* =================================================
              PAGE HEADER + BREADCRUMB
          ================================================= */}

					<div className="d-flex align-items-center justify-content-between flex-wrap gap-3 mb-4">
						<div>
							<h4 className="mb-1">Re-Assessment Management</h4>

							<nav aria-label="breadcrumb">
								<ol className="breadcrumb mb-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>

									<li className="breadcrumb-item">
										<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
									</li>

									<li className="breadcrumb-item active" aria-current="page">
										Re-Assessment
									</li>
								</ol>
							</nav>
						</div>

						<button type="button" className="btn btn-light" onClick={() => navigate(-1)}>
							<i className="ti ti-arrow-left me-2" />
							Back
						</button>
					</div>

					{/* =================================================
              LOADING STATE
          ================================================= */}

					{isLoading && (
						<div className="card border-0 shadow-sm">
							<div className="card-body p-4">
								<div className="placeholder-glow">
									<span className="placeholder col-4 mb-3" />

									<span className="placeholder col-12 mb-2" />
									<span className="placeholder col-10 mb-2" />
									<span className="placeholder col-8" />
								</div>
							</div>
						</div>
					)}

					{/* =================================================
              ERROR STATE
          ================================================= */}

					{!isLoading && isError && (
						<div className="card border-0 shadow-sm">
							<div className="card-body text-center py-5">
								<div
									className="d-inline-flex align-items-center justify-content-center rounded-circle bg-danger-subtle text-danger mb-3"
									style={{
										width: 64,
										height: 64,
									}}
								>
									<i className="ti ti-alert-circle fs-2" />
								</div>

								<h5 className="mb-2">Unable to Load Assessment</h5>

								<p className="text-muted mb-4">{getApiErrorMessage(error)}</p>

								<button type="button" className="btn btn-primary" onClick={() => refetch()}>
									<i className="ti ti-refresh me-2" />
									Try Again
								</button>
							</div>
						</div>
					)}

					{/* =================================================
              MAIN CONTENT
          ================================================= */}

					{!isLoading && !isError && assessment && (
						<div className="row g-4">
							{/* =============================================
                  LEFT — ASSESSMENT DETAILS
              ============================================= */}

							<div className="col-xl-8">
								<div className="card border-0 shadow-sm h-100">
									<div className="card-header bg-transparent border-bottom d-flex align-items-center justify-content-between flex-wrap gap-3">
										<div>
											<h5 className="mb-1">Assessment Information</h5>

											<p className="text-muted small mb-0">Review the assessment before creating new attempts.</p>
										</div>

										<span
											className={`badge ${
												isAssessmentActive ? "bg-success-subtle text-success" : "bg-warning-subtle text-warning"
											}`}
										>
											<span
												className={`d-inline-block rounded-circle me-2 ${
													isAssessmentActive ? "bg-success" : "bg-warning"
												}`}
												style={{
													width: 7,
													height: 7,
												}}
											/>

											{assessment.status}
										</span>
									</div>

									<div className="card-body p-4">
										<div className="row g-4">
											<div className="col-md-6">
												<div className="text-muted small mb-1">Session Name</div>

												<div className="fw-semibold">
													{state?.sessionTitle || assessment.session?.sessionName || "—"}
												</div>
											</div>

											<div className="col-md-6">
												<div className="text-muted small mb-1">Session Code</div>

												<div className="fw-semibold">
													{state?.sessionCode || assessment.session?.sessionCode || "—"}
												</div>
											</div>

											<div className="col-md-6">
												<div className="text-muted small mb-1">Session ID</div>

												<div className="fw-semibold">#{sessionId}</div>
											</div>

											<div className="col-md-6">
												<div className="text-muted small mb-1">Assessment ID</div>

												<div className="fw-semibold">#{assessment.id}</div>
											</div>

											<div className="col-md-6">
												<div className="text-muted small mb-1">Activated By</div>

												<div className="fw-semibold text-break">{activatedBy}</div>
											</div>

											<div className="col-md-6">
												<div className="text-muted small mb-1">Last Updated</div>

												<div className="fw-semibold">{formatDate(assessment.updatedAt)}</div>
											</div>
										</div>

										{/* =========================================
                        INFORMATION ALERT
                    ========================================= */}

										<div className="alert alert-info border-0 mt-4 mb-0">
											<div className="d-flex gap-3">
												<div>
													<i className="ti ti-info-circle fs-4" />
												</div>

												<div>
													<div className="fw-semibold mb-1">How re-assessment works</div>

													<div className="small">
														New IN_PROGRESS attempt records will be created only for students whose latest eligible
														result is FAILED. Fresh assessment links will be sent while keeping the existing secure
														token unchanged.
													</div>
												</div>
											</div>
										</div>
									</div>
								</div>
							</div>

							{/* =============================================
                  RIGHT — ACTION PANEL
              ============================================= */}

							<div className="col-xl-4">
								<div className="card border-0 shadow-sm h-100">
									<div className="card-body p-4">
										<div
											className="d-inline-flex align-items-center justify-content-center rounded-circle bg-primary-subtle text-primary mb-3"
											style={{
												width: 56,
												height: 56,
											}}
										>
											<i className="ti ti-refresh fs-3" />
										</div>

										<h5 className="mb-2">Create Re-Assessment</h5>

										<p className="text-muted">
											Generate new attempts for failed students and send fresh assessment links.
										</p>

										<hr />

										<div className="d-flex align-items-center justify-content-between mb-3">
											<span className="text-muted">Assessment Status</span>

											<span
												className={`badge ${
													isAssessmentActive ? "bg-success-subtle text-success" : "bg-danger-subtle text-danger"
												}`}
											>
												{assessment.status}
											</span>
										</div>

										{!isAssessmentActive && (
											<div className="alert alert-warning border-0 small">
												<i className="ti ti-alert-triangle me-2" />
												Only ACTIVE assessments can create re-assessment attempts.
											</div>
										)}

										{lastAttemptsCreated !== null && (
											<div className="alert alert-success border-0">
												<div className="d-flex align-items-center gap-3">
													<i className="ti ti-circle-check fs-3" />

													<div>
														<div className="fw-semibold">Re-Assessment Created</div>

														<div className="small">{lastAttemptsCreated} attempt(s) created and links sent.</div>
													</div>
												</div>
											</div>
										)}

										<button
											type="button"
											className="btn btn-primary w-100"
											disabled={!isAssessmentActive || reassessmentMutation.isPending || isFetching}
											onClick={handleOpenConfirmation}
										>
											{reassessmentMutation.isPending ? (
												<>
													<span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />
													Creating Attempts...
												</>
											) : (
												<>
													<i className="ti ti-refresh me-2" />
													Create Re-Assessment Attempts
												</>
											)}
										</button>
									</div>
								</div>
							</div>
						</div>
					)}
				</div>
			</div>

			{/* =====================================================
          CONFIRMATION MODAL
      ===================================================== */}

			{showConfirmModal && assessment && (
				<>
					<div className="modal fade show d-block" tabIndex={-1} role="dialog" aria-modal="true">
						<div className="modal-dialog modal-dialog-centered">
							<div className="modal-content border-0 shadow">
								<div className="modal-header border-0 pb-0">
									<h5 className="modal-title">Confirm Re-Assessment</h5>

									<button
										type="button"
										className="btn-close"
										disabled={reassessmentMutation.isPending}
										onClick={handleCloseConfirmation}
										aria-label="Close"
									/>
								</div>

								<div className="modal-body p-4">
									<div className="text-center mb-4">
										<div
											className="d-inline-flex align-items-center justify-content-center rounded-circle bg-warning-subtle text-warning mb-3"
											style={{
												width: 64,
												height: 64,
											}}
										>
											<i className="ti ti-refresh-alert fs-2" />
										</div>

										<h5>Create new attempts?</h5>

										<p className="text-muted mb-0">
											This action will create new IN_PROGRESS attempts for failed students and send fresh assessment
											links.
										</p>
									</div>

									<div className="bg-light rounded p-3">
										<div className="d-flex justify-content-between mb-2">
											<span className="text-muted">Session</span>

											<span className="fw-semibold text-end">
												{state?.sessionTitle || assessment.session?.sessionName || "—"}
											</span>
										</div>

										<div className="d-flex justify-content-between mb-2">
											<span className="text-muted">Assessment ID</span>

											<span className="fw-semibold">#{assessment.id}</span>
										</div>

										<div className="d-flex justify-content-between">
											<span className="text-muted">Activated By</span>

											<span className="fw-semibold text-end text-break">{activatedBy}</span>
										</div>
									</div>
								</div>

								<div className="modal-footer border-0 pt-0">
									<button
										type="button"
										className="btn btn-light"
										disabled={reassessmentMutation.isPending}
										onClick={handleCloseConfirmation}
									>
										Cancel
									</button>

									<button
										type="button"
										className="btn btn-primary"
										disabled={reassessmentMutation.isPending}
										onClick={handleCreateReassessment}
									>
										{reassessmentMutation.isPending ? (
											<>
												<span className="spinner-border spinner-border-sm me-2" />
												Creating...
											</>
										) : (
											<>
												<i className="ti ti-check me-2" />
												Yes, Create Attempts
											</>
										)}
									</button>
								</div>
							</div>
						</div>
					</div>

					<div className="modal-backdrop fade show" onClick={handleCloseConfirmation} />
				</>
			)}
		</>
	);
};

export default ReAssessment;

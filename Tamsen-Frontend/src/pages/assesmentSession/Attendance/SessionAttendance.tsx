import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import axios from "axios";
import dayjs from "dayjs";
import { useEffect, useMemo, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";

import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";

import type {
	ApiMessageResponse,
	ApiResponse,
	AttendanceRecord,
	AttendanceStatus,
	AttendanceSummary,
	MarkAttendanceRequest,
	MarkAttendanceResponseData,
	StudentEligibility,
} from "./attendance.types";

/* ========================================================================== */
/*                                   TYPES                                    */
/* ========================================================================== */

interface AttendanceLocationState {
	sessionTitle?: string;
	sessionCode?: string;
}

interface AttendanceDraft {
	attendanceStatus: AttendanceStatus | null;
	remarks: string;
}

type AttendanceDraftMap = Record<number, AttendanceDraft>;

interface AttendanceApiErrorResponse {
	success?: boolean;
	message?: string;
	data?: unknown;
}

/* ========================================================================== */
/*                                 CONSTANTS                                  */
/* ========================================================================== */

const EMPTY_SUMMARY: AttendanceSummary = {
	present: 0,
	absent: 0,
	late: 0,
	unmarked: 0,
};

/**
 * TODO:
 * Replace with authenticated user email/name from your auth store.
 *
 * Example:
 * const markedBy = user?.email;
 */

const STATUS_OPTIONS: Array<{
	value: AttendanceStatus;
	label: string;
	icon: string;
	className: string;
	activeClassName: string;
}> = [
	{
		value: "PRESENT",
		label: "Present",
		icon: "ti ti-check",
		className: "btn-outline-success",
		activeClassName: "btn-success",
	},
	{
		value: "LATE",
		label: "Late",
		icon: "ti ti-clock",
		className: "btn-outline-warning",
		activeClassName: "btn-warning",
	},
	{
		value: "ABSENT",
		label: "Absent",
		icon: "ti ti-x",
		className: "btn-outline-danger",
		activeClassName: "btn-danger",
	},
];

/* ========================================================================== */
/*                                  API                                      */
/* ========================================================================== */

const attendanceApi = {
	getBySession: async (sessionId: number): Promise<AttendanceRecord[]> => {
		const response = await api.get<ApiResponse<AttendanceRecord[]>>(`/attendance/session/${sessionId}`);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to load attendance records.");
		}

		return Array.isArray(response.data.data) ? response.data.data : [];
	},

	getSummary: async (sessionId: number): Promise<AttendanceSummary> => {
		const response = await api.get<ApiResponse<AttendanceSummary>>(`/attendance/session/${sessionId}/summary`);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to load attendance summary.");
		}

		return response.data.data;
	},

	getStudentAttendance: async (sessionId: number, studentId: number): Promise<MarkAttendanceResponseData> => {
		const response = await api.get<ApiResponse<MarkAttendanceResponseData>>(
			`/attendance/session/${sessionId}/student/${studentId}`
		);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to load student attendance.");
		}

		return response.data.data;
	},

	markSingle: async (payload: MarkAttendanceRequest): Promise<MarkAttendanceResponseData> => {
		const response = await api.post<ApiResponse<MarkAttendanceResponseData>>("/attendance", payload);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to mark attendance.");
		}

		return response.data.data;
	},

	markBulk: async (payload: MarkAttendanceRequest[]): Promise<ApiMessageResponse> => {
		const response = await api.post<ApiMessageResponse>("/attendance/bulk", payload);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to save bulk attendance.");
		}

		return response.data;
	},

	checkEligibility: async (sessionId: number, studentId: number): Promise<boolean> => {
		const response = await api.get<ApiResponse<StudentEligibility>>(
			`/attendance/session/${sessionId}/student/${studentId}/eligible`
		);

		if (!response.data.success) {
			throw new Error(response.data.message || "Failed to check assessment eligibility.");
		}

		return response.data.data.eligible;
	},
};

/* ========================================================================== */
/*                               QUERY KEYS                                   */
/* ========================================================================== */

const attendanceKeys = {
	all: ["attendance"] as const,

	session: (sessionId: number) => [...attendanceKeys.all, "session", sessionId] as const,

	records: (sessionId: number) => [...attendanceKeys.session(sessionId), "records"] as const,

	summary: (sessionId: number) => [...attendanceKeys.session(sessionId), "summary"] as const,

	student: (sessionId: number, studentId: number) =>
		[...attendanceKeys.session(sessionId), "student", studentId] as const,

	eligibility: (sessionId: number, studentId: number) =>
		[...attendanceKeys.session(sessionId), "eligibility", studentId] as const,
};

/* ========================================================================== */
/*                                 HELPERS                                    */
/* ========================================================================== */

const getErrorMessage = (error: unknown, fallbackMessage = "Something went wrong."): string => {
	if (axios.isAxiosError<AttendanceApiErrorResponse>(error)) {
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

const createDraftMap = (records: AttendanceRecord[]): AttendanceDraftMap => {
	return records.reduce<AttendanceDraftMap>((accumulator, record) => {
		accumulator[record.studentId] = {
			attendanceStatus: record.attendanceStatus ?? null,
			remarks: record.remarks ?? "",
		};

		return accumulator;
	}, {});
};

const cloneDraftMap = (drafts: AttendanceDraftMap): AttendanceDraftMap => {
	return Object.fromEntries(
		Object.entries(drafts).map(([studentId, draft]) => [studentId, { ...draft }])
	) as AttendanceDraftMap;
};

const normalizeRemarks = (remarks: string): string => {
	return remarks.trim();
};

const formatUpdatedAt = (value: string | null | undefined): string => {
	if (!value) {
		return "—";
	}

	const parsedDate = dayjs(value);

	if (!parsedDate.isValid()) {
		return "—";
	}

	return parsedDate.format("DD MMM YYYY, hh:mm A");
};

const getStudentInitial = (fullName: string | null | undefined): string => {
	const normalizedName = fullName?.trim();

	if (!normalizedName) {
		return "?";
	}

	return normalizedName.charAt(0).toUpperCase();
};

/* ========================================================================== */
/*                           SESSION ATTENDANCE                               */
/* ========================================================================== */

const SessionAttendance = () => {
	/* ====================================================================== */
	/*                                ROUTER                                  */
	/* ====================================================================== */

	const { sessionId } = useParams<{ sessionId: string }>();

	const location = useLocation();

	const DEFAULT_MARKED_BY = location.state.createdBy;

	const navigate = useNavigate();

	const queryClient = useQueryClient();

	const routeState = location.state as AttendanceLocationState | null;

	/* ====================================================================== */
	/*                         DERIVED SESSION ID                             */
	/* ====================================================================== */

	const numericSessionId = useMemo(() => {
		if (!sessionId) {
			return null;
		}

		const parsedSessionId = Number(sessionId);

		if (!Number.isInteger(parsedSessionId) || parsedSessionId <= 0) {
			return null;
		}

		return parsedSessionId;
	}, [sessionId]);

	const isInvalidSession = numericSessionId === null;

	/* ====================================================================== */
	/*                                 STATE                                  */
	/* ====================================================================== */

	const [drafts, setDrafts] = useState<AttendanceDraftMap>({});

	const [initialDrafts, setInitialDrafts] = useState<AttendanceDraftMap>({});

	const [searchTerm, setSearchTerm] = useState("");

	/* ====================================================================== */
	/*                           RECORDS QUERY                                */
	/* ====================================================================== */

	const {
		data: records = [],
		isLoading: isRecordsLoading,
		isFetching: isRecordsFetching,
		isError: isRecordsError,
		error: recordsError,
		refetch: refetchRecords,
	} = useQuery<AttendanceRecord[]>({
		queryKey: attendanceKeys.records(numericSessionId ?? 0),

		queryFn: () => attendanceApi.getBySession(numericSessionId as number),

		enabled: numericSessionId !== null,

		staleTime: 30_000,

		retry: 1,

		refetchOnWindowFocus: false,
	});

	/* ====================================================================== */
	/*                           SUMMARY QUERY                                */
	/* ====================================================================== */

	const {
		data: summary = EMPTY_SUMMARY,
		isLoading: isSummaryLoading,
		isFetching: isSummaryFetching,
		isError: isSummaryError,
		error: summaryError,
		refetch: refetchSummary,
	} = useQuery<AttendanceSummary>({
		queryKey: attendanceKeys.summary(numericSessionId ?? 0),

		queryFn: () => attendanceApi.getSummary(numericSessionId as number),

		enabled: numericSessionId !== null,

		staleTime: 30_000,

		retry: 1,

		refetchOnWindowFocus: false,
	});

	/* ====================================================================== */
	/*                         QUERY DERIVED STATE                            */
	/* ====================================================================== */

	const isLoading = isRecordsLoading || isSummaryLoading;

	const isRefreshing = !isLoading && (isRecordsFetching || isSummaryFetching);

	const hasQueryError = isRecordsError || isSummaryError;

	/* ====================================================================== */
	/*                        QUERY ERROR TOASTS                              */
	/* ====================================================================== */

	useEffect(() => {
		if (!isRecordsError) {
			return;
		}

		toast.error(getErrorMessage(recordsError, "Failed to load attendance records."), {
			toastId: `attendance-records-error-${numericSessionId}`,
		});
	}, [isRecordsError, recordsError, numericSessionId]);

	useEffect(() => {
		if (!isSummaryError) {
			return;
		}

		toast.error(getErrorMessage(summaryError, "Failed to load attendance summary."), {
			toastId: `attendance-summary-error-${numericSessionId}`,
		});
	}, [isSummaryError, summaryError, numericSessionId]);

	/* ====================================================================== */
	/*                     SYNC SERVER DATA TO DRAFTS                         */
	/* ====================================================================== */

	useEffect(() => {
		const nextDrafts = createDraftMap(records);

		setDrafts(nextDrafts);

		setInitialDrafts(cloneDraftMap(nextDrafts));
	}, [records]);

	/* ====================================================================== */
	/*                         CHANGED STUDENT IDS                            */
	/* ====================================================================== */

	const changedStudentIds = useMemo(() => {
		return Object.keys(drafts)
			.map(Number)
			.filter((studentId) => {
				const currentDraft = drafts[studentId];

				const initialDraft = initialDrafts[studentId];

				if (!currentDraft || !initialDraft) {
					return false;
				}

				return (
					currentDraft.attendanceStatus !== initialDraft.attendanceStatus ||
					normalizeRemarks(currentDraft.remarks) !== normalizeRemarks(initialDraft.remarks)
				);
			});
	}, [drafts, initialDrafts]);

	const changedStudentIdSet = useMemo(() => new Set(changedStudentIds), [changedStudentIds]);

	const hasUnsavedChanges = changedStudentIds.length > 0;

	/* ====================================================================== */
	/*                     UNSAVED BROWSER WARNING                            */
	/* ====================================================================== */

	useEffect(() => {
		if (!hasUnsavedChanges) {
			return;
		}

		const handleBeforeUnload = (event: BeforeUnloadEvent) => {
			event.preventDefault();

			event.returnValue = "";
		};

		window.addEventListener("beforeunload", handleBeforeUnload);

		return () => {
			window.removeEventListener("beforeunload", handleBeforeUnload);
		};
	}, [hasUnsavedChanges]);

	/* ====================================================================== */
	/*                        LOCAL SUMMARY PREVIEW                           */
	/* ====================================================================== */

	const localSummary = useMemo<AttendanceSummary>(() => {
		const result: AttendanceSummary = {
			present: 0,
			absent: 0,
			late: 0,
			unmarked: 0,
		};

		records.forEach((record) => {
			const status = drafts[record.studentId]?.attendanceStatus ?? null;

			switch (status) {
				case "PRESENT":
					result.present += 1;
					break;

				case "ABSENT":
					result.absent += 1;
					break;

				case "LATE":
					result.late += 1;
					break;

				default:
					result.unmarked += 1;
			}
		});

		return result;
	}, [drafts, records]);

	/* ====================================================================== */
	/*                          FILTER RECORDS                                */
	/* ====================================================================== */

	const filteredRecords = useMemo(() => {
		const normalizedSearch = searchTerm.trim().toLowerCase();

		if (!normalizedSearch) {
			return records;
		}

		return records.filter((record) => {
			const searchableValues = [record.fullName, record.email, record.employeeId, record.mobileNumber];

			return searchableValues.some((value) => value?.toLowerCase().includes(normalizedSearch));
		});
	}, [records, searchTerm]);

	/* ====================================================================== */
	/*                              HANDLERS                                  */
	/* ====================================================================== */

	const handleStatusChange = (studentId: number, status: AttendanceStatus) => {
		setDrafts((previous) => ({
			...previous,

			[studentId]: {
				attendanceStatus: status,
				remarks: previous[studentId]?.remarks ?? "",
			},
		}));
	};

	const handleRemarksChange = (studentId: number, remarks: string) => {
		setDrafts((previous) => ({
			...previous,

			[studentId]: {
				attendanceStatus: previous[studentId]?.attendanceStatus ?? null,

				remarks,
			},
		}));
	};

	const handleMarkAll = (status: AttendanceStatus) => {
		setDrafts((previous) => {
			const nextDrafts = cloneDraftMap(previous);

			records.forEach((record) => {
				nextDrafts[record.studentId] = {
					attendanceStatus: status,

					remarks: nextDrafts[record.studentId]?.remarks ?? "",
				};
			});

			return nextDrafts;
		});
	};

	const handleResetChanges = () => {
		setDrafts(cloneDraftMap(initialDrafts));
	};

	const handleBack = () => {
		if (hasUnsavedChanges && !window.confirm("You have unsaved attendance changes. Leave anyway?")) {
			return;
		}

		navigate(-1);
	};

	const handleRefresh = async () => {
		if (hasUnsavedChanges && !window.confirm("Refreshing will discard your unsaved attendance changes. Continue?")) {
			return;
		}

		try {
			const [recordsResult, summaryResult] = await Promise.all([refetchRecords(), refetchSummary()]);

			if (recordsResult.error) {
				throw recordsResult.error;
			}

			if (summaryResult.error) {
				throw summaryResult.error;
			}

			toast.success("Attendance records refreshed successfully.", {
				toastId: `attendance-refresh-success-${numericSessionId}`,
			});
		} catch (error) {
			toast.error(getErrorMessage(error, "Failed to refresh attendance records."));
		}
	};

	/* ====================================================================== */
	/*                     BULK ATTENDANCE MUTATION                           */
	/* ====================================================================== */

	const saveAttendanceMutation = useMutation({
		mutationFn: attendanceApi.markBulk,

		onSuccess: async (response) => {
			toast.success(response.message || "Attendance saved successfully.");

			if (!numericSessionId) {
				return;
			}

			await Promise.all([
				queryClient.invalidateQueries({
					queryKey: attendanceKeys.records(numericSessionId),
				}),

				queryClient.invalidateQueries({
					queryKey: attendanceKeys.summary(numericSessionId),
				}),
			]);
		},

		onError: (error: unknown) => {
			toast.error(getErrorMessage(error, "Failed to save attendance."));
		},
	});

	const isSaving = saveAttendanceMutation.isPending;

	/* ====================================================================== */
	/*                          SAVE ATTENDANCE                               */
	/* ====================================================================== */

	const handleSaveAttendance = async () => {
		if (!numericSessionId) {
			toast.error("Invalid session ID.");
			return;
		}

		if (changedStudentIds.length === 0) {
			toast.info("No attendance changes to save.");
			return;
		}

		const invalidStudentId = changedStudentIds.find((studentId) => !drafts[studentId]?.attendanceStatus);

		if (invalidStudentId !== undefined) {
			const student = records.find((record) => record.studentId === invalidStudentId);

			toast.error(
				student?.fullName
					? `Please select attendance status for ${student.fullName}.`
					: "Please select an attendance status before saving."
			);

			return;
		}

		const payload: MarkAttendanceRequest[] = changedStudentIds.map((studentId) => {
			const draft = drafts[studentId];

			const remarks = normalizeRemarks(draft.remarks);

			return {
				studentId,

				sessionId: numericSessionId,

				attendanceStatus: draft.attendanceStatus as AttendanceStatus,

				...(remarks ? { remarks } : {}),

				markedBy: DEFAULT_MARKED_BY,
			};
		});

		try {
			await saveAttendanceMutation.mutateAsync(payload);
		} catch {
			// Error handled by mutation onError.
		}
	};

	/* ====================================================================== */
	/*                         INVALID SESSION                                */
	/* ====================================================================== */

	if (isInvalidSession) {
		return (
			<div className="page-wrapper">
				<div className="content">
					<div className="alert alert-danger">
						<h5 className="alert-heading">Invalid Session</h5>

						<p className="mb-3">The provided session ID is invalid.</p>

						<button type="button" className="btn btn-danger" onClick={() => navigate(-1)}>
							<i className="ti ti-arrow-left me-2" />
							Go Back
						</button>
					</div>
				</div>
			</div>
		);
	}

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
						<h4 className="mb-1">Session Attendance</h4>

						<ol className="breadcrumb m-0 py-0">
							<li className="breadcrumb-item">
								<Link to={all_routes.dashboard}>Home</Link>
							</li>

							<li className="breadcrumb-item">
								<button type="button" className="btn  p-0 mb-2 text-decoration-none" onClick={handleBack}>
									Assessment Sessions
								</button>
							</li>

							<li className="breadcrumb-item active">Attendance</li>
						</ol>
					</div>

					<div className="d-flex align-items-center gap-2 mt-md-0 mt-3">
						<button
							type="button"
							className="btn btn-outline-primary"
							disabled={isRefreshing || isSaving}
							onClick={() => void handleRefresh()}
						>
							{isRefreshing ? (
								<>
									<span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />
									Refreshing...
								</>
							) : (
								<>
									<i className="ti ti-refresh me-2" />
									Refresh
								</>
							)}
						</button>
						<button type="button" className="btn btn-light border" onClick={handleBack} disabled={isSaving}>
							<i className="ti ti-arrow-left me-2" />
							Back
						</button>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                     SESSION SUMMARY                        */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm mb-4">
					<div className="card-body p-4">
						<div className="d-flex flex-column flex-lg-row align-items-lg-center justify-content-between gap-3">
							<div className="d-flex align-items-center gap-3">
								<div className="avatar avatar-xl bg-primary rounded-circle flex-shrink-0">
									<i className="ti ti-calendar-user fs-2" />
								</div>

								<div>
									<div className="d-flex flex-wrap align-items-center gap-2 mb-1">
										<h4 className="mb-0 fw-semibold">{routeState?.sessionTitle ?? "Assessment Session"}</h4>

										{routeState?.sessionCode && (
											<span className="badge bg-light text-dark border px-3 py-2">{routeState.sessionCode}</span>
										)}
									</div>

									<p className="text-muted mb-0">Mark attendance before activating the assessment.</p>
								</div>
							</div>

							<span className="badge badge-lg badge-outline-primary px-3 py-2">
								<i className="ti ti-hash me-1" />
								Session ID: {numericSessionId}
							</span>
						</div>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                      SUMMARY CARDS                         */}
				{/* ========================================================== */}

				<div className="row g-3 mb-4">
					<div className="col-6 col-xl-3">
						<SummaryCard
							title="Present"
							value={localSummary.present}
							icon="ti ti-user-check"
							className="text-success bg-success-subtle"
						/>
					</div>

					<div className="col-6 col-xl-3">
						<SummaryCard
							title="Absent"
							value={localSummary.absent}
							icon="ti ti-user-x"
							className="text-danger bg-danger-subtle"
						/>
					</div>

					<div className="col-6 col-xl-3">
						<SummaryCard
							title="Late"
							value={localSummary.late}
							icon="ti ti-clock"
							className="text-warning bg-warning-subtle"
						/>
					</div>

					<div className="col-6 col-xl-3">
						<SummaryCard
							title="Unmarked"
							value={localSummary.unmarked}
							icon="ti ti-user-question"
							className="text-secondary bg-secondary-subtle"
						/>
					</div>
				</div>

				{/* ========================================================== */}
				{/*                    ACTIVATION WARNING                      */}
				{/* ========================================================== */}

				{localSummary.unmarked > 0 && (
					<div className="alert alert-warning d-flex align-items-start gap-3" role="alert">
						<i className="ti ti-alert-triangle fs-4 flex-shrink-0" />

						<div>
							<h6 className="mb-1">Attendance incomplete</h6>

							<p className="mb-0">
								{localSummary.unmarked} student(s) still need attendance marking before assessment activation.
							</p>
						</div>
					</div>
				)}

				{/* ========================================================== */}
				{/*                       QUERY ERROR                          */}
				{/* ========================================================== */}

				{hasQueryError && !isLoading && (
					<div className="alert alert-danger d-flex align-items-start justify-content-between gap-3" role="alert">
						<div className="d-flex align-items-start gap-3">
							<i className="ti ti-cloud-x fs-4 flex-shrink-0" />

							<div>
								<h6 className="mb-1">Attendance data could not be loaded completely</h6>

								<p className="mb-0">Refresh the page data and try again.</p>
							</div>
						</div>

						<button
							type="button"
							className="btn btn-sm btn-danger"
							disabled={isRefreshing}
							onClick={() => void handleRefresh()}
						>
							Retry
						</button>
					</div>
				)}

				{/* ========================================================== */}
				{/*                     ATTENDANCE CARD                        */}
				{/* ========================================================== */}

				<div className="card border-0 shadow-sm">
					<div className="card-header bg-white py-3">
						<div className="d-flex flex-column flex-xl-row align-items-xl-center justify-content-between gap-3">
							<div>
								<h5 className="mb-1">Attendance Records</h5>

								<p className="text-muted small mb-0">Manage attendance for registered students.</p>
							</div>

							<div className="d-flex flex-wrap align-items-center gap-2">
								<div
									className="input-group"
									style={{
										maxWidth: 280,
									}}
								>
									<span className="input-group-text bg-white">
										<i className="ti ti-search" />
									</span>

									<input
										type="search"
										className="form-control"
										placeholder="Search student..."
										value={searchTerm}
										onChange={(event) => setSearchTerm(event.target.value)}
									/>
								</div>

								<div className="dropdown">
									<button
										type="button"
										className="btn btn-light border dropdown-toggle"
										data-bs-toggle="dropdown"
										disabled={records.length === 0 || isSaving}
									>
										<i className="ti ti-users me-2" />
										Mark All
									</button>

									<ul className="dropdown-menu dropdown-menu-end">
										<li>
											<button type="button" className="dropdown-item" onClick={() => handleMarkAll("PRESENT")}>
												<i className="ti ti-check text-success me-2" />
												Mark All Present
											</button>
										</li>

										<li>
											<button type="button" className="dropdown-item" onClick={() => handleMarkAll("LATE")}>
												<i className="ti ti-clock text-warning me-2" />
												Mark All Late
											</button>
										</li>

										<li>
											<button type="button" className="dropdown-item" onClick={() => handleMarkAll("ABSENT")}>
												<i className="ti ti-x text-danger me-2" />
												Mark All Absent
											</button>
										</li>
									</ul>
								</div>
							</div>
						</div>
					</div>

					<div className="card-body p-0">
						{isLoading ? (
							<AttendanceLoading />
						) : filteredRecords.length === 0 ? (
							<AttendanceEmpty hasSearch={Boolean(searchTerm.trim())} />
						) : (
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
											<th
												className="text-center"
												style={{
													width: 80,
												}}
											>
												S.No
											</th>

											<th
												style={{
													minWidth: 280,
												}}
											>
												Student
											</th>

											<th
												style={{
													minWidth: 330,
												}}
											>
												Attendance Status
											</th>

											<th
												style={{
													minWidth: 260,
												}}
											>
												Remarks
											</th>

											<th
												style={{
													minWidth: 220,
												}}
											>
												Last Updated
											</th>
										</tr>
									</thead>

									<tbody>
										{filteredRecords.map((record, index) => {
											const studentId = record.studentId;

											const draft = drafts[studentId];

											const currentStatus = draft?.attendanceStatus ?? null;

											const isChanged = changedStudentIdSet.has(studentId);

											return (
												<tr key={studentId} className={isChanged ? "table-warning" : ""}>
													<td className="text-center fw-semibold">{index + 1}.</td>

													<td>
														<div className="d-flex align-items-center gap-3">
															<div className="avatar avatar-md bg-primary-subtle text-primary rounded-circle flex-shrink-0">
																<span className="fw-semibold">{getStudentInitial(record.fullName)}</span>
															</div>

															<div className="overflow-hidden">
																<h6 className="mb-1 text-truncate">{record.fullName || "—"}</h6>

																{record.email && (
																	<div className="d-flex align-items-center gap-1 text-muted small">
																		<i className="ti ti-mail flex-shrink-0" />

																		<span className="text-break">{record.email}</span>
																	</div>
																)}

																{record.employeeId && (
																	<div className="text-muted small mt-1">
																		<i className="ti ti-id me-1" />
																		{record.employeeId}
																	</div>
																)}
															</div>
														</div>
													</td>

													<td>
														<div className="d-flex flex-wrap gap-2">
															{STATUS_OPTIONS.map((option) => {
																const isActive = currentStatus === option.value;

																return (
																	<button
																		key={option.value}
																		type="button"
																		className={`btn btn-sm ${isActive ? option.activeClassName : option.className}`}
																		aria-pressed={isActive}
																		disabled={isSaving}
																		onClick={() => handleStatusChange(studentId, option.value)}
																	>
																		<i className={`${option.icon} me-1`} />

																		{option.label}
																	</button>
																);
															})}
														</div>

														{currentStatus === null && (
															<small className="text-muted d-block mt-2">
																<i className="ti ti-info-circle me-1" />
																Not marked yet
															</small>
														)}
													</td>

													<td>
														<input
															type="text"
															className="form-control form-control-sm"
															placeholder="Optional remarks"
															maxLength={500}
															value={draft?.remarks ?? ""}
															disabled={isSaving}
															onChange={(event) => handleRemarksChange(studentId, event.target.value)}
														/>

														<small className="text-muted">
															{(draft?.remarks ?? "").length}
															/500
														</small>
													</td>

													<td>
														{isChanged ? (
															<span className="badge bg-warning-subtle text-warning px-3 py-2">
																<i className="ti ti-device-floppy me-1" />
																Unsaved
															</span>
														) : record.updatedAt ? (
															<div className="d-flex flex-column">
																<span className="small fw-semibold">{formatUpdatedAt(record.updatedAt)}</span>

																{record.markedBy && (
																	<small className="text-muted mt-1">
																		<i className="ti ti-user-check me-1" />
																		{record.markedBy}
																	</small>
																)}
															</div>
														) : (
															<span className="text-muted">—</span>
														)}
													</td>
												</tr>
											);
										})}
									</tbody>
								</table>
							</div>
						)}
					</div>

					{/* ====================================================== */}
					{/*                         FOOTER                         */}
					{/* ====================================================== */}

					{!isLoading && records.length > 0 && (
						<div className="card-footer bg-white py-3">
							<div className="d-flex flex-column flex-md-row align-items-md-center justify-content-between gap-3">
								<div className="text-muted small">
									Showing <strong>{filteredRecords.length}</strong> of <strong>{records.length}</strong> student(s)
									{hasUnsavedChanges && (
										<span className="ms-2 text-warning fw-semibold">
											• {changedStudentIds.length} unsaved change(s)
										</span>
									)}
								</div>

								<div className="d-flex align-items-center gap-2">
									<button
										type="button"
										className="btn btn-light border"
										disabled={!hasUnsavedChanges || isSaving}
										onClick={handleResetChanges}
									>
										<i className="ti ti-rotate-2 me-2" />
										Reset
									</button>

									<button
										type="button"
										className="btn btn-primary"
										disabled={!hasUnsavedChanges || isSaving}
										onClick={() => void handleSaveAttendance()}
									>
										{isSaving ? (
											<>
												<span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />
												Saving...
											</>
										) : (
											<>
												<i className="ti ti-device-floppy me-2" />
												Save Attendance
												{hasUnsavedChanges && ` (${changedStudentIds.length})`}
											</>
										)}
									</button>
								</div>
							</div>
						</div>
					)}
				</div>

				{/* ========================================================== */}
				{/*                LOCAL / SERVER SUMMARY INFO                 */}
				{/* ========================================================== */}

				{summary.unmarked !== localSummary.unmarked && hasUnsavedChanges && (
					<div className="alert alert-info mt-3 mb-0">
						<i className="ti ti-info-circle me-2" />
						Summary preview includes unsaved local changes. Save attendance to sync with the server.
					</div>
				)}
			</div>
		</div>
	);
};

/* ========================================================================== */
/*                              SUMMARY CARD                                  */
/* ========================================================================== */

interface SummaryCardProps {
	title: string;
	value: number;
	icon: string;
	className: string;
}

const SummaryCard = ({ title, value, icon, className }: SummaryCardProps) => {
	return (
		<div className="card border-0 shadow-sm h-100">
			<div className="card-body">
				<div className="d-flex align-items-center justify-content-between gap-3">
					<div>
						<p className="text-muted mb-1">{title}</p>

						<h3 className="mb-0 fw-bold">{value}</h3>
					</div>

					<div className={`avatar avatar-lg rounded-circle ${className}`}>
						<i className={`${icon} fs-4`} />
					</div>
				</div>
			</div>
		</div>
	);
};

/* ========================================================================== */
/*                              LOADING STATE                                 */
/* ========================================================================== */

const AttendanceLoading = () => {
	return (
		<div
			className="d-flex flex-column align-items-center justify-content-center px-3"
			style={{
				minHeight: 420,
			}}
		>
			<div
				className="position-relative d-flex align-items-center justify-content-center mb-4"
				style={{
					width: 90,
					height: 90,
				}}
			>
				<div
					className="spinner-border text-primary"
					role="status"
					style={{
						width: 70,
						height: 70,
					}}
				>
					<span className="visually-hidden">Loading attendance...</span>
				</div>

				<i className="ti ti-calendar-user position-absolute fs-3 text-primary" />
			</div>

			<h5 className="fw-semibold mb-2">Loading Attendance</h5>

			<p
				className="text-muted text-center mb-0"
				style={{
					maxWidth: 420,
				}}
			>
				Retrieving registered students and attendance records for this assessment session.
			</p>
		</div>
	);
};

/* ========================================================================== */
/*                               EMPTY STATE                                  */
/* ========================================================================== */

interface AttendanceEmptyProps {
	hasSearch: boolean;
}

const AttendanceEmpty = ({ hasSearch }: AttendanceEmptyProps) => {
	return (
		<div
			className="d-flex flex-column align-items-center justify-content-center text-center px-4 py-5"
			style={{
				minHeight: 420,
			}}
		>
			<div
				className="bg-primary-subtle text-primary rounded-circle d-flex align-items-center justify-content-center mx-auto mb-3"
				style={{
					width: 96,
					height: 96,
				}}
			>
				<i className={`ti ${hasSearch ? "ti-user-search" : "ti-calendar-user"} fs-1`} />
			</div>

			<h5 className="fw-semibold mb-2">{hasSearch ? "No Matching Students" : "No Registered Students"}</h5>

			<p
				className="text-muted mb-0"
				style={{
					maxWidth: 520,
				}}
			>
				{hasSearch
					? "Try a different student name, email, employee ID, or mobile number."
					: "No registered students were found for this session."}
			</p>
		</div>
	);
};

export default SessionAttendance;

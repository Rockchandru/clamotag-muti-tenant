import api from "../../../api";
import type { AssessmentAnalyticsResponse, DashboardStatsResponse } from "./dashboard.types";

export const getDashboardStats = async (
	fromDate?: string,
	toDate?: string
): Promise<DashboardStatsResponse["data"]> => {
	const { data } = await api.get<DashboardStatsResponse>("/dashboard/stats", {
		params: {
			fromDate,
			toDate,
		},
	});
	return data.data;
};

export const getAssessmentAnalytics = async (assessmentId: number): Promise<AssessmentAnalyticsResponse["data"]> => {
	if (!assessmentId) {
		throw new Error("Assessment ID is required");
	}
	const { data } = await api.get<AssessmentAnalyticsResponse>(`/dashboard/assessments/${assessmentId}/analytics`);
	return data.data;
};

/* ========================================================================== */
/*  SESSION PICKER + SESSION -> ASSESSMENT RESOLUTION                         */
/*  There is no "list all assessments" endpoint (see API doc) -- an          */
/*  assessment only exists tied to a session (API 5.1/5.3). So the correct    */
/*  flow is: pick a session, resolve its assessment id, THEN fetch analytics  */
/*  for that resolved id. Self-contained here (not imported from another      */
/*  page's folder) to avoid relative-path breakage.                          */
/* ========================================================================== */

export interface DashboardSessionOption {
	id: number;
	sessionName: string;
	sessionCode: string;
}

interface SessionsListApiResponse {
	success: boolean;
	message: string;
	data: {
		content: DashboardSessionOption[];
		totalElements: number;
	};
}

/** Reuses API 1.5 (GET /api/sessions) just to populate the session picker. */
export const listSessionsForDashboard = async (keyword?: string): Promise<DashboardSessionOption[]> => {
	const { data } = await api.get<SessionsListApiResponse>("/sessions", {
		params: { page: 0, size: 50, sort: "createdAt,desc", ...(keyword ? { keyword } : {}) },
	});
	if (!data.success) {
		throw new Error(data.message || "Failed to load sessions.");
	}
	return data.data.content;
};

export interface AssessmentForSession {
	id: number;
	title: string;
	assessmentStatus: string;
}

interface AssessmentBySessionApiResponse {
	success: boolean;
	message: string;
	data: AssessmentForSession;
}

/** GET /api/assessments/session/{sessionId} (API 5.3). Throws with the
 *  backend's own message (e.g. "Assessment not found for session: 7") when
 *  that session doesn't have an assessment yet -- this is an expected
 *  400/404, not a bug, so callers should show it as a normal empty state. */
export const getAssessmentIdForSession = async (sessionId: number): Promise<AssessmentForSession> => {
	const { data } = await api.get<AssessmentBySessionApiResponse>(`/assessments/session/${sessionId}`);
	if (!data.success) {
		throw new Error(data.message || "No assessment found for this session.");
	}
	return data.data;
};
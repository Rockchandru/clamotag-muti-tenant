import api from "../../../api";

import type {
	Assessment,
	AssessmentAnalytics,
	AssessmentAnalyticsResponse,
	AssessmentAttemptsPage,
	AssessmentAttemptsResponse,
	AssessmentBySessionResponse,
} from "./assessment-results.types";

/* ========================================================================== */
/*                          GET ASSESSMENT BY SESSION                         */
/* ========================================================================== */

export const getAssessmentBySession = async (
	sessionId: number
): Promise<Assessment> => {
	if (
		!Number.isInteger(sessionId) ||
		sessionId <= 0
	) {
		throw new Error("Valid session ID is required.");
	}

	const response =
		await api.get<AssessmentBySessionResponse>(
			`/assessments/session/${sessionId}`
		);

	if (!response.data.success) {
		throw new Error(
			response.data.message ||
				"Failed to load assessment."
		);
	}

	return response.data.data;
};

/* ========================================================================== */
/*                         GET ASSESSMENT ATTEMPTS                            */
/* ========================================================================== */

export interface GetAssessmentAttemptsParams {
	assessmentId: number;

	page?: number;

	size?: number;

	sort?: string;
}

export const getAssessmentAttempts = async ({
	assessmentId,
	page = 0,
	size = 20,
	sort = "startedAt,desc",
}: GetAssessmentAttemptsParams): Promise<AssessmentAttemptsPage> => {
	if (
		!Number.isInteger(assessmentId) ||
		assessmentId <= 0
	) {
		throw new Error(
			"Valid assessment ID is required."
		);
	}

	const response =
		await api.get<AssessmentAttemptsResponse>(
			`/assessments/${assessmentId}/attempts`,
			{
				params: {
					page,
					size,
					sort,
				},
			}
		);

	if (!response.data.success) {
		throw new Error(
			response.data.message ||
				"Failed to load assessment attempts."
		);
	}

	return response.data.data;
};

/* ========================================================================== */
/*                         GET ASSESSMENT ANALYTICS                           */
/* ========================================================================== */

export const getAssessmentAnalytics = async (
	assessmentId: number
): Promise<AssessmentAnalytics> => {
	if (
		!Number.isInteger(assessmentId) ||
		assessmentId <= 0
	) {
		throw new Error(
			"Valid assessment ID is required."
		);
	}

	const response =
		await api.get<AssessmentAnalyticsResponse>(
			`/dashboard/assessments/${assessmentId}/analytics`
		);

	if (!response.data.success) {
		throw new Error(
			response.data.message ||
				"Failed to load assessment analytics."
		);
	}

	return response.data.data;
};
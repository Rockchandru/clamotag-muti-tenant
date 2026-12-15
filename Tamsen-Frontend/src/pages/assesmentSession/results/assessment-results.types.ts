/* ========================================================================== */
/*                                  ENUM TYPES                                */
/* ========================================================================== */

export type AttemptResult =
	| "PASS"
	| "FAIL"
	| "IN_PROGRESS"
	| "PENDING";

export type AssessmentStatus =
	| "DRAFT"
	| "ACTIVE"
	| "COMPLETED"
	| "CANCELLED";

/* ========================================================================== */
/*                              GENERIC RESPONSE                              */
/* ========================================================================== */

export interface ApiResponse<T> {
	success: boolean;
	message: string;
	data: T;
}

/* ========================================================================== */
/*                                   STUDENT                                  */
/* ========================================================================== */

export interface AttemptStudent {
	id: number;
	fullName: string;
	email?: string | null;
	employeeId?: string | null;
	mobileNumber?: string | null;
}

/* ========================================================================== */
/*                                   ATTEMPT                                  */
/* ========================================================================== */

export interface AssessmentAttempt {
	id: number;

	student: AttemptStudent;

	attemptNumber: number;

	result: AttemptResult;

	percentage: number | null;

	passFlag: boolean | null;

	submittedAt: string | null;

	startedAt?: string | null;

	totalQuestions?: number | null;

	answeredQuestions?: number | null;

	skippedQuestions?: number | null;

	correctAnswers?: number | null;

	wrongAnswers?: number | null;

	obtainedMarks?: number | null;

	totalMarks?: number | null;

	timeTakenSeconds?: number | null;
}

/* ========================================================================== */
/*                                 PAGINATION                                 */
/* ========================================================================== */

export interface AssessmentAttemptsPage {
	content: AssessmentAttempt[];

	totalElements: number;

	totalPages: number;

	currentPage: number;

	pageSize: number;
}

/* ========================================================================== */
/*                                   SESSION                                  */
/* ========================================================================== */

export interface AssessmentSession {
	id: number;

	sessionName?: string | null;

	sessionCode?: string | null;
}

/* ========================================================================== */
/*                                 ASSESSMENT                                 */
/* ========================================================================== */

export interface Assessment {
	id: number;

	title: string;

	totalQuestions?: number | null;

	questionsToDisplay?: number | null;

	totalMarks?: number | null;

	passPercentage?: number | null;

	durationMinutes?: number | null;

	assessmentStatus: AssessmentStatus;

	questionsLocked?: boolean;

	secureToken?: string | null;

	activatedAt?: string | null;

	session?: AssessmentSession | null;
}

/* ========================================================================== */
/*                                  ANALYTICS                                 */
/* ========================================================================== */

export interface AssessmentAnalytics {
	assessmentId: number;

	totalAttempts: number;

	passed: number;

	failed: number;

	passRatePercent: number;

	failRatePercent: number;

	averageScore: number;

	highestScore: number;

	lowestScore: number;
}

/* ========================================================================== */
/*                              RESPONSE TYPES                                */
/* ========================================================================== */

export type AssessmentBySessionResponse =
	ApiResponse<Assessment>;

export type AssessmentAttemptsResponse =
	ApiResponse<AssessmentAttemptsPage>;

export type AssessmentAnalyticsResponse =
	ApiResponse<AssessmentAnalytics>;
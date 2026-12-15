export interface DashboardStats {
	totalSessions: number;
	activeSessions: number;
	completedSessions: number;
	totalRegistrations: number;
	recentRegistrations: number;
	totalPresent: number;
	totalAbsent: number;
	totalAssessments: number;
	activeAssessments: number;
	totalPassed: number;
	totalFailed: number;
	recentPassed: number;
	recentFailed: number;
	totalCertificates: number;
}

export interface DashboardStatsResponse {
	success: boolean;
	message: string;
	data: DashboardStats;
}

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

export interface AssessmentAnalyticsResponse {
	success: boolean;
	message: string;
	data: AssessmentAnalytics;
}
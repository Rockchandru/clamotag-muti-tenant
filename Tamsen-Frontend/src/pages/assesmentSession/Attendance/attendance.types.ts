export type AttendanceStatus = "PRESENT" | "ABSENT" | "LATE";

export interface ApiResponse<T> {
	success: boolean;
	message: string;
	data: T;
}

export interface ApiMessageResponse {
	success: boolean;
	message: string;
}

/**
 * GET /api/attendance/session/{sessionId}
 *
 * Important:
 * - id can be null when attendance is not marked yet
 * - attendanceStatus can be null for unmarked students
 */
export interface AttendanceRecord {
	id: number | null;

	studentId: number;
	fullName: string;
	email: string | null;
	mobileNumber: string | null;
	employeeId: string | null;

	sessionId: number;
	sessionCode: string | null;

	attendanceStatus: AttendanceStatus | null;

	markedBy: string | null;
	remarks: string | null;
	updatedAt: string | null;
}

export interface AttendanceSummary {
	present: number;
	absent: number;
	late: number;
	unmarked: number;
}

export interface MarkAttendanceRequest {
	studentId: number;
	sessionId: number;
	attendanceStatus: AttendanceStatus;
	remarks?: string;
	markedBy?: string;
}

export interface MarkAttendanceResponseData {
	id: number;

	studentId: number;
	fullName: string;
	email: string | null;
	mobileNumber: string | null;
	employeeId: string | null;

	sessionId: number;
	sessionCode: string | null;

	attendanceStatus: AttendanceStatus;

	markedBy: string | null;
	remarks: string | null;
	updatedAt: string | null;
}

export interface StudentEligibility {
	eligible: boolean;
}
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AxiosError } from "axios";
import { AnimatePresence, motion } from "motion/react";
import { useMemo, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";

/* -------------------------------------------------------------------------- */
/*                                    Types                                   */
/* -------------------------------------------------------------------------- */

type QuestionType = "SINGLE_CHOICE" | "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER";

type DifficultyLevel = "EASY" | "MEDIUM" | "HARD";

type AssessmentStatus = "DRAFT" | "ACTIVE" | "COMPLETED";

interface AssessmentQuestion {
	id: number;
	questionText: string;
	questionType: QuestionType;
	optionsJson: string | null;
	correctAnswer: string;
	marks: number;
	difficultyLevel: DifficultyLevel;
	displayOrder: number;
	isMandatory: boolean;
}

interface AssessmentData {
	id: number;
	title: string;
	totalQuestions: number;
	questionsToDisplay: number;
	totalMarks: number;
	passPercentage: number;
	durationMinutes: number;
	assessmentStatus: AssessmentStatus;
	questionsLocked: boolean;
	secureToken: string | null;
	activatedAt: string | null;
	questions?: AssessmentQuestion[];
}

interface AssessmentResponse {
	success: boolean;
	message: string;
	data: AssessmentData | null;
}

interface ApiErrorResponse {
	success?: boolean;
	message?: string;
	data?: unknown;
}

interface QuestionsResponse {
	success: boolean;
	message: string;
	data: AssessmentQuestion[];
}

interface LocationState {
	sessionTitle?: string;
	sessionCode?: string;
}

/* -------------------------------------------------------------------------- */
/*                                  Constants                                 */
/* -------------------------------------------------------------------------- */

const QUESTION_TYPE_OPTIONS: Array<{
	value: QuestionType;
	label: string;
}> = [
	{
		value: "SINGLE_CHOICE",
		label: "Single Choice",
	},
	{
		value: "MULTIPLE_CHOICE",
		label: "Multiple Choice",
	},
	{
		value: "TRUE_FALSE",
		label: "Yes / No",
	},
	{
		value: "SHORT_ANSWER",
		label: "Short Answer",
	},
];

const DIFFICULTY_OPTIONS: Array<{
	value: DifficultyLevel;
	label: string;
}> = [
	{
		value: "EASY",
		label: "Easy",
	},
	{
		value: "MEDIUM",
		label: "Medium",
	},
	{
		value: "HARD",
		label: "Hard",
	},
];

/* -------------------------------------------------------------------------- */
/*                                  Component                                 */
/* -------------------------------------------------------------------------- */

const AssesmentFormBuilder = () => {
	const { sessionId } = useParams<{ sessionId: string }>();

	const { state } = useLocation();
	const createdBy = state?.createdBy || "admin@tamsen.in";

	const navigate = useNavigate();

	const location = useLocation();

	const queryClient = useQueryClient();

	const locationState = location.state as LocationState | null;

	const sessionTitle = locationState?.sessionTitle;
	const sessionCode = locationState?.sessionCode;

	/* -------------------------------------------------------------------------- */
	/*                              Assessment State                              */
	/* -------------------------------------------------------------------------- */

	const [title, setTitle] = useState(sessionTitle ? `${sessionTitle} - Assessment` : "Assessment");

	const [questionsToDisplay, setQuestionsToDisplay] = useState<number|string>(10);

	const [totalMarks, setTotalMarks] = useState<number|string>(50);

	const [passPercentage, setPassPercentage] = useState<number|string>(70);

	const [durationMinutes, setDurationMinutes] = useState(30);

	/* -------------------------------------------------------------------------- */
	/*                               Question State                               */
	/* -------------------------------------------------------------------------- */

	const [questionText, setQuestionText] = useState("");

	const [questionType, setQuestionType] = useState<QuestionType>("SINGLE_CHOICE");

	const [difficultyLevel, setDifficultyLevel] = useState<DifficultyLevel>("MEDIUM");

	const [marks, setMarks] = useState<number | string>(5);

	const [isMandatory, setIsMandatory] = useState(true);

	const [options, setOptions] = useState<string[]>([]);

	const [optionInput, setOptionInput] = useState("");

	const [correctAnswer, setCorrectAnswer] = useState("");

	const [editingQuestionId, setEditingQuestionId] = useState<number | null>(null);

	/* -------------------------------------------------------------------------- */
	/*                                    Error                                   */
	/* -------------------------------------------------------------------------- */

	const [errors, setErrors] = useState({
		questionText: "",
		options: "",
		correctAnswer: "",
		marks: "",
	});

	/* -------------------------------------------------------------------------- */
	/*                             Get Assessment                                 */
	/* -------------------------------------------------------------------------- */

	const { data: assessmentData, isPending: assessmentIsPending } = useQuery<AssessmentResponse>({
		queryKey: ["assessment", sessionId],

		queryFn: async () => {
			try {
				const response = await api.get<AssessmentResponse>(`/assessments/session/${sessionId}`);

				return response.data;
			} catch (error) {
				const axiosError = error as AxiosError<ApiErrorResponse>;

				// A session without an assessment is a valid builder state.
				if (axiosError.response?.status === 404) {
					return {
						success: false,
						message: axiosError.response.data?.message ?? "Assessment not created yet.",
						data: null,
					};
				}

				throw error;
			}
		},

		enabled: !!sessionId,

		retry: (failureCount, error) => {
			const axiosError = error as AxiosError<ApiErrorResponse>;

			if (axiosError.response?.status === 404) {
				return false;
			}

			return failureCount < 2;
		},
	});

	const assessment = assessmentData?.data ?? null;

	// Assessment ID must always come from backend GET/POST response.
	// Never use a hardcoded fallback ID, otherwise another session's assessment
	// questions can be loaded or updated accidentally.
	const assessmentId = assessment?.id ?? null;

	const hasAssessment = assessmentId !== null;

	/* -------------------------------------------------------------------------- */
	/*                              Get Questions                                 */
	/* -------------------------------------------------------------------------- */

	const { data: questionsData, isPending: questionsIsPending } = useQuery<QuestionsResponse>({
		queryKey: ["assessment-questions", assessmentId],

		queryFn: async () => {
			const response = await api.get(`/assessments/${assessmentId}/questions`);

			return response.data;
		},

		enabled: assessmentId !== null,

		retry: false,
	});

	// eslint-disable-next-line react-hooks/exhaustive-deps
	const questions = questionsData?.data ?? [];

	/* -------------------------------------------------------------------------- */
	/*                              Derived Values                                */
	/* -------------------------------------------------------------------------- */

	const hasOptionField = ["SINGLE_CHOICE", "MULTIPLE_CHOICE"].includes(questionType);

	const isTrueFalse = questionType === "TRUE_FALSE";

	const isShortAnswer = questionType === "SHORT_ANSWER";

	const isLocked = assessment?.questionsLocked || assessment?.assessmentStatus !== "DRAFT";
	// const isLocked = false

	const calculatedMarks = useMemo(() => {
		return questions.reduce((total, question) => total + Number(question.marks || 0), 0);
	}, [questions]);

	/* -------------------------------------------------------------------------- */
	/*                         Create Assessment Mutation                         */
	/* -------------------------------------------------------------------------- */

	const createAssessmentMutation = useMutation<AssessmentResponse, AxiosError<ApiErrorResponse>>({
		mutationFn: async () => {
			const response = await api.post<AssessmentResponse>("/assessments", {
				sessionId: Number(sessionId),
				title: title.trim(),
				questionsToDisplay,
				totalMarks,
				passPercentage,
				durationMinutes,
				createdBy: createdBy,
				questions: [],
			});

			return response.data;
		},

		onSuccess: (response) => {
			const createdAssessment = response.data;

			if (!createdAssessment?.id) {
				toast.error("Assessment created, but the response did not contain a valid assessment ID.", {
					toastId: "assessment-id-missing",
				});

				return;
			}

			const createdAssessmentId = createdAssessment.id;

			/*
			 * Production-safe source of truth:
			 * POST /assessments response.data.id is the assessment ID.
			 * Example: response.data.id === 6
			 *
			 * Hydrate React Query immediately so question APIs can use:
			 * POST /assessments/6/questions
			 * without waiting for another GET-by-session request.
			 */
			queryClient.setQueryData<AssessmentResponse>(["assessment", sessionId], response);

			queryClient.setQueryData<QuestionsResponse>(["assessment-questions", createdAssessmentId], {
				success: true,
				message: "Success.",
				data: [],
			});

			toast.success(response.message);

			// Background reconciliation with backend; UI already has the ID.
			void queryClient.invalidateQueries({
				queryKey: ["assessment", sessionId],
			});
		},

		onError: async (error) => {
			const message = error.response?.data?.message ?? "Failed to create assessment.";

			if (error.response?.status === 400 && message.toLowerCase().includes("already exists")) {
				toast.info("Assessment already exists. Loading existing assessment...", {
					toastId: "assessment-already-exists",
				});

				await queryClient.invalidateQueries({
					queryKey: ["assessment", sessionId],
				});

				return;
			}

			toast.error(message, {
				toastId: "create-assessment-error",
			});
		},
	});
	const handleCreateAssessment = () => {
		if (!title.trim()) {
			toast.error("Assessment title is required.", {
				toastId: "assessment-title-required",
			});

			return;
		}

		if (Number(questionsToDisplay) < 1) {
			toast.error("Questions to display must be at least 1.");

			return;
		}

		if (Number(totalMarks) < 1) {
			toast.error("Total marks must be at least 1.");

			return;
		}

		if (Number(passPercentage) < 40 || Number(passPercentage) > 100) {
			toast.error("Pass percentage must be between 40 and 100.");

			return;
		}

		if (durationMinutes < 1) {
			toast.error("Duration must be at least 1 minute.");

			return;
		}

		createAssessmentMutation.mutate();
	};

	/* -------------------------------------------------------------------------- */
	/*                              Option Handlers                               */
	/* -------------------------------------------------------------------------- */

	const handleAddOption = () => {
		const normalizedOption = optionInput.trim();

		if (!normalizedOption) {
			setErrors((previous) => ({
				...previous,
				options: "Please enter an option.",
			}));

			return;
		}

		const duplicate = options.some((option) => option.toLowerCase() === normalizedOption.toLowerCase());

		if (duplicate) {
			setErrors((previous) => ({
				...previous,
				options: "This option already exists.",
			}));

			return;
		}

		setOptions((previous) => [...previous, normalizedOption]);

		setOptionInput("");

		setErrors((previous) => ({
			...previous,
			options: "",
		}));
	};

	const handleRemoveOption = (optionIndex: number) => {
		const previousOptions = [...options];
		const nextOptions = previousOptions.filter((_, index) => index !== optionIndex);

		if (questionType === "SINGLE_CHOICE") {
			const selectedIndex = previousOptions.findIndex((_, index) => getOptionKey(index) === correctAnswer);

			if (selectedIndex === optionIndex) {
				setCorrectAnswer("");
			} else if (selectedIndex > optionIndex) {
				setCorrectAnswer(getOptionKey(selectedIndex - 1));
			}
		}

		if (questionType === "MULTIPLE_CHOICE") {
			const selectedIndexes = parseMultipleCorrectAnswer(correctAnswer)
				.map((answer) => answer.charCodeAt(0) - 65)
				.filter((index) => index >= 0);

			const nextSelectedKeys = selectedIndexes
				.filter((index) => index !== optionIndex)
				.map((index) => getOptionKey(index > optionIndex ? index - 1 : index));

			setCorrectAnswer(JSON.stringify(nextSelectedKeys));
		}

		setOptions(nextOptions);

		setErrors((previous) => ({
			...previous,
			options: "",
			correctAnswer: "",
		}));
	};

	const handleOptionKeyDown = (event: React.KeyboardEvent<HTMLInputElement>) => {
		if (event.key === "Enter") {
			event.preventDefault();

			handleAddOption();
		}
	};

	/* -------------------------------------------------------------------------- */
	/*                               Helper Methods                               */
	/* -------------------------------------------------------------------------- */

	function getOptionKey(index: number) {
		return String.fromCharCode(65 + index);
	}

	function parseMultipleCorrectAnswer(value: string): string[] {
		try {
			const parsed: unknown = JSON.parse(value || "[]");

			return Array.isArray(parsed) ? parsed.filter((item): item is string => typeof item === "string") : [];
		} catch {
			return [];
		}
	}

	const getQuestionOptions = (question: AssessmentQuestion): string[] => {
		try {
			const parsed: unknown = question.optionsJson ? JSON.parse(question.optionsJson) : [];

			return Array.isArray(parsed) ? parsed.filter((option): option is string => typeof option === "string") : [];
		} catch {
			return [];
		}
	};

	const requireAssessmentId = (): number => {
		if (assessmentId === null) {
			throw new Error("Assessment ID is unavailable. Create or reload the assessment first.");
		}

		return assessmentId;
	};

	/* -------------------------------------------------------------------------- */
	/*                           Question Request Payload                         */
	/* -------------------------------------------------------------------------- */

	const buildQuestionPayload = () => {
		return {
			questionText: questionText.trim(),
			questionType,

			options: hasOptionField ? options : isTrueFalse ? ["Yes", "No"] : undefined,

			correctAnswer,

			marks: Number(marks),

			difficultyLevel,

			displayOrder:
				editingQuestionId !== null
					? (questions.find((question) => question.id === editingQuestionId)?.displayOrder ?? questions.length + 1)
					: questions.length + 1,

			isMandatory,
		};
	};

	/* -------------------------------------------------------------------------- */
	/*                          Add Question Mutation                             */
	/* -------------------------------------------------------------------------- */

	const addQuestionMutation = useMutation({
		mutationFn: async () => {
			const id = requireAssessmentId();

			const response = await api.post(`/assessments/${id}/questions`, buildQuestionPayload());

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["assessment-questions", assessmentId],
			});

			queryClient.invalidateQueries({
				queryKey: ["assessment", sessionId],
			});

			resetQuestionForm();
		},

		onError: (error: any) => {
			toast.error(
				(error instanceof Error ? error.message : undefined) ??
					error?.response?.data?.message ??
					"Failed to add question.",
				{
					toastId: "add-question-error",
				}
			);
		},
	});

	/* -------------------------------------------------------------------------- */
	/*                         Update Question Mutation                           */
	/* -------------------------------------------------------------------------- */

	const updateQuestionMutation = useMutation({
		mutationFn: async () => {
			const response = await api.put(
				`/assessments/${requireAssessmentId()}/questions/${editingQuestionId}`,
				buildQuestionPayload()
			);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["assessment-questions", assessmentId],
			});

			queryClient.invalidateQueries({
				queryKey: ["assessment", sessionId],
			});

			resetQuestionForm();
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to update question.", {
				toastId: "update-question-error",
			});
		},
	});

	/* -------------------------------------------------------------------------- */
	/*                         Delete Question Mutation                           */
	/* -------------------------------------------------------------------------- */

	const deleteQuestionMutation = useMutation({
		mutationFn: async (questionId: number) => {
			const response = await api.delete(`/assessments/${requireAssessmentId()}/questions/${questionId}`);

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message);

			queryClient.invalidateQueries({
				queryKey: ["assessment-questions", assessmentId],
			});

			queryClient.invalidateQueries({
				queryKey: ["assessment", sessionId],
			});
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to delete question.", {
				toastId: "delete-question-error",
			});
		},
	});

	/* -------------------------------------------------------------------------- */
	/*                         Activate Assessment                               */
	/* -------------------------------------------------------------------------- */

	const activateAssessmentMutation = useMutation({
		mutationFn: async () => {
			const id = requireAssessmentId();

			const response = await api.post(`/assessments/${id}/activate`, null, {
				params: {
					activatedBy: createdBy,
				},
			});

			return response.data;
		},

		onSuccess: (response) => {
			toast.success(response.message, {
				toastId: "activate-assessment-success",
			});

			queryClient.invalidateQueries({
				queryKey: ["assessment", sessionId],
			});

			queryClient.invalidateQueries({
				queryKey: ["assessment-questions", assessmentId],
			});

			const modalElement = document.getElementById("activateModal");

			if (modalElement) {
				const modal = (window.bootstrap as any)?.Modal?.getInstance(modalElement);

				modal?.hide();
			}
		},

		onError: (error: any) => {
			toast.error(error?.response?.data?.message ?? "Failed to activate assessment.", {
				toastId: "activate-assessment-error",
			});
		},
	});

	/* -------------------------------------------------------------------------- */
	/*                               Validation                                   */
	/* -------------------------------------------------------------------------- */

	const handleSubmitQuestion = () => {
		const nextErrors = {
			questionText: "",
			options: "",
			correctAnswer: "",
			marks: "",
		};

		if (!questionText.trim()) {
			nextErrors.questionText = "Question text is required.";
		}

		if (Number(marks) < 1) {
			nextErrors.marks = "Marks must be at least 1.";
		}

		if (hasOptionField && options.length < 2) {
			nextErrors.options = "Add at least two options.";
		}

		if (!correctAnswer.trim()) {
			nextErrors.correctAnswer = "Correct answer is required.";
		}

		if (questionType === "MULTIPLE_CHOICE" && parseMultipleCorrectAnswer(correctAnswer).length === 0) {
			nextErrors.correctAnswer = "Select at least one correct answer.";
		}

		setErrors(nextErrors);

		const firstError = Object.values(nextErrors).find(Boolean);

		if (firstError) {
			toast.error(firstError, {
				toastId: "question-validation-error",
			});

			return;
		}

		if (editingQuestionId !== null) {
			updateQuestionMutation.mutate();
		} else {
			addQuestionMutation.mutate();
		}
	};

	/* -------------------------------------------------------------------------- */
	/*                                  Edit                                      */
	/* -------------------------------------------------------------------------- */

	const handleEditQuestion = (question: AssessmentQuestion) => {
		if (isLocked) {
			toast.error("Questions are locked after assessment activation.");

			return;
		}

		setEditingQuestionId(question.id);

		setQuestionText(question.questionText);

		setQuestionType(question.questionType);

		setDifficultyLevel(question.difficultyLevel);

		setMarks(question.marks);

		setIsMandatory(question.isMandatory);

		const questionOptions = getQuestionOptions(question);
		const storedCorrectAnswer = question.correctAnswer ?? "";

		if (question.questionType === "SINGLE_CHOICE") {
			const answerIndex = questionOptions.findIndex((option) => option === storedCorrectAnswer);

			setCorrectAnswer(answerIndex >= 0 ? getOptionKey(answerIndex) : storedCorrectAnswer);
		} else if (question.questionType === "MULTIPLE_CHOICE") {
			const selectedAnswers = parseMultipleCorrectAnswer(storedCorrectAnswer);

			const normalizedAnswers = selectedAnswers.map((answer) => {
				const answerIndex = questionOptions.findIndex((option) => option === answer);

				return answerIndex >= 0 ? getOptionKey(answerIndex) : answer;
			});

			setCorrectAnswer(JSON.stringify(normalizedAnswers));
		} else {
			setCorrectAnswer(storedCorrectAnswer);
		}

		setOptions(questionOptions);

		setOptionInput("");

		setErrors({
			questionText: "",
			options: "",
			correctAnswer: "",
			marks: "",
		});

		window.scrollTo({
			top: 0,
			behavior: "smooth",
		});
	};

	/* -------------------------------------------------------------------------- */
	/*                                  Reset                                     */
	/* -------------------------------------------------------------------------- */

	const resetQuestionForm = () => {
		setQuestionText("");

		setQuestionType("SINGLE_CHOICE");

		setDifficultyLevel("MEDIUM");

		setMarks(5);

		setIsMandatory(true);

		setOptions([]);

		setOptionInput("");

		setCorrectAnswer("");

		setEditingQuestionId(null);

		setErrors({
			questionText: "",
			options: "",
			correctAnswer: "",
			marks: "",
		});
	};

	/* -------------------------------------------------------------------------- */
	/*                           Question Type Change                              */
	/* -------------------------------------------------------------------------- */

	const handleQuestionTypeChange = (nextType: QuestionType) => {
		setQuestionType(nextType);

		setOptions([]);

		setOptionInput("");

		setCorrectAnswer("");

		if (nextType === "TRUE_FALSE") {
			setOptions(["Yes", "No"]);
		}

		setErrors((previous) => ({
			...previous,
			options: "",
			correctAnswer: "",
		}));
	};

	/* -------------------------------------------------------------------------- */
	/*                         Multiple Correct Answer                            */
	/* -------------------------------------------------------------------------- */

	const handleMultipleCorrectAnswer = (optionIndex: number, checked: boolean) => {
		const optionKey = getOptionKey(optionIndex);

		const selectedAnswers = parseMultipleCorrectAnswer(correctAnswer);

		const nextAnswers = checked
			? Array.from(new Set([...selectedAnswers, optionKey]))
			: selectedAnswers.filter((answer) => answer !== optionKey);

		setCorrectAnswer(JSON.stringify(nextAnswers));

		setErrors((previous) => ({
			...previous,
			correctAnswer: "",
		}));
	};

	/* -------------------------------------------------------------------------- */
	/*                              Activate Handler                              */
	/* -------------------------------------------------------------------------- */

	const handleActivateClick = (event: React.MouseEvent<HTMLButtonElement>) => {
		if (!questions.length) {
			event.preventDefault();

			toast.error("Add at least one question before activating the assessment.", {
				toastId: "assessment-empty",
			});

			return;
		}

		if (assessment && questions.length < assessment.questionsToDisplay) {
			event.preventDefault();

			toast.error(`Add at least ${assessment.questionsToDisplay} questions before activation.`, {
				toastId: "insufficient-questions",
			});
		}
	};

	/* -------------------------------------------------------------------------- */
	/*                                  Loading                                   */
	/* -------------------------------------------------------------------------- */

	if (assessmentIsPending) {
		return (
			<div className="page-wrapper">
				<div className="content">
					<div className="d-md-flex d-block align-items-center justify-content-between mb-4">
						<div className="breadcrumb-arrow">
							<h4 className="mb-1">Assessment Form Builder</h4>

							<ol className="breadcrumb m-0 py-0">
								<li className="breadcrumb-item">
									<Link to={all_routes.dashboard}>Home</Link>
								</li>

								<li className="breadcrumb-item">
									<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
								</li>

								<li className="breadcrumb-item active">Assessment Form</li>
							</ol>
						</div>
					</div>

					<div className="card shadow-sm">
						<div className="card-body text-center py-5">
							<span className="spinner-border text-primary" role="status" />

							<p className="mt-3 mb-0">Loading assessment...</p>
						</div>
					</div>
				</div>
			</div>
		);
	}

	/* -------------------------------------------------------------------------- */
	/*                                   UI                                       */
	/* -------------------------------------------------------------------------- */

	return (
		<div className="page-wrapper">
			<div className="content">
				{/* ------------------------------------------------------------------ */}
				{/* Header                                                             */}
				{/* ------------------------------------------------------------------ */}

				<div className="d-flex flex-column flex-md-row align-items-start align-items-md-center justify-content-between gap-3 mb-4">
					<div className="breadcrumb-arrow">
						<h4 className="mb-1">Assessment Form Builder</h4>

						<ol className="breadcrumb m-0 py-0">
							<li className="breadcrumb-item">
								<Link to={all_routes.dashboard}>Home</Link>
							</li>

							<li className="breadcrumb-item">
								<Link to={all_routes.assessmentSessions}>Assessment Sessions</Link>
							</li>

							<li className="breadcrumb-item active">Assessment Form</li>
						</ol>
					</div>

					<button type="button" className="btn btn-light" onClick={() => navigate(-1)}>
						<i className="ti ti-arrow-left me-2" />
						Back
					</button>
				</div>

				{/* ------------------------------------------------------------------ */}
				{/* Session Info                                                       */}
				{/* ------------------------------------------------------------------ */}

				{(sessionTitle || sessionCode) && (
					<div className="alert  bg-primary border-0 mb-4">
						<div className="d-flex align-items-center">
							<i className="ti ti-school text-light fs-24 me-3" />

							<div>
								<h6 className="mb-1 text-light">{sessionTitle ?? "Assessment Session"}</h6>

								{sessionCode && (
									<span className="small text-light">
										Session Code: <strong>{sessionCode}</strong>
									</span>
								)}
							</div>
						</div>
					</div>
				)}

				{/* ------------------------------------------------------------------ */}
				{/* Create Assessment                                                  */}
				{/* ------------------------------------------------------------------ */}

				{!hasAssessment && (
					<div className="card shadow-sm border-0">
						<div className="card-header bg-primary d-flex align-items-center justify-content-between">
							<div>
								<h5 className="mb-1 text-white">Create Assessment</h5>

								<p className="text-white mb-0 small">Configure assessment settings before adding questions.</p>
							</div>

							<i className="ti ti-clipboard-text fs-24 text-light" />
						</div>

						<div className="card-body">
							<div className="row">
								<div className="col-12 mb-3">
									<label className="form-label fw-semibold">
										Assessment Title
										<span className="text-danger ms-1">*</span>
									</label>

									<input
										type="text"
										className="form-control"
										value={title}
										placeholder="Ex: Safety Knowledge Assessment"
										onChange={(event) => setTitle(event.target.value)}
									/>
								</div>

								<div className="col-md-6 col-lg-3 mb-3">
									<label className="form-label fw-semibold">Questions to Display</label>

									<input
										type="number"
										min={1}
										className="form-control"
										value={questionsToDisplay}
										onChange={(event) => setQuestionsToDisplay(event.target.value)}
									/>
								</div>

								<div className="col-md-6 col-lg-3 mb-3">
									<label className="form-label fw-semibold">Total Marks</label>

									<input
										type="number"
										min={1}
										className="form-control"
										value={totalMarks}
										onChange={(event) => setTotalMarks(event.target.value)}
									/>
								</div>

								<div className="col-md-6 col-lg-3 mb-3">
									<label className="form-label fw-semibold">Pass Percentage</label>

									<div className="input-group">
										<input
											type="number"
											min={1}
											max={100}
											className="form-control"
											value={passPercentage}
											onChange={(event) => setPassPercentage(event.target.value)}
										/>

										<span className="input-group-text">%</span>
									</div>
								</div>

								<div className="col-md-6 col-lg-3 mb-3">
									<label className="form-label fw-semibold">Duration</label>

									<div className="input-group">
										<input
											type="number"
											min={1}
											className="form-control"
											value={durationMinutes}
											onChange={(event) => setDurationMinutes(Number(event.target.value))}
										/>

										<span className="input-group-text">Min</span>
									</div>
								</div>
							</div>
						</div>

						<div className="card-footer bg-white border-0 d-flex justify-content-end">
							<button
								type="button"
								className="btn btn-primary"
								onClick={handleCreateAssessment}
								disabled={createAssessmentMutation.isPending}
							>
								{createAssessmentMutation.isPending ? (
									<>
										<span className="spinner-border spinner-border-sm me-2" />
										Creating...
									</>
								) : (
									<>
										<i className="ti ti-device-floppy me-2" />
										Create Assessment
									</>
								)}
							</button>
						</div>
					</div>
				)}

				{/* ------------------------------------------------------------------ */}
				{/* Builder                                                            */}
				{/* ------------------------------------------------------------------ */}

				{hasAssessment && (
					<AnimatePresence mode="wait">
						<motion.div
							key="assessment-builder"
							className="row"
							initial={{
								opacity: 0,
								y: 20,
							}}
							animate={{
								opacity: 1,
								y: 0,
							}}
							transition={{
								duration: 0.35,
							}}
						>
							{/* ---------------------------------------------------------- */}
							{/* Left Panel                                                 */}
							{/* ---------------------------------------------------------- */}

							<div className="col-lg-4">
								<div
									className="card shadow-sm border-0 sticky-top"
									style={{
										top: "90px",
										zIndex: 1,
									}}
								>
									<div className="card-header bg-white py-3">
										<div className="d-flex align-items-center">
											<i className="ti ti-help-square-rounded text-primary fs-22 me-2" />

											<div>
												<h5 className="mb-0 fw-semibold">
													{editingQuestionId !== null ? "Edit Question" : "Add New Question"}
												</h5>

												<small className="text-muted">Build assessment questions and answers.</small>
											</div>
										</div>
									</div>

									<div className="card-body">
										{isLocked && (
											<div className="alert alert-warning">
												<i className="ti ti-lock me-2" />
												Questions are locked.
											</div>
										)}

										{/* Question Text */}

										<div className="mb-3">
											<label className="form-label fw-semibold">
												Question
												<span className="text-danger ms-1">*</span>
											</label>

											<textarea
												rows={4}
												className={`form-control ${errors.questionText ? "is-invalid" : ""}`}
												placeholder="Enter question text"
												value={questionText}
												disabled={isLocked}
												onChange={(event) => {
													setQuestionText(event.target.value);

													setErrors((previous) => ({
														...previous,
														questionText: "",
													}));
												}}
											/>

											<div className="invalid-feedback">{errors.questionText}</div>
										</div>

										{/* Question Type */}

										<div className="mb-3">
											<label className="form-label fw-semibold">Question Type</label>

											<select
												className="form-select"
												value={questionType}
												disabled={isLocked}
												onChange={(event) => handleQuestionTypeChange(event.target.value as QuestionType)}
											>
												{QUESTION_TYPE_OPTIONS.map((option) => (
													<option key={option.value} value={option.value}>
														{option.label}
													</option>
												))}
											</select>
										</div>

										{/* Difficulty */}

										<div className="mb-3">
											<label className="form-label fw-semibold">Difficulty Level</label>

											<select
												className="form-select"
												value={difficultyLevel}
												disabled={isLocked}
												onChange={(event) => setDifficultyLevel(event.target.value as DifficultyLevel)}
											>
												{DIFFICULTY_OPTIONS.map((option) => (
													<option key={option.value} value={option.value}>
														{option.label}
													</option>
												))}
											</select>
										</div>

										{/* Marks */}

										<div className="mb-3">
											<label className="form-label fw-semibold">
												Marks
												<span className="text-danger ms-1">*</span>
											</label>

											<input
												type="number"
												className={`form-control ${errors.marks ? "is-invalid" : ""}`}
												value={marks}
												disabled={isLocked}
												onChange={(event) => {
													setMarks(event.target.value);

													setErrors((previous) => ({
														...previous,
														marks: "",
													}));
												}}
											/>

											<div className="invalid-feedback">{errors.marks}</div>
										</div>

										{/* Options */}

										<AnimatePresence initial={false}>
											{hasOptionField && (
												<motion.div
													initial={{
														opacity: 0,
														height: 0,
													}}
													animate={{
														opacity: 1,
														height: "auto",
													}}
													exit={{
														opacity: 0,
														height: 0,
													}}
													style={{
														overflow: "hidden",
													}}
												>
													<div className="mb-4">
														<div className="d-flex justify-content-between mb-2">
															<label className="form-label fw-semibold mb-0">
																Options
																<span className="text-danger ms-1">*</span>
															</label>

															{options.length > 0 && (
																<span className="badge bg-primary-subtle text-primary">{options.length} Options</span>
															)}
														</div>

														<div className="d-flex gap-2">
															<input
																type="text"
																className={`form-control ${errors.options ? "is-invalid" : ""}`}
																placeholder="Enter option"
																value={optionInput}
																disabled={isLocked}
																onChange={(event) => {
																	setOptionInput(event.target.value);

																	setErrors((previous) => ({
																		...previous,
																		options: "",
																	}));
																}}
																onKeyDown={handleOptionKeyDown}
															/>

															<button
																type="button"
																className="btn btn-primary flex-shrink-0"
																onClick={handleAddOption}
																disabled={isLocked}
															>
																<i className="ti ti-plus me-1" />
																Add
															</button>
														</div>

														{errors.options && <div className="text-danger small mt-1">{errors.options}</div>}

														<div className="d-flex flex-column gap-2 mt-3">
															<AnimatePresence mode="popLayout">
																{options.map((option, index) => (
																	<motion.div
																		key={`${option}-${index}`}
																		layout
																		initial={{
																			opacity: 0,
																			x: -10,
																		}}
																		animate={{
																			opacity: 1,
																			x: 0,
																		}}
																		exit={{
																			opacity: 0,
																			x: 10,
																		}}
																		className="d-flex align-items-center justify-content-between border rounded-3 p-2"
																	>
																		<div className="d-flex align-items-center gap-2 overflow-hidden">
																			<span className="badge bg-primary-subtle text-primary">
																				{getOptionKey(index)}
																			</span>

																			<span className="text-truncate">{option}</span>
																		</div>

																		<button
																			type="button"
																			className="btn btn-outline-danger"
																			disabled={isLocked}
																			onClick={() => handleRemoveOption(index)}
																		>
																			<i className="ti ti-trash" />
																		</button>
																	</motion.div>
																))}
															</AnimatePresence>
														</div>
													</div>
												</motion.div>
											)}
										</AnimatePresence>

										{/* Correct Answer */}

										<div className="mb-3">
											<label className="form-label fw-semibold">
												Correct Answer
												<span className="text-danger ms-1">*</span>
											</label>

											{questionType === "SINGLE_CHOICE" && (
												<select
													className={`form-select ${errors.correctAnswer ? "is-invalid" : ""}`}
													value={correctAnswer}
													disabled={isLocked || !options.length}
													onChange={(event) => {
														setCorrectAnswer(event.target.value);

														setErrors((previous) => ({
															...previous,
															correctAnswer: "",
														}));
													}}
												>
													<option value="">Select correct answer</option>

													{options.map((option, index) => (
														<option key={option} value={getOptionKey(index)}>
															{getOptionKey(index)}. {option}
														</option>
													))}
												</select>
											)}

											{questionType === "TRUE_FALSE" && (
												<select
													className={`form-select ${errors.correctAnswer ? "is-invalid" : ""}`}
													value={correctAnswer}
													disabled={isLocked}
													onChange={(event) => {
														setCorrectAnswer(event.target.value);

														setErrors((previous) => ({
															...previous,
															correctAnswer: "",
														}));
													}}
												>
													<option value="">Select answer</option>

													<option value="Yes">Yes</option>

													<option value="No">No</option>
												</select>
											)}

											{questionType === "MULTIPLE_CHOICE" && (
												<div className="border rounded-3 p-3">
													{options.length ? (
														options.map((option, index) => {
															const optionKey = getOptionKey(index);

															const checked = parseMultipleCorrectAnswer(correctAnswer).includes(optionKey);

															return (
																<div className="form-check mb-2" key={option}>
																	<input
																		id={`correct-${index}`}
																		type="checkbox"
																		className="form-check-input"
																		checked={checked}
																		disabled={isLocked}
																		onChange={(event) => handleMultipleCorrectAnswer(index, event.target.checked)}
																	/>

																	<label htmlFor={`correct-${index}`} className="form-check-label">
																		{optionKey}. {option}
																	</label>
																</div>
															);
														})
													) : (
														<p className="text-muted small mb-0">Add options first.</p>
													)}
												</div>
											)}

											{isShortAnswer && (
												<input
													type="text"
													className={`form-control ${errors.correctAnswer ? "is-invalid" : ""}`}
													placeholder="Enter expected answer"
													value={correctAnswer}
													disabled={isLocked}
													onChange={(event) => {
														setCorrectAnswer(event.target.value);

														setErrors((previous) => ({
															...previous,
															correctAnswer: "",
														}));
													}}
												/>
											)}

											{errors.correctAnswer && <div className="text-danger small mt-1">{errors.correctAnswer}</div>}
										</div>

										{/* Mandatory */}

										<div className="form-check form-switch mb-4">
											<input
												id="mandatory-question-switch"
												type="checkbox"
												className="form-check-input"
												checked={isMandatory}
												disabled={isLocked}
												onChange={(event) => setIsMandatory(event.target.checked)}
											/>

											<label htmlFor="mandatory-question-switch" className="form-check-label fw-medium">
												Mandatory Question
											</label>
										</div>

										{/* Submit */}

										<div className="d-grid gap-2">
											<button
												type="button"
												className="btn btn-primary"
												onClick={handleSubmitQuestion}
												disabled={isLocked || addQuestionMutation.isPending || updateQuestionMutation.isPending}
											>
												{addQuestionMutation.isPending || updateQuestionMutation.isPending ? (
													<>
														<span className="spinner-border spinner-border-sm me-2" />
														Saving...
													</>
												) : editingQuestionId !== null ? (
													<>
														<i className="ti ti-edit me-2" />
														Update Question
													</>
												) : (
													<>
														<i className="ti ti-plus me-2" />
														Add Question
													</>
												)}
											</button>

											{editingQuestionId !== null && (
												<button type="button" className="btn btn-light" onClick={resetQuestionForm}>
													Cancel Edit
												</button>
											)}
										</div>
									</div>
								</div>
							</div>

							{/* ---------------------------------------------------------- */}
							{/* Right Panel                                                */}
							{/* ---------------------------------------------------------- */}

							<div className="col-lg-8">
								<div className="card shadow-sm border-0">
									<div className="card-header bg-white">
										<div className="d-flex flex-column flex-md-row justify-content-between align-items-md-center gap-3">
											<div>
												<h4 className="mb-1 fw-semibold">{assessment?.title}</h4>

												<div className="d-flex flex-wrap align-items-center gap-2 mt-3">
													<span className="badge badge-soft-primary">
														<i className="ti ti-list-details me-1" />
														{questions.length} Questions
													</span>

													<span className="badge badge-soft-success">
														<i className="ti ti-trophy me-1" />
														{calculatedMarks} Marks Added
													</span>

													<span
														className={`badge ${
															assessment?.assessmentStatus === "ACTIVE" ? "badge-soft-success" : "badge-soft-warning"
														}`}
													>
														{assessment?.assessmentStatus}
													</span>
												</div>
											</div>
											<div className="d-flex align-items-center gap-2">
												{assessment?.assessmentStatus === "ACTIVE" && (
													<a
														href={`/session/${sessionId}/assessment/test`}
														type="button"
														target="_blank"
														className="btn btn-primary"
														// onClick={() => navigate(`/session/${sessionId}/assessment/test`)}
													>
														<i className="ti ti-player-play me-2" />
														Start Assessment
													</a>
												)}

												<button
													type="button"
													className={assessment?.assessmentStatus === "ACTIVE" ? "btn btn-success" : "btn btn-primary"}
													data-bs-toggle={assessment?.assessmentStatus === "DRAFT" ? "modal" : undefined}
													data-bs-target={assessment?.assessmentStatus === "DRAFT" ? "#activateModal" : undefined}
													onClick={assessment?.assessmentStatus === "DRAFT" ? handleActivateClick : undefined}
													disabled={activateAssessmentMutation.isPending || assessment?.assessmentStatus === "ACTIVE"}
												>
													{assessment?.assessmentStatus === "ACTIVE" ? (
														<>
															<i className="ti ti-circle-check me-2" />
															Active
														</>
													) : (
														<>
															<i className="ti ti-player-play me-2" />
															Activate
														</>
													)}
												</button>
											</div>
										</div>
									</div>

									{/* Assessment Summary */}

									<div className="card-body border-bottom">
										<div className="row g-3">
											<div className="col-6 col-md-3">
												<div className="border rounded-3 p-3 text-center h-100">
													<i className="ti ti-help-circle text-primary fs-24" />

													<h5 className="mt-2 mb-1">{assessment?.questionsToDisplay}</h5>

													<small className="text-muted">To Display</small>
												</div>
											</div>

											<div className="col-6 col-md-3">
												<div className="border rounded-3 p-3 text-center h-100">
													<i className="ti ti-trophy text-warning fs-24" />

													<h5 className="mt-2 mb-1">{assessment?.totalMarks}</h5>

													<small className="text-muted">Total Marks</small>
												</div>
											</div>

											<div className="col-6 col-md-3">
												<div className="border rounded-3 p-3 text-center h-100">
													<i className="ti ti-percentage text-success fs-24" />

													<h5 className="mt-2 mb-1">{assessment?.passPercentage}%</h5>

													<small className="text-muted">Pass Mark</small>
												</div>
											</div>

											<div className="col-6 col-md-3">
												<div className="border rounded-3 p-3 text-center h-100">
													<i className="ti ti-clock text-info fs-24" />

													<h5 className="mt-2 mb-1">{assessment?.durationMinutes}</h5>

													<small className="text-muted">Minutes</small>
												</div>
											</div>
										</div>
									</div>

									{/* Questions Preview */}

									<div className="card-body bg-light">
										{questionsIsPending ? (
											<div className="text-center py-5">
												<span className="spinner-border text-primary" />

												<p className="mt-3 mb-0">Loading questions...</p>
											</div>
										) : questions.length ? (
											<div className="d-flex flex-column gap-3">
												{questions.map((question, index) => {
													const questionOptions = getQuestionOptions(question);

													return (
														<motion.div key={question.id} layout className="bg-white border rounded-3 p-4">
															<div className="d-flex justify-content-between align-items-start gap-3 mb-3">
																<div className="d-flex align-items-start gap-3">
																	<div
																		className="bg-primary-subtle text-primary rounded-circle d-flex align-items-center justify-content-center flex-shrink-0 fw-semibold"
																		style={{
																			width: "38px",
																			height: "38px",
																		}}
																	>
																		{index + 1}
																	</div>

																	<div>
																		<h6 className="mb-2 fw-semibold">
																			{question.questionText}

																			{question.isMandatory && <span className="text-danger ms-1">*</span>}
																		</h6>

																		<div className="d-flex flex-wrap gap-2">
																			<span className="badge badge-soft-primary">{question.questionType}</span>

																			<span
																				className={`badge ${
																					question.difficultyLevel === "EASY"
																						? "badge-soft-success"
																						: question.difficultyLevel === "HARD"
																							? "badge-soft-danger"
																							: "badge-soft-warning"
																				}`}
																			>
																				{question.difficultyLevel}
																			</span>

																			<span className="badge badge-outline-purple">{question.marks} Marks</span>
																		</div>
																	</div>
																</div>

																<div className="d-flex gap-2 flex-shrink-0">
																	<button
																		type="button"
																		className="btn btn-outline-primary"
																		disabled={isLocked}
																		onClick={() => handleEditQuestion(question)}
																	>
																		<i className="ti ti-edit" />
																	</button>

																	<button
																		type="button"
																		className="btn btn-outline-danger"
																		disabled={isLocked || deleteQuestionMutation.isPending}
																		onClick={() => deleteQuestionMutation.mutate(question.id)}
																	>
																		<i className="ti ti-trash" />
																	</button>
																</div>
															</div>

															{/* Options Preview */}

															{["SINGLE_CHOICE", "MULTIPLE_CHOICE"].includes(question.questionType) && (
																<div className="ms-md-5 ps-md-2">
																	{questionOptions.map((option, optionIndex) => {
																		const optionKey = getOptionKey(optionIndex);

																		const multipleAnswers = parseMultipleCorrectAnswer(question.correctAnswer);

																		const isCorrect =
																			question.questionType === "SINGLE_CHOICE"
																				? question.correctAnswer === optionKey
																				: multipleAnswers.includes(optionKey);

																		return (
																			<div
																				key={`${option}-${optionIndex}`}
																				className={`border rounded-3 p-2 mb-2 ${
																					isCorrect ? "border-success bg-success-subtle" : ""
																				}`}
																			>
																				<div className="d-flex align-items-center gap-2">
																					<span className="fw-semibold">{optionKey}.</span>

																					<span>{option}</span>

																					{isCorrect && (
																						<i className="ti ti-circle-check-filled text-success ms-auto" />
																					)}
																				</div>
																			</div>
																		);
																	})}
																</div>
															)}

															{/* True False Preview */}

															{question.questionType === "TRUE_FALSE" && (
																<div className="ms-md-5 ps-md-2 d-flex gap-2">
																	{["Yes", "No"].map((answer) => (
																		<div
																			key={answer}
																			className={`border rounded-3 px-3 py-2 ${
																				question.correctAnswer === answer ? "border-success bg-success-subtle" : ""
																			}`}
																		>
																			{answer}

																			{question.correctAnswer === answer && (
																				<i className="ti ti-check text-success ms-2" />
																			)}
																		</div>
																	))}
																</div>
															)}

															{/* Short Answer Preview */}

															{question.questionType === "SHORT_ANSWER" && (
																<div className="ms-md-5 ps-md-2">
																	<div className="alert alert-success mb-0">
																		<i className="ti ti-check me-2" />
																		<strong>Expected Answer:</strong> {question.correctAnswer}
																	</div>
																</div>
															)}
														</motion.div>
													);
												})}
											</div>
										) : (
											<div className="bg-white border rounded-3 text-center py-5">
												<i className="ti ti-help-square-rounded fs-48 text-muted" />

												<h5 className="mt-3">No Questions Added</h5>

												<p className="text-muted mb-0">Add your first assessment question from the left panel.</p>
											</div>
										)}
									</div>
								</div>
							</div>
						</motion.div>
					</AnimatePresence>
				)}

				{/* ------------------------------------------------------------------ */}
				{/* Activate Modal                                                     */}
				{/* ------------------------------------------------------------------ */}

				<div
					className="modal fade"
					id="activateModal"
					tabIndex={-1}
					aria-labelledby="activateModalLabel"
					aria-hidden="true"
				>
					<div className="modal-dialog modal-dialog-centered">
						<div className="modal-content">
							<div className="modal-header bg-primary text-white">
								<h5 className="modal-title text-white" id="activateModalLabel">
									Activate Assessment
								</h5>

								<button type="button" className="btn-close" data-bs-dismiss="modal" />
							</div>

							<div className="modal-body">
								<p className="mb-3">Are you sure you want to activate this assessment?</p>

								<div className="alert alert-warning mb-3">
									<i className="ti ti-alert-triangle me-2" />
									After activation, questions are permanently locked and cannot be edited or deleted.
								</div>

								<div className="alert alert-info mb-0">
									<i className="ti ti-mail-forward me-2" />
									Assessment links will be generated for eligible students after attendance validation.
								</div>
							</div>

							<div className="modal-footer border-0">
								<button type="button" className="btn btn-light" data-bs-dismiss="modal">
									Cancel
								</button>

								<button
									type="button"
									className="btn btn-success"
									onClick={() => activateAssessmentMutation.mutate()}
									disabled={activateAssessmentMutation.isPending}
								>
									{activateAssessmentMutation.isPending ? (
										<>
											<span className="spinner-border spinner-border-sm me-2" />
											Activating...
										</>
									) : (
										<>
											<i className="ti ti-player-play me-2" />
											Activate Assessment
										</>
									)}
								</button>
							</div>
						</div>
					</div>
				</div>
			</div>
		</div>
	);
};

export default AssesmentFormBuilder;

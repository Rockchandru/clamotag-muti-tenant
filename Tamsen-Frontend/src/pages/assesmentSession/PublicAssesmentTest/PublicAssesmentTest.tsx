/* =============================================================================
   PublicAssessmentTest.tsx
   =============================================================================
   Description:
   Public Assessment Test Page

   Flow
   ----
   Session Id
        ↓
   GET Assessment By Session
        ↓
   GET Questions
        ↓
   Start Timer
        ↓
   Student Answers
        ↓
   Submit Assessment

   Tech Stack
   ----------
   React 19
   TypeScript
   React Query
   Motion
   Bootstrap 5
============================================================================= */

import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useMutation, useQuery } from "@tanstack/react-query";
import { AnimatePresence, motion } from "motion/react";
import axios from "axios";
import { toast } from "react-toastify";

/* =============================================================================
    API
============================================================================= */

import apiClient from "../../../api";

/* =============================================================================
    Types
============================================================================= */

type QuestionType =
    | "SINGLE_CHOICE"
    | "MULTIPLE_CHOICE"
    | "TRUE_FALSE"
    | "SHORT_ANSWER";

interface AssessmentResponse {
    success: boolean;
    message: string;
    data: Assessment;
}

interface QuestionsResponse {
    success: boolean;
    message: string;
    data: AssessmentQuestion[];
}

interface Assessment {
    id: number;
    title: string;
    totalQuestions: number;
    questionsToDisplay: number;
    totalMarks: number;
    passPercentage: number;
    durationMinutes: number;
    assessmentStatus: string;
    secureToken: string;
    questionsLocked: boolean;
    activatedAt: string;
    sessionId: number;
    sessionCode: string;
    sessionName: string;
    sessionLocation: string;
    sessionDate: string;
    /* Extra fields from actual API response */
    createdAt: string;
    updatedAt: string;
    createdBy: string;
    version: number;
    isCurrentVersion: boolean;
}

interface AssessmentQuestion {
    id: number;
    questionText: string;
    questionType: QuestionType;
    optionsJson: string;
    correctAnswer: string;
    marks: number;
    difficultyLevel: string;
    displayOrder: number;
    isMandatory: boolean;
}


interface SubmitAssessmentRequest {
    assessmentId: number;
    secureToken: string;
    timeTakenSeconds: number;
    answers: Record<number, string | string[]>;
}

interface SubmitAssessmentResponse {
    success: boolean;
    message: string;
    data: {
        score: number;
        percentage: number;
        result: string;
    };
}

/* =============================================================================
    Constants
============================================================================= */

const QUESTION_COLORS = {
    NOT_VISITED: "secondary",
    VISITED: "warning",
    ANSWERED: "success",
    CURRENT: "primary",
};

const PAGE_ANIMATION = {
    initial: {
        opacity: 0,
        y: 15,
    },
    animate: {
        opacity: 1,
        y: 0,
    },
    exit: {
        opacity: 0,
        y: -15,
    },
};

/* =============================================================================
    API Function (Outside Component)
============================================================================= */

const submitAssessment = async (payload: SubmitAssessmentRequest) => {
    const response = await apiClient.post<SubmitAssessmentResponse>(
        "/assessments/submit",
        payload
    );
    return response.data;
};

/* =============================================================================
    Component
============================================================================= */

const PublicAssesmentTest = () => {
    /* =========================================================================
       Router
    ========================================================================= */

    const navigate = useNavigate();
    const { id } = useParams();
    const sessionId = Number(id);

    /* =========================================================================
       States
    ========================================================================= */

    const [assessment, setAssessment] = useState<Assessment | null>(null);
    const [questions, setQuestions] = useState<AssessmentQuestion[]>([]);
    const [currentQuestionIndex, setCurrentQuestionIndex] = useState(0);
    const [answers, setAnswers] = useState<Record<number, string | string[]>>({});
    const [visitedQuestions, setVisitedQuestions] = useState<number[]>([]);
    const [remainingSeconds, setRemainingSeconds] = useState(0);
    const [, setIsFullscreen] = useState(false);
    const [isSubmitting, setIsSubmitting] = useState(false);
    const [showSubmitModal, setShowSubmitModal] = useState(false);
    const [tabSwitchCount, setTabSwitchCount] = useState(0);
    const [showWarning, setShowWarning] = useState(false);
    const [warningMessage, setWarningMessage] = useState("");
    const [, setIsWindowFocused] = useState(true);

    const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

    /* =========================================================================
       Derived
    ========================================================================= */

    const currentQuestion = questions[currentQuestionIndex];

    const progressPercentage = useMemo(() => {
        if (!questions.length) return 0;
        return (Object.keys(answers).length / questions.length) * 100;
    }, [answers, questions]);

    const formattedTime = useMemo(() => {
        const minutes = Math.floor(remainingSeconds / 60);
        const seconds = remainingSeconds % 60;
        return `${minutes.toString().padStart(2, "0")}:${seconds.toString().padStart(2, "0")}`;
    }, [remainingSeconds]);

    /* =========================================================================
       API Functions
    ========================================================================= */

    const getAssessment = async () => {
        const response = await apiClient.get<AssessmentResponse>(
            `/assessments/session/${sessionId}`
        );
        return response.data.data;
    };

    const getQuestions = async (assessmentId: number) => {
        const response = await apiClient.get<QuestionsResponse>(
            `/assessments/${assessmentId}/questions`
        );
        return response.data.data;
    };

    /* =========================================================================
       Queries
    ========================================================================= */

    const assessmentQuery = useQuery({
        queryKey: ["public-assessment", sessionId],
        queryFn: getAssessment,
        enabled: !!sessionId,
        staleTime: 0,
    });

    const questionsQuery = useQuery({
        queryKey: ["public-questions", assessmentQuery.data?.id],
        queryFn: () => getQuestions(assessmentQuery.data!.id),
        enabled: !!assessmentQuery.data,
        staleTime: 0,
    });

    /* =========================================================================
       Submit Mutation
    ========================================================================= */

    const submitMutation = useMutation({
        mutationFn: submitAssessment,
        onSuccess: (response) => {
            toast.success(response.message);
            setShowSubmitModal(false);
            setIsSubmitting(false);
            navigate("/assessment/success", {
                state: response.data,
            });
        },
        onError: (error) => {
            setIsSubmitting(false);
            if (axios.isAxiosError(error)) {
                toast.error(
                    error.response?.data?.message ?? "Assessment submission failed."
                );
                return;
            }
            toast.error("Something went wrong.");
        },
    });

    /* =========================================================================
       Sync Assessment
    ========================================================================= */

    useEffect(() => {
        if (!assessmentQuery.data) return;
        setAssessment(assessmentQuery.data);
        setRemainingSeconds(assessmentQuery.data.durationMinutes * 60);
    }, [assessmentQuery.data]);

    /* =========================================================================
       Sync Questions
    ========================================================================= */

    useEffect(() => {
        if (!questionsQuery.data) return;

        /*
           IMPORTANT
           Current backend returns correctAnswer.
           Hide it from frontend state.
        */

        const sanitizedQuestions = questionsQuery.data.map((question) => ({
            ...question,
            correctAnswer: "",
        }));

        setQuestions(sanitizedQuestions);
    }, [questionsQuery.data]);

    /* =========================================================================
       Timer Effect
    ========================================================================= */

    useEffect(() => {
        if (questions.length === 0) return;

        if (remainingSeconds <= 0) {
            submitMutation.mutate(
                {
                    assessmentId: assessment!.id,
                    secureToken: assessment!.secureToken,
                    timeTakenSeconds: (assessment?.durationMinutes ?? 0) * 60,
                    answers,
                },
                {
                    onSuccess: () => {
                        toast.error("Time's up! Assessment auto-submitted.");
                    },
                }
            );
            return;
        }

        timerRef.current = setInterval(() => {
            setRemainingSeconds((prev) => {
                if (prev <= 1) {
                    if (timerRef.current) clearInterval(timerRef.current);
                    return 0;
                }
                return prev - 1;
            });
        }, 1000);

        return () => {
            if (timerRef.current) clearInterval(timerRef.current);
        };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [questions.length, remainingSeconds === 0]);

    /* =========================================================================
       Question Navigation Handlers
    ========================================================================= */

    const markAsVisited = (index: number) => {
        if (!visitedQuestions.includes(questions[index].id)) {
            setVisitedQuestions((prev) => [...prev, questions[index].id]);
        }
    };

    const handleSelectAnswer = (questionId: number, answer: string | string[]) => {
        setAnswers((prev) => ({
            ...prev,
            [questionId]: answer,
        }));
    };

    const handleNextQuestion = () => {
        if (currentQuestionIndex < questions.length - 1) {
            const nextIndex = currentQuestionIndex + 1;
            setCurrentQuestionIndex(nextIndex);
            markAsVisited(nextIndex);
        }
    };

    const handlePreviousQuestion = () => {
        if (currentQuestionIndex > 0) {
            const prevIndex = currentQuestionIndex - 1;
            setCurrentQuestionIndex(prevIndex);
            markAsVisited(prevIndex);
        }
    };

    const jumpQuestion = (index: number) => {
        setCurrentQuestionIndex(index);
        markAsVisited(index);
    };

    const getQuestionStatus = (question: AssessmentQuestion, index: number): string => {
        if (index === currentQuestionIndex) return QUESTION_COLORS.CURRENT;
        if (answers[question.id] !== undefined) return QUESTION_COLORS.ANSWERED;
        if (visitedQuestions.includes(question.id)) return QUESTION_COLORS.VISITED;
        return QUESTION_COLORS.NOT_VISITED;
    };

    /* =========================================================================
       Fullscreen
    ========================================================================= */

    const enterFullscreen = async () => {
        try {
            await document.documentElement.requestFullscreen();
            setIsFullscreen(true);
        } catch {
            toast.warning("Please allow fullscreen mode.");
        }
    };

    /* =========================================================================
       Start Exam
    ========================================================================= */


    /* =========================================================================
       Submit Handlers
    ========================================================================= */

    const buildPayload = (): SubmitAssessmentRequest => {
        const totalDuration = (assessment?.durationMinutes ?? 0) * 60;
        const timeTaken = totalDuration - remainingSeconds;

        return {
            assessmentId: assessment!.id,
            secureToken: assessment!.secureToken,
            timeTakenSeconds: timeTaken,
            answers,
        };
    };

    const handleSubmitAssessment = async () => {
        if (!assessment) return;
        setIsSubmitting(true);
        submitMutation.mutate(buildPayload());
    };

    const handleAutoSubmit = async () => {
        if (!assessment) return;
        if (submitMutation.isPending) return;
        setIsSubmitting(true);
        submitMutation.mutate(buildPayload());
    };

    /* =========================================================================
       Security - Visibility Change
    ========================================================================= */

    useEffect(() => {
        const handleVisibility = () => {
            if (document.hidden) {
                setIsWindowFocused(false);
                setTabSwitchCount((prev) => prev + 1);
                setWarningMessage("You switched browser tabs.");
                setShowWarning(true);
                return;
            }
            setIsWindowFocused(true);
        };

        document.addEventListener("visibilitychange", handleVisibility);
        return () => {
            document.removeEventListener("visibilitychange", handleVisibility);
        };
    }, []);

    /* =========================================================================
       Security - Window Blur
    ========================================================================= */

    useEffect(() => {
        const handleBlur = () => {
            setTabSwitchCount((prev) => prev + 1);
            setShowWarning(true);
            setWarningMessage("Assessment window lost focus.");
        };

        window.addEventListener("blur", handleBlur);
        return () => {
            window.removeEventListener("blur", handleBlur);
        };
    }, []);

    /* =========================================================================
       Security - Disable Select
    ========================================================================= */

    useEffect(() => {
        document.body.style.userSelect = "none";
        return () => {
            document.body.style.userSelect = "";
        };
    }, []);

    /* =========================================================================
       Security - Disable Drag
    ========================================================================= */

    useEffect(() => {
        const preventDrag = (event: DragEvent) => {
            event.preventDefault();
        };

        document.addEventListener("dragstart", preventDrag);
        return () => {
            document.removeEventListener("dragstart", preventDrag);
        };
    }, []);

    /* =========================================================================
       Security - Disable Print
    ========================================================================= */

    useEffect(() => {
        const handlePrint = (event: KeyboardEvent) => {
            if (event.ctrlKey && event.key.toLowerCase() === "p") {
                event.preventDefault();
                toast.warning("Printing is disabled.");
            }
        };

        window.addEventListener("keydown", handlePrint);
        return () => {
            window.removeEventListener("keydown", handlePrint);
        };
    }, []);

    /* =========================================================================
       Security - Disable Save
    ========================================================================= */

    useEffect(() => {
        const disableSave = (event: KeyboardEvent) => {
            if (event.ctrlKey && event.key.toLowerCase() === "s") {
                event.preventDefault();
                toast.warning("Saving is disabled.");
            }
        };

        window.addEventListener("keydown", disableSave);
        return () => {
            window.removeEventListener("keydown", disableSave);
        };
    }, []);

    /* =========================================================================
       Security - Disable View Source
    ========================================================================= */

    useEffect(() => {
        const disableViewSource = (event: KeyboardEvent) => {
            if (event.ctrlKey && event.key.toLowerCase() === "u") {
                event.preventDefault();
                toast.warning("Action blocked.");
            }
        };

        window.addEventListener("keydown", disableViewSource);
        return () => {
            window.removeEventListener("keydown", disableViewSource);
        };
    }, []);

    /* =========================================================================
       Security - Fullscreen Exit Detection
    ========================================================================= */

    useEffect(() => {
        const handleFullscreen = () => {
            if (!document.fullscreenElement) {
                setShowWarning(true);
                setWarningMessage("You exited fullscreen mode.");
                setIsFullscreen(false);
            } else {
                setIsFullscreen(true);
            }
        };

        document.addEventListener("fullscreenchange", handleFullscreen);
        return () => {
            document.removeEventListener("fullscreenchange", handleFullscreen);
        };
    }, []);

    /* =========================================================================
       Security - Auto Submit After Multiple Violations
    ========================================================================= */

    useEffect(() => {
        if (tabSwitchCount >= 5) {
            toast.error("Assessment automatically submitted due to violations.", {
                toastId: "auto-submit-violation",
            });
            handleAutoSubmit();
        }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [tabSwitchCount]);

    /* =========================================================================
       Render
    ========================================================================= */

    return (
        <div className="container mt-3">
            <div className="content">
                {/* ===========================================================
                    Loading
                =========================================================== */}

                {assessmentQuery.isPending || questionsQuery.isPending ? (
                    <div
                        className="d-flex align-items-center justify-content-center"
                        style={{ minHeight: "70vh" }}
                    >
                        <div className="text-center">
                            <div className="spinner-border text-primary" role="status" />
                            <h5 className="mt-3">Loading Assessment...</h5>
                        </div>
                    </div>
                ) : (
                    <motion.div
                        initial="initial"
                        animate="animate"
                        exit="exit"
                        variants={PAGE_ANIMATION}
                    >
                        {/* ===================================================
                            Header
                        =================================================== */}

                        <div className="card border-0 shadow-sm mb-4">
                            <div className="card-body">
                                <div className="row align-items-center">
                                    <div className="col-lg-8">
                                        <h3 className="fw-bold mb-1">{assessment?.title}</h3>
                                        <p className="text-muted mb-0">
                                            Session : {assessment?.sessionName}
                                        </p>
                                    </div>
                                    <div className="col-lg-4 text-lg-end mt-3 mt-lg-0">
                                        <div className="d-flex justify-content-lg-end gap-2 flex-wrap">
                                            <span className="badge badge-soft-primary">
                                                {assessment?.totalQuestions} Questions
                                            </span>
                                            <span className="badge badge-soft-success">
                                                {assessment?.totalMarks} Marks
                                            </span>
                                            <span className="badge badge-soft-warning">
                                                Pass {assessment?.passPercentage}%
                                            </span>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>

                        {/* ===================================================
                            Top Cards
                        =================================================== */}

                        <div className="row mb-4">
                            <div className="col-md-4">
                                <div className="card border-0 shadow-sm">
                                    <div className="card-body text-center">
                                        <i className="ti ti-clock fs-1 text-danger" />
                                        <h2 className="mt-3">{formattedTime}</h2>
                                        <p className="mb-0 text-muted">Time Remaining</p>
                                    </div>
                                </div>
                            </div>
                            <div className="col-md-4">
                                <div className="card border-0 shadow-sm">
                                    <div className="card-body text-center">
                                        <i className="ti ti-help fs-1 text-primary" />
                                        <h2 className="mt-3">
                                            {currentQuestionIndex + 1} / {questions.length}
                                        </h2>
                                        <p className="mb-0">Current Question</p>
                                    </div>
                                </div>
                            </div>
                            <div className="col-md-4">
                                <div className="card border-0 shadow-sm">
                                    <div className="card-body text-center">
                                        <i className="ti ti-chart-bar fs-1 text-success" />
                                        <h2 className="mt-3">{progressPercentage.toFixed(0)}%</h2>
                                        <p className="mb-0">Completed</p>
                                    </div>
                                </div>
                            </div>
                        </div>

                        {/* ===================================================
                            Progress
                        =================================================== */}

                        <div className="card shadow-sm border-0 mb-4">
                            <div className="card-body">
                                <div className="d-flex justify-content-between mb-2">
                                    <span>Progress</span>
                                    <span>
                                        {Object.keys(answers).length} / {questions.length}
                                    </span>
                                </div>
                                <div className="progress">
                                    <div
                                        className="progress-bar"
                                        style={{ width: `${progressPercentage}%` }}
                                    />
                                </div>
                            </div>
                        </div>

                        <div className="row">
                            {/* ===============================================
                                Question Area
                            =============================================== */}

                            <div className="col-lg-9">
                                <AnimatePresence mode="wait">
                                    <motion.div
                                        key={currentQuestion?.id}
                                        initial={{ opacity: 0, x: 40 }}
                                        animate={{ opacity: 1, x: 0 }}
                                        exit={{ opacity: 0, x: -40 }}
                                        transition={{ duration: 0.25 }}
                                    >
                                        <div className="card border-0 shadow-sm">
                                            <div className="card-header bg-white">
                                                <h5 className="mb-0">
                                                    Question {currentQuestionIndex + 1}
                                                </h5>
                                            </div>
                                            <div className="card-body">
                                                <h4 className="fw-semibold mb-4">
                                                    {currentQuestion?.questionText}
                                                </h4>

                                                {/* ===================================================
                                                    Single Choice
                                                =================================================== */}

                                                {currentQuestion?.questionType === "SINGLE_CHOICE" && (
                                                    <div className="d-flex flex-column gap-3">
                                                        {JSON.parse(currentQuestion.optionsJson).map(
                                                            (option: string, index: number) => {
                                                                const optionKey = String.fromCharCode(65 + index);
                                                                return (
                                                                    <label
                                                                        key={optionKey}
                                                                        className={`border rounded-3 p-3 cursor-pointer transition ${
                                                                            answers[currentQuestion.id] === optionKey
                                                                                ? "border-primary bg-primary-subtle"
                                                                                : ""
                                                                        }`}
                                                                    >
                                                                        <div className="form-check mb-0">
                                                                            <input
                                                                                type="radio"
                                                                                className="form-check-input"
                                                                                name={`question-${currentQuestion.id}`}
                                                                                checked={
                                                                                    answers[currentQuestion.id] === optionKey
                                                                                }
                                                                                onChange={() =>
                                                                                    handleSelectAnswer(
                                                                                        currentQuestion.id,
                                                                                        optionKey
                                                                                    )
                                                                                }
                                                                            />
                                                                            <span className="ms-2 fw-semibold">
                                                                                {optionKey}.
                                                                            </span>
                                                                            <span className="ms-2">{option}</span>
                                                                        </div>
                                                                    </label>
                                                                );
                                                            }
                                                        )}
                                                    </div>
                                                )}

                                                {/* ===================================================
                                                    True / False
                                                =================================================== */}

                                                {currentQuestion?.questionType === "TRUE_FALSE" && (
                                                    <div className="row g-3">
                                                        {["Yes", "No"].map((answer) => (
                                                            <div className="col-md-6" key={answer}>
                                                                <button
                                                                    type="button"
                                                                    className={`btn w-100 ${
                                                                        answers[currentQuestion.id] === answer
                                                                            ? "btn-success"
                                                                            : "btn-outline-secondary"
                                                                    }`}
                                                                    onClick={() =>
                                                                        handleSelectAnswer(currentQuestion.id, answer)
                                                                    }
                                                                >
                                                                    {answer}
                                                                </button>
                                                            </div>
                                                        ))}
                                                    </div>
                                                )}

                                                {/* ===================================================
                                                    Short Answer
                                                =================================================== */}

                                                {currentQuestion?.questionType === "SHORT_ANSWER" && (
                                                    <textarea
                                                        className="form-control"
                                                        rows={5}
                                                        placeholder="Type your answer..."
                                                        value={
                                                            (answers[currentQuestion.id] as string) ?? ""
                                                        }
                                                        onChange={(event) =>
                                                            handleSelectAnswer(
                                                                currentQuestion.id,
                                                                event.target.value
                                                            )
                                                        }
                                                    />
                                                )}

                                                {/* ===================================================
                                                    Multiple Choice
                                                =================================================== */}

                                                {currentQuestion?.questionType === "MULTIPLE_CHOICE" && (
                                                    <div className="d-flex flex-column gap-3">
                                                        {JSON.parse(currentQuestion.optionsJson).map(
                                                            (option: string, index: number) => {
                                                                const optionKey = String.fromCharCode(65 + index);
                                                                const currentAnswers = (answers[currentQuestion.id] as string[]) ?? [];
                                                                const isSelected = currentAnswers.includes(optionKey);

                                                                return (
                                                                    <label
                                                                        key={optionKey}
                                                                        className={`border rounded-3 p-3 cursor-pointer transition ${
                                                                            isSelected
                                                                                ? "border-primary bg-primary-subtle"
                                                                                : ""
                                                                        }`}
                                                                    >
                                                                        <div className="form-check mb-0">
                                                                            <input
                                                                                type="checkbox"
                                                                                className="form-check-input"
                                                                                checked={isSelected}
                                                                                onChange={() => {
                                                                                    const newAnswers = isSelected
                                                                                        ? currentAnswers.filter((a) => a !== optionKey)
                                                                                        : [...currentAnswers, optionKey];
                                                                                    handleSelectAnswer(
                                                                                        currentQuestion.id,
                                                                                        newAnswers
                                                                                    );
                                                                                }}
                                                                            />
                                                                            <span className="ms-2 fw-semibold">
                                                                                {optionKey}.
                                                                            </span>
                                                                            <span className="ms-2">{option}</span>
                                                                        </div>
                                                                    </label>
                                                                );
                                                            }
                                                        )}
                                                    </div>
                                                )}
                                            </div>

                                            <div className="card-footer bg-white">
                                                <div className="d-flex justify-content-between">
                                                    <button
                                                        className="btn btn-outline-secondary"
                                                        onClick={handlePreviousQuestion}
                                                        disabled={currentQuestionIndex === 0}
                                                    >
                                                        <i className="ti ti-arrow-left me-2" />
                                                        Previous
                                                    </button>
                                                    <div className="d-flex gap-2">
                                                        {currentQuestionIndex < questions.length - 1 ? (
                                                            <button
                                                                className="btn btn-primary"
                                                                onClick={handleNextQuestion}
                                                            >
                                                                Next
                                                                <i className="ti ti-arrow-right ms-2" />
                                                            </button>
                                                        ) : (
                                                            <button
                                                                className="btn btn-success"
                                                                onClick={() => setShowSubmitModal(true)}
                                                            >
                                                                <i className="ti ti-send me-2" />
                                                                Submit Assessment
                                                            </button>
                                                        )}
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </motion.div>
                                </AnimatePresence>
                            </div>

                            {/* ===============================================
                                Question Navigator
                            =============================================== */}

                            <div className="col-lg-3">
                                <div className="card shadow-sm border-0 sticky-top">
                                    <div className="card-header bg-white">
                                        <h5 className="mb-0">Question Palette</h5>
                                    </div>
                                    <div className="card-body">
                                        <div
                                            className="d-grid"
                                            style={{
                                                gridTemplateColumns: "repeat(4,1fr)",
                                                gap: 10,
                                            }}
                                        >
                                            {questions.map((question, index) => (
                                                <button
                                                    key={question.id}
                                                    type="button"
                                                    className={`btn btn-sm btn-${getQuestionStatus(question, index)}`}
                                                    onClick={() => jumpQuestion(index)}
                                                >
                                                    {index + 1}
                                                </button>
                                            ))}
                                        </div>
                                        <hr />
                                        <div className="small">
                                            <div className="d-flex align-items-center mb-2">
                                                <span className="badge bg-primary me-2">&nbsp;</span>
                                                Current
                                            </div>
                                            <div className="d-flex align-items-center mb-2">
                                                <span className="badge bg-success me-2">&nbsp;</span>
                                                Answered
                                            </div>
                                            <div className="d-flex align-items-center mb-2">
                                                <span className="badge bg-warning me-2">&nbsp;</span>
                                                Visited
                                            </div>
                                            <div className="d-flex align-items-center">
                                                <span className="badge bg-secondary me-2">&nbsp;</span>
                                                Not Visited
                                            </div>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </motion.div>
                )}
            </div>

            {/* ==========================================================================
                Submit Confirmation Modal
            =========================================================================== */}

            {showSubmitModal && (
                <div
                    className="modal fade show"
                    style={{
                        display: "block",
                        background: "rgba(0,0,0,.55)",
                        backdropFilter: "blur(4px)",
                        zIndex: 1080,
                    }}
                >
                    <div className="modal-dialog modal-dialog-centered">
                        <motion.div
                            initial={{ scale: 0.85, opacity: 0 }}
                            animate={{ scale: 1, opacity: 1 }}
                            exit={{ scale: 0.85, opacity: 0 }}
                            transition={{ duration: 0.25 }}
                            className="modal-content border-0 shadow-lg"
                        >
                            <div className="modal-header">
                                <h4 className="modal-title">Submit Assessment</h4>
                            </div>
                            <div className="modal-body">
                                <div className="text-center">
                                    <div
                                        className="rounded-circle bg-warning-subtle d-inline-flex align-items-center justify-content-center mb-3"
                                        style={{ width: 70, height: 70 }}
                                    >
                                        <i className="ti ti-alert-triangle fs-1 text-warning" />
                                    </div>
                                    <h5>Are you sure?</h5>
                                    <p className="text-muted mb-4">
                                        Once submitted, you cannot modify your answers.
                                    </p>
                                </div>
                                <div className="row text-center g-3">
                                    <div className="col-4">
                                        <div className="border rounded p-3">
                                            <h3 className="text-primary mb-1">{questions.length}</h3>
                                            <small className="text-muted">Questions</small>
                                        </div>
                                    </div>
                                    <div className="col-4">
                                        <div className="border rounded p-3">
                                            <h3 className="text-success mb-1">
                                                {Object.keys(answers).length}
                                            </h3>
                                            <small className="text-muted">Answered</small>
                                        </div>
                                    </div>
                                    <div className="col-4">
                                        <div className="border rounded p-3">
                                            <h3 className="text-danger mb-1">
                                                {questions.length - Object.keys(answers).length}
                                            </h3>
                                            <small className="text-muted">Remaining</small>
                                        </div>
                                    </div>
                                </div>

                                {questions.length !== Object.keys(answers).length && (
                                    <div className="alert alert-warning mt-4">
                                        <i className="ti ti-info-circle me-2" />
                                        You still have unanswered questions.
                                    </div>
                                )}
                            </div>
                            <div className="modal-footer">
                                <button
                                    type="button"
                                    className="btn btn-light"
                                    onClick={() => setShowSubmitModal(false)}
                                    disabled={isSubmitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="button"
                                    className="btn btn-success"
                                    disabled={isSubmitting}
                                    onClick={handleSubmitAssessment}
                                >
                                    {isSubmitting ? (
                                        <>
                                            <span className="spinner-border spinner-border-sm me-2" />
                                            Submitting...
                                        </>
                                    ) : (
                                        <>
                                            <i className="ti ti-send me-2" />
                                            Submit Assessment
                                        </>
                                    )}
                                </button>
                            </div>
                        </motion.div>
                    </div>
                </div>
            )}

            {/* ==========================================================================
                Security Warning Modal
            =========================================================================== */}

            {showWarning && (
                <div
                    className="position-fixed top-0 start-0 w-100 h-100"
                    style={{
                        background: "rgba(0,0,0,.55)",
                        zIndex: 5000,
                    }}
                >
                    <div className="d-flex justify-content-center align-items-center h-100">
                        <div className="card shadow-lg border-0" style={{ maxWidth: 500 }}>
                            <div className="card-body text-center">
                                <i className="ti ti-alert-triangle text-warning fs-1" />
                                <h3 className="mt-3">Assessment Warning</h3>
                                <p className="text-muted">{warningMessage}</p>
                                <p>
                                    Violations :
                                    <strong> {tabSwitchCount} / 5</strong>
                                </p>
                                <button
                                    className="btn btn-primary"
                                    onClick={() => {
                                        setShowWarning(false);
                                        enterFullscreen();
                                    }}
                                >
                                    Return To Exam
                                </button>
                            </div>
                        </div>
                    </div>
                </div>
            )}

            {/* ==========================================================================
                Global Loading Overlay
            =========================================================================== */}

            {(submitMutation.isPending || isSubmitting) && (
                <div
                    className="position-fixed top-0 start-0 w-100 h-100"
                    style={{
                        background: "rgba(255,255,255,.75)",
                        backdropFilter: "blur(5px)",
                        zIndex: 2000,
                    }}
                >
                    <div className="d-flex justify-content-center align-items-center h-100">
                        <div className="text-center">
                            <div
                                className="spinner-border text-primary"
                                style={{ width: 60, height: 60 }}
                            />
                            <h4 className="mt-4">Submitting Assessment...</h4>
                            <p className="text-muted">Please don't close your browser.</p>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
};

export default PublicAssesmentTest;
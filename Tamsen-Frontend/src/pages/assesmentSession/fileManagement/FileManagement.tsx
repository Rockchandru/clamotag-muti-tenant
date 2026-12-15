import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import axios from "axios";
import { AnimatePresence, motion } from "framer-motion";
import React, { useEffect, useMemo, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { Link } from "react-router-dom";
import { toast, type Id } from "react-toastify";
import api from "../../../api";
import { all_routes } from "../../../routes/all_routes";

type FileDirectory = "logos" | "signatures" | "certificates" | "reports" | "templates" | "temporary";

interface ApiResponse<T> {
	success: boolean;
	message: string;
	data: T;
}

interface UploadFileResponseData {
	filePath: string;
	directory: FileDirectory;
}

interface UploadFileVariables {
	file: File;
	directory: FileDirectory;
}

interface DownloadFileVariables {
	filePath: string;
}

interface DeleteFileVariables {
	filePath: string;
}

interface FileListItem {
	filePath: string;
	fileName: string;
	sizeBytes: number;
	lastModified: string;
	viewUrl: string;
}

interface ApiErrorResponse {
	success?: boolean;
	message?: string;
}

const MAX_FILE_SIZE = 10 * 1024 * 1024;
const ALLOWED_MIME_TYPES = ["image/png", "image/jpeg", "application/pdf"];
const ALLOWED_EXTENSIONS = ["png", "jpg", "jpeg", "pdf"];

const DIRECTORY_OPTIONS: Array<{
	value: FileDirectory;
	label: string;
	description: string;
	icon: string;
}> = [
	{ value: "logos", label: "Company Logos", description: "Company logo for certificate templates", icon: "ti-photo" },
	{ value: "signatures", label: "Signatures", description: "Authorized signature images", icon: "ti-signature" },
	{ value: "templates", label: "Templates", description: "Certificate background images", icon: "ti-template" },
	{ value: "temporary", label: "Temporary", description: "Miscellaneous and temporary uploads", icon: "ti-clock" },
	{
		value: "certificates",
		label: "Certificates",
		description: "System-generated certificate files",
		icon: "ti-certificate",
	},
	{ value: "reports", label: "Reports", description: "Assessment report files", icon: "ti-report" },
];

const TOAST_IDS = {
	INVALID_TYPE: "file-management-invalid-type",
	FILE_TOO_LARGE: "file-management-file-too-large",
	EMPTY_FILE: "file-management-empty-file",
	NO_FILE: "file-management-no-file",
	UPLOAD_LOADING: "file-management-upload-loading",
	UPLOAD_SUCCESS: "file-management-upload-success",
	UPLOAD_ERROR: "file-management-upload-error",
	DOWNLOAD_LOADING: "file-management-download-loading",
	DOWNLOAD_SUCCESS: "file-management-download-success",
	DOWNLOAD_ERROR: "file-management-download-error",
	DELETE_LOADING: "file-management-delete-loading",
	DELETE_SUCCESS: "file-management-delete-success",
	DELETE_ERROR: "file-management-delete-error",
	VIEW_ERROR: "file-management-view-error",
	COPY_SUCCESS: "file-management-copy-success",
	COPY_ERROR: "file-management-copy-error",
} as const;

const getApiErrorMessage = (error: unknown, fallback = "Something went wrong. Please try again."): string => {
	if (axios.isAxiosError<ApiErrorResponse>(error)) {
		return error.response?.data?.message || error.message || fallback;
	}
	return error instanceof Error ? error.message : fallback;
};

const formatFileSize = (bytes: number): string => {
	if (bytes === 0) return "0 Bytes";
	const units = ["Bytes", "KB", "MB", "GB"];
	const index = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
	return `${(bytes / 1024 ** index).toFixed(index === 0 ? 0 : 2)} ${units[index]}`;
};

const getFileExtension = (fileName: string) => fileName.split(".").pop()?.toLowerCase() ?? "";

const getFileNameFromPath = (filePath: string) => filePath.split("/").pop() || "download";

const isImageName = (fileName: string) => ["png", "jpg", "jpeg"].includes(getFileExtension(fileName));

const isPdfName = (fileName: string) => getFileExtension(fileName) === "pdf";

const showToastOnce = (type: "success" | "error" | "warning" | "info", message: string, toastId: Id) => {
	if (!toast.isActive(toastId)) toast[type](message, { toastId });
};

const FileManagement: React.FC = () => {
	const queryClient = useQueryClient();
	const fileInputRef = useRef<HTMLInputElement | null>(null);

	const [selectedFile, setSelectedFile] = useState<File | null>(null);
	const [selectedDirectory, setSelectedDirectory] = useState<FileDirectory>("temporary");
	const [isDragging, setIsDragging] = useState(false);
	const [previewUrl, setPreviewUrl] = useState<string | null>(null);
	const [fileToDelete, setFileToDelete] = useState<FileListItem | null>(null);

	const selectedDirectoryInfo = useMemo(
		() => DIRECTORY_OPTIONS.find((item) => item.value === selectedDirectory),
		[selectedDirectory]
	);

	useEffect(() => {
		if (!selectedFile || !selectedFile.type.startsWith("image/")) {
			setPreviewUrl(null);
			return;
		}

		const objectUrl = URL.createObjectURL(selectedFile);
		setPreviewUrl(objectUrl);
		return () => URL.revokeObjectURL(objectUrl);
	}, [selectedFile]);

	const listFiles = async (directory: FileDirectory): Promise<FileListItem[]> => {
		const response = await api.get<ApiResponse<FileListItem[]>>("/files/list", {
			params: { directory },
		});
		return response.data.data;
	};

	const filesQuery = useQuery({
		queryKey: ["files", selectedDirectory],
		queryFn: () => listFiles(selectedDirectory),
		staleTime: 30_000,
		gcTime: 5 * 60_000,
		refetchOnWindowFocus: false,
	});

	const uploadFile = async ({ file, directory }: UploadFileVariables): Promise<ApiResponse<UploadFileResponseData>> => {
		const formData = new FormData();
		formData.append("file", file);

		const response = await api.post<ApiResponse<UploadFileResponseData>>("/files/upload", formData, {
			params: { directory },
			headers: { "Content-Type": "multipart/form-data" },
		});

		return response.data;
	};

	const downloadFile = async ({ filePath }: DownloadFileVariables) => {
		const response = await api.get<Blob>("/files/download", {
			params: { filePath },
			responseType: "blob",
		});

		return {
			blob: response.data,
			fileName: getFileNameFromPath(filePath),
		};
	};

	const deleteFile = async ({ filePath }: DeleteFileVariables): Promise<ApiResponse<null>> => {
		const response = await api.delete<ApiResponse<null>>("/files", {
			params: { filePath },
		});
		return response.data;
	};

	const uploadMutation = useMutation({
		mutationFn: uploadFile,
		onMutate: () => toast.loading("Uploading file...", { toastId: TOAST_IDS.UPLOAD_LOADING }),
		onSuccess: async (response, variables) => {
			toast.dismiss(TOAST_IDS.UPLOAD_LOADING);
			showToastOnce("success", response.message || "File uploaded successfully.", TOAST_IDS.UPLOAD_SUCCESS);

			setSelectedFile(null);
			if (fileInputRef.current) fileInputRef.current.value = "";

			await queryClient.invalidateQueries({
				queryKey: ["files", variables.directory],
			});
		},
		onError: (error) => {
			toast.dismiss(TOAST_IDS.UPLOAD_LOADING);
			showToastOnce("error", getApiErrorMessage(error, "Unable to upload file."), TOAST_IDS.UPLOAD_ERROR);
		},
	});

	const downloadMutation = useMutation({
		mutationFn: downloadFile,
		onMutate: () =>
			toast.loading("Preparing download...", {
				toastId: TOAST_IDS.DOWNLOAD_LOADING,
			}),
		onSuccess: ({ blob, fileName }) => {
			toast.dismiss(TOAST_IDS.DOWNLOAD_LOADING);

			const objectUrl = URL.createObjectURL(blob);
			const anchor = document.createElement("a");
			anchor.href = objectUrl;
			anchor.download = fileName;
			document.body.appendChild(anchor);
			anchor.click();
			anchor.remove();
			URL.revokeObjectURL(objectUrl);

			showToastOnce("success", "File downloaded successfully.", TOAST_IDS.DOWNLOAD_SUCCESS);
		},
		onError: (error) => {
			toast.dismiss(TOAST_IDS.DOWNLOAD_LOADING);
			showToastOnce("error", getApiErrorMessage(error, "Unable to download file."), TOAST_IDS.DOWNLOAD_ERROR);
		},
	});

	const deleteMutation = useMutation({
		mutationFn: deleteFile,
		onMutate: () => toast.loading("Deleting file...", { toastId: TOAST_IDS.DELETE_LOADING }),
		onSuccess: async (response) => {
			toast.dismiss(TOAST_IDS.DELETE_LOADING);
			setFileToDelete(null);

			await queryClient.invalidateQueries({
				queryKey: ["files", selectedDirectory],
			});

			showToastOnce("success", response.message || "File deleted successfully.", TOAST_IDS.DELETE_SUCCESS);
		},
		onError: (error) => {
			toast.dismiss(TOAST_IDS.DELETE_LOADING);
			showToastOnce("error", getApiErrorMessage(error, "Unable to delete file."), TOAST_IDS.DELETE_ERROR);
		},
	});

	const validateFile = (file: File): boolean => {
		if (!file || file.size === 0) {
			showToastOnce("error", "File is empty.", TOAST_IDS.EMPTY_FILE);
			return false;
		}

		const validMime = ALLOWED_MIME_TYPES.includes(file.type);
		const validExtension = ALLOWED_EXTENSIONS.includes(getFileExtension(file.name));

		if (!validMime || !validExtension) {
			showToastOnce(
				"error",
				"Unsupported file type. Only PNG, JPG, JPEG and PDF files are allowed.",
				TOAST_IDS.INVALID_TYPE
			);
			return false;
		}

		if (file.size > MAX_FILE_SIZE) {
			showToastOnce("error", "File size exceeds the maximum allowed limit of 10 MB.", TOAST_IDS.FILE_TOO_LARGE);
			return false;
		}

		return true;
	};

	const handleFileSelect = (event: ChangeEvent<HTMLInputElement>) => {
		const file = event.target.files?.[0];
		if (!file) return;

		if (!validateFile(file)) {
			event.target.value = "";
			return;
		}

		setSelectedFile(file);
	};

	const handleDrop = (event: DragEvent<HTMLDivElement>) => {
		event.preventDefault();
		event.stopPropagation();
		setIsDragging(false);

		const file = event.dataTransfer.files?.[0];
		if (file && validateFile(file)) setSelectedFile(file);
	};

	const handleUpload = () => {
		if (!selectedFile) {
			showToastOnce("warning", "Please select a file before uploading.", TOAST_IDS.NO_FILE);
			return;
		}

		if (validateFile(selectedFile)) {
			uploadMutation.mutate({
				file: selectedFile,
				directory: selectedDirectory,
			});
		}
	};

	const handleView = async (file: FileListItem) => {
		try {
			/*
			 * Important:
			 * <img src="/api/files/view?..."> cannot attach Authorization: Bearer.
			 * Since this project uses an axios `api` instance with JWT interceptor,
			 * fetch the binary through axios and open an object URL.
			 */
			const response = await api.get<Blob>("/files/view", {
				params: { filePath: file.filePath },
				responseType: "blob",
			});

			const objectUrl = URL.createObjectURL(response.data);
			const popup = window.open(objectUrl, "_blank", "noopener,noreferrer");

			if (!popup) {
				URL.revokeObjectURL(objectUrl);
				throw new Error("Popup blocked. Please allow popups and try again.");
			}

			window.setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000);
		} catch (error) {
			showToastOnce("error", getApiErrorMessage(error, "Unable to view file."), TOAST_IDS.VIEW_ERROR);
		}
	};

	const handleCopyPath = async (filePath: string) => {
		try {
			await navigator.clipboard.writeText(filePath);
			showToastOnce("success", "File path copied to clipboard.", TOAST_IDS.COPY_SUCCESS);
		} catch {
			showToastOnce("error", "Unable to copy file path.", TOAST_IDS.COPY_ERROR);
		}
	};

	const files = filesQuery.data ?? [];

	return (
		<>
			<div className="page-wrapper">
				<div className="content">
					<motion.div
						initial={{ opacity: 0, y: -10 }}
						animate={{ opacity: 1, y: 0 }}
						className="d-flex align-items-center justify-content-between flex-wrap gap-3 mb-4"
					>
						<div className="breadcrumb-arrow">
							<h4 className="mb-1">File Management</h4>

							<div>
								<ol className="breadcrumb mb-0">
									<li className="breadcrumb-item">
										<Link to={all_routes.dashboard}>Home</Link>
									</li>
									<li className="breadcrumb-item active">File Management</li>
								</ol>
							</div>
						</div>

						<div className="d-flex align-items-center gap-2">
							<button
								type="button"
								className="btn btn-light"
								disabled={filesQuery.isFetching}
								onClick={() => filesQuery.refetch()}
							>
								<i className={`ti ti-refresh me-1 ${filesQuery.isFetching ? "d-inline-block spin" : ""}`} />
								Refresh
							</button>

							<span className="badge bg-primary-subtle text-primary px-3 py-2">
								<i className="ti ti-files me-1" />
								{files.length} File(s)
							</span>
						</div>
					</motion.div>

					<div className="row g-4">
						<div className="col-xl-8">
							<motion.div
								initial={{ opacity: 0, y: 18 }}
								animate={{ opacity: 1, y: 0 }}
								className="card border-0 shadow-sm"
							>
								<div className="card-header bg-transparent border-bottom">
									<div className="d-flex align-items-center gap-3">
										<div
											className="d-flex align-items-center justify-content-center rounded bg-primary-subtle text-primary"
											style={{ width: 42, height: 42 }}
										>
											<i className="ti ti-cloud-upload fs-4" />
										</div>
										<div>
											<h5 className="mb-1">Upload File</h5>
											<p className="text-muted small mb-0">Select a destination and upload your file securely.</p>
										</div>
									</div>
								</div>

								<div className="card-body p-4">
									<div className="mb-4">
										<label htmlFor="file-directory" className="form-label fw-semibold">
											Storage Directory <span className="text-danger">*</span>
										</label>

										<select
											id="file-directory"
											className="form-select"
											value={selectedDirectory}
											disabled={uploadMutation.isPending}
											onChange={(event) => setSelectedDirectory(event.target.value as FileDirectory)}
										>
											{DIRECTORY_OPTIONS.map((directory) => (
												<option key={directory.value} value={directory.value}>
													{directory.label}
												</option>
											))}
										</select>

										<div className="form-text mt-2">
											<i className={`ti ${selectedDirectoryInfo?.icon} me-1`} />
											{selectedDirectoryInfo?.description}
										</div>
									</div>

									<motion.div
										animate={{ scale: isDragging ? 1.01 : 1 }}
										className={`rounded-3 text-center p-5 ${
											isDragging
												? "border border-2 border-primary bg-primary-subtle"
												: "border border-2 border-dashed bg-light"
										}`}
										style={{
											cursor: uploadMutation.isPending ? "not-allowed" : "pointer",
										}}
										onClick={() => !uploadMutation.isPending && fileInputRef.current?.click()}
										onDragEnter={(event) => {
											event.preventDefault();
											setIsDragging(true);
										}}
										onDragOver={(event) => {
											event.preventDefault();
											setIsDragging(true);
										}}
										onDragLeave={(event) => {
											event.preventDefault();
											setIsDragging(false);
										}}
										onDrop={handleDrop}
									>
										<input
											ref={fileInputRef}
											type="file"
											className="d-none"
											accept=".png,.jpg,.jpeg,.pdf,image/png,image/jpeg,application/pdf"
											disabled={uploadMutation.isPending}
											onChange={handleFileSelect}
										/>

										<div
											className="d-inline-flex align-items-center justify-content-center rounded-circle bg-primary-subtle text-primary mb-3"
											style={{ width: 72, height: 72 }}
										>
											<i className="ti ti-cloud-upload fs-1" />
										</div>

										<h5>{isDragging ? "Drop your file here" : "Drag & drop your file here"}</h5>
										<p className="text-muted">or click to browse from your computer</p>
										<span className="btn btn-outline-primary btn-sm px-4">
											<i className="ti ti-folder-open me-2" />
											Browse File
										</span>
										<div className="small text-muted mt-3">PNG, JPG, JPEG or PDF • Maximum 10 MB</div>
									</motion.div>

									<AnimatePresence>
										{selectedFile && (
											<motion.div
												initial={{ opacity: 0, y: 10 }}
												animate={{ opacity: 1, y: 0 }}
												exit={{ opacity: 0 }}
												className="border rounded-3 p-3 mt-4"
											>
												<div className="d-flex align-items-center gap-3">
													<div
														className="d-flex align-items-center justify-content-center rounded bg-light overflow-hidden flex-shrink-0"
														style={{ width: 64, height: 64 }}
													>
														{previewUrl ? (
															<img
																src={previewUrl}
																alt={selectedFile.name}
																className="w-100 h-100"
																style={{ objectFit: "cover" }}
															/>
														) : (
															<i className="ti ti-file-type-pdf fs-2 text-danger" />
														)}
													</div>

													<div className="flex-grow-1 overflow-hidden">
														<div className="fw-semibold text-truncate">{selectedFile.name}</div>
														<div className="small text-muted">
															{formatFileSize(selectedFile.size)} • {getFileExtension(selectedFile.name).toUpperCase()}
														</div>
														<div className="small text-muted">
															<i className="ti ti-folder me-1" />
															{selectedDirectoryInfo?.label}
														</div>
													</div>

													<button
														type="button"
														className="btn btn-icon btn-sm btn-light text-danger"
														disabled={uploadMutation.isPending}
														onClick={() => {
															setSelectedFile(null);
															if (fileInputRef.current) fileInputRef.current.value = "";
														}}
													>
														<i className="ti ti-x" />
													</button>
												</div>
											</motion.div>
										)}
									</AnimatePresence>

									<div className="d-flex justify-content-end mt-4">
										<button
											type="button"
											className="btn btn-primary px-4"
											disabled={!selectedFile || uploadMutation.isPending}
											onClick={handleUpload}
										>
											{uploadMutation.isPending ? (
												<>
													<span className="spinner-border spinner-border-sm me-2" />
													Uploading...
												</>
											) : (
												<>
													<i className="ti ti-upload me-2" />
													Upload File
												</>
											)}
										</button>
									</div>
								</div>
							</motion.div>
						</div>

						<div className="col-xl-4">
							<div className="card border-0 shadow-sm mb-4">
								<div className="card-body p-4">
									<h5 className="mb-3">Upload Guidelines</h5>
									<p className="text-muted small mb-2">PNG, JPG, JPEG, PDF</p>
									<p className="text-muted small mb-2">Maximum 10 MB per file</p>
									<p className="text-muted small mb-0">Stored in designated server directories</p>
								</div>
							</div>

							<div className="card border-0 shadow-sm">
								<div className="card-body p-4">
									<div className="text-muted small mb-2">Selected Destination</div>
									<div className="d-flex align-items-center gap-3">
										<div
											className="d-flex align-items-center justify-content-center rounded bg-primary-subtle text-primary"
											style={{ width: 44, height: 44 }}
										>
											<i className={`ti ${selectedDirectoryInfo?.icon} fs-4`} />
										</div>
										<div>
											<div className="fw-semibold">{selectedDirectoryInfo?.label}</div>
											<div className="text-muted small">/{selectedDirectory}</div>
										</div>
									</div>
								</div>
							</div>
						</div>
					</div>

					<motion.div
						initial={{ opacity: 0, y: 18 }}
						animate={{ opacity: 1, y: 0 }}
						className="card border-0 shadow-sm mt-4"
					>
						<div className="card-header bg-transparent border-bottom">
							<div className="d-flex align-items-center justify-content-between flex-wrap gap-3">
								<div>
									<h5 className="mb-1">Stored Files</h5>
									<p className="text-muted small mb-0">
										Loaded from server disk for <strong>/{selectedDirectory}</strong>. Refresh-safe; no local session
										state.
									</p>
								</div>
								<span className="badge bg-light text-dark">{files.length} file(s)</span>
							</div>
						</div>

						<div className="card-body p-0">
							{filesQuery.isLoading ? (
								<div className="text-center py-5">
									<div className="spinner-border text-primary" />
									<p className="text-muted mt-3 mb-0">Loading files...</p>
								</div>
							) : filesQuery.isError ? (
								<div className="text-center py-5 px-3">
									<i className="ti ti-alert-triangle fs-1 text-danger" />
									<h5 className="mt-3">Unable to load files</h5>
									<p className="text-muted">{getApiErrorMessage(filesQuery.error)}</p>
									<button className="btn btn-primary" onClick={() => filesQuery.refetch()}>
										Try Again
									</button>
								</div>
							) : files.length === 0 ? (
								<div className="text-center py-5 px-3">
									<i className="ti ti-files-off fs-1 text-muted" />
									<h5 className="mt-3">No files found</h5>
									<p className="text-muted mb-0">No physical files exist in /{selectedDirectory}.</p>
								</div>
							) : (
								<div className="table-responsive">
									<table className="table table-hover align-middle mb-0">
										<thead className="table-light">
											<tr>
												<th>File</th>
												<th>Size</th>
												<th>Last Modified</th>
												<th>File Path</th>
												<th className="text-end">Actions</th>
											</tr>
										</thead>

										<tbody>
											{files.map((file) => (
												<tr key={file.filePath}>
													<td>
														<div className="d-flex align-items-center gap-3">
															<div
																className={`d-flex align-items-center justify-content-center rounded ${
																	isPdfName(file.fileName)
																		? "bg-danger-subtle text-danger"
																		: "bg-primary-subtle text-primary"
																}`}
																style={{ width: 42, height: 42 }}
															>
																<i
																	className={`ti ${
																		isPdfName(file.fileName)
																			? "ti-file-type-pdf"
																			: isImageName(file.fileName)
																				? "ti-photo"
																				: "ti-file"
																	} fs-4`}
																/>
															</div>

															<div>
																<div
																	className="fw-semibold text-truncate"
																	style={{ maxWidth: 240 }}
																	title={file.fileName}
																>
																	{file.fileName}
																</div>
																<div className="small text-muted">{getFileExtension(file.fileName).toUpperCase()}</div>
															</div>
														</div>
													</td>

													<td>{formatFileSize(file.sizeBytes)}</td>

													<td className="text-muted">{new Date(file.lastModified).toLocaleString()}</td>

													<td>
														<div className="d-flex align-items-center gap-2">
															<code className="text-truncate" style={{ maxWidth: 260 }} title={file.filePath}>
																{file.filePath}
															</code>
															<button
																type="button"
																className="btn btn-sm btn-icon btn-light"
																onClick={() => handleCopyPath(file.filePath)}
															>
																<i className="ti ti-copy" />
															</button>
														</div>
													</td>

													<td>
														<div className="d-flex justify-content-end gap-2">
															<button
																type="button"
																className="btn btn-sm btn-light text-info"
																onClick={() => handleView(file)}
																title="View"
															>
																<i className="ti ti-eye" />
															</button>

															<button
																type="button"
																className="btn btn-sm btn-light text-primary"
																disabled={downloadMutation.isPending}
																onClick={() =>
																	downloadMutation.mutate({
																		filePath: file.filePath,
																	})
																}
																title="Download"
															>
																<i className="ti ti-download" />
															</button>

															<button
																type="button"
																className="btn btn-sm btn-light text-danger"
																disabled={deleteMutation.isPending}
																onClick={() => setFileToDelete(file)}
																title="Delete"
															>
																<i className="ti ti-trash" />
															</button>
														</div>
													</td>
												</tr>
											))}
										</tbody>
									</table>
								</div>
							)}
						</div>
					</motion.div>
				</div>
			</div>

			<AnimatePresence>
				{fileToDelete && (
					<>
						<motion.div
							initial={{ opacity: 0 }}
							animate={{ opacity: 0.75 }}
							exit={{ opacity: 0 }}
							className="modal-backdrop bg-black"
							onClick={() => !deleteMutation.isPending && setFileToDelete(null)}
						/>

						<motion.div
							initial={{ opacity: 0, scale: 0.96, y: 20 }}
							animate={{ opacity: 1, scale: 1, y: 0 }}
							exit={{ opacity: 0, scale: 0.96, y: 20 }}
							className="modal show d-block"
							tabIndex={-1}
							role="dialog"
							aria-modal="true"
						>
							<div className="modal-dialog modal-dialog-centered">
								<div className="modal-content border-0 shadow-lg">
									<div className="modal-header border-0 pb-0">
										<h5 className="modal-title">Delete File</h5>
										<button
											type="button"
											className="btn-close"
											disabled={deleteMutation.isPending}
											onClick={() => setFileToDelete(null)}
										/>
									</div>

									<div className="modal-body p-4 text-center">
										<div
											className="d-inline-flex align-items-center justify-content-center rounded-circle bg-danger-subtle text-danger mb-3"
											style={{ width: 68, height: 68 }}
										>
											<i className="ti ti-trash fs-2" />
										</div>

										<h5>Are you sure?</h5>
										<p className="text-muted">This file will be permanently removed from server storage.</p>

										<div className="bg-light rounded-3 p-3 text-start">
											<div className="small text-muted">File</div>
											<div className="fw-semibold text-break mb-3">{fileToDelete.fileName}</div>
											<div className="small text-muted">Storage Path</div>
											<code className="text-break">{fileToDelete.filePath}</code>
										</div>
									</div>

									<div className="modal-footer border-0 pt-0">
										<button
											type="button"
											className="btn btn-light"
											disabled={deleteMutation.isPending}
											onClick={() => setFileToDelete(null)}
										>
											Cancel
										</button>

										<button
											type="button"
											className="btn btn-danger"
											disabled={deleteMutation.isPending}
											onClick={() =>
												deleteMutation.mutate({
													filePath: fileToDelete.filePath,
												})
											}
										>
											{deleteMutation.isPending ? (
												<>
													<span className="spinner-border spinner-border-sm me-2" />
													Deleting...
												</>
											) : (
												<>
													<i className="ti ti-trash me-2" />
													Delete File
												</>
											)}
										</button>
									</div>
								</div>
							</div>
						</motion.div>
					</>
				)}
			</AnimatePresence>
		</>
	);
};

export default FileManagement;

import { CloudUploadOutlined, DownloadOutlined, FileExcelOutlined, InboxOutlined } from "@ant-design/icons";
import { Alert } from "antd";
import { useRef, useState } from "react";
import { useSelector } from "react-redux";
import { toast } from "react-toastify";
import api from "../../../api";
import { base_path } from "../../../environment";

const StaffsBulkUpload = () => {
	const [selectedFile, setSelectedFile] = useState<File | null>(null);

	const [isDragging, setIsDragging] = useState(false);
	const [error, setError] = useState("");

	/* Progrssbar */
	const [uploadProgress, setUploadProgress] = useState(0);
	const [isUploading, setIsUploading] = useState(false);

	// Theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	const fileInputRef = useRef<HTMLInputElement | null>(null);

	const handleFile = (file: File) => {
		if (!file.name.toLowerCase().endsWith(".xlsx")) {
			toast.error("Only Excel (.xlsx) files are allowed!", { toastId: "Only Excel (.xlsx) files are allowed" });
			setSelectedFile(null);
			setError("");
			if (fileInputRef.current) {
				fileInputRef.current.value = "";
			}
			return;
		}

		if (file.size > 1 * 1024 * 1024) {
			toast.error("File size should be less than 1MB!", { toastId: "File size should be less than 1MB!" });
			setSelectedFile(null);
			setError("");
			if (fileInputRef.current) {
				fileInputRef.current.value = "";
			}
			return;
		}

		setError("");
		setSelectedFile(file);
	};

	const handleInputChange = (event: React.ChangeEvent<HTMLInputElement>) => {
		const file = event.target.files?.[0];

		if (!file) return;

		handleFile(file);
	};

	const handleDrop = (event: React.DragEvent<HTMLDivElement>) => {
		event.preventDefault();

		setIsDragging(false);

		const file = event.dataTransfer.files?.[0];

		if (!file) return;

		handleFile(file);
	};

	const handleDragOver = (event: React.DragEvent<HTMLDivElement>) => {
		event.preventDefault();
	};

	const handleDragEnter = () => {
		setIsDragging(true);
	};

	const handleDragLeave = (event: React.DragEvent<HTMLDivElement>) => {
		event.preventDefault();

		if (!event.currentTarget.contains(event.relatedTarget as Node)) {
			setIsDragging(false);
		}
	};

	// Template Download
	const handleDownloadTemplate = () => {
		const link = document.createElement("a");

		link.href = `${base_path}templates/Staff-Template.xlsx`;

		link.download = "Staff-Template.xlsx";

		document.body.appendChild(link);

		link.click();

		document.body.removeChild(link);
	};

	// FileUpload
	const FileUpload = async () => {
		try {
			if (!selectedFile) {
				setError("Please select a file");

				return;
			}

			setError("");

			const formData = new FormData();

			formData.append("file", selectedFile);

			setUploadProgress(0);
			setIsUploading(true);

			await api.post(
				"/staffs/bulk-upload",

				formData,

				{
					headers: {
						"Content-Type": "multipart/form-data",
					},
					onUploadProgress: (progressEvent) => {
						if (progressEvent.total) {
							const percent = Math.round((progressEvent.loaded * 100) / progressEvent.total);
							setUploadProgress(percent);
						}
					},
				}
			);
			setUploadProgress(100);

			toast.success("File uploaded successfully!");

			// reset
			setSelectedFile(null);

			if (fileInputRef.current) {
				fileInputRef.current.value = "";
			}
		} catch (err: any) {
			console.log("Upload Error:", err);

			if (err.response?.data) {
				// backend validation errors
				setError(Array.isArray(err.response.data) ? err.response.data.join(", ") : err.response.data);
			} else {
				toast.error("Upload Failed!",{toastId:"Upload Failed!"})
			}
		} finally {
			setTimeout(() => {
				setIsUploading(false);
			}, 800);
		}
	};
	return (
		<div className="card border-1 shadow-sm mt-3 bg-body">
			{/* Header */}
			<div className="d-flex flex-wrap justify-content-between align-items-center gap-3 mb-4 mx-3 my-3">
				<div>
					<h3 className="fw-bold mb-1 d-flex align-items-center fs-5">
						<CloudUploadOutlined className="me-2 text-primary fs-3" />
						Staff Bulk Upload
					</h3>
				</div>

				<button onClick={handleDownloadTemplate} className="btn btn-outline-primary d-flex align-items-center">
					<DownloadOutlined className="me-2" />
					Download Template
				</button>
			</div>

			{/* Main Card */}
			{error && (
				<div className="mx-3 mb-3">
					<Alert
						message="Upload Failed"
						description={error}
						type="error"
						showIcon
						closable
						className={`shadow-sm rajError`}
						style={{
							background: theme === "dark" ? "#2a1215" : undefined,
							border: theme === "dark" ? "red" : undefined,
						}}
						onClose={() => setError("")}
					/>
				</div>
			)}

			<div className="card border-0 shadow-sm rounded-4 mx-3   overflow-hidden">
				{/* Card Header */}
				<div className="card-header bg-white border-bottom py-3">
					<div className="d-flex align-items-center">
						<FileExcelOutlined className="text-success fs-4 me-2" />

						<div>
							<h5 className="mb-0 fw-semibold">Upload Staff File</h5>

							<small className="text-muted">
								Supported formats:<span className="text-success"> .xlsx</span>
							</small>
						</div>
					</div>
				</div>

				{/* Upload Area */}
				<div className="card-body ">
					<div
						onDrop={handleDrop}
						onDragOver={handleDragOver}
						onDragEnter={handleDragEnter}
						onDragLeave={handleDragLeave}
						className={` border border-2 rounded-4 p-5 text-center  ${
							isDragging ? "border-primary bg-primary-subtle" : "border-secondary-subtle bg-light"
						}`}
						style={{
							borderStyle: "dashed",
							transition: "0.3s",
							zIndex: "10",
						}}
					>
						{selectedFile ? (
							<div className="d-flex justify-content-center flex-column gap-3 w-100 align-items-center">
								<div
									style={{ width: "100%", maxWidth: "300px" }}
									className="mt-4 d-flex align-items-center  justify-content-between  bg-success-subtle border border-success rounded-3 px-3 py-2"
								>
									<div className="d-flex align-items-center gap-2">
										<FileExcelOutlined className="text-success fs-2" />

										<div className="d-flex  flex-column gap-2">
											<p className="mb-0 fw-semibold">{selectedFile.name}</p>

											<small className="text-muted" style={{ left: "-5px", position: "relative" }}>
												{(selectedFile.size / 1024).toFixed(2)} KB
											</small>
										</div>
									</div>

									<button
										className="btn btn-sm btn-danger"
										onClick={() => {
											setSelectedFile(null);
											setError("");
											if (fileInputRef.current) {
												fileInputRef.current.value = "";
											}
										}}
									>
										✕
									</button>
								</div>
								{/* Submit */}
								{isUploading && (
									<div className="w-100" style={{ maxWidth: "300px" }}>
										<div className="progress">
											<div
												className="progress-bar progress-bar-striped progress-bar-animated"
												style={{ width: `${uploadProgress}%` }}
											>
												{uploadProgress}%
											</div>
										</div>
									</div>
								)}

								<button
									style={{
										cursor: isUploading ? "not-allowed" : "pointer",
									}}
									onClick={FileUpload}
									className={`btn btn-success`}
									disabled={isUploading}
								>
									{isUploading ? "Uploading..." : "Submit"}
								</button>
							</div>
						) : (
							<div>
								<InboxOutlined className="display-3 text-primary mb-3" />

								<h4 className="fw-bold mb-2">Drag & Drop File Here</h4>
								<input ref={fileInputRef} type="file" accept=".xlsx" className="d-none" onChange={handleInputChange} />

								<p className="text-muted mb-4">Upload bulk staff data quickly and securely</p>

								<button className="btn btn-primary px-4 py-2" onClick={() => fileInputRef.current?.click()}>
									Choose File
								</button>

								<div className="mt-4">
									<small className="text-muted d-block">Maximum file size: 1MB</small>

									<small className="text-muted">Only Excel (.xlsx) files are allowed</small>
								</div>
							</div>
						)}
					</div>
				</div>

				{/* Footer */}
				<div className="card-footer bg-white border-top py-3">
					<div className="row g-3">
						<div className="col-md-4">
							<div className="bg-light rounded-3 p-3 h-100">
								<h6 className="fw-semibold mb-2">Step 1</h6>

								<p className="text-muted mb-0 small">Download the sample template</p>
							</div>
						</div>

						<div className="col-md-4">
							<div className="bg-light rounded-3 p-3 h-100">
								<h6 className="fw-semibold mb-2">Step 2</h6>

								<p className="text-muted mb-0 small">Fill employee details correctly</p>
							</div>
						</div>

						<div className="col-md-4">
							<div className="bg-light rounded-3 p-3 h-100">
								<h6 className="fw-semibold mb-2">Step 3</h6>

								<p className="text-muted mb-0 small">Upload and verify records</p>
							</div>
						</div>
					</div>
				</div>
			</div>
		</div>
	);
};

export default StaffsBulkUpload;

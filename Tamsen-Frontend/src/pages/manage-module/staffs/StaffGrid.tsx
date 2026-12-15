import { useEffect, useState } from "react";
import api from "../../../api";

import {
	AppstoreOutlined,
	DeleteOutlined,
	EditOutlined,
	ExclamationCircleOutlined,
	EyeOutlined,
} from "@ant-design/icons";

import { Alert, ConfigProvider, Modal, Pagination, Spin, Tooltip, theme as antdTheme } from "antd";

import { DragDropContext, Draggable, Droppable, type DropResult } from "@hello-pangea/dnd";

import { useNavigate } from "react-router-dom";
import { useAppSelector } from "../../../core/redux/store";
import Can from "../../../core/rbac/Can";

interface StaffListResponse {
	content: Staff[];
	totalCount: number;
	totalPages: number;
	currentPage: number;
	pageSize: number;
}

interface Staff {
	sno: number;
	dateOfAdding: string;
	cardNumber: string;
	employeeNumber: string;
	name: string;
	clientCode: string;
	designation: string;
	location: string;
	state: string;
	country: string;
	statusOfTheEmp: string;
	statusLabel: string;
}

const StaffGrid = () => {
	/* States */
	const [staffs, setStaffs] = useState<Staff[]>([]);
	const [loading, setLoading] = useState(false);
	const [error, setError] = useState("");

	const [page, setPage] = useState(1);
	const [pageSize] = useState(20);
	const [totalCount, setTotalCount] = useState(0);

	// Theme
	const theme = useAppSelector((state) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	// Navigate
	const navigate = useNavigate();

	// Modal
	const [modal, contextHolder] = Modal.useModal();

	/* Fetch Staff */
	const fetchStaff = async (currentPage: number) => {
		try {
			setLoading(true);

			setError("");

			const res = await api.get<StaffListResponse>("/staffs", {
				params: {
					page: currentPage,
					size: pageSize,
				},
			});

			setStaffs(res.data.content || []);

			setTotalCount(res?.data?.totalCount || 0);
		} catch (err: any) {
			console.error(err);

			setError(err?.response?.data?.message || "Failed to fetch staffs");
		} finally {
			setLoading(false);
		}
	};

	/* Initial Load */
	useEffect(() => {
		fetchStaff(page);

		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [page]);

	// Delete Staff
	const handleDelete = async (employeeNumber: string) => {
		try {
			await api.delete("/staffs", {
				data: {
					employeeNumber,
				},
			});
			fetchStaff(page)

			setStaffs((prev) => prev.filter((staff) => staff.employeeNumber !== employeeNumber));
		} catch (err: any) {
			console.error(err);

			setError(err?.response?.data?.message || "Failed to delete staff");
		}
	};

	// Confirm Modal
	const showDeleteConfirm = (employeeNumber: string) => {
		modal.confirm({
			title: (
				<span
					style={{
						color: theme === "dark" ? "#ffffff" : "#000000",
					}}
					className="fw-semibold"
				>
					Delete Staff
				</span>
			),

			icon: <DeleteOutlined className="text-danger" />,

			className: "bg-body-secondary",

			styles: {
				content: {
					background: theme === "dark" ? "#1f1f1f" : "#ffffff",
				},
			},

			content: (
				<div className="mt-2">
					<p className="mb-1 fw-semibold">Are you sure you want to delete this staff?</p>

					<p className="mb-1">
						Employee Number :<span className="fw-bold text-danger ms-1">{employeeNumber}</span>
					</p>

					<small className="text-danger-emphasis d-flex align-items-center gap-1 mt-1">
						<ExclamationCircleOutlined />
						This action cannot be undone.
					</small>
				</div>
			),

			centered: true,

			okText: "Delete",

			cancelText: "Cancel",

			okType: "danger",

			okButtonProps: {
				size: "large",
				danger: true,
				type: "primary",
			},

			cancelButtonProps: {
				size: "large",
				type: "primary",
			},

			onOk: async () => {
				await handleDelete(employeeNumber);
			},
		});
	};

	// Drag End
	const handleDragEnd = (result: DropResult) => {
		if (!result.destination) return;

		const updated = [...staffs];

		const [removed] = updated.splice(result.source.index, 1);

		updated.splice(result.destination.index, 0, removed);

		setStaffs(updated);
	};

	return (
		<div>
			{contextHolder}

			{/* Error Alert */}
			{error && (
				<div className="mt-3">
					<Alert message={error} type="error" showIcon closable />
				</div>
			)}

			<div className="card border-1 shadow-sm mt-3 bg-body overflow-hidden">
				{/* Header */}
				<div className="card-header bg-transparent border-0 pt-4 px-4 d-flex justify-content-between align-items-center flex-wrap gap-2">
					<h4 className="mb-0 fw-medium">
						<AppstoreOutlined className="me-2" />
						Grid View
					</h4>

					<div className="fs-6 text-muted">
						Total Staffs : <span className="fw-semibold text-primary ms-1">{totalCount}</span>
					</div>
				</div>

				{/* Body */}
				<div className="card-body ">
					{loading ? (
						<div
							className="d-flex flex-column justify-content-center align-items-center"
							style={{
								minHeight: "300px",
							}}
						>
							<Spin size="large" />

							<p className="mt-3 text-muted">Loading staffs...</p>
						</div>
					) : staffs.length > 0 ? (
						<>
							<DragDropContext onDragEnd={handleDragEnd}>
								<Droppable droppableId="staff-grid" direction="horizontal">
									{(provided) => (
										<div ref={provided.innerRef} {...provided.droppableProps} className="row g-4">
											{staffs.map((staff, index) => (
												<Draggable key={staff.employeeNumber} draggableId={staff.employeeNumber} index={index}>
													{(provided, snapshot) => (
														<div
															ref={provided.innerRef}
															{...provided.draggableProps}
															{...provided.dragHandleProps}
															style={{
																...provided.draggableProps.style,
															}}
															className={`col-12 col-md-6 col-xl-4 col-xxl-3 ${
																snapshot.isDragging ? "opacity-75" : ""
															}`}
														>
															<div className="card border-0 shadow-sm h-100 overflow-hidden">
																{/* Card Body */}
																<div className="card-body">
																	<div className="d-flex justify-content-between align-items-start mb-3">
																		<div>
																			<h5 className="fw-semibold mb-1">{staff.name}</h5>
																			<Tooltip title={staff.employeeNumber}><p className="text-muted small mb-0">{staff.employeeNumber}</p></Tooltip>
																		</div>

																		<span
																			style={{ width: "80px" }}
																			className={`badge ${staff.statusOfTheEmp === "" ? "bg-success" : "bg-danger"}`}
																		>
																			{staff.statusOfTheEmp === "" ? "ACTIVE" : "INACTIVE"}
																		</span>
																	</div>

																	<hr />

																	<div className="d-flex flex-column gap-2 small">
																		<div>
																			<span className="fw-semibold">Card Number :</span>
																			<Tooltip title={staff.cardNumber}>
																				<span className="ms-1">{staff.cardNumber}</span>
																			</Tooltip>
																		</div>

																		<div>
																			<span className="fw-semibold">Designation :</span>
																			<Tooltip title={staff.designation}>
																				<span className="ms-1">{staff.designation}</span>
																			</Tooltip>
																		</div>

																		<div>
																			<span className="fw-semibold">Location :</span>
																			<span className="ms-1">{staff.location}</span>
																		</div>

																		<div>
																			<span className="fw-semibold">Date :</span>
																			<span className="ms-1">
																				{staff.dateOfAdding
																					? new Date(staff.dateOfAdding).toLocaleDateString("en-IN")
																					: "Null"}
																			</span>
																		</div>
																	</div>
																</div>

																{/* Card Footer */}
																<div className="card-footer bg-transparent border-0 pt-0 pb-3">
																	<div className="d-flex justify-content-center gap-4">
																		<Can action="view" module="staff_management" >
																				<button
																			onClick={() => navigate(`/staffs/view/${staff.employeeNumber}`)}
																			className="btn btn-outline-info btn-lg"
																		>
																			<EyeOutlined />
																		</button>
																	</Can>

																		<Can action="edit" module="staff_management" >
																				<button
																			onClick={() => navigate(`/staffs/edit/${staff.employeeNumber}`)}
																			className="btn btn-outline-warning btn-lg"
																		>
																			<EditOutlined />
																		</button>

																	</Can>
																		<Can action="delete" module="staff_management" >
																			<button
																			onClick={() => showDeleteConfirm(staff.employeeNumber)}
																			className="btn btn-outline-danger btn-lg"
																		>
																			<DeleteOutlined />
																		</button>
																		</Can>
																	</div>
																</div>
															</div>
														</div>
													)}
												</Draggable>
											))}
											{provided.placeholder}
										</div>
									)}
								</Droppable>
							</DragDropContext>

							{/* Pagination */}
							<div className="d-flex justify-content-end mt-4">
								<ConfigProvider
									theme={{
										algorithm: theme === "light" ? antdTheme.defaultAlgorithm : antdTheme.darkAlgorithm,
									}}
								>
									<Pagination
										current={page}
										pageSize={pageSize}
										total={totalCount}
										showSizeChanger={false}
										onChange={(p) => {
											setPage(p);
										}}
									/>
								</ConfigProvider>
							</div>
						</>
					) : (
						<div
							className="d-flex justify-content-center align-items-center text-muted"
							style={{
								height: "300px",
							}}
						>
							No staffs found
						</div>
					)}
				</div>
			</div>
		</div>
	);
};

export default StaffGrid;

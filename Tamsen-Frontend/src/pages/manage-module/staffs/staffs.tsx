import { useEffect, useState } from "react";
import api from "../../../api";
// import CommonFooter from "../../../components/common-footer/commonFooter";

import {
	CloseCircleFilled,
	DeleteOutlined,
	EditOutlined,
	ExclamationCircleOutlined,
	EyeOutlined,
	SearchOutlined,
	TeamOutlined,
} from "@ant-design/icons";
import { Alert, ConfigProvider, Modal, Pagination, Spin, Tooltip, theme as antdTheme } from "antd";
import { useSelector } from "react-redux";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import { useDebouncedValue } from "../../../hooks/useDebouncedValue";
import Can from "../../../core/rbac/Can";

export interface Staff {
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

export interface StaffListResponse {
	content: Staff[];
	totalCount: number;
	totalPages: number;
	currentPage: number;
	pageSize: number;
}

const Staffs: React.FC = () => {
	/* States */
	const [staffs, setStaffs] = useState<Staff[]>([]);
	const [loading, setLoading] = useState(false);
	const [error, setError] = useState("");

	const [page, setPage] = useState(1);
	const [pageSize] = useState(20);
	const [totalCount, setTotalCount] = useState(0);

	/* Search */
	const [search, setSearch] = useState("");
	const debouncedSearch = useDebouncedValue(search, 500);

	// theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	// modal
	const [modal, contextHolder] = Modal.useModal();

	/* Fetch Staff */
	const fetchStaff = async (currentPage: number) => {
		try {
			setLoading(true);
			setError("");

			const endpoint = debouncedSearch.trim() ? "/staffs/search" : "/staffs";

			const res = await api.get<StaffListResponse>(endpoint, {
				params: debouncedSearch?.trim()
					? {
							employeeNumber: debouncedSearch,
						}
					: {
							page: currentPage,
							size: pageSize,
						},
			});

			const data = debouncedSearch.trim() ? res.data : res?.data?.content;

			setStaffs(Array.isArray(data) ? data : data.content);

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
	}, [page, debouncedSearch]);

	// Navigat
	const navigate = useNavigate();

	// Delete Staff
	const handleDelete = async (employeeNumber: string) => {
		try {
			await api.delete("/staffs", {
				data: {
					employeeNumber,
				},
			});
			fetchStaff(page);
			setStaffs((prev) => prev.filter((staff) => staff.employeeNumber !== employeeNumber));
			toast.success(`Staff ${employeeNumber} deleted successfully`);
		} catch (err: any) {
			console.error(err);

			setError(err?.response?.data?.message || "Failed to delete staff");
		}
	};

	// confim Box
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
				<div className="mt-2 ">
					<p className="mb-1 fw-semibold">Are you sure you want to delete this staff?</p>

					<p className="mb-1">
						Employee Number :
						<span className="fw-bold text-danger ms-1">
							{"  "}
							{employeeNumber}
						</span>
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

	return (
		<div>
			{contextHolder}
			<div>
				{/* Error Alert */}
				{error && (
					<div className="mt-3">
						<Alert message={error} type="error" showIcon closable />
					</div>
				)}

				{/* Table */}
				<div className="card  border-1 shadow-sm mt-3 bg-body">
					<div className="d-flex align-items-center justify-content-between mt-3 mx-4">
						<div className=" h4 fw-medium ">
							<TeamOutlined className="me-1" /> All Staffs
						</div>

						{/* Search Option */}
						<div className="position-relative" style={{ width: "300px" }}>
							<SearchOutlined
								style={{
									position: "absolute",
									left: "10px",
									top: "50%",
									transform: "translateY(-50%)",
									color: "var(--gray-400)",
									fontSize: "16px",
									zIndex: 1,
								}}
							/>

							<input
								type="text"
								style={{ paddingLeft: "30px" }}
								className="form-control border-2  pe-5"
								placeholder="Search Employee Number..."
								value={search}
								onChange={(e) => {
									setSearch(e.target.value);
									setPage(1);
								}}
							/>

							{search && (
								<CloseCircleFilled
									onClick={() => {
										setSearch("");
										setPage(1);
									}}
									style={{
										position: "absolute",
										right: "12px",
										top: "50%",
										transform: "translateY(-50%)",
										fontSize: "18px",
										color: "var(--gray-400)",
										cursor: "pointer",
									}}
								/>
							)}
						</div>
					</div>
					<div className="card-body">
						{loading ? (
							<div
								className="d-flex flex-column bg-body-secondary justify-content-center align-items-center"
								style={{
									minHeight: "300px",
								}}
							>
								<Spin size="large" />

								<p className="mt-3 text-muted">Loading staffs...</p>
							</div>
						) : (
							<>
								<div className="table-responsive">
									<table className="table  table-bordered table-light ">
										<thead>
											<tr className="text-center">
												<th>S.No</th>
												<th>Card Number</th>
												<th>Emp Number</th>
												<th>Name</th>
												<th>Designation</th>
												<th>Date of adding</th>
												<th>Location</th>
												{/* <th>State</th>
												<th>Country</th> */}
												<th>Status</th>
												<th>Action</th>
											</tr>
										</thead>

										<tbody>
											{staffs?.length > 0 ? (
												staffs?.map((staff, indx) => (
													<tr style={{ cursor: "pointer" }} className="text-center" key={indx}>
														<td>{(page - 1) * pageSize + indx + 1}.</td>

														<Tooltip title={staff.cardNumber}>
															<td>
																<span className="fw-semibold">{staff.cardNumber}</span>
															</td>
														</Tooltip>

														<Tooltip title={staff.employeeNumber}>
															<td>{staff.employeeNumber}</td>
														</Tooltip>

														<td>
															<Tooltip title={staff.name}>
																<div className="text-truncate" style={{ maxWidth: "100px", cursor: "pointer" }}>
																	{staff.name}
																</div>
															</Tooltip>
														</td>

														<td>
															<Tooltip title={staff.designation}>
																<div className="text-truncate" style={{ maxWidth: "100px" }}>
																	{staff.designation}
																</div>
															</Tooltip>
														</td>
														<td>{new Date(staff.dateOfAdding).toLocaleDateString("en-IN")}</td>

														<td>{staff.location}</td>

														{/* <td>{staff.state}</td>

														<td>{staff.country}</td> */}

														<td>
															<span
																style={{ width: "80px" }}
																className={` badge ${staff.statusOfTheEmp === "" ? "bg-success" : "bg-danger"}`}
															>
																{staff.statusOfTheEmp === "" ? "ACTIVE" : "INACTIVE   "}
															</span>
														</td>
														<td>
															<div className="d-flex justify-content-center gap-3">
																<Can action="view" module="staff_management" >
																		<button
																	onClick={() => {
																		navigate(`/staffs/view/${staff.employeeNumber}`);
																	}}
																	className="btn btn-lg btn-outline-info"
																>
																	<EyeOutlined />
																</button>
															</Can>

																<Can action="edit" module="staff_management" >
																	<button
																	onClick={() => {
																		navigate(`/staffs/edit/${staff.employeeNumber}`);
																	}}
																	className="btn btn-lg btn-outline-warning"
																>
																	<EditOutlined />
																</button>
																</Can>

																<Can action="delete" module="staff_management" >
																	<button
																	onClick={() => showDeleteConfirm(staff.employeeNumber)}
																	className="btn btn-lg btn-outline-danger"
																>
																	<DeleteOutlined />
																</button>
																</Can>
															</div>
														</td>
													</tr>
												))
											) : (
												<tr>
													<td colSpan={10} className="text-center  py-5 text-muted">
														<div
															className="d-flex justify-content-center align-items-center"
															style={{ height: "100px" }}
														>
															No staffs found
														</div>
													</td>
												</tr>
											)}
										</tbody>
									</table>
								</div>

								{/* Pagination */}
								{!debouncedSearch?.trim() && staffs?.length > 0 && (
									<div className="d-flex justify-content-between align-items-center mt-4">
										<div className="d-flex  align-items-center">
											<h5 className="text-muted fs-6 mb-2">
												Total Staffs : <span className="text-primary  mb-0"> {totalCount}</span>
											</h5>
										</div>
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
								)}
							</>
						)}
					</div>
				</div>

				{/* Footer */}
				{/* <div className="position-fixed bottom-0 start-0 w-100">
					<CommonFooter />
				</div> */}
			</div>
		</div>
	);
};

export default Staffs;

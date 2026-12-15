import { TeamOutlined } from "@ant-design/icons";
import { Skeleton, Spin } from "antd";
import { useEffect, useState } from "react";
import api from "../../../api";

type Props = {
	location?: string;
	fromDate?: string;
	toDate?: string;
	clientCode?: string | null;
};

interface StaffData {
	rank: number;
	employeeNo: string;
	name: string;
	designation: string;
	location: string;
	presentDays: number;
	totalDays: number;
	actualPunch: number;
	expectedPunch: number;
	performanceScore: number;
}

const TopPerformersStaff = ({ location, fromDate, toDate, clientCode }: Props) => {
	/* ---------------- STATES ---------------- */

	const [staffList, setStaffList] = useState<StaffData[]>([]);
	const [showModal, setShowModal] = useState(false);
	const [tableLoading, setTableLoading] = useState(false);
	// Pagination
	const [page, setPage] = useState(1);
	const [totalPages, setTotalPages] = useState(1);

	/* ---------------- API CALLS ---------------- */

	useEffect(() => {
		fetchTopPerformersList(1);

		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [location, fromDate, toDate, clientCode]);

	/* ---------------- MODAL LIST ---------------- */

	async function fetchTopPerformersList(currentPage = 1) {
		setTableLoading(true);
		try {
			const response = await api.get("/performance/top", {
				params: {
					from: fromDate,
					to: toDate,
					location: location || "",
					page: currentPage,
					pageSize: 10,
				},
			});

			setStaffList(response?.data?.data || []);
			setTotalPages(response?.data?.totalPages || 1);
			setPage(response?.data?.page || 1);
		} catch (err) {
			console.log("🚀 ~ fetchTopPerformersList ~ err:", err);
			setStaffList([]);
			setTotalPages(1);
			setPage(1);
		} finally {
			setTableLoading(false);
		}
	}

	return (
		<div className="card p-3 shadow-sm " style={{ minHeight: "265px" }}>
			{/* ---------------- HEADER ---------------- */}

			<div className="d-flex card-header justify-content-between mb-3">
				<h6 className="fw-bold">Top Performing Staff</h6>

				<button
					className="btn btn-link p-0 text-decoration-none"
					onClick={() => {
						setShowModal(true);
					}}
				>
					View All
				</button>
			</div>

			{/* ---------------- CARD BODY ---------------- */}

			{tableLoading ? (
				<div
					style={{
						minHeight: "160px",
						display: "flex",
						justifyContent: "center",
						alignItems: "center",
					}}
				>
					<Spin size="large" />
				</div>
			) : staffList.length === 0 ? (
				<div
					className="d-flex justify-content-center gap-2 align-items-center text-muted"
					style={{
						minHeight: "160px",
					}}
				>
					<TeamOutlined /> No Top Performing Staff Found
				</div>
			) : (
				<div className="d-flex gap-3 flex-column">
					{staffList.slice(0, 5).map((data) => (
						<div key={data.employeeNo} className="d-flex align-items-center gap-3">
							{/* NAME */}

							<span
								title={data.name}
								className="fw-medium fs-12 text-nowrap text-truncate"
								style={{
									width: "90px",
									cursor: "pointer",
								}}
							>
								{data.name}
							</span>

							{/* DESIGNATION */}

							<span
								title={data.designation}
								className="text-muted fs-12 text-truncate"
								style={{
									width: "100px",
									cursor: "pointer",
								}}
							>
								{data.designation}
							</span>

							{/* PROGRESS BAR */}

							<div className="flex-grow-1">
								<div
									className="progress"
									style={{
										height: "7px",
									}}
								>
									<div
										className="progress-bar bg-success"
										style={{
											width: `${Math.min(data.performanceScore, 100)}%`,
										}}
									/>
								</div>
							</div>

							{/* PERCENTAGE */}

							<span
								className="fs-12 fw-medium"
								style={{
									width: "50px",
								}}
							>
								{data.performanceScore.toFixed(0)}%
							</span>
						</div>
					))}
				</div>
			)}

			{/* ---------------- MODAL ---------------- */}

			{showModal && (
				<div
					className="modal  fade show d-block "
					tabIndex={-1}
					style={{
						background: "rgba(0,0,0,0.5)",
					}}
				>
					<div style={{ top: "6%" }} className="modal-dialog modal-lg ">
						<div className="modal-content ">
							{/* HEADER */}

							<div className="modal-header">
								<h5 className="modal-title">Top Performing Staff</h5>

								<button type="button" className="btn-close" onClick={() => setShowModal(false)} />
							</div>

							{/* BODY */}

							<div className="modal-body">
								<div className="table-responsive " style={{ scrollbarWidth: "thin" }}>
									<table
										style={{ userSelect: "none" }}
										className="table   table-light align-middle table-bordered mb-0"
									>
										<thead>
											<tr>
												<th>No</th>
												<th>Name</th>
												<th>Designation</th>
												<th>Location</th>
												<th>Performance</th>
											</tr>
										</thead>

										<tbody>
											{tableLoading ? (
												Array.from({ length: 9 }).map((_, index) => (
													<tr key={index}>
														<td>
															<Skeleton.Input active size="small" />
														</td>

														<td>
															<Skeleton.Input active size="small" />
														</td>

														<td>
															<Skeleton.Input active size="small" />
														</td>

														<td>
															<Skeleton.Input active size="small" />
														</td>

														<td>
															<Skeleton.Input active size="small" />
														</td>
													</tr>
												))
											) : staffList.length === 0 ? (
												<tr>
													<td colSpan={5} className="text-center text-muted py-4">
														<div
															style={{ height: "100px" }}
															className="d-flex align-items-center justify-content-center gap-2"
														>
															<TeamOutlined />
															No Top Performing Staff Found
														</div>
													</td>
												</tr>
											) : (
												staffList.map((data, index) => (
													<tr key={index}>
														<td>{data.rank}.</td>

														<td>{data.name}</td>

														<td>
															<div
																className="text-truncate"
																style={{
																	maxWidth: "190px",
																	whiteSpace: "nowrap",
																	overflow: "hidden",
																	cursor: "pointer",
																}}
																title={data.designation}
															>
																{data.designation}
															</div>
														</td>

														<td>{data.location}</td>

														<td>
															<div className="d-flex align-items-center gap-2">
																<div
																	className="progress flex-grow-1"
																	style={{
																		height: "6px",
																	}}
																>
																	<div
																		className="progress-bar bg-success"
																		style={{
																			width: `${Math.min(data.performanceScore, 100)}%`,
																		}}
																	/>
																</div>

																<span>{data.performanceScore.toFixed(0)}%</span>
															</div>
														</td>
													</tr>
												))
											)}
										</tbody>
									</table>
								</div>
								{/* Pagination */}
								<div className="d-flex flex-wrap justify-content-between align-items-center gap-3 mt-3">
									{/* Page Indicater */}
									<div className="text-muted small fw-medium ">
										Page <span className="text-primary fw-bold">{page}</span> of{" "}
										<span className=" fw-bold">{totalPages}</span>
									</div>
									{/* RIGHT SIDE */}

									<div className="d-flex justify-content-center align-items-center gap-2 flex-wrap">
										{/* FIRST */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === 1}
											onClick={() => fetchTopPerformersList(1)}
										>
											First
										</button>

										{/* PREVIOUS */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === 1}
											onClick={() => fetchTopPerformersList(page - 1)}
										>
											Prev
										</button>

										{/* PAGE NUMBERS */}

										{Array.from({ length: totalPages }, (_, index) => index + 1)
											.slice(Math.max(page - 3, 0), Math.min(page + 2, totalPages))
											.map((pageNumber) => (
												<button
													key={pageNumber}
													className={`btn btn-sm ${page === pageNumber ? "btn-primary" : "btn-outline-primary"}`}
													onClick={() => fetchTopPerformersList(pageNumber)}
												>
													{pageNumber}
												</button>
											))}

										{/* NEXT */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === totalPages}
											onClick={() => fetchTopPerformersList(page + 1)}
										>
											Next
										</button>

										{/* LAST */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === totalPages}
											onClick={() => fetchTopPerformersList(totalPages)}
										>
											Last
										</button>
									</div>
								</div>
							</div>
						</div>
					</div>
				</div>
			)}
		</div>
	);
};

export default TopPerformersStaff;

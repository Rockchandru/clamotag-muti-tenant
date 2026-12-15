import { TeamOutlined } from "@ant-design/icons";
import { Skeleton, Spin } from "antd";
import type { ApexOptions } from "apexcharts";
import { useEffect, useState } from "react";
import Chart from "react-apexcharts";
import api from "../../../api";

type Props = {
	location?: string;
	fromDate?: string;
	toDate?: string;
	clientCode?: string | null;
};

type RoleDataType = {
	label: string;
	percentage: number;
	count: number;
	color: string;
};

type RoleListType = {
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
	totalEmployees: number;
	compliancePercent: number;
	avgPerformanceScore: number;
};

const colors = ["#0d6efd", "#ffc107", "#6f42c1", "#8c7ae6", "#adb5bd"];

const StaffRollCompliance = ({ location, fromDate, toDate, clientCode }: Props) => {
	const [roleData, setRoleData] = useState<RoleDataType[]>([]);
	const [roleList, setRoleList] = useState<RoleListType[]>([]);
	const [tableLoading, setTableLoading] = useState(false);

	const [showModal, setShowModal] = useState(false);
	// Pagination
	const [page, setPage] = useState(1);
	const [totalPages, setTotalPages] = useState(1);

	/* API */

	useEffect(() => {
		if (fromDate && toDate && new Date(fromDate) > new Date(toDate)) {
			setRoleData([]);
			setRoleList([]);
			setTotalPages(1);
			setPage(1);
			return;
		}
		fetchRoleComplianceList(1);
		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [location, fromDate, toDate, clientCode]);


	/* ---------------- MODAL LIST ---------------- */

	async function fetchRoleComplianceList(currentPage = 1) {
		try {
			setTableLoading(true);
			const responseData = await api.get("/performance/compliance", {
				params: {
					from: fromDate,
					to: toDate,
					location: location || "",
					page: currentPage,
					pageSize: 10,
				},
			});
			const data = responseData?.data?.data || [];
			setRoleList(data);
			const topRoles = data.slice(0, 5).map((item:any, index:any) => ({
				label: item.designation,
				percentage: item.avgPerformanceScore,
				count: item.totalEmployees,
				color: colors[index % colors.length],
			}));

			setRoleData(topRoles);
			setTotalPages(responseData?.data?.totalPages || 1);
			setPage(responseData?.data?.page || 1);
		} catch (error) {
			console.log("Role compliance fetch failed:", error);
			setRoleData([]);
		} finally {
			setTableLoading(false);
		}
	}

	/* Chart */

	const chartOptions: ApexOptions = {
		chart: {
			type: "donut",
		},

		labels: roleData.map((r) => r.label),

		legend: {
			show: false,
		},

		dataLabels: {
			enabled: false,
		},

		colors: roleData.map((r) => r.color),

		plotOptions: {
			pie: {
				donut: {
					size: "55%",
				},
			},
		},
	};

	const chartSeries = roleData.map((r) => r.count);

	return (
		<div className="card d-flex justify-content-center  p-3 shadow-sm ">
			{/* Header */}

			<div className="d-flex card-header justify-content-between align-items-center mb-3">
				<h6 className="mb-0">Staff by Role Compliance</h6>

				<button
					className="btn btn-link p-0 text-decoration-none"
					onClick={() => {
						setShowModal(true);
					}}
				>
					View All
				</button>
			</div>

			{/* Loading */}

			{tableLoading ? (
				<div
					style={{
						minHeight: "170px",
						display: "flex",
						justifyContent: "center",
						alignItems: "center",
					}}
				>
					<Spin size="large" />
				</div>
			) : roleData.length === 0 ? (
				<div
					className="d-flex justify-content-center gap-2 align-items-center text-muted"
					style={{
						minHeight: "169px",
					}}
				>
					<TeamOutlined /> No Staff by Role Compliance
				</div>
			) : (
				<div className="d-flex card-body align-items-center justify-content-center gap-3">
					{/* Chart */}

					<div
						style={{
							width: "150px",
						}}
					>
						<Chart options={chartOptions} series={chartSeries} type="donut" width="100%" />
					</div>

					{/* Legend */}

					<div className="d-flex flex-column justify-content-center  gap-2 w-100">
						{roleData.map((item, index) => (
							<div key={index} className="d-flex justify-content-between align-items-center">
								<div className="d-flex align-items-center gap-2">
									<span
										style={{
											width: "10px",
											height: "10px",
											backgroundColor: item.color,
											borderRadius: "50%",
											display: "inline-block",
										}}
									/>

									<span
										className="fs-12 text-truncate"
										style={{
											maxWidth: "120px",
										}}
										title={item.label}
									>
										{item.label}
									</span>
								</div>

								<div className="d-flex gap-2">
									<div className="fs-12 fw-semibold">{item.count}</div>

									<div className="fs-11 text-muted">{Math.floor(item.percentage)}%</div>
								</div>
							</div>
						))}
					</div>
				</div>
			)}

			{/* Modal */}

			{showModal && (
				<div
					className="modal fade show d-block"
					tabIndex={-1}
					style={{
						background: "rgba(0,0,0,0.5)",
					}}
				>
					<div style={{ top: "6%" }} className="modal-dialog modal-lg">
						<div className="modal-content">
							<div className="modal-header">
								<h5 className="modal-title">Staff by Role Compliance</h5>

								<button type="button" className="btn-close" onClick={() => setShowModal(false)} />
							</div>

							<div className="modal-body">
								<table
									style={{ userSelect: "none" }}
									className="table  text-center table-light align-middle table-bordered mb-0"
								>
									<thead>
										<tr>
											<th>No</th>
											<th className="text-start">Role</th>
											{location && <th>Location</th>}
											<th>Total Employees</th>
											<th>Compliance</th>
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
												</tr>
											))
										) : roleList.length === 0 ? (
											<tr>
												<td colSpan={location ? 5 : 4} className="text-center text-muted py-4">
													<div
														style={{ height: "100px" }}
														className="d-flex justify-content-center align-items-center gap-2"
													>
														<TeamOutlined />
														No Staff by Role Compliance
													</div>
												</td>
											</tr>
										) : (
											roleList.map((item, index) => (
												<tr key={index}>
													<td className="text-center">{(page - 1) * 10 + index + 1}.</td>

													<td className="text-center">
														<div
															className="text-truncate text-start"
															style={{
																maxWidth: "200px",
															}}
															title={item.designation}
														>
															{item.designation}
														</div>
													</td>
													{location && <td>{location}</td>}

													<td>
														<div className="d-flex justify-content-center align-items-center gap-2">
															<span>{item.totalEmployees}</span>
															<TeamOutlined />
														</div>
													</td>
													<td>{Math.floor(item.avgPerformanceScore)}%</td>
												</tr>
											))
										)}
									</tbody>
								</table>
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
											onClick={() => fetchRoleComplianceList(1)}
										>
											First
										</button>

										{/* PREVIOUS */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === 1}
											onClick={() => fetchRoleComplianceList(page - 1)}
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
													onClick={() => fetchRoleComplianceList(pageNumber)}
												>
													{pageNumber}
												</button>
											))}

										{/* NEXT */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === totalPages}
											onClick={() => fetchRoleComplianceList(page + 1)}
										>
											Next
										</button>

										{/* LAST */}

										<button
											className="btn btn-sm btn-outline-primary"
											disabled={page === totalPages}
											onClick={() => fetchRoleComplianceList(totalPages)}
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

export default StaffRollCompliance;

import {
	CalendarOutlined,
	DeleteOutlined,
	EnvironmentOutlined,
	ExclamationCircleOutlined,
	GlobalOutlined,
	IdcardOutlined,
	NumberOutlined,
	TagOutlined,
	UserOutlined,
	UserSwitchOutlined,
} from "@ant-design/icons";
import { Alert, Avatar, Button, ConfigProvider, Descriptions, Modal, Skeleton, Tag, theme as antdTheme } from "antd";
import { useEffect, useState } from "react";
import { useSelector } from "react-redux";
import { useNavigate, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import Can from "../../../core/rbac/Can";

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

const ViewStaff = () => {
	/* Params */
	const { employeeNumber } = useParams();

	/* Navigate */
	const navigate = useNavigate();

	/* Modal */
	const [modal, contextHolder] = Modal.useModal();

	/* States */
	const [staff, setStaff] = useState<Staff | null>(null);
	const [loading, setLoading] = useState(false);
	const [error, setError] = useState("");

	// Theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	/* Fetch Staff */
	const fetchStaff = async () => {
		try {
			setLoading(true);
			setError("");

			const res = await api.get("/staffs/search", {
				params: {
					employeeNumber,
				},
			});

			const data = res.data?.[0];

			if (!data) {
				setError("Staff not found");
				return;
			}

			setStaff(data);
		} catch (err: any) {
			console.error(err);

			setError(err?.response?.data?.message || "Failed to fetch staff details");
		} finally {
			setLoading(false);
		}
	};

	/* Initial Load */
	useEffect(() => {
		if (employeeNumber) {
			fetchStaff();
		}
		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [employeeNumber]);

	const getInitials = (name: string) => {
		return name
			.split(" ")
			.map((word) => word[0])
			.slice(0, 2)
			.join("")
			.toUpperCase();
	};

	const getAvatarColor = (name: string) => {
		const colors = [
			"#177DDC", // Blue
			"#3C9AE8",

			"#49AA19", // Green
			"#6ABE39",

			"#642AB5", // Purple
			"#854ECA",

			"#D87A16", // Orange
			"#FAAD14",

			"#C73B7B", // Pink
			"#E0529C",

			"#08979C", // Cyan
			"#13A8A8",

			"#2B4ACB", // Indigo
			"#597EF7",

			"#595959", // Gray
			"#8C8C8C",

			"#A61D24", // Red
			"#CF1322",

			"#7CB305", // Lime
			"#95DE64",

			"#AD6800", // Gold
			"#D89614",

			"#0050B3", // Deep Blue
			"#1D39C4",

			"#531DAB", // Deep Purple
			"#722ED1",
		];

		let hash = 0;

		for (let i = 0; i < name.length; i++) {
			hash = name.charCodeAt(i) + ((hash << 5) - hash);
		}

		return colors[Math.abs(hash) % colors.length];
	};
	/* Delete funtion */
	const handleDelete = async () => {
		try {
			await api.delete("/staffs", {
				data: {
					employeeNumber,
				},
			});
			toast.success(`Staff ${employeeNumber} deleted successfully`);
			navigate("/staffs");
		} catch (err: any) {
			setError(err?.response?.data?.message || "Failed to delete staff");
		}
	};

	const showDeleteConfirm = () => {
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
				await handleDelete();
			},
		});
	};

	return (
		<div className="card border-1 shadow-sm mt-3 bg-body">
			{/* Header */}
			<div className="card-header bg-transparent border-0 pt-4 px-4 d-flex justify-content-between align-items-center flex-wrap gap-2">
				<h4 className="mb-0 fw-medium">
					<UserOutlined className="me-2" />
					View Staff
				</h4>
				<div className="d-flex gap-2">
					<Can action="delete" module="staff_management">
						<Button danger type="primary" size="large" icon={<DeleteOutlined />} onClick={showDeleteConfirm}>
						Delete Staff
					</Button>
					</Can>
					<Can action="edit" module="staff_management" >
						<Button type="primary" size="large" onClick={() => navigate(`/staffs/edit/${employeeNumber}`)}>
						<UserSwitchOutlined />
						Edit Staff
					</Button>
					</Can>
				</div>
			</div>

			<div className="card-body  p-4">
				{/* Error */}
				{error && (
					<div className="mb-3">
						<Alert message={error} type="error" showIcon closable />
					</div>
				)}

				{/* Loading */}
				{loading ? (
					<div className="p-3">
						<Skeleton active />
					</div>
				) : (
					staff && (
						<div className="row g-4">
							{/* Profile Card */}
							<div className="col-lg-4">
								<div className="card border-1  shadow-sm h-100 bg-body-secondary">
									<div className="card-body d-flex flex-column  align-items-center justify-content-center text-center">
										<Avatar
											size={100}
											className=" border-2"
											style={{
												backgroundColor: getAvatarColor(staff.name),
												margin: "10px 0px",
												fontSize: "2rem",
												fontWeight: 600,
												letterSpacing: "2px",
											}}
										>
											{getInitials(staff.name)}
										</Avatar>

										<h4 className="fw-bold mb-1">{staff.name}</h4>

										<p className="text-muted mb-2">{staff.designation}</p>

										<Tag
											color={staff.statusOfTheEmp === "" ? "success" : "error"}
											className={`px-3 btn  py-1 active ${staff.statusOfTheEmp === "" ? "btn-success" : "btn-danger"}`}
											style={{ userSelect: "none" }}
										>
											{staff.statusOfTheEmp === "" ? "ACTIVE" : "INACTIVE"}
										</Tag>
									</div>
								</div>
							</div>
							{/* Modal Holder */}
							{contextHolder}
							{/* Details */}
							<div className="col-lg-8">
								<div className="card h-100 border-1 shadow-sm bg-body-secondary">
									<div className="card-body">
										<h5 className="fw-semibold mb-4">Staff Information</h5>

										<ConfigProvider
											theme={{
												algorithm: theme === "light" ? antdTheme.defaultAlgorithm : antdTheme.darkAlgorithm,
											}}
										>
											<Descriptions column={1} bordered size="middle">
												<Descriptions.Item
													label={
														<span>
															<NumberOutlined className="me-2" />
															Employee Number
														</span>
													}
												>
													{staff.employeeNumber}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<IdcardOutlined className="me-2" />
															Card Number
														</span>
													}
												>
													{staff.cardNumber}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<UserOutlined className="me-2" />
															Name
														</span>
													}
												>
													{staff.name}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<TagOutlined className="me-2" />
															Client Code
														</span>
													}
												>
													{staff.clientCode}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<UserSwitchOutlined className="me-2" />
															Designation
														</span>
													}
												>
													{staff.designation}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<EnvironmentOutlined className="me-2" />
															Location
														</span>
													}
												>
													{staff.location}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<EnvironmentOutlined className="me-2" />
															State
														</span>
													}
												>
													{staff.state}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<GlobalOutlined className="me-2" />
															Country
														</span>
													}
												>
													{staff.country}
												</Descriptions.Item>

												<Descriptions.Item
													label={
														<span>
															<CalendarOutlined className="me-2" />
															Date of Adding
														</span>
													}
												>
													{new Date(staff.dateOfAdding).toLocaleDateString("en-IN")}
												</Descriptions.Item>
											</Descriptions>
										</ConfigProvider>
									</div>
								</div>
							</div>
						</div>
					)
				)}
			</div>
		</div>
	);
};

export default ViewStaff;

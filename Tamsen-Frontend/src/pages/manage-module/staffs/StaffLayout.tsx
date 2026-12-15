import { AppstoreOutlined, UnorderedListOutlined, UploadOutlined, UserAddOutlined } from "@ant-design/icons";
import { Tooltip } from "antd";

import { NavLink, Outlet, useNavigate } from "react-router";
import Can from "../../../core/rbac/Can";


const StaffLayout = () => {
	const navigate = useNavigate();

	return (
		<div className="page-wrapper">
			<div className="content">
				<div className="bg-body-secondary d-flex justify-content-between align-items-center border rounded py-3 pt-4 px-3 shadow-lg">
					<div className="d-flex align-items-center flex-wrap gap-2">
						<h2 className="h4 mb-0">Staff Management</h2>
					</div>
					<div className="d-flex gap-3 flex-wrap">
						{/* Add Staff */}
						<Can action="create" module="staff_management">
								<NavLink
							viewTransition
							to="add"
							className={({ isActive }) =>
								`btn  btn-secondary  ${isActive ? "btn-secondary" : "btn-outline-secondary"}`
							}
						>
							<UserAddOutlined className="pe-1 " />
							Add Staff
						</NavLink>
					</Can>

						{/* Bulk Upload */}
						<Can action="edit" module="staff_management" >
								<NavLink
							viewTransition
							to="bulk/uploads"
							className={({ isActive }) => `btn  btn-primary  ${isActive ? "btn-primary" : "btn-outline-primary"}`}
						>
							<UploadOutlined className="pe-1" />
							Bulk Uploads
						</NavLink>
					</Can>
						{/* Toggle Button */}
						<div className="btn-group shadow-sm" role="group">
							<Tooltip title={"List"}>
								<NavLink
									to="/staffs"
									end
									className={({ isActive }) => `btn ${isActive ? "btn-primary" : "btn-outline-primary"}`}
								>
									<UnorderedListOutlined className="me-1" />
								</NavLink>
							</Tooltip>

							<Tooltip title="Grid">
								<NavLink
									to="grid/view"
									end
									className={({ isActive }) => `btn ${isActive ? "btn-primary" : "btn-outline-primary"}`}
								>
									<AppstoreOutlined className="me-1" />
								</NavLink>
							</Tooltip>
						</div>
						<button onClick={() => navigate(-1)} className="btn btn-outline-danger btn-lg">
							Back
						</button>
					</div>
				</div>

				{/* Child Routes Render  */}
				<Outlet />
			</div>
		</div>
	);
};

export default StaffLayout;

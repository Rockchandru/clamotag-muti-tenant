import { Route, Routes } from "react-router-dom";
import AuthFeature from "../layouts/authFeature";
import Feature from "../layouts/feature";
import { authRoutes, publicRoutes } from "./router.link";

// Protected Route - Changed by Rajesh
import Error401 from "../pages/authentication/error-401/error401";
import AddStaff from "../pages/manage-module/staffs/AddStaff";
import EditStaff from "../pages/manage-module/staffs/EditStaff";
import StaffGrid from "../pages/manage-module/staffs/StaffGrid";
import StaffLayout from "../pages/manage-module/staffs/StaffLayout";
import Staffs from "../pages/manage-module/staffs/staffs";
import StaffsBulkUpload from "../pages/manage-module/staffs/StaffsBulkUpload";
import ViewStaff from "../pages/manage-module/staffs/ViewStaff";
import { all_routes } from "./all_routes";
import ProtectedRoute from "./ProtectedRoute";

const ALLRoutes: React.FC = () => {
	return (
		<>
			{/* Protected Routes - Rajesh */}
			<Routes>
				<Route element={<ProtectedRoute />}>
					<Route element={<Feature />}>
						{publicRoutes.map((route, idx) => (
							<Route path={route.path} element={route.element} key={idx} />
						))}
						<Route path="/staffs" element={<StaffLayout />}>
							<Route index element={<Staffs />} />
							<Route path={all_routes.staffAdd} element={<AddStaff />} />
							<Route path={all_routes.staffEdit} element={<EditStaff />} />
							<Route path={all_routes.viewStaffs} element={<ViewStaff />} />
							<Route path={all_routes.staffGridView} element={<StaffGrid />} />
							<Route path={all_routes.staffBulkUpload} element={<StaffsBulkUpload />} />
						</Route>
					</Route>
				</Route>

				<Route element={<AuthFeature />}>
					{authRoutes.map((route, idx) => (
						<Route path={route.path} element={route.element} key={idx} />
					))}
				</Route>

				{/* 404 Route - rajesh */}
				<Route path="*" element={<Error401 />} />
			</Routes>
		</>
	);
};

export default ALLRoutes;

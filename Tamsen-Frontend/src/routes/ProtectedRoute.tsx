import { Navigate, Outlet } from "react-router-dom";
import { all_routes } from "./all_routes";
import { clearAuthStorage, hasValidAccessToken } from "../core/auth/authStorage";

const ProtectedRoute = () => {
	if (!hasValidAccessToken()) {
		clearAuthStorage();
		return <Navigate to={all_routes.login} replace />;
	}

	return <Outlet />;
};

export default ProtectedRoute;

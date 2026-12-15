import React from "react";
import { Link, useLocation } from "react-router-dom";
import { all_routes } from "../../routes/all_routes";

const AdminTabs: React.FC = () => {
	const location = useLocation();
	const pathname = location.pathname;

	const tabs = [
		{ label: "Tenants", route: all_routes.tenant },
		{ label: "Hierarchy Overview", route: all_routes.hierarchyOverview },
		{ label: "Regions", route: all_routes.regionManagement },
		{ label: "Companies", route: all_routes.companyManagement },
		{ label: "Branches", route: all_routes.branchManagement },
		{ label: "Modules", route: all_routes.moduleManagement },
		{ label: "Roles & Permissions", route: all_routes.rolesAndPermissions },
		{ label: "Users", route: all_routes.userManagement },
	];

	return (
		<ul className="nav nav-tabs nav-solid-primary mb-3 border-bottom pb-4 mb-4 d-flex align-items-center gap-2">
			{tabs.map((tab) => (
				<li className="nav-item" key={tab.route}>
					<Link
						to={tab.route}
						className={`nav-link border rounded fw-semibold${pathname === tab.route ? " active" : ""}`}
					>
						{tab.label}
					</Link>
				</li>
			))}
		</ul>
	);
};

export default AdminTabs;

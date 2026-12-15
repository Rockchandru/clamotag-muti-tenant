import type { ReactNode } from "react";

import type { ModuleName } from "./modules";

import { useModuleAccess } from "./useModuleAccess";
import { useAppSelector } from "../redux/store";

import Error403 from "../../pages/authentication/error-403/error403";

interface RequireModuleAccessProps {
  module: ModuleName;
  action?: "view" | "create" | "edit" | "delete" | "all";
  masterAdminOnly?: boolean;
  children: ReactNode;
}

const RequireModuleAccess = ({
  module,
  action = "view",
  masterAdminOnly = false,
  children,
}: RequireModuleAccessProps) => {
  const access = useModuleAccess();
  const userType = useAppSelector((state) => state.auth.user?.userType);

  if ((masterAdminOnly && userType !== "MASTERADMIN") || !access.can(module, action)) {
    return <Error403 />;
  }

  return <>{children}</>;
};

export default RequireModuleAccess;

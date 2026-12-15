import type { LoginResponse } from "../../pages/authentication/Login/loginTypes";
import type { ModuleName } from "./modules";

export type ModuleAction = "view" | "create" | "edit" | "delete" | "all";

export const createModuleAccess = (user: LoginResponse | null) => {
  const isSuperAdmin = user?.isSuperAdmin === true;

  const modules = user?.modules ?? [];

  const getModule = (moduleName: ModuleName) => {
    return modules.find((module) => module.moduleName.toLowerCase() === moduleName.toLowerCase());
  };

  const can = (moduleName: ModuleName, action: ModuleAction): boolean => {
    if (isSuperAdmin) {
      return true;
    }

    const module = getModule(moduleName);

    if (!module) {
      return false;
    }

    switch (action) {
      case "view":
        return module.canView;

      case "create":
        return module.canCreate;

      case "edit":
        return module.canEdit;

      case "delete":
        return module.canDelete;

      case "all":
        return module.canAll;

      default:
        return false;
    }
  };

  const canView = (moduleName: ModuleName) => can(moduleName, "view");

  const canCreate = (moduleName: ModuleName) => can(moduleName, "create");

  const canEdit = (moduleName: ModuleName) => can(moduleName, "edit");

  const canDelete = (moduleName: ModuleName) => can(moduleName, "delete");

  const canAll = (moduleName: ModuleName) => can(moduleName, "all");

  return {
    can,
    canView,
    canCreate,
    canEdit,
    canDelete,
    canAll,
  };
};

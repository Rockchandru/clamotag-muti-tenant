import type { ReactNode } from "react";

import type { ModuleName } from "./modules";

import { type ModuleAction } from "./moduleAccess";

import { useModuleAccess } from "./useModuleAccess";

interface CanProps {
  module: ModuleName;
  action: ModuleAction;
  children: ReactNode;
  fallback?: ReactNode;
}

const Can = ({ module, action, children, fallback = null }: CanProps) => {
  const access = useModuleAccess();

  if (!access.can(module, action)) {
    return fallback;
  }

  return children;
};

export default Can;

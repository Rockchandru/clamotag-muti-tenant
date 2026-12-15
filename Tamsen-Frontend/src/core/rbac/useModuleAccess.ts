import { useMemo } from "react";

import { useAppSelector } from "../redux/store";

import { createModuleAccess } from "./moduleAccess";

export const useModuleAccess = () => {
  const user = useAppSelector((state) => state.auth.user);

  return useMemo(() => createModuleAccess(user), [user]);
};

export const MODULE = {
  MAIN: "main",

  ADMINISTRATION: "administration",

  ASSESSMENT_SYSTEM: "assessment_system",

  STAFF_MANAGEMENT: "staff_management",

  REPORTS: "reports",

  EMAIL_MANAGEMENT: "email_management",

  MANAGE: "manage",
} as const;

export type ModuleName = (typeof MODULE)[keyof typeof MODULE];

export interface ModuleAccessData {
  moduleId: number;
  moduleName: string;
  description: string;

  canCreate: boolean;
  canEdit: boolean;
  canDelete: boolean;
  canView: boolean;
  canAll: boolean;
}
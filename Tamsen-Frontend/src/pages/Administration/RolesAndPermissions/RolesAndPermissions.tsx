import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import Can from "../../../core/rbac/Can";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

/* ---------------------------------- Types --------------------------------- */
export interface Role {
  id: number;
  roleName: string;
  description: string;
  status: string;
  tenantId: number;
  isSystemRole: boolean;
}

export interface RolesResponse {
  success: boolean;
  data: Role[];
  message?: string;
}

export interface CreateRolePayload {
  roleName: string;
  description: string;
  status: string;
}

export interface RoleErrors {
  roleName: string;
  description: string;
  status: string;
}

/* ----------------------------- Permission Type ---------------------------- */

export interface PermissionResponse {
  success: boolean;
  message: string;
  data: PermissionItem[];
}

interface PermissionItem {
  moduleId: number;
  moduleName: string;
  canCreate: boolean;
  canEdit: boolean;
  canDelete: boolean;
  canView: boolean;
  canAll: boolean;
  permissions: null;
}

/* ---------------------------------- Types --------------------------------- */

const RolesAndPermissions = () => {
  /* -------------------------------- Auth User ------------------------------- */
  const { tenantId, tenants, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

  /* ----------------------------- Get Roles Query ---------------------------- */
  const { data, isLoading, isError } = useQuery<RolesResponse>({
    queryKey: ["roles", tenantId],

    enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),

    queryFn: async () => {
      if (isMasterAdmin && !tenantId) {
        const responses = await Promise.all(
          tenants.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/roles`)),
        );
        return { data: responses.flatMap((response) => response.data?.data ?? []) } as RolesResponse;
      }
      const response = await api.get(`/tenants/${tenantId}/roles`);

      return response.data;
    },

    placeholderData: undefined,
  });

  useEffect(() => {
    if (isError) {
      toast.error("Failed to load roles", {
        toastId: "roles-fetch-error",
      });
    }
  }, [isError]);

  /* ------------------------------- Roles State ------------------------------ */
  const [search, setSearch] = useState("");
  /* ------------------------------- Role List: ------------------------------- */
  const roles = useMemo(() => data?.data ?? [], [data]);

  /* --------------------------------- filteredRoles --------------------------------- */
  const searchText = search.trim().toLowerCase();

  const filteredRoles = useMemo(() => {
    return roles.filter(
      (role) =>
        role.roleName.toLowerCase().includes(searchText) || (role.description ?? "").toLowerCase().includes(searchText),
    );
  }, [roles, searchText]);

  /* ---------------------------- Create Role State --------------------------- */
  const [formData, setFormData] = useState<CreateRolePayload>({
    roleName: "",
    description: "",
    status: "Active",
  });

  const [errors, setErrors] = useState<RoleErrors>({
    roleName: "",
    description: "",
    status: "",
  });

  /* ------------------------------- Edit State ------------------------------- */
  const [selectedRole, setSelectedRole] = useState<Role | null>(null);

  const [editFormData, setEditFormData] = useState<CreateRolePayload>({
    roleName: "",
    description: "",
    status: "Active",
  });

  const [editErrors, setEditErrors] = useState<RoleErrors>({
    roleName: "",
    description: "",
    status: "",
  });

  /* ------------------------------ Delete State ------------------------------ */
  const [roleToDelete, setRoleToDelete] = useState<Role | null>(null);

  /* ------------------------------- Validation ------------------------------- */
  const validateForm = () => {
    const newErrors = {
      roleName: "",
      description: "",
      status: "",
    };

    let isValid = true;

    if (!formData.roleName.trim()) {
      newErrors.roleName = "Role Name is required";

      isValid = false;
    }

    if (!formData.description.trim()) {
      newErrors.description = "Description is required";

      isValid = false;
    }

    setErrors(newErrors);
    if (!isValid) {
      toast.error("Please fix validation errors.", {
        toastId: "role-validation",
      });
    }

    return isValid;
  };

  /* ------------------------------ validateField ----------------------------- */
  const validateField = (field: keyof CreateRolePayload, value: string) => {
    let error = "";

    switch (field) {
      case "roleName":
        if (!value.trim()) {
          error = "Role Name is required";
        }
        break;

      case "description":
        if (!value.trim()) {
          error = "Description is required";
        }
        break;
    }

    setErrors((prev) => ({
      ...prev,
      [field]: error,
    }));
  };

  /* ----------------------------- Create Mutation ---------------------------- */
  const queryClient = useQueryClient();

  const createRoleMutation = useMutation({
    mutationFn: async (payload: CreateRolePayload) => {
      const response = await api.post(`/tenants/${tenantId}/roles`, payload);

      return response.data;
    },

    onSuccess: (response) => {
      toast.success(response.message ?? "Role created successfully");

      queryClient.invalidateQueries({
        queryKey: ["roles", tenantId],
      });

      queryClient.invalidateQueries({
        queryKey: ["assignable-roles"],
      });

      resetCreateForm();

      const modal = document.getElementById("createRoleModal");

      if (modal) {
        const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

        modalInstance?.hide();
      }
    },
    onError: (error: any) => {
      toast.error(error?.response?.data?.message ?? "Failed to create role", {
        toastId: "create-role-error",
      });
    },
  });

  /* ----------------------------- Update Mutation ---------------------------- */
  const updateRoleMutation = useMutation({
    mutationFn: async ({ roleId, payload }: { roleId: number; payload: CreateRolePayload }) => {
      const response = await api.put(`/tenants/${tenantId}/roles/${roleId}`, payload);

      return response.data;
    },

    onSuccess: (response) => {
      toast.success(response.message ?? "Role updated successfully");

      queryClient.invalidateQueries({
        queryKey: ["roles", tenantId],
      });

      queryClient.invalidateQueries({
        queryKey: ["assignable-roles"],
      });

      resetEditForm();

      const modal = document.getElementById("editRoleModal");

      if (modal) {
        const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

        modalInstance?.hide();
      }
    },
    onError: (error: any) => {
      toast.error(error?.response?.data?.message ?? "Failed to update role", { toastId: "Failed to update role" });
    },
  });

  /* ----------------------------- Delete Mutation ---------------------------- */
  const deleteRoleMutation = useMutation({
    mutationFn: async (roleId: number) => {
      const response = await api.delete(`/tenants/${tenantId}/roles/${roleId}`);

      return response.data;
    },

    onSuccess: (response) => {
      toast.success(response.message ?? "Role deleted successfully");

      queryClient.invalidateQueries({
        queryKey: ["roles", tenantId],
      });

      queryClient.invalidateQueries({
        queryKey: ["assignable-roles"],
      });

      setRoleToDelete(null);

      const modal = document.getElementById("deleteRoleModal");

      if (modal) {
        const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

        modalInstance?.hide();
      }
    },

    onError: (error: any) => {
      toast.error(error.response?.data?.message ?? "Failed to delete role");
    },
  });

  /* ----------------------------- Edit Validation ---------------------------- */
  const validateEditForm = () => {
    const newErrors = {
      roleName: "",
      description: "",
      status: "",
    };

    let isValid = true;

    if (!editFormData.roleName.trim()) {
      newErrors.roleName = "Role Name is required";

      isValid = false;
    }

    if (!editFormData.description.trim()) {
      newErrors.description = "Description is required";

      isValid = false;
    }

    if (!isValid) {
      toast.error("Please fix validation errors.", {
        toastId: "edit-role-validation",
      });
    }

    setEditErrors(newErrors);

    return isValid;
  };
  const validateEditField = (field: keyof CreateRolePayload, value: string) => {
    let error = "";

    switch (field) {
      case "roleName":
        if (!value.trim()) {
          error = "Role Name is required";
        }
        break;

      case "description":
        if (!value.trim()) {
          error = "Description is required";
        }
        break;
    }

    setEditErrors((prev) => ({
      ...prev,
      [field]: error,
    }));
  };

  /* ------------------------------ HandleChange ------------------------------ */
  const handleChange = (field: keyof CreateRolePayload, value: string) => {
    setFormData((prev) => ({
      ...prev,
      [field]: value,
    }));

    validateField(field, value);
  };

  /* ---------------------------- handleCreateRole ---------------------------- */
  const handleCreateRole = (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();

    if (!validateForm()) return;
    if (createRoleMutation.isPending) return;

    createRoleMutation.mutate(formData);
  };

  /* ------------------------------- Reset Form ------------------------------- */
  const resetCreateForm = () => {
    setFormData({
      roleName: "",
      description: "",
      status: "Active",
    });

    setErrors({
      roleName: "",
      description: "",
      status: "",
    });
  };
  /* ----------------------------- Reset Edit Form ---------------------------- */
  const resetEditForm = () => {
    setSelectedRole(null);

    setEditFormData({
      roleName: "",
      description: "",
      status: "Active",
    });

    setEditErrors({
      roleName: "",
      description: "",
      status: "",
    });
  };

  /* ------------------------------ Submit Handler ----------------------------- */
  const handleUpdateRole = (e: React.FormEvent) => {
    e.preventDefault();

    if (updateRoleMutation.isPending) return;

    if (!validateEditForm()) return;

    if (!selectedRole) return;

    updateRoleMutation.mutate({
      roleId: selectedRole.id,
      payload: editFormData,
    });
  };

  const handleEditChange = (field: keyof CreateRolePayload, value: string) => {
    setEditFormData((prev) => ({
      ...prev,
      [field]: value,
    }));

    validateEditField(field, value);
  };

  /* ----------------------------- Delete Handler ----------------------------- */
  const handleDeleteRole = () => {
    if (!roleToDelete) return;

    deleteRoleMutation.mutate(roleToDelete.id);
  };

  /* ---------------------------- role-permissions ---------------------------- */

  const [selectedPermissionRole, setSelectedPermissionRole] = useState<Role | null>(null);

  const { data: permissionData, isLoading: permissionLoading } = useQuery<PermissionResponse>({
    queryKey: ["role-permissions", selectedPermissionRole?.id],

    enabled: !!selectedPermissionRole?.id,

    queryFn: async () => {
      const response = await api.get(`auth/roles/${selectedPermissionRole?.id}/permissions`);

      return response.data;
    },

    placeholderData: undefined,
    staleTime: 0, // Always fresh data!
    refetchOnMount: "always", // "always" instead of true
    refetchOnWindowFocus: true,
  });

  /* ------------------------------- permissions ------------------------------ */
  const [permissions, setPermissions] = useState<PermissionItem[]>([]);

  useEffect(() => {
    if (permissionData?.data) {
      setPermissions(permissionData.data);
    }
  }, [permissionData]);

const handlePermissionChange = (
  moduleId: number,
  field: keyof PermissionItem,
  value: boolean
) => {
  setPermissions((prev) =>
    prev.map((item) => {
      if (item.moduleId !== moduleId) return item;

      const updated = {
        ...item,
        [field]: value,
      };

      // All Access toggle
      if (field === "canAll") {
        updated.canAll = value;
        updated.canCreate = value;
        updated.canView = value;
        updated.canEdit = value;
        updated.canDelete = value;
      } else {
        // Individual permission changed
        updated.canAll =
          updated.canCreate &&
          updated.canView &&
          updated.canEdit &&
          updated.canDelete;
      }

      return updated;
    })
  );
};

  /* ------------------------- savePermissionMutation ------------------------- */

  const savePermissionMutation = useMutation({
    mutationFn: async () => {
      if (!selectedPermissionRole?.id) {
        throw new Error("Role not selected");
      }

      const payload = permissions.map((module) => ({
        moduleId: module.moduleId,
        canCreate: module.canCreate,
        canView: module.canView,
        canEdit: module.canEdit,
        canDelete: module.canDelete,
        canAll: module.canAll,
        permissions: module.permissions ?? [],
      }));

      const response = await api.post(`/auth/roles/${selectedPermissionRole.id}/permissions`, payload);

      return response.data;
    },

    onSuccess: (response) => {
      toast.success(response?.message ?? `Permissions updated successfully for ${selectedPermissionRole?.roleName}`, {
        toastId: "permissions-update-success",
      });

      queryClient.invalidateQueries({
        queryKey: ["role-permissions", selectedPermissionRole?.id],
      });

      const modal = document.getElementById("permissionModal");

      if (modal) {
        const modalInstance = (window as any).bootstrap.Modal.getInstance(modal);

        modalInstance?.hide();
      }
    },

    onError: (error: any) => {
      toast.error(error?.response?.data?.message ?? "Failed to update role permissions. Please try again.", {
        toastId: "permissions-update-error",
      });
    },
  });

  /* ---------------------------- ResetPermissions ---------------------------- */
  const resetPermissionState = () => {
    setSelectedPermissionRole(null);
    setPermissions([]);
  };

  /* ----------------------- Activate / Restore mutation ---------------------- */

  const activateRoleMutation = useMutation({
    mutationFn: async (roleId: number) => {
      const response = await api.patch(`/auth/roles/${roleId}/restore`);
      return response.data;
    },

    onSuccess: () => {
      toast.success("Role activated successfully");

      queryClient.invalidateQueries({
        queryKey: ["roles", tenantId],
      });

      queryClient.invalidateQueries({
        queryKey: ["assignable-roles"],
      });
    },

    onError: (error: any) => {
      toast.error(error?.response?.data?.message ?? "Failed to activate role");
    },
  });

  return (
    <>
      {/* ========================
			Start Page Content
		========================= */}
      <div className="page-wrapper">
        {/* Start Content */}
        <div className="content">
          {/* Page Header */}
          <div className="d-flex align-items-center justify-content-between gap-2 mb-4 flex-wrap">
            <div className="breadcrumb-arrow">
              <h4 className="mb-1">Administration</h4>
              <div className="text-end">
                <ol className="breadcrumb m-0 py-0">
                  <li className="breadcrumb-item">
                    <Link to={all_routes.dashboard}>Home</Link>
                  </li>
                  <li className="breadcrumb-item active">Roles & Permissions</li>
                </ol>
              </div>
            </div>
          </div>
          {/* End Page Header */}
          {/* Start Tabs */}
          <AdminTabs />
          <MasterTenantSelector tenantId={tenantId} tenants={tenants} onChange={selectTenant} isLoading={isLoadingTenants} />
          {/* End Tabs */}
          {/* Start form */}
          <form>
            <div className="card mb-0">
              {/* -------------------------------- header ------------------------------- */}
              <div className="card-header py-3">
                <div className="d-flex flex-column flex-md-row justify-content-between align-items-md-center gap-3">
                  <div>
                    <h5 className="mb-0">
                      <i className="ti ti-shield-cog me-2"></i>
                      Roles & Permissions
                    </h5>
                  </div>
                  {/* -------------------------------- Searchbar ------------------------------- */}
                  <div className="d-flex flex-column flex-sm-row gap-3 align-items-stretch">
                    <div className="position-relative">
                      <input
                        type="text"
                        className="form-control pe-5"
                        placeholder="Search roles..."
                        value={search}
                        onChange={(e) => setSearch(e.target.value)}
                        style={{ minWidth: "280px" }}
                      />

                      <i
                        className="ti ti-search position-absolute end-0 top-50 translate-middle-y me-3 text-muted"
                        style={{ pointerEvents: "none" }}
                      />
                    </div>

                    <Can action="create" module="administration">
                       <button
                      type="button"
                      className="btn btn-primary text-nowrap"
                      data-bs-toggle="modal"
                      data-bs-target="#createRoleModal"
                    >
                      <i className="ti ti-plus me-1"></i>
                      Add Role
                    </button>
                   </Can>
                  </div>
                </div>
              </div>
              {/* -------------------------------- header ------------------------------- */}
              {/* -------------------------------- Body ------------------------------- */}
              <div className="card-body">
                {isLoading ? (
                  <div className="d-flex justify-content-center  gap-3 flex-column align-items-center py-5">
                    <span className="spinner-border  text-primary spinner-border me-2" />
                    <h5 className="fw-normal">Loading roles...</h5>
                  </div>
                ) : filteredRoles.length === 0 ? (
                  <div className="text-center py-5">
                    <i className="ti ti-shield-off text-muted" style={{ fontSize: "64px" }} />

                    <h5 className="mt-3 mb-1">No Roles Found</h5>

                    <p className="text-muted">No roles available.</p>
                  </div>
                ) : (
                  <div className="table-responsive mt-3">
                    {/* -------------------------------- Table ------------------------------- */}
                    <table className="table table-hover  table-bordered text-center align-middle">
                      <thead className="table-light">
                        <tr>
                          <th>S.No</th>
                          <th>Role Name</th>
                          <th>Description</th>
                          <th>Status</th>
                          <th>Actions</th>
                        </tr>
                      </thead>
                      <tbody>
                        {filteredRoles.map((role, index) => (
                          <tr key={role.id}>
                            <td>{index + 1}.</td>

                            <td>
                              <div className="fw-semibold">{role.roleName}</div>
                            </td>

                            <td>{role.description}</td>
                            <td>
                              <span
                                style={{ minWidth: "80px" }}
                                className={`badge ${role.status === "Active" ? "bg-success" : "bg-danger"}`}
                              >
                                {role.status}
                              </span>
                            </td>
                            <td className="text-end">
                              <div className="d-flex justify-content-center gap-3">
                                <button
                                  type="button"
                                  className="btn btn-lg btn-outline-primary"
                                  title="Edit Role"
                                  data-bs-toggle="modal"
                                  data-bs-target="#editRoleModal"
                                  onClick={() => {
                                    setSelectedRole(role);

                                    setEditFormData({
                                      roleName: role.roleName,
                                      description: role.description,
                                      status: role.status,
                                    });
                                    setEditErrors({
                                      roleName: "",
                                      description: "",
                                      status: "",
                                    });
                                  }}
                                >
                                  <i className="ti ti-edit" />
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-lg btn-outline-success"
                                  title="Permissions"
                                  data-bs-toggle="modal"
                                  data-bs-target="#permissionModal"
                                  onClick={() => setSelectedPermissionRole(role)}
                                >
                                  <i className="ti ti-shield-star" />
                                </button>
                                {role.status === "Active" ? (
                                  <button
                                    type="button"
                                    className="btn btn-lg btn-danger"
                                    title="Deactivate Role"
                                    data-bs-toggle="modal"
                                    data-bs-target="#deleteRoleModal"
                                    onClick={() => setRoleToDelete(role)}
                                  >
                                    <i className="ti ti-shield-off" />
                                  </button>
                                ) : (
                                  <button
                                    type="button"
                                    className="btn btn-success"
                                    onClick={() => activateRoleMutation.mutate(role.id)}
                                    disabled={activateRoleMutation.isPending}
                                  >
                                    <i className="ti ti-shield-check" />
                                  </button>
                                )}
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
                {/* -------------------------------- Table ------------------------------- */}
              </div>
              {/* -------------------------------- Body ------------------------------- */}
            </div>
          </form>
          {/* End form */}
        </div>
        {/* End Content */}

        {/* -------------------------------- CreateRollModal ------------------------------- */}
        <div
          className="modal fade"
          id="createRoleModal"
          tabIndex={-1}
          data-bs-backdrop="static"
          data-bs-keyboard="false"
        >
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content">
              <form onSubmit={handleCreateRole}>
                {/* Modal Header */}
                <div className="modal-header bg-primary text-white">
                  <h5 className="modal-title">
                    <i className="ti ti-plus me-2" />
                    Create Role
                  </h5>

                  <button type="button" className="btn-close" data-bs-dismiss="modal" onClick={resetCreateForm} />
                </div>

                {/* Modal Body */}
                <div className="modal-body">
                  {/* Role Name */}
                  <div className="mb-3">
                    <label className="form-label">
                      Role Name <span className="text-danger">*</span>
                    </label>

                    <input
                      type="text"
                      className={`form-control ${errors.roleName ? "is-invalid" : ""}`}
                      value={formData.roleName}
                      onChange={(e) => handleChange("roleName", e.target.value)}
                      placeholder="Enter role name"
                    />

                    <div className="invalid-feedback">{errors.roleName}</div>
                  </div>

                  {/* Description */}
                  <div className="mb-3">
                    <label className="form-label">
                      Description <span className="text-danger">*</span>
                    </label>

                    <textarea
                      rows={3}
                      className={`form-control ${errors.description ? "is-invalid" : ""}`}
                      value={formData.description}
                      onChange={(e) => handleChange("description", e.target.value)}
                      placeholder="Enter role description"
                    />

                    <div className="invalid-feedback">{errors.description}</div>
                  </div>

                  {/* Status */}
                  <div className="mb-3">
                    <label className="form-label">
                      Status <span className="text-danger">*</span>
                    </label>

                    <select
                      className="form-select"
                      value={formData.status}
                      onChange={(e) => handleChange("status", e.target.value)}
                    >
                      <option value="Active">Active</option>
                      <option value="Inactive">Inactive</option>
                    </select>
                  </div>
                </div>

                {/* Modal Footer */}
                <div className="modal-footer">
                  <button type="button" className="btn btn-danger" data-bs-dismiss="modal" onClick={resetCreateForm}>
                    Cancel
                  </button>

                  <button type="submit" className="btn btn-primary" disabled={createRoleMutation.isPending}>
                    {createRoleMutation.isPending ? (
                      <>
                        <span className="spinner-border spinner-border-sm me-2" role="status" />
                        Saving...
                      </>
                    ) : (
                      <>
                        <i className="ti ti-device-floppy me-1" />
                        Save Role
                      </>
                    )}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
        {/* -------------------------------- CreateRollModal ------------------------------- */}
        {/* ------------------------------------Edit Role Modal---------------------- */}
        <div className="modal fade" id="editRoleModal" tabIndex={-1} data-bs-backdrop="static" data-bs-keyboard="false">
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content">
              <form onSubmit={handleUpdateRole}>
                <div className="modal-header bg-warning text-white">
                  <h5 className="modal-title">
                    <i className="ti ti-edit me-2" />
                    Edit Role
                  </h5>

                  <button type="button" className="btn-close" data-bs-dismiss="modal" onClick={resetEditForm} />
                </div>

                <div className="modal-body">
                  {/* Role Name */}
                  <div className="mb-3">
                    <label className="form-label">
                      Role Name <span className="text-danger">*</span>
                    </label>

                    <input
                      type="text"
                      className={`form-control ${editErrors.roleName ? "is-invalid" : ""}`}
                      value={editFormData.roleName}
                      onChange={(e) => handleEditChange("roleName", e.target.value)}
                    />

                    <div className="invalid-feedback">{editErrors.roleName}</div>
                  </div>

                  {/* Description */}
                  <div className="mb-3">
                    <label className="form-label">
                      Description <span className="text-danger">*</span>
                    </label>

                    <textarea
                      rows={3}
                      className={`form-control ${editErrors.description ? "is-invalid" : ""}`}
                      value={editFormData.description}
                      onChange={(e) => handleEditChange("description", e.target.value)}
                    />

                    <div className="invalid-feedback">{editErrors.description}</div>
                  </div>

                  {/* Status */}
                  <div className="mb-3">
                    <label className="form-label">Status</label>

                    <select
                      className="form-select"
                      value={editFormData.status}
                      onChange={(e) =>
                        setEditFormData((prev) => ({
                          ...prev,
                          status: e.target.value,
                        }))
                      }
                    >
                      <option value="Active">Active</option>

                      <option value="Inactive">Inactive</option>
                    </select>
                  </div>
                </div>

                <div className="modal-footer">
                  <button type="button" className="btn btn-danger" data-bs-dismiss="modal" onClick={resetEditForm}>
                    Cancel
                  </button>

                  <button type="submit" className="btn btn-primary" disabled={updateRoleMutation.isPending}>
                    {updateRoleMutation.isPending ? (
                      <>
                        <span className="spinner-border spinner-border-sm me-2" />
                        Updating...
                      </>
                    ) : (
                      <>
                        <i className="ti ti-device-floppy me-1" />
                        Update Role
                      </>
                    )}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
        {/* -------------------------------- Edit Modal ------------------------------- */}
        {/* -------------------------------- Delete Modal ------------------------------- */}
        <div
          className="modal fade"
          id="deleteRoleModal"
          tabIndex={-1}
          data-bs-backdrop="static"
          data-bs-keyboard="false"
        >
          <div className="modal-dialog modal-dialog-centered">
            <div className="modal-content">
              <div className="modal-header bg-danger text-white">
                <h5 className="modal-title">Deactivate Role</h5>

                <button
                  type="button"
                  className="btn-close"
                  data-bs-dismiss="modal"
                  onClick={() => setRoleToDelete(null)}
                />
              </div>

              <div className="modal-body text-center">
                <div className="mb-3">
                  <i
                    className="ti ti-shield-off text-danger"
                    style={{
                      fontSize: "60px",
                    }}
                  />
                </div>
                <h5>Are you sure?</h5>

                <p className="text-muted mb-0">
                  You are about to deactivate
                  <strong> {roleToDelete?.roleName}</strong>.
                </p>
              </div>

              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-success"
                  data-bs-dismiss="modal"
                  onClick={() => setRoleToDelete(null)}
                >
                  Cancel
                </button>

                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={handleDeleteRole}
                  disabled={deleteRoleMutation.isPending}
                >
                  {deleteRoleMutation.isPending ? "Deactivating..." : "Deactivate"}
                </button>
              </div>
            </div>
          </div>
        </div>
        {/* -------------------------------- Delete Modal ------------------------------- */}

        {/* -------------------------------- Permission Modal ------------------------------- */}
        <div
          className="modal fade"
          id="permissionModal"
          tabIndex={-1}
          data-bs-backdrop="static"
          data-bs-keyboard="false"
        >
          <div className="modal-dialog modal-xl modal-dialog-centered">
            <div className="modal-content">
              <div className="modal-header bg-success text-white">
                <h5 className="modal-title">
                  <i className="ti ti-shield-lock me-2"></i>
                  Role Permissions
                </h5>

                <button type="button" onClick={resetPermissionState} className="btn-close" data-bs-dismiss="modal" />
              </div>

              <div className="modal-body">
                <div className="mb-3">
                  <h6>
                    Role :<span className="text-success ms-2">{selectedPermissionRole?.roleName}</span>
                  </h6>
                </div>

                {permissionLoading ? (
                  <div className="text-center py-5">
                    <div className="spinner-border text-primary mb-3" role="status">
                      <span className="visually-hidden">Loading...</span>
                    </div>

                    <h6 className="mb-1">Loading Permissions</h6>

                    <p className="text-muted mb-0">Please wait while we fetch role permissions...</p>
                  </div>
                ) : (
                  <div className="table-responsive">
                    <table className="table table-bordered table-hover align-middle text-center">
                      <thead className="table-light">
                        <tr>
                          <th className="text-start">Module</th>

                          <th>Create</th>
                          <th>View</th>
                          <th>Edit</th>
                          <th>Delete</th>
                          <th>All Access</th>
                        </tr>
                      </thead>

                      <tbody>
                        {permissions.length ? (
                          permissions.map((permission) => (
                            <tr key={permission.moduleId}>
                              <td className="text-start fw-semibold">{permission.moduleName}</td>

                              <td>
                                <div className="form-check form-switch d-flex justify-content-center">
                                  <input
                                    className="form-check-input"
                                    type="checkbox"
                                    role="switch"
                                    checked={permission.canCreate}
                                    onChange={(e) =>
                                      handlePermissionChange(permission.moduleId, "canCreate", e.target.checked)
                                    }
                                  />
                                </div>
                              </td>

                              <td>
                                <div className="form-check form-switch d-flex justify-content-center">
                                  <input
                                    className="form-check-input"
                                    type="checkbox"
                                    role="switch"
                                    checked={permission.canView}
                                    onChange={(e) =>
                                      handlePermissionChange(permission.moduleId, "canView", e.target.checked)
                                    }
                                  />
                                </div>
                              </td>

                              <td>
                                <div className="form-check form-switch d-flex justify-content-center">
                                  <input
                                    className="form-check-input"
                                    type="checkbox"
                                    role="switch"
                                    checked={permission.canEdit}
                                    onChange={(e) =>
                                      handlePermissionChange(permission.moduleId, "canEdit", e.target.checked)
                                    }
                                  />
                                </div>
                              </td>

                              <td>
                                <div className="form-check form-switch d-flex justify-content-center">
                                  <input
                                    className="form-check-input"
                                    type="checkbox"
                                    role="switch"
                                    checked={permission.canDelete}
                                    onChange={(e) =>
                                      handlePermissionChange(permission.moduleId, "canDelete", e.target.checked)
                                    }
                                  />
                                </div>
                              </td>

                              <td>
                                <div className="form-check form-switch d-flex justify-content-center">
                                  <input
                                    className="form-check-input"
                                    type="checkbox"
                                    role="switch"
                                    checked={permission.canAll}
                                    onChange={(e) =>
                                      handlePermissionChange(permission.moduleId, "canAll", e.target.checked)
                                    }
                                  />
                                </div>
                              </td>
                            </tr>
                          ))
                        ) : (
                          <tr>
                            <td colSpan={6}>
                              <div className="text-center py-5">
                                <div
                                  className="d-inline-flex align-items-center justify-content-center rounded-circle bg-light mb-3"
                                  style={{
                                    width: "70px",
                                    height: "70px",
                                  }}
                                >
                                  <i className="ti ti-shield-lock fs-32 text-muted"></i>
                                </div>

                                <h6 className="mb-1">No Permissions Found</h6>

                                <p className="text-muted mb-0">This role does not have any permissions assigned yet.</p>
                              </div>
                            </td>
                          </tr>
                        )}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
              <div className="modal-footer border-0">
                <button type="button" onClick={resetPermissionState} className="btn btn-danger" data-bs-dismiss="modal">
                  <i className="ti ti-x me-2"></i>
                  Cancel
                </button>

                <button
                  type="button"
                  className="btn btn-success"
                  onClick={() => savePermissionMutation.mutate()}
                  disabled={savePermissionMutation.isPending}
                >
                  {savePermissionMutation.isPending ? (
                    <>
                      <span className="spinner-border spinner-border-sm me-2" />
                      Saving Permissions...
                    </>
                  ) : (
                    <>
                      <i className="ti ti-shield-check me-2"></i>
                      Save Permissions
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
        {/* -------------------------------- Permission Modal ------------------------------- */}

        {/* Start Footer */}
        <CommonFooter />
        {/* End Footer */}
      </div>
      {/* ========================
			End Page Content
		========================= */}
    </>
  );
};

export default RolesAndPermissions;

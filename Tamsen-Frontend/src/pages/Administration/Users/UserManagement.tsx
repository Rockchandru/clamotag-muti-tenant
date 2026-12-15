import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import api from "../../../api";
import CommonFooter from "../../../components/common-footer/commonFooter";
import { all_routes } from "../../../routes/all_routes";
import AdminTabs from "../AdminTabs";
import { MasterTenantSelector, useAdministrativeTenantScope } from "../../../core/rbac/AdministrativeTenantScope";

/* ---------------------------------- Types --------------------------------- */

export interface User {
  id: number;
  username: string;
  fullName: string;
  email: string;
  role: string;
  roleId: number;
  tenantId: number;
  tenantName: string;
  clientCode: string;
  companyId: number;
  companyName: string;
  status: "ACTIVE" | "INACTIVE";
  userType: string;
  createdAt: string;
}

export interface UserResponse {
  success: boolean;
  message: string;
  data: User[];
}

interface CreateUserPayload {
  username: string;
  fullName: string;
  email: string;
  password: string;
  roleId: number | "";
  branchId: number | "";
  status: "ACTIVE" | "INACTIVE";
  // firstName: string;
  // lastName: string;
  gender: string;
  mobileNumber: string;
  city: string;
  state: string;
  country: string;
}

interface UpdateUserPayload {
  fullName: string;
  email: string;
  roleId: number | "";
  status: "ACTIVE" | "INACTIVE";
}

interface Role {
  id: number;
  roleName: string;
}

interface Branch {
  id: number;
  branchName: string;
  city: string;
}

/* ---------------------------------- Types --------------------------------- */

const EMPTY_CREATE_FORM: CreateUserPayload = {
  username: "",
  fullName: "",
  email: "",
  password: "",
  roleId: "",
  branchId: "",
  status: "ACTIVE",
  gender: "",
  mobileNumber: "",
  city: "",
  state: "",
  country: "",
};

const EMPTY_UPDATE_FORM: UpdateUserPayload = {
  fullName: "",
  email: "",
  roleId: "",
  status: "ACTIVE",
};

const UserManagement = () => {
  const queryClient = useQueryClient();

  /* -------------------------------- Tenant -------------------------------- */
  const { tenantId, tenants, selectTenant, isLoadingTenants, isMasterAdmin } = useAdministrativeTenantScope();

  /* -------------------------------- Company -------------------------------- */
  const [selectedCompanyId, setSelectedCompanyId] = useState<number | null>(null);

  /* ----------------------------- Get Companies ----------------------------- */
  const { data: companyData } = useQuery({
    queryKey: ["companies", tenantId],
    queryFn: async () => {
      if (isMasterAdmin && !tenantId) {
        const responses = await Promise.all(
          tenants.map((tenant) => api.get(`/tenants/${tenant.tenantId ?? tenant.id}/companies`)),
        );
        return { data: responses.flatMap((response) => response.data?.data ?? []) };
      }
      const response = await api.get(`/tenants/${tenantId}/companies`);
      return response.data;
    },
    enabled: !!tenantId || (isMasterAdmin && !isLoadingTenants),
  });

  const companies = companyData?.data ?? [];

  /* ------------------------------ Get Users ----------------------------- */
  const { data, isLoading, isError } = useQuery<UserResponse>({
    queryKey: ["users", tenantId, selectedCompanyId],
    queryFn: async () => {
      if (!selectedCompanyId) {
        const responses = await Promise.all(
          companies.map((company: { id: number; tenantId: number }) =>
            api.get(`/tenants/${company.tenantId}/companies/${company.id}/users`),
          ),
        );
        return { data: responses.flatMap((response) => response.data?.data ?? []) } as UserResponse;
      }
      const selectedCompany = companies.find((company: { id: number }) => company.id === selectedCompanyId);
      const effectiveTenantId = selectedCompany?.tenantId ?? tenantId;
      const response = await api.get(`/tenants/${effectiveTenantId}/companies/${selectedCompanyId}/users`);
      return response.data;
    },
    enabled: !!companyData,
    retry: false,
  });

  useEffect(() => {
    if (isError) {
      toast.error("Failed to load users.", { toastId: "user-fetch-error" });
    }
  }, [isError]);

  const users = data?.data ?? [];
  const activeUsers = users.filter((u) => u.status === "ACTIVE");
  const inactiveUsers = users.filter((u) => u.status === "INACTIVE");

  /* ----------------------------- Get Roles ----------------------------- */
  const { data: rolesData } = useQuery({
    queryKey: ["assignable-roles", tenantId, selectedCompanyId],
    queryFn: async () => {
      const response = await api.get(`/tenants/${tenantId}/roles/assignable?companyId=${selectedCompanyId}`);
      return response.data;
    },
    enabled: !!tenantId && !!selectedCompanyId,
  });

  const roles: Role[] = rolesData?.data ?? [];

  /* ----------------------------- Get Branches ----------------------------- */
  const { data: branchData } = useQuery({
    queryKey: ["branches", tenantId, selectedCompanyId],
    queryFn: async () => {
      const response = await api.get(`/tenants/${tenantId}/companies/${selectedCompanyId}/branches`);
      return response.data;
    },
    enabled: !!tenantId && !!selectedCompanyId,
  });

  const branches: Branch[] = branchData?.data ?? [];

  /* ----------------------------- Search & Filter ---------------------------- */
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");

  const filteredUsers = users.filter((user) => {
    const searchTerm = search.trim().toLowerCase();
    const matchesSearch =
      user.fullName.toLowerCase().includes(searchTerm) ||
      user.username.toLowerCase().includes(searchTerm) ||
      user.email.toLowerCase().includes(searchTerm) ||
      user.role.toLowerCase().includes(searchTerm);
    const matchesStatus = statusFilter === "ALL" ? true : user.status === statusFilter;
    return matchesSearch && matchesStatus;
  });

  /* ========================== Create User ========================== */
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [createForm, setCreateForm] = useState<CreateUserPayload>(EMPTY_CREATE_FORM);
  const [createErrors, setCreateErrors] = useState<Partial<Record<keyof CreateUserPayload, string>>>({});
  const createModalRef = useRef<HTMLDivElement>(null);
  const [showPassword, setShowPassword] = useState(false);

  const handleCreateFormChange = (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => {
    const { name, value } = e.target;
    setCreateForm((prev) => ({ ...prev, [name]: value }));
    setCreateErrors((prev) => ({ ...prev, [name]: "" }));
  };

  const validateCreateForm = (): boolean => {
    const errors: Partial<Record<keyof CreateUserPayload, string>> = {};

    if (!createForm.fullName.trim()) errors.fullName = "Full name is required.";
    if (!createForm.email.trim()) {
      errors.email = "Email is required.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(createForm.email)) {
      errors.email = "Enter a valid email address.";
    }
    if (!createForm.gender.trim()) {
      errors.gender = "Gender is required.";
    }
    if (!createForm.password.trim()) {
      errors.password = "Password is required.";
    } else if (createForm.password.length < 6) {
      errors.password = "Password must be at least 6 characters.";
    }
    if (createForm.roleId === "") errors.roleId = "Role is required.";

    // Mobile Number
    if (!createForm.mobileNumber.trim()) {
      errors.mobileNumber = "Mobile number is required.";
    } else if (!/^\d{10}$/.test(createForm.mobileNumber.replace(/\D/g, ""))) {
       errors.mobileNumber = "Enter a valid 10-digit mobile number.";
     }

    // City
    if (!createForm.city.trim()) {
      errors.city = "City is required.";
    }

    // State
    if (!createForm.state.trim()) {
      errors.state = "State is required.";
    }

    // Country
    if (!createForm.country.trim()) {
      errors.country = "Country is required.";
    }

    setCreateErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const createUserMutation = useMutation({
    mutationFn: async (payload: CreateUserPayload) => {
      const body = {
        ...payload,
        username: payload.fullName,
        roleId: Number(payload.roleId),
        branchId: payload.branchId === "" ? null : Number(payload.branchId),
      };
      const response = await api.post(`/tenants/${tenantId}/companies/${selectedCompanyId}/users`, body);
      return response.data;
    },
    onSuccess: () => {
      toast.success("User created successfully.");
      queryClient.invalidateQueries({ queryKey: ["users", tenantId, selectedCompanyId] });
      setShowCreateModal(false);
      setCreateForm(EMPTY_CREATE_FORM);
      setCreateErrors({});
    },
    onError: (error: any) => {
      const msg = error?.response?.data?.message ?? "Failed to create user. Please try again.";
      toast.error(msg);
    },
  });

  const handleCreateSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!validateCreateForm()) return;
    createUserMutation.mutate(createForm);
  };

  const handleOpenCreateModal = () => {
    setCreateForm(EMPTY_CREATE_FORM);
    setCreateErrors({});
    setShowCreateModal(true);
  };

  const handleCloseCreateModal = () => {
    if (createUserMutation.isPending) return;
    setShowCreateModal(false);
    setCreateForm(EMPTY_CREATE_FORM);
    setCreateErrors({});
  };

  /* ========================== Edit User ========================== */
  const [showEditModal, setShowEditModal] = useState(false);
  const [editingUser, setEditingUser] = useState<User | null>(null);
  const [editForm, setEditForm] = useState<UpdateUserPayload>(EMPTY_UPDATE_FORM);
  const [editErrors, setEditErrors] = useState<Partial<Record<keyof UpdateUserPayload, string>>>({});
  const editModalRef = useRef<HTMLDivElement>(null);

  const handleEditFormChange = (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => {
    const { name, value } = e.target;
    setEditForm((prev) => ({ ...prev, [name]: value }));
    setEditErrors((prev) => ({ ...prev, [name]: "" }));
  };

  const validateEditForm = (): boolean => {
    const errors: Partial<Record<keyof UpdateUserPayload, string>> = {};
    if (!editForm.fullName.trim()) errors.fullName = "Full name is required.";
    if (!editForm.email.trim()) {
      errors.email = "Email is required.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(editForm.email)) {
      errors.email = "Enter a valid email address.";
    }
    if (editForm.roleId === "") errors.roleId = "Role is required.";
    setEditErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const updateUserMutation = useMutation({
    mutationFn: async ({ userId, payload }: { userId: number; payload: UpdateUserPayload }) => {
      const body = {
        ...payload,
        roleId: Number(payload.roleId),
      };
      const response = await api.put(`/tenants/${tenantId}/companies/${selectedCompanyId}/users/${userId}`, body);
      return response.data;
    },
    onSuccess: () => {
      toast.success("User updated successfully.");
      queryClient.invalidateQueries({ queryKey: ["users", tenantId, selectedCompanyId] });
      setShowEditModal(false);
      setEditingUser(null);
      setEditForm(EMPTY_UPDATE_FORM);
      setEditErrors({});
    },
    onError: (error: any) => {
      const msg = error?.response?.data?.message ?? "Failed to update user. Please try again.";
      toast.error(msg);
    },
  });

  const handleEditSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingUser) return;
    if (!validateEditForm()) return;
    updateUserMutation.mutate({ userId: editingUser.id, payload: editForm });
  };

  const handleOpenEditModal = (user: User) => {
    setEditingUser(user);
    setEditForm({
      fullName: user.fullName,
      email: user.email,
      roleId: user.roleId,
      status: user.status,
    });
    setEditErrors({});
    setShowEditModal(true);
  };

  const handleCloseEditModal = () => {
    if (updateUserMutation.isPending) return;
    setShowEditModal(false);
    setEditingUser(null);
    setEditForm(EMPTY_UPDATE_FORM);
    setEditErrors({});
  };

  /* ========================== Delete User ========================== */
  const [showDeleteModal, setShowDeleteModal] = useState(false);
  const [deletingUser, setDeletingUser] = useState<User | null>(null);
  const deleteModalRef = useRef<HTMLDivElement>(null);

  const deleteUserMutation = useMutation({
    mutationFn: async (userId: number) => {
      const response = await api.delete(`/tenants/${tenantId}/companies/${selectedCompanyId}/users/${userId}`);
      return response.data;
    },
    onSuccess: () => {
      toast.success("User deleted successfully.");
      queryClient.invalidateQueries({ queryKey: ["users", tenantId, selectedCompanyId] });
      setShowDeleteModal(false);
      setDeletingUser(null);
    },
    onError: (error: any) => {
      const msg = error?.response?.data?.message ?? "Failed to delete user. Please try again.";
      toast.error(msg);
    },
  });

  const handleOpenDeleteModal = (user: User) => {
    setDeletingUser(user);
    setShowDeleteModal(true);
  };

  const handleCloseDeleteModal = () => {
    if (deleteUserMutation.isPending) return;
    setShowDeleteModal(false);
    setDeletingUser(null);
  };

  const handleConfirmDelete = () => {
    if (!deletingUser) return;
    deleteUserMutation.mutate(deletingUser.id);
  };

  /* ========================== Backdrop click handlers ========================== */
  /* const handleCreateBackdropClick = (e: React.MouseEvent<HTMLDivElement>) => {
		if (createUserMutation.isPending) return;
		if (createModalRef.current && !createModalRef.current.contains(e.target as Node)) {
			handleCloseCreateModal();
		}
	}; */

  const handleEditBackdropClick = (e: React.MouseEvent<HTMLDivElement>) => {
    if (updateUserMutation.isPending) return;
    if (editModalRef.current && !editModalRef.current.contains(e.target as Node)) {
      handleCloseEditModal();
    }
  };

  const handleDeleteBackdropClick = (e: React.MouseEvent<HTMLDivElement>) => {
    if (deleteUserMutation.isPending) return;
    if (deleteModalRef.current && !deleteModalRef.current.contains(e.target as Node)) {
      handleCloseDeleteModal();
    }
  };

  /* ========================== Derived booleans ========================== */
  const hasSelectedCompany = Boolean(selectedCompanyId);

  /* ========================== Render ========================== */
  return (
    <>
      {/* ======================== Start Page Content ========================= */}
      <div className="page-wrapper">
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
                  <li className="breadcrumb-item active">User Management</li>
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
          <form onSubmit={(e) => e.preventDefault()}>
            <div className="card mb-0">
              <div className="card-header border-0 pb-1">
                {/* Header */}
                <div className="d-flex align-items-center mt-3">
                  <i className="ti ti-users me-2 fs-5" />
                  <h5 className="mb-0">User Management</h5>
                </div>

                {/* Company Select */}
                <div className="card-body">
                  <div className="row">
                    <div className="col-md-6">
                      <label className="form-label">
                        Company
                        <span className="text-danger">*</span>
                      </label>
                      <select
                        className="form-select"
                        value={selectedCompanyId ?? ""}
                        onChange={(e) => {
                          const value = e.target.value;
                          setSelectedCompanyId(value === "" ? null : Number(value));
                        }}
                      >
                        <option value="">Select Company</option>
                        {companies.map((company: any) => (
                          <option key={company.id} value={company.id}>
                            {company.companyName}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>
                </div>

                {/* Empty state — no company selected */}
                {!hasSelectedCompany && (
                  <div className="text-center py-5">
                    <i className="ti ti-building fs-1 text-muted mb-3 d-block" />
                    <h5>Select a Company</h5>
                    <p className="text-muted mb-0">Choose a company to view user statistics and manage users.</p>
                  </div>
                )}

                {/* KPI Cards */}
                {hasSelectedCompany && (
                  <>
                    {isLoading ? (
                      <div className="px-3 pb-3">
                        <div className="row">
                          {Array.from({ length: 3 }).map((_, index) => (
                            <div className="col-lg-4 col-md-6 mb-3" key={index}>
                              <div className="card border">
                                <div className="card-body">
                                  <div className="placeholder-glow">
                                    <span className="placeholder col-4 mb-3" style={{ height: "12px" }}></span>
                                    <h3>
                                      <span className="placeholder col-3" style={{ height: "32px" }}></span>
                                    </h3>
                                  </div>
                                </div>
                              </div>
                            </div>
                          ))}
                        </div>
                        <div className="text-center py-4">
                          <div
                            className="d-inline-flex align-items-center justify-content-center rounded-circle bg-light mb-3"
                            style={{ width: "70px", height: "70px" }}
                          >
                            <div className="spinner-border text-primary" role="status">
                              <span className="visually-hidden">Loading...</span>
                            </div>
                          </div>
                          <h5 className="mb-1">Loading Users</h5>
                          <p className="text-muted mb-0">Fetching company users and statistics...</p>
                        </div>
                      </div>
                    ) : (
                      <div className="px-3 pb-3">
                        <div className="row">
                          <div className="col-lg-4 col-md-6 mb-3">
                            <div className="card border">
                              <div className="card-body">
                                <div className="d-flex justify-content-between">
                                  <div>
                                    <p className="text-muted mb-1">Total Users</p>
                                    <h3>{users.length}</h3>
                                  </div>
                                  <i className="ti ti-users fs-1 text-primary"></i>
                                </div>
                              </div>
                            </div>
                          </div>
                          <div className="col-lg-4 col-md-6 mb-3">
                            <div className="card border">
                              <div className="card-body">
                                <div className="d-flex justify-content-between">
                                  <div>
                                    <p className="text-muted mb-1">Active Users</p>
                                    <h3 className="text-success">{activeUsers.length}</h3>
                                  </div>
                                  <i className="ti ti-circle-check fs-1 text-success"></i>
                                </div>
                              </div>
                            </div>
                          </div>
                          <div className="col-lg-4 col-md-6 mb-3">
                            <div className="card border">
                              <div className="card-body">
                                <div className="d-flex justify-content-between">
                                  <div>
                                    <p className="text-muted mb-1">Inactive Users</p>
                                    <h3 className="text-danger">{inactiveUsers.length}</h3>
                                  </div>
                                  <i className="ti ti-circle-x fs-1 text-danger"></i>
                                </div>
                              </div>
                            </div>
                          </div>
                        </div>
                      </div>
                    )}
                  </>
                )}

                {/* Search Box */}
                {!isLoading && hasSelectedCompany && (
                  <div className="row px-3 mb-4">
                    <div className="col-md-4 mb-2">
                      <div className="position-relative">
                        <input
                          type="text"
                          className="form-control pe-5"
                          placeholder="Search User"
                          value={search}
                          onChange={(e) => setSearch(e.target.value)}
                        />
                        <i className="ti ti-search position-absolute" style={{ right: "12px", top: "12px" }} />
                      </div>
                    </div>
                    <div className="col-md-3 mb-2">
                      <select
                        className="form-select"
                        value={statusFilter}
                        onChange={(e) => setStatusFilter(e.target.value)}
                      >
                        <option value="ALL">All</option>
                        <option value="ACTIVE">Active</option>
                        <option value="INACTIVE">Inactive</option>
                      </select>
                    </div>
                    <div className="col-md-5 text-md-end">
                      <button type="button" className="btn btn-primary" onClick={handleOpenCreateModal}>
                        <i className="ti ti-plus me-1"></i>
                        Create User
                      </button>
                    </div>
                  </div>
                )}

                {/* Empty state — no users found */}
                {!isLoading && hasSelectedCompany && filteredUsers.length === 0 && (
                  <div className="text-center py-5">
                    <i className="ti ti-users-off text-muted mb-3 d-block" style={{ fontSize: "60px" }} />
                    <h5>No Users Found</h5>
                    <p className="text-muted">Get started by creating your first user.</p>
                  </div>
                )}

                {/* User Table */}
                {!isLoading && hasSelectedCompany && filteredUsers.length > 0 && (
                  <div className="table-responsive px-3 pb-3">
                    <table className="table table-bordered table-hover text-center align-middle">
                      <thead className="table-light">
                        <tr>
                          <th>S.no</th>
                          <th>Full Name</th>
                          <th>Username</th>
                          <th>Email</th>
                          <th>Role</th>
                          <th>Status</th>
                          <th>Created At</th>
                          <th>Actions</th>
                        </tr>
                      </thead>
                      <tbody>
                        {filteredUsers.map((user, index) => (
                          <tr key={user.id}>
                            <td>{index + 1}.</td>
                            <td>{user.fullName}</td>
                            <td>{user.username}</td>
                            <td>{user.email}</td>
                            <td>
                              <span className="badge badge-soft-cyan">{user.role}</span>
                            </td>
                            <td>
                              <span
                                style={{ minWidth: "70px" }}
                                className={`badge ${user.status === "ACTIVE" ? "bg-success" : "bg-danger"}`}
                              >
                                {user.status}
                              </span>
                            </td>
                            <td>
                              <div className="d-flex flex-column">
                                <span>{dayjs(user.createdAt).format("DD MMM YYYY")}</span>
                                <small className="fs-10 text-primary">{dayjs(user.createdAt).format("hh:mm A")}</small>
                              </div>
                            </td>
                            <td>
                              <div className="d-flex gap-2 justify-content-center">
                                <button
                                  type="button"
                                  className="btn btn-lg btn-outline-warning"
                                  title="Edit User"
                                  onClick={() => handleOpenEditModal(user)}
                                >
                                  <i className="ti ti-edit"></i>
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-lg btn-outline-danger"
                                  title="Delete User"
                                  onClick={() => handleOpenDeleteModal(user)}
                                >
                                  <i className="ti ti-trash"></i>
                                </button>
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          </form>
          {/* End form */}
        </div>
        {/* End Content */}

        <CommonFooter />
      </div>
      {/* ======================== End Page Content ========================= */}

      {/* ======================== Create User Modal ========================= */}
      {showCreateModal && (
        <motion.div
          className="modal fade show d-block"
          style={{ backgroundColor: "rgba(0,0,0,0.5)" }}
          // onClick={handleCreateBackdropClick}
          role="dialog"
          aria-modal="true"
          aria-labelledby="createUserModalLabel"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.2 }}
        >
          <div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable" ref={createModalRef}>
            <div className="modal-content">
              {/* Header */}
              <div className="modal-header bg-primary">
                <h5 className="modal-title" id="createUserModalLabel">
                  <i className="ti ti-user-plus me-2"></i>
                  Create New User
                </h5>
                <button
                  type="button"
                  className="btn-close"
                  onClick={handleCloseCreateModal}
                  disabled={createUserMutation.isPending}
                  aria-label="Close"
                />
              </div>

              {/* Body */}
              <div className="modal-body simplebar-scrollable-y">
                <form id="createUserForm" onSubmit={handleCreateSubmit} noValidate>
                  {/* ---- Row 1: Full Name  ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">
                        Full Name <span className="text-danger">*</span>
                      </label>
                      <input
                        type="text"
                        name="fullName"
                        className={`form-control ${createErrors.fullName ? "is-invalid" : ""}`}
                        placeholder="Enter full name"
                        value={createForm.fullName}
                        onChange={handleCreateFormChange}
                      />
                      {createErrors.fullName && <div className="invalid-feedback">{createErrors.fullName}</div>}
                    </div>

                    <div className="col-md-6">
                      <label className="form-label">
                        Gender <span className="text-danger">*</span>
                      </label>
                      <select
                        name="gender"
                        className={`form-select ${createErrors.gender ? "is-invalid" : ""}`}
                        value={createForm.gender}
                        onChange={handleCreateFormChange}
                      >
                        <option value="">Select Gender</option>
                        <option value="Male">Male</option>
                        <option value="Female">Female</option>
                        <option value="Other">Other</option>
                      </select>

                      {createErrors.gender && <div className="invalid-feedback">{createErrors.gender}</div>}
                    </div>
                  </div>

                  {/* ---- Row 2: Email + Password ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">
                        Email <span className="text-danger">*</span>
                      </label>
                      <input
                        type="email"
                        name="email"
                        className={`form-control ${createErrors.email ? "is-invalid" : ""}`}
                        placeholder="Enter email address"
                        value={createForm.email}
                        onChange={handleCreateFormChange}
                      />
                      {createErrors.email && <div className="invalid-feedback">{createErrors.email}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">
                        Password <span className="text-danger">*</span>
                      </label>

                      <div className="input-group">
                        <input
                          type={showPassword ? "text" : "password"}
                          name="password"
                          className={`form-control ${createErrors.password ? "is-invalid" : ""}`}
                          placeholder="Enter password"
                          value={createForm.password}
                          onChange={handleCreateFormChange}
                        />

                        <button
                          type="button"
                          className="btn btn-outline-primary"
                          onClick={() => setShowPassword((prev) => !prev)}
                        >
                          <i className={`ti ${showPassword ? "ti-eye-off" : "ti-eye"}`} />
                        </button>
                      </div>

                      {createErrors.password && <div className="invalid-feedback d-block">{createErrors.password}</div>}
                    </div>
                  </div>

                  {/* ---- Row 4: Role + Branch ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">
                        Role <span className="text-danger">*</span>
                      </label>
                      <select
                        name="roleId"
                        className={`form-select ${createErrors.roleId ? "is-invalid" : ""}`}
                        value={createForm.roleId}
                        onChange={handleCreateFormChange}
                      >
                        <option value="">Select Role</option>
                        {roles.map((role) => (
                          <option key={role.id} value={role.id}>
                            {role.roleName}
                          </option>
                        ))}
                      </select>
                      {createErrors.roleId && <div className="invalid-feedback">{createErrors.roleId}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">Branch</label>
                      <select
                        name="branchId"
                        className="form-select"
                        value={createForm.branchId}
                        onChange={handleCreateFormChange}
                      >
                        <option value="">Select Branch (Optional)</option>
                        {branches.map((branch) => (
                          <option key={branch.id} value={branch.id}>
                            {branch.branchName} — {branch.city}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>

                  {/* ---- Row 5: Mobile Number + city ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">Mobile Number</label>
                      <input
                        type="text"
                        name="mobileNumber"
                        className={`form-control ${createErrors.mobileNumber ? "is-invalid" : ""}`}
                        placeholder="+91 9876543210"
                        value={createForm.mobileNumber}
                        onChange={handleCreateFormChange}
                      />

                      {createErrors.mobileNumber && <div className="invalid-feedback">{createErrors.mobileNumber}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">City</label>
                      <input
                        type="text"
                        name="city"
                        className={`form-control ${createErrors.city ? "is-invalid" : ""}`}
                        placeholder="Enter city"
                        value={createForm.city}
                        onChange={handleCreateFormChange}
                      />

                      {createErrors.city && <div className="invalid-feedback">{createErrors.city}</div>}
                    </div>
                  </div>

                  {/* ---- Row 6:  State + country ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">State</label>
                      <input
                        type="text"
                        name="state"
                        className={`form-control ${createErrors.state ? "is-invalid" : ""}`}
                        placeholder="Enter state"
                        value={createForm.state}
                        onChange={handleCreateFormChange}
                      />

                      {createErrors.state && <div className="invalid-feedback">{createErrors.state}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">Country</label>
                      <input
                        type="text"
                        name="country"
                        className={`form-control ${createErrors.country ? "is-invalid" : ""}`}
                        placeholder="Enter country"
                        value={createForm.country}
                        onChange={handleCreateFormChange}
                      />

                      {createErrors.country && <div className="invalid-feedback">{createErrors.country}</div>}
                    </div>
                  </div>

                  {/* ---- Row 7: Status ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">Status</label>
                      <select
                        name="status"
                        className="form-select"
                        value={createForm.status}
                        onChange={handleCreateFormChange}
                      >
                        <option value="ACTIVE">Active</option>
                        <option value="INACTIVE">Inactive</option>
                      </select>
                    </div>
                  </div>
                </form>
              </div>

              {/* Footer */}
              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleCloseCreateModal}
                  disabled={createUserMutation.isPending}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  form="createUserForm"
                  className="btn btn-primary"
                  disabled={createUserMutation.isPending}
                >
                  {createUserMutation.isPending ? (
                    <>
                      <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true"></span>
                      Creating...
                    </>
                  ) : (
                    <>
                      <i className="ti ti-check me-1"></i>
                      Create User
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </motion.div>
      )}
      {/* ======================== End Create User Modal ========================= */}

      {/* ======================== Edit User Modal ========================= */}
      {showEditModal && editingUser && (
        <div
          className="modal fade show d-block"
          style={{ backgroundColor: "rgba(0,0,0,0.5)" }}
          onClick={handleEditBackdropClick}
          role="dialog"
          aria-modal="true"
          aria-labelledby="editUserModalLabel"
        >
          <div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable" ref={editModalRef}>
            <div className="modal-content">
              {/* Header */}
              <div className="modal-header bg-warning">
                <h5 className="modal-title" id="editUserModalLabel">
                  <i className="ti ti-user-edit me-2"></i>
                  Edit User — <span >{editingUser.username}</span>
                </h5>
                <button
                  type="button"
                  className="btn-close"
                  onClick={handleCloseEditModal}
                  disabled={updateUserMutation.isPending}
                  aria-label="Close"
                />
              </div>

              {/* Body */}
              <div className="modal-body">
                <form id="editUserForm" onSubmit={handleEditSubmit} noValidate>
                  {/* ---- Row 1: Full Name + Email ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">
                        Full Name <span className="text-danger">*</span>
                      </label>
                      <input
                        type="text"
                        name="fullName"
                        className={`form-control ${editErrors.fullName ? "is-invalid" : ""}`}
                        placeholder="Enter full name"
                        value={editForm.fullName}
                        onChange={handleEditFormChange}
                      />
                      {editErrors.fullName && <div className="invalid-feedback">{editErrors.fullName}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">
                        Email <span className="text-danger">*</span>
                      </label>
                      <input
                        type="email"
                        name="email"
                        className={`form-control ${editErrors.email ? "is-invalid" : ""}`}
                        placeholder="Enter email address"
                        value={editForm.email}
                        onChange={handleEditFormChange}
                      />
                      {editErrors.email && <div className="invalid-feedback">{editErrors.email}</div>}
                    </div>
                  </div>

                  {/* ---- Row 2: Role + Status ---- */}
                  <div className="row mb-3">
                    <div className="col-md-6">
                      <label className="form-label">
                        Role <span className="text-danger">*</span>
                      </label>
                      <select
                        name="roleId"
                        className={`form-select ${editErrors.roleId ? "is-invalid" : ""}`}
                        value={editForm.roleId}
                        onChange={handleEditFormChange}
                      >
                        <option value="">Select Role</option>
                        {roles.map((role) => (
                          <option key={role.id} value={role.id}>
                            {role.roleName}
                          </option>
                        ))}
                      </select>
                      {editErrors.roleId && <div className="invalid-feedback">{editErrors.roleId}</div>}
                    </div>
                    <div className="col-md-6">
                      <label className="form-label">Status</label>
                      <select
                        name="status"
                        className="form-select"
                        value={editForm.status}
                        onChange={handleEditFormChange}
                      >
                        <option value="ACTIVE">Active</option>
                        <option value="INACTIVE">Inactive</option>
                      </select>
                    </div>
                  </div>

                  {/* Read-only info block */}
                  <div className="alert alert-light border d-flex align-items-start gap-2 mb-0">
                    <i className="ti ti-info-circle text-primary mt-1 flex-shrink-0"></i>
                    <div className="small text-muted">
                      <strong>Username:</strong> {editingUser.username} &nbsp;|&nbsp;
                      <strong>Company:</strong> {editingUser.companyName} &nbsp;|&nbsp;
                      <strong>User Type:</strong> {editingUser.userType}
                    </div>
                  </div>
                </form>
              </div>

              {/* Footer */}
              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleCloseEditModal}
                  disabled={updateUserMutation.isPending}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  form="editUserForm"
                  className="btn btn-warning"
                  disabled={updateUserMutation.isPending}
                >
                  {updateUserMutation.isPending ? (
                    <>
                      <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true"></span>
                      Updating...
                    </>
                  ) : (
                    <>
                      <i className="ti ti-check me-1"></i>
                      Update User
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
      {/* ======================== End Edit User Modal ========================= */}

      {/* ======================== Delete Confirmation Modal ========================= */}
      {showDeleteModal && deletingUser && (
        <div
          className="modal fade show d-block"
          style={{ backgroundColor: "rgba(0,0,0,0.5)" }}
          onClick={handleDeleteBackdropClick}
          role="dialog"
          aria-modal="true"
          aria-labelledby="deleteUserModalLabel"
        >
          <div className="modal-dialog modal-dialog-centered" ref={deleteModalRef}>
            <div className="modal-content">
              {/* Header */}
              <div className="modal-header bg-danger text-white ">
                <h5 className="modal-title" id="deleteUserModalLabel">
                  <i className="ti ti-alert-triangle text-white me-2"></i>
                  Delete User
                </h5>
                <button
                  type="button"
                  className="btn-close"
                  onClick={handleCloseDeleteModal}
                  disabled={deleteUserMutation.isPending}
                  aria-label="Close"
                />
              </div>

              {/* Body */}
              <div className="modal-body text-center py-4">
                <div
                    className="d-inline-flex align-items-center justify-content-center rounded-circle bg-danger bg-opacity-10 mb-3"
                    style={{ width: "70px", height: "70px" }}
                >
                    <i className="ti ti-trash text-danger fs-2"></i>
                </div>
                <h5 className="mb-2">Are you sure?</h5>
                <p className="text-muted mb-1">You are about to delete the user:</p>
                <p className="fw-semibold mb-1">{deletingUser.fullName}</p>
                <p className="text-muted small mb-0">
                  <span className="text-primary">@{deletingUser.username}</span>
                  &nbsp;·&nbsp;
                  {deletingUser.email}
                </p>
                <div className="alert alert-warning mt-3 mb-0 text-start small">
                  <i className="ti ti-info-circle me-1"></i>
                  This will deactivate the user's account. This action cannot be undone from the UI.
                </div>
              </div>

              {/* Footer */}
              <div className="modal-footer border-0 pt-0">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleCloseDeleteModal}
                  disabled={deleteUserMutation.isPending}
                >
                  Cancel
                </button>
                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={handleConfirmDelete}
                  disabled={deleteUserMutation.isPending}
                >
                  {deleteUserMutation.isPending ? (
                    <>
                      <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true"></span>
                      Deleting...
                    </>
                  ) : (
                    <>
                      <i className="ti ti-trash me-1"></i>
                      Yes, Delete
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
      {/* ======================== End Delete Confirmation Modal ========================= */}
    </>
  );
};

export default UserManagement;

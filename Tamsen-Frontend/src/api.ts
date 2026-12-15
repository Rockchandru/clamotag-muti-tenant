// src/api.ts
import axios from "axios";
import { clearAuthStorage, getEffectiveClientCode } from "./core/auth/authStorage";
const API_BASE = import.meta.env.VITE_API_BASE || "/api";

const api = axios.create({
	baseURL: API_BASE,
	headers: {
		"Content-Type": "application/json",
		Accept: "application/json",
	},
});

// 🔑 Attach JWT token dynamically
api.interceptors.request.use(
	(config) => {
		const token = localStorage.getItem("authToken");
		if (token) {
			config.headers.Authorization = `Bearer ${token}`;
		}
		const clientCode = getEffectiveClientCode();
		if (clientCode) config.headers["X-Client-Code"] = clientCode;
		return config;
	},
	(error) => Promise.reject(error)
);

let navigateToLogin: (() => void) | null = null;

// register navigate function
export const setNavigateToLogin = (navigateFn: () => void) => {
	navigateToLogin = navigateFn;
};

api.interceptors.response.use(
	(response) => response,

	(error: any) => {
		if (
			// error?.response?.data?.message === "JWT token not present or invalid" ||
			error?.response?.data?.message === "Token expired. Please log in again."
		) {
			clearAuthStorage();

			// react-router navigation
			navigateToLogin?.();
		}

		return Promise.reject(error);
	}
);

export default api;

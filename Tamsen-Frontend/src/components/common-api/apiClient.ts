// src/components/common-api/apiClient.ts
// ─────────────────────────────────────────────────────────────────────────────
// Axios instance with automatic JWT refresh.
//
// Flow:
//   1. Every request gets Authorization: Bearer <accessToken>
//   2. On 401 response → try POST /auth/refresh-token once
//   3. If refresh succeeds → retry the original request with new token
//   4. If refresh fails (TOKEN-401) → clear storage → redirect to /login
// ─────────────────────────────────────────────────────────────────────────────

import axios from 'axios';
import type { AxiosInstance, InternalAxiosRequestConfig, AxiosResponse, AxiosError } from 'axios';
import { clearAuthStorage, getEffectiveClientCode } from '../../core/auth/authStorage';

const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api';

const baseApi: AxiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 30_000,
  headers: { 'Content-Type': 'application/json' },
});

// ── REQUEST interceptor — attach current access token ────────────────────────
baseApi.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem('authToken');
    if (token) {
      config.headers = config.headers || {};
      config.headers['Authorization'] = `Bearer ${token}`;
    }
    const clientCode = getEffectiveClientCode();
    if (clientCode) config.headers['X-Client-Code'] = clientCode;
    return config;
  },
  (error) => Promise.reject(error)
);

// Track whether a refresh is already in-flight (prevents parallel refresh calls)
let isRefreshing = false;
let failedQueue: Array<{ resolve: (token: string) => void; reject: (err: unknown) => void }> = [];

const processQueue = (error: unknown, token: string | null = null) => {
  failedQueue.forEach((prom) => {
    if (error) {
      prom.reject(error);
    } else {
      prom.resolve(token!);
    }
  });
  failedQueue = [];
};

// ── RESPONSE interceptor — handle 401 with silent token refresh ───────────────
baseApi.interceptors.response.use(
  (response: AxiosResponse) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean };

    // Only intercept 401 that isn't already a retry and isn't the refresh endpoint itself
    const isRefreshEndpoint = originalRequest.url?.includes('/auth/refresh-token');
    const isLoginEndpoint   = originalRequest.url?.includes('/auth/login');
    const skipAuthRedirect = originalRequest.headers?.['X-Skip-Auth-Redirect'] === 'true';

    if (
      error.response?.status === 401 &&
      !originalRequest._retry &&
      !isRefreshEndpoint &&
      !isLoginEndpoint
    ) {
      const refreshToken = localStorage.getItem('refreshToken');

      if (!refreshToken) {
        return Promise.reject(error);
      }

      if (isRefreshing) {
        // Queue this request until the refresh finishes
        return new Promise<string>((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        })
          .then((token) => {
            originalRequest.headers = originalRequest.headers || {};
            originalRequest.headers['Authorization'] = `Bearer ${token}`;
            return baseApi(originalRequest);
          })
          .catch((err) => Promise.reject(err));
      }

      originalRequest._retry = true;
      isRefreshing = true;

      try {
        const { data } = await axios.post(`${BASE_URL}/auth/refresh-token`, { refreshToken });
        const newAccessToken: string = data?.data?.accessToken || data?.accessToken;

        if (!newAccessToken) throw new Error('No access token in refresh response');

        localStorage.setItem('authToken', newAccessToken);
        processQueue(null, newAccessToken);

        originalRequest.headers = originalRequest.headers || {};
        originalRequest.headers['Authorization'] = `Bearer ${newAccessToken}`;
        return baseApi(originalRequest);
      } catch (refreshError: unknown) {
        processQueue(refreshError, null);
        if (!skipAuthRedirect) {
          clearAuthStorage();
          window.location.assign('/login');
        }
        return Promise.reject(refreshError);
      } finally {
        isRefreshing = false;
      }
    }

    return Promise.reject(error);
  }
);



export default baseApi;










/*
import axios, { type AxiosInstance } from "axios";


const API_BASE = import.meta.env.VITE_API_BASE || "/api";
const baseApi: AxiosInstance = axios.create({
  baseURL: API_BASE,
  headers: {
    "Content-Type": "application/json",
  },
  withCredentials: false,
});


export default baseApi;


*/

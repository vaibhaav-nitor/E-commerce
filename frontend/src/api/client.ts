import axios, { AxiosError } from 'axios';
import { API_BASE_URL } from '../config';
import type { ApiErrorBody } from './types';

const TOKEN_KEY = 'testmart.token';

/**
 * sessionStorage limits the token to one tab and clears it when the tab closes. It is still
 * readable by script, which is an accepted trade-off for a local testing platform.
 */
export const tokenStore = {
  get: () => sessionStorage.getItem(TOKEN_KEY),
  set: (token: string) => sessionStorage.setItem(TOKEN_KEY, token),
  clear: () => sessionStorage.removeItem(TOKEN_KEY),
};

export const http = axios.create({ baseURL: `${API_BASE_URL}/api/v1`, timeout: 30_000 });

let onUnauthorized: () => void = () => {};
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler;
}

http.interceptors.request.use((config) => {
  const token = tokenStore.get();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

http.interceptors.response.use(undefined, (error: AxiosError) => {
  // An expired session ends the login; a failed login attempt must not.
  if (error.response?.status === 401 && !error.config?.url?.startsWith('/auth/')) {
    onUnauthorized();
  }
  return Promise.reject(error);
});

export interface UiError {
  code: string;
  message: string;
  details: string[];
  correlationId?: string;
}

/** Converts any failure into something safe and useful to show. */
export function toUiError(error: unknown): UiError {
  if (axios.isAxiosError(error)) {
    const status = error.response?.status;
    const body = error.response?.data as Partial<ApiErrorBody> | undefined;
    if (body?.code && body.message) {
      return {
        code: body.code,
        message: body.message,
        details: (body.details ?? []).map((d) => `${d.field}: ${d.message}`),
        correlationId: body.correlationId,
      };
    }
    if (status === 429) {
      return { code: 'TOO_MANY_REQUESTS', message: 'Too many requests. Please wait a moment.', details: [] };
    }
    if (!error.response) {
      return { code: 'NETWORK_ERROR', message: 'Cannot reach the server. Check your connection.', details: [] };
    }
    return { code: `HTTP_${status}`, message: 'The request failed. Please try again.', details: [] };
  }
  return { code: 'UNEXPECTED', message: 'Something went wrong.', details: [] };
}

export function newIdempotencyKey(): string {
  // randomUUID needs a secure context; the fallback covers plain-HTTP access by IP address.
  return typeof crypto.randomUUID === 'function'
    ? crypto.randomUUID()
    : `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
}

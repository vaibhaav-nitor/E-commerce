/**
 * Base URL of the API gateway. Empty means "same origin": nginx (in Docker) and the Vite dev
 * server both proxy /api to the gateway. Set VITE_API_BASE_URL to call a gateway directly.
 */
export const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? '';

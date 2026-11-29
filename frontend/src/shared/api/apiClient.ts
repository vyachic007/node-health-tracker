import axios from 'axios';
import { env } from '../config/env';

export const TOKEN_KEY = 'node_health_tracker_token';

const publicAuthEndpoints = new Set([
    '/api/auth/login',
    '/api/auth/register',
    '/api/auth/password-reset/request',
    '/api/auth/password-reset/confirm',
    '/api/auth/email-verification/confirm',
    '/api/auth/email-verification/resend',
]);

export const apiClient = axios.create({
    baseURL: env.apiBaseUrl,
    headers: {
        'Content-Type': 'application/json',
    },
});

apiClient.interceptors.request.use((config) => {
    const token = localStorage.getItem(TOKEN_KEY);

    if (token && !publicAuthEndpoints.has(config.url ?? '')) {
        config.headers.Authorization = `Bearer ${token}`;
    }

    return config;
});

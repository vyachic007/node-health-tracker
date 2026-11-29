import { apiClient } from '../../../shared/api/apiClient';
import type {
    CurrentUser,
    EmailVerificationConfirmRequest,
    EmailVerificationResendRequest,
    LoginRequest,
    LoginResponse,
    PasswordResetRequest,
    PasswordResetConfirmRequest,
    RegisterRequest,
} from '../model/authTypes';

export const authApi = {
    async login(payload: LoginRequest): Promise<LoginResponse> {
        const response = await apiClient.post<LoginResponse>(
            '/api/auth/login',
            payload,
        );

        return response.data;
    },

    async register(payload: RegisterRequest): Promise<CurrentUser> {
        const response = await apiClient.post<CurrentUser>(
            '/api/auth/register',
            payload,
        );

        return response.data;
    },

    async confirmEmail(payload: EmailVerificationConfirmRequest): Promise<void> {
        await apiClient.post('/api/auth/email-verification/confirm', payload);
    },

    async resendVerificationCode(payload: EmailVerificationResendRequest): Promise<void> {
        await apiClient.post('/api/auth/email-verification/resend', payload);
    },

    async me(): Promise<CurrentUser> {
        const response = await apiClient.get<CurrentUser>('/api/auth/me');

        return response.data;
    },

    async requestPasswordReset(payload: PasswordResetRequest): Promise<void> {
        await apiClient.post('/api/auth/password-reset/request', payload);
    },

    async confirmPasswordReset(payload: PasswordResetConfirmRequest): Promise<void> {
        await apiClient.post('/api/auth/password-reset/confirm', payload);
    },
};
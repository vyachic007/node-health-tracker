export type UserRole = 'ROLE_USER' | 'ROLE_ADMIN';

export type UserStatus = 'ACTIVE' | 'BLOCKED';

export interface LoginRequest {
    username: string;
    password: string;
}

export interface RegisterRequest {
    username: string;
    email: string;
    password: string;
}

export interface LoginResponse {
    id: number;
    email: string;
    username: string;
    status: UserStatus;
    role: UserRole;
    token: string;
    tokenType: string;
}

export interface CurrentUser {
    id: number;
    email: string;
    emailVerified: boolean;
    username: string;
    status: UserStatus;
    role: UserRole;
    createdAt: string;
    updatedAt: string;
}

export interface PasswordResetRequest {
    email: string;
}

export interface PasswordResetConfirmRequest {
    token: string;
    newPassword: string;
}

export interface EmailVerificationConfirmRequest {
    email: string;
    code: string;
    password: string;
}

export interface EmailVerificationResendRequest {
    email: string;
}

export interface UserProfileUpdateRequest {
    username: string;
    email: string;
}

export interface PasswordChangeRequest {
    currentPassword: string;
    newPassword: string;
}

export interface EmailChangeRequest {
    newEmail: string;
    currentPassword: string;
}

export interface EmailChangeConfirmRequest {
    newEmail: string;
    code: string;
}

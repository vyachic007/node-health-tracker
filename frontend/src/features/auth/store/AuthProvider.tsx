import {
    useCallback,
    useEffect,
    useMemo,
    useState,
    type ReactNode,
} from 'react';
import { isAxiosError } from 'axios';
import { useQueryClient } from '@tanstack/react-query';
import { useSnackbar } from 'notistack';
import { apiClient, TOKEN_KEY } from '../../../shared/api/apiClient';
import { authApi } from '../api/authApi';
import { AuthContext, type AuthContextValue } from './AuthContext';
import type { CurrentUser, LoginRequest } from '../model/authTypes';

interface SessionState {
    token: string | null;
    user: CurrentUser | null;
    isLoading: boolean;
}

const unauthorizedMessages = new Set([
    'JWT-токен недействителен',
    'Срок действия JWT-токена истек',
    'JWT-токен обязателен',
    'JWT-токен больше недействителен',
]);

const forbiddenMessages = new Set([
    'Пользователь заблокирован',
    'Электронная почта не подтверждена',
]);

interface AuthProviderProps {
    children: ReactNode;
}

export function AuthProvider({ children }: AuthProviderProps) {
    const queryClient = useQueryClient();
    const { enqueueSnackbar } = useSnackbar();

    const [session, setSession] = useState<SessionState>(() => {
        const token = localStorage.getItem(TOKEN_KEY);

        return {
            token,
            user: null,
            isLoading: Boolean(token),
        };
    });

    const logout = useCallback(() => {
        localStorage.removeItem(TOKEN_KEY);
        queryClient.clear();

        setSession({
            token: null,
            user: null,
            isLoading: false,
        });
    }, [queryClient]);

    const loadUser = useCallback(async (token: string) => {
        const user = await authApi.me();

        if (localStorage.getItem(TOKEN_KEY) !== token) {
            throw new Error('Сессия изменилась');
        }

        setSession({
            token,
            user,
            isLoading: false,
        });
    }, []);

    useEffect(() => {
        const interceptor = apiClient.interceptors.response.use(
            (response) => response,
            (error: unknown) => {
                if (isAxiosError<{ message?: string }>(error)) {
                    const status = error.response?.status;
                    const message = error.response?.data?.message ?? '';
                    const requestAuthorization =
                        error.config?.headers.get('Authorization');

                    const currentToken = localStorage.getItem(TOKEN_KEY);

                    const sessionInvalid =
                        (status === 401 && unauthorizedMessages.has(message)) ||
                        (status === 403 && forbiddenMessages.has(message));

                    if (
                        sessionInvalid &&
                        currentToken &&
                        requestAuthorization === `Bearer ${currentToken}`
                    ) {
                        logout();

                        enqueueSnackbar(
                            'Сессия завершена. Войдите в систему повторно.',
                            { variant: 'warning' },
                        );
                    }
                }

                return Promise.reject(error);
            },
        );

        const restoreSession = (token: string) => {
            void loadUser(token).catch(() => {
                if (localStorage.getItem(TOKEN_KEY) === token) {
                    logout();
                }
            });
        };

        const handleStorage = (event: StorageEvent) => {
            if (
                event.storageArea !== localStorage ||
                (event.key !== TOKEN_KEY && event.key !== null)
            ) {
                return;
            }

            const token = localStorage.getItem(TOKEN_KEY);

            queryClient.clear();

            setSession({
                token,
                user: null,
                isLoading: Boolean(token),
            });

            if (token) {
                restoreSession(token);
            }
        };

        window.addEventListener('storage', handleStorage);

        const token = localStorage.getItem(TOKEN_KEY);

        if (token) {
            restoreSession(token);
        }

        return () => {
            apiClient.interceptors.response.eject(interceptor);
            window.removeEventListener('storage', handleStorage);
        };
    }, [enqueueSnackbar, loadUser, logout, queryClient]);

    const login = useCallback(async (payload: LoginRequest) => {
        const response = await authApi.login(payload);

        queryClient.clear();
        localStorage.setItem(TOKEN_KEY, response.token);

        setSession({
            token: response.token,
            user: null,
            isLoading: true,
        });

        try {
            await loadUser(response.token);
        } catch (error) {
            if (localStorage.getItem(TOKEN_KEY) === response.token) {
                logout();
            }

            throw error;
        }
    }, [loadUser, logout, queryClient]);

    const refreshUser = useCallback(async () => {
        if (session.token) {
            await loadUser(session.token);
        }
    }, [loadUser, session.token]);

    const value = useMemo<AuthContextValue>(
        () => ({
            user: session.user,
            token: session.token,
            isAuthenticated: Boolean(session.token && session.user),
            isAdmin: session.user?.role === 'ROLE_ADMIN',
            isLoading: session.isLoading,
            login,
            logout,
            refreshUser,
        }),
        [session, login, logout, refreshUser],
    );

    return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

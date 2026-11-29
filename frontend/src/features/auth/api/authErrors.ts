import { isAxiosError } from 'axios';

interface AuthErrorResponse {
    message?: string;
}

export function getAuthErrorMessage(
    error: unknown,
    fallback: string,
): string {
    if (!isAxiosError<AuthErrorResponse>(error)) {
        return fallback;
    }

    const status = error.response?.status;
    const message = error.response?.data?.message;

    if (!status) {
        return 'Не удалось подключиться к серверу. Проверьте соединение.';
    }

    if (status === 429) {
        return 'Слишком много запросов. Повторите попытку позже.';
    }

    if (
        ((status >= 400 && status < 500) || status === 503) &&
        typeof message === 'string' &&
        message.trim()
    ) {
        return message;
    }

    return fallback;
}

export function isEmailNotVerifiedError(error: unknown): boolean {
    return (
        isAxiosError<AuthErrorResponse>(error) &&
        error.response?.status === 403 &&
        error.response.data?.message === 'Электронная почта не подтверждена'
    );
}

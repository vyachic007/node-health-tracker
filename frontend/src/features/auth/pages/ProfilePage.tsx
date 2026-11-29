import {
    Alert,
    Avatar,
    Box,
    Button,
    Card,
    CardContent,
    Chip,
    Divider,
    Stack,
    TextField,
    Typography,
} from '@mui/material';
import ProfileIcon from '@mui/icons-material/Person';
import LockResetIcon from '@mui/icons-material/LockReset';
import VerifiedIcon from '@mui/icons-material/Verified';
import MarkEmailReadIcon from '@mui/icons-material/MarkEmailRead';
import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { useSnackbar } from 'notistack';
import { authApi } from '../api/authApi';
import { getAuthErrorMessage } from '../api/authErrors';
import { useAuth } from '../store/AuthContext';

export function ProfilePage() {
    const { user, logout } = useAuth();
    const navigate = useNavigate();
    const { enqueueSnackbar } = useSnackbar();

    const [username, setUsername] = useState(user?.username ?? '');
    const [currentPassword, setCurrentPassword] = useState('');
    const [newPassword, setNewPassword] = useState('');
    const [repeatPassword, setRepeatPassword] = useState('');

    const [pending, setPending] = useState<'profile' | 'password' | 'email-request' | 'email-confirm' | null>(null);
    const [profileError, setProfileError] = useState<string | null>(null);
    const [passwordError, setPasswordError] = useState<string | null>(null);

    const [newEmail, setNewEmail] = useState('');
    const [emailPassword, setEmailPassword] = useState('');
    const [emailCode, setEmailCode] = useState('');
    const [requestedEmail, setRequestedEmail] = useState<string | null>(null);
    const [emailError, setEmailError] = useState<string | null>(null);

    if (!user) {
        return null;
    }

    const finishChange = (message: string) => {
        logout();

        enqueueSnackbar(message, {
            variant: 'success',
        });

        navigate('/login', { replace: true });
    };

    const handleProfileUpdate = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setProfileError(null);

        const trimmedUsername = username.trim();

        if (!trimmedUsername || trimmedUsername === user.username) {
            return;
        }

        if (trimmedUsername.length > 100) {
            setProfileError('Логин не должен превышать 100 символов.');
            return;
        }

        setPending('profile');

        try {
            await authApi.updateProfile({
                username: trimmedUsername,
                email: user.email,
            });

            finishChange('Логин изменён. Войдите в систему повторно.');
        } catch (error) {
            setProfileError(getAuthErrorMessage(
                error,
                'Не удалось изменить логин.',
            ));
        } finally {
            setPending(null);
        }
    };

    const handlePasswordChange = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setPasswordError(null);

        if (newPassword !== repeatPassword) {
            setPasswordError('Пароли не совпадают.');
            return;
        }

        if (!newPassword.trim() || Array.from(newPassword).length < 8) {
            setPasswordError('Новый пароль должен содержать минимум 8 символов.');
            return;
        }

        const encoder = new TextEncoder();

        if (
            encoder.encode(currentPassword).length > 72 ||
            encoder.encode(newPassword).length > 72
        ) {
            setPasswordError('Пароль не должен превышать 72 байта.');
            return;
        }

        if (currentPassword === newPassword) {
            setPasswordError('Новый пароль должен отличаться от текущего.');
            return;
        }

        setPending('password');

        try {
            await authApi.changePassword({
                currentPassword,
                newPassword,
            });

            finishChange('Пароль изменён. Войдите в систему повторно.');
        } catch (error) {
            setPasswordError(getAuthErrorMessage(
                error,
                'Не удалось изменить пароль.',
            ));
        } finally {
            setPending(null);
        }
    };

    const handleEmailRequest = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setEmailError(null);

        const normalizedEmail = newEmail.trim().toLowerCase();

        if (normalizedEmail === user.email.toLowerCase()) {
            setEmailError('Новая почта должна отличаться от текущей.');
            return;
        }

        if (new TextEncoder().encode(emailPassword).length > 72) {
            setEmailError('Пароль не должен превышать 72 байта.');
            return;
        }

        setPending('email-request');

        try {
            await authApi.requestEmailChange({
                newEmail: normalizedEmail,
                currentPassword: emailPassword,
            });

            setRequestedEmail(normalizedEmail);
            setEmailPassword('');
            setEmailCode('');
        } catch (error) {
            setEmailError(getAuthErrorMessage(
                error,
                'Не удалось отправить код подтверждения.',
            ));
        } finally {
            setPending(null);
        }
    };

    const handleEmailConfirm = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        if (!requestedEmail || !/^[0-9]{6}$/.test(emailCode)) {
            return;
        }

        setEmailError(null);
        setPending('email-confirm');

        try {
            await authApi.confirmEmailChange({
                newEmail: requestedEmail,
                code: emailCode,
            });

            finishChange('Электронная почта изменена. Войдите в систему повторно.');
        } catch (error) {
            setEmailError(getAuthErrorMessage(
                error,
                'Не удалось подтвердить новую электронную почту.',
            ));
        } finally {
            setPending(null);
        }
    };

    return (
        <Stack spacing={3} sx={{ maxWidth: 1000, width: '100%' }}>
            <Box>
                <Typography variant="h4" sx={{ fontWeight: 800 }}>
                    Мой профиль
                </Typography>

                <Typography color="text.secondary">
                    Управление учётной записью и настройками безопасности
                </Typography>
            </Box>

            <Card variant="outlined">
                <CardContent>
                    <Stack spacing={3}>
                        <Stack direction="row" spacing={2} sx={{ alignItems: 'center' }}>
                            <Avatar
                                sx={{
                                    width: 64,
                                    height: 64,
                                    bgcolor: 'primary.main',
                                    color: 'primary.contrastText',
                                }}
                            >
                                <ProfileIcon fontSize="large" />
                            </Avatar>

                            <Box sx={{ minWidth: 0 }}>
                                <Typography variant="h6">
                                    {user.username}
                                </Typography>

                                <Typography
                                    color="text.secondary"
                                    sx={{ overflowWrap: 'anywhere' }}
                                >
                                    {user.email}
                                </Typography>

                                <Typography variant="body2" color="text.secondary">
                                    {user.role === 'ROLE_ADMIN'
                                        ? 'Администратор'
                                        : 'Пользователь'}
                                </Typography>
                            </Box>
                        </Stack>

                        <Divider />

                        <Typography variant="h6">
                            Основные данные
                        </Typography>

                        {profileError && (
                            <Alert severity="error">{profileError}</Alert>
                        )}

                        <Box component="form" onSubmit={handleProfileUpdate}>
                            <Stack spacing={2.5}>
                                <TextField
                                    label="Логин"
                                    value={username}
                                    autoComplete="username"
                                    onChange={(event) => setUsername(event.target.value)}
                                    disabled={pending !== null}
                                    fullWidth
                                    required
                                />

                                <TextField
                                    label="Электронная почта"
                                    value={user.email}
                                    slotProps={{ input: { readOnly: true } }}
                                    fullWidth
                                />

                                <Box>
                                    <Chip
                                        icon={user.emailVerified ? <VerifiedIcon /> : undefined}
                                        label={user.emailVerified
                                            ? 'Почта подтверждена'
                                            : 'Почта не подтверждена'}
                                        color={user.emailVerified ? 'success' : 'warning'}
                                        variant="outlined"
                                    />
                                </Box>

                                <Box>
                                    <Button
                                        type="submit"
                                        variant="contained"
                                        disabled={
                                            pending !== null ||
                                            !username.trim() ||
                                            username.trim() === user.username
                                        }
                                    >
                                        {pending === 'profile'
                                            ? 'Сохранение...'
                                            : 'Сохранить логин'}
                                    </Button>
                                </Box>
                            </Stack>
                        </Box>
                    </Stack>
                </CardContent>
            </Card>

            <Card variant="outlined">
                <CardContent>
                    <Stack spacing={3}>
                        <Stack direction="row" spacing={1.5} sx={{ alignItems: 'center' }}>
                            <LockResetIcon color="primary" />
                            <Typography variant="h6">
                                Изменение пароля
                            </Typography>
                        </Stack>

                        <Typography color="text.secondary">
                            После изменения пароля потребуется повторно войти в систему.
                        </Typography>

                        {passwordError && (
                            <Alert severity="error">{passwordError}</Alert>
                        )}

                        <Box component="form" onSubmit={handlePasswordChange}>
                            <Stack spacing={2.5}>
                                <TextField
                                    label="Текущий пароль"
                                    type="password"
                                    autoComplete="current-password"
                                    value={currentPassword}
                                    onChange={(event) => setCurrentPassword(event.target.value)}
                                    disabled={pending !== null}
                                    fullWidth
                                    required
                                />

                                <TextField
                                    label="Новый пароль"
                                    type="password"
                                    autoComplete="new-password"
                                    value={newPassword}
                                    onChange={(event) => setNewPassword(event.target.value)}
                                    helperText="Минимум 8 символов"
                                    disabled={pending !== null}
                                    fullWidth
                                    required
                                />

                                <TextField
                                    label="Повторите новый пароль"
                                    type="password"
                                    autoComplete="new-password"
                                    value={repeatPassword}
                                    onChange={(event) => setRepeatPassword(event.target.value)}
                                    disabled={pending !== null}
                                    fullWidth
                                    required
                                />

                                <Box>
                                    <Button
                                        type="submit"
                                        variant="contained"
                                        disabled={
                                            pending !== null ||
                                            !currentPassword.trim() ||
                                            !newPassword ||
                                            !repeatPassword
                                        }
                                    >
                                        {pending === 'password'
                                            ? 'Сохранение...'
                                            : 'Изменить пароль'}
                                    </Button>
                                </Box>
                            </Stack>
                        </Box>
                    </Stack>
                </CardContent>
            </Card>

            <Card variant="outlined">
                <CardContent>
                    <Stack spacing={3}>
                        <Stack direction="row" spacing={1.5} sx={{ alignItems: 'center' }}>
                            <MarkEmailReadIcon color="primary" />
                            <Typography variant="h6">
                                Изменение электронной почты
                            </Typography>
                        </Stack>

                        <Typography color="text.secondary">
                            Текущая почта останется действующей до подтверждения нового адреса.
                        </Typography>

                        {emailError && (
                            <Alert severity="error">{emailError}</Alert>
                        )}

                        {!requestedEmail ? (
                            <Box component="form" onSubmit={handleEmailRequest}>
                                <Stack spacing={2.5}>
                                    <TextField
                                        label="Новая электронная почта"
                                        type="email"
                                        autoComplete="email"
                                        value={newEmail}
                                        onChange={(event) => setNewEmail(event.target.value)}
                                        disabled={pending !== null}
                                        slotProps={{ htmlInput: { maxLength: 255 } }}
                                        fullWidth
                                        required
                                    />

                                    <TextField
                                        label="Текущий пароль"
                                        type="password"
                                        autoComplete="current-password"
                                        value={emailPassword}
                                        onChange={(event) => setEmailPassword(event.target.value)}
                                        disabled={pending !== null}
                                        fullWidth
                                        required
                                    />

                                    <Box>
                                        <Button
                                            type="submit"
                                            variant="contained"
                                            disabled={
                                                pending !== null ||
                                                !newEmail.trim() ||
                                                !emailPassword.trim()
                                            }
                                        >
                                            {pending === 'email-request'
                                                ? 'Отправка...'
                                                : 'Отправить код'}
                                        </Button>
                                    </Box>
                                </Stack>
                            </Box>
                        ) : (
                            <Box component="form" onSubmit={handleEmailConfirm}>
                                <Stack spacing={2.5}>
                                    <Alert severity="info">
                                        Запрос кода для {requestedEmail} выполнен.
                                        Проверьте почтовый ящик.
                                    </Alert>

                                    <TextField
                                        label="Код подтверждения"
                                        value={emailCode}
                                        autoComplete="one-time-code"
                                        onChange={(event) => {
                                            setEmailCode(
                                                event.target.value.replace(/[^0-9]/g, '').slice(0, 6),
                                            );
                                        }}
                                        slotProps={{
                                            htmlInput: {
                                                inputMode: 'numeric',
                                                maxLength: 6,
                                            },
                                        }}
                                        helperText="Введите шестизначный код из письма"
                                        disabled={pending !== null}
                                        fullWidth
                                        required
                                    />

                                    <Stack
                                        direction={{ xs: 'column', sm: 'row' }}
                                        spacing={2}
                                    >
                                        <Button
                                            type="submit"
                                            variant="contained"
                                            disabled={
                                                pending !== null ||
                                                emailCode.length !== 6
                                            }
                                        >
                                            {pending === 'email-confirm'
                                                ? 'Подтверждение...'
                                                : 'Подтвердить новую почту'}
                                        </Button>

                                        <Button
                                            type="button"
                                            variant="outlined"
                                            disabled={pending !== null}
                                            onClick={() => {
                                                setRequestedEmail(null);
                                                setEmailCode('');
                                                setEmailError(null);
                                            }}
                                        >
                                            Запросить новый код
                                        </Button>
                                    </Stack>
                                </Stack>
                            </Box>
                        )}
                    </Stack>
                </CardContent>
            </Card>
        </Stack>
    );
}

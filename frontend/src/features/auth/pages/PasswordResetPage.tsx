import {
    Alert,
    Box,
    Button,
    Card,
    CardContent,
    Container,
    Link,
    Stack,
    TextField,
    Typography,
} from '@mui/material';
import LockResetIcon from '@mui/icons-material/LockReset';
import { useState, type FormEvent } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { useSnackbar } from 'notistack';
import { authApi } from '../api/authApi';
import { getAuthErrorMessage } from '../api/authErrors';

export function PasswordResetPage() {
    const navigate = useNavigate();
    const { enqueueSnackbar } = useSnackbar();

    const [step, setStep] = useState<'request' | 'confirm'>('request');
    const [email, setEmail] = useState('');
    const [token, setToken] = useState('');
    const [password, setPassword] = useState('');
    const [repeatPassword, setRepeatPassword] = useState('');

    const [isSubmitting, setIsSubmitting] = useState(false);
    const [notice, setNotice] = useState<string | null>(null);
    const [error, setError] = useState<string | null>(null);

    const changeStep = (nextStep: 'request' | 'confirm') => {
        setError(null);
        setNotice(null);
        setToken('');
        setPassword('');
        setRepeatPassword('');
        setStep(nextStep);
    };

    const handleRequest = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setIsSubmitting(true);
        setError(null);
        setNotice(null);

        try {
            await authApi.requestPasswordReset({
                email: email.trim(),
            });

            setStep('confirm');
            setNotice(
                'Если восстановление доступно для указанного аккаунта, письмо поступит на электронную почту.',
            );
        } catch (error) {
            setError(getAuthErrorMessage(
                error,
                'Не удалось запросить восстановление пароля.',
            ));
        } finally {
            setIsSubmitting(false);
        }
    };

    const handleConfirm = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setError(null);
        setNotice(null);

        if (password !== repeatPassword) {
            setError('Пароли не совпадают.');
            return;
        }

        if (!password.trim() || Array.from(password).length < 8) {
            setError('Пароль должен содержать минимум 8 символов.');
            return;
        }

        if (new TextEncoder().encode(password).length > 72) {
            setError('Пароль не должен превышать 72 байта.');
            return;
        }

        setIsSubmitting(true);

        try {
            await authApi.confirmPasswordReset({
                token: token.trim(),
                newPassword: password,
            });

            enqueueSnackbar('Пароль успешно изменён. Войдите в систему.', {
                variant: 'success',
            });

            navigate('/login', { replace: true });
        } catch (error) {
            setError(getAuthErrorMessage(
                error,
                'Не удалось восстановить пароль.',
            ));
        } finally {
            setIsSubmitting(false);
        }
    };

    return (
        <Box
            sx={{
                minHeight: '100vh',
                display: 'flex',
                alignItems: 'center',
                background:
                    'radial-gradient(circle at top right, rgba(36, 88, 211, 0.18), transparent 35%), radial-gradient(circle at bottom left, rgba(15, 118, 110, 0.16), transparent 32%)',
            }}
        >
            <Container maxWidth="sm">
                <Card
                    elevation={0}
                    sx={{
                        border: 1,
                        borderColor: 'divider',
                        boxShadow: '0 24px 80px rgba(15, 23, 42, 0.16)',
                    }}
                >
                    <CardContent sx={{ p: { xs: 3, sm: 5 } }}>
                        <Stack spacing={3}>
                            <Stack spacing={1} sx={{ alignItems: 'center' }}>
                                <Box
                                    sx={{
                                        width: 64,
                                        height: 64,
                                        borderRadius: 4,
                                        display: 'grid',
                                        placeItems: 'center',
                                        color: 'primary.main',
                                        background:
                                            'linear-gradient(135deg, rgba(36, 88, 211, 0.16), rgba(94, 234, 212, 0.18))',
                                    }}
                                >
                                    <LockResetIcon fontSize="large" />
                                </Box>

                                <Typography variant="h4" sx={{ textAlign: 'center' }}>
                                    {step === 'request'
                                        ? 'Восстановление пароля'
                                        : 'Новый пароль'}
                                </Typography>

                                <Typography
                                    color="text.secondary"
                                    sx={{ textAlign: 'center' }}
                                >
                                    {step === 'request'
                                        ? 'Укажите электронную почту вашего аккаунта'
                                        : 'Введите токен из письма и придумайте новый пароль'}
                                </Typography>
                            </Stack>

                            {error && <Alert severity="error">{error}</Alert>}
                            {notice && <Alert severity="info">{notice}</Alert>}

                            {step === 'request' ? (
                                <Box component="form" onSubmit={handleRequest}>
                                    <Stack spacing={2.5}>
                                        <TextField
                                            label="Email"
                                            type="email"
                                            autoComplete="email"
                                            value={email}
                                            onChange={(event) => setEmail(event.target.value)}
                                            disabled={isSubmitting}
                                            fullWidth
                                            required
                                        />

                                        <Button
                                            type="submit"
                                            variant="contained"
                                            size="large"
                                            disabled={isSubmitting || !email.trim()}
                                        >
                                            {isSubmitting
                                                ? 'Отправка...'
                                                : 'Отправить письмо'}
                                        </Button>

                                        <Button
                                            type="button"
                                            disabled={isSubmitting}
                                            onClick={() => changeStep('confirm')}
                                        >
                                            Уже есть токен?
                                        </Button>
                                    </Stack>
                                </Box>
                            ) : (
                                <Box component="form" onSubmit={handleConfirm}>
                                    <Stack spacing={2.5}>
                                        <TextField
                                            label="Токен восстановления"
                                            value={token}
                                            onChange={(event) => setToken(event.target.value)}
                                            helperText="Скопируйте одноразовый токен из письма"
                                            autoComplete="off"
                                            disabled={isSubmitting}
                                            fullWidth
                                            required
                                        />

                                        <TextField
                                            label="Новый пароль"
                                            type="password"
                                            autoComplete="new-password"
                                            value={password}
                                            onChange={(event) => setPassword(event.target.value)}
                                            helperText="Минимум 8 символов"
                                            disabled={isSubmitting}
                                            fullWidth
                                            required
                                        />

                                        <TextField
                                            label="Повторите пароль"
                                            type="password"
                                            autoComplete="new-password"
                                            value={repeatPassword}
                                            onChange={(event) => setRepeatPassword(event.target.value)}
                                            disabled={isSubmitting}
                                            fullWidth
                                            required
                                        />

                                        <Button
                                            type="submit"
                                            variant="contained"
                                            size="large"
                                            disabled={
                                                isSubmitting ||
                                                !token.trim() ||
                                                !password ||
                                                !repeatPassword
                                            }
                                        >
                                            {isSubmitting
                                                ? 'Сохранение...'
                                                : 'Сохранить пароль'}
                                        </Button>

                                        <Button
                                            type="button"
                                            disabled={isSubmitting}
                                            onClick={() => changeStep('request')}
                                        >
                                            Запросить новое письмо
                                        </Button>
                                    </Stack>
                                </Box>
                            )}

                            <Typography variant="body2" sx={{ textAlign: 'center' }}>
                                <Link
                                    component={RouterLink}
                                    to="/login"
                                    underline="hover"
                                >
                                    Вернуться ко входу
                                </Link>
                            </Typography>
                        </Stack>
                    </CardContent>
                </Card>
            </Container>
        </Box>
    );
}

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
import MarkEmailReadIcon from '@mui/icons-material/MarkEmailRead';
import { useEffect, useState, type FormEvent } from 'react';
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom';
import { useSnackbar } from 'notistack';
import { authApi } from '../api/authApi';
import { getAuthErrorMessage } from '../api/authErrors';

interface VerificationLocationState {
    email?: string;
    codeRequested?: boolean;
}

export function EmailVerificationPage() {
    const navigate = useNavigate();
    const location = useLocation();
    const { enqueueSnackbar } = useSnackbar();

    const state = location.state as VerificationLocationState | null;

    const [email, setEmail] = useState(state?.email ?? '');
    const [password, setPassword] = useState('');
    const [code, setCode] = useState('');
    const [secondsLeft, setSecondsLeft] = useState(
        state?.codeRequested ? 60 : 0,
    );

    const [pending, setPending] = useState<'confirm' | 'resend' | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [notice, setNotice] = useState<string | null>(
        state?.codeRequested
            ? 'Код подтверждения отправлен. Проверьте почту.'
            : null,
    );

    useEffect(() => {
        if (secondsLeft <= 0) {
            return;
        }

        const timer = window.setTimeout(() => {
            setSecondsLeft((value) => Math.max(0, value - 1));
        }, 1000);

        return () => window.clearTimeout(timer);
    }, [secondsLeft]);

    const handleConfirm = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        setError(null);
        setNotice(null);
        setPending('confirm');

        try {
            await authApi.confirmEmail({
                email: email.trim(),
                code,
                password,
            });

            enqueueSnackbar('Электронная почта подтверждена', {
                variant: 'success',
            });

            navigate('/login', { replace: true });
        } catch (error) {
            setError(getAuthErrorMessage(
                error,
                'Не удалось подтвердить электронную почту.',
            ));
        } finally {
            setPending(null);
        }
    };

    const handleResend = async () => {
        setError(null);
        setNotice(null);
        setPending('resend');

        try {
            await authApi.resendVerificationCode({
                email: email.trim(),
            });

            setSecondsLeft(60);
            setCode('');
            setNotice(
                'Если отправка кода доступна, письмо поступит на указанную почту.',
            );
        } catch (error) {
            setError(getAuthErrorMessage(
                error,
                'Не удалось запросить код подтверждения.',
            ));
        } finally {
            setPending(null);
        }
    };

    return (
        <Box
            sx={{
                minHeight: '100vh',
                display: 'flex',
                alignItems: 'center',
                background:
                    'radial-gradient(circle at top left, rgba(36, 88, 211, 0.20), transparent 34%), radial-gradient(circle at bottom right, rgba(15, 118, 110, 0.18), transparent 28%)',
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
                                    <MarkEmailReadIcon fontSize="large" />
                                </Box>

                                <Typography variant="h4" sx={{ textAlign: 'center' }}>
                                    Подтверждение почты
                                </Typography>

                                <Typography
                                    color="text.secondary"
                                    sx={{ textAlign: 'center' }}
                                >
                                    Подтвердите электронную почту для доступа к системе
                                </Typography>
                            </Stack>

                            {error && <Alert severity="error">{error}</Alert>}
                            {notice && <Alert severity="info">{notice}</Alert>}

                            <Box component="form" onSubmit={handleConfirm}>
                                <Stack spacing={2.5}>
                                    <TextField
                                        label="Email"
                                        type="email"
                                        autoComplete="email"
                                        value={email}
                                        onChange={(event) => setEmail(event.target.value)}
                                        disabled={pending !== null}
                                        fullWidth
                                        required
                                    />

                                    <TextField
                                        label="Пароль аккаунта"
                                        type="password"
                                        autoComplete="current-password"
                                        value={password}
                                        onChange={(event) => setPassword(event.target.value)}
                                        disabled={pending !== null}
                                        fullWidth
                                        required
                                    />

                                    <TextField
                                        label="Код подтверждения"
                                        value={code}
                                        autoComplete="one-time-code"
                                        onChange={(event) => {
                                            setCode(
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

                                    <Button
                                        type="submit"
                                        variant="contained"
                                        size="large"
                                        disabled={
                                            pending !== null ||
                                            !email.trim() ||
                                            !password.trim() ||
                                            code.length !== 6
                                        }
                                    >
                                        {pending === 'confirm'
                                            ? 'Подтверждение...'
                                            : 'Подтвердить почту'}
                                    </Button>

                                    <Button
                                        type="button"
                                        variant="outlined"
                                        onClick={handleResend}
                                        disabled={
                                            pending !== null ||
                                            secondsLeft > 0 ||
                                            !email.trim()
                                        }
                                    >
                                        {pending === 'resend'
                                            ? 'Отправка...'
                                            : secondsLeft > 0
                                                ? `Повторная отправка через ${secondsLeft} сек.`
                                                : 'Отправить код'}
                                    </Button>

                                    <Typography
                                        variant="body2"
                                        sx={{ textAlign: 'center' }}
                                    >
                                        <Link
                                            component={RouterLink}
                                            to="/login"
                                            underline="hover"
                                        >
                                            Вернуться ко входу
                                        </Link>
                                    </Typography>
                                </Stack>
                            </Box>
                        </Stack>
                    </CardContent>
                </Card>
            </Container>
        </Box>
    );
}

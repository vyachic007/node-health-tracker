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
import MonitorHeartIcon from '@mui/icons-material/MonitorHeart';
import { useState } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { useSnackbar } from 'notistack';
import { useAuth } from '../store/AuthContext';
import { getAuthErrorMessage, isEmailNotVerifiedError } from '../api/authErrors';

export function LoginPage() {
    const navigate = useNavigate();
    const { enqueueSnackbar } = useSnackbar();
    const { login } = useAuth();

    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const [error, setError] = useState<string | null>(null);
    const [isSubmitting, setIsSubmitting] = useState(false);

    const handleSubmit = async () => {
        setError(null);
        setIsSubmitting(true);

        try {
            await login({
                username: username.trim(),
                password,
            });

            enqueueSnackbar('Вход выполнен успешно', { variant: 'success' });
            navigate('/dashboard', { replace: true });
        } catch (error) {
            if (isEmailNotVerifiedError(error)) {
                navigate('/email-verification');
                return;
            }

            setError(getAuthErrorMessage(error, 'Не удалось войти в систему.'));
        } finally {
            setIsSubmitting(false);
        }
    };

    const isSubmitDisabled =
        isSubmitting ||
        username.trim().length === 0 ||
        password.trim().length === 0;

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
                                        bgcolor: 'primary.main',
                                        background:
                                            'linear-gradient(135deg, rgba(36, 88, 211, 0.16), rgba(94, 234, 212, 0.18))',
                                    }}
                                >
                                    <MonitorHeartIcon fontSize="large" />
                                </Box>

                                <Typography variant="h4" sx={{ textAlign: 'center' }}>
                                    Node Health Tracker
                                </Typography>

                                <Typography color="text.secondary" sx={{ textAlign: 'center' }}>
                                    Диагностический мониторинг сервисов, инцидентов и уведомлений
                                </Typography>
                            </Stack>

                            {error && <Alert severity="error">{error}</Alert>}

                            <Stack spacing={2.5}>
                                <TextField
                                    label="Логин"
                                    autoComplete="username"
                                    value={username}
                                    onChange={(event) => setUsername(event.target.value)}
                                    fullWidth
                                    required
                                />

                                <TextField
                                    label="Пароль"
                                    autoComplete="current-password"
                                    type="password"
                                    value={password}
                                    onChange={(event) => setPassword(event.target.value)}
                                    fullWidth
                                    required
                                />

                                <Button
                                    type="button"
                                    variant="contained"
                                    size="large"
                                    onClick={handleSubmit}
                                    disabled={isSubmitDisabled}
                                >
                                    {isSubmitting ? 'Выполняется вход...' : 'Войти'}
                                </Button>

                                <Stack spacing={1} sx={{ alignItems: 'center' }}>
                                    <Typography variant="body2">
                                        <Link
                                            component={RouterLink}
                                            to="/password-reset"
                                            underline="hover"
                                        >
                                            Забыли пароль?
                                        </Link>
                                    </Typography>

                                    <Typography variant="body2" color="text.secondary">
                                        Нет аккаунта?{' '}
                                        <Link
                                            component={RouterLink}
                                            to="/register"
                                            underline="hover"
                                            sx={{ fontWeight: 700 }}
                                        >
                                            Зарегистрироваться
                                        </Link>
                                    </Typography>
                                </Stack>
                            </Stack>
                        </Stack>
                    </CardContent>
                </Card>
            </Container>
        </Box>
    );
}
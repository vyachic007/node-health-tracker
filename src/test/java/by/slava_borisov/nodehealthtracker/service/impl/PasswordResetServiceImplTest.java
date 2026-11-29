package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.config.PasswordResetProperties;
import by.slava_borisov.nodehealthtracker.dto.user.PasswordResetConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.PasswordResetRequest;
import by.slava_borisov.nodehealthtracker.exception.InvalidOperationException;
import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.PasswordResetToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.RoleName;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.PasswordResetTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.PasswordResetMailService;
import by.slava_borisov.nodehealthtracker.util.Messages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Тесты PasswordResetServiceImpl")
class PasswordResetServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private PasswordResetMailService passwordResetMailService;

    @Mock
    private PasswordResetProperties passwordResetProperties;

    @Mock
    private EmailVerificationTokenRepository emailVerificationTokenRepository;

    @InjectMocks
    private PasswordResetServiceImpl passwordResetService;

    private User activeUser;
    private User blockedUser;
    private PasswordResetToken validToken;

    @BeforeEach
    void setUp() {
        activeUser = new User();
        activeUser.setId(1L);
        activeUser.setUsername("testuser");
        activeUser.setEmail("test@example.com");
        activeUser.setPasswordHash("encodedOldPassword");
        activeUser.setStatus(UserStatus.ACTIVE);
        activeUser.setEmailVerified(true);

        blockedUser = new User();
        blockedUser.setId(2L);
        blockedUser.setUsername("blockeduser");
        blockedUser.setEmail("blocked@example.com");
        blockedUser.setStatus(UserStatus.BLOCKED);

        validToken = new PasswordResetToken();
        validToken.setId(100L);
        validToken.setUser(activeUser);
        validToken.setTokenHash("hashed-token");
        validToken.setCreatedAt(LocalDateTime.now());
        validToken.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        validToken.setUsedAt(null);
    }

    @Test
    @DisplayName("Запросить сброс пароля - успешно")
    void requestPasswordReset_success() {
        PasswordResetRequest request = new PasswordResetRequest("test@example.com");
        when(passwordResetProperties.isLogToken()).thenReturn(false);
        when(userRepository.findByEmailForUpdate("test@example.com")).thenReturn(Optional.of(activeUser));
        when(passwordResetTokenRepository.save(any(PasswordResetToken.class))).thenReturn(validToken);

        passwordResetService.requestPasswordReset(request);

        verify(passwordResetTokenRepository).invalidateUnusedTokens(
                eq(1L),
                any(LocalDateTime.class)
        );

        verify(passwordResetTokenRepository, times(1)).save(any(PasswordResetToken.class));
        verify(passwordResetMailService, times(1)).sendPasswordResetToken(
                eq(activeUser),
                anyString(),
                any(LocalDateTime.class)
        );
    }

    @Test
    @DisplayName("Запросить сброс пароля - пользователь не найден (безопасный фолбэк)")
    void requestPasswordReset_userNotFound_doesNothing() {
        PasswordResetRequest request = new PasswordResetRequest("unknown@example.com");
        when(userRepository.findByEmailForUpdate("unknown@example.com")).thenReturn(Optional.empty());

        passwordResetService.requestPasswordReset(request);

        verify(passwordResetTokenRepository, never()).save(any());
        verify(passwordResetMailService, never()).sendPasswordResetToken(any(), any(), any());
    }

    @Test
    @DisplayName("Запросить сброс пароля - пользователь заблокирован")
    void requestPasswordReset_userBlocked_doesNothing() {
        PasswordResetRequest request = new PasswordResetRequest("blocked@example.com");
        when(userRepository.findByEmailForUpdate("blocked@example.com")).thenReturn(Optional.of(blockedUser));

        passwordResetService.requestPasswordReset(request);

        verify(passwordResetTokenRepository, never()).save(any());
        verify(passwordResetMailService, never()).sendPasswordResetToken(any(), any(), any());
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - успешно")
    void confirmPasswordReset_success() {
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("raw-token", "newPassword");

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken.getUser().getId()));

        when(userRepository.findByIdForUpdate(validToken.getUser().getId()))
                .thenReturn(Optional.of(validToken.getUser()));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));
        when(passwordEncoder.matches("newPassword", "encodedOldPassword")).thenReturn(false);
        when(passwordEncoder.encode("newPassword")).thenReturn("encodedNewPassword");
        when(userRepository.save(any(User.class))).thenReturn(activeUser);

        passwordResetService.confirmPasswordReset(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(userCaptor.capture());
        assertEquals("encodedNewPassword", userCaptor.getValue().getPasswordHash());
        assertNotNull(userCaptor.getValue().getPasswordChangedAt());

        assertNotNull(activeUser.getCredentialsChangedAt());

        verify(passwordResetTokenRepository).invalidateUnusedTokens(
                1L,
                activeUser.getCredentialsChangedAt()
        );
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - токен не найден")
    void confirmPasswordReset_tokenNotFound_throwsException() {
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("invalid-token", "newPassword");
        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString())).thenReturn(Optional.empty());

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(request)
        );

        assertEquals(Messages.PASSWORD_RESET_TOKEN_INVALID, exception.getMessage());
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - токен уже использован")
    void confirmPasswordReset_tokenAlreadyUsed_throwsException() {
        validToken.setUsedAt(LocalDateTime.now().minusMinutes(10));
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("raw-token", "newPassword");

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken.getUser().getId()));

        when(userRepository.findByIdForUpdate(validToken.getUser().getId()))
                .thenReturn(Optional.of(validToken.getUser()));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(request)
        );

        assertEquals(Messages.PASSWORD_RESET_TOKEN_ALREADY_USED, exception.getMessage());
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - токен просрочен")
    void confirmPasswordReset_tokenExpired_throwsException() {
        validToken.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("raw-token", "newPassword");

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken.getUser().getId()));

        when(userRepository.findByIdForUpdate(validToken.getUser().getId()))
                .thenReturn(Optional.of(validToken.getUser()));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(request)
        );

        assertEquals(Messages.PASSWORD_RESET_TOKEN_EXPIRED, exception.getMessage());
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - пользователь заблокирован")
    void confirmPasswordReset_userBlocked_throwsException() {
        validToken.setUser(blockedUser);
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("raw-token", "newPassword");

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken.getUser().getId()));

        when(userRepository.findByIdForUpdate(validToken.getUser().getId()))
                .thenReturn(Optional.of(validToken.getUser()));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(request)
        );

        assertEquals(Messages.USER_BLOCKED, exception.getMessage());
    }

    @Test
    @DisplayName("Подтвердить сброс пароля - новый пароль совпадает со старым")
    void confirmPasswordReset_samePassword_throwsException() {
        PasswordResetConfirmRequest request = new PasswordResetConfirmRequest("raw-token", "newPassword");

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken.getUser().getId()));

        when(userRepository.findByIdForUpdate(validToken.getUser().getId()))
                .thenReturn(Optional.of(validToken.getUser()));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));
        when(passwordEncoder.matches("newPassword", "encodedOldPassword")).thenReturn(true);

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(request)
        );

        assertEquals(Messages.NEW_PASSWORD_MUST_BE_DIFFERENT, exception.getMessage());
    }

    @Test
    @DisplayName("Восстановление пароля - электронная почта не подтверждена")
    void requestPasswordReset_emailNotVerified_doesNothing() {
        activeUser.setEmailVerified(false);

        when(userRepository.findByEmailForUpdate("test@example.com"))
                .thenReturn(Optional.of(activeUser));

        passwordResetService.requestPasswordReset(
                new PasswordResetRequest("test@example.com")
        );

        verifyNoInteractions(passwordResetTokenRepository);
        verifyNoInteractions(passwordResetMailService);
    }

    @Test
    @DisplayName("Восстановление пароля - повторный запрос раньше установленного интервала")
    void requestPasswordReset_tooSoon_doesNothing() {
        when(userRepository.findByEmailForUpdate("test@example.com"))
                .thenReturn(Optional.of(activeUser));

        when(passwordResetTokenRepository.existsByUserIdAndCreatedAtAfter(
                eq(1L),
                any(LocalDateTime.class)
        )).thenReturn(true);

        passwordResetService.requestPasswordReset(
                new PasswordResetRequest("test@example.com")
        );

        verify(passwordResetTokenRepository, never()).save(any());
        verify(passwordResetTokenRepository, never())
                .invalidateUnusedTokens(any(), any());

        verifyNoInteractions(passwordResetMailService);
    }

    @Test
    @DisplayName("Новый неподтверждённый пользователь может запросить восстановление")
    void requestPasswordReset_pendingRegistration_success() {
        activeUser.setEmailVerified(false);
        activeUser.setRegistrationPending(true);
        activeUser.setRole(RoleName.ROLE_USER);

        when(userRepository.findByEmailForUpdate("test@example.com"))
                .thenReturn(Optional.of(activeUser));

        when(passwordResetTokenRepository.save(any(PasswordResetToken.class)))
                .thenReturn(validToken);

        passwordResetService.requestPasswordReset(
                new PasswordResetRequest("test@example.com")
        );

        verify(passwordResetMailService).sendPasswordResetToken(
                eq(activeUser),
                anyString(),
                any(LocalDateTime.class)
        );

        assertFalse(activeUser.isEmailVerified());
        assertTrue(activeUser.isRegistrationPending());
    }

    @Test
    @DisplayName("Неподтверждённый администратор не может запросить восстановление")
    void requestPasswordReset_pendingAdmin_doesNothing() {
        activeUser.setEmailVerified(false);
        activeUser.setRegistrationPending(true);
        activeUser.setRole(RoleName.ROLE_ADMIN);

        when(userRepository.findByEmailForUpdate("test@example.com"))
                .thenReturn(Optional.of(activeUser));

        passwordResetService.requestPasswordReset(
                new PasswordResetRequest("test@example.com")
        );

        verifyNoInteractions(
                passwordResetTokenRepository,
                passwordResetMailService
        );
    }

    @Test
    @DisplayName("Заблокированная незавершённая регистрация не восстанавливается")
    void requestPasswordReset_blockedPendingRegistration_doesNothing() {
        blockedUser.setEmailVerified(false);
        blockedUser.setRegistrationPending(true);
        blockedUser.setRole(RoleName.ROLE_USER);

        when(userRepository.findByEmailForUpdate("blocked@example.com"))
                .thenReturn(Optional.of(blockedUser));

        passwordResetService.requestPasswordReset(
                new PasswordResetRequest("blocked@example.com")
        );

        verifyNoInteractions(
                passwordResetTokenRepository,
                passwordResetMailService
        );
    }

    @Test
    @DisplayName("Восстановление завершает регистрацию и аннулирует код подтверждения")
    void confirmPasswordReset_pendingRegistration_success() {
        activeUser.setEmailVerified(false);
        activeUser.setRegistrationPending(true);
        activeUser.setRole(RoleName.ROLE_USER);

        EmailVerificationToken verificationToken =
                new EmailVerificationToken();

        verificationToken.setUser(activeUser);

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(1L));

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(activeUser));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));

        when(passwordEncoder.encode("newPassword"))
                .thenReturn("encodedNewPassword");

        when(emailVerificationTokenRepository.findByUserId(1L))
                .thenReturn(Optional.of(verificationToken));

        passwordResetService.confirmPasswordReset(
                new PasswordResetConfirmRequest(
                        "raw-token",
                        "newPassword"
                )
        );

        assertTrue(activeUser.isEmailVerified());
        assertFalse(activeUser.isRegistrationPending());

        assertEquals(
                "encodedNewPassword",
                activeUser.getPasswordHash()
        );

        assertNotNull(verificationToken.getUsedAt());

        assertEquals(
                activeUser.getCredentialsChangedAt(),
                verificationToken.getUsedAt()
        );

        verify(userRepository).save(activeUser);

        verify(passwordResetTokenRepository).invalidateUnusedTokens(
                1L,
                activeUser.getCredentialsChangedAt()
        );
    }

    @Test
    @DisplayName("Старый неподтверждённый аккаунт не восстанавливается даже при наличии токена")
    void confirmPasswordReset_legacyUnverifiedAccount_rejected() {
        activeUser.setEmailVerified(false);
        activeUser.setRegistrationPending(false);
        activeUser.setRole(RoleName.ROLE_USER);

        when(passwordResetTokenRepository.findUserIdByTokenHash(anyString()))
                .thenReturn(Optional.of(1L));

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(activeUser));

        when(passwordResetTokenRepository.findByTokenHash(anyString()))
                .thenReturn(Optional.of(validToken));

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> passwordResetService.confirmPasswordReset(
                        new PasswordResetConfirmRequest(
                                "raw-token",
                                "newPassword"
                        )
                )
        );

        assertEquals(
                Messages.EMAIL_NOT_VERIFIED,
                exception.getMessage()
        );

        assertFalse(activeUser.isEmailVerified());
        assertEquals("encodedOldPassword", activeUser.getPasswordHash());

        verify(userRepository, never()).save(any());

        verifyNoInteractions(
                passwordEncoder,
                emailVerificationTokenRepository
        );
    }
}

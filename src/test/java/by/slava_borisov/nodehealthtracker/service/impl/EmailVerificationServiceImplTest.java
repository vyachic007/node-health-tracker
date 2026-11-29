package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.config.EmailVerificationProperties;
import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;
import by.slava_borisov.nodehealthtracker.exception.InvalidCredentialsException;
import by.slava_borisov.nodehealthtracker.exception.InvalidOperationException;
import by.slava_borisov.nodehealthtracker.exception.UserAlreadyExistsException;
import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.RoleName;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.PasswordResetTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.CurrentUserService;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.util.EmailVerificationCodeHasher;
import by.slava_borisov.nodehealthtracker.util.Messages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Тесты EmailVerificationServiceImpl")
class EmailVerificationServiceImplTest {

    private static final String EMAIL = "user@example.com";
    private static final String NEW_EMAIL = "new@example.com";
    private static final String PASSWORD = "password123";
    private static final String PASSWORD_HASH = "encodedPassword";
    private static final String CODE = "042815";

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailVerificationTokenRepository tokenRepository;

    @Mock
    private EmailVerificationMailService mailService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    private EmailVerificationCodeHasher codeHasher;
    private EmailVerificationServiceImpl service;
    private User user;
    private EmailVerificationToken token;

    @BeforeEach
    void setUp() {
        EmailVerificationProperties properties =
                new EmailVerificationProperties();

        codeHasher = new EmailVerificationCodeHasher(
                "email-verification-test-secret-key-1234567890"
        );

        service = new EmailVerificationServiceImpl(
                userRepository,
                tokenRepository,
                mailService,
                properties,
                passwordEncoder,
                codeHasher,
                currentUserService,
                passwordResetTokenRepository
        );

        LocalDateTime now = LocalDateTime.now();

        user = new User();
        user.setId(1L);
        user.setUsername("testuser");
        user.setEmail(EMAIL);
        user.setPasswordHash(PASSWORD_HASH);
        user.setStatus(UserStatus.ACTIVE);
        user.setRole(RoleName.ROLE_USER);
        user.setEmailVerified(false);
        user.setCreatedAt(now.minusDays(1));
        user.setUpdatedAt(now.minusDays(1));
        user.setCredentialsChangedAt(now.minusDays(1));

        token = new EmailVerificationToken();
        token.setId(100L);
        token.setUser(user);
        token.setEmail(EMAIL);
        token.setCodeHash(codeHasher.hash(1L, EMAIL, CODE));
        token.setCreatedAt(now.minusMinutes(2));
        token.setExpiresAt(now.plusMinutes(8));
        token.setFailedAttempts(0);
    }

    @Test
    @DisplayName("Первичная отправка создаёт код и сохраняет его хеш")
    void sendVerificationCode_success() {
        when(userRepository.findByEmailForUpdate(EMAIL))
                .thenReturn(Optional.of(user));

        when(tokenRepository.findByUserId(1L))
                .thenReturn(Optional.empty());

        when(tokenRepository.save(any(EmailVerificationToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.sendVerificationCode(" USER@example.com ");

        ArgumentCaptor<EmailVerificationToken> tokenCaptor =
                ArgumentCaptor.forClass(EmailVerificationToken.class);

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(tokenRepository).save(tokenCaptor.capture());

        EmailVerificationToken savedToken = tokenCaptor.getValue();

        verify(mailService).sendVerificationCode(
                eq(EMAIL),
                codeCaptor.capture(),
                eq(savedToken.getExpiresAt())
        );

        String rawCode = codeCaptor.getValue();

        assertTrue(rawCode.matches("[0-9]{6}"));
        assertNotEquals(rawCode, savedToken.getCodeHash());
        assertTrue(codeHasher.matches(
                1L, EMAIL, rawCode, savedToken.getCodeHash()
        ));
        assertEquals(0, savedToken.getFailedAttempts());
        assertNull(savedToken.getUsedAt());
        assertEquals(
                savedToken.getCreatedAt().plusMinutes(10),
                savedToken.getExpiresAt()
        );
        assertFalse(user.isEmailVerified());
    }

    @Test
    @DisplayName("Повторная отправка раньше 60 секунд запрещена")
    void sendVerificationCode_tooSoon_doesNothing() {
        token.setCreatedAt(LocalDateTime.now().minusSeconds(10));

        mockExistingToken();

        service.sendVerificationCode(EMAIL);

        verify(tokenRepository, never()).save(any());
        verifyNoInteractions(mailService);
    }

    @Test
    @DisplayName("Повторная отправка обновляет код и сбрасывает попытки")
    void sendVerificationCode_afterInterval_updatesToken() {
        token.setFailedAttempts(5);
        token.setUsedAt(LocalDateTime.now().minusMinutes(1));
        token.setCodeHash("previous-hash");

        mockExistingToken();

        when(tokenRepository.save(token)).thenReturn(token);

        service.sendVerificationCode(EMAIL);

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(tokenRepository).save(token);

        verify(mailService).sendVerificationCode(
                eq(EMAIL),
                codeCaptor.capture(),
                eq(token.getExpiresAt())
        );

        assertNotEquals("previous-hash", token.getCodeHash());
        assertTrue(codeHasher.matches(
                1L, EMAIL, codeCaptor.getValue(), token.getCodeHash()
        ));
        assertEquals(0, token.getFailedAttempts());
        assertNull(token.getUsedAt());
    }

    @Test
    @DisplayName("Для неизвестного email письмо не отправляется")
    void sendVerificationCode_unknownEmail_doesNothing() {
        when(userRepository.findByEmailForUpdate(EMAIL))
                .thenReturn(Optional.empty());

        service.sendVerificationCode(EMAIL);

        verifyNoInteractions(tokenRepository, mailService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("Подтверждённым и заблокированным аккаунтам код не отправляется")
    void sendVerificationCode_ineligibleUser_doesNothing(
            boolean verified
    ) {
        user.setEmailVerified(verified);
        user.setStatus(
                verified ? UserStatus.ACTIVE : UserStatus.BLOCKED
        );

        when(userRepository.findByEmailForUpdate(EMAIL))
                .thenReturn(Optional.of(user));

        service.sendVerificationCode(EMAIL);

        verifyNoInteractions(tokenRepository, mailService);
    }

    @Test
    @DisplayName("Правильный код и пароль подтверждают почту")
    void confirmEmail_success() {
        user.setRegistrationPending(true);

        mockExistingToken();

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(true);

        service.confirmEmail(
                new EmailVerificationConfirmRequest(
                        EMAIL, CODE, PASSWORD
                )
        );

        assertTrue(user.isEmailVerified());
        assertFalse(user.isRegistrationPending());
        assertNotNull(token.getUsedAt());

        assertEquals(
                token.getUsedAt(),
                user.getCredentialsChangedAt()
        );

        verify(userRepository).save(user);
        verify(tokenRepository).save(token);

        verify(passwordResetTokenRepository).invalidateUnusedTokens(
                1L,
                user.getCredentialsChangedAt()
        );
    }

    @Test
    @DisplayName("После пяти неверных кодов дальнейшее подтверждение запрещено")
    void confirmEmail_attemptLimit_rejectsCorrectCode() {
        mockExistingToken();

        for (int i = 0; i < 5; i++) {
            assertThrows(
                    InvalidOperationException.class,
                    () -> service.confirmEmail(
                            new EmailVerificationConfirmRequest(
                                    EMAIL, "999999", PASSWORD
                            )
                    )
            );
        }

        assertEquals(5, token.getFailedAttempts());

        assertThrows(
                InvalidOperationException.class,
                () -> service.confirmEmail(
                        new EmailVerificationConfirmRequest(
                                EMAIL, CODE, PASSWORD
                        )
                )
        );

        assertFalse(user.isEmailVerified());
        assertNull(token.getUsedAt());

        verify(tokenRepository, times(5)).save(token);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @DisplayName("Правильный код с неверным паролем отклоняется")
    void confirmEmail_wrongPassword_throwsException() {
        mockExistingToken();

        when(passwordEncoder.matches("wrongPassword", PASSWORD_HASH))
                .thenReturn(false);

        assertThrows(
                InvalidOperationException.class,
                () -> service.confirmEmail(
                        new EmailVerificationConfirmRequest(
                                EMAIL, CODE, "wrongPassword"
                        )
                )
        );

        assertFalse(user.isEmailVerified());
        assertEquals(1, token.getFailedAttempts());
        assertNull(token.getUsedAt());

        verify(tokenRepository).save(token);
        verify(userRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "expired",
            "used",
            "exhausted",
            "wrongEmail"
    })
    @DisplayName("Недействительные коды отклоняются")
    void confirmEmail_invalidToken_throwsException(String state) {
        switch (state) {
            case "expired" ->
                    token.setExpiresAt(LocalDateTime.now().minusMinutes(1));
            case "used" ->
                    token.setUsedAt(LocalDateTime.now());
            case "exhausted" ->
                    token.setFailedAttempts(5);
            case "wrongEmail" ->
                    token.setEmail(NEW_EMAIL);
            default ->
                    throw new IllegalArgumentException(state);
        }

        mockExistingToken();

        InvalidOperationException exception = assertThrows(
                InvalidOperationException.class,
                () -> service.confirmEmail(
                        new EmailVerificationConfirmRequest(
                                EMAIL, CODE, PASSWORD
                        )
                )
        );

        assertEquals(
                Messages.EMAIL_VERIFICATION_CODE_INVALID,
                exception.getMessage()
        );

        assertFalse(user.isEmailVerified());

        verify(userRepository, never()).save(any());
        verify(tokenRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @DisplayName("Запрос смены почты отправляет код на новый адрес")
    void requestEmailChange_success() {
        mockAuthenticatedUser();

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(true);

        when(tokenRepository.findByUserId(1L))
                .thenReturn(Optional.empty());

        when(tokenRepository.save(any(EmailVerificationToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.requestEmailChange(
                new EmailChangeRequest(NEW_EMAIL, PASSWORD)
        );

        ArgumentCaptor<EmailVerificationToken> captor =
                ArgumentCaptor.forClass(EmailVerificationToken.class);

        verify(tokenRepository).save(captor.capture());

        assertEquals(NEW_EMAIL, captor.getValue().getEmail());
        assertEquals(EMAIL, user.getEmail());
        assertTrue(user.isEmailVerified());

        verify(mailService).sendVerificationCode(
                eq(NEW_EMAIL),
                anyString(),
                any(LocalDateTime.class)
        );

        verifyNoInteractions(passwordResetTokenRepository);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Смена почты с неверным паролем запрещена")
    void requestEmailChange_wrongPassword_throwsException() {
        mockAuthenticatedUser();

        when(passwordEncoder.matches("wrongPassword", PASSWORD_HASH))
                .thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> service.requestEmailChange(
                        new EmailChangeRequest(NEW_EMAIL, "wrongPassword")
                )
        );

        assertEquals(EMAIL, user.getEmail());

        verifyNoInteractions(tokenRepository, mailService);
    }

    @Test
    @DisplayName("Смена почты на занятый адрес запрещена")
    void requestEmailChange_emailExists_throwsException() {
        mockAuthenticatedUser();

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(true);

        when(userRepository.existsByEmail(NEW_EMAIL))
                .thenReturn(true);

        assertThrows(
                UserAlreadyExistsException.class,
                () -> service.requestEmailChange(
                        new EmailChangeRequest(NEW_EMAIL, PASSWORD)
                )
        );

        assertEquals(EMAIL, user.getEmail());

        verifyNoInteractions(tokenRepository, mailService);
    }

    @Test
    @DisplayName("Подтверждение новой почты изменяет адрес и отзывает токены")
    void confirmEmailChange_success() {
        mockAuthenticatedUser();

        token.setEmail(NEW_EMAIL);
        token.setCodeHash(codeHasher.hash(1L, NEW_EMAIL, CODE));

        when(tokenRepository.findByUserId(1L))
                .thenReturn(Optional.of(token));

        service.confirmEmailChange(
                new EmailChangeConfirmRequest(NEW_EMAIL, CODE)
        );

        assertEquals(NEW_EMAIL, user.getEmail());
        assertTrue(user.isEmailVerified());
        assertNotNull(token.getUsedAt());

        assertEquals(
                token.getUsedAt(),
                user.getCredentialsChangedAt()
        );

        verify(userRepository).saveAndFlush(user);
        verify(tokenRepository).save(token);

        verify(passwordResetTokenRepository).invalidateUnusedTokens(
                1L,
                user.getCredentialsChangedAt()
        );
    }

    @Test
    @DisplayName("Код смены почты после изменения учётных данных отклоняется")
    void confirmEmailChange_staleToken_throwsException() {
        mockAuthenticatedUser();

        token.setEmail(NEW_EMAIL);
        token.setCodeHash(codeHasher.hash(1L, NEW_EMAIL, CODE));

        user.setCredentialsChangedAt(LocalDateTime.now());

        when(tokenRepository.findByUserId(1L))
                .thenReturn(Optional.of(token));

        assertThrows(
                InvalidOperationException.class,
                () -> service.confirmEmailChange(
                        new EmailChangeConfirmRequest(NEW_EMAIL, CODE)
                )
        );

        assertEquals(EMAIL, user.getEmail());
        assertNull(token.getUsedAt());

        verify(userRepository, never()).saveAndFlush(any());
        verify(tokenRepository, never()).save(any());
        verifyNoInteractions(passwordResetTokenRepository);
    }

    private void mockExistingToken() {
        when(userRepository.findByEmailForUpdate(EMAIL))
                .thenReturn(Optional.of(user));

        when(tokenRepository.findByUserId(1L))
                .thenReturn(Optional.of(token));
    }

    private void mockAuthenticatedUser() {
        user.setEmailVerified(true);

        when(currentUserService.getCurrentUserForUpdate())
                .thenReturn(user);
    }
}

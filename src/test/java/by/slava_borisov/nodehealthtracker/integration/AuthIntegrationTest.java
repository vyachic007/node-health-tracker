package by.slava_borisov.nodehealthtracker.integration;

import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.RoleName;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.service.PasswordResetMailService;
import by.slava_borisov.nodehealthtracker.util.Messages;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${nht.auth-test.url:jdbc:h2:mem:auth_integration;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${nht.auth-test.driver:org.h2.Driver}",
        "spring.datasource.username=${nht.auth-test.username:sa}",
        "spring.datasource.password=${nht.auth-test.password:}",
        "spring.jpa.hibernate.ddl-auto=${nht.auth-test.ddl-auto:create-drop}",
        "spring.liquibase.enabled=${nht.auth-test.liquibase:false}"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Интеграционные тесты авторизации")
class AuthIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final String NEW_PASSWORD = "newPassword123";

    private static final AtomicInteger CLIENT_SEQUENCE =
            new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EmailVerificationTokenRepository tokenRepository;

    @MockitoBean
    private EmailVerificationMailService verificationMailService;

    @MockitoBean
    private PasswordResetMailService passwordResetMailService;

    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    private String email;
    private String username;
    private String newEmail;
    private String clientAddress;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();

        username = "auth_" + suffix;
        email = username + "@example.com";
        newEmail = "new_" + email;

        clientAddress = "192.0.2." + CLIENT_SEQUENCE.incrementAndGet();
    }

    @Test
    @DisplayName("Защищённые endpoints доступны только с действительным JWT")
    void protectedEndpoints_requireJwt() throws Exception {
        assertTrue(
                applicationContext.getBeansOfType(UserDetailsService.class).isEmpty()
        );

        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message")
                        .value(Messages.JWT_TOKEN_REQUIRED));

        String credentials = Base64.getEncoder().encodeToString(
                (username + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Basic " + credentials))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message")
                        .value(Messages.JWT_TOKEN_REQUIRED));

        String jwt = loginAndGetToken(PASSWORD);

        profile(jwt)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Регистрация, подтверждение почты и вход")
    void registrationVerificationAndLogin_success() throws Exception {
        String code = register();

        User user = findUser();

        assertFalse(user.isEmailVerified());

        login(PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value(Messages.EMAIL_NOT_VERIFIED));

        confirm(code)
                .andExpect(status().isNoContent());

        assertTrue(findUser().isEmailVerified());
        assertNotNull(findToken().getUsedAt());

        String jwt = loginAndGetToken(PASSWORD);

        profile(jwt)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.emailVerified").value(true));

        confirm(code)
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Неудачные попытки сохраняются в базе данных")
    void wrongCode_attemptsPersistInDatabase() throws Exception {
        String code = register();
        String wrongCode = code.equals("000000") ? "111111" : "000000";

        for (int i = 1; i <= 5; i++) {
            confirm(wrongCode)
                    .andExpect(status().isBadRequest());

            assertEquals(i, findToken().getFailedAttempts());
        }

        confirm(code)
                .andExpect(status().isBadRequest());

        assertEquals(5, findToken().getFailedAttempts());
        assertFalse(findUser().isEmailVerified());
        assertNull(findToken().getUsedAt());
    }

    @Test
    @DisplayName("Ошибка SMTP откатывает регистрацию пользователя")
    void registration_mailFailure_rollsBack() throws Exception {
        doThrow(new MailSendException("Test SMTP failure"))
                .when(verificationMailService)
                .sendVerificationCode(
                        eq(email),
                        anyString(),
                        any(LocalDateTime.class)
                );

        postRequest("/register", Map.of(
                "email", email,
                "username", username,
                "password", PASSWORD
        ))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value(Messages.MAIL_DELIVERY_UNAVAILABLE));

        assertFalse(userRepository.existsByEmail(email));
        assertFalse(userRepository.existsByUsername(username));

        reset(verificationMailService);

        register();

        assertTrue(userRepository.existsByEmail(email));
    }

    @Test
    @DisplayName("Смена почты аннулирует JWT и токен восстановления")
    void changeEmail_revokesExistingTokens() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(PASSWORD);

        String resetToken = requestPasswordReset();

        EmailVerificationToken previousToken = findToken();

        previousToken.setCreatedAt(
                LocalDateTime.now().minusMinutes(2)
        );

        tokenRepository.saveAndFlush(previousToken);

        clearInvocations(verificationMailService);

        postRequest(
                "/me/email-change/request",
                Map.of(
                        "newEmail", newEmail,
                        "currentPassword", PASSWORD
                ),
                jwt
        )
                .andExpect(status().isNoContent());

        assertEquals(email, findUser().getEmail());

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService).sendVerificationCode(
                eq(newEmail),
                codeCaptor.capture(),
                any(LocalDateTime.class)
        );

        postRequest(
                "/me/email-change/confirm",
                Map.of(
                        "newEmail", newEmail,
                        "code", codeCaptor.getValue()
                ),
                jwt
        )
                .andExpect(status().isNoContent());

        assertFalse(userRepository.existsByEmail(email));
        assertTrue(userRepository.existsByEmail(newEmail));

        profile(jwt)
                .andExpect(status().isUnauthorized());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", NEW_PASSWORD
        ))
                .andExpect(status().isBadRequest());

        String newJwt = loginAndGetToken(PASSWORD);

        profile(newJwt)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    @DisplayName("Восстановление пароля аннулирует старый JWT и токен сброса")
    void passwordReset_revokesExistingTokens() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(PASSWORD);

        String resetToken = requestPasswordReset();

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", NEW_PASSWORD
        ))
                .andExpect(status().isNoContent());

        profile(jwt)
                .andExpect(status().isUnauthorized());

        login(PASSWORD)
                .andExpect(status().isUnauthorized());

        String newJwt = loginAndGetToken(NEW_PASSWORD);

        profile(newJwt)
                .andExpect(status().isOk());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", "anotherPassword123"
        ))
                .andExpect(status().isBadRequest());
    }


    @Test
    @DisplayName("Одновременное подтверждение почты одним кодом")
    void concurrentEmailConfirmation_onlyOneSucceeds() throws Exception {
        String code = register();

        List<Integer> statuses = runConcurrently(
                2,
                () -> confirm(code)
                        .andReturn()
                        .getResponse()
                        .getStatus()
        );

        assertEquals(List.of(204, 400), statuses);
        assertTrue(findUser().isEmailVerified());
        assertNotNull(findToken().getUsedAt());
    }

    @Test
    @DisplayName("Одновременные неправильные попытки не превышают установленный лимит")
    void concurrentWrongCodes_respectAttemptLimit() throws Exception {
        String code = register();
        String wrongCode = code.equals("000000") ? "111111" : "000000";

        List<Integer> statuses = runConcurrently(
                8,
                () -> confirm(wrongCode)
                        .andReturn()
                        .getResponse()
                        .getStatus()
        );

        assertEquals(8, statuses.size());
        assertTrue(statuses.stream().allMatch(status -> status == 400));

        assertEquals(5, findToken().getFailedAttempts());
        assertNull(findToken().getUsedAt());
        assertFalse(findUser().isEmailVerified());

        confirm(code)
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Одновременное восстановление пароля одним токеном")
    void concurrentPasswordReset_onlyOneSucceeds() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(PASSWORD);
        String resetToken = requestPasswordReset();

        List<Integer> statuses = runConcurrently(
                2,
                () -> postRequest("/password-reset/confirm", Map.of(
                        "token", resetToken,
                        "newPassword", NEW_PASSWORD
                ))
                        .andReturn()
                        .getResponse()
                        .getStatus()
        );

        assertEquals(List.of(204, 400), statuses);

        profile(jwt)
                .andExpect(status().isUnauthorized());

        login(PASSWORD)
                .andExpect(status().isUnauthorized());

        login(NEW_PASSWORD)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Одновременная повторная отправка создаёт только одно письмо")
    void concurrentResend_sendsOnlyOneEmail() throws Exception {
        register();

        EmailVerificationToken previousToken = findToken();

        previousToken.setCreatedAt(
                LocalDateTime.now().minusMinutes(2)
        );

        tokenRepository.saveAndFlush(previousToken);

        clearInvocations(verificationMailService);

        List<Integer> statuses = runConcurrently(
                2,
                () -> postRequest("/email-verification/resend", Map.of(
                        "email", email
                ))
                        .andReturn()
                        .getResponse()
                        .getStatus()
        );

        assertEquals(List.of(204, 204), statuses);

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService, times(1))
                .sendVerificationCode(
                        eq(email),
                        codeCaptor.capture(),
                        any(LocalDateTime.class)
                );

        assertEquals(previousToken.getId(), findToken().getId());
        assertEquals(0, findToken().getFailedAttempts());
        assertNull(findToken().getUsedAt());

        confirm(codeCaptor.getValue())
                .andExpect(status().isNoContent());

        assertTrue(findUser().isEmailVerified());
    }

    private List<Integer> runConcurrently(
            int count,
            Callable<Integer> request
    ) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<Integer>> futures = new ArrayList<>();

            for (int i = 0; i < count; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Не удалось синхронизировать запросы"
                        );
                    }

                    return request.call();
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));

            start.countDown();

            List<Integer> statuses = new ArrayList<>();

            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }

            statuses.sort(Integer::compareTo);

            return statuses;
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }


    @Test
    @DisplayName("Регистрация с недопустимым паролем отклоняется")
    void registrationWithInvalidPassword_isRejected() throws Exception {
        for (String password : List.of(
                "1234567",
                "a".repeat(73),
                "я".repeat(37)
        )) {
            postRequest("/register", Map.of(
                    "email", email,
                    "username", username,
                    "password", password
            ))
                    .andExpect(status().isBadRequest());
        }

        assertTrue(userRepository.findByEmail(email).isEmpty());

        verifyNoInteractions(verificationMailService);
    }

    @Test
    @DisplayName("Недопустимый новый пароль не изменяет текущий пароль")
    void passwordChangeWithInvalidPassword_isRejected() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(PASSWORD);
        String passwordHash = findUser().getPasswordHash();

        for (String password : List.of(
                "1234567",
                "a".repeat(73),
                "я".repeat(37)
        )) {
            mockMvc.perform(
                    patch("/api/auth/me/password")
                            .servletPath("/api/auth/me/password")
                            .header("Authorization", "Bearer " + jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "currentPassword", PASSWORD,
                                    "newPassword", password
                            )))
            )
                    .andExpect(status().isBadRequest());
        }

        assertEquals(passwordHash, findUser().getPasswordHash());

        profile(jwt)
                .andExpect(status().isOk());

        login(PASSWORD)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Недопустимый пароль не расходует токен восстановления")
    void passwordResetWithInvalidPassword_preservesToken() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String resetToken = requestPasswordReset();
        String passwordHash = findUser().getPasswordHash();

        for (String password : List.of(
                "1234567",
                "a".repeat(73),
                "я".repeat(37)
        )) {
            postRequest("/password-reset/confirm", Map.of(
                    "token", resetToken,
                    "newPassword", password
            ))
                    .andExpect(status().isBadRequest());
        }

        assertEquals(passwordHash, findUser().getPasswordHash());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", NEW_PASSWORD
        ))
                .andExpect(status().isNoContent());

        login(PASSWORD)
                .andExpect(status().isUnauthorized());

        login(NEW_PASSWORD)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Пароль размером 72 байта работает при регистрации и входе")
    void passwordAtBcryptLimit_isAccepted() throws Exception {
        String password = "я".repeat(36);

        postRequest("/register", Map.of(
                "email", email,
                "username", username,
                "password", password
        ))
                .andExpect(status().is2xxSuccessful());

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService)
                .sendVerificationCode(
                        eq(email),
                        codeCaptor.capture(),
                        any(LocalDateTime.class)
                );

        postRequest("/email-verification/confirm", Map.of(
                "email", email,
                "code", codeCaptor.getValue(),
                "password", password
        ))
                .andExpect(status().isNoContent());

        login(password)
                .andExpect(status().isOk());

        assertTrue(findUser().isEmailVerified());
    }


    @Test
    @DisplayName("Старый шестисимвольный пароль позволяет подтвердить почту и войти")
    void legacyPassword_remainsUsable() throws Exception {
        String code = register();
        String legacyPassword = "old123";

        User user = findUser();

        user.setPasswordHash(
                new BCryptPasswordEncoder().encode(legacyPassword)
        );

        userRepository.saveAndFlush(user);

        postRequest("/email-verification/confirm", Map.of(
                "email", email,
                "code", code,
                "password", legacyPassword
        ))
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(legacyPassword);

        mockMvc.perform(
                patch("/api/auth/me/password")
                        .servletPath("/api/auth/me/password")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", legacyPassword,
                                "newPassword", NEW_PASSWORD
                        )))
        )
                .andExpect(status().isOk());

        profile(jwt)
                .andExpect(status().isUnauthorized());

        login(legacyPassword)
                .andExpect(status().isUnauthorized());

        login(NEW_PASSWORD)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Слишком длинные текущие пароли отклоняются до проверки BCrypt")
    void oversizedCurrentPasswords_areRejected() throws Exception {
        String code = register();
        String oversizedPassword = "a".repeat(73);

        postRequest("/email-verification/confirm", Map.of(
                "email", email,
                "code", code,
                "password", oversizedPassword
        ))
                .andExpect(status().isBadRequest());

        assertEquals(0, findToken().getFailedAttempts());

        confirm(code)
                .andExpect(status().isNoContent());

        login(oversizedPassword)
                .andExpect(status().isBadRequest());

        String jwt = loginAndGetToken(PASSWORD);
        String passwordHash = findUser().getPasswordHash();

        postRequest("/me/email-change/request", Map.of(
                "newEmail", newEmail,
                "currentPassword", oversizedPassword
        ), jwt)
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                patch("/api/auth/me/password")
                        .servletPath("/api/auth/me/password")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", oversizedPassword,
                                "newPassword", NEW_PASSWORD
                        )))
        )
                .andExpect(status().isBadRequest());

        assertEquals(passwordHash, findUser().getPasswordHash());
        assertEquals(email, findUser().getEmail());

        profile(jwt)
                .andExpect(status().isOk());
    }


    @Test
    @DisplayName("Конкурентное изменение профиля с одним JWT выполняется только один раз")
    void concurrentProfileUpdates_onlyOneSucceeds() throws Exception {
        String code = register();

        confirm(code)
                .andExpect(status().isNoContent());

        String jwt = loginAndGetToken(PASSWORD);
        String updatedUsername = "updated_" + username;

        List<Integer> statuses = runConcurrently(2, () ->
                mockMvc.perform(
                        patch("/api/auth/me")
                                .servletPath("/api/auth/me")
                                .header("Authorization", "Bearer " + jwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "email", email,
                                        "username", updatedUsername
                                )))
                )
                        .andReturn()
                        .getResponse()
                        .getStatus()
        );

        assertEquals(List.of(200, 401), statuses);

        assertEquals(updatedUsername, findUser().getUsername());

        profile(jwt)
                .andExpect(status().isUnauthorized());

        postRequest("/login", Map.of(
                "username", updatedUsername,
                "password", PASSWORD
        ))
                .andExpect(status().isOk());
    }


    @Test
    @EnabledIfSystemProperty(
            named = "nht.auth-test.driver",
            matches = "org[.]postgresql[.]Driver"
    )
    @DisplayName("Конкурентная регистрация с одинаковым email возвращает HTTP 409")
    void concurrentRegistration_duplicateEmail_returnsConflict() throws Exception {
        synchronizePasswordEncoding();

        AtomicInteger sequence = new AtomicInteger();

        List<Integer> statuses = runConcurrently(2, () ->
                registrationStatus(
                        email,
                        username + "_" + sequence.incrementAndGet(),
                        Messages.USER_EMAIL_ALREADY_EXISTS
                )
        );

        assertEquals(List.of(200, 409), statuses);
        assertTrue(userRepository.findByEmail(email).isPresent());

        verify(verificationMailService, times(1))
                .sendVerificationCode(
                        eq(email),
                        anyString(),
                        any(LocalDateTime.class)
                );

        assertNotNull(findToken());
    }

    @Test
    @EnabledIfSystemProperty(
            named = "nht.auth-test.driver",
            matches = "org[.]postgresql[.]Driver"
    )
    @DisplayName("Конкурентная регистрация с одинаковым username возвращает HTTP 409")
    void concurrentRegistration_duplicateUsername_returnsConflict() throws Exception {
        synchronizePasswordEncoding();

        AtomicInteger sequence = new AtomicInteger();

        List<Integer> statuses = runConcurrently(2, () ->
                registrationStatus(
                        sequence.incrementAndGet() == 1 ? email : newEmail,
                        username,
                        Messages.USERNAME_ALREADY_EXISTS
                )
        );

        assertEquals(List.of(200, 409), statuses);

        assertTrue(userRepository.findByUsername(username).isPresent());

        assertNotEquals(
                userRepository.findByEmail(email).isPresent(),
                userRepository.findByEmail(newEmail).isPresent()
        );

        verify(verificationMailService, times(1))
                .sendVerificationCode(
                        anyString(),
                        anyString(),
                        any(LocalDateTime.class)
                );
    }

    private void synchronizePasswordEncoding() {
        CyclicBarrier barrier = new CyclicBarrier(2);

        doAnswer(invocation -> {
            barrier.await(10, TimeUnit.SECONDS);

            return invocation.callRealMethod();
        }).when(passwordEncoder).encode(PASSWORD);
    }

    private int registrationStatus(
            String registrationEmail,
            String registrationUsername,
            String expectedConflictMessage
    ) throws Exception {
        ResultActions result = postRequest("/register", Map.of(
                "email", registrationEmail,
                "username", registrationUsername,
                "password", PASSWORD
        ));

        int responseStatus = result.andReturn()
                .getResponse()
                .getStatus();

        if (responseStatus == 409) {
            result.andExpect(
                    jsonPath("$.message").value(expectedConflictMessage)
            );
        }

        return responseStatus;
    }


    @Test
    @EnabledIfSystemProperty(
            named = "nht.auth-test.driver",
            matches = "org[.]postgresql[.]Driver"
    )
    @DisplayName("Конкурентное изменение username возвращает HTTP 409")
    void concurrentUsernameChanges_returnsConflict() throws Exception {
        String secondUsername = "second_" + username;
        String secondEmail = secondUsername + "@example.com";
        String targetUsername = "shared_" + username;

        List<String> emails = List.of(email, secondEmail);

        List<String> tokens = List.of(
                registerVerifiedAccount(email, username),
                registerVerifiedAccount(secondEmail, secondUsername)
        );

        CyclicBarrier barrier = new CyclicBarrier(2);

        doAnswer(invocation -> {
            Boolean exists = jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM users WHERE username = ?)",
                    Boolean.class,
                    targetUsername
            );

            barrier.await(10, TimeUnit.SECONDS);

            return exists;
        }).when(userRepository).existsByUsername(targetUsername);

        AtomicInteger sequence = new AtomicInteger();

        List<Integer> statuses = runConcurrently(2, () -> {
            int index = sequence.getAndIncrement();

            ResultActions result = mockMvc.perform(
                    patch("/api/auth/me")
                            .servletPath("/api/auth/me")
                            .header(
                                    "Authorization",
                                    "Bearer " + tokens.get(index)
                            )
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", emails.get(index),
                                    "username", targetUsername
                            )))
            );

            return conflictStatus(
                    result,
                    Messages.USERNAME_ALREADY_EXISTS
            );
        });

        assertEquals(List.of(200, 409), statuses);

        User winner = userRepository.findByUsername(targetUsername)
                .orElseThrow();

        int winnerIndex = emails.indexOf(winner.getEmail());

        assertTrue(winnerIndex >= 0);

        int loserIndex = 1 - winnerIndex;

        User loser = userRepository.findByEmail(emails.get(loserIndex))
                .orElseThrow();

        assertEquals(
                loserIndex == 0 ? username : secondUsername,
                loser.getUsername()
        );

        profile(tokens.get(winnerIndex))
                .andExpect(status().isUnauthorized());

        profile(tokens.get(loserIndex))
                .andExpect(status().isOk());
    }

    @Test
    @EnabledIfSystemProperty(
            named = "nht.auth-test.driver",
            matches = "org[.]postgresql[.]Driver"
    )
    @DisplayName("Конкурентное изменение email возвращает HTTP 409")
    void concurrentEmailChanges_returnsConflict() throws Exception {
        String secondUsername = "second_" + username;
        String secondEmail = secondUsername + "@example.com";

        List<String> emails = List.of(email, secondEmail);

        List<String> tokens = List.of(
                registerVerifiedAccount(email, username),
                registerVerifiedAccount(secondEmail, secondUsername)
        );

        List<Long> userIds = List.of(
                userRepository.findByEmail(email).orElseThrow().getId(),
                userRepository.findByEmail(secondEmail).orElseThrow().getId()
        );

        for (Long userId : userIds) {
            EmailVerificationToken token =
                    tokenRepository.findByUserId(userId).orElseThrow();

            token.setCreatedAt(
                    LocalDateTime.now().minusMinutes(2)
            );

            tokenRepository.saveAndFlush(token);
        }

        for (String jwt : tokens) {
            postRequest("/me/email-change/request", Map.of(
                    "newEmail", newEmail,
                    "currentPassword", PASSWORD
            ), jwt)
                    .andExpect(status().isNoContent());
        }

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService, times(2))
                .sendVerificationCode(
                        eq(newEmail),
                        captor.capture(),
                        any(LocalDateTime.class)
                );

        List<String> codes = captor.getAllValues();

        CyclicBarrier barrier = new CyclicBarrier(2);

        doAnswer(invocation -> {
            Boolean exists = jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM users WHERE email = ?)",
                    Boolean.class,
                    newEmail
            );

            barrier.await(10, TimeUnit.SECONDS);

            return exists;
        }).when(userRepository).existsByEmail(newEmail);

        AtomicInteger sequence = new AtomicInteger();

        List<Integer> statuses = runConcurrently(2, () -> {
            int index = sequence.getAndIncrement();

            ResultActions result = postRequest(
                    "/me/email-change/confirm",
                    Map.of(
                            "newEmail", newEmail,
                            "code", codes.get(index)
                    ),
                    tokens.get(index)
            );

            return conflictStatus(
                    result,
                    Messages.USER_EMAIL_ALREADY_EXISTS
            );
        });

        assertEquals(List.of(204, 409), statuses);

        User winner = userRepository.findByEmail(newEmail)
                .orElseThrow();

        int winnerIndex = userIds.indexOf(winner.getId());

        assertTrue(winnerIndex >= 0);

        int loserIndex = 1 - winnerIndex;

        User loser = userRepository.findById(userIds.get(loserIndex))
                .orElseThrow();

        assertEquals(emails.get(loserIndex), loser.getEmail());
        assertTrue(loser.isEmailVerified());

        assertNotNull(
                tokenRepository.findByUserId(winner.getId())
                        .orElseThrow()
                        .getUsedAt()
        );

        assertNull(
                tokenRepository.findByUserId(loser.getId())
                        .orElseThrow()
                        .getUsedAt()
        );

        profile(tokens.get(winnerIndex))
                .andExpect(status().isUnauthorized());

        profile(tokens.get(loserIndex))
                .andExpect(status().isOk());
    }

    private String registerVerifiedAccount(
            String accountEmail,
            String accountUsername
    ) throws Exception {
        postRequest("/register", Map.of(
                "email", accountEmail,
                "username", accountUsername,
                "password", PASSWORD
        ))
                .andExpect(status().isOk());

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService)
                .sendVerificationCode(
                        eq(accountEmail),
                        captor.capture(),
                        any(LocalDateTime.class)
                );

        postRequest("/email-verification/confirm", Map.of(
                "email", accountEmail,
                "code", captor.getValue(),
                "password", PASSWORD
        ))
                .andExpect(status().isNoContent());

        String response = postRequest("/login", Map.of(
                "username", accountUsername,
                "password", PASSWORD
        ))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readTree(response)
                .get("token")
                .asText();
    }

    private int conflictStatus(
            ResultActions result,
            String expectedMessage
    ) throws Exception {
        int responseStatus = result.andReturn()
                .getResponse()
                .getStatus();

        if (responseStatus == 409) {
            result.andExpect(
                    jsonPath("$.message").value(expectedMessage)
            );
        }

        return responseStatus;
    }


    @Test
    @DisplayName("Восстановление пароля завершает регистрацию нового пользователя")
    void pendingRegistration_passwordReset_verifiesEmail() throws Exception {
        String verificationCode = register();

        assertTrue(findUser().isRegistrationPending());
        assertFalse(findUser().isEmailVerified());

        String resetToken = requestPasswordReset();

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", PASSWORD
        ))
                .andExpect(status().isBadRequest());

        assertTrue(findUser().isRegistrationPending());
        assertFalse(findUser().isEmailVerified());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", NEW_PASSWORD
        ))
                .andExpect(status().isNoContent());

        assertTrue(findUser().isEmailVerified());
        assertFalse(findUser().isRegistrationPending());
        assertNotNull(findToken().getUsedAt());

        confirm(verificationCode)
                .andExpect(status().isBadRequest());

        login(PASSWORD)
                .andExpect(status().isUnauthorized());

        login(NEW_PASSWORD)
                .andExpect(status().isOk());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", "anotherPassword123"
        ))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Старый неподтверждённый аккаунт нельзя восстановить через email")
    void legacyUnverifiedAccount_passwordReset_isUnavailable() throws Exception {
        register();

        User user = findUser();
        user.setRegistrationPending(false);

        userRepository.saveAndFlush(user);

        String originalHash = user.getPasswordHash();

        postRequest("/password-reset/request", Map.of(
                "email", email
        ))
                .andExpect(status().isNoContent());

        verifyNoInteractions(passwordResetMailService);

        assertFalse(findUser().isEmailVerified());
        assertFalse(findUser().isRegistrationPending());
        assertEquals(originalHash, findUser().getPasswordHash());
    }

    @Test
    @DisplayName("Неподтверждённый административный аккаунт нельзя восстановить")
    void unverifiedAdmin_passwordReset_isUnavailable() throws Exception {
        register();

        User user = findUser();
        user.setRole(RoleName.ROLE_ADMIN);
        user.setRegistrationPending(false);

        userRepository.saveAndFlush(user);

        String originalHash = user.getPasswordHash();

        postRequest("/password-reset/request", Map.of(
                "email", email
        ))
                .andExpect(status().isNoContent());

        verifyNoInteractions(passwordResetMailService);

        assertFalse(findUser().isEmailVerified());
        assertEquals(originalHash, findUser().getPasswordHash());
    }

    @Test
    @DisplayName("Обычное подтверждение почты аннулирует токен восстановления")
    void normalVerification_invalidatesPendingResetToken() throws Exception {
        String code = register();
        String resetToken = requestPasswordReset();

        confirm(code)
                .andExpect(status().isNoContent());

        assertTrue(findUser().isEmailVerified());
        assertFalse(findUser().isRegistrationPending());

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", NEW_PASSWORD
        ))
                .andExpect(status().isBadRequest());

        login(PASSWORD)
                .andExpect(status().isOk());

        login(NEW_PASSWORD)
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Конкурентное подтверждение почты и восстановление выполняются только один раз")
    void concurrentVerificationAndReset_onlyOneSucceeds() throws Exception {
        String code = register();
        String resetToken = requestPasswordReset();

        AtomicInteger sequence = new AtomicInteger();

        List<Integer> statuses = runConcurrently(2, () -> {
            ResultActions result;

            if (sequence.getAndIncrement() == 0) {
                result = confirm(code);
            } else {
                result = postRequest("/password-reset/confirm", Map.of(
                        "token", resetToken,
                        "newPassword", NEW_PASSWORD
                ));
            }

            return result.andReturn()
                    .getResponse()
                    .getStatus();
        });

        assertEquals(List.of(204, 400), statuses);

        assertTrue(findUser().isEmailVerified());
        assertFalse(findUser().isRegistrationPending());
        assertNotNull(findToken().getUsedAt());

        int originalPasswordStatus = login(PASSWORD)
                .andReturn()
                .getResponse()
                .getStatus();

        int newPasswordStatus = login(NEW_PASSWORD)
                .andReturn()
                .getResponse()
                .getStatus();

        assertTrue(
                (originalPasswordStatus == 200 && newPasswordStatus == 401)
                || (originalPasswordStatus == 401 && newPasswordStatus == 200)
        );

        postRequest("/password-reset/confirm", Map.of(
                "token", resetToken,
                "newPassword", "anotherPassword123"
        ))
                .andExpect(status().isBadRequest());
    }

    private String register() throws Exception {
        postRequest("/register", Map.of(
                "email", email,
                "username", username,
                "password", PASSWORD
        ))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.emailVerified").value(false));

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(verificationMailService).sendVerificationCode(
                eq(email),
                codeCaptor.capture(),
                any(LocalDateTime.class)
        );

        return codeCaptor.getValue();
    }

    private ResultActions confirm(String code) throws Exception {
        return postRequest("/email-verification/confirm", Map.of(
                "email", email,
                "code", code,
                "password", PASSWORD
        ));
    }

    private ResultActions login(String password) throws Exception {
        return postRequest("/login", Map.of(
                "username", username,
                "password", password
        ));
    }

    private String loginAndGetToken(String password) throws Exception {
        String response = login(password)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readTree(response)
                .get("token")
                .asText();
    }

    private String requestPasswordReset() throws Exception {
        postRequest("/password-reset/request", Map.of(
                "email", email
        ))
                .andExpect(status().isNoContent());

        ArgumentCaptor<String> tokenCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(passwordResetMailService).sendPasswordResetToken(
                any(User.class),
                tokenCaptor.capture(),
                any(LocalDateTime.class)
        );

        return tokenCaptor.getValue();
    }

    private ResultActions profile(String jwt) throws Exception {
        return mockMvc.perform(
                get("/api/auth/me")
                        .servletPath("/api/auth/me")
                        .header("Authorization", "Bearer " + jwt)
        );
    }

    private ResultActions postRequest(
            String path,
            Map<String, String> body
    ) throws Exception {
        return postRequest(path, body, null);
    }

    private ResultActions postRequest(
            String path,
            Map<String, String> body,
            String jwt
    ) throws Exception {
        String endpoint = "/api/auth" + path;

        MockHttpServletRequestBuilder request = post(endpoint)
                .servletPath(endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
                .with(httpRequest -> {
                    httpRequest.setRemoteAddr(clientAddress);
                    return httpRequest;
                });

        if (jwt != null) {
            request.header("Authorization", "Bearer " + jwt);
        }

        return mockMvc.perform(request);
    }

    private User findUser() {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private EmailVerificationToken findToken() {
        return tokenRepository.findByUserId(findUser().getId())
                .orElseThrow();
    }
}

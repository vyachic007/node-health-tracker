package by.slava_borisov.nodehealthtracker.integration;

import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.service.PasswordResetMailService;
import by.slava_borisov.nodehealthtracker.util.Messages;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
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
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationTokenRepository tokenRepository;

    @MockitoBean
    private EmailVerificationMailService verificationMailService;

    @MockitoBean
    private PasswordResetMailService passwordResetMailService;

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

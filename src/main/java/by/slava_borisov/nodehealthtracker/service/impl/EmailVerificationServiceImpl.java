package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.config.EmailVerificationProperties;
import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;
import by.slava_borisov.nodehealthtracker.exception.InvalidOperationException;
import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationService;
import by.slava_borisov.nodehealthtracker.util.Messages;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationServiceImpl implements EmailVerificationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int CODE_BOUND = 1_000_000;
    private static final String CODE_FORMAT = "%06d";

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final EmailVerificationMailService emailVerificationMailService;
    private final EmailVerificationProperties emailVerificationProperties;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void sendVerificationCode(String email) {
        String normalizedEmail = normalizeEmail(email);

        userRepository.findByEmailForUpdate(normalizedEmail)
                .ifPresent(this::issueVerificationCode);
    }

    @Override
    @Transactional(noRollbackFor = InvalidOperationException.class)
    public void confirmEmail(EmailVerificationConfirmRequest request) {
        String normalizedEmail = normalizeEmail(request.email());

        User user = userRepository.findByEmailForUpdate(normalizedEmail)
                .orElseThrow(this::invalidCodeException);

        if (user.getStatus() == UserStatus.BLOCKED || user.isEmailVerified()) {
            throw invalidCodeException();
        }

        EmailVerificationToken token = emailVerificationTokenRepository
                .findByUserId(user.getId())
                .orElseThrow(this::invalidCodeException);

        LocalDateTime now = LocalDateTime.now();

        validateToken(token, user, now);

        if (!passwordEncoder.matches(request.code(), token.getCodeHash())) {
            token.setFailedAttempts(token.getFailedAttempts() + 1);

            emailVerificationTokenRepository.save(token);

            log.warn(
                    "Неверный код подтверждения электронной почты: userId={}, failedAttempts={}",
                    user.getId(),
                    token.getFailedAttempts()
            );

            throw invalidCodeException();
        }

        user.setEmailVerified(true);
        user.setUpdatedAt(now);
        user.setCredentialsChangedAt(now);

        token.setUsedAt(now);

        userRepository.save(user);
        emailVerificationTokenRepository.save(token);

        log.info(
                "Электронная почта успешно подтверждена: userId={}, username={}",
                user.getId(),
                user.getUsername()
        );
    }

    private void issueVerificationCode(User user) {
        if (user.getStatus() == UserStatus.BLOCKED || user.isEmailVerified()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();

        EmailVerificationToken token = emailVerificationTokenRepository
                .findByUserId(user.getId())
                .orElseGet(EmailVerificationToken::new);

        if (token.getCreatedAt() != null
                && token.getCreatedAt()
                .plusSeconds(emailVerificationProperties.getResendIntervalSeconds())
                .isAfter(now)) {

            log.info(
                    "Повторная отправка кода ограничена: userId={}",
                    user.getId()
            );

            return;
        }

        String code = generateCode();

        token.setUser(user);
        token.setEmail(user.getEmail());
        token.setCodeHash(passwordEncoder.encode(code));
        token.setFailedAttempts(0);
        token.setCreatedAt(now);
        token.setExpiresAt(
                now.plusMinutes(emailVerificationProperties.getExpirationMinutes())
        );
        token.setUsedAt(null);

        EmailVerificationToken savedToken =
                emailVerificationTokenRepository.save(token);

        emailVerificationMailService.sendVerificationCode(
                user.getEmail(),
                code,
                savedToken.getExpiresAt()
        );

        log.info(
                "Создан код подтверждения электронной почты: userId={}, expiresAt={}",
                user.getId(),
                savedToken.getExpiresAt()
        );
    }

    private void validateToken(
            EmailVerificationToken token,
            User user,
            LocalDateTime now
    ) {
        if (token.getUsedAt() != null
                || !token.getExpiresAt().isAfter(now)
                || token.getFailedAttempts() >= emailVerificationProperties.getMaxAttempts()
                || !token.getEmail().equals(user.getEmail())) {

            throw invalidCodeException();
        }
    }

    private String generateCode() {
        return String.format(
                Locale.ROOT,
                CODE_FORMAT,
                SECURE_RANDOM.nextInt(CODE_BOUND)
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private InvalidOperationException invalidCodeException() {
        return new InvalidOperationException(
                Messages.EMAIL_VERIFICATION_CODE_INVALID
        );
    }
}

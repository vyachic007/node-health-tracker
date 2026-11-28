package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.config.EmailVerificationProperties;
import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;
import by.slava_borisov.nodehealthtracker.exception.AccessDeniedException;
import by.slava_borisov.nodehealthtracker.exception.InvalidCredentialsException;
import by.slava_borisov.nodehealthtracker.exception.InvalidOperationException;
import by.slava_borisov.nodehealthtracker.exception.UserAlreadyExistsException;
import by.slava_borisov.nodehealthtracker.model.entity.EmailVerificationToken;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.EmailVerificationTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.PasswordResetTokenRepository;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.CurrentUserService;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationService;
import by.slava_borisov.nodehealthtracker.util.EmailVerificationCodeHasher;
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
    private final EmailVerificationCodeHasher emailVerificationCodeHasher;
    private final CurrentUserService currentUserService;
    private final PasswordResetTokenRepository passwordResetTokenRepository;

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

        verifyCode(token, user, normalizedEmail, request.code(), now);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw recordFailedAttempt(token, user);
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

    @Override
    @Transactional
    public void requestEmailChange(EmailChangeRequest request) {
        User user = getCurrentUserForUpdate();

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException(Messages.CURRENT_PASSWORD_INVALID);
        }

        String newEmail = normalizeEmail(request.newEmail());

        validateNewEmail(user, newEmail);

        if (!issueVerificationCode(user, newEmail)) {
            throw new InvalidOperationException(Messages.EMAIL_VERIFICATION_RESEND_TOO_SOON);
        }

        log.info(
                "Запрошено изменение электронной почты: userId={}, newEmail={}",
                user.getId(),
                newEmail
        );
    }

    @Override
    @Transactional(noRollbackFor = InvalidOperationException.class)
    public void confirmEmailChange(EmailChangeConfirmRequest request) {
        User user = getCurrentUserForUpdate();

        String newEmail = normalizeEmail(request.newEmail());

        validateNewEmail(user, newEmail);

        EmailVerificationToken token = emailVerificationTokenRepository
                .findByUserId(user.getId())
                .orElseThrow(this::invalidCodeException);

        LocalDateTime now = LocalDateTime.now();

        if (token.getCreatedAt().isBefore(user.getCredentialsChangedAt())) {
            throw invalidCodeException();
        }

        verifyCode(token, user, newEmail, request.code(), now);

        user.setEmail(newEmail);
        user.setEmailVerified(true);
        user.setUpdatedAt(now);
        user.setCredentialsChangedAt(now);

        token.setUsedAt(now);

        userRepository.saveAndFlush(user);
        emailVerificationTokenRepository.save(token);
        passwordResetTokenRepository.invalidateUnusedTokens(user.getId(), now);

        log.info(
                "Электронная почта успешно изменена: userId={}, email={}",
                user.getId(),
                newEmail
        );
    }

    private User getCurrentUserForUpdate() {
        User principal = currentUserService.getCurrentUser();

        User user = userRepository.findByIdForUpdate(principal.getId())
                .orElseThrow(() -> new AccessDeniedException(Messages.ACCESS_DENIED));

        if (user.getStatus() == UserStatus.BLOCKED) {
            throw new AccessDeniedException(Messages.USER_BLOCKED);
        }

        if (!user.isEmailVerified()) {
            throw new AccessDeniedException(Messages.EMAIL_NOT_VERIFIED);
        }

        if (!user.getCredentialsChangedAt().equals(principal.getCredentialsChangedAt())) {
            throw new AccessDeniedException(Messages.JWT_TOKEN_REVOKED);
        }

        return user;
    }

    private void validateNewEmail(User user, String newEmail) {
        if (normalizeEmail(user.getEmail()).equals(newEmail)) {
            throw new InvalidOperationException(Messages.EMAIL_CHANGE_SAME_ADDRESS);
        }

        if (userRepository.existsByEmail(newEmail)) {
            throw new UserAlreadyExistsException(Messages.USER_EMAIL_ALREADY_EXISTS);
        }
    }

    private void verifyCode(
            EmailVerificationToken token,
            User user,
            String email,
            String code,
            LocalDateTime now
    ) {
        validateToken(token, email, now);

        if (!emailVerificationCodeHasher.matches(
                user.getId(),
                email,
                code,
                token.getCodeHash()
        )) {
            throw recordFailedAttempt(token, user);
        }
    }

    private InvalidOperationException recordFailedAttempt(
            EmailVerificationToken token,
            User user
    ) {
        token.setFailedAttempts(token.getFailedAttempts() + 1);

        emailVerificationTokenRepository.save(token);

        log.warn(
                "Неудачная попытка подтверждения почты: userId={}, failedAttempts={}",
                user.getId(),
                token.getFailedAttempts()
        );

        return invalidCodeException();
    }

    private void issueVerificationCode(User user) {
        if (user.getStatus() == UserStatus.BLOCKED || user.isEmailVerified()) {
            return;
        }

        issueVerificationCode(user, user.getEmail());
    }

    private boolean issueVerificationCode(User user, String email) {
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

            return false;
        }

        String code = generateCode();

        token.setUser(user);
        token.setEmail(email);
        token.setCodeHash(
                emailVerificationCodeHasher.hash(user.getId(), email, code)
        );
        token.setFailedAttempts(0);
        token.setCreatedAt(now);
        token.setExpiresAt(
                now.plusMinutes(emailVerificationProperties.getExpirationMinutes())
        );
        token.setUsedAt(null);

        EmailVerificationToken savedToken =
                emailVerificationTokenRepository.save(token);

        emailVerificationMailService.sendVerificationCode(
                email,
                code,
                savedToken.getExpiresAt()
        );

        log.info(
                "Создан код подтверждения электронной почты: userId={}, expiresAt={}",
                user.getId(),
                savedToken.getExpiresAt()
        );

        return true;
    }

    private void validateToken(
            EmailVerificationToken token,
            String email,
            LocalDateTime now
    ) {
        if (token.getUsedAt() != null
                || !token.getExpiresAt().isAfter(now)
                || token.getFailedAttempts() >= emailVerificationProperties.getMaxAttempts()
                || !token.getEmail().equals(email)) {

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

package by.slava_borisov.nodehealthtracker.validation;

import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.PasswordChangeRequest;
import by.slava_borisov.nodehealthtracker.dto.user.UserLoginRequest;
import by.slava_borisov.nodehealthtracker.dto.user.PasswordResetConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.UserRegistrationRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты валидации паролей")
class PasswordValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        validatorFactory.close();
    }

    @ParameterizedTest
    @MethodSource("validPasswords")
    @DisplayName("Допустимые пароли принимаются всеми DTO")
    void validPassword_isAccepted(String password) {
        assertTrue(validator.validate(
                new UserRegistrationRequest(
                        "user@example.com", "username", password
                )
        ).isEmpty());

        assertTrue(validator.validate(
                new PasswordChangeRequest("old123", password)
        ).isEmpty());

        assertTrue(validator.validate(
                new PasswordResetConfirmRequest("reset-token", password)
        ).isEmpty());
    }

    @ParameterizedTest
    @MethodSource("invalidPasswords")
    @DisplayName("Недопустимые пароли отклоняются всеми DTO")
    void invalidPassword_isRejected(String password) {
        assertFalse(validator.validate(
                new UserRegistrationRequest(
                        "user@example.com", "username", password
                )
        ).isEmpty());

        assertFalse(validator.validate(
                new PasswordChangeRequest("old123", password)
        ).isEmpty());

        assertFalse(validator.validate(
                new PasswordResetConfirmRequest("reset-token", password)
        ).isEmpty());
    }


    @ParameterizedTest
    @MethodSource("validExistingPasswords")
    @DisplayName("Существующие пароли не ограничиваются новым минимумом")
    void existingPassword_isAccepted(String password) {
        assertTrue(validator.validate(
                new UserLoginRequest("username", password)
        ).isEmpty());

        assertTrue(validator.validate(
                new EmailVerificationConfirmRequest(
                        "user@example.com", "123456", password
                )
        ).isEmpty());

        assertTrue(validator.validate(
                new EmailChangeRequest("new@example.com", password)
        ).isEmpty());

        assertTrue(validator.validate(
                new PasswordChangeRequest(password, "newPassword123")
        ).isEmpty());
    }

    @ParameterizedTest
    @MethodSource("oversizedPasswords")
    @DisplayName("Слишком длинные текущие пароли отклоняются")
    void oversizedExistingPassword_isRejected(String password) {
        assertFalse(validator.validate(
                new UserLoginRequest("username", password)
        ).isEmpty());

        assertFalse(validator.validate(
                new EmailVerificationConfirmRequest(
                        "user@example.com", "123456", password
                )
        ).isEmpty());

        assertFalse(validator.validate(
                new EmailChangeRequest("new@example.com", password)
        ).isEmpty());

        assertFalse(validator.validate(
                new PasswordChangeRequest(password, "newPassword123")
        ).isEmpty());
    }

    static Stream<String> validExistingPasswords() {
        return Stream.of(
                "old123",
                "a".repeat(72),
                "я".repeat(36)
        );
    }

    static Stream<String> oversizedPasswords() {
        return Stream.of(
                "a".repeat(73),
                "я".repeat(37),
                "🔐".repeat(19)
        );
    }

    static Stream<String> validPasswords() {
        return Stream.of(
                "12345678",
                "a".repeat(72),
                "я".repeat(36),
                "я".repeat(35) + "ab",
                "🔐".repeat(8),
                "🔐".repeat(18),
                "Password!123"
        );
    }

    static Stream<String> invalidPasswords() {
        return Stream.of(
                null,
                "",
                "        ",
                "1234567",
                "🔐".repeat(4),
                "🔐".repeat(7),
                "a".repeat(73),
                "я".repeat(37),
                "я".repeat(36) + "a",
                "🔐".repeat(19)
        );
    }
}

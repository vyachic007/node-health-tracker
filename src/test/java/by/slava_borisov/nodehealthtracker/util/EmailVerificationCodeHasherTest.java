package by.slava_borisov.nodehealthtracker.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты EmailVerificationCodeHasher")
class EmailVerificationCodeHasherTest {

    private final EmailVerificationCodeHasher hasher =
            new EmailVerificationCodeHasher(
                    "email-verification-test-secret-key-1234567890"
            );

    @Test
    @DisplayName("Правильный код успешно проходит проверку")
    void matches_correctCode_returnsTrue() {
        String hash = hasher.hash(1L, "user@example.com", "042815");

        assertEquals(64, hash.length());
        assertTrue(hasher.matches(1L, "user@example.com", "042815", hash));
    }

    @Test
    @DisplayName("Неправильный код отклоняется")
    void matches_wrongCode_returnsFalse() {
        String hash = hasher.hash(1L, "user@example.com", "042815");

        assertFalse(hasher.matches(1L, "user@example.com", "123456", hash));
    }

    @Test
    @DisplayName("Код другого пользователя отклоняется")
    void matches_wrongUser_returnsFalse() {
        String hash = hasher.hash(1L, "user@example.com", "042815");

        assertFalse(hasher.matches(2L, "user@example.com", "042815", hash));
    }

    @Test
    @DisplayName("Код для другого адреса электронной почты отклоняется")
    void matches_wrongEmail_returnsFalse() {
        String hash = hasher.hash(1L, "user@example.com", "042815");

        assertFalse(hasher.matches(1L, "other@example.com", "042815", hash));
    }

    @Test
    @DisplayName("Изменение секретного ключа делает старый код недействительным")
    void matches_differentSecret_returnsFalse() {
        String hash = hasher.hash(1L, "user@example.com", "042815");

        EmailVerificationCodeHasher anotherHasher =
                new EmailVerificationCodeHasher(
                        "another-email-verification-secret-key-1234567890"
                );

        assertFalse(
                anotherHasher.matches(1L, "user@example.com", "042815", hash)
        );
    }
}

package by.slava_borisov.nodehealthtracker.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты MailExpirationFormatter")
class MailExpirationFormatterTest {

    @Test
    @DisplayName("Форматирование даты без наносекунд")
    void formatWithoutNanoseconds() {
        LocalDateTime expiresAt = LocalDateTime.of(
                2026, 11, 29, 17, 47, 15, 987825260
        );

        String result = MailExpirationFormatter.format(expiresAt);

        assertTrue(result.startsWith("29.11.2026 17:47:15 "));
    }

    @Test
    @DisplayName("Отображение смещения часового пояса")
    void formatWithTimezoneOffset() {
        LocalDateTime expiresAt = LocalDateTime.of(
                2026, 11, 29, 17, 47, 15
        );

        String offset = expiresAt.atZone(ZoneId.systemDefault())
                .getOffset()
                .getId();

        if ("Z".equals(offset)) {
            offset = "+00:00";
        }

        assertEquals(
                "29.11.2026 17:47:15 (UTC" + offset + ")",
                MailExpirationFormatter.format(expiresAt)
        );
    }

    @Test
    @DisplayName("Добавление ведущих нулей к дате и времени")
    void formatWithLeadingZeros() {
        LocalDateTime expiresAt = LocalDateTime.of(
                2026, 1, 5, 9, 3, 7
        );

        assertTrue(
                MailExpirationFormatter.format(expiresAt)
                        .startsWith("05.01.2026 09:03:07 ")
        );
    }
}

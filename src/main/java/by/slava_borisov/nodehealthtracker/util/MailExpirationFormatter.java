package by.slava_borisov.nodehealthtracker.util;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class MailExpirationFormatter {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm:ss '(UTC'xxx')'");

    private MailExpirationFormatter() {
    }

    public static String format(LocalDateTime expiresAt) {
        return expiresAt.atZone(ZoneId.systemDefault()).format(FORMATTER);
    }
}

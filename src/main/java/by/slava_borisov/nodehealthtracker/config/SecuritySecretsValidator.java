package by.slava_borisov.nodehealthtracker.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class SecuritySecretsValidator {

    private static final int MIN_SECRET_BYTES = 32;

    private static final String INSECURE_DEFAULT_SECRET =
            "node-health-tracker-development-secret-key-must-be-long-enough";

    public SecuritySecretsValidator(
            @Value("${app.security.jwt.secret}") String jwtSecret,
            @Value("${app.email-verification.code-secret}") String emailSecret
    ) {
        validateSecret(jwtSecret, "JWT_SECRET");
        validateSecret(emailSecret, "EMAIL_VERIFICATION_CODE_SECRET");

        if (jwtSecret.equals(emailSecret)) {
            throw new IllegalStateException(
                    "JWT_SECRET и EMAIL_VERIFICATION_CODE_SECRET должны различаться"
            );
        }
    }

    private void validateSecret(String secret, String variableName) {
        if (secret.isBlank()
                || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    variableName + " должен содержать не менее 32 байт"
            );
        }

        if (INSECURE_DEFAULT_SECRET.equals(secret)) {
            throw new IllegalStateException(
                    variableName + " содержит небезопасный ключ по умолчанию"
            );
        }
    }
}

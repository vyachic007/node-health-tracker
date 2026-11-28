package by.slava_borisov.nodehealthtracker.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

@Component
public class EmailVerificationCodeHasher {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String DOMAIN = "node-health-tracker/email-verification/v1";

    private final SecretKeySpec secretKey;

    public EmailVerificationCodeHasher(
            @Value("${app.email-verification.code-secret}") String secret
    ) {
        this.secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8),
                ALGORITHM
        );
    }

    public String hash(Long userId, String email, String code) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(secretKey);

            String payload = String.join(
                    "\\n",
                    DOMAIN,
                    userId.toString(),
                    email,
                    code
            );

            byte[] result = mac.doFinal(
                    payload.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(result);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Не удалось вычислить хеш кода подтверждения",
                    exception
            );
        }
    }

    public boolean matches(
            Long userId,
            String email,
            String code,
            String expectedHash
    ) {
        String actualHash = hash(userId, email, code);

        return MessageDigest.isEqual(
                actualHash.getBytes(StandardCharsets.US_ASCII),
                expectedHash.getBytes(StandardCharsets.US_ASCII)
        );
    }
}

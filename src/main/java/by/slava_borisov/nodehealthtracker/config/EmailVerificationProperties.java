package by.slava_borisov.nodehealthtracker.config;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@Component
@ConfigurationProperties(prefix = "app.email-verification")
public class EmailVerificationProperties {

    @Min(1)
    private long expirationMinutes = 10;

    @Min(1)
    private long resendIntervalSeconds = 60;

    @Min(1)
    private int maxAttempts = 5;
}

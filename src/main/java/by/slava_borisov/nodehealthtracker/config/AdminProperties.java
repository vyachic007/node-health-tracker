package by.slava_borisov.nodehealthtracker.config;

import by.slava_borisov.nodehealthtracker.validation.BcryptByteLength;
import org.hibernate.validator.constraints.CodePointLength;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.admin")
public record AdminProperties(
        String username,
        String email,
        @CodePointLength(min = 8)
        @BcryptByteLength
        String password
) {
}

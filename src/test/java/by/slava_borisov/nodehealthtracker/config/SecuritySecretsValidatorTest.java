package by.slava_borisov.nodehealthtracker.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Тесты конфигурации секретных ключей")
class SecuritySecretsValidatorTest {

    private static final String JWT_SECRET = "a".repeat(64);
    private static final String EMAIL_SECRET = "b".repeat(64);

    private static final String OLD_SECRET =
            "node-health-tracker-development-secret-key-must-be-long-enough";

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(SecuritySecretsValidator.class);

    @Test
    @DisplayName("Различные ключи достаточной длины разрешены")
    void validSecrets_contextStarts() {
        contextRunner
                .withPropertyValues(
                        "app.security.jwt.secret=" + JWT_SECRET,
                        "app.email-verification.code-secret=" + EMAIL_SECRET
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context)
                            .hasSingleBean(SecuritySecretsValidator.class);
                });
    }

    static Stream<Arguments> invalidSecrets() {
        return Stream.of(
                Arguments.of(
                        "",
                        EMAIL_SECRET,
                        "JWT_SECRET должен содержать не менее 32 байт"
                ),
                Arguments.of(
                        "short",
                        EMAIL_SECRET,
                        "JWT_SECRET должен содержать не менее 32 байт"
                ),
                Arguments.of(
                        JWT_SECRET,
                        "",
                        "EMAIL_VERIFICATION_CODE_SECRET должен содержать не менее 32 байт"
                ),
                Arguments.of(
                        JWT_SECRET,
                        "short",
                        "EMAIL_VERIFICATION_CODE_SECRET должен содержать не менее 32 байт"
                ),
                Arguments.of(
                        JWT_SECRET,
                        JWT_SECRET,
                        "JWT_SECRET и EMAIL_VERIFICATION_CODE_SECRET должны различаться"
                ),
                Arguments.of(
                        OLD_SECRET,
                        EMAIL_SECRET,
                        "JWT_SECRET содержит небезопасный ключ по умолчанию"
                ),
                Arguments.of(
                        JWT_SECRET,
                        OLD_SECRET,
                        "EMAIL_VERIFICATION_CODE_SECRET содержит небезопасный ключ по умолчанию"
                )
        );
    }

    @ParameterizedTest
    @MethodSource("invalidSecrets")
    @DisplayName("Небезопасные ключи запрещают запуск приложения")
    void invalidSecrets_contextFails(
            String jwtSecret,
            String emailSecret,
            String expectedMessage
    ) {
        contextRunner
                .withPropertyValues(
                        "app.security.jwt.secret=" + jwtSecret,
                        "app.email-verification.code-secret=" + emailSecret
                )
                .run(context -> {
                    assertThat(context).hasFailed();

                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage(expectedMessage);
                });
    }
}

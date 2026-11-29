package by.slava_borisov.nodehealthtracker.bootstrap;

import by.slava_borisov.nodehealthtracker.config.AdminProperties;
import by.slava_borisov.nodehealthtracker.model.enums.RoleName;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Тесты первоначального создания администратора")
class AdminInitializerTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;

    @BeforeAll
    static void initializeValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
    }

    @ParameterizedTest
    @MethodSource("invalidPasswords")
    @DisplayName("Администратор с недопустимым паролем не создаётся")
    void invalidPassword_preventsAdminCreation(String password) {
        AdminInitializer initializer = createInitializer(password);

        assertThrows(IllegalStateException.class, initializer::run);

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @DisplayName("Администратор с допустимым паролем создаётся")
    void validPassword_createsAdmin() {
        String password = "я".repeat(36);

        when(passwordEncoder.encode(password))
                .thenReturn("encodedPassword");

        createInitializer(password).run();

        verify(userRepository).save(argThat(user ->
                user.getRole() == RoleName.ROLE_ADMIN
                        && user.getStatus() == UserStatus.ACTIVE
                        && !user.isEmailVerified()
                        && user.getUsername().equals("admin")
                        && user.getEmail().equals("admin@example.com")
                        && user.getPasswordHash().equals("encodedPassword")
        ));
    }

    @Test
    @DisplayName("Пароль существующего администратора не изменяется")
    void existingAdmin_isNotAffected() {
        when(userRepository.countByRole(RoleName.ROLE_ADMIN))
                .thenReturn(1L);

        createInitializer("123456").run();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    private AdminInitializer createInitializer(String password) {
        return new AdminInitializer(
                new AdminProperties(
                        "admin",
                        "admin@example.com",
                        password
                ),
                userRepository,
                passwordEncoder,
                validator
        );
    }

    static Stream<String> invalidPasswords() {
        return Stream.of(
                "1234567",
                "a".repeat(73),
                "я".repeat(37),
                "🔐".repeat(7)
        );
    }
}

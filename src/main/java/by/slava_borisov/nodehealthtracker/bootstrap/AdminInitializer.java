package by.slava_borisov.nodehealthtracker.bootstrap;

import by.slava_borisov.nodehealthtracker.config.AdminProperties;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.RoleName;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Locale;

@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class AdminInitializer implements CommandLineRunner {

    private final AdminProperties adminProperties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.countByRole(RoleName.ROLE_ADMIN) > 0) {
            log.info("Администратор уже существует. Автоматическое создание администратора пропущено.");
            return;
        }

        if (!hasAdminCredentials()) {
            log.warn("ADMIN_USERNAME, ADMIN_EMAIL или ADMIN_PASSWORD не заданы. Первый администратор не создан.");
            return;
        }

        if (!validator.validateValue(
                AdminProperties.class,
                "password",
                adminProperties.password()
        ).isEmpty()) {
            throw new IllegalStateException(
                    "ADMIN_PASSWORD должен содержать не менее 8 символов и не более 72 байт UTF-8"
            );
        }

        String username = adminProperties.username().trim();
        String email = adminProperties.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUsername(username)) {
            log.warn("Пользователь с username={} уже существует. Первый администратор не создан.", username);
            return;
        }

        if (userRepository.existsByEmail(email)) {
            log.warn("Пользователь с email={} уже существует. Первый администратор не создан.", email);
            return;
        }

        LocalDateTime now = LocalDateTime.now();

        User admin = new User();
        admin.setUsername(username);
        admin.setEmail(email);
        admin.setEmailVerified(false);
        admin.setPasswordHash(passwordEncoder.encode(adminProperties.password()));
        admin.setStatus(UserStatus.ACTIVE);
        admin.setRole(RoleName.ROLE_ADMIN);
        admin.setCreatedAt(now);
        admin.setUpdatedAt(now);
        admin.setPasswordChangedAt(now);
        admin.setCredentialsChangedAt(now);

        userRepository.save(admin);

        log.info("Первый администратор создан: username={}, email={}", username, email);
    }

    private boolean hasAdminCredentials() {
        return StringUtils.hasText(adminProperties.username())
                && StringUtils.hasText(adminProperties.email())
                && StringUtils.hasText(adminProperties.password());
    }
}

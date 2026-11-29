package by.slava_borisov.nodehealthtracker.service;

import java.time.LocalDateTime;

public interface EmailVerificationMailService {

    void sendVerificationCode(
            String email,
            String code,
            LocalDateTime expiresAt
    );
}

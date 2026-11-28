package by.slava_borisov.nodehealthtracker.service;

import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;

public interface EmailVerificationService {

    void sendVerificationCode(String email);

    void confirmEmail(EmailVerificationConfirmRequest request);
}

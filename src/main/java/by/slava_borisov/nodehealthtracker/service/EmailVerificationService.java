package by.slava_borisov.nodehealthtracker.service;

import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeConfirmRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailChangeRequest;
import by.slava_borisov.nodehealthtracker.dto.user.EmailVerificationConfirmRequest;

public interface EmailVerificationService {

    void sendVerificationCode(String email);

    void confirmEmail(EmailVerificationConfirmRequest request);

    void requestEmailChange(EmailChangeRequest request);

    void confirmEmailChange(EmailChangeConfirmRequest request);
}

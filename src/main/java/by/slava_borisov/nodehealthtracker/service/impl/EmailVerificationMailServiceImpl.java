package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.config.MailProperties;
import by.slava_borisov.nodehealthtracker.service.EmailVerificationMailService;
import by.slava_borisov.nodehealthtracker.util.MailExpirationFormatter;
import by.slava_borisov.nodehealthtracker.util.Messages;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationMailServiceImpl implements EmailVerificationMailService {

    private final JavaMailSender javaMailSender;
    private final MailProperties mailProperties;

    @Override
    public void sendVerificationCode(
            String email,
            String code,
            LocalDateTime expiresAt
    ) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailProperties.getFrom());
        message.setTo(email);
        message.setSubject(Messages.EMAIL_VERIFICATION_SUBJECT);
        message.setText(
                Messages.EMAIL_VERIFICATION_BODY.formatted(
                        code,
                        MailExpirationFormatter.format(expiresAt)
                )
        );

        log.info("Отправка кода подтверждения электронной почты: email={}", email);

        javaMailSender.send(message);

        log.info("Код подтверждения электронной почты отправлен: email={}", email);
    }
}

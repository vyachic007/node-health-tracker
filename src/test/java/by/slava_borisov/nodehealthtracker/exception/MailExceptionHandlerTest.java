package by.slava_borisov.nodehealthtracker.exception;

import by.slava_borisov.nodehealthtracker.dto.error.ApiErrorResponse;
import by.slava_borisov.nodehealthtracker.util.Messages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailSendException;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты обработки ошибок отправки электронной почты")
class MailExceptionHandlerTest {

    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler();

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/auth/register",
            "/api/auth/me/email-change/request"
    })
    @DisplayName("Ошибка SMTP возвращает безопасный ответ HTTP 503")
    void handleMailException_returns503(String path) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", path);

        ResponseEntity<?> response = handler.handleMailException(
                new MailSendException("Internal SMTP error"),
                request
        );

        assertEquals(503, response.getStatusCode().value());

        ApiErrorResponse body = assertInstanceOf(
                ApiErrorResponse.class,
                response.getBody()
        );

        assertEquals(Messages.MAIL_DELIVERY_UNAVAILABLE, body.message());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/auth/password-reset/request",
            "/api/auth/email-verification/resend"
    })
    @DisplayName("Публичный запрос не раскрывает ошибку SMTP")
    void handleMailException_publicEndpoint_returns204(String path) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", path);

        ResponseEntity<?> response = handler.handleMailException(
                new MailSendException("Internal SMTP error"),
                request
        );

        assertEquals(204, response.getStatusCode().value());
        assertNull(response.getBody());
    }
}

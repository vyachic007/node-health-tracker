package by.slava_borisov.nodehealthtracker.exception;

import by.slava_borisov.nodehealthtracker.dto.error.ApiErrorResponse;
import by.slava_borisov.nodehealthtracker.util.Messages;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты обработки нарушений уникальности")
class DataIntegrityExceptionHandlerTest {

    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler();

    @Test
    @DisplayName("Конфликт уникальности email возвращает HTTP 409")
    void duplicateEmail_returnsConflict() {
        ResponseEntity<ApiErrorResponse> response =
                handleViolation("23505", "users_email_key");

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(
                Messages.USER_EMAIL_ALREADY_EXISTS,
                response.getBody().message()
        );
    }

    @Test
    @DisplayName("Конфликт уникальности username возвращает HTTP 409")
    void duplicateUsername_returnsConflict() {
        ResponseEntity<ApiErrorResponse> response =
                handleViolation("23505", "users_username_key");

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(
                Messages.USERNAME_ALREADY_EXISTS,
                response.getBody().message()
        );
    }

    @Test
    @DisplayName("Нарушение другого ограничения не считается конфликтом пользователя")
    void unrelatedConstraint_returnsInternalServerError() {
        ResponseEntity<ApiErrorResponse> response =
                handleViolation(
                        "23505",
                        "email_verification_tokens_user_id_key"
                );

        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                response.getStatusCode()
        );

        assertNotNull(response.getBody());
        assertEquals(
                Messages.INTERNAL_SERVER_ERROR,
                response.getBody().message()
        );
    }

    @Test
    @DisplayName("Нарушение внешнего ключа не считается конфликтом уникальности")
    void foreignKeyViolation_returnsInternalServerError() {
        ResponseEntity<ApiErrorResponse> response =
                handleViolation("23503", "users_email_key");

        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                response.getStatusCode()
        );

        assertNotNull(response.getBody());
        assertEquals(
                Messages.INTERNAL_SERVER_ERROR,
                response.getBody().message()
        );
    }

    private ResponseEntity<ApiErrorResponse> handleViolation(
            String sqlState,
            String constraintName
    ) {
        SQLException sqlException =
                new SQLException("Database error", sqlState);

        ConstraintViolationException violation =
                new ConstraintViolationException(
                        "Constraint violation",
                        sqlException,
                        constraintName
                );

        DataIntegrityViolationException exception =
                new DataIntegrityViolationException(
                        "Data integrity violation",
                        violation
                );

        MockHttpServletRequest request =
                new MockHttpServletRequest(
                        "POST",
                        "/api/auth/register"
                );

        return handler.handleDataIntegrityViolationException(
                exception,
                request
        );
    }
}

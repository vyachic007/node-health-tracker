package by.slava_borisov.nodehealthtracker.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты AuthRateLimitInterceptor")
class AuthRateLimitInterceptorTest {

    private static final String REGISTER = "/api/auth/register";
    private static final String LOGIN = "/api/auth/login";
    private static final String ADDRESS = "192.168.1.10";

    private final AtomicLong clock = new AtomicLong();

    private final AuthRateLimitInterceptor interceptor =
            new AuthRateLimitInterceptor(
                    new ObjectMapper(),
                    clock::get
            );

    @Test
    @DisplayName("Запросы в пределах лимита разрешены")
    void preHandle_withinLimit_returnsTrue() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertTrue(execute(REGISTER, ADDRESS));
        }
    }

    @Test
    @DisplayName("Превышение лимита возвращает HTTP 429")
    void preHandle_limitExceeded_returns429() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertTrue(execute(REGISTER, ADDRESS));
        }

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(
                interceptor.preHandle(
                        createRequest(REGISTER, ADDRESS),
                        response,
                        new Object()
                )
        );

        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
    }

    @Test
    @DisplayName("После завершения интервала запросы снова разрешены")
    void preHandle_windowExpired_returnsTrue() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertTrue(execute(REGISTER, ADDRESS));
        }

        assertFalse(execute(REGISTER, ADDRESS));

        clock.addAndGet(TimeUnit.MINUTES.toNanos(1));

        assertTrue(execute(REGISTER, ADDRESS));
    }

    @Test
    @DisplayName("Для разных IP используются независимые счётчики")
    void preHandle_differentAddresses_returnsTrue() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertTrue(execute(REGISTER, ADDRESS));
        }

        assertFalse(execute(REGISTER, ADDRESS));
        assertTrue(execute(REGISTER, "192.168.1.11"));
    }

    @Test
    @DisplayName("Для разных endpoints используются независимые лимиты")
    void preHandle_differentEndpoints_returnsTrue() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertTrue(execute(REGISTER, ADDRESS));
        }

        assertFalse(execute(REGISTER, ADDRESS));
        assertTrue(execute(LOGIN, ADDRESS));
    }

    @Test
    @DisplayName("Общий лимит действует при запросах с разных IP")
    void preHandle_globalLimitExceeded_returnsFalse() throws Exception {
        for (int i = 1; i <= 120; i++) {
            assertTrue(execute(REGISTER, "10.0.0." + i));
        }

        assertFalse(execute(REGISTER, "10.0.0.121"));
    }

    @Test
    @DisplayName("Обычные endpoints не ограничиваются")
    void preHandle_unrestrictedEndpoint_returnsTrue() throws Exception {
        for (int i = 0; i < 100; i++) {
            assertTrue(execute("/api/auth/me", ADDRESS));
        }
    }

    private boolean execute(String path, String address) throws Exception {
        return interceptor.preHandle(
                createRequest(path, address),
                new MockHttpServletResponse(),
                new Object()
        );
    }

    private MockHttpServletRequest createRequest(
            String path,
            String address
    ) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", path);

        request.setRemoteAddr(address);
        request.setAttribute(
                HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                path
        );

        return request;
    }
}

package by.slava_borisov.nodehealthtracker.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public class AuthRateLimitInterceptor implements HandlerInterceptor {

    private static final long WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1);

    private static final Map<String, Limits> LIMITS = Map.of(
            "/api/auth/register", new Limits(5, 120),
            "/api/auth/login", new Limits(30, 600),
            "/api/auth/email-verification/confirm", new Limits(20, 300),
            "/api/auth/email-verification/resend", new Limits(5, 120),
            "/api/auth/password-reset/request", new Limits(5, 120),
            "/api/auth/password-reset/confirm", new Limits(20, 300),
            "/api/auth/me/email-change/request", new Limits(5, 120),
            "/api/auth/me/email-change/confirm", new Limits(20, 300)
    );

    private final ObjectMapper objectMapper;
    private final LongSupplier clock;
    private final Map<String, Window> globalWindows = new HashMap<>();
    private final Map<ClientKey, Window> clientWindows = new HashMap<>();

    private long lastCleanup;

    public AuthRateLimitInterceptor(ObjectMapper objectMapper) {
        this(objectMapper, System::nanoTime);
    }

    AuthRateLimitInterceptor(
            ObjectMapper objectMapper,
            LongSupplier clock
    ) {
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.lastCleanup = clock.getAsLong();
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) throws Exception {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }

        Object pattern = request.getAttribute(
                HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE
        );

        if (!(pattern instanceof String path) || !LIMITS.containsKey(path)) {
            return true;
        }

        long retryAfter = acquire(path, request.getRemoteAddr());

        if (retryAfter == 0) {
            return true;
        }

        response.setStatus(429);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Retry-After", Long.toString(retryAfter));

        objectMapper.writeValue(
                response.getOutputStream(),
                Map.of(
                        "timestamp", LocalDateTime.now().toString(),
                        "status", 429,
                        "error", "Too Many Requests",
                        "message", "Слишком много запросов. Повторите попытку позже",
                        "path", request.getRequestURI()
                )
        );

        return false;
    }

    private synchronized long acquire(String path, String address) {
        long now = clock.getAsLong();

        cleanupExpiredWindows(now);

        Limits limits = LIMITS.get(path);
        ClientKey key = new ClientKey(path, address);

        Window global = activeWindow(globalWindows.get(path), now);
        Window client = activeWindow(clientWindows.get(key), now);

        long retryAfter = 0;

        if (global.requests() >= limits.global()) {
            retryAfter = secondsRemaining(global, now);
        }

        if (client.requests() >= limits.perClient()) {
            retryAfter = Math.max(
                    retryAfter,
                    secondsRemaining(client, now)
            );
        }

        if (retryAfter > 0) {
            return retryAfter;
        }

        globalWindows.put(
                path,
                new Window(global.startedAt(), global.requests() + 1)
        );

        clientWindows.put(
                key,
                new Window(client.startedAt(), client.requests() + 1)
        );

        return 0;
    }

    private Window activeWindow(Window window, long now) {
        if (window == null || isExpired(window, now)) {
            return new Window(now, 0);
        }

        return window;
    }

    private boolean isExpired(Window window, long now) {
        return now - window.startedAt() >= WINDOW_NANOS;
    }

    private long secondsRemaining(Window window, long now) {
        long remaining = WINDOW_NANOS - (now - window.startedAt());
        long second = TimeUnit.SECONDS.toNanos(1);

        return Math.max(1, (remaining + second - 1) / second);
    }

    private void cleanupExpiredWindows(long now) {
        if (now - lastCleanup < WINDOW_NANOS) {
            return;
        }

        clientWindows.values().removeIf(window -> isExpired(window, now));
        globalWindows.values().removeIf(window -> isExpired(window, now));

        lastCleanup = now;
    }

    private record Limits(int perClient, int global) {
    }

    private record ClientKey(String path, String address) {
    }

    private record Window(long startedAt, int requests) {
    }
}

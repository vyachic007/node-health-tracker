package by.slava_borisov.nodehealthtracker.security;

import java.util.Set;

public final class SecurityEndpoints {

    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
            "/api/auth/register",
            "/api/auth/login",
            "/api/auth/password-reset/request",
            "/api/auth/password-reset/confirm",
            "/api/auth/email-verification/confirm",
            "/api/auth/email-verification/resend",
            "/api/telegram/webhook",
            "/api/vk/webhook"
    );

    private SecurityEndpoints() {
    }

    public static String[] publicPaths() {
        return PUBLIC_ENDPOINTS.toArray(String[]::new);
    }

    public static boolean isPublic(String path) {
        return PUBLIC_ENDPOINTS.contains(path);
    }
}

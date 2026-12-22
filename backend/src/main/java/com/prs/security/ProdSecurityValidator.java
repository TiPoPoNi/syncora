package com.prs.security;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

/**
 * Fails fast on startup in production if insecure development secrets,
 * hardcoded placeholders, or debug bypasses are left enabled.
 */
@Slf4j
@Component
@Profile("prod")
public class ProdSecurityValidator {

    private static final Set<String> KNOWN_WEAK_SECRETS = Set.of(
            "secret",
            "changeme",
            "dev-secret",
            "9a4f2c8d3b7a1e6f45c8a0b3f267d8b1d4e6f3c8a9d2b5f8e3a9c8b5f6v8a3d9",
            "9a4f2c8d3b7a1e6f45c8a0b3f267d8b1d4e6f3c8a9d2b5f8e3a9c8b5f6a8d3e9",
            "c3luY29yYS1kZXYtanctdG9rZW4tc2VjcmV0LWtleS0yNTYtYml0LWVudHJvcHktZGV2LW9ubHk=",
            "c3luY29yYS10ZXN0LWp3dC1zZWNyZXQta2V5LTI1Ni1iaXQtZW50cm9weS10ZXN0aW5n"
    );

    @Value("${app.jwt.secret:}")
    private String jwtSecret;

    @Value("${app.auth.dev-mode:false}")
    private boolean devMode;

    @Value("${spring.h2.console.enabled:false}")
    private boolean h2ConsoleEnabled;

    @PostConstruct
    public void validateProductionConfiguration() {
        if (devMode) {
            throw new IllegalStateException("Security violation: app.auth.dev-mode must be disabled in prod profile.");
        }
        if (h2ConsoleEnabled) {
            throw new IllegalStateException("Security violation: spring.h2.console.enabled must be false in prod profile.");
        }
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalStateException("Security violation: APP_JWT_SECRET / JWT_SECRET environment variable must be configured in prod profile.");
        }
        String trimmed = jwtSecret.trim();
        if (KNOWN_WEAK_SECRETS.contains(trimmed) || trimmed.toLowerCase().contains("replace-with")) {
            throw new IllegalStateException("Security violation: Default or placeholder JWT secret detected in prod profile.");
        }
        int keyByteLength = resolveKeyByteLength(trimmed);
        if (keyByteLength < 32) {
            throw new IllegalStateException("Security violation: Production JWT secret must provide at least 256 bits (32 bytes) of entropy.");
        }
        log.info("Production security baseline validated successfully (JWT entropy >= 256 bits, dev-mode=false, h2-console=false).");
    }

    private int resolveKeyByteLength(String secret) {
        try {
            byte[] decoded = Base64.getDecoder().decode(secret);
            return Math.max(decoded.length, secret.getBytes(StandardCharsets.UTF_8).length);
        } catch (IllegalArgumentException ex) {
            return secret.getBytes(StandardCharsets.UTF_8).length;
        }
    }
}

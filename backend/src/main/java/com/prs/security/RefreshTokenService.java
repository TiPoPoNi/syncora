package com.prs.security;

import com.prs.entity.RefreshToken;
import com.prs.entity.User;
import com.prs.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Issues, validates, rotates, and revokes cryptographic refresh tokens.
 * Raw tokens are returned once to the caller and stored solely as SHA-256 hashes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${app.jwt.refreshExpirationMs:604800000}")
    private long refreshExpirationMs;

    public record IssuedRefreshToken(String rawToken, RefreshToken entity) {}

    public long getRefreshExpirationSeconds() {
        return Math.max(1L, refreshExpirationMs / 1000L);
    }

    @Transactional
    public String issueRefreshToken(User user, Long organizationId, String clientIp) {
        byte[] randomBytes = new byte[48];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);

        RefreshToken entity = RefreshToken.builder()
                .tokenHash(tokenHash)
                .user(user)
                .organizationId(organizationId)
                .expiresAt(LocalDateTime.now().plus(Duration.ofMillis(refreshExpirationMs)))
                .revoked(false)
                .createdByIp(clientIp)
                .build();
        refreshTokenRepository.save(entity);
        return rawToken;
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public IssuedRefreshToken rotateRefreshToken(String rawRefreshToken, String clientIp) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Refresh token is missing.");
        }
        String hash = sha256Hex(rawRefreshToken.trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHashWithUserForUpdate(hash)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token."));

        User user = existing.getUser();
        if (existing.isRevoked()) {
            // Replay/reuse detection: revoke all active sessions for the compromised user
            log.warn("Detected reuse of revoked refresh token for user '{}'; revoking active sessions.", user.getUsername());
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), LocalDateTime.now());
            throw new BadCredentialsException("Refresh token has already been revoked.");
        }
        if (existing.isExpired()) {
            existing.setRevoked(true);
            existing.setRevokedAt(LocalDateTime.now());
            refreshTokenRepository.save(existing);
            throw new BadCredentialsException("Refresh token has expired. Please log in again.");
        }
        if ("SUSPENDED".equalsIgnoreCase(user.getAccountStatus())
                || (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now()))) {
            existing.setRevoked(true);
            existing.setRevokedAt(LocalDateTime.now());
            refreshTokenRepository.save(existing);
            throw new BadCredentialsException("Account is currently suspended or locked.");
        }

        // Revoke current token and issue a freshly rotated replacement
        existing.setRevoked(true);
        existing.setRevokedAt(LocalDateTime.now());
        refreshTokenRepository.save(existing);

        byte[] randomBytes = new byte[48];
        SECURE_RANDOM.nextBytes(randomBytes);
        String nextRaw = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        RefreshToken nextEntity = RefreshToken.builder()
                .tokenHash(sha256Hex(nextRaw))
                .user(user)
                .organizationId(existing.getOrganizationId())
                .expiresAt(LocalDateTime.now().plus(Duration.ofMillis(refreshExpirationMs)))
                .revoked(false)
                .createdByIp(clientIp)
                .build();
        RefreshToken savedNext = refreshTokenRepository.save(nextEntity);
        return new IssuedRefreshToken(nextRaw, savedNext);
    }

    @Transactional
    public void revokeToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashWithUser(sha256Hex(rawRefreshToken.trim())).ifPresent(token -> {
            if (!token.isRevoked()) {
                token.setRevoked(true);
                token.setRevokedAt(LocalDateTime.now());
                refreshTokenRepository.save(token);
            }
        });
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        if (userId != null) {
            refreshTokenRepository.revokeAllActiveByUserId(userId, LocalDateTime.now());
        }
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}

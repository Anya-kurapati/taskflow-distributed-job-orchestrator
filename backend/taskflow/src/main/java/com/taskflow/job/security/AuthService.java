package com.taskflow.job.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.taskflow.job.common.ApiException;
import com.taskflow.job.user.UserEntity;
import com.taskflow.job.user.UserRepository;
import com.taskflow.job.user.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtEncoder jwtEncoder;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager, JwtEncoder jwtEncoder,
            @Value("${taskflow.jwt.access-token-ttl:10m}") Duration accessTokenTtl,
            @Value("${taskflow.jwt.refresh-token-ttl:30d}") Duration refreshTokenTtl) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtEncoder = jwtEncoder;
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    @Transactional
    public IssuedSession register(RegisterRequest request) {
        var email = normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "Password must be at most 72 UTF-8 bytes");
        }
        var user = new UserEntity(UUID.randomUUID(), request.name().trim(), email,
                passwordEncoder.encode(request.password()), UserRole.OPERATOR);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }
        return issueSession(user, UUID.randomUUID());
    }

    @Transactional
    public IssuedSession login(LoginRequest request) {
        var email = normalizeEmail(request.email());
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (AuthenticationException exception) {
            throw invalidCredentials();
        }
        var user = users.findByEmail(email).orElseThrow(AuthService::invalidCredentials);
        return issueSession(user, UUID.randomUUID());
    }

    @Transactional(noRollbackFor = ApiException.class)
    public IssuedSession refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefreshToken();
        }
        var stored = refreshTokens.findForUpdateByTokenHash(hashToken(rawRefreshToken))
                .orElseThrow(AuthService::invalidRefreshToken);
        if (stored.getRevokedAt() != null) {
            revokeFamily(stored.getTokenFamilyId());
            throw invalidRefreshToken();
        }
        if (!stored.getExpiresAt().isAfter(Instant.now()) || !stored.getUser().isEnabled()) {
            revokeFamily(stored.getTokenFamilyId());
            throw invalidRefreshToken();
        }

        var replacement = createRefreshToken(stored.getUser(), stored.getTokenFamilyId());
        refreshTokens.saveAndFlush(replacement.entity());
        stored.revoke(Instant.now());
        stored.replaceWith(replacement.entity());
        refreshTokens.save(stored);
        return issueAccessToken(stored.getUser(), replacement.rawToken());
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) return;
        refreshTokens.findForUpdateByTokenHash(hashToken(rawRefreshToken))
                .ifPresent(token -> revokeFamily(token.getTokenFamilyId()));
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(UUID userId) {
        return users.findById(userId).map(UserResponse::from).orElseThrow(AuthService::invalidCredentials);
    }

    private IssuedSession issueSession(UserEntity user, UUID familyId) {
        var refresh = createRefreshToken(user, familyId);
        refreshTokens.save(refresh.entity());
        return issueAccessToken(user, refresh.rawToken());
    }

    private RefreshTokenValue createRefreshToken(UserEntity user, UUID familyId) {
        var bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var entity = new RefreshTokenEntity(UUID.randomUUID(), user, familyId, hashToken(raw),
                Instant.now().plus(refreshTokenTtl));
        return new RefreshTokenValue(raw, entity);
    }

    private IssuedSession issueAccessToken(UserEntity user, String refreshToken) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer("taskflow")
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(accessTokenTtl))
                .claim("email", user.getEmail())
                .claim("name", user.getDisplayName())
                .claim("roles", List.of(user.getRole().name()))
                .build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        var accessToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedSession(accessToken, refreshToken, accessTokenTtl, UserResponse.from(user));
    }

    private void revokeFamily(UUID familyId) {
        var now = Instant.now();
        refreshTokens.findByTokenFamilyId(familyId).stream()
                .filter(token -> token.getRevokedAt() == null)
                .forEach(token -> token.revoke(now));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String hashToken(String token) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email or password is incorrect");
    }

    private static ApiException invalidRefreshToken() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "The refresh token is invalid or expired");
    }

    public record IssuedSession(String accessToken, String refreshToken, Duration accessTokenTtl, UserResponse user) {
    }

    private record RefreshTokenValue(String rawToken, RefreshTokenEntity entity) {
    }
}

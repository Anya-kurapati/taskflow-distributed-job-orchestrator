package com.taskflow.job.security;

import java.time.Duration;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final String REFRESH_COOKIE = "TASKFLOW_REFRESH";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";
    private static final String ACCESS_COOKIE = "TASKFLOW_ACCESS";
    private static final String ACCESS_COOKIE_PATH = "/api/v1";

    private final AuthService authService;
    private final boolean secureCookie;
    private final Duration refreshTokenTtl;

    public AuthController(AuthService authService,
            @Value("${taskflow.jwt.cookie-secure:false}") boolean secureCookie,
            @Value("${taskflow.jwt.refresh-token-ttl:30d}") Duration refreshTokenTtl) {
        this.authService = authService;
        this.secureCookie = secureCookie;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken token) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new CsrfResponse(token.getToken()));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
            HttpServletResponse response) {
        return authenticatedResponse(authService.register(request), response, 201);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletResponse response) {
        return authenticatedResponse(authService.login(request), response, 200);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        return authenticatedResponse(authService.refresh(refreshToken), response, 200);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        authService.logout(refreshToken);
        clearRefreshCookie(response);
        clearAccessCookie(response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authService.currentUser(UUID.fromString(jwt.getSubject())));
    }

    private ResponseEntity<AuthResponse> authenticatedResponse(AuthService.IssuedSession session,
            HttpServletResponse response, int status) {
        setRefreshCookie(response, session.refreshToken(), refreshTokenTtl);
        setAccessCookie(response, session.accessToken(), session.accessTokenTtl());
        var body = new AuthResponse(session.accessToken(), "Bearer", session.accessTokenTtl().toSeconds(), session.user());
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }

    private void setAccessCookie(HttpServletResponse response, String token, Duration maxAge) {
        var cookie = ResponseCookie.from(ACCESS_COOKIE, token).httpOnly(true).secure(secureCookie)
                .sameSite("Strict").path(ACCESS_COOKIE_PATH).maxAge(maxAge).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void setRefreshCookie(HttpServletResponse response, String token, Duration maxAge) {
        var cookie = ResponseCookie.from(REFRESH_COOKIE, token)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        var cookie = ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearAccessCookie(HttpServletResponse response) {
        var cookie = ResponseCookie.from(ACCESS_COOKIE, "").httpOnly(true).secure(secureCookie)
                .sameSite("Strict").path(ACCESS_COOKIE_PATH).maxAge(Duration.ZERO).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}

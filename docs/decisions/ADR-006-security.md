# ADR-006: JWT access and rotating refresh sessions

**Status:** Accepted for the initial modular monolith.

## Context

The frontend sends bearer access tokens and needs browser sessions that can be renewed without persisting a long-lived credential in JavaScript storage. Public self-registration must not let a caller choose an administrative role.

## Decision

- Authenticate email/password with Spring Security and BCrypt (strength 12).
- Issue issuer-checked RS256 JWT access tokens with a 10-minute default lifetime and role/email/name claims.
- Keep the access token in frontend memory and also set an HttpOnly, SameSite=Strict access cookie for native EventSource; set the rotating refresh credential as an HttpOnly cookie scoped to `/api/v1/auth`.
- Generate 256-bit opaque refresh tokens, persist only SHA-256 hashes, rotate each successful refresh, and link tokens in a family. Reuse of a revoked token revokes the whole family.
- Protect cookie-authenticated state-changing requests with a double-submit CSRF cookie/header. The JSON API uses stateless sessions; CORS allows only the configured frontend origin.
- Assign public registrations `OPERATOR`; no public role selection or admin bootstrap endpoint is provided.
- Use ephemeral RSA keys only for `local` and `test`. Production reads a PKCS#8 private key and X.509 public key from externally configured file paths.
- Resolve webhook hostnames once immediately before execution, reject the request if any returned address is non-global/private/reserved, and pass that same address list to a per-request OkHttp DNS resolver. Keep the original hostname in the URL for Host and TLS checks; disable redirects and ambient proxy selection.

## Consequences and limits

JWT requests avoid a database lookup for token validation, but a signed access token remains valid until expiry after logout or account disablement. The short lifetime limits that window. Refresh rotation and reuse detection require database transactions and pessimistic row locks. Key rotation/key IDs, email verification, password reset, rate limiting, and account lockout are not implemented yet. Webhook DNS pinning closes the application-level DNS check/use race, but AWS egress rules should still be narrowed as defense in depth. Local tokens do not survive an application restart because the local key pair is generated in memory; production must provide stable keys outside source control.

## Verification

Authentication integration tests pass on H2, covering registration, token authorization, refresh rotation/reuse, and CSRF rejection. Browser login is wired to the backend but has not been exercised against a live PostgreSQL-backed server in this environment.

# Spring Security study notes

TaskFlow uses Spring Security resource-server JWT validation with short-lived RSA-signed access tokens. BCrypt stores password hashes. Opaque refresh tokens are stored as hashes, rotated by family, and replay revokes the family. Roles are carried in validated JWT claims and ownership checks scope job queries to the authenticated subject.

Browser sessions use HttpOnly, SameSite cookies. CSRF tokens protect cookie-authenticated writes; CORS is configured for the known frontend origin. The API also accepts a bearer token held in frontend memory. Native `EventSource` cannot set an Authorization header, so the short-lived access cookie supports the authenticated SSE connection.

Trade-offs: stateless access JWTs reduce lookup work but remain valid until expiry; refresh-token family revocation stops future refreshes, not already issued access tokens. Cookie credentials require CSRF defenses. Cookie domain/Secure/SameSite behavior and reverse-proxy headers must be verified in deployment.

Interview prompts: How does refresh rotation detect replay? Why is BCrypt deliberately expensive? When is CSRF relevant to a JSON API? What are the revocation trade-offs of JWT access tokens? How should role checks and object ownership checks differ?

The auth integration suite tests registration, authenticated identity, refresh rotation/replay, and CSRF rejection. A deployed browser test has not been performed.

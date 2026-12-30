# ADR-002: Use a modular monolith for the first deployment

- Status: Accepted
- Context: Jobs, schedules, execution records, and users need transactional consistency. The project needs to demonstrate distributed coordination without introducing unnecessary services.
- Decision: Run API, scheduler, and bounded workers in one Spring Boot application, with package boundaries for security, users, jobs, and common infrastructure. Use PostgreSQL conditional updates and unique constraints for multi-process coordination.
- Consequences: Local deployment and transactions are straightforward. The application is a single failure domain, and scaling API traffic also scales worker processes unless separately configured. Process-local locks, metrics, and SSE buffers are not distributed. Split services only when measured scaling or ownership requirements justify it.
- Verification: Backend package layout, execution claims, Compose service, and the limitations in `docs/architecture/system-architecture.md`.

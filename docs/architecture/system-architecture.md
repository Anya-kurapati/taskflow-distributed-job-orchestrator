# System architecture

TaskFlow is a modular monolith: one React client, one Spring Boot API/worker process, and PostgreSQL. The API owns authentication, job definitions, schedules, execution state, dashboard queries, and owner-scoped SSE. A bounded executor runs claimed work in the application process. PostgreSQL coordinates job claims and schedule occurrence uniqueness across application instances.

```text
Browser (React / TypeScript)
  | same-origin /api and authenticated /events (SSE)
CloudFront + private S3 frontend (AWS) / Nginx (local Compose)
  | /api/* over HTTPS
Caddy TLS origin (AWS EC2) / Nginx proxy (local Compose)
  |-----------------------> Spring Boot API + scheduler + worker pool
  |                                  |
  |                                  +---- PostgreSQL 17 / Flyway
```

Local development uses Vite and the existing MSW fixtures. The production frontend image disables mocks and proxies API/SSE traffic to the backend. Docker Compose describes PostgreSQL, backend, and frontend, but this environment did not have a running Docker daemon, so container startup remains unverified.

The design is intentionally a single deployable application rather than microservices. Database conditional claims and unique keys provide cross-process coordination; process-local locks and event buffers do not. Execution is at-least-once around crashes, so external task handlers must be idempotent. The current catalog handlers return explicit dry-run results; webhook execution is the only external HTTP behavior. The in-memory SSE hub is per instance and reconnect recovery refetches API state rather than replaying durable events.

The AWS deployment target is scaffolded in `infrastructure/terraform/` but has not been planned or provisioned. It follows the agreed EC2/EBS plus S3/CloudFront design and requires an AWS account/region, registered domain/hosted zone, GitHub OIDC setup, secret parameters, and an explicit review/approval of current regional cost and the exact Terraform plan. The configured budget is alert-only. This design has a single point of failure; it is not highly available.

# Local development

## Docker Compose

1. Copy `.env.example` to `.env` and choose a local PostgreSQL password.
2. Run `docker compose up --build` from the repository root.
3. Open `http://localhost:5173`. The frontend uses the real backend and enables account registration/login.
4. Stop the stack with Ctrl+C. `docker compose down` preserves the named PostgreSQL data volume; `docker compose down -v` deletes that local database.

The Compose stack uses PostgreSQL 17, Spring Boot, and Nginx. Nginx serves the SPA and proxies `/api/v1`, including SSE, to the backend so browser cookies remain same-origin. The backend also exposes port 8080 for local API inspection.

## Run frontend tests and UI mocks

From `frontend`, run `npm ci`, `npm run typecheck`, `npm run lint`, `npm test`, and `npm run build`. The default `.env.development` starts the MSW mock API and mock user. To use a running backend from the Vite dev server, create `frontend/.env.development.local` with:

```dotenv
VITE_ENABLE_API_MOCKS=false
VITE_ENABLE_MOCK_AUTH=false
API_PROXY_TARGET=http://localhost:8080
```

The backend local profile needs `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for a reachable PostgreSQL database. It generates an ephemeral local RSA signing key at startup, so local access tokens are invalidated when the backend restarts.

## Verification limits

The automated test suites use H2 and MSW. Docker Compose and PostgreSQL 17 must still be started locally to verify container networking, cookie behavior, database-specific SQL, and a real browser user journey. The Docker daemon was unavailable during this implementation session.

`infrastructure/terraform/` now describes the handoff architecture: S3/CloudFront, a single EC2 host with PostgreSQL on persistent EBS, ECR, SSM, CloudWatch Logs, budget alerts, and GitHub OIDC. The stack has not been applied. Terraform `fmt` and `validate` pass locally; no plan has been run because region/domain, credentials, and a reviewed cost estimate are still outstanding. The Terraform budget is an alert threshold, not a hard spend cap. See `infrastructure/terraform/README.md` for pre-apply setup and manual deployment steps.

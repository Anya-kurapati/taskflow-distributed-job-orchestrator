# taskflow-distributed-job-orchestrator
Task flow Distributed Job Orchestration Platform

------------------------------------------------------------------------
Branch Hierarchy

main
    - development
    - feature/frontend
    - feature/backend
    - feature/database
    - feature/docker

Release branch format -> release/yyyy.mm.dd-vn Ex : release/2026.11.26-v1

Activity	                  Branch
New functionality	        feature/<name>
Bug fixes	                fix/<name>
Integration	                develop
Production-ready releases	release/yyyy.mm.dd-vn

------------------------------------------------------------------------
Backend local setup

The backend uses PostgreSQL at `localhost:5432` by default. Start the local
database from the repository root before starting the Spring Boot application:

```powershell
docker compose up -d --wait postgres
cd backend/taskflow
.\mvnw.cmd spring-boot:run
```

The default database name, username, and password are `taskflow`, `postgres`,
and `postgres`. If PostgreSQL is already running locally, configure `DB_URL`,
`DB_USERNAME`, and `DB_PASSWORD` to match it instead. Stop the Compose database
with `docker compose down`; its data is preserved in a named volume.

------------------------------------------------------------------------
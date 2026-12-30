# ADR-001: Keep frontend and backend in one repository

- Status: Accepted
- Context: The project is one portfolio application with a React client, Spring API, migrations, local deployment, and shared contracts.
- Decision: Keep these parts in one repository with `frontend/`, `backend/taskflow/`, `docs/`, and root-level local orchestration.
- Consequences: A single change can update API and UI together and CI can validate both. Builds remain separately scoped. Teams with independent release ownership could later split repositories, but that adds contract/version coordination without current benefit.
- Verification: `.github/workflows/ci.yml` runs frontend and backend checks in separate jobs.

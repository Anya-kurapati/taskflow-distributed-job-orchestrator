# Frontend architecture

The existing React and TypeScript UI remains the product surface. Pages use React Router and TanStack Query; schemas validate API payloads at the service boundary. API clients provide typed job, schedule, dashboard, and auth services. Query hooks own caching, pagination/filter parameters, and mutation invalidation. Context is limited to cross-cutting auth, toast, and live-update state.

MSW remains available for frontend development and component tests. Real backend mode disables API mocks and mock auth. Authentication bootstraps from the HttpOnly refresh cookie, keeps access credentials in memory for API calls, and uses CSRF protection for cookie-authenticated writes. The access cookie is available to native `EventSource`, which cannot set an Authorization header.

The SSE provider validates events, updates or invalidates React Query data, shows preference-aware notifications, and resumes polling/refetch behavior when disconnected. It closes the stream when the session ends. Existing visual components and page structure are retained rather than replaced by API-generated templates.

Automated checks cover type safety, lint, unit/component behavior, and production bundling. No browser journey against a live backend has been recorded; deployment-specific cookies, CORS, proxying, and PostgreSQL-backed flows still need a runtime check.

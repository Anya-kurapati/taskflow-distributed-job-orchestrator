# React engineering study notes

The existing UI remains organized around routes/pages, reusable components, typed service clients, and custom hooks. TanStack Query owns remote state and cache invalidation; React context is reserved for auth, notifications, and live-update status. Zod schemas validate API responses at boundaries. MSW fixtures preserve isolated development and component tests while real mode uses the backend.

SSE messages are schema-checked before they update the query cache. Reconnect triggers a refetch because the server's bounded in-memory event buffer is not durable. Polling remains the fallback when the stream is unavailable. Auth context owns refresh bootstrap and the API client serializes concurrent refresh attempts.

Trade-offs: React Query avoids duplicating server state in a global reducer; context is suitable for low-frequency session state but broad high-frequency context can rerender many consumers. SSE is simple for one-way status updates; bidirectional workflows would need a different transport. The current session's behavior has automated unit/component coverage, but not a live browser-to-API journey.

Interview prompts: When should data live in React Query versus local state? How do you prevent stale updates after reconnect? Why validate API responses at runtime? What can cause an effect subscription to leak? How would you test accessible loading, error, and empty states?

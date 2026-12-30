# Database optimisation study notes

Start with the actual query shape and cardinality. TaskFlow uses owner/status/time predicates and ordered history reads; migrations add indexes for those access paths. The dashboard trend path now groups by time bucket/status in SQL rather than hydrating each job into the JVM. Existing tests prove result shape in H2 only.

Do not infer an index win from its existence. In PostgreSQL, capture `EXPLAIN (ANALYZE, BUFFERS)` with representative data, inspect estimates versus actual rows, buffer reads, sort/hash work, and index/table size, then compare one candidate at a time. Include write amplification and cache effects. Keyset pagination can outperform deep offset pagination for large feeds, but changes the API contract and should be driven by observed use.

No PostgreSQL plan output or measured 100,000-row benchmark is available yet. See `docs/database/indexing-strategy.md` and `docs/database/query-optimisation.md` for the procedure.

Interview prompts: How do selectivity and column order affect a composite index? Why can an index make writes slower? When does PostgreSQL choose a sequential scan? How do you compare estimated and actual cardinality? When is keyset pagination a better fit?

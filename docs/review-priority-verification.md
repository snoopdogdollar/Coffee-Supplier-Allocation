# Equal-price supplier review priority — verification 2026-12-01

## Approved behavior

Price ascending; at equal price, suppliers with at least five eligible reviews
precede suppliers with fewer. Qualified pairs compare exact 40/30/30 scores
descending, then supplier ID ascending. Unqualified pairs use ID only.
Review count beyond five is not a tie-breaker. The threshold applies individually.

Matching, shared preview and confirmation use the same policy. Shared allocation
preserves review evidence when adjusting balances. Eligible history uses the
existing first-valid-review-per-completed-order query and database cutoff.
Confirmation compares review evidence and rejects stale approvals even if their
proposed quantities are unchanged. New run version: price-review-shared-v2.

No schema migration. Existing orders, allocations and prices are preserved.
Dashboard Top sorting keeps its own review-count tie-breaker. Legacy demo manual
recommendations are separate from this PostgreSQL allocation workflow.

## Executed checks

Tests ran against a staged copy of the runnable Desktop/java source using JDK 26
and Maven. Only changed files were copied back after baseline hash checks.

- ReviewPriorityAllocationTest: 13 tests passed. Covers price precedence, 0/4/5
  review boundaries, exact scores, equal-score ID fallback without count ordering,
  mixed eligibility, shared balances, all-or-nothing and unchanged caller input.
- SupplierRankingTest: 7 passed; dashboard formula and Top ordering preserved.
- DemandExpiryPolicyTest: 4 passed.
- WeeklyMarketServiceTest: 5 passed.
- ReviewPriorityIntegrationTest: 1 passed on a fresh disposable coffee_priority_test.
  Verifies persisted eligibility, duplicate/pending/pre-order/future exclusions,
  matching and batch agreement, fifth-review promotion, stale evidence rollback,
  two concurrent confirmations with exactly one success, balances, demand status,
  algorithm version, unchanged 13-table schema and no supplier_scores writes.
- CurrentDemoIntegrationTest: 1 passed on a separate fresh coffee_current_demo_test.
  Exercises the existing rolling fixture and allocation/confirmation workflow
  without reviews, including its existing assertions.

Total: 31 distinct tests passed, zero failures/errors/skips across the final runs.
PostgreSQL 18 was started only for these disposable databases on a separate local
port, then stopped. No application/shared database was accessed.

Not run: full JavaFX GUI suite, manual role-by-role UI trial, production deployment.
Restart a running app before trying the updated code and load a fresh preview.

## Reproduce

Run unit checks:
`mvn -Dtest=ReviewPriorityAllocationTest,SupplierRankingTest,DemandExpiryPolicyTest,WeeklyMarketServiceTest test`

For the PostgreSQL priority fixture, use a NEW empty disposable database named
`coffee_priority_test`, set the JDBC DB_URL/DB_USER/DB_PASSWORD variables, and set
`COFFEE_PRIORITY_INTEGRATION=true`; run `mvn -Dtest=ReviewPriorityIntegrationTest test`.
The fixture creates its own schema and must not target application data.

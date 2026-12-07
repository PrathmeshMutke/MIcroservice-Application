# Senior Backend Interview Guide

Use these as concise interview answers, then open the referenced code and explain the trade-offs. This project is a learning lab, not a financial product.

## Java and Spring

1. **Why use dependency injection?** It separates object construction from behavior, makes dependencies explicit, and enables substitution in tests. This project uses constructor injection throughout.
2. **What is a Spring bean?** An object managed by the application context, with lifecycle and dependency wiring controlled by Spring. `@Service`, `@Component`, and `@Configuration` declare beans.
3. **Why constructor injection over field injection?** Required dependencies are visible, objects can be immutable, and missing dependencies fail at startup rather than at first use.
4. **How does `@Transactional` work?** Spring usually wraps a bean method in an AOP proxy that starts/joins a transaction and commits or rolls back. The transactional methods here are public methods invoked through injected Spring beans.
5. **What is a common `@Transactional` trap?** Self-invocation bypasses the proxy; private/final method proxying has constraints; checked exceptions do not roll back by default. Keep transaction boundaries on service methods and configure rollback rules deliberately.
6. **Why put transactions in services, not controllers?** A service method can represent one business operation, remain reusable, and keep HTTP concerns outside the persistence transaction.
7. **What does `readOnly = true` do?** It communicates read intent to the transaction manager/provider and may allow optimizations. It is not a security guarantee that prevents every write.
8. **Why disable Open Session in View?** It prevents lazy database access during JSON serialization and forces the service/controller boundary to fetch data intentionally.
9. **Why DTOs instead of returning JPA entities?** DTOs prevent leaking persistence structure, lazy proxies, and accidental writable fields into the public API.
**Problem Details.** RFC 9457 standardizes machine-readable HTTP error responses. The MVC services enable Spring's Problem Details support so clients can parse errors consistently.
10. **How should validation be layered?** Validate request shape at the API boundary, then enforce business invariants in domain/service methods so non-HTTP callers cannot bypass them.

## Data, JPA, and Transactions

11. **What is the role of Spring Data JPA?** It provides repository abstractions over JPA; Hibernate is the provider that maps entities and executes SQL.
12. **What is the difference between JPA and Hibernate?** JPA is the persistence specification/API; Hibernate is a widely used implementation with provider-specific features.
13. **Why use Flyway with Hibernate `validate`?** Flyway gives ordered, reviewed schema changes; Hibernate validates mappings against the schema without silently changing production tables.
14. **Why use `BigDecimal` for money?** Decimal arithmetic avoids binary floating-point representation errors. Persist with explicit precision/scale and validate accepted decimal places.
15. **Why is a double-entry-style ledger useful?** Every transfer has a debit and credit record, giving an auditable history. The current model stores per-account balance-after snapshots; a production ledger needs stronger accounting and reconciliation rules.
16. **How does this service prevent a negative balance under concurrency?** It locks both account rows pessimistically in deterministic UUID order, checks funds, mutates balances, and writes ledger rows within one database transaction.
17. **Why lock accounts in deterministic order?** Two concurrent opposite-direction transfers could otherwise lock A then B and B then A, creating a deadlock. A stable order reduces that risk.
18. **What is optimistic locking?** A version column detects conflicting updates at commit/update time. The account model includes `@Version`, while transfers use explicit pessimistic locks for the balance check.
19. **What is the difference between pessimistic and optimistic locking?** Pessimistic locking blocks competing writers before the operation; optimistic locking allows work to proceed and detects conflicts at write time. Choose based on contention and retry cost.
20. **How do you avoid N+1 queries?** Inspect SQL/metrics, use fetch joins/entity graphs or projections for the specific use case, and avoid globally eager relationships. The model intentionally has no cross-service entity relationships.
21. **What does database isolation guarantee?** It defines visibility and concurrency behavior among transactions. Row locks protect these account rows; the database and isolation level still matter for other invariants.
22. **Why separate databases per service?** It establishes data ownership and reduces cross-service schema coupling. Cross-service queries should use APIs/events or purpose-built projections, not cross-database joins.
23. **Why does the service not use one distributed transaction across databases?** A database transaction cannot atomically commit another service's database and Kafka without distributed coordination. The system uses local transactions, idempotency, pending states, and an outbox instead.

## Security and Service Communication

24. **What is OAuth2 versus OpenID Connect?** OAuth2 is an authorization framework; OpenID Connect adds an identity layer and ID tokens. APIs validate access tokens, not ID tokens.
25. **What is a resource server?** An API that validates bearer access tokens and enforces authorization. Each service validates JWT signatures/issuer and maps Keycloak realm roles.
26. **Why validate tokens in both gateway and services?** The gateway is a useful perimeter, but services should not trust that all traffic passed through it. Direct internal access must still be authenticated and authorized.
27. **What is the client-credentials grant for?** Machine-to-machine service identity, not end-user login. Account/customer lookup calls use a distinct service client and a `BANKING_SERVICE` role.
28. **Why is authentication not enough?** Authentication identifies the caller; authorization decides what that caller may access. Customer/account/transfer operations additionally compare the authenticated subject with the resource owner.
29. **Why return 404 for another user's resource?** It reduces resource-existence disclosure. Whether to use 403 or 404 is an API policy decision that should be applied consistently.
30. **Why keep service credentials out of source control?** Leaked credentials let callers impersonate a service. Compose values here are explicitly disposable; production should inject rotated credentials from a secret manager or workload identity.
31. **When choose `RestClient` versus `WebClient`?** `RestClient` fits synchronous calls in blocking Spring MVC/JPA services. `WebClient` fits non-blocking/reactive pipelines or streaming. Adding `WebClient` to blocking code does not make database work non-blocking.
32. **What timeouts matter for an HTTP client?** At minimum connect and response/read timeouts; production may also need pool-acquisition and total-call deadlines. This project sets connect/read timeouts and layers retry/circuit-breaker policy.
33. **When is retry safe?** When the operation is idempotent or protected by an idempotency key and the failure is transient. The HTTP client ignores 4xx business responses and retries transport/5xx failures using the same account operation reference. Never blindly retry a non-idempotent money mutation.
34. **What does a circuit breaker do?** It temporarily stops calls to a failing dependency, allowing recovery and protecting callers from repeated slow failures. It does not replace timeouts, bulkheads, or a recovery workflow.
35. **What is the API gateway responsible for?** Cross-cutting edge concerns such as routing, token validation, and rate limiting. It should not become the owner of business rules or service data.

## Distributed Systems and Kafka

36. **What is the dual-write problem?** Updating a database and publishing a message are two separate writes; a crash between them leaves state and events inconsistent.
37. **How does the outbox pattern help?** The business state and outbox row commit in the same local transaction. A background publisher later sends the row to Kafka and marks it published.
38. **Does the outbox guarantee exactly-once delivery?** No. A publisher can send successfully and crash before marking the row, causing a duplicate. Design consumers to be idempotent; this project uses an inbox table keyed by event ID.
39. **What is at-least-once delivery?** A message is retried until acknowledged, so duplicates are possible. It trades duplicate handling for reduced message loss.
40. **What is a dead-letter topic?** A destination for messages that failed repeated processing, allowing inspection/replay without blocking a partition forever. The consumer config routes exhausted retries to Kafka's default `.DLT` topic.
41. **Why use a message key?** Kafka routes records with the same key to the same partition, preserving per-key ordering. The outbox uses the transfer ID as its key.
42. **What is the transactional outbox's scaling concern here?** Multiple publishers can race on the same unpublished rows. This learning implementation should run one publisher replica; scaling requires row claiming/leases or `FOR UPDATE SKIP LOCKED`, plus monitoring and cleanup.
43. **What is a saga?** A sequence of local transactions across services with compensating actions or forward recovery. The transfer's pending state and retry/reconciliation path are a small learning example, not a complete saga framework.
44. **Why is reconciliation important?** A timeout can make the caller uncertain whether a downstream operation committed. Reconciliation compares durable transfer and ledger state and resolves long-lived pending records.
45. **Why use schema/versioned topics?** Event consumers and producers deploy independently. Versioned topic names and backward-compatible event evolution make that safer; this project uses `banking.transfer.completed.v1`.

## Cache, Observability, and Operations

46. **What belongs in Redis here?** Short-lived customer profile reads. Account balances and ledger state stay in PostgreSQL because stale cache values are unacceptable for financial decisions.
47. **What is cache-aside?** The application reads cache first, loads from the source on miss, and stores the result with a TTL. Invalidation and stale reads remain design concerns.
48. **What is a trace versus a metric versus a log?** A trace follows one request across services; a metric aggregates numeric behavior over time; a log records an event with context. Use all three with correlation/trace IDs.
49. **What is OpenTelemetry?** Vendor-neutral APIs and protocols for traces, metrics, and logs. Micrometer bridges application metrics/tracing into OTLP; Jaeger visualizes traces and Prometheus scrapes metrics.
50. **What are RED metrics?** Rate, errors, and duration for request-driven services. Add saturation/resource metrics and business metrics such as pending transfer age.
51. **Why expose Actuator health probes?** Kubernetes needs readiness to decide whether to route traffic and liveness to restart a stuck process. Liveness should not fail merely because a transient external dependency is down.
52. **Why use non-root containers?** It limits the impact of container compromise and aligns with Kubernetes restricted security contexts. Also use read-only filesystems, dropped capabilities, and resource limits where compatible.
53. **What is a Kubernetes Secret?** A namespaced object for sensitive configuration, not a complete secret-management solution by itself. Use encryption at rest, restricted RBAC, rotation, and an external secret provider.
54. **What is Helm?** A templating/package mechanism for Kubernetes resources with configurable values and release lifecycle. Keep values environment-specific and inject secrets externally.
55. **What should CI verify?** Compilation, unit/integration tests, migration checks, static analysis, dependency/container scanning, Helm linting, and reproducible image builds. This workflow sketches the core verification and image build jobs.
56. **What does Testcontainers test well?** Integration behavior against disposable real dependencies such as PostgreSQL. It complements fast unit tests and should not replace them.
57. **How should you debug a slow transfer?** Follow the trace through gateway, transaction service, account service, and database; inspect client latency/timeouts, SQL lock waits, pool saturation, Kafka/outbox age, and error metrics.
58. **What would you add before production?** A reviewed threat model, audience validation, stronger authorization, secret/workload identity, audited schema migration practices, multi-replica-safe outbox claims, reconciliation, immutable audit records, backup/restore drills, SLOs, alerting, and regulatory controls.

## Practice Prompts

- Explain the full request flow from JWT validation to account row locks and ledger writes.
- Draw the crash windows before and after the account-service commit and explain what the retry does in each case.
- Describe what changes if transaction volume becomes high enough to require asynchronous command handling.
- Propose a strategy to reconcile transfers pending longer than a threshold without double-debiting.
- Explain what information you would log for an audit while avoiding tokens, credentials, and unnecessary personal data.

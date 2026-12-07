# Banking Backend Interview Lab

A Java 21 / Spring Boot 3.4 multi-service learning project. It demonstrates service boundaries, JWT security, JPA/Hibernate, Flyway, synchronous and asynchronous communication, resilience, observability, automated tests, Docker, and Kubernetes/Helm.

## Architecture

```mermaid
flowchart LR
		User[Client with Keycloak JWT] --> Gateway[Spring Cloud Gateway]
		Gateway --> Customer[Customer Service]
		Gateway --> Account[Account Service]
		Gateway --> Transfer[Transaction Service]
		Account -->|RestClient + client credentials| Customer
		Transfer -->|RestClient + client credentials| Account
		Transfer -->|transactional outbox| Kafka[(Kafka)]
		Kafka --> Notification[Notification Service]
		Customer --> CustomerDB[(Customer PostgreSQL)]
		Account --> AccountDB[(Account PostgreSQL)]
		Transfer --> TransferDB[(Transaction PostgreSQL)]
		Notification --> NotificationDB[(Notification PostgreSQL)]
		Customer --> Redis[(Redis profile cache)]
		Gateway -. traces .-> Jaeger[Jaeger / OpenTelemetry]
		Customer -. metrics .-> Prometheus[Prometheus / Grafana]
		Account -. metrics .-> Prometheus
		Transfer -. metrics .-> Prometheus
		Notification -. metrics .-> Prometheus
```

| Module | Responsibility | Port |
| --- | --- | ---: |
| `api-gateway` | Routing and JWT validation | 8080 |
| `customer-service` | Customer profile ownership and brief Redis caching | 8081 |
| `account-service` | Account ownership, balances, and ledger | 8082 |
| `transaction-service` | Transfer state, service client, funding administration, outbox | 8083 |
| `notification-service` | Kafka consumer with database inbox deduplication | 8090 |

Services own separate PostgreSQL databases. There are no cross-service JPA relationships. Flyway owns schema creation; Hibernate runs in `validate` mode. Amounts use `BigDecimal`. User operations are scoped to the JWT subject, while internal account operations require a `BANKING_SERVICE` role.

## Technology Map

- Java 21, Spring Boot, Maven, Spring MVC, Spring Cloud Gateway
- Spring Security OAuth2 Resource Server, Keycloak-issued JWTs, client-credentials service identity
- Spring Data JPA, Hibernate, PostgreSQL, Flyway, transaction boundaries, optimistic version fields, pessimistic row locks
- `RestClient` with OAuth2, explicit connect/read timeouts, Resilience4j retry and circuit breaker
- Kafka, transactional outbox, at-least-once publication, consumer inbox deduplication, dead-letter recovery
- Redis profile cache with a short TTL; account balances are never cached
- Actuator, Prometheus, Micrometer Tracing, OpenTelemetry OTLP, Jaeger, Grafana
- springdoc OpenAPI / Swagger UI, JUnit 5, Testcontainers, Docker, Compose, Helm, Kubernetes, GitHub Actions

`WebClient` is deliberately not used for JPA-backed synchronous calls. This application uses blocking Spring MVC and JPA; using a reactive HTTP client does not make that stack non-blocking. The gateway is reactive because Spring Cloud Gateway is WebFlux-based. The interview guide explains when to choose each client.

## Local Stack

Prerequisites: JDK 21, Maven 3.9+, Docker Compose, and `jq` for the sample API workflow.

```sh
docker compose up --build
```

This command is provided for you to run later; I have not run or built the project. Local tools are exposed at:

- Gateway: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- Keycloak: `http://localhost:8180`
- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000` (local admin password: `local-grafana-only`)
- Jaeger: `http://localhost:16686`

All credentials in Compose and the imported Keycloak realm are disposable local-learning values. The password grant is enabled only to make curl exercises short; production clients should use Authorization Code with PKCE or an appropriate confidential-client flow. Replace every secret and disable development grants before deployment.

## Practical API Walkthrough

Get a local user token. The local demo account is `demo-user` / `DemoPass123!`:

```sh
TOKEN=$(curl -s -X POST http://localhost:8180/realms/banking/protocol/openid-connect/token \
	-d 'client_id=banking-local-client' -d 'grant_type=password' \
	-d 'username=demo-user' -d 'password=DemoPass123!' | jq -r .access_token)
```

Create a profile and two accounts owned by that identity:

```sh
CUSTOMER_ID=$(curl -s http://localhost:8080/api/customers \
	-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
	-d '{"fullName":"Demo User","email":"demo@example.test","phoneNumber":"555-0100"}' | jq -r .id)

SOURCE_ID=$(curl -s http://localhost:8080/api/accounts \
	-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
	-d "{\"customerId\":\"$CUSTOMER_ID\",\"currency\":\"USD\"}" | jq -r .id)

DESTINATION_ID=$(curl -s http://localhost:8080/api/accounts \
	-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
	-d "{\"customerId\":\"$CUSTOMER_ID\",\"currency\":\"USD\"}" | jq -r .id)
```

Fund an account with the local admin identity, then transfer between the two accounts:

```sh
ADMIN_TOKEN=$(curl -s -X POST http://localhost:8180/realms/banking/protocol/openid-connect/token \
	-d 'client_id=banking-local-client' -d 'grant_type=password' \
	-d 'username=demo-admin' -d 'password=AdminPass123!' | jq -r .access_token)

curl -i http://localhost:8080/api/admin/funding \
	-H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
	-d "{\"reference\":\"$(uuidgen)\",\"accountId\":\"$SOURCE_ID\",\"amount\":100.00,\"currency\":\"USD\"}"

curl -i http://localhost:8080/api/transfers \
	-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
	-d "{\"idempotencyKey\":\"$(uuidgen)\",\"sourceAccountId\":\"$SOURCE_ID\",\"destinationAccountId\":\"$DESTINATION_ID\",\"amount\":25.00,\"currency\":\"USD\"}"
```

Admin funding is a simulated learning operation, not a real payment rail. Repeat a transfer with the same `idempotencyKey` to observe safe replay; changing request data while reusing that key returns a conflict. An ambiguous timeout leaves the transfer `PENDING`; retry using the same key and inspect `GET /api/transfers/{id}`.

## Tests and Deployment

I have not executed these commands. The account integration suite starts PostgreSQL through Testcontainers; it requires Docker when you run it.

```sh
mvn test
mvn verify
helm lint deployment/helm/banking
```

The GitHub Actions workflow runs verification, JaCoCo reporting, Helm linting, and per-module image builds. The Helm chart deploys application workloads and expects PostgreSQL, Redis, Kafka, Keycloak, and an OTLP collector to be provisioned separately. Create the referenced `banking-runtime` Kubernetes Secret from your own secret manager before installing the chart; do not commit a Secret manifest with real values.

```sh
kubectl create namespace banking
kubectl create secret generic banking-runtime -n banking \
	--from-literal=customer-db-password='replace-me' \
	--from-literal=account-db-password='replace-me' \
	--from-literal=transaction-db-password='replace-me' \
	--from-literal=notification-db-password='replace-me' \
	--from-literal=account-client-secret='replace-me' \
	--from-literal=transaction-client-secret='replace-me'
helm upgrade --install banking deployment/helm/banking -n banking \
	--set global.imageRegistry=your-registry.example/banking \
	--set global.imageTag=your-release-tag \
	--set global.issuerUri=https://identity.example.com/realms/banking
```

## Learning Material

Start with [the senior backend interview guide](docs/backend-interview-guide.md). It maps common interview questions to the implementation and calls out trade-offs and operational limitations.

This is an educational reference, not a real banking system. It omits regulatory controls, real payment rails, formal audit/compliance requirements, production key management, TLS configuration, disaster recovery, and a full reconciliation workflow. The single-node Compose/Helm examples are not highly available. Before production, add security review, threat modeling, audited migrations, verified broker/DB durability, multi-replica outbox claiming, end-to-end reconciliation, and operational SLOs.

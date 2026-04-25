# customer-risk-engine

Manages customer risk lifecycle for a fintech platform.
Inspired by patterns from payment orchestration systems handling 60+ TPS in production.

---

## Architecture

```
                         ┌─────────────────────────────────────────────────┐
                         │              customer-risk-engine                │
                         │                                                  │
  REST Clients ─────────▶│  CustomerController   RiskRuleController        │
                         │        │                      │                  │
                         │        ▼                      ▼                  │
  Kafka (tx events) ────▶│  CustomerLifecycleService   RiskRuleRepo        │
       topic:            │        │         │                               │
  transaction.events     │        ▼         ▼                               │
                         │  StateMachine  RiskScoringService                │
                         │        │         │                               │
                         │        │         └──▶ RiskScoreCalculator (Kt)  │
                         │        │               (DSL-based rule engine)   │
                         │        ▼                      │                  │
                         │    PostgreSQL ◀───────────────┘                  │
                         │    (Customer, AuditLog, RiskRule, RiskEvent)     │
                         │                                                  │
                         │    Redis (rule cache TTL=5m, idempotency keys)   │
                         │                                                  │
                         │    Kafka Producer ─────▶ customer.risk.events   │
                         └─────────────────────────────────────────────────┘
```

### Customer Lifecycle State Machine

```
ONBOARDING ──▶ ACTIVE ──▶ UNDER_REVIEW ──▶ ACTIVE
                   │              │
                   │              ▼
                   └────▶ SUSPENDED ──▶ CLOSED
```

Auto-transitions triggered by risk score:
- Score ≥ 70 → UNDER_REVIEW
- Score ≥ 90 → SUSPENDED

---

## Tech Stack

| Layer            | Technology                              |
|------------------|-----------------------------------------|
| Runtime          | Java 17, Spring Boot 3.2                |
| Rules DSL        | Kotlin 1.9                              |
| Database         | PostgreSQL 16 + Flyway migrations       |
| Cache            | Redis 7 (Lettuce client)                |
| Messaging        | Apache Kafka 7.6 (via Confluent)        |
| API Docs         | SpringDoc OpenAPI 3                     |
| Metrics          | Micrometer + Prometheus                 |
| Testing          | JUnit 5 + Testcontainers                |

---

## Running Locally

### Prerequisites
- Docker & Docker Compose
- Java 17+
- Maven 3.9+ (or use the included `./mvnw`)

### 1. Start infrastructure

```bash
docker-compose up -d
```

Wait for all services to be healthy:

```bash
docker-compose ps
```

### 2. Run the application

```bash
./mvnw spring-boot:run
```

Or build and run the JAR:

```bash
./mvnw clean package -DskipTests
java -jar target/customer-risk-engine-1.0.0.jar
```

### 3. Access services

| Service       | URL                                    |
|---------------|----------------------------------------|
| API           | http://localhost:8080                  |
| Swagger UI    | http://localhost:8080/swagger-ui.html  |
| Actuator      | http://localhost:8080/actuator/health  |
| Prometheus    | http://localhost:8080/actuator/prometheus |
| Kafka UI      | http://localhost:8081                  |

---

## API Examples

### Create a customer

```bash
curl -X POST http://localhost:8080/customers \
  -H "Content-Type: application/json" \
  -d '{"email": "alice@example.com"}'
```

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "email": "alice@example.com",
  "status": "ONBOARDING",
  "riskScore": 0,
  "createdAt": "2024-01-15T10:00:00Z",
  "updatedAt": "2024-01-15T10:00:00Z"
}
```

### Get customer with risk score

```bash
curl http://localhost:8080/customers/550e8400-e29b-41d4-a716-446655440000
```

### Submit a risk event (idempotent)

```bash
curl -X POST http://localhost:8080/customers/550e8400-e29b-41d4-a716-446655440000/events \
  -H "Content-Type: application/json" \
  -d '{
    "eventId": "evt-unique-id-001",
    "eventType": "TRANSACTION",
    "payload": {
      "amount": 6000,
      "countryCode": "DE",
      "currency": "EUR"
    }
  }'
```

### Trigger a high-risk event (auto-suspends customer)

```bash
curl -X POST http://localhost:8080/customers/550e8400-e29b-41d4-a716-446655440000/events \
  -H "Content-Type: application/json" \
  -d '{
    "eventId": "evt-unique-id-002",
    "eventType": "TRANSACTION",
    "payload": {
      "amount": 75000,
      "countryCode": "DE",
      "currency": EUR"
    }
  }'
```

### Get audit history

```bash
curl http://localhost:8080/customers/550e8400-e29b-41d4-a716-446655440000/audit
```

### Manually trigger review (admin)

```bash
curl -X POST http://localhost:8080/customers/550e8400-e29b-41d4-a716-446655440000/review \
  -H "Content-Type: application/json" \
  -d '{"adminId": "admin-007"}'
```

### Update a risk rule

```bash
# First, list all rules to get the rule UUID
curl http://localhost:8080/rules

# Then update the velocity threshold
curl -X PUT http://localhost:8080/rules/<rule-uuid> \
  -H "Content-Type: application/json" \
  -d '{"threshold": 5, "windowMinutes": 30, "enabled": true}'
```

### Simulate a Kafka transaction event

```bash
# Use kafka-console-producer or Kafka UI at http://localhost:8081
# Topic: transaction.events
# Message:
{
  "eventId": "tx-kafka-001",
  "customerId": "550e8400-e29b-41d4-a716-446655440000",
  "eventType": "TRANSACTION",
  "amount": 80000,
  "countryCode": "XX",
  "currency": "USD",
  "timestamp": "2024-01-15T10:05:00Z"
}
```

---

## Running Tests

```bash
# All tests (requires Docker for Testcontainers)
./mvnw test

# Unit tests only (no Docker required)
./mvnw test -Dtest="**/unit/**"

# Integration tests only
./mvnw test -Dtest="**/integration/**"
```

---

## Design Decisions

### Why a state machine?

Customer statuses form a directed acyclic graph with strict business rules — a customer that is `CLOSED` must never become `ACTIVE` again, and `ONBOARDING` customers cannot be directly suspended without first being activated. Encoding transitions explicitly in `CustomerStateMachine` makes illegal states unrepresentable at the code level and throws early with a clear error rather than silently corrupting data.

### Why idempotent events?

Payment and transaction systems routinely re-deliver events due to network retries, broker restarts, and at-least-once Kafka semantics. Every `RiskEvent` carries an `eventId` that is checked in both Redis (fast path, O(1)) and PostgreSQL (durable fallback) before processing. This guarantees exactly-once risk score recalculations regardless of how many times the same event arrives.

### Why Redis for rule caching?

Risk rules change rarely (ops teams update thresholds, not engineers). Each risk score calculation would otherwise require a database round-trip to load 4–10 rules. Caching them in Redis with a 5-minute TTL cuts per-request latency by ~10ms and removes load from Postgres entirely for the hot path. Cache eviction is triggered immediately on any `PUT /rules/{id}` call, so stale rule application windows are bounded by the TTL for background consumers and instant for REST callers.

### Why Kafka for state transitions?

Publishing every `CustomerStatus` transition to `customer.risk.events` decouples downstream consumers (fraud alerting, notification services, compliance reporting) from the core lifecycle service. The topic acts as a durable audit trail independent of the PostgreSQL `audit_log` table, and enables event sourcing patterns if the team ever wants to replay history.

### Why Kotlin for the rules DSL?

The risk-rules evaluation logic benefits from Kotlin's concise lambda syntax and type-safe builder (DSL) pattern. The `riskRules { ... }` DSL in `DefaultRuleSet` reads like a config file but is fully type-checked at compile time. It also demonstrates polyglot JVM capability — a practical signal for fintech companies that operate mixed Java/Kotlin codebases.

---

## Metrics

Key Micrometer metrics exposed at `/actuator/prometheus`:

| Metric                                  | Description                                      |
|-----------------------------------------|--------------------------------------------------|
| `risk_score_calculated_total`           | Counter: total risk score evaluations            |
| `state_transitions_total{from,to}`      | Counter: state transitions by from/to status     |
| `http_server_requests_seconds`          | Histogram: REST endpoint latency                 |
| `spring_kafka_listener_*`               | Kafka consumer lag and processing metrics        |

---

## Project Structure

```
src/
├── main/
│   ├── java/com/riskengine/
│   │   ├── RiskEngineApplication.java
│   │   ├── api/
│   │   │   ├── CustomerController.java
│   │   │   ├── RiskRuleController.java
│   │   │   ├── dto/                    # Request/response records
│   │   │   └── exception/              # GlobalExceptionHandler, custom exceptions
│   │   ├── domain/
│   │   │   ├── Customer.java
│   │   │   ├── RiskEvent.java
│   │   │   ├── RiskRule.java
│   │   │   ├── AuditLog.java
│   │   │   ├── CustomerStateMachine.java
│   │   │   └── enums: CustomerStatus, RuleType, RuleAction
│   │   ├── service/
│   │   │   ├── CustomerLifecycleService.java
│   │   │   └── RiskScoringService.java
│   │   ├── kafka/
│   │   │   ├── producer/RiskEventProducer.java
│   │   │   ├── consumer/TransactionEventConsumer.java
│   │   │   └── model/                  # TransactionEvent, CustomerRiskEvent
│   │   ├── repository/                 # JPA repos (Customer, AuditLog, RiskRule, RiskEvent)
│   │   └── config/                     # KafkaConfig, RedisConfig, OpenApiConfig
│   ├── kotlin/com/riskengine/rules/
│   │   ├── RiskRuleDefinition.kt       # DSL builder + data classes
│   │   ├── RiskScoreCalculator.kt      # Calculator (score clamped 0–100)
│   │   └── DefaultRuleSet.kt           # Default rule configuration
│   └── resources/
│       ├── application.yml
│       └── db/migration/V1__initial_schema.sql
└── test/
    ├── java/com/riskengine/
    │   ├── integration/
    │   │   ├── AbstractIntegrationTest.java    # Testcontainers base
    │   │   └── CustomerLifecycleIntegrationTest.java
    │   └── unit/
    │       ├── CustomerStateMachineTest.java
    │       └── RiskScoreCalculatorTest.java
    └── resources/application-test.yml
```

# Async Task Processor — Kotlin · Spring Boot · AWS SQS

A small Spring Boot service that accepts tasks over REST, dispatches them to **AWS SQS**, processes them in a background worker, and exposes results back through the API.

```
Client ──POST /tasks──▶ TaskController ──▶ TaskQueue ──▶ Worker ──▶ TaskStore
Client ──GET  /tasks/{id}──▶ TaskController ◀──────────────────────────┘
```

Three run modes:

| Mode          | Profile         | Infra needed       | Use case                      |
| ------------- | --------------- | ------------------ | ----------------------------- |
| In-process    | `local-mock` (default) | none        | Codility / quick demo         |
| LocalStack    | `localstack`    | Docker             | Realistic SQS locally         |
| Real AWS      | `aws`           | Terraform-applied  | Deployment                    |

The same code path is used in all modes — only the `TaskQueue` implementation differs.

---

## 1. Setup

Requirements:

- **JDK 21**
- **Maven 3.9+** (or use the `mvn` you have)
- **Docker** (only for LocalStack mode)
- **Terraform 1.5+** (only for real AWS mode)

Clone, then:

```bash
mvn -q -DskipTests package
```

---

## 2. Run

### Mode 1 — In-process mock (no Docker, no AWS)

```bash
mvn spring-boot:run
```

The default profile is `local-mock`: tasks are pushed onto an in-process `BlockingQueue` and consumed by a daemon thread. Same REST API, same end-to-end behavior — just no SQS.

### Mode 2 — LocalStack

```bash
docker compose up -d
mvn spring-boot:run -Dspring-boot.run.profiles=localstack
```

`localstack-init/init.sh` creates `tasks-queue` (with redrive policy) and `tasks-dlq` on container start.

### Mode 3 — Real AWS

```bash
cd terraform
terraform init
terraform apply        # creates tasks-queue + tasks-dlq

cd ..
export AWS_REGION=us-east-1
mvn spring-boot:run -Dspring-boot.run.profiles=aws
```

Credentials come from the default AWS provider chain (env vars, `~/.aws/credentials`, IRSA, instance profile, …).

---

## 3. API

### Submit a task

```bash
curl -s -X POST http://localhost:8080/tasks \
  -H 'Content-Type: application/json' \
  -d '{
        "type": "convert_currency",
        "payload": { "amount": 150.00, "fromCurrency": "EUR", "toCurrency": "USD" }
      }'
```

Response (HTTP 202):

```json
{
  "id": "5b3a…",
  "type": "convert_currency",
  "payload": { "amount": 150.0, "fromCurrency": "EUR", "toCurrency": "USD" },
  "status": "PENDING",
  "createdAt": "2026-05-10T…",
  "updatedAt": "2026-05-10T…"
}
```

### Interest calculation

```bash
curl -s -X POST http://localhost:8080/tasks \
  -H 'Content-Type: application/json' \
  -d '{
        "type": "calculate_interest",
        "payload": { "principal": 1000.00, "annualRate": 0.015, "days": 90 }
      }'
```

### Check status / result

```bash
curl -s http://localhost:8080/tasks/<id> | jq
```

Once processed:

```json
{
  "id": "5b3a…",
  "type": "convert_currency",
  "status": "COMPLETED",
  "result": {
    "amount": 150.00,
    "fromCurrency": "EUR",
    "toCurrency": "USD",
    "convertedAmount": 162.7500
  },
  "createdAt": "…",
  "updatedAt": "…"
}
```

### List all tasks (handy for debugging)

```bash
curl -s http://localhost:8080/tasks | jq
```

---

## 4. Project layout

```
pom.xml
docker-compose.yml
localstack-init/init.sh
terraform/main.tf
src/main/kotlin/com/example/tasks/
  TasksApplication.kt
  TaskController.kt        # REST endpoints
  TaskService.kt           # submit / get / list
  TaskStore.kt             # ConcurrentHashMap state
  TaskQueue.kt             # SPI: send(message)
  worker/TaskWorker.kt     # dispatches to handler, updates store
  config/SqsQueueConfig.kt # SQS client + sender + @SqsListener (profiles: localstack/aws)
  config/MockQueueConfig.kt# In-process queue + consumer thread (profile: local-mock)
  config/ErrorHandler.kt   # 400 for bad input
  handlers/                # TaskHandler interface + two implementations
  model/Task.kt            # Task, TaskStatus, TaskRequest, TaskMessage
src/test/kotlin/...        # Smoke test against the local-mock profile
```

---

## 5. Why Kotlin + Spring Boot

- **Kotlin** gives null safety, data classes, sealed types, and concise DSLs without leaving the JVM. For a service that mostly maps JSON ↔ domain ↔ message envelopes, the boilerplate savings are significant.
- **Spring Boot** is the industry default for JVM web services: mature autoconfiguration, observability, security, validation. **Spring Cloud AWS** adds idiomatic `@SqsListener` and `SqsTemplate` so the AWS SDK v2 ceremony stays out of business code.
- The JVM is already the dominant runtime in most enterprise estates, which makes ops, monitoring, and team mobility cheaper.

---

## 6. What I would centralise / standardise / abstract (Application Framework team perspective)

If I owned the Application Framework, the goal is to make every feature team's "build a task processor" job a 30-minute exercise — they should think only about *handler logic*, not infra plumbing.

**Centralise**

- **Queue & client configuration** — region, endpoints, credential providers (IRSA on EKS, instance profiles on EC2). Teams must never hand-roll `SqsAsyncClient`.
- **Message envelope schema** — `{ id, type, schemaVersion, traceId, occurredAt, producer, payload }`. Versioned, validated, registered in a schema registry.
- **Retry & DLQ policy** — visibility timeout, `maxReceiveCount`, DLQ alarms. Defaults baked in; teams override only with justification.
- **Observability** — Micrometer → CloudWatch, OpenTelemetry tracing, JSON structured logs with correlation IDs auto-propagated from `traceId`.
- **IAM** — least-privilege role templates per role (producer-only / consumer-only / both).

**Standardise**

- A `@TaskHandler("type")` annotation + dispatcher so a team's only file is `class FooHandler : TaskHandler`.
- Error response format, OpenAPI conventions, health-check contract.
- Idempotency: every message carries an idempotency key; framework de-duplicates with a TTL cache (DynamoDB).
- Testing helpers (Testcontainers + LocalStack module) so integration tests are one annotation.

**Abstract away (in a Spring Boot starter)**

- An internal artifact `task-platform-spring-boot-starter` that pulls the right Spring Cloud AWS version, applies the conventions above, exposes a `TaskHandler` SPI, and wires logging/metrics/tracing automatically.
- A **Terraform module** `modules/task-queue` that produces the queue + DLQ + alarms + IAM policies in one block.
- A **scaffold** (Backstage template / cookiecutter) that drops a new repo with the starter, CI wiring, and IaC ready to go.

**How to roll it out**

- Versioned releases of the starter; deprecation policy with at least one minor warning before removal.
- A **golden path** docs site with copy-pasteable examples and the "if you don't need anything special, do this" path obvious.
- A CI check (custom rule / lint) that fails the build if a service uses raw `SqsAsyncClient` or defines its own envelope.
- Adoption metric on a platform dashboard so the framework team knows where coverage is thin.

---

## 7. Scalability & reliability

**Scales naturally**

- The web tier is **stateless** — every API instance is interchangeable, so we horizontally scale on CPU/RPS behind an ALB.
- SQS **decouples** producer from consumer. Worker instances scale independently — typically on `ApproximateNumberOfMessagesVisible` via autoscaling policies.
- SQS itself is regionally redundant and effectively unlimited in throughput for our scale.

**Reliability**

- Visibility timeout + automatic redelivery handle transient failures.
- After `maxReceiveCount` (3 here) messages flow to **DLQ**; an alarm pages oncall for poison messages.
- The handler is wrapped in a `runCatching` — failures mark the task `FAILED` with the error message, never bring down the consumer.

**Concerns / things I'd improve next**

- **State is in-memory.** A pod restart loses task records. Swap `TaskStore` for **DynamoDB** (single-table, partition by id, TTL on completed records) — gives durability and lets multiple replicas share state.
- **Worker is co-located with the API.** Fine for a take-home, wrong at scale. Split into two deployables sharing the same JAR but with different Spring profiles (`api`, `worker`) and independent autoscaling.
- **No idempotency.** A duplicate POST creates a duplicate task. Add an idempotency key (header) and a short-TTL store.
- **No backpressure on submit.** If SQS is unavailable, submit fails. Add a retry/circuit breaker (Resilience4j) and a 503 path.
- **No batch consumption.** `@SqsListener` can fetch up to 10 messages per poll — enable for throughput-bound workloads.

---

## 8. Security

**What's in place**

- IAM-aware client via the default credential chain — no static keys in code or config.
- LocalStack uses dummy `test/test` credentials, never committed real ones.
- Input validation + 400 for unknown task types.
- SQS server-side encryption is enabled in the Terraform module (`sqs_managed_sse_enabled`).

**Concerns & mitigations**

- **No authentication / authorization on the API.** Add Spring Security with OIDC (Cognito / Auth0 / internal IdP), per-task-type RBAC.
- **No rate limiting.** Add a bucket4j filter or push the limit to API Gateway / WAF.
- **Payload trust.** The handler trusts whatever JSON arrives. Add JSON Schema validation per task type, payload size caps, and reject on unknown fields.
- **Sensitive data in messages.** SQS messages are encrypted at rest with `aws:sqs` keys; for tighter control use a customer-managed KMS key. Treat payloads as PII and keep them out of logs (we already log only IDs and types).
- **DLQ poison messages.** A malformed message could be a probe — DLQ alarms must page, and DLQ contents must be inspectable but not auto-replayed.
- **Supply chain.** Pin dependency versions (we do via the BOM), enable Dependabot/Renovate, scan with `mvn dependency-check`.
- **Network.** In production, SQS endpoint via VPC endpoint (no internet egress); private subnets for workers.
- **Secrets.** Anything sensitive in Spring config goes via AWS Secrets Manager / Parameter Store, not env vars on the pod.

---

## 9. If I had more time

- **Persistent store** (DynamoDB) for tasks; remove the in-memory map.
- **Split deployables** — API and worker as separate Spring profiles / Helm charts.
- **AuthN/AuthZ** — OIDC + per-route scopes.
- **Idempotency keys** + de-dup table.
- **OpenAPI** spec generation (springdoc) and a generated client SDK.
- **Tracing** — OpenTelemetry with SQS message attributes carrying `traceparent`.
- **Integration tests** — Testcontainers + LocalStack module covering the SQS path, not just the in-process one.
- **Graceful shutdown** — drain in-flight messages, stop accepting new ones, finish processing, then exit.
- **Schema registry** for the message envelope; reject messages whose `schemaVersion` we don't support.
- **Metrics dashboards + SLOs** — submit latency, queue depth, processing latency p99, DLQ rate.

---

## 10. Codility / quick-paste notes

- Default profile is `local-mock` — `mvn spring-boot:run` works with **no Docker, no AWS, no env vars**.
- Single Maven module, ~12 small Kotlin files, dependencies kept minimal (Spring Web, Spring Cloud AWS SQS, Jackson Kotlin).
- One smoke test (`TaskFlowTest`) exercises both task types end-to-end against the mock queue.

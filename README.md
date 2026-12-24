# E-commerce Microservices

[![CI](https://github.com/suhailali123/ecommerce-microservices-spring-cloud/actions/workflows/ci.yml/badge.svg)](https://github.com/suhailali123/ecommerce-microservices-spring-cloud/actions/workflows/ci.yml)

A full-stack, event-driven e-commerce platform built with **Spring Boot 4 and Spring Cloud**, a **React + TypeScript** storefront, **Keycloak** (OAuth 2.0 / OIDC) security, **Kafka** messaging, and polyglot persistence (**PostgreSQL** and **MongoDB**). It covers the full order journey: browse products, check out, process payment, and receive a confirmation email, with centralized configuration, service discovery, distributed tracing, and reliability patterns (transactional outbox, idempotent payments, dead-letter topics, circuit breakers).

---

## Table of contents

- [Architecture](#architecture)
- [Tech stack](#tech-stack)
- [Services](#services)
- [Reliability and distributed-systems patterns](#reliability-and-distributed-systems-patterns)
- [Security](#security)
- [Infrastructure (Docker Compose)](#infrastructure-docker-compose)
- [Getting started](#getting-started)
- [Seed data](#seed-data)
- [Front end](#front-end)
- [Try it](#try-it)
- [Testing](#testing)
- [CI](#ci)
- [Troubleshooting](#troubleshooting)
- [What I changed and fixed](#what-i-changed-and-fixed)
- [Known limitations](#known-limitations)
- [Roadmap](#roadmap)
- [Credits](#credits)

---

## Architecture

### System topology

```mermaid
flowchart LR
    UI["React storefront<br/>:5173"] -->|"Bearer JWT"| GW["API Gateway<br/>:8222"]
    KC["Keycloak<br/>:9098"] -. "login (PKCE)" .- UI
    GW -. "validates JWT" .- KC

    GW --> ORD["order-service"]
    GW --> CUS["customer-service<br/>MongoDB"]
    GW --> PRO["product-service<br/>PostgreSQL + Flyway"]

    ORD -->|"Feign + Resilience4j"| CUS
    ORD -->|"Feign + Resilience4j"| PRO
    ORD -->|"REST + Resilience4j"| PAY["payment-service<br/>PostgreSQL"]
    ORD -->|"outbox relay"| K[("Kafka<br/>order-topic")]
    PAY --> K2[("Kafka<br/>payment-topic")]

    K --> NOT["notification-service<br/>MongoDB"]
    K2 --> NOT
    NOT --> MD["MailDev<br/>:1080"]
    K -. "poison pills" .-> DLT[("order-topic.DLT")]

    CFG["Config Server :8888"] -. config .- GW
    EUR["Eureka :8761"] -. discovery .- GW
    ZIP["Zipkin :9411"] -. traces .- GW
```

### Checkout sequence

```mermaid
sequenceDiagram
    actor U as User
    participant R as React app
    participant K as Keycloak
    participant G as API Gateway
    participant O as order-service
    participant C as customer-service
    participant P as product-service
    participant Y as payment-service
    participant Q as Kafka
    participant N as notification-service

    U->>R: Open storefront
    R->>K: Authorization Code + PKCE
    K-->>R: Access token (JWT)
    U->>R: Place order
    R->>G: POST /api/v1/orders (Bearer JWT)
    G->>O: Forward (JWT validated, roles checked)
    O->>C: Verify customer
    O->>P: Purchase products (stock check)
    O->>O: Save order + outbox event (one transaction)
    O->>Y: Create payment (Idempotency-Key: order-{reference})
    Y-->>O: Payment ID
    O-->>R: Order ID
    O-)Q: Outbox relay publishes order event
    Q-)N: Consume (deduplicated)
    N-)U: Confirmation email (MailDev)
```

---

## Tech stack

| Area | Technology |
| --- | --- |
| Backend | Java 17, Spring Boot 4.1.2, Spring Cloud (Config, Eureka, Gateway Server WebMVC, LoadBalancer, OpenFeign) |
| Front end | React, TypeScript, Vite, TanStack Query, React Router, Tailwind CSS, keycloak-js, Vitest |
| Messaging | Apache Kafka (Confluent 7.5) with Zookeeper |
| Databases | PostgreSQL 16 (product, order, payment) with Flyway, MongoDB 7 (customer, notification) |
| Security | Keycloak 24 (OAuth 2.0 / OIDC), JWT resource servers, role-based access (USER / ADMIN) |
| Resilience | Resilience4j (circuit breaker, retry, timeouts) |
| Observability | Micrometer Tracing (Brave), Zipkin |
| Email testing | MailDev, Thymeleaf templates |
| Tooling | Docker Compose, GitHub Actions, pgAdmin, Mongo Express |

---

## Services

| Service | Port | Storage | Responsibility |
| --- | --- | --- | --- |
| config-server | 8888 | native config | Centralized configuration (datasources, Kafka topics, CORS) |
| discovery | 8761 | n/a | Eureka registry |
| gateway | 8222 | n/a | Single entry point: routing, JWT validation, RBAC, CORS, trace propagation |
| customer-service | 8090 | MongoDB | Customer profiles |
| product-service | 8050 | PostgreSQL + Flyway | Product catalog and atomic stock purchase |
| payment-service | 8060 | PostgreSQL | Idempotent payment processing and ledger |
| order-service | see config-server | PostgreSQL | Order orchestration, paginated queries, outbox, circuit breakers |
| notification-service | 8040 | MongoDB | Consumes Kafka events, deduplicates, sends HTML emails |
| frontend | 5173 | n/a | React storefront (browse, cart, checkout) |

---

## Reliability and distributed-systems patterns

1. **Transactional outbox (order-service).** The order and its `outbox_events` row are saved in one `@Transactional` boundary, which removes the PostgreSQL-to-Kafka dual-write problem. A scheduled relay polls `PENDING` rows with `SELECT ... FOR UPDATE SKIP LOCKED` (safe with multiple instances), publishes to `order-topic`, then marks them `PUBLISHED`. Delivery is at-least-once, so consumers must be idempotent.
2. **Payment idempotency (payment-service).** A unique `idempotency_key` constraint plus an `Idempotency-Key` header (`order-{orderReference}`). A repeated request returns the original payment ID, with no double charge and no duplicate event; a different amount for the same key returns HTTP 409.
3. **Poison-pill protection (notification-service).** `ErrorHandlingDeserializer` wrapping `JsonDeserializer`, and a `DefaultErrorHandler` with `DeadLetterPublishingRecoverer` (3 retries, fixed back-off). Malformed messages go to `order-topic.DLT` while the consumer group lag stays at 0.
4. **Consumer deduplication.** The notification consumer ignores events it has already processed.
5. **Resilience4j.** Circuit breakers and retries on calls to customer, product and payment services, with bearer-token relay so downstream services see the original user's JWT.
6. **Stock reservations and compensation (product-service).** Purchases use conditional atomic stock decrements keyed by order reference; matching releases restore stock once, and a database constraint prevents negative quantities.
7. **Notification retries.** MongoDB notification state moves from `RECEIVED` to `SENT` only after email succeeds; failed sends propagate to Kafka retry/DLT handling.

---

## Security

- The React app logs in with **Authorization Code + PKCE** (no passwords in the browser).
- The gateway validates JWTs and enforces roles. Only `POST /api/v1/products` requires `ADMIN`; the other API routes need a valid token.
- Customer, order, payment and product services also validate JWTs. The order service relays the user's token to downstream services.
- The notification service is internal (Kafka consumer only) and has no HTTP auth.
- CORS for `http://localhost:5173` is configured once, at the gateway.
- The realm is imported from `keycloak/ecommerce-realm.json`. **Direct access grants** are enabled for local seeding scripts only. Disable them for any shared environment.

> All credentials in this repository are for local development only.

---

## Infrastructure (Docker Compose)

| Container | Image | Host port | Purpose |
| --- | --- | --- | --- |
| keycloak-ms | keycloak:24.0.1 | 9098 | Identity provider |
| ms_kafka | cp-kafka:7.5.0 | 9092 | Event streaming |
| zookeeper | cp-zookeeper:7.5.0 | 22181 | Kafka coordination |
| ms_pg_sql | postgres:16-alpine | 5432 | Relational databases |
| ms_pgadmin | pgadmin4 | 5050 | PostgreSQL UI |
| ms_mongo_db | mongo:7.0 | 27017 | Customer and notification stores |
| ms_mongo_express | mongo-express | 8081 | MongoDB UI |
| ms_mail_dev | maildev | 1080 (UI), 1025 (SMTP) | Local email testing |
| zipkin | openzipkin/zipkin | 9411 | Tracing UI |

---

## Getting started

**Prerequisites:** JDK 17, Maven, Node.js 20+, Docker and Docker Compose.

```bash
git clone https://github.com/suhailali123/ecommerce-microservices-spring-cloud.git
cd ecommerce-microservices-spring-cloud/services
docker compose up -d
docker compose ps        # all containers should be Up
```

**Create the PostgreSQL databases** (Postgres only creates its default database on first start):

```bash
docker exec ms_pg_sql createdb -U postgres product
docker exec ms_pg_sql createdb -U postgres payment
docker exec ms_pg_sql createdb -U postgres order
```

**Start the Spring services in this order:**
`config-server` → `discovery` → `gateway` → `customer`, `product`, `payment`, `order` → `notification-service`.

Wait until every service shows in Eureka before testing.

| UI | URL |
| --- | --- |
| React storefront | http://localhost:5173 |
| Eureka | http://localhost:8761 |
| Keycloak admin | http://localhost:9098 |
| MailDev inbox | http://localhost:1080 |
| Zipkin | http://localhost:9411 |
| Mongo Express | http://localhost:8081 |
| pgAdmin | http://localhost:5050 |

**Keycloak:** the realm is imported from `keycloak/ecommerce-realm.json`. If you change the realm file after Keycloak has started, re-import it or apply the change in the admin console (the import runs only on first start). Use the test users defined in the realm (`USER` and `ADMIN`), for local development only.

---

## Seed data

The `seed/` folder loads a ready-to-demo catalog.

```powershell
.\seed\run-seed.ps1
```

- Inserts **200 products** across 5 categories (skipped if products already exist).
- Creates **10 customers** through the gateway and saves their IDs to `seed/customer-ids.txt` (git-ignored).
- Needs the stack running and a Keycloak user. It uses direct access grants, for local development only.

---

## Front end

```bash
cd frontend
cp .env.example .env     # set VITE_API_BASE_URL, VITE_KEYCLOAK_URL, VITE_KEYCLOAK_REALM, VITE_KEYCLOAK_CLIENT_ID
npm install
npm run dev              # http://localhost:5173
npm test
npm run build
```

Features: Keycloak login (PKCE), product catalog with search, cart, checkout with clear error handling (400/401/403/503) and duplicate-submit protection, and an admin-only add-product form.

---

## Try it

**In the browser:** open http://localhost:5173 → log in → add products to the cart → place the order.

**With curl:**

```bash
# 1. Get a token (password grant: local testing only)
curl -X POST "http://localhost:9098/realms/<realm>/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password&client_id=<client-id>&username=<username>&password=<password>"

# 2. Place an order through the gateway
curl -X POST "http://localhost:8222/api/v1/orders" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d '{
    "orderReference": "ORD-20261222-001",
    "amount": 149.99,
    "paymentMethod": "CREDIT_CARD",
    "customerId": "<customer-id>",
    "products": [{ "productId": 1, "quantity": 1 }]
  }'
```

**Verify the result:**

- MailDev (http://localhost:1080): order and payment confirmation emails
- Zipkin (http://localhost:9411): cross-service trace for the request
- Mongo Express (http://localhost:8081): saved notification records
- PostgreSQL: `outbox_events` rows move from `PENDING` to `PUBLISHED`; repeating a payment request returns the same payment ID
- Kafka: malformed messages on `order-topic` land in `order-topic.DLT`

---

## Testing

Run each Maven module with `mvn -B verify` from that module directory:

```bash
mvn -B -f services/order/pom.xml verify
mvn -B -f services/payment/pom.xml verify
mvn -B -f services/product/pom.xml verify
mvn -B -f services/notification/pom.xml verify
mvn -B -f services/config-server/pom.xml verify
mvn -B -f services/discovery/pom.xml verify
mvn -B -f services/gateway/pom.xml verify
mvn -B -f services/customer/pom.xml verify
```

The `*IT` integration tests run during `verify` through Maven Failsafe and require Docker; they start disposable PostgreSQL, MongoDB, and Kafka containers. Unit tests use JUnit 5, Mockito, and AssertJ and do not require the application stack. The order suite covers reference idempotency, stock compensation and `REQUIRES_NEW`, outbox publish/retry/retention, and concurrent relay/duplicate-order behavior. Payment covers concurrent idempotency, amount conflicts, and notification publication after commit. Product covers Flyway V1–V4, non-negative stock, atomic purchase/release, and role restrictions. Notification covers retry-safe email state, concurrent deduplication, DLT routing, consumer lag, and the sparse unique index.

---

## CI

`.github/workflows/ci.yml` runs on every push and pull request:

- validates `docker compose config`
- runs `mvn -B verify` for all Maven modules on JDK 17, including Testcontainers integration tests
- installs, tests and builds the React + Vite app on Node 20
- uploads Surefire/Failsafe reports when a backend matrix job fails

---

## Troubleshooting

| Symptom | Likely cause and fix |
| --- | --- |
| `FATAL: database "product" does not exist` | Postgres databases were not created. Run the `createdb` commands in [Getting started](#getting-started). |
| Login loop or `invalid redirect_uri` | Add `http://localhost:5173/*` as a redirect URI and `http://localhost:5173` as a web origin on the Keycloak client. Use a public client with Standard flow on. |
| CORS error in the browser | Restart the gateway so the CORS config loads. |
| `401` on API calls | Token missing or expired, or the issuer URL differs between frontend and gateway config. |
| `503` on checkout | A downstream service (customer, product or payment) is down or its circuit breaker is open. |
| Vite: "Found another Vite dev process" | A dev server is already running. Stop it or use the existing one. |
| Empty catalog | Run `seed/run-seed.ps1`. |
| MongoDB error 13 | Credentials come from Config Server with `authSource=admin`; check the config file. |

---

## What I changed and fixed

- **Upgrade:** moved the project to Spring Boot 4.1.2 on Java 17, with Spring Cloud Config and Eureka integration.
- **Security:** added Keycloak JWT validation at the gateway and every domain service, with role-based access and token relay.
- **Reliability:** added the transactional outbox, payment idempotency, Kafka dead-letter topics, consumer deduplication and Resilience4j.
- **MongoDB authentication (error 13):** bound credentials through Config Server with `authSource=admin`.
- **MailDev SMTP timeouts:** raised connection, read and write timeouts.
- **Zipkin span export:** added `spring-boot-starter-zipkin` and configured sampling and the endpoint.
- **Front end and tooling:** built the React storefront, seed scripts, GitHub Actions CI and these docs.

---

## Known limitations

- Trace context propagation across Kafka producers and consumers has not been verified end to end.
- The order service does not yet have an order state machine.
- The payment service does not use a transactional outbox.
- Order and payment database schemas still rely on Hibernate `ddl-auto` rather than versioned migrations.
- The notification service has no HTTP authentication (it is not exposed through the gateway).
- No "my orders" view in the UI unless a read endpoint is added.

---

## Roadmap

- [x] React front end for order placement
- [x] Transactional outbox for reliable event publishing
- [x] GitHub Actions CI
- [x] Unit and integration tests (JUnit 5, Mockito, Testcontainers) for reliability features
- [ ] End-to-end trace propagation across Kafka
- [ ] Full-stack Docker Compose profile (services and front end)

---

## Credits

Architecture based on a public Spring Cloud tutorial series, then upgraded, debugged and extended by me.
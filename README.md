# E-commerce Microservices (Spring Cloud)

![Build](https://github.com/suhailali123/ecommerce-microservices-spring-cloud/actions/workflows/build.yml/badge.svg)

Event-driven Spring Boot and Spring Cloud microservices for placing orders, processing
payments and sending notifications, secured with Keycloak (OAuth 2.0 / OpenID Connect) and
run locally with Docker Compose.

## Architecture

```
Client → API Gateway (:8222) → Order Service (:8070) ──Kafka (:9092)──► Notification Service (:8040)
                                   │                                         ▲   ├─► MailDev (:1080 UI / :1025 SMTP)
                                   ├─► Customer Service (:8090)              │   └─► MongoDB (:27017, db: notification)
                                   ├─► Product Service (:8050)               │
                                   └─► Payment Service (:8060) ──Kafka───────┘

   Eureka Discovery (:8761) · Config Server (:8888) · Keycloak (:9098) · Zipkin (:9411)
```

![Architecture diagram](docs/architecture.svg)

## Tech stack
- **Runtime:** Java 17, Spring Boot 4.1.2, Spring Cloud (Config, Eureka, Gateway MVC, OpenFeign, LoadBalancer)
- **Security:** Keycloak 24.0.1, Spring Security OAuth2 resource server (JWT)
- **Resilience:** Resilience4j circuit breakers, HTTP timeouts, 503 / Retry-After handling
- **Messaging:** Apache Kafka 7.5 (Confluent) with Zookeeper
- **Databases:** PostgreSQL 16 and MongoDB 7.0; Flyway migrations in the product service
- **Observability and email:** Micrometer Tracing (Brave) + Zipkin, MailDev with HTML email templates
- **Tooling:** Docker Compose, pgAdmin, Mongo Express, GitHub Actions (build)

## Services (Spring Boot, run locally)

| Service | Port | Responsibility |
|---|---|---|
| config-server | 8888 | Serves externalized YAML configuration to the microservices |
| discovery | 8761 | Eureka service registry and instance health tracking |
| gateway | 8222 | Entry point: routing, JWT validation and role rules |
| customer | 8090 | Customer data and addresses |
| product | 8050 | Product catalog, categories and stock (Flyway migrations) |
| payment | 8060 | Payment processing; publishes payment events to `payment-topic` |
| order | 8070 | Creates orders (`POST /api/v1/orders`), calls customer, product and payment, publishes order events to `order-topic` |
| notification | 8040 | Consumes `order-topic` and `payment-topic`, stores notifications in MongoDB, sends emails via MailDev |

## Infrastructure (Docker Compose)

| Container | Image | Host port | Purpose |
|---|---|---|---|
| keycloak-ms | keycloak:24.0.1 | 9098 (→ 8080) | Identity provider; realm imported from `keycloak/ecommerce-realm.json` |
| ms_kafka | cp-kafka:7.5.0 | 9092 | Event streaming |
| zookeeper | cp-zookeeper:7.5.0 | 22181 (→ 2181) | Kafka coordination |
| ms_pg_sql | postgres:16-alpine | 5432 | Relational database |
| ms_pgadmin | pgadmin4 | 5050 (→ 80) | PostgreSQL admin UI |
| ms_mongo_db | mongo:7.0 | 27017 | Notification store |
| ms_mongo_express | mongo-express | 8081 | MongoDB admin UI |
| ms_mail_dev | maildev | 1080 (UI), 1025 (SMTP) | Local email testing |
| zipkin | openzipkin/zipkin | 9411 | Distributed tracing UI |

## Getting started

**Prerequisites:** JDK 17, Maven, Docker and Docker Compose

```bash
git clone https://github.com/suhailali123/ecommerce-microservices-spring-cloud.git
cd ecommerce-microservices-spring-cloud
docker compose up -d
docker compose ps        # all containers should be Up
```

Keycloak takes about 45 seconds to start and import the realm. Then start the Spring services,
each from its folder under `services/` with `./mvnw spring-boot:run`, in this order:
config-server → discovery → gateway → customer, product, payment, order → notification.

| UI | URL |
|---|---|
| React storefront | http://localhost:5173 |
| Eureka dashboard | http://localhost:8761 |
| Keycloak admin | http://localhost:9098 |
| MailDev inbox | http://localhost:1080 |
| Zipkin | http://localhost:9411 |
| Mongo Express | http://localhost:8081 |
| pgAdmin | http://localhost:5050 |

## Front end

The React + TypeScript storefront calls the API Gateway at `http://localhost:8222`.
Run it from the repository root:

```powershell
cd frontend
Copy-Item .env.example .env
npm install
npm run dev
```

Open http://localhost:5173 and sign in through Keycloak. The realm client is
`ecommerce-client`; the local `testuser` can browse and place orders, while
`adminuser` can also create products. Checkout requires an existing customer ID.
The backend order request field is `reference`; the UI generates a unique reference.
Customer profiles and order history are looked up by customer ID because the backend
does not currently associate Keycloak users with customer records.

To apply the local redirect URI and web-origin settings, re-import
`keycloak/ecommerce-realm.json` (or update the `ecommerce-client` settings in Keycloak)
for an existing realm. `npm test` runs the frontend unit and request-mocking tests.

All credentials in this project are for local development only. Change them for any shared environment.

## Security

The `ecommerce` realm is imported on startup from `keycloak/ecommerce-realm.json`. Keycloak runs in
dev mode with an in-memory database, so changes made in its admin console are lost when the
container is recreated; edit the realm file instead.

| User | Password | Roles |
|---|---|---|
| testuser | Test@12345 | user |
| adminuser | Admin@12345 | user, admin |

- **Gateway:** validates the JWT against `http://localhost:9098/realms/ecommerce` and maps realm roles
  to `ROLE_USER` / `ROLE_ADMIN`. `POST /api/v1/products/**` requires `ADMIN`; everything else under
  `/api/v1/**` requires `USER` or `ADMIN`.
- **Customer, product, payment and order services:** each validates the JWT itself as an OAuth2
  resource server, so calling them directly without a token returns `401`.
- **Service-to-service calls:** the order service calls customer, product and payment directly on
  their own ports and forwards the caller's bearer token (a Feign interceptor and a `RestTemplate`
  interceptor).

Verified behaviour:

| Request | Result |
|---|---|
| Gateway, no token | 401 |
| Gateway, `testuser` token, `GET /api/v1/products` | 200 |
| Gateway, `testuser` token, `POST /api/v1/products` | 403 |
| Gateway, tampered token | 401 |
| Product, order or customer service called directly without a token | 401 |
| Place an order with a `testuser` token | 200 |
## Resilience

Calls from the order service to the customer, product and payment services use Resilience4j,
configured in `order-service.yml`:

| Call | Timeouts | Circuit breaker | Retry |
|---|---|---|---|
| Customer lookup (read) | 2 s connect, 5 s read | yes | up to 3 attempts with backoff |
| Product purchase (changes stock) | 2 s connect, 5 s read | yes | none, not idempotent |
| Payment request (moves money) | 2 s connect, 5 s read | yes | none, not idempotent |

- A breaker opens when at least half of the last 10 calls fail (minimum 5 calls). It stays open for
  10 seconds, then lets 3 test calls through.
- Only network errors and 5xx answers count as failures; 4xx answers (for example insufficient stock)
  pass through with their own status.
- When a dependency is down, the order service returns `503 Service Unavailable` with a
  `Retry-After` header instead of a 500.
- Calls run on the request thread, so the caller's token relay keeps working.

Verified behaviour: with the product service stopped, orders return 503 and the breaker opens;
after it restarts, orders succeed again within about 15 seconds; ordering a product with no stock
returns 400.
## Query Performance Optimization

To prevent full table scans and unbounded memory loads as order volume grows, `order-service` uses Spring Data JPA pagination (`Pageable`, default page size `20`) and PostgreSQL B-tree indexes on `customer_id`, `reference`, and `created_date`.

### Benchmark (`100,000+` rows in `customer_order`)

Measured via PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` for customer order history (`WHERE customer_id = 'cust-42' ORDER BY created_date DESC LIMIT 20`):

| Metric | Before (Unindexed Seq Scan) | After (`idx_customer_order_customer_id` + Pagination) | Change |
| :--- | :--- | :--- | :--- |
| **Execution Time** | `13.724 ms` | `0.304 ms` | **45× faster (-97.8%)** |
| **Access Plan** | `Seq Scan` (`100,015` rows filtered out) | `Bitmap Index Scan` + `Bitmap Heap Scan` | Eliminated full scan |
| **Shared Buffer Hits** | `1,093` blocks | `22` blocks | **-98.0% block reads** |

## Try it

1. Get a token (the password grant is used here for local testing only):
   ```bash
   TOKEN=$(curl -s -X POST "http://localhost:9098/realms/ecommerce/protocol/openid-connect/token" \
     -d "grant_type=password" -d "client_id=ecommerce-client" \
     -d "username=testuser" -d "password=Test@12345" | jq -r .access_token)
   ```
2. List products and pick an ID (for example 152):
   ```bash
   curl -H "Authorization: Bearer $TOKEN" http://localhost:8222/api/v1/products
   ```
3. Create a customer through `/api/v1/customers`, or reuse an existing customer ID, then place an order:
   ```bash
   curl -X POST "http://localhost:8222/api/v1/orders" \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" \
     -d '{
       "reference": "ORD-20261128-001",
       "amount": 149.99,
       "paymentMethod": "CREDIT_CARD",
       "customerId": "YOUR_CUSTOMER_ID",
       "products": [{ "productId": 152, "quantity": 1 }]
     }'
   ```
4. Verify the result:
   - the notification service logs show `order-topic` and `payment-topic` consumption
   - Mongo Express (`notification` database) shows the saved notification records
   - MailDev shows the Order Confirmation and Payment Confirmation emails
5. Open Zipkin, select a service and click **Run Query** to inspect traces.

## Screenshots

**Eureka: all services registered**

![Eureka dashboard](docs/screenshots/01-eureka-dashboard.png)

**Order confirmation email (MailDev)**

![Order confirmation email](docs/screenshots/02-order-confirmation-email.png)

**Payment confirmation email (MailDev)**

![Payment confirmation email](docs/screenshots/03-payment-confirmation-email.png)

**Notifications stored in MongoDB**

![Notifications in MongoDB](docs/screenshots/04-mongo-notifications.png)

## What I changed and fixed
- **Stack:** built on Java 17 and Spring Boot 4.1.2 with Spring Cloud Config and Eureka.
- **MongoDB authentication (error 13, `credential=null`):** bound the credentials through Config Server with `authSource=admin`, so inserts are authenticated.
- **MailDev SMTP timeouts:** raised connection, read and write timeouts so concurrent order and payment emails no longer fail.
- **Zipkin span export:** added `spring-boot-starter-zipkin` and configured sampling and the endpoint (`http://localhost:9411/api/v2/spans`) so spans appear in Zipkin.
- **Build fix found by CI:** removed two BOM artifacts that were declared as dependencies and failed to resolve in a clean build.
- **Security:** added Keycloak with a realm import, JWT validation and role rules at the gateway, JWT validation in four services, and token relay for service-to-service calls.

These changes were made before the first commit, apart from the build fix and the security work.

## Known limitations
- Role rules are enforced at the gateway only; the downstream services accept any valid token.
- The token relay works for synchronous calls made while handling a request. Work triggered by Kafka events carries no user token, and the notification service does not validate tokens (it exposes no business API).
- Keycloak runs in dev mode, and the test users and passwords are for local use.
- Trace context is not yet propagated across every HTTP client and Kafka producer/consumer.
- Tests are limited to context-load checks so far.
- If payment fails after the product purchase succeeded, the stock is not restored (compensation is planned).
- Purchase and payment calls are never retried because they are not idempotent.

## Roadmap
- Service-account tokens (client credentials) for calls that are not made on behalf of a user
- Role rules in the downstream services
- Transactional outbox pattern for reliable event publishing
- Unit and integration tests (JUnit 5, Mockito, Testcontainers)
- [x] React front end for order placement
- Compensation: restore stock when payment fails
- Idempotency keys for order, purchase and payment requests
- Kafka retries with a dead-letter topic and duplicate-safe notifications
## Credits
Architecture based on a public Spring Cloud tutorial series, then upgraded, debugged and extended by me.
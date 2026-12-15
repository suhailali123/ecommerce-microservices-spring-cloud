# E-commerce Microservices (Spring Cloud)

![Build](https://github.com/suhailali123/ecommerce-microservices-spring-cloud/actions/workflows/build.yml/badge.svg)

Event-driven Spring Boot and Spring Cloud microservices for placing orders, processing
payments and sending notifications, secured with Keycloak (OAuth 2.0 / OpenID Connect) and
run locally with Docker Compose.

## Architecture

```
React + TypeScript (:5173) ──Keycloak JWT──► API Gateway (:8222)
                                                  ├──► Customer (:8090) ──► MongoDB (:27017, db: customer)
                                                  ├──► Product (:8050) ───► PostgreSQL (:5432, db: product)
                                                  ├──► Order (:8070) ─────► PostgreSQL (:5432, db: order)
                                                  │                         calls Customer, Product, Payment
                                                  │       └──Kafka (:9092)──► Notification (:8040)
                                                  │                                  ├─► MailDev (:1080 UI / :1025 SMTP)
                                                  │                                  └─► MongoDB (:27017, db: notification)
                                                  └──► Payment (:8060) ───► PostgreSQL (:5432, db: payment)
                                                           └──Kafka (:9092)──► Notification

   Eureka Discovery (:8761) · Config Server (:8888) · Keycloak (:9098) · Zipkin (:9411)
```

![Architecture diagram](docs/architecture.svg)

## Tech stack
- **Runtime:** Java 17, Spring Boot 4.1.2, Spring Cloud (Config, Eureka, Gateway MVC, OpenFeign, LoadBalancer)
- **Front end:** React, TypeScript, Vite, Tailwind CSS, TanStack Query, React Router, keycloak-js
- **Front-end tests:** Vitest, Testing Library, MSW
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
| customer | 8090 | Customer data and addresses (MongoDB) |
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
| ms_mongo_db | mongo:7.0 | 27017 | Customer and notification stores |
| ms_mongo_express | mongo-express | 8081 | MongoDB admin UI |
| ms_mail_dev | maildev | 1080 (UI), 1025 (SMTP) | Local email testing |
| zipkin | openzipkin/zipkin | 9411 | Distributed tracing UI |

## Getting started

**Prerequisites:** JDK 17, Maven, Docker and Docker Compose, Node.js and npm

```bash
git clone https://github.com/suhailali123/ecommerce-microservices-spring-cloud.git
cd ecommerce-microservices-spring-cloud
docker compose up -d
docker compose ps        # all containers should be Up
```

PostgreSQL does not create the application databases automatically. Before starting the services,
create the three PostgreSQL databases used by the configuration:

```bash
docker exec ms_pg_sql psql -U postgres -c "CREATE DATABASE product;"
docker exec ms_pg_sql psql -U postgres -c "CREATE DATABASE payment;"
docker exec ms_pg_sql psql -U postgres -c 'CREATE DATABASE "order";'
```

There is no PostgreSQL initialization script in the repository. The customer service uses MongoDB
with database `customer`; it does not use a PostgreSQL `customer` database. The product service
creates its tables through Flyway after the `product` database exists.

Keycloak takes about 45 seconds to start and import the realm. Start the Spring services, each from
its folder under `services/` with `./mvnw spring-boot:run`, in this order: config-server, discovery,
gateway, customer, product, payment, order, then notification. Wait for the config server and
discovery service before starting their clients.

Start the front end after the services are available:

```powershell
cd frontend
Copy-Item .env.example .env
npm install
npm run dev
```

| UI | URL |
|---|---|
| React storefront (Vite) | http://localhost:5173 |
| Eureka dashboard | http://localhost:8761 |
| Keycloak admin | http://localhost:9098 |
| MailDev inbox | http://localhost:1080 |
| Zipkin | http://localhost:9411 |
| Mongo Express | http://localhost:8081 |
| pgAdmin | http://localhost:5050 |

## Front end

The React + TypeScript storefront calls the API Gateway at `http://localhost:8222` and uses
Keycloak for sign-in.

```powershell
cd frontend
Copy-Item .env.example .env
npm install
npm run dev
```

Open http://localhost:5173. Features include Keycloak login/logout, searchable product catalog,
cart quantity editing and removal, checkout, customer lookup by ID, paginated order history by
customer ID, and an ADMIN-only add-product form. The cart is stored in the browser's session
storage. Checkout requires an existing customer ID; the UI generates the order `reference`.
Product creation requires an existing category ID because there is no category-list endpoint.

The local Vite configuration is in `frontend/.env.example`:

| Variable | Purpose |
|---|---|
| `VITE_API_BASE_URL` | API Gateway base URL |
| `VITE_KEYCLOAK_URL` | Keycloak base URL |
| `VITE_KEYCLOAK_REALM` | Keycloak realm |
| `VITE_KEYCLOAK_CLIENT_ID` | Keycloak public client |

Main source folders: `src/api` (gateway client and errors), `src/auth` (Keycloak and route guards),
`src/cart` (session cart), `src/components` (shared UI), `src/pages` (screens),
`src/test` (test setup and request handlers), and `src/types` (API types).

Run the frontend tests and production build from `frontend/`:

```powershell
npm test
npm run build
```

The Keycloak client redirect URI and web origin are configured for localhost in
`keycloak/ecommerce-realm.json`. Re-import the realm or update the client settings in Keycloak
if an existing realm does not have those values.

## Seed data

The scripts in `seed/` add 200 realistic products across five categories and create 10 customers.
Run them after the Postgres container, Keycloak, the product and customer services, and the API
Gateway are available; the product service must have run its Flyway migrations first.
The customer script accepts the Keycloak username and a `SecureString` password; it prints each
created ID and saves them to the Git-ignored `seed/customer-ids.txt`.

From the repository root in PowerShell:

```powershell
$password = Read-Host 'Keycloak password' -AsSecureString
.\seed\run-seed.ps1 -Username 'your-username' -Password $password
```

The product SQL replaces only the four known V2 starter products on a fresh migrated database,
skips the completed catalog on later runs, and refuses to overwrite other existing product data.
If Keycloak imported the realm before Direct Access Grants was enabled for `ecommerce-client`,
enable that setting in Keycloak or re-import `keycloak/ecommerce-realm.json`.

To reset the product catalog and sequences before reseeding:

```powershell
docker exec ms_pg_sql psql -U postgres -d product -c "TRUNCATE TABLE product, category CASCADE; ALTER SEQUENCE product_seq RESTART WITH 1; ALTER SEQUENCE category_seq RESTART WITH 1;"
```

To remove seeded customer documents, connect to MongoDB's `customer` database and run
`db.customer.deleteMany({})`. See [`seed/README.md`](seed/README.md) for standalone script usage
and reset details.

## Security

The `ecommerce` realm is imported on startup from `keycloak/ecommerce-realm.json`. The browser
client uses OpenID Connect Authorization Code flow with PKCE (`S256`); the realm defines `USER`
and `ADMIN` roles. Keycloak runs in dev mode with an in-memory database, so changes made in its
admin console are lost when the container is recreated; edit the realm file instead.

- **Gateway:** validates JWTs against `http://localhost:9098/realms/ecommerce` and maps realm roles
  to `ROLE_USER` / `ROLE_ADMIN`. Requests under `/api/v1/**` require `USER` or `ADMIN`, while
  `POST /api/v1/products/**` specifically requires `ADMIN`.
- **Downstream services:** customer, product, payment and order independently validate JWTs as
  OAuth2 resource servers. They require an authenticated token but do not apply the gateway's
  role rules.
- **Token relay:** synchronous order-service calls to customer, product and payment forward the
  caller's bearer token.
- **CORS:** the gateway allows the configured front-end origin (default
  `http://localhost:5173`), methods `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS`, and headers
  `Authorization`, `Content-Type`, and `Accept`. It exposes `Retry-After`.

The realm file contains local development users and settings. Do not reuse local credentials in a
shared environment.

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

**Browser flow:** open http://localhost:5173, sign in through Keycloak, search the catalog, add a
product to the cart, and continue to checkout. Enter an existing customer ID (for example, one in
`seed/customer-ids.txt`) and place the order. Check MailDev at http://localhost:1080 for the
confirmation emails, then open Zipkin at http://localhost:9411 and query the available traces.

**API flow (curl):** the browser uses Authorization Code + PKCE. For local command-line testing,
the Keycloak client also allows the password grant; enter credentials locally rather than putting
them in the README or command history:

```bash
read -r -p "Keycloak username: " KEYCLOAK_USERNAME
read -r -s -p "Keycloak password: " KEYCLOAK_PASSWORD
printf '\n'
TOKEN=$(curl -sS -X POST "http://localhost:9098/realms/ecommerce/protocol/openid-connect/token" \
  --data-urlencode "grant_type=password" \
  --data-urlencode "client_id=ecommerce-client" \
  --data-urlencode "username=$KEYCLOAK_USERNAME" \
  --data-urlencode "password=$KEYCLOAK_PASSWORD" | jq -r .access_token)
unset KEYCLOAK_PASSWORD
```

List products and choose an ID, then place an order with a real customer ID:

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8222/api/v1/products

curl -X POST "http://localhost:8222/api/v1/orders" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "reference": "ORD-LOCAL-001",
    "amount": 25.99,
    "paymentMethod": "CREDIT_CARD",
    "customerId": "YOUR_CUSTOMER_ID",
    "products": [{ "productId": YOUR_PRODUCT_ID, "quantity": 1 }]
  }'
```

The backend recalculates the order total using current product prices. The notification service
consumes the order and payment events, stores notification records in MongoDB, and sends emails
through MailDev. Zipkin displays the traces that were exported for the request and event processing.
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
- **Resilience:** added Resilience4j circuit breakers, timeouts, customer-lookup retries, and clear `503` / `Retry-After` handling for failed downstream calls.
- **React storefront:** added the Vite/TypeScript client with Keycloak login, catalog search, cart, checkout, customer/order lookup, and ADMIN-only product creation.
- **Local seed data:** added SQL and PowerShell scripts for 200 products and 10 customers, with customer IDs saved locally.

The baseline stack, MongoDB, MailDev, and Zipkin work predates the first commit. The CI build fix,
security and resilience work, front end, and seed scripts were added later.

## Known limitations
- Role rules are enforced at the gateway only; the downstream services accept any valid token.
- The token relay works for synchronous calls made while handling a request. Work triggered by Kafka events carries no user token, and the notification service does not validate tokens (it exposes no business API).
- Keycloak runs in dev mode with an in-memory database; the imported realm and local users are for development, not shared environments.
- Trace context is not yet propagated across every HTTP client and Kafka producer/consumer.
- Backend tests are context-load checks; the front end has Vitest unit and request-mocking tests.
- Customer profiles and order history are looked up by customer ID. Although `GET /api/v1/orders` supports filtering by customer ID, the backend does not associate customer IDs with Keycloak users, so there is no automatic “my orders” lookup.
- Product creation requires an existing category ID; there is no category-list endpoint for the front end to populate the form.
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
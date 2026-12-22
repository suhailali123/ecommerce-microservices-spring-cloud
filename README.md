# Full-Stack Event-Driven E-Commerce Microservices Platform

A production-structured, polyglot microservices e-commerce platform built with **Spring Boot 4.1.2**, **Spring Cloud (Config, Eureka, Gateway)**, **React + Vite (TypeScript)**, **Keycloak 24 OAuth2/OIDC**, **Apache Kafka**, **PostgreSQL 16**, **MongoDB 7**, **MailDev**, and **Zipkin**.

---

## Architecture Views

### View 1: High-Level System & Polyglot Persistence Topology
```mermaid
flowchart TD
    Browser([React + Vite Storefront :5173]) -->|OIDC / PKCE Login| KC[(Keycloak 24 :9098)]
    Browser -->|REST + Bearer JWT| GW[API Gateway :8222]

    GW -.->|Fetch Config| CFG[Config Server :8888]
    GW -.->|Service Discovery| EUR[Eureka Server :8761]

    GW -->|/api/v1/products| PROD[Product Service :8050]
    GW -->|/api/v1/customers| CUST[Customer Service :8090]
    GW -->|/api/v1/orders| ORD[Order Service :8070]
    GW -->|/api/v1/payments| PAY[Payment Service :8060]

    PROD -->|Flyway + JPA| PG[(PostgreSQL 16 :5432)]
    ORD -->|JPA| PG
    PAY -->|JPA| PG
    CUST -->|Document Store| MONGO[(MongoDB 7 :27017)]

    ORD -->|OrderConfirmation| KAFKA[(Apache Kafka :9092)]
    PAY -->|PaymentConfirmation| KAFKA
    KAFKA --> NOTIF[Notification Service :8040]
    NOTIF -->|Audit Log| MONGO
    NOTIF -->|SMTP HTML Emails| MAIL[MailDev :1080 / :1025]

    GW & PROD & CUST & ORD & PAY & NOTIF -.->|Distributed Traces| ZIP[Zipkin :9411]
```

---

### View 2: End-to-End Order Checkout & Event Sequence Flow
```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as React Frontend (:5173)
    participant KC as Keycloak (:9098)
    participant GW as API Gateway (:8222)
    participant Ord as Order Service
    participant Cust as Customer Service
    participant Prod as Product Service
    participant Pay as Payment Service
    participant Kafka as Kafka (:9092)
    participant Notif as Notification Service
    participant Mail as MailDev (:1080)

    User->>UI: Click Sign In
    UI->>KC: Authorization Code + PKCE Flow
    KC-->>UI: Access Token (JWT with USER/ADMIN roles)

    User->>UI: Submit Cart Checkout (customerId, items, paymentMethod)
    UI->>GW: POST /api/v1/orders (Bearer JWT)
    GW->>GW: Validate JWT & Enforce RBAC + CORS
    GW->>Ord: Route Request

    Ord->>Cust: GET /api/v1/customers/{customerId}
    Cust-->>Ord: Customer Profile Verified

    Ord->>Prod: POST /api/v1/products/purchase
    Prod->>Prod: Validate & Deduct Stock (PostgreSQL)
    Prod-->>Ord: Purchased Items & Pricing

    Ord->>Ord: Persist Order & OrderLines (PostgreSQL)
    Ord->>Pay: POST /api/v1/payments
    Pay->>Pay: Record Payment (PostgreSQL)
    Pay->>Kafka: Publish PaymentConfirmationEvent
    Pay-->>Ord: Payment ID

    Ord->>Kafka: Publish OrderConfirmationEvent
    Ord-->>User: 200 OK (Order ID)

    par Asynchronous Notifications
        Kafka->>Notif: Consume PaymentConfirmationEvent
        Notif->>Mail: Send Payment Receipt Email
    and
        Kafka->>Notif: Consume OrderConfirmationEvent
        Notif->>Mail: Send Order Confirmation Email
    end
```

---

### View 3: Infrastructure & Port Mapping View
```mermaid
graph LR
    subgraph Client_Edge["Client & Edge Layer"]
        FE["React + Vite (:5173)"]
        GW["Spring Cloud Gateway (:8222)"]
    end

    subgraph Control_Plane["Spring Cloud Control Plane"]
        CFG["Config Server (:8888)"]
        EUR["Eureka Discovery (:8761)"]
    end

    subgraph Core_Services["Domain Microservices"]
        PS["Product Service"]
        CS["Customer Service"]
        OS["Order Service"]
        PAYS["Payment Service"]
        NS["Notification Service (:8040)"]
    end

    subgraph Infra_Docker["Docker Compose Infrastructure"]
        PG["PostgreSQL 16 (:5432)<br/>DBs: product, order, payment"]
        MG["MongoDB 7 (:27017)<br/>DBs: customer, notification"]
        KF["Kafka (:9092) + Zookeeper (:22181)"]
        KC["Keycloak 24 (:9098)"]
        ZP["Zipkin (:9411)"]
        MD["MailDev UI (:1080) / SMTP (:1025)"]
    end

    FE --> GW
    GW --> CFG & EUR
    GW --> PS & CS & OS & PAYS
    PS & OS & PAYS --> PG
    CS & NS --> MG
    OS & PAYS & NS --> KF
    NS --> MD
    FE & GW --> KC
    GW & PS & CS & OS & PAYS & NS --> ZP
```

---

## Tech Stack Summary

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 17, Spring Boot `4.1.2`, Spring Cloud (`2025.x`), Spring Data JPA, Spring Data MongoDB, Flyway |
| **Frontend** | React, TypeScript, Vite, TanStack Query, `keycloak-js` (PKCE) |
| **Security** | Keycloak 24 (OIDC / OAuth2 Resource Server, RBAC `USER` & `ADMIN` roles, CORS) |
| **Messaging** | Apache Kafka (`spring-kafka`), JSON event serialization |
| **Datastores** | PostgreSQL 16 (`product`, `order`, `payment`), MongoDB 7 (`customer`, `notification`) |
| **Observability & DevOps** | Zipkin Distributed Tracing, MailDev SMTP Sandbox, Docker Compose, GitHub Actions CI |

---

## Quick Start Guide

### 1. Start Docker Infrastructure
```bash
docker compose up -d
```

### 2. Initialize PostgreSQL Databases (First Run)
```bash
docker exec -i ms_pg_sql psql -U postgres -c 'CREATE DATABASE product;'
docker exec -i ms_pg_sql psql -U postgres -c 'CREATE DATABASE "order";'
docker exec -i ms_pg_sql psql -U postgres -c 'CREATE DATABASE payment;'
```

### 3. Start Microservices (in Startup Order)
1. `config-server` (`http://localhost:8888`)
2. `discovery-server` (`http://localhost:8761`)
3. `gateway`, `product`, `customer`, `order`, `payment`, `notification`

### 4. Start the React Storefront
```bash
cd frontend
npm install
npm run dev
```
Open **`http://localhost:5173`**, sign in via Keycloak (`http://localhost:9098`), and inspect emails at **`http://localhost:1080`** and traces at **`http://localhost:9411`**.

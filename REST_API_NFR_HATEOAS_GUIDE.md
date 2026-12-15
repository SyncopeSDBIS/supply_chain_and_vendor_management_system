# TRIDENT Supply Chain ERP — Ghid Arhitectural: REST API, Cerințe Nonfuncționale (NFR) & Spring Data REST HATEOAS Explorer (Richardson Level 3)

Acest document prezintă arhitectura tehnică reală a sistemului **TRIDENT — Supply Chain & Procure-to-Pay ERP** ([Spring Boot 3.3.5](https://spring.io/projects/spring-boot), Java 21, [PostgreSQL 16](https://www.postgresql.org/docs/16/), [RabbitMQ](https://www.rabbitmq.com/docs), [React/Vite Frontend](https://github.com/SyncopeSDBIS/trident_p2p__supply_chain_and_vendor_management_system)).

### Cuprins Rapid
- [1. Arhitectura REST API Enterprise](#1-arhitectura-rest-api-enterprise)
  - [1.1 Traseul complet al unui Request HTTP](#11-traseul-complet-al-unui-request-http)
  - [1.2 Concepte cheie REST (cu link-uri către standarde & cod)](#12-concepte-cheie-și-de-ce-sunt-valoroase-în-producție)
  - [1.3 Blueprint Arhitectural REST — Cele 5 Straturi](#13-blueprint-arhitectural-rest--cele-5-straturi-de-expunere-coexistente)
  - [1.4 Catalog Complet al Controllerelor REST (23 Controllere)](#14-catalog-complet-al-controllerelor-rest-23-controllere)
  - [1.5 Contracte, Payload Blueprints & Matrice HTTP](#15-contracte--blueprints-de-payload-standardizate)
- [2. Spring Data REST & HATEOAS Explorer (Richardson Level 3)](#2-spring-data-rest--hateoas-explorer-richardson-level-3)
- [3. Cerințe Nonfuncționale (NFR — ISO/IEC 25010)](#3-cerințe-nonfuncționale-nfr--isoiec-25010)

---

## 1. Arhitectura REST API Enterprise

Backend-ul urmează modelul [Modular Monolith](https://www.kamilgrzybek.com/blog/posts/modular-monolith-primer) (verificat automat cu [Spring Modulith](https://docs.spring.io/spring-modulith/reference/) — [SpringModulithTest.java](src/test/java/ro/uaic/feaa/sdbis/supplychain/architecture/SpringModulithTest.java) și [ArchUnit](https://www.archunit.org/)), cu 3 bounded contexts de business (`comenzi`, `facturi`, `calitate`), modulul de securitate (`securitate`), shared kernel (`shared`) și rădăcina de compoziție (`infrastructure`).

### 1.1 Traseul complet al unui Request HTTP

Fiecare apel API traversează un pipeline strict ordonat înainte de a ajunge în logica de domeniu:

```mermaid
flowchart LR
    Client["Client SPA / API Consumer"] --> F1["1. RequestCorrelationFilter<br/>(X-Request-Id + SLF4J MDC)"]
    F1 --> F2["2. RateLimitingFilter<br/>(300/min API | 15/min Auth)"]
    F2 --> F3["3. RbacSecurityFilter<br/>(JWT HS256 + Revoked Check)"]
    F3 --> Ctrl["4. REST Controller V1<br/>(@Valid, @PreAuthorize, ETag)"]
    Ctrl --> App["5. Application / Query Service<br/>(CQRS, TransactionTemplate)"]
    App --> Dom["6. Domain Aggregate (DDD)<br/>(Invarianti, SoD, State Machine)"]
    Dom --> DB[("PostgreSQL 16<br/>Flyway V1..V26")]
    App -.->|"Eroare"| GEH["GlobalExceptionHandler<br/>(RFC 7807 ProblemDetail + requestId)"]
    GEH -.-> Client
```

### 1.2 Concepte cheie (și de ce sunt valoroase în producție)

| Concept (Standard Oficial) | Implementare în proiect | Ce face concret & de ce contează |
|---|---|---|
| **[RFC 7807 `ProblemDetail`](https://datatracker.ietf.org/doc/html/rfc7807)** | [GlobalExceptionHandler.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/GlobalExceptionHandler.java) | Toate excepțiile întorc un contract standardizat (`type`, `title`, `status`, `detail`, `fieldErrors`, `timestamp`, `requestId`). Frontend-ul afișează erorile pe câmpuri fără cod hardcodat, iar `requestId` permite găsirea instantanee a stack-trace-ului în log-uri. |
| **[HTTP `ETag` & `If-Match` (RFC 9110)](https://datatracker.ietf.org/doc/html/rfc9110#section-8.8.3)** | [ETagUtils.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/util/ETagUtils.java), [ComandaV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/comenzi/presentation/v1/ComandaV1Ctrl.java), [FacturaV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/FacturaV1Ctrl.java), [CalitateV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/calitate/presentation/v1/CalitateV1Ctrl.java) | Fiecare `GET /{id}` trimite versiunea agregatului (`@Version`) în header-ul `ETag: "3"`. La `PATCH`/`PUT`/`DELETE`, dacă un alt utilizator a modificat resursa între timp, serverul răspunde cu **`412 Precondition Failed`** (previne *Lost Update* fără lock-uri lungi în DB). |
| **[Content Negotiation (RFC 9110)](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Content_negotiation)** | [application.properties](src/main/resources/application.properties) | Același endpoint poate răspunde în `application/json` sau `application/xml` pe baza header-ului `Accept` sau a parametrului `?format=xml`, facilitând integrarea cu sisteme ERP/EDI externe (SAP, e-Factura). |
| **[Idempotency Keys](https://docs.stripe.com/api/idempotent_requests)** | [StripePaymentsV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/StripePaymentsV1Ctrl.java), [InboxEventEntity.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/InboxEventEntity.java) | Fiecare `PaymentIntent.create` trimite cheia deterministă `pi-elements-{ordinId}-{version}`. Dacă rețeaua cade și clientul retrimite cererea, Stripe NU taxează de două ori; tabela `shared_inbox_events` garantează procesarea unică a webhook-urilor. |
| **[Segregation of Duties (Four-Eyes Principle)](https://en.wikipedia.org/wiki/Separation_of_duties)** | [OrdinPlata.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/domain/OrdinPlata.java), [FacturaApplicationService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/application/FacturaApplicationService.java) | Creatorul unui Ordin de Plată **nu îl poate aproba sau transmite** singur la bancă — verificarea se face pe identitatea criptografică din JWT (`creatDe != aprobator`), cu pragul de `10.000 EUR` convertit real în moneda ordinului prin cursul BNR/ECB. |
| **[Multi-Currency Live FX Engine (BNR XML & ECB)](https://curs.bnr.ro/nbrfxrates.xml)** | [ExchangeRateService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/fx/ExchangeRateService.java), [FxRatesV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/FxRatesV1Ctrl.java), [V26__fx_rates_table.sql](src/main/resources/db/migration/V26__fx_rates_table.sql) | Preia live cursul oficial XML al BNR (`curs.bnr.ro/nbrfxrates.xml`), face failover automat pe [ECB / Frankfurter](https://frankfurter.dev/), persistă istoricul zilnic în PostgreSQL (`fx_rates`) și îl folosește în 3-Way Match, Dashboard și praguri financiare. |

### 1.3 Blueprint Arhitectural REST — Cele 5 Straturi de Expunere Coexistente

Proiectul expune **23 de controllere REST (~228 de endpoint-uri)** plus colecțiile **Spring Data REST**, organizate într-un **REST Architecture Blueprint** clar pe 5 straturi complementare ([Strangler Fig Pattern](https://martinfowler.com/bliki/StranglerFigApplication.html) + [CQRS](https://martinfowler.com/bliki/CQRS.html) — toate delegă către aceleași `ApplicationService` / `QueryService`):

```mermaid
flowchart TD
    subgraph Clients["Consumatori API"]
        SPA["React / Vite ERP SPA"]
        EDI["Parteneri EDI / XML Clients"]
        Stripe["Stripe Cloud Webhooks"]
        Ops["Prometheus / DevOps / Auditors"]
    end

    subgraph Edge["Edge & Cross-Cutting Pipeline"]
        Corr["RequestCorrelationFilter<br/>(X-Request-Id + MDC)"]
        RL["RateLimitingFilter<br/>(300/min API · 15/min Auth)"]
        Sec["SecurityConfig + RbacSecurityFilter<br/>(Zero-Trust JWT HS256 + CORS + Headers)"]
        Corr --> RL --> Sec
    end

    subgraph RestTiers["REST API Blueprint — 5 Straturi"]
        T1["1. Canonical REST v1 (/api/v1/**)<br/>Resurse pure, ETag/If-Match, PagedResponse,<br/>201 Location, 204 No Content"]
        T2["2. Strangler Facade Legacy (/api/**)<br/>@Deprecated, JSON+XML Content Negotiation<br/>pentru compatibilitate backward"]
        T3["3. Workflow RPC (/api/workflows/**)<br/>Tranziții explicite de state-machine<br/>(aprobare, 3-Way Match, autorizare plată)"]
        T4["4. Spring Data REST (/api/data-rest/**)<br/>Richardson Level 3 HAL+JSON, ALPS,<br/>Proiecții, ExposureConfiguration Zero-Bypass"]
        T5["5. Integration & Telemetry<br/>/api/webhooks/stripe (HMAC), /api/v1/fx,<br/>/api/v1/metadata, /actuator/prometheus"]
    end

    subgraph Core["Application & Domain Core (CQRS + DDD)"]
        Cmd["Application Services (Write / ACID / Outbox)"]
        Qry["Query Services (Read-Only / Fetch-Join)"]
        FX["ExchangeRateService (BNR XML + ECB + CB)"]
    end

    SPA --> Corr
    EDI --> Corr
    Stripe --> Corr
    Ops --> Corr

    Sec --> T1 & T2 & T3 & T4 & T5
    T1 & T2 & T3 --> Cmd & Qry
    T4 --> Qry
    T5 --> Cmd & FX
```

### 1.4 Catalog Complet al Controllerelor REST (23 Controllere)

| Bounded Context | Controller V1 (Canonic) | Facade Legacy (`@Deprecated`) | Rută de bază V1 | Roluri RBAC principale | Capabilități REST cheie |
|---|---|---|---|---|---|
| **Securitate & Identitate** | [AutentificareV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/v1/AutentificareV1Ctrl.java) | [AutentificareCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/AutentificareCtrl.java) | `/api/v1/auth` | Public (`15/min`) / Authenticated | Login JWT + Refresh Cookie `HttpOnly`, Logout cu `revoked_tokens`, Lockout `423`, Impersonate (`ADMIN`), `GET /me` |
| **Utilizatori** | [UtilizatorV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/v1/UtilizatorV1Ctrl.java) | [UtilizatorCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/UtilizatorCtrl.java) | `/api/v1/utilizatori` | `ADMIN` | Listare paginată, `PATCH/PUT /{id}/rol` & `/status`, blocare auto-demote/auto-disable + audit |
| **Comenzi (Procurement)** | [ComandaV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/comenzi/presentation/v1/ComandaV1Ctrl.java) | [ComandaCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/comenzi/presentation/ComandaCtrl.java) + [ComandaWorkflowRpcCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/comenzi/presentation/ComandaWorkflowRpcCtrl.java) | `/api/v1/comenzi` | `ADMIN`, `PROCUREMENT`, `WAREHOUSE`, `FINANCE` | CRUD complet (`POST` → `201 Location`, `PATCH` cu `ETag`, `DELETE` → `204`), `bulk-aprobare`, loturi, expedieri, recepții, OTIF |
| **Facturi, NIR & Plăți** | [FacturaV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/FacturaV1Ctrl.java) | [FacturaCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/FacturaCtrl.java) + [ReconciliereWorkflowRpcCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/ReconciliereWorkflowRpcCtrl.java) | `/api/v1/facturi` | `ADMIN`, `FINANCE`, `WAREHOUSE`, `PROCUREMENT` | CRUD facturi (`PATCH` scadență + `DELETE` neachitate cu `ETag`), generare/contabilizare/stornare NIR, 3-Way Match, Ordine de Plată, `bulk-transmitere` |
| **Stripe Payments** | [StripePaymentsV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/StripePaymentsV1Ctrl.java) | [StripeWebhookCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/StripeWebhookCtrl.java) | `/api/v1/payments` & `/api/webhooks` | `ADMIN`, `FINANCE` / HMAC Webhook | `POST /create-intent` (calcul sumă exclusiv server + Idempotency Key + Circuit Breaker), `GET /{pi}/sync`, `GET /config`, webhook HMAC `Stripe-Signature` |
| **Calitate & Furnizori (AVL)** | [CalitateV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/calitate/presentation/v1/CalitateV1Ctrl.java) | [CalitateCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/calitate/presentation/CalitateCtrl.java) | `/api/v1/calitate` | `ADMIN`, `QUALITY`, `PROCUREMENT` | CRUD furnizori (`ETag`/`If-Match`), calificare/blocare/reactivare AVL, scorecards lunare, simulare AQL, inspecții, NCR-8D |
| **Foreign Exchange (FX)** | [FxRatesV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/FxRatesV1Ctrl.java) | — | `/api/v1/fx` | Authenticated / `ADMIN`, `FINANCE` | `GET /rates?base=RON`, `POST /refresh` (BNR XML live + ECB failover), `GET /convert?amount&from&to&date` |
| **Executive Dashboard** | [DashboardV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/DashboardV1Ctrl.java) | — | `/api/v1/dashboard` | Authenticated (+ `systemHealth` pt `ADMIN`) | `GET /summary?range=7d\|30d\|12m&currency=RON\|EUR\|USD\|GBP\|CHF` — KPI-uri, serii temporale, distribuție statusuri, Action Queue |
| **Metadata Declarativ** | [MetadataV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/MetadataV1Ctrl.java) | — | `/api/v1/metadata` | Authenticated | `GET /statuses`, `GET /pipelines` — sursă unică declarativă de adevăr pentru badge-uri, explicații și diagrame workflow în UI |
| **Documente (DMS)** | [DocumenteV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/DocumenteV1Ctrl.java) | [DocumenteCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/DocumenteCtrl.java) | `/api/v1/documente` | Authenticated (`multipart/form-data`) | Upload cu scanare anti-XXE full-content, download cu `CSP: sandbox` + `nosniff`, delete cu verificare ownership |
| **Audit & System Ops** | [AuditV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/AuditV1Ctrl.java), [SystemV1Ctrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/v1/SystemV1Ctrl.java) | [AuditCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/AuditCtrl.java), [DlqCtrl](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/presentation/DlqCtrl.java) | `/api/v1/audit`, `/api/v1/system` | `ADMIN`, `AUDIT` | Consultare paginată audit imutabil, monitorizare/retry **DLQ** & **Outbox** |

---

### 1.5 Contracte & Blueprints de Payload Standardizate

#### A. Paginare Uniformă (`PagedResponse<T>`)
Toate colecțiile V1 aplică `boundedSize = Math.min(Math.max(1, size), 100)` (protecție anti-DoS pe query-uri uriașe) și întorc același envelope:
```json
{
  "content": [ { "id": "bb000000-...", "numarComanda": "PO-2026-0042", "stareComanda": "Solicitat" } ],
  "page": 0,
  "size": 20,
  "totalElements": 100,
  "totalPages": 5,
  "first": true,
  "last": false
}
```

#### B. Contract de Eroare [RFC 7807 `ProblemDetail`](https://datatracker.ietf.org/doc/html/rfc7807) (cu `requestId`)
Toate erorile (validare `@Valid`, domeniu, securitate, concurență, gateway extern) trec prin [GlobalExceptionHandler.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/GlobalExceptionHandler.java) și întorc `application/problem+json` (sau `application/problem+xml` când clientul cere XML):
```json
{
  "type": "about:blank",
  "title": "Validation Failed",
  "status": 400,
  "detail": "Validation Failed",
  "error": "Validation Failed",
  "timestamp": "2026-12-15T08:30:12.415Z",
  "requestId": "err-trace-99",
  "fieldErrors": {
    "linii[0].cantitate": "Cantitatea trebuie sa fie strict pozitiva"
  }
}
```

#### C. [Control Optimist al Concurenței](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/If-Match) prin `ETag` & `If-Match`

```mermaid
sequenceDiagram
    actor U1 as Operator A
    actor U2 as Operator B
    participant API as Controller V1 (ETagUtils)
    participant DB as PostgreSQL (@Version)

    U1->>API: GET /api/v1/calitate/furnizori/{id}
    API-->>U1: 200 OK · Header ETag: "2"
    U2->>API: GET /api/v1/calitate/furnizori/{id}
    API-->>U2: 200 OK · Header ETag: "2"

    U1->>API: PUT /api/v1/calitate/furnizori/{id} · If-Match: "2"
    API->>DB: UPDATE ... SET version = 3 WHERE id = ? AND version = 2
    API-->>U1: 200 OK · Header ETag: "3"

    U2->>API: PUT /api/v1/calitate/furnizori/{id} · If-Match: "2"
    API-->>U2: 412 Precondition Failed (ProblemDetail: resursa a fost modificată între timp)
```

#### D. Matricea Completă a [Codurilor de Status HTTP (RFC 9110)](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status)

| Cod HTTP | Semnificație în TRIDENT ERP | Exemplu concret / Handler |
|---|---|---|
| **[`200 OK`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/200)** | Citire reușită, actualizare cu body sau tranziție de stare | `GET /api/v1/comenzi`, `PUT /api/v1/calitate/furnizori/{id}` |
| **[`201 Created`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/201)** | Resursă nouă creată + header `Location: /api/v1/.../{id}` | `POST /api/v1/comenzi`, `POST /api/v1/facturi` |
| **[`204 No Content`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/204)** | Ștergere sau anulare reușită fără body | `DELETE /api/v1/facturi/{id}`, `DELETE /api/v1/calitate/furnizori/{id}` |
| **[`400 Bad Request`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/400)** | Validare DTO (`@Valid`), ISO-4217 invalid, JSON malformat, semnătură Stripe invalidă | [GlobalExceptionHandler.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/GlobalExceptionHandler.java) |
| **[`401 Unauthorized`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/401)** | Token JWT lipsă, expirat, revocat sau credențiale greșite | [RbacSecurityFilter.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/RbacSecurityFilter.java) |
| **[`403 Forbidden`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/403)** | Rol RBAC insuficient sau tentativă [IDOR / BOLA](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) pe comanda altui buyer | `@PreAuthorize`, `AccessDeniedException` |
| **[`404 Not Found`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/404)** | Agregat sau resursă inexistentă | `NoSuchElementException`, `ResponseStatusException(404)` |
| **[`405 Method Not Allowed`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/405)** | Metodă HTTP blocată intenționat (ex. `DELETE` pe `AuditLogEntry` prin Data REST) | [SpringDataRestConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/SpringDataRestConfig.java) |
| **[`409 Conflict`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/409)** | Încălcare invariant DDD / Four-Eyes SoD / tranziție invalidă de stare / conflict optimist JPA | `IllegalStateException`, `OptimisticLockingFailureException` |
| **[`412 Precondition Failed`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/412)** | Header `If-Match` nu corespunde cu versiunea curentă (`ETag`) a resursei | [ETagUtils.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/util/ETagUtils.java) |
| **[`423 Locked`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/423)** | Cont blocat temporar după 5 parole greșite consecutive + `Retry-After` | [AuthApplicationService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/AuthApplicationService.java) ([V25](src/main/resources/db/migration/V25__account_lockout_columns.sql)) |
| **[`429 Too Many Requests`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/429)** | Depășire rate limit (`300/min` API sau `15/min` auth) + `RateLimit-*` & `Retry-After: 60` | [RateLimitingFilter.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/RateLimitingFilter.java) |
| **[`502 Bad Gateway`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/502)** | Eroare returnată de gateway-ul extern Stripe la crearea `PaymentIntent` | [StripePaymentsV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/StripePaymentsV1Ctrl.java) |
| **[`503 Service Unavailable`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Status/503)** | Circuit Breaker Resilience4j `OPEN` pe `stripeGateway` (fast-fail controlat) | [StripePaymentsV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/StripePaymentsV1Ctrl.java) |

#### E. Documentare Automată [OpenAPI 3.0](https://swagger.io/specification/) & Politică `prod`
- În `dev`/`postgres-local`: [SpringDoc OpenAPI](https://springdoc.org/) generează automat specificația la `/api-docs` și consola interactivă la `/swagger-ui.html` (cu schemă `BearerAuth` JWT configurată în [OpenApiConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/OpenApiConfig.java)), plus specificația statică [openapi.yaml](src/main/resources/openapi.yaml).
- În `prod` ([application-prod.properties](src/main/resources/application-prod.properties)): `/api-docs`, `/swagger-ui.html` și `/h2-console` sunt dezactivate strict (`enabled=false`) pentru reducerea suprafeței de atac.

---

## 2. [Spring Data REST](https://docs.spring.io/spring-data/rest/reference/) & HATEOAS Explorer ([Richardson Level 3](https://martinfowler.com/articles/richardsonMaturityModel.html))

### 2.1 Ce este [Modelul de Maturitate Richardson](https://martinfowler.com/articles/richardsonMaturityModel.html) & de ce Level 3 ([HATEOAS](https://en.wikipedia.org/wiki/HATEOAS)) e special?

**HATEOAS** (*Hypermedia As The Engine Of Application State*) reprezintă nivelul maxim (**Level 3**) în clasificarea API-urilor REST propusă de Leonard Richardson.

Ideea centrală: **răspunsul serverului nu conține doar date, ci și link-urile (`_links`) către resursele asociate și acțiunile permise în continuare** — exact cum un om navighează pe web dând click pe link-uri, fără să memoreze URL-uri.

```mermaid
flowchart TD
    L0["Level 0 — Swamp of POX<br/>Un singur endpoint POST /rpc pentru orice acțiune"] --> L1["Level 1 — Resources<br/>Resurse separate (/comenzi, /facturi), dar verbe abuzate"]
    L1 --> L2["Level 2 — HTTP Verbs & Status Codes<br/>GET, POST, PATCH, DELETE + 200, 201, 204, 404, 409, 412"]
    L2 --> L3["Level 3 — Hypermedia Controls (HATEOAS / HAL+JSON)<br/>Descoperire dinamică prin _links, _embedded, profile (ALPS)"]
```

### 2.2 Cum funcționează TRIDENT HATEOAS Explorer (`/system/data-rest` ↔ `/api/data-rest`)

În TRIDENT, **Spring Data REST** expune automat o hartă navigabilă [`application/hal+json`](https://datatracker.ietf.org/doc/html/draft-kelly-json-hal) la baza `/api/data-rest` (configurată în [SpringDataRestConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/SpringDataRestConfig.java) și `spring.data.rest.detection-strategy=annotated`), consumată vizual de pagina [DataRestExplorerView.tsx](https://github.com/SyncopeSDBIS/trident_p2p__supply_chain_and_vendor_management_system/blob/main/src/views/system/DataRestExplorerView.tsx) (`/system/data-rest`) din frontend:

```mermaid
sequenceDiagram
    actor Auditor as Admin / Auditor (UI)
    participant Explorer as DataRestExplorerView (/system/data-rest)
    participant SDR as Spring Data REST (/api/data-rest)
    participant DB as PostgreSQL 16

    Auditor->>Explorer: Deschide HATEOAS Explorer
    Explorer->>SDR: GET /api/data-rest (Bearer JWT)
    SDR-->>Explorer: 200 OK (HAL Root: _links către toate colecțiile + profile ALPS)

    Auditor->>Explorer: Click pe link-ul "comenzi-data"
    Explorer->>SDR: GET /api/data-rest/comenzi-data?page=0&size=20&projection=summary
    SDR->>DB: SELECT paginat + count
    DB-->>SDR: Rânduri + version (ETag)
    SDR-->>Explorer: 200 OK (_embedded.comenzi, page metadata, _links: self, next, last, search)

    Auditor->>Explorer: Click pe un nod din Breadcrumb Trail sau _links.self
    Explorer->>SDR: GET /api/data-rest/comenzi-data/{uuid}
    SDR-->>Explorer: 200 OK + Header ETag: "4" + _links

    Auditor->>Explorer: Încearcă DELETE pe audit-logs-data
    Explorer->>SDR: DELETE /api/data-rest/audit-logs-data/{uuid}
    SDR-->>Explorer: 405 Method Not Allowed (Imutabilitate garantată de ExposureConfiguration)
```

### 2.3 Concepte avansate implementate în [SpringDataRestConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/SpringDataRestConfig.java)

1. **Auto-Discovery Root & [ALPS Profiles](https://alps-io.github.io/) (`/api/data-rest/profile`):**
   - Explorer-ul nu are liste hardcodate de endpoint-uri; pornește din `/api/data-rest`, citește `_links` și construiește dinamic bara de breadcrumbs (`ERP > System & Audit > Data REST Explorer > /comenzi-data > {id}`).
2. **[Proiecții HAL](https://docs.spring.io/spring-data/rest/reference/projections-excerpts.html) ([ComandaRestSummaryProjection](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/ComandaRestSummaryProjection.java), [OrdinPlataRestSummaryProjection](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/OrdinPlataRestSummaryProjection.java)):**
   - Permit interogări ușoare (`?projection=summary`) care întorc doar câmpurile esențiale ale agregatului, reducând payload-ul JSON și evitând serializarea grafurilor adânci.
3. **[`BackendIdConverter`](https://docs.spring.io/spring-data/rest/reference/customizing-sdr/customizing-backend-id-conversion.html) pentru Value Objects DDD (`IdComanda`, `IdFurnizor`):**
   - În DDD, identificatorii sunt tipuri puternice (`IdComanda`, nu `UUID` brut). `BackendIdConverter` traduce bidirecțional și transparent `String UUID ↔ IdComanda / IdFurnizor`.
4. **Securitate Zero-Bypass ([`ExposureConfiguration`](https://docs.spring.io/spring-data/rest/reference/customizing-sdr/http-method-exposure.html)):**
   - **Resurse strict Read-Only (`AuditLogEntry`, `DocumentAtasatEntity`):** toate metodele de scriere (`POST`, `PUT`, `PATCH`, `DELETE`) sunt dezactivate la nivel de framework → serverul răspunde cu **`405 Method Not Allowed`**, garantând că jurnalul de audit nu poate fi alterat nici măcar de un administrator.
   - **Agregate de domeniu (`ComandaAprovizionare`, `Furnizor`, `FacturaFurnizor`, `NIR`, `OrdinPlata`, `RaportNeconformitate`, `InspectieCalitate`):** `POST`, `PUT` și `DELETE` sunt blocate pe Data REST pentru a preveni ocolirea invarianților DDD, a evenimentelor de domeniu (Outbox) și a principiului Four-Eyes.

### 2.4 Exemplu Blueprint de Răspuns [`application/hal+json`](https://datatracker.ietf.org/doc/html/draft-kelly-json-hal) (Richardson Level 3)

```json
{
  "_embedded": {
    "comenzi-data": [
      {
        "id": "aa000000-0000-0000-0001-000000000001",
        "numarComanda": "CMD-2025-00099",
        "stareComanda": "Solicitat",
        "depozit": "DEPOZIT-TIMISOARA",
        "_links": {
          "self": { "href": "http://localhost:8080/api/data-rest/comenzi-data/aa000000-0000-0000-0001-000000000001" },
          "comandaAprovizionare": { "href": "http://localhost:8080/api/data-rest/comenzi-data/aa000000-0000-0000-0001-000000000001{?projection}", "templated": true }
        }
      }
    ]
  },
  "_links": {
    "self": { "href": "http://localhost:8080/api/data-rest/comenzi-data?page=0&size=20&projection=summary" },
    "next": { "href": "http://localhost:8080/api/data-rest/comenzi-data?page=1&size=20&projection=summary" },
    "profile": { "href": "http://localhost:8080/api/data-rest/profile/comenzi-data" },
    "search": { "href": "http://localhost:8080/api/data-rest/comenzi-data/search" }
  },
  "page": { "size": 20, "totalElements": 100, "totalPages": 5, "number": 0 }
}
```

---

## 3. Cerințe Nonfuncționale (NFR — [ISO/IEC 25010](https://iso25000.com/index.php/en/iso-25000-standards/iso-25010))

### 3.1 Securitate ([Zero-Trust](https://csrc.nist.gov/pubs/sp/800/207/final) & Defense-in-Depth)

- **Autentificare & Sesiuni:**
  - Access Token **[JWT `HS256` (RFC 7519)](https://datatracker.ietf.org/doc/html/rfc7519)** cu durată scurtă (**30 minute**), validare explicită `alg=HS256`, `typ=JWT`, `iss` în [JwtTokenService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/JwtTokenService.java).
  - Refresh Token stocat exclusiv în cookie **[`HttpOnly; SameSite=Strict`](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Cookies#security)** (invizibil pentru JavaScript → imunitate la furt prin [XSS](https://owasp.org/www-community/attacks/xss/)).
  - Revocare imediată la logout prin tabela persistentă **`revoked_tokens`** ([V24__revoked_tokens_table.sql](src/main/resources/db/migration/V24__revoked_tokens_table.sql)), curățată zilnic de [BusinessSchedulers.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/scheduler/BusinessSchedulers.java).
- **Protecție Brute-Force & Abuz:**
  - **Progressive Account Lockout ([V25__account_lockout_columns.sql](src/main/resources/db/migration/V25__account_lockout_columns.sql)):** 5 parole greșite consecutiv blochează temporar contul cu **`423 Locked`** și header `Retry-After`.
  - **[Dual-Bucket Rate Limiting](https://en.wikipedia.org/wiki/Token_bucket) ([RateLimitingFilter.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/RateLimitingFilter.java)):** `300 req/min` pe API general, **`15 req/min`** pe `/auth/login`, `/auth/register`, `/auth/refresh`, cu protecție anti-OOM (cap la 10.000 IP-uri urmărite).
- **Autorizare & Integritate Date:**
  - [RBAC](https://en.wikipedia.org/wiki/Role-based_access_control) pe 8 roluri ([SecurityConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/securitate/SecurityConfig.java)), protecție **[IDOR/BOLA](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)**, interzicerea auto-retrogradării/auto-dezactivării adminului.
  - **[Anti-XXE Full-Content Scan](https://cheatsheetseries.owasp.org/cheatsheets/XML_External_Entity_Prevention_Cheat_Sheet.html)** pe fișiere XML încărcate în DMS ([DocumentStorageService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/DocumentStorageService.java)) + `Content-Security-Policy: sandbox` și `X-Content-Type-Options: nosniff`.
  - **Hardening `prod` ([application-prod.properties](src/main/resources/application-prod.properties)):** Swagger UI, OpenAPI JSON, H2 Console și public registration dezactivate; bind-urile Postgres/RabbitMQ restrânse pe `127.0.0.1` în [docker-compose.yml](docker-compose.yml).

### 3.2 Fiabilitate, Reziliență & Consistență Distribuită

#### A. [Transactional Outbox](https://microservices.io/patterns/data/transactional-outbox.html) + [Idempotent Inbox](https://microservices.io/patterns/communication-style/idempotent-consumer.html) + [RabbitMQ Publisher Confirms](https://www.rabbitmq.com/docs/confirms) + [DLQ](https://www.rabbitmq.com/docs/dlx)

Garantează livrare **At-Least-Once** fără pierdere de evenimente ([OutboxDispatcherService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/messaging/OutboxDispatcherService.java)) și procesare **Exactly-Once** (idempotentă) chiar dacă RabbitMQ sau un consumator pică în mijlocul tranzacției:

```mermaid
sequenceDiagram
    participant App as Application Service
    participant DB as PostgreSQL (ACID)
    participant Disp as OutboxDispatcherService
    participant MQ as RabbitMQ (Topic Exchange)
    participant Cons as Consumer (Inbox Idempotent)
    participant DLQ as Dead-Letter Parking Lot

    App->>DB: BEGIN TX: Salvează Agregat + INSERT shared_outbox_events
    DB-->>App: COMMIT (Atomic — ori ambele, ori niciuna)

    Disp->>DB: Citește evenimente nepublicate (TransactionTemplate)
    Disp->>MQ: Publică mesaj + Publisher Confirm (correlated, mandatory=true)
    MQ-->>Disp: ACK confirmat
    Disp->>DB: Marchează evenimentul PUBLISHED

    MQ->>Cons: Livrează mesaj
    Cons->>DB: Verifică & inserează eventId în shared_inbox_events
    alt Procesare reușită
        Cons-->>MQ: ACK
    else Eșec repetat după retries
        MQ->>DLQ: Rutează în Dead-Letter Queue + persistă în dead_letter_parking_lot
    end
```

#### B. [Resilience4j Circuit Breaker & Retry](https://resilience4j.readme.io/docs/circuitbreaker) ([ResilienceConfig.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/resilience/ResilienceConfig.java))

Protejează aplicația împotriva blocărilor în cascadă (*cascading failures*) atunci când un serviciu extern (BNR XML, ECB/Frankfurter, Stripe API) răspunde lent sau pică:

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN : Rata de eșec >= 50%<br/>(min 3 apeluri FX / 5 Stripe)
    OPEN --> HALF_OPEN : După waitDuration<br/>(3 min FX / 30s Stripe)
    HALF_OPEN --> CLOSED : Apelurile de probă reușesc<br/>(2 FX / 3 Stripe)
    HALF_OPEN --> OPEN : Apel de probă eșuează
```

- **Ce câștigăm concret:** dacă serverul BNR nu răspunde, după 3 eșecuri circuitul `fxBnr` trece în `OPEN` și următoarele cereri fac failover instant (**< 1 ms**) către `fxFrankfurter`, iar dacă și acesta e `OPEN`, către ultimul curs real salvat în PostgreSQL (`fx_rates`).
- Pe **Stripe** (`stripeGateway`), erorile de validare `4xx` nu declanșează circuitul (sunt ignorate), dar căderile de rețea/`5xx` deschid circuitul și întorc curat **`503 Service Unavailable`**.

#### C. Alte mecanisme de fiabilitate
- **Distributed Locking ([DistributedLockJpaService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/shared/DistributedLockJpaService.java)):** previne rularea dublă a schedulerelor într-un cluster cu mai multe noduri.
- **Eliberare Conexiuni JDBC înainte de I/O extern:** în [StripePaymentsV1Ctrl.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/presentation/v1/StripePaymentsV1Ctrl.java) și [FacturaApplicationService.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/facturi/application/FacturaApplicationService.java), citirea/scrierea DB se face prin `TransactionTemplate`, fără a ține blocată o conexiune [HikariCP](https://github.com/brettwooldridge/HikariCP) în timpul apelului HTTP extern.
- **[Graceful Shutdown](https://docs.spring.io/spring-boot/reference/web/graceful-shutdown.html):** `server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=30s` + `async.executor.wait-for-tasks-on-shutdown=true`.

### 3.3 Performanță & Scalabilitate

- **Backend & Persistență:**
  - `spring.jpa.open-in-view=false` (elimină [anti-pattern-ul OSIV](https://vladmihalcea.com/the-open-session-in-view-anti-pattern/)).
  - `hibernate.default_batch_fetch_size=50` + fetch join în 2 pași (verificat automat prin [NPlusOneOptimizationIntegrationTest.java](src/test/java/ro/uaic/feaa/sdbis/supplychain/integration/NPlusOneOptimizationIntegrationTest.java)).
  - **[HTTP Gzip Compression](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Compression)** (`server.compression.enabled=true`, `min-response-size=1024`) pe JSON/XML/Problem+JSON.
  - HikariCP configurat (`maximum-pool-size=20`, `leak-detection-threshold=5000ms`), `AbstractRepositoryJPA.findAll()` plafonat la 1000 rânduri, indecși DB dedicați (`V5`, `V9`, `V26`), arhivare rece audit (>90 zile în batch-uri de 500).
- **Frontend:**
  - **[Vite Vendor `manualChunks`](https://github.com/SyncopeSDBIS/trident_p2p__supply_chain_and_vendor_management_system/blob/main/vite.config.ts):** bundle-ul principal redus de la **782 kB → 257 kB** (73 kB gzip), cu chunk-uri separate cache-abile pe termen lung (`vendor-react`, `vendor-tanstack`, `vendor-radix`, `vendor-forms`, `vendor-icons`, `vendor-stripe`).
  - **[Page Visibility API](https://developer.mozilla.org/en-US/docs/Web/API/Page_Visibility_API):** oprește automat polling-ul când tab-ul browserului este ascuns și reîmprospătează instant la revenire.

### 3.4 Observabilitate & Auditabilitate

- **End-to-End Request Tracing (`X-Request-Id` + [SLF4J MDC](https://www.slf4j.org/manual.html#mdc)):**
  - [RequestCorrelationFilter.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/RequestCorrelationFilter.java) atribuie fiecărui request un `X-Request-Id` sanitizat anti-CRLF, îl injectează în fiecare linie de log (`[%X{requestId:-no-req}]`), în header-ul HTTP de răspuns și în `ProblemDetail`.
- **[Metrici Prometheus](https://prometheus.io/docs/introduction/overview/) (`/actuator/prometheus` via [Micrometer](https://micrometer.io/)):**
  - Exportă metrici JVM, HikariCP, HTTP latency (`http_server_requests_seconds`), RabbitMQ și starea circuit breaker-elor (`resilience4j_circuitbreaker_state`, `resilience4j_retry_calls_total`).
- **Health Checks Custom:** [OutboxHealthIndicator.java](src/main/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/configuration/OutboxHealthIndicator.java) monitorizează backlog-ul și eșecurile din Outbox prin `/actuator/health` (verificat automat în [NonFunctionalRequirementsVerificationTest.java](src/test/java/ro/uaic/feaa/sdbis/supplychain/infrastructure/NonFunctionalRequirementsVerificationTest.java)).

### 3.5 Mentenabilitate, Guvernanță Arhitecturală & DevOps

- **[Architectural Fitness Functions](https://www.thoughtworks.com/radar/techniques/architectural-fitness-function) automate în CI (`./mvnw test`):**
  - [SpringModulithTest.java](src/test/java/ro/uaic/feaa/sdbis/supplychain/architecture/SpringModulithTest.java) + 7 suite **[ArchUnit](https://www.archunit.org/)** (`DddArchitectureRulesTest`, `DomainIsolationTest`, `LayerArchitectureTest`, `BoundedContextIsolationTest`, `DependencyCycleTest`, `AggregateEncapsulationTest`, `NamingConventionTest`).
  - **283 teste automate** + **11 scenarii [BDD Cucumber](https://cucumber.io/)** + raport **[JaCoCo](https://www.jacoco.org/jacoco/)**.
- **Migrări Deterministe:** **[Flyway](https://documentation.red-gate.com/fd)** (`V1` → `V26`) + `spring.jpa.hibernate.ddl-auto=validate` în `prod`.
- **Containerizare Production-Grade ([Dockerfile](Dockerfile) + [docker-compose.yml](docker-compose.yml)):**
  - Build [multi-stage Docker](https://docs.docker.com/build/building/multi-stage/) (JDK 21 → JRE 21), utilizator non-root `supplychain`, flag-uri JVM container-aware (`-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+HeapDumpOnOutOfMemoryError`), limite explicite `mem_limit` și `cpus` per serviciu.
  - Pipeline CI/CD complet pe GitHub Actions (backend Maven + frontend TypeScript, ESLint, Prettier, `npm audit`, [Playwright E2E](https://playwright.dev/), [Lighthouse CI](https://github.com/SyncopeSDBIS/trident_p2p__supply_chain_and_vendor_management_system/blob/main/lighthouserc.json) assertions, GitHub Pages CD).

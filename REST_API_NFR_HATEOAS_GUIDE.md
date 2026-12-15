# TRIDENT Supply Chain ERP — Ghid Arhitectural: REST API, Cerințe Nonfuncționale (NFR) & Spring Data REST HATEOAS Explorer (Richardson Level 3)

Acest document prezintă arhitectura tehnică reală a sistemului **TRIDENT — Supply Chain & Procure-to-Pay ERP** (Spring Boot 3.3.5, Java 21, PostgreSQL 16, RabbitMQ, React/Vite), acoperind:
1. **Design-ul REST API Enterprise** (V1 canonic, Content Negotiation, RFC 7807, ETag/If-Match, Idempotență, Multi-Currency FX);
2. **Spring Data REST & HATEOAS Explorer** (Richardson Maturity Model Level 3, `HAL+JSON`, Proiecții, `BackendIdConverter`, politică de securitate Zero-Bypass);
3. **Cerințele Nonfuncționale (NFR — ISO/IEC 25010)** implementate și verificate automat prin teste.

---

## 1. Arhitectura REST API Enterprise

Backend-ul urmează modelul **Modular Monolith** (verificat automat cu **Spring Modulith** și **ArchUnit**), cu 3 bounded contexts de business (`comenzi`, `facturi`, `calitate`), un modul de securitate (`securitate`), un shared kernel (`shared`) și rădăcina de compoziție (`infrastructure`).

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

| Concept | Unde este implementat | Ce face concret & de ce contează |
|---|---|---|
| **RFC 7807 `ProblemDetail`** | `GlobalExceptionHandler.java` | În loc de erori ad-hoc (`{"msg": "eroare"}`), toate excepțiile întorc un contract standardizat (`type`, `title`, `status`, `detail`, `fieldErrors`, `timestamp`, `requestId`). Frontend-ul afișează erorile pe câmpuri fără cod hardcodat, iar `requestId` permite găsirea instantanee a stack-trace-ului în log-uri. |
| **HTTP `ETag` & `If-Match` (Optimistic Concurrency)** | `ETagUtils.java`, `ComandaV1Ctrl`, `FacturaV1Ctrl`, `CalitateV1Ctrl` | Fiecare `GET /{id}` trimite versiunea agregatului (`@Version`) în header-ul `ETag: "3"`. La `PATCH`/`PUT`/`DELETE`, dacă un alt utilizator a modificat între timp resursa, serverul răspunde cu **`412 Precondition Failed`** (previne *Lost Update* fără să blocheze rânduri în baza de date). |
| **Content Negotiation (`JSON` / `XML`)** | `application.properties`, controllere REST | Același endpoint poate răspunde în `application/json` sau `application/xml` pe baza header-ului `Accept` sau a parametrului `?format=xml`, facilitând integrarea cu sisteme ERP/EDI externe (ex. SAP, e-Factura). |
| **Idempotency Keys (Plăți Stripe)** | `StripePaymentsV1Ctrl.java`, `InboxEventEntity` | Fiecare `PaymentIntent.create` trimite cheia deterministă `pi-elements-{ordinId}-{version}`. Dacă rețeaua cade și clientul retrimite cererea, Stripe NU taxează de două ori; în paralel, tabela `shared_inbox_events` garantează că webhook-urile duplicate sunt ignorate idempotent. |
| **Four-Eyes Principle (Segregation of Duties)** | `OrdinPlata.java`, `FacturaApplicationService.java` | Creatorul unui Ordin de Plată **nu îl poate aproba sau transmite** singur la bancă — verificarea se face pe identitatea criptografică din JWT (`creatDe != aprobator`), cu pragul de `10.000 EUR` convertit real în moneda ordinului prin cursul BNR/ECB. |
| **Multi-Currency Live FX Engine** | `ExchangeRateService.java`, `FxRatesV1Ctrl.java`, `V26__fx_rates_table.sql` | Preia live cursul oficial XML al BNR (`curs.bnr.ro/nbrfxrates.xml`), face failover automat pe ECB/Frankfurter (`api.frankfurter.dev/v1/latest`), persistă istoricul zilnic în PostgreSQL (`fx_rates`) și îl folosește în 3-Way Match, Dashboard și praguri financiare. |

### 1.3 Blueprint Arhitectural REST — Cele 5 Straturi de Expunere Coexistente

Proiectul expune **23 de controllere REST (~228 de endpoint-uri)** plus colecțiile **Spring Data REST**, organizate într-un **REST Architecture Blueprint** clar pe 5 straturi complementare (fără duplicare de logică de domeniu — toate delegă către aceleași `ApplicationService` / `QueryService`):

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
| **Securitate & Identitate** | `AutentificareV1Ctrl` | `AutentificareCtrl` | `/api/v1/auth` | Public (rate-limited `15/min`) / Authenticated | Login JWT + Refresh Cookie `HttpOnly`, Logout cu `revoked_tokens`, Lockout `423`, Impersonate (`ADMIN`), `GET /me` |
| **Utilizatori** | `UtilizatorV1Ctrl` | `UtilizatorCtrl` | `/api/v1/utilizatori` | `ADMIN` | Listare paginată, `PATCH/PUT /{id}/rol` & `/status`, blocare auto-demote/auto-disable + audit |
| **Comenzi (Procurement)** | `ComandaV1Ctrl` | `ComandaCtrl` + `ComandaWorkflowRpcCtrl` | `/api/v1/comenzi` | `ADMIN`, `PROCUREMENT`, `WAREHOUSE`, `FINANCE` | CRUD complet (`POST` → `201 Location`, `PATCH` cu `ETag`, `DELETE` → `204`), `bulk-aprobare`, loturi, expedieri, recepții, OTIF |
| **Facturi, NIR & Plăți** | `FacturaV1Ctrl` | `FacturaCtrl` + `ReconciliereWorkflowRpcCtrl` | `/api/v1/facturi` | `ADMIN`, `FINANCE`, `WAREHOUSE`, `PROCUREMENT` | CRUD facturi (`PATCH` scadență + `DELETE` neachitate cu `ETag`), generare/contabilizare/stornare NIR, 3-Way Match, Ordine de Plată, `bulk-transmitere` |
| **Stripe Payments** | `StripePaymentsV1Ctrl` | `StripeWebhookCtrl` | `/api/v1/payments` & `/api/webhooks` | `ADMIN`, `FINANCE` / HMAC Public Webhook | `POST /create-intent` (calcul sumă exclusiv server + Idempotency Key + Circuit Breaker), `GET /{pi}/sync`, `GET /config`, webhook HMAC `Stripe-Signature` |
| **Calitate & Furnizori (AVL)** | `CalitateV1Ctrl` | `CalitateCtrl` | `/api/v1/calitate` | `ADMIN`, `QUALITY`, `PROCUREMENT` | CRUD furnizori (`ETag`/`If-Match`), calificare/blocare/reactivare AVL, scorecards lunare, simulare AQL, inspecții, NCR-8D |
| **Foreign Exchange (FX)** | `FxRatesV1Ctrl` | — | `/api/v1/fx` | Authenticated / `ADMIN`, `FINANCE` (refresh) | `GET /rates?base=RON`, `POST /refresh` (BNR XML live + ECB failover), `GET /convert?amount&from&to&date` |
| **Executive Dashboard** | `DashboardV1Ctrl` | — | `/api/v1/dashboard` | Authenticated (+ `systemHealth` pt `ADMIN`) | `GET /summary?range=7d\|30d\|12m&currency=RON\|EUR\|USD\|GBP\|CHF` — KPI-uri, serii temporale, distribuție statusuri, Action Queue |
| **Metadata Declarativ** | `MetadataV1Ctrl` | — | `/api/v1/metadata` | Authenticated | `GET /statuses`, `GET /pipelines` — sursă unică declarativă de adevăr pentru badge-uri, explicații și diagrame workflow în UI |
| **Documente (DMS)** | `DocumenteV1Ctrl` | `DocumenteCtrl` | `/api/v1/documente` | Authenticated (`multipart/form-data`) | Upload cu scanare anti-XXE full-content, download cu `CSP: sandbox` + `nosniff`, delete cu verificare ownership |
| **Audit & System Ops** | `AuditV1Ctrl`, `SystemV1Ctrl` | `AuditCtrl`, `DlqCtrl` | `/api/v1/audit`, `/api/v1/system` | `ADMIN`, `AUDIT` | Consultare paginată audit imutabil, monitorizare/retry **DLQ** & **Outbox** |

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

#### B. Contract de Eroare RFC 7807 (`ProblemDetail` cu `requestId`)
Toate erorile (validare `@Valid`, domeniu, securitate, concurență, gateway extern) trec prin `GlobalExceptionHandler` și întorc `application/problem+json` (sau `application/problem+xml` când clientul cere XML):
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

#### C. Control Optimist al Concurenței prin `ETag` & `If-Match`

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

#### D. Matricea Completă a Codurilor de Status HTTP

| Cod HTTP | Semnificație în TRIDENT ERP | Exemplu concret / Handler |
|---|---|---|
| **`200 OK`** | Citire reușită, actualizare cu body sau tranziție de stare | `GET /api/v1/comenzi`, `PUT /api/v1/calitate/furnizori/{id}` |
| **`201 Created`** | Resursă nouă creată + header `Location: /api/v1/.../{id}` | `POST /api/v1/comenzi`, `POST /api/v1/facturi` |
| **`204 No Content`** | Ștergere sau anulare reușită fără body | `DELETE /api/v1/facturi/{id}`, `DELETE /api/v1/calitate/furnizori/{id}` |
| **`400 Bad Request`** | Validare DTO (`@Valid`), ISO-4217 invalid, JSON malformat, semnătură Stripe invalidă | `MethodArgumentNotValidException`, `IllegalArgumentException` |
| **`401 Unauthorized`** | Token JWT lipsă, expirat, revocat sau credențiale greșite | `RbacSecurityFilter`, `BadCredentialsException` |
| **`403 Forbidden`** | Rol RBAC insuficient sau tentativă IDOR / BOLA pe comanda altui buyer | `@PreAuthorize`, `AccessDeniedException` |
| **`404 Not Found`** | Agregat sau resursă inexistentă | `NoSuchElementException`, `ResponseStatusException(404)` |
| **`405 Method Not Allowed`** | Metodă HTTP blocată intenționat (ex. `DELETE` pe `AuditLogEntry` prin Data REST) | `SpringDataRestConfig.ExposureConfiguration` |
| **`409 Conflict`** | Încălcare invariant DDD / Four-Eyes SoD / tranziție invalidă de stare / conflict optimist JPA | `IllegalStateException`, `OptimisticLockingFailureException` |
| **`412 Precondition Failed`** | Header `If-Match` nu corespunde cu versiunea curentă (`ETag`) a resursei | `ETagUtils.validateIfMatch(...)` |
| **`423 Locked`** | Cont blocat temporar după 5 parole greșite consecutive + `Retry-After` | `AuthApplicationService` (`V25__account_lockout_columns.sql`) |
| **`429 Too Many Requests`** | Depășire `RateLimitingFilter` (`300/min` API sau `15/min` auth) + `RateLimit-*` & `Retry-After: 60` | `RateLimitingFilter` |
| **`502 Bad Gateway`** | Eroare returnată de gateway-ul extern Stripe la crearea `PaymentIntent` | `StripePaymentsV1Ctrl` (`StripeException`) |
| **`503 Service Unavailable`** | Circuit Breaker Resilience4j `OPEN` pe `stripeGateway` (fast-fail controlat) | `StripePaymentsV1Ctrl` (`CallNotPermittedException`) |

#### E. Documentare Automată OpenAPI 3.0 & Politică `prod`
- În `dev`/`postgres-local`: **SpringDoc OpenAPI** generează automat specificația la `/api-docs` și consola interactivă la `/swagger-ui.html` (cu schemă `BearerAuth` JWT configurată în `OpenApiConfig.java`), plus specificația statică `src/main/resources/openapi.yaml`.
- În `prod` (`application-prod.properties`): `/api-docs`, `/swagger-ui.html` și `/h2-console` sunt dezactivate strict (`enabled=false`) pentru reducerea suprafeței de atac.

---

## 2. Spring Data REST & HATEOAS Explorer (Richardson Level 3)

### 2.1 Ce este Modelul de Maturitate Richardson & de ce Level 3 (HATEOAS) e special?

**HATEOAS** (*Hypermedia As The Engine Of Application State*) reprezintă nivelul maxim (**Level 3**) în clasificarea API-urilor REST propusă de Leonard Richardson.

Ideea centrală: **răspunsul serverului nu conține doar date, ci și link-urile (`_links`) către resursele asociate și acțiunile permise în continuare** — exact cum un om navighează pe web dând click pe link-uri, fără să memoreze URL-uri.

```mermaid
flowchart TD
    L0["Level 0 — Swamp of POX<br/>Un singur endpoint POST /rpc pentru orice acțiune"] --> L1["Level 1 — Resources<br/>Resurse separate (/comenzi, /facturi), dar verbe abuzate"]
    L1 --> L2["Level 2 — HTTP Verbs & Status Codes<br/>GET, POST, PATCH, DELETE + 200, 201, 204, 404, 409, 412"]
    L2 --> L3["Level 3 — Hypermedia Controls (HATEOAS / HAL+JSON)<br/>Descoperire dinamică prin _links, _embedded, profile (ALPS)"]
```

### 2.2 Cum funcționează TRIDENT HATEOAS Explorer (`/system/data-rest` ↔ `/api/data-rest`)

În TRIDENT, **Spring Data REST** expune automat o hartă navigabilă `application/hal+json` la baza `/api/data-rest` (configurată în `SpringDataRestConfig.java` și `spring.data.rest.detection-strategy=annotated`), consumată vizual de pagina **Data REST Explorer** (`/system/data-rest`) din frontend:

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

### 2.3 Concepte avansate implementate în `SpringDataRestConfig.java`

1. **Auto-Discovery Root & ALPS Profiles (`/api/data-rest/profile`):**
   - Explorer-ul nu are liste hardcodate de endpoint-uri; pornește din `/api/data-rest`, citește `_links` și construiește dinamic bara de breadcrumbs (`ERP > System & Audit > Data REST Explorer > /comenzi-data > {id}`).
2. **Proiecții HAL (`ComandaRestSummaryProjection`, `OrdinPlataRestSummaryProjection`):**
   - Permit interogări ușoare (`?projection=summary`) care întorc doar câmpurile esențiale ale agregatului, reducând payload-ul JSON și evitând serializarea grafurilor adânci.
3. **`BackendIdConverter` pentru Value Objects DDD (`IdComanda`, `IdFurnizor`):**
   - În DDD, identificatorii sunt tipuri puternice (`IdComanda`, nu `UUID` brut). Spring Data REST nu ar ști nativ cum să mapeze un segment URL `/comenzi-data/550e8400-...` la `IdComanda`. `BackendIdConverter` traduce bidirecțional și transparent `String UUID ↔ IdComanda / IdFurnizor`.
4. **Securitate Zero-Bypass (`ExposureConfiguration`):**
   - **Resurse strict Read-Only (`AuditLogEntry`, `DocumentAtasatEntity`):** toate metodele de scriere (`POST`, `PUT`, `PATCH`, `DELETE`) sunt dezactivate la nivel de framework → serverul răspunde cu **`405 Method Not Allowed`**, garantând că jurnalul de audit nu poate fi alterat nici măcar de un administrator.
   - **Agregate de domeniu (`ComandaAprovizionare`, `Furnizor`, `FacturaFurnizor`, `NIR`, `OrdinPlata`, `RaportNeconformitate`, `InspectieCalitate`):** `POST`, `PUT` și `DELETE` sunt blocate pe Data REST pentru a preveni ocolirea invarianților DDD, a evenimentelor de domeniu (Outbox) și a principiului Four-Eyes.

### 2.4 Exemplu Blueprint de Răspuns `application/hal+json` (Richardson Level 3)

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

## 3. Cerințe Nonfuncționale (NFR — ISO/IEC 25010)

### 3.1 Securitate (Zero-Trust & Defense-in-Depth)

- **Autentificare & Sesiuni:**
  - Access Token **JWT `HS256`** cu durată scurtă (**30 minute**), validare explicită `alg=HS256`, `typ=JWT`, `iss`, respingere la pornire a cheilor default/slabe în producție.
  - Refresh Token stocat exclusiv în cookie **`HttpOnly; SameSite=Strict`** (invizibil pentru JavaScript → imunitate la furt de refresh token prin XSS).
  - Revocare imediată la logout prin tabela persistentă **`revoked_tokens`** (`V24`), curățată zilnic de scheduler.
- **Protecție Brute-Force & Abuz:**
  - **Progressive Account Lockout (`V25`):** 5 parole greșite consecutiv blochează temporar contul cu **`423 Locked`** și header `Retry-After`.
  - **Dual-Bucket Rate Limiting (`RateLimitingFilter`):** `300 req/min` pe API general, **`15 req/min`** pe `/auth/login`, `/auth/register`, `/auth/refresh`, cu protecție anti-OOM (cap la 10.000 IP-uri urmărite).
- **Autorizare & Integritate Date:**
  - RBAC pe 8 roluri, protecție **IDOR/BOLA** (verificarea proprietarului pe comenzi), interzicerea auto-retrogradării/auto-dezactivării adminului.
  - **Anti-XXE Full-Content Scan** pe fișiere XML încărcate în DMS + `Content-Security-Policy: sandbox` și `X-Content-Type-Options: nosniff` la descărcare.
  - **Hardening `prod`:** Swagger UI, OpenAPI JSON, H2 Console și public registration sunt dezactivate automat; bind-urile Postgres/RabbitMQ sunt restrânse pe `127.0.0.1`.

### 3.2 Fiabilitate, Reziliență & Consistență Distribuită

#### A. Transactional Outbox + Inbox + RabbitMQ Confirms + DLQ Parking Lot

Garantează livrare **At-Least-Once** fără pierdere de evenimente și procesare **Exactly-Once** (idempotentă) chiar dacă RabbitMQ sau un consumator pică în mijlocul tranzacției:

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

#### B. Resilience4j Circuit Breaker & Retry (`ResilienceConfig.java`)

Protejează aplicația împotriva blocărilor în cascadă (*cascading failures*) atunci când un serviciu extern (BNR XML, ECB/Frankfurter, Stripe API) răspunde lent sau pică:

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN : Rata de eșec >= 50%<br/>(min 3 apeluri FX / 5 Stripe)
    OPEN --> HALF_OPEN : După waitDuration<br/>(3 min FX / 30s Stripe)
    HALF_OPEN --> CLOSED : Apelurile de probă reușesc<br/>(2 FX / 3 Stripe)
    HALF_OPEN --> OPEN : Apel de probă eșuează
```

- **Ce câștigăm concret:** dacă serverul BNR nu răspunde, după 3 eșecuri circuitul `fxBnr` trece în `OPEN` și următoarele cereri fac failover instant (**< 1 ms**, fără să mai aștepte timeout-ul de 4 secunde) către `fxFrankfurter`, iar dacă și acesta e `OPEN`, către ultimul curs real salvat în PostgreSQL (`fx_rates`).
- Pe **Stripe** (`stripeGateway`), erorile de validare `4xx` nu declanșează circuitul (sunt ignorate), dar căderile de rețea/`5xx` deschid circuitul și întorc curat **`503 Service Unavailable`**.

#### C. Alte mecanisme de fiabilitate
- **Distributed Locking (`DistributedLockJpaService`):** previne rularea dublă a schedulerelor (`verificaTimeoutConfirmareComenzi`, `syncDailyBnrFxRates`, `archiveOldAuditLogs` etc.) într-un cluster cu mai multe noduri.
- **Eliberare Conexiuni JDBC înainte de I/O extern:** în `StripePaymentsV1Ctrl` și `FacturaApplicationService`, citirea/scrierea DB se face în tranzacții scurte (`TransactionTemplate`), astfel încât apelul HTTP către Stripe nu ține blocată o conexiune HikariCP.
- **Graceful Shutdown:** `server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=30s` + `async.executor.wait-for-tasks-on-shutdown=true` permit finalizarea cererilor active înainte de oprirea containerului.

### 3.3 Performanță & Scalabilitate

- **Backend & Persistență:**
  - `spring.jpa.open-in-view=false` (elimină anti-pattern-ul OSIV și query-urile lazy ascunse în faza de serializare JSON).
  - `hibernate.default_batch_fetch_size=50` + fetch join în 2 pași (verificat automat prin `NPlusOneOptimizationIntegrationTest`).
  - **HTTP Gzip Compression** (`server.compression.enabled=true`, `min-response-size=1024`) pe JSON/XML/Problem+JSON.
  - HikariCP configurat (`maximum-pool-size=20`, `leak-detection-threshold=5000ms`), `AbstractRepositoryJPA.findAll()` plafonat la 1000 rânduri, indecși DB dedicați (`V5`, `V9`, `V26`), arhivare rece a auditului mai vechi de 90 zile în batch-uri de 500 de rânduri.
- **Frontend:**
  - **Code-Splitting + Vendor `manualChunks`** (`vite.config.ts`): bundle-ul principal a fost redus de la **782 kB → 257 kB** (73 kB gzip), cu chunk-uri separate cache-abile pe termen lung (`vendor-react`, `vendor-tanstack`, `vendor-radix`, `vendor-forms`, `vendor-icons`, `vendor-stripe`).
  - **Page Visibility API:** auto-refresh-ul din Dashboard și liste se oprește automat când tab-ul browserului este ascuns și se reia instant la revenire.

### 3.4 Observabilitate & Auditabilitate

- **End-to-End Request Tracing (`X-Request-Id` + `MDC`):**
  - `RequestCorrelationFilter` atribuie fiecărui request un `X-Request-Id` (sau îl propagă pe cel valid al clientului, sanitizat anti-CRLF), îl injectează în fiecare linie de log (`[%X{requestId:-no-req}]`), în header-ul HTTP de răspuns și în corpul `ProblemDetail` al erorilor.
- **Metrici Prometheus (`/actuator/prometheus`):**
  - Exportă metrici JVM, HikariCP, HTTP latency (`http_server_requests_seconds`), RabbitMQ și starea circuit breaker-elor (`resilience4j_circuitbreaker_state`, `resilience4j_retry_calls_total`).
- **Health Checks Custom:** `OutboxHealthIndicator` monitorizează backlog-ul și eșecurile din Outbox, expus prin `/actuator/health` și verificat periodic de Docker `HEALTHCHECK`.

### 3.5 Mentenabilitate, Guvernanță Arhitecturală & DevOps

- **Fitness Functions automate în CI (`./mvnw test`):**
  - `SpringModulithTest` verifică granițele modulelor și absența dependențelor circulare.
  - 7 suite **ArchUnit** (`DddArchitectureRulesTest`, `DomainIsolationTest`, `LayerArchitectureTest`, `BoundedContextIsolationTest`, `DependencyCycleTest`, `AggregateEncapsulationTest`, `NamingConventionTest`) garantează că stratul `domain` nu depinde de Spring/REST.
  - **283 teste automate** (unit, integrare, securitate, NFR, FX, REST) + **11 scenarii BDD Cucumber** + raport **JaCoCo**.
- **Migrări Deterministe:** Flyway (`V1` → `V26`) + `spring.jpa.hibernate.ddl-auto=validate` în `prod`.
- **Containerizare Production-Grade (`Dockerfile` + `docker-compose.yml`):**
  - Build multi-stage (JDK 21 → JRE 21), utilizator non-root `supplychain`, flag-uri JVM container-aware (`-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+HeapDumpOnOutOfMemoryError`), limite explicite `mem_limit` și `cpus` per serviciu.
  - Pipeline CI/CD complet pe GitHub Actions (backend Maven + frontend TypeScript, ESLint, Prettier, `npm audit`, Playwright E2E, Lighthouse CI assertions, GitHub Pages CD).

# Aurum

Personal wealth management: track assets and liabilities, record snapshots over
time, watch net worth evolve, and set financial targets. Multi-currency, with
the user's own currency and locale for every formatted number.

## Repository layout

```
aurum/
├── aurum-be/            Spring Boot 4.1 API (Java 25) + MCP tools
├── aurum-fe/            React 19 + Vite single-page app
├── docker-compose.prod.yml   production stack (Postgres + backend)
└── Makefile             starts both apps for local development
```

## Architecture

### Backend

Each domain under `aurum-be/src/main/java/com/backend/aurum/domain/` follows the
same chain, and every layer has exactly one job:

```mermaid
flowchart LR
    C[Controller] --> F[Facade]
    M[MCP tool] --> F
    F --> V[Validation service]
    F --> MAP[Mapper]
    F --> S[Domain service]
    S --> R[Repository]
    R --> DB[(PostgreSQL)]
    F --> CC[CurrencyConversionService<br/>domain/shared/currency]
    S --> CC
    CC --> RB[RateBook<br/>rates resolved once per request]
    CC --> P[Ports<br/>ExchangeRateProvider]
    P -.implemented by.-> I[infrastructure/exchange]
    C -.errors.-> H[GlobalExceptionHandler]
```

- **Controller** — parses the request, resolves the authenticated user, calls a
  facade, shapes the HTTP response. No business rules.
- **Facade** — the single entry point for a domain. It owns the order:
  validation → DTO/entity mapping → service call → DTO mapping. Controllers and
  MCP tools both go through it, so HTTP and MCP can never drift apart.
- **Domain service** — the business rules (what a snapshot means, when a target
  completes, how a liability is paid). It depends on repository interfaces, not
  on Spring or SQL.
- **Repository** — persistence only.
- **Ports** (`domain/shared/port/`) — what the domain needs from the outside
  world, declared in domain language. `ExchangeRateProvider` is the current one;
  `infrastructure/exchange/` implements it. Domain code never imports
  `infrastructure`.
- **Currency conversion is read-time and lives in the domain** —
  `domain/shared/currency/CurrencyConversionService` resolves the rates a request
  needs into one immutable `RateBook`; every amount is converted through that
  book _before_ it is summed, so a total in the user's currency never mixes
  unconverted values. `RateBook` fails on a missing rate instead of returning a
  number in the wrong currency.
- **Where to change what** — asset and snapshot read projections convert in
  `AssetFacade` / `SnapshotFacade`; aggregates convert in `AnalyticsService`; a
  new rate source or provider behaviour changes only behind
  `ExchangeRateProvider` / `infrastructure/exchange/`.
- **Provider outage** — `ExchangeRateUnavailableException` is the domain error;
  `GlobalExceptionHandler` maps it to `503 Service Unavailable` with a retry
  message, never a zero or a stale total.
- **Errors** (`domain/shared/exception/`) — `NotFoundException`,
  `AccessDeniedException`, `ValidationException` are domain errors. The
  `GlobalExceptionHandler` in `infrastructure` is the only place that maps them
  to HTTP status codes, including the provider outage above.
- **Error body** — every rejection, from any layer, answers the same envelope:
  `{ "status", "error", "errors": [ { "field"?, "message" } ] }`, where `status`
  and `error` carry the HTTP code and its reason phrase. `field` names the input
  the violation concerns and is absent when the rejection concerns none;
  `message` is the sentence shown to the user, written by the backend, so the
  frontend never composes its own error text. `MethodArgumentNotValidException`
  contributes one entry per invalid field, so two wrong inputs stay attributable
  instead of collapsing into one sentence. The shape is published in
  `aurum-be/openapi.json` as `ApiErrorResponse` / `ErrorDetail`; the frontend
  reads the generated types from it instead of parsing prose.

Migrations are Liquibase YAML/SQL under
`aurum-be/src/main/resources/db/changelog/changes/`, applied automatically at
startup. Schema validation is on (`ddl-auto: validate`), so an entity that
disagrees with the changelog fails fast instead of silently diverging.

### MCP authorization

The MCP endpoint is an OAuth 2.1 resource server. Auth0 is the authorization
server; the backend only publishes the resource metadata and validates the
token. There is no OAuth proxy, no client secret and no per-session state.

```mermaid
sequenceDiagram
    participant Client as MCP client
    participant API as aurum-be
    participant AS as Auth0
    Client->>API: POST /mcp (no token)
    API-->>Client: 401 + WWW-Authenticate resource_metadata
    Client->>API: GET /.well-known/oauth-protected-resource/mcp
    API-->>Client: resource, authorization_servers, scopes_supported
    Client->>AS: GET /.well-known/oauth-authorization-server
    Client->>AS: authorize + PKCE + resource
    AS-->>Client: code
    Client->>AS: token + code_verifier
    AS-->>Client: access token with aud = MCP resource
    Client->>API: POST /mcp + Bearer token
    API-->>Client: tools
```

- `mcp.resource-url` is the canonical MCP URI and must match the Auth0 API
  identifier; `mcp.audience` defaults to it. A token minted for the web app is
  rejected at `/mcp`.
- The transport is stateless (`spring.ai.mcp.server.protocol=STATELESS`), so
  every request is authenticated independently.
- The server runs on Spring AI 2.0 with the MCP Java SDK 2.1 (protocol
  2025-11-25); the stateless transport is the shape the session-less 2026-07-28
  revision requires.
- Read/write scopes are fail-closed: `get*` tools need the read scope, every
  other tool needs the write scope, and with both lists empty writes are denied
  while reads stay available — set both variables to keep writes enabled.
- `MCP_ALLOWED_ORIGINS` is the browser-origin allowlist for `/mcp`; native MCP
  clients send no `Origin` and are unaffected.
- The full tenant setup is in
  [`docs/mcp-auth0-setup.md`](docs/mcp-auth0-setup.md).

### Frontend

```mermaid
flowchart TB
    subgraph App
      R[app/router.tsx] --> P[features/<domain>/ page]
      P --> Q[TanStack Query hooks]
    end
    Q --> API[lib/api client<br/>openapi-fetch]
    API -->|HTTPS| BE[aurum-be]
    Q --> GEN[lib/api/schema.d.ts<br/>generated from OpenAPI]
```

- Feature-sliced: `src/app/` (providers, router, shell), `src/features/<domain>/`
  (page, components, query hooks), `src/lib/` (API, formatting, stores),
  `src/components/ui/` (shadcn primitives).
- Server state lives in TanStack Query; client state lives in Zustand (theme,
  privacy, command palette) or the URL (year, filters).
- Pages never call `fetch`; they use the hooks, and hooks use the typed client.
- A feature never imports from another feature; shared code goes to `lib/` or
  `components/`.

### The API contract is generated, not duplicated

The backend is the single source of truth for every request and response shape:

1. `aurum-be/openapi.json` is exported from the running backend
   (`GET /v3/api-docs`). DTOs carry `@Schema(requiredProperties = …)` and
   `@Schema(nullable = true)`, so the document states which fields are always
   present and which can be null.
2. `npm run api:types` regenerates `aurum-fe/src/lib/api/schema.d.ts`
   from that document.
3. `aurum-fe/src/lib/api/types.ts` re-exports the generated schemas under the
   names the app uses. View models derive from them and add only frontend
   concerns (a table row, a form value).

After changing a DTO: restart the backend, re-export `openapi.json`, run
`npm run api:types`, and let the compiler point at every call site that needs
attention. Never hand-edit `schema.d.ts`.

Frontend-only models are deliberate and live next to their feature: table rows
(`CashFlowRow`), chart series, form values. The email shown in the UI is read
from the Auth0 token, not stored by the backend.

### Data model

```
User ──1:N── AssetCategory
User ──1:N── Asset ──1:N── Snapshot
User ──1:N── Target
AssetCategory ──1:N── Asset
```

A `Snapshot` owns its currency: the `currency` column is stamped when the snapshot
is written, and `amountOriginalCurrency` is expressed in it. `exchangeRateToBase`
stays the historical record of the rate used at write time — it is not what the
totals use. Every read converts each snapshot through its own currency into the
user's current currency at read time via the `RateBook`, and that is what
`amountBaseCurrency` on `SnapshotDTO` carries. Changing the user's currency
therefore needs no migration and no re-rating.

## Local development

```bash
make start    # Postgres in Docker, backend on :8080, frontend on :4200
make stop
```

The backend reads secrets from `aurum-be/config/application-local.properties`
(gitignored, loaded by the `local` profile). `spring-boot:run` reads `config/`
from the module root when the working directory is `aurum-be`, and the file is
never packaged into the jar. Copy `application-local.properties.example` there
and fill in the Auth0 values.

Useful commands:

```bash
cd aurum-fe && npm start           # Vite dev server with HMR on :4200
cd aurum-fe && npm run test:run    # Vitest once
cd aurum-fe && npm run test:e2e    # Playwright + axe
cd aurum-fe && npm run api:types   # regenerate types from openapi.json
cd aurum-be && ./mvnw test         # JUnit 5
cd aurum-be && ./mvnw clean package
```

## Deployment

| Part     | Where                                                    | Trigger                                                                                                |
| -------- | -------------------------------------------------------- | ------------------------------------------------------------------------------------------------------ |
| Frontend | Vercel, `aurum-networth.com`                             | push to `main` (Vercel integration)                                                                    |
| Backend  | Hetzner VPS via Docker Compose, `api.aurum-networth.com` | `deploy.yml`, push to `main` touching `aurum-be/**`, `docker-compose.prod.yml`, or the workflow itself |
| Database | PostgreSQL 17 container on the same VPS                  | `docker compose up -d` during the backend deploy                                                       |

The deploy workflow builds the backend image, pushes it to GHCR, copies
`docker-compose.prod.yml` to the server, and runs `docker compose pull && up -d`
over SSH. There is no staging environment: **a merge to `main` that touches the
backend is a production deploy.** Frontend routes are served by Vercel at the
root; the API is served at the root of its own subdomain, with no `/api` prefix.

Production operations — logs, restarts, database backup/restore, TLS and
rollback — are documented in [`docs/operations.md`](docs/operations.md). The
host is a Hetzner VPS; SSH details and the private runbook stay out of this
public repository.

## Security

- Auth0 issues the JWTs; the backend validates them as an OAuth2 resource
  server. Every endpoint requires a token except the Swagger paths and the
  protected-resource metadata documents.
- The MCP endpoint has its own audience (`mcp.audience`, defaulting to the MCP
  resource URI), so web-app tokens cannot be replayed against it. See
  [`docs/mcp-auth0-setup.md`](docs/mcp-auth0-setup.md).
- The MCP transport is stateless and rejects browser origins that are not
  explicitly allowlisted.
- Secrets never live in the repository: local values in
  `application-local.properties`, production values as environment variables on
  the VPS and in Vercel.
- gitleaks runs on staged changes (pre-commit) and in CI.
- The full audit and the open follow-ups are in
  [`docs/security-audit.md`](docs/security-audit.md).
- The liabilities audit is delivered in
  [`docs/liabilities-audit.md`](docs/liabilities-audit.md); its fixes are tracked
  as issues #66–#70.

## Licence

All rights reserved — see [`LICENSE`](LICENSE).

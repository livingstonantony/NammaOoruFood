# Spring Boot backend migration guide

This is the migration and behavioral-parity guide for the Spring Boot backend.
The migration has been implemented in the existing `:server` module; use this
guide as its compatibility checklist and update it when server behavior changes.

The source of truth for current behavior is the server code and tests linked
below. The README and OpenAPI file are useful references, but the OpenAPI file is
maintained by hand and may not describe every implementation detail.

## 1. Compatibility and migration boundary

The server is a separate Kotlin/JVM module. The KMP applications and Telegram
Mini App are HTTP/WebSocket clients; they do not depend on Ktor Server. They can
continue to work with Spring Boot if the same routes, request/response JSON,
authentication, status codes, and WebSocket events are retained.

Keep the migration server-side:

- Keep the existing `:server` module or introduce a Spring Boot JVM server
  module; do not move server dependencies into `app/shared` or `commonMain`.
- `:core` is Kotlin Multiplatform and publishes a JVM target, so the server can
  continue to depend on JVM-compatible shared code.
- The shared app's Ktor **client** is independent of Ktor Server and need not be
  replaced. The Telegram Mini App also has its own HTTP client.
- The current backend is not just HTTP routes. It includes security, transaction
  handling, a MySQL schema, scheduled cleanup, WebSockets, Firebase push, an
  ImageKit signing endpoint, and Telegram polling/outbox workers.

Do not treat this as a framework-only configuration change. Ktor routing,
authentication, serialization, exception handling, tests, packaging, and
application lifecycle all need Spring equivalents. Preserve the existing
business services and repository interfaces where practical, but verify
transaction semantics before reusing them.

## 2. Current server layout

| Area | Current source | Responsibility to preserve |
|---|---|---|
| Startup and wiring | [`Application.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/Application.kt) | Config, database startup/shutdown, service graph, workers, CORS, WebSockets, routes, health, conditional Swagger |
| Environment config | [`AppConfig.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/config/AppConfig.kt), [`application.properties`](server/src/main/resources/application.properties) | Fail-closed environment rules, secrets, database, Telegram, Firebase, CORS, ImageKit |
| HTTP serialization/errors | [`ErrorHandling.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/plugins/ErrorHandling.kt) | JSON behavior and stable API error envelope |
| Database | [`DatabaseFactory.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/database/DatabaseFactory.kt), [`Database.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/database/Database.kt), [`SchemaTables.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/database/SchemaTables.kt) | Flyway, HikariCP, UTC timestamps, Exposed mappings and transactions |
| Authentication | [`auth/`](server/src/main/kotlin/dev/livin/nammaoorufood/auth) and [`user/`](server/src/main/kotlin/dev/livin/nammaoorufood/user) | Registration, login, JWT, refresh sessions, roles, seeding |
| Hotels and menu | [`hotel/`](server/src/main/kotlin/dev/livin/nammaoorufood/hotel) | Approval, ownership, hours, listings, menu and stock |
| Orders | [`order/`](server/src/main/kotlin/dev/livin/nammaoorufood/order) | Pricing, idempotency, inventory, state machine, owner reports |
| Admin | [`admin/`](server/src/main/kotlin/dev/livin/nammaoorufood/admin) | Customer management, password reset, order monitoring and reports |
| Notifications | [`notification/`](server/src/main/kotlin/dev/livin/nammaoorufood/notification) | Per-user notification listing and read state |
| Push | [`push/`](server/src/main/kotlin/dev/livin/nammaoorufood/push) | Owner/customer FCM tokens and order alerts |
| Telegram | [`telegram/`](server/src/main/kotlin/dev/livin/nammaoorufood/telegram) | Signed Mini App login, bot polling, commands and durable outbox |
| ImageKit | [`ImageKit.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/imagekit/ImageKit.kt) | Short-lived owner-only upload credentials |
| WebSockets | [`websocket/`](server/src/main/kotlin/dev/livin/nammaoorufood/websocket) | `/ws/events`, ping/pong, process-local event broadcasts |
| Retention | [`RetentionService.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/maintenance/RetentionService.kt) | Periodic cleanup, but never order deletion |
| Schema | [`V1__initial_schema.sql`](server/src/main/resources/db/migration/V1__initial_schema.sql) | Existing MySQL schema; Flyway is the schema authority |
| API specification | [`documentation.yaml`](server/src/main/resources/openapi/documentation.yaml) | Hand-maintained OpenAPI/Swagger documentation |

## 3. Startup, configuration, and shutdown

### Startup order

Spring Boot startup is managed by `NammaOoruFoodApplication` and
`ServerConfiguration`:

1. Read Spring/environment configuration and require explicit `APP_ENV`.
   Supported Firebase and Telegram values may also come from the root `.env`;
   process environment values take precedence.
2. Resolve the required ImageKit settings.
3. Run Flyway migration before creating the Hikari pool, then validate the
   connection. Startup fails if migration or connection validation fails.
4. Create the Exposed database wrapper, repositories, services, and optional
   Firebase/Telegram integrations as Spring beans.
5. The application runner seeds eligible accounts and starts the six-hour
   retention loop and, when enabled, Telegram polling and outbox workers.
6. Spring MVC controllers, security filters, CORS, WebSockets, JSON
   serialization, and exception handling serve the existing HTTP contract.
7. On shutdown, background workers are cancelled and the datasource is closed
   by the application context.

Run locally with `./gradlew :server:bootRun`, package with
`./gradlew :server:bootJar`, and run the test suite with
`./gradlew :server:test`. `bootRun` uses the repository root as its working
directory so the root `.env` and relative credential paths resolve consistently.
The Docker image and CI use the Spring Boot `bootJar`.

### Environment variables and fail-closed rules

Current configuration is in `AppConfig.fromEnv`. Preserve validation and
defaults; do not move development defaults into production configuration.

| Variable | Current behavior |
|---|---|
| `APP_ENV` | Required and nonblank. Only `local` and `test` are non-production; every other value, including a typo, uses production rules. |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Required outside `local`/`test`. Local/test defaults are MySQL localhost, `root`, `root`. |
| `DB_POOL_SIZE` | Default `10`; integer range `1..100`. |
| `JWT_SECRET` | Required outside `local`/`test`; development-only default otherwise. Minimum 32 characters. |
| `ACCESS_TOKEN_MINUTES` | Default `15`. |
| `REFRESH_TOKEN_DAYS` | Default `30`. |
| `LOGIN_RATE_LIMIT_PER_MINUTE` | Default `10`; login/register routes share the configured rate limit. |
| `SEED_DEV_ACCOUNTS` | Dev/test accounts are seeded unless exactly `false`; they are not seeded in production. |
| `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_PASSWORD` | If both are present, create the first admin only when the username does not exist. |
| `CORS_ALLOWED_ORIGINS` | Comma-separated exact origins used in production. |
| `TELEGRAM_BOT_TOKEN` | Optional. When configured, enables Telegram login/bot integration; without it, Telegram sign-in and polling are disabled. |
| `TELEGRAM_BOT_POLLING_ENABLED` | Strict `true`/`false`; defaults enabled except in `test`. Only one running instance per bot should poll. |
| `TELEGRAM_MINI_APP_URL` | Optional HTTPS origin only; query/fragment/user-info are rejected. `?mock=true` is allowed only in local/test, and only in that exact form. |
| `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_PATH` | Must be configured together; required in production. File must exist, be readable, and remain server-side. |
| `IMAGEKIT_PUBLIC_KEY`, `IMAGEKIT_PRIVATE_KEY`, `IMAGEKIT_URL_ENDPOINT` | Required at startup. Endpoint must be HTTPS without user-info, query, or fragment. The private key must never be exposed to clients. |
| `PORT` | Optional port, default `8080`. |
| `ENABLE_API_DOCS` | Swagger is disabled in production unless exactly `true`; enabled outside production. |

`AppConfig` reads only `TELEGRAM_BOT_TOKEN`,
`FIREBASE_PROJECT_ID`, and `FIREBASE_SERVICE_ACCOUNT_PATH` from the repository
root `.env` file. Process environment values take precedence. Other values must
be supplied as process environment variables (or by the deployment's
environment-file mechanism). `application.properties` supplies the Spring
server port and JSON behavior; ImageKit settings are read from the Spring
environment.

Never copy actual local `.env`, Firebase service-account JSON, or other
credentials into this document, source control, client builds, or logs.

## 4. HTTP and security contract

### JSON and error responses

Current JSON uses Kotlin serialization with:

- unknown request fields ignored;
- default values included;
- explicit `null` values included.

Match this intentionally when configuring Jackson or another Spring JSON
converter. DTO field names, enum spellings, decimal strings, timestamp strings,
nullability, and status codes are API behavior.

Error body:

```json
{"code":"VALIDATION_ERROR","message":"..."}
```

Preserve the current mappings:

| Failure | HTTP status | `code` |
|---|---:|---|
| API validation | 400 | `VALIDATION_ERROR` |
| Malformed request JSON | 400 | `VALIDATION_ERROR`, message `Malformed request body` |
| Missing resource | 404 | `NOT_FOUND` |
| Conflict/business transition not allowed | 409 | `CONFLICT` |
| Missing/invalid/expired authentication | 401 | `UNAUTHORIZED` |
| Authenticated but role forbidden | 403 | `FORBIDDEN` |
| Unexpected exception | 500 | `INTERNAL_ERROR`, generic public message |

Unexpected failures are logged server-side; never return stack traces or
database/credential details to clients.

### JWT and session rules

See [`Security.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/auth/Security.kt),
[`AuthService.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/auth/AuthService.kt),
and [`SessionRepository.kt`](server/src/main/kotlin/dev/livin/nammaoorufood/auth/SessionRepository.kt).

- Access tokens are HMAC-SHA256 JWTs with issuer `namma-ooru-food`, subject
  equal to the user ID, `role` and `sid` claims, issue time, and configured
  expiration.
- Access-token default lifetime is 15 minutes. Refresh tokens are 32 random
  bytes, URL-safe base64 without padding, and default to 30 days.
- Only a SHA-256 hash of each refresh token is stored.
- Refresh rotates the stored hash under a transaction/row lock; the previous
  refresh token must stop working. An inactive account invalidates refresh.
- Each authenticated request checks the session record is still active, so
  logout, password reset, customer deactivation, and admin revocation take
  effect before a JWT expires.
- User roles are `CUSTOMER`, `HOTEL_OWNER`, and `ADMIN`. Role and ownership
  checks are server-side.
- Passwords use bcrypt cost 12. Login verifies a dummy hash for unknown
  usernames to reduce username timing disclosure. Invalid login responses do
  not reveal which credential was wrong.
- Public registration creates only customer or owner accounts; there is no
  public admin registration.

For Spring Security, configure stateless API authentication, equivalent JWT
verification and per-request session validation, endpoint/method authorization,
and custom 401/403 handlers that use the API error body. Do not silently rely
only on JWT expiry or client-side role checks.

### CORS and rate limiting

- Production CORS permits only configured origins and the methods GET, POST,
  PUT, PATCH, DELETE.
- Allowed request headers include `Authorization`, `Content-Type`, and
  `Idempotency-Key`.
- Local/test CORS allows any host.
- Registration, owner registration, login, Telegram login when enabled, and
  refresh use the configured per-minute rate limit. Preserve the rate-limit
  scope/keying and 429 behavior; add focused tests when porting to Spring.
- No cookie-based session or CSRF mechanism is currently part of the API.

## 5. Route and behavior inventory

All routes below are current paths. Except `/health`, `/ws/events`, Swagger, and
the explicitly public auth endpoints, these routes require a valid bearer JWT.
Role checks and ownership checks are described per group.

### Health and API documentation

| Method and path | Access | Behavior |
|---|---|---|
| `GET /health` | Public | Returns `{"status":"UP"}`; does not expose environment details. |
| `GET /swagger`, `/swagger/documentation.yaml` | Conditional | Served outside production; in production only when `ENABLE_API_DOCS=true`. Spec source is `server/src/main/resources/openapi/documentation.yaml`. |

### Authentication

| Method and path | Access | Behavior |
|---|---|---|
| `POST /auth/register` | Public, limited | Validate and create a customer, then create a session and return tokens/user. |
| `POST /auth/register-owner` | Public, limited | Same registration rules but owner role. Registration does not create an approved hotel. |
| `POST /auth/login` | Public, limited | Normalize username, verify password and active status, issue access and refresh tokens. |
| `POST /auth/telegram` | Public, limited, only with bot token | Verify signed Telegram Mini App `initData` and create/reuse a separate Telegram customer. |
| `POST /auth/refresh` | Public, limited | Rotate a valid refresh token and issue a new token pair. |
| `POST /auth/logout` | Public | Revoke the session identified by the supplied refresh token; returns 204. |
| `GET /auth/me` | Authenticated | Returns the current active user's public DTO. |

Username is trimmed/lowercased and must match `[a-z0-9._-]{3,50}`. Password
length is 8–72 characters. Display name is required and at most 100 characters.
Optional phone must match `[0-9+ -]{7,20}`. Telegram init data is limited to
8192 characters, HMAC-verified, rejects duplicate query keys, and must be no
more than 300 seconds old and not from the future.

Development seeding creates `admin`, `owner`, and `customer` accounts only in
local/test when seeding is enabled. Never enable those accounts in production.
Bootstrap admin creation is independent and only happens when both bootstrap
credentials are supplied and the username is missing.

### Hotels, operating hours, and menus

| Method and path | Access | Behavior |
|---|---|---|
| `GET /hotels?q=&openOnly=&page=&pageSize=` | Authenticated | Paginated approved hotels; optional escaped substring search across name/address and currently-open filter. Page size clamped to 1–50. |
| `GET /hotels/{hotelId}` | Authenticated | Approved hotel visible to users; unapproved hotel visible only to its owner/admin. Other users receive 404. |
| `GET /hotels/{hotelId}/menu` | Authenticated | Categories and menu. Owner/admin sees all items; other users see available items with stock remaining. |
| `POST /hotels/{hotelId}/menu/categories` | Owner of hotel | Create category; unique name per hotel. |
| `POST /hotels/{hotelId}/menu/items` | Owner of hotel | Create a menu item. |
| `PUT /hotels/{hotelId}/menu/items/{itemId}` | Owner of hotel | Replace item fields. |
| `PATCH /hotels/{hotelId}/menu/items/{itemId}/availability` | Owner of hotel | Update availability and/or stock; `clearQuantity` removes finite stock tracking. |
| `PATCH /hotels/{hotelId}/menu/items/{itemId}/stock` | Owner of hotel | Alias for the same availability/stock operation. |
| `DELETE /hotels/{hotelId}/menu/items/{itemId}` | Owner of hotel | Delete item; historical order item snapshots remain. |
| `GET /owner/hotels` | Hotel owner | List that owner's hotels, including pending/rejected/suspended. |
| `POST /owner/hotels` | Hotel owner | Create hotel as `PENDING`, not accepting orders. |
| `PUT /owner/hotels/{hotelId}` | Hotel owner | Update only their hotel. |
| `PUT /owner/hotels/{hotelId}/hours` | Hotel owner | Replace the complete weekly operating-hours set. |
| `PATCH /owner/hotels/{hotelId}/accepting-orders` | Hotel owner | Toggle accepting orders; enabling is rejected unless approved. |
| `GET /admin/hotels?q=` | Admin | List hotels in any approval state. |
| `PATCH /admin/hotels/{hotelId}/approval` | Admin | Set approval status; any status other than approved disables accepting orders. |
| `POST /admin/owners` | Admin | Create a hotel-owner account; does not create/approve a hotel. |

Hotel names are 1–120 characters, addresses 1–255, descriptions up to 500,
phones use the same format as registration, and image URLs must be HTTPS URLs
without user-info and no longer than 2048 characters. Food names are 1–120,
descriptions at most 500, prices are positive, at most two decimal places, and
no more than `100000.00`; image URL rules are the same. Categories are 1–80
characters and unique within a hotel. A category assigned to an item must
belong to that hotel.

Operating hours use days 1=Monday through 7=Sunday and `HH:mm` times. Duplicate
days and equal open/close times are rejected. A close time earlier than open
means the opening window continues overnight. Hotel openness is computed in
`Asia/Kolkata`, and requires approved status, accepting-orders enabled, and
current time within configured hours.

### Orders and owner workflow

| Method and path | Access | Behavior |
|---|---|---|
| `POST /orders` | Customer | Place order from item IDs and quantities; server validates availability and calculates prices. Optional `Idempotency-Key`; returns 201 when created or 200 for a replay. |
| `GET /orders?status=&page=&pageSize=` | Customer | Own order history, optionally status-filtered; page size clamped to 1–50. |
| `GET /orders/active` | Customer | Own orders in PLACED, ACCEPTED, PREPARING, or READY_FOR_PICKUP. |
| `GET /orders/{orderId}` | Customer, owning hotel owner, or admin | Return order. Unauthorized ownership is deliberately indistinguishable from missing order (404). |
| `POST /orders/{orderId}/accept` | Owning hotel owner | `PLACED → ACCEPTED`. |
| `POST /orders/{orderId}/reject` | Owning hotel owner | `PLACED → REJECTED`. |
| `POST /orders/{orderId}/cancel` | Customer who owns it | Customer may cancel only their own `PLACED` order. |
| `PATCH /orders/{orderId}/status` | Owning hotel owner | Only forward operational transitions: ACCEPTED→PREPARING→READY_FOR_PICKUP→COMPLETED. Accept/reject/cancel/placed are not allowed through this endpoint. |
| `GET /owner/orders?hotelId=&status=&page=&pageSize=` | Hotel owner | Orders scoped to hotels owned by the caller; optional hotel/status filters; page size 1–100. |
| `GET /owner/dashboard` | Hotel owner | Local-business-day current order counts and completed sales. |
| `GET /owner/sales-report?period=&from=&to=` | Hotel owner | `today` (default), `week`, `month`, or `custom`; custom dates are inclusive, use business timezone, reject future dates and ranges over 366 days. |
| `GET /admin/orders?...` | Admin | Filter/paginate across status, hotel ID, customer ID, and inclusive business-local dates. |

Order states:

```text
PLACED -> ACCEPTED -> PREPARING -> READY_FOR_PICKUP -> COMPLETED
   |
   +-> REJECTED
   +-> CANCELLED (customer only, before hotel response)
```

`COMPLETED`, `REJECTED`, and `CANCELLED` are terminal. Preserve order ID as the
only customer/owner-facing order and pickup reference; do not add a pickup
token. Payment remains at pickup.

Placement requires one approved, currently open/accepting hotel, at least one
line, quantity 1–20 per item, at most 30 distinct items after duplicate lines
are merged, and a note no longer than 255 characters. The idempotency key, if
present, must match `[A-Za-z0-9_-]{8,64}`. Client-supplied prices are not
accepted. The server snapshots item name/price, calculates line and order
totals, and checks stock. Null quantity means unlimited stock. Finite stock is
decremented in the placement transaction; a resulting zero quantity also marks
the item unavailable. Keep transactionality and test concurrent orders for
stock and idempotency races during migration.

Status changes lock the order row. Owner ownership is checked before mutation.
Owner-driven transitions write applicable customer notifications and Telegram
outbox entries with the status change. Customer cancellation writes its
Telegram outbox entry with the cancellation. Owner push notification is sent
for a newly placed order after the placement transaction; customer push is sent
for the applicable owner-driven status transition after the status transaction.
Order changes and menu inventory changes produce WebSocket events.

Dashboard and report dates use `Asia/Kolkata`. Owner reports include completed
sales, daily totals, average order value, count, and up to five best-selling
items. Admin reports include per-hotel placed/completed/rejected counts and
completed sales, plus platform totals and customer/hotel counts. Preserve each
query's date semantics rather than treating `updated_at` as `created_at`.

### Notifications

| Method and path | Access | Behavior |
|---|---|---|
| `GET /notifications?unread=&limit=` | Authenticated | List the caller's notifications; limit clamped to 1–100; includes unread count. |
| `POST /notifications/{id}/read` | Authenticated | Mark only the caller's notification read; missing/foreign IDs return 404. |
| `POST /notifications/read-all` | Authenticated | Mark all caller's unread notifications read; returns 204. |

Order status notifications cover ACCEPTED, REJECTED, PREPARING,
READY_FOR_PICKUP, COMPLETED. The database enforces order/type uniqueness; the
repository updates an existing order notification and resets its read state.
The response includes the related current hotel name/status when available.
Retention removes notifications older than 90 days.

### Push token endpoints

| Method and path | Access | Behavior |
|---|---|---|
| `POST /owner/push-tokens` | Hotel owner | Register/update the caller's FCM token. |
| `DELETE /owner/push-tokens` | Hotel owner | Remove the caller's token. |
| `POST /customer/push-tokens` | Customer | Register/update the caller's FCM token. |
| `DELETE /customer/push-tokens` | Customer | Remove the caller's token. |

Tokens are trimmed, required, and limited to 4096 characters. A SHA-256 token
hash is the row key; the actual token is stored for FCM delivery. FCM sends in
batches of at most 500. Permanently unregistered tokens are removed. Owner
notifications announce new orders; customer notifications cover accepted,
rejected, preparing, ready-for-pickup, and completed. Preserve notification
channel IDs and data payloads (`orderId`, and customer `status`) used by the
Android apps. Firebase private credentials remain server-only.

### ImageKit

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/imagekit/upload-auth` | Hotel owner | Return `token`, HMAC-SHA1 `signature`, expiry 30 minutes from now, and public key; set `Cache-Control: no-store`. |

The server never returns its ImageKit private key. Preserve signature input
(`token + expire`), algorithm, HTTPS endpoint validation, owner authorization,
and no-store behavior. Image upload itself is direct from client to ImageKit;
the server endpoint only signs short-lived credentials.

### WebSockets

| Path | Access | Behavior |
|---|---|---|
| `GET /ws/events` | Currently public | WebSocket; text `ping` receives `pong`; broadcasts JSON `{type,id,payload}`. |

Event types currently include `HOTEL_UPDATED` (hotel ID), `MENU_UPDATED`
(hotel ID), and `ORDER_UPDATED` (order ID). The event bus is process-local,
unauthenticated, and broadcasts to all connected sessions; it is not a
cross-instance message broker. Decide explicitly whether to preserve these
properties or intentionally change them. If clients depend on it, test the
Spring WebSocket handshake, ping/pong, JSON frame shape, and each event trigger.

### Telegram Mini App sign-in and bot

`POST /auth/telegram` accepts signed Telegram `initData` only when
`TELEGRAM_BOT_TOKEN` is configured. Verification derives the Telegram Web App
secret, HMAC-SHA256 verifies the sorted check string using constant-time byte
comparison, rejects duplicate keys, checks `auth_date` freshness (0–300
seconds), validates profile data, and then creates/reuses a CUSTOMER account
linked by Telegram user ID. Telegram users have separate accounts from
password-based users.

The bot worker:

- registers `/start`, `/help`, `/orders`, `/cancel` commands;
- long-polls private, non-bot messages and persists the next update offset;
- resets a stale offset after six days;
- stores the Telegram private chat ID when a user starts/messages the bot;
- returns active orders, limited to 20 in the reply, and allows cancellation
  only for a customer's own PLACED order;
- enqueues replies and order-status messages in `telegram_outbox`;
- delivers in order per user using row locks, `SKIP LOCKED`, one-minute leases,
  and lease tokens; respects per-user ordering so an earlier pending message
  blocks later messages;
- retries transient failures with server `retry_after` or exponential backoff
  (capped at 900 seconds, with retry-after bounded to 1 day); treats most 4xx
  as permanent, except 408 and 429; clears the saved chat ID after a 403;
- retains pending outbox entries; retention deletes only sent/failed entries
  older than 90 days.

Telegram updates and their replies/order cancellation must remain transactional
and idempotent. Delivery is at least once: a crash after Telegram accepts a
message but before the sent marker commits can duplicate it. Enable polling on
exactly one instance per bot; other instances must set
`TELEGRAM_BOT_POLLING_ENABLED=false`. Keep bot tokens out of logs and clients.

## 6. Database and transaction requirements

### Schema and migration

[`V1__initial_schema.sql`](server/src/main/resources/db/migration/V1__initial_schema.sql)
is the Flyway source schema. It defines users, Telegram identities, auth
sessions, hotels, hours, categories, food items, orders, order-item snapshots,
notifications, Telegram bot state/outbox, and owner/customer push tokens.
Preserve enum values, foreign keys, uniqueness, indexes, nullability, check
constraints, defaults, and `DECIMAL(10,2)` money columns.

All `DATETIME(3)` values are UTC by convention. The Hikari connection sets
session timezone to UTC and repeatable-read isolation. `SchemaTables.kt` maps
many tables through Exposed, while Telegram and retention operations also use
raw SQL. Verify mappings and raw SQL against the migration; do not assume every
table is represented by an Exposed `Table`.

Flyway is the only schema manager. Current startup uses classpath migrations,
`cleanDisabled(true)`, `baselineOnMigrate(true)`, `repair()`, then `migrate()`.
Do not reset, drop, or recreate production data during framework migration.
Do not edit applied migrations as a shortcut. Make any required schema
adjustment in a new Flyway migration and test it against a disposable MySQL
database.

### Transaction integration is a migration decision

The current `Database.transaction` runs Exposed's suspended transaction on
`Dispatchers.IO` and exposes its JDBC connection to raw SQL operations. Many
repository methods accept a `Connection` for this shared transaction boundary.
Spring's `@Transactional` does not automatically make arbitrary Exposed
operations participate in the same transaction.

Before porting, decide and document one transaction strategy:

1. Keep Exposed and explicitly integrate its transaction manager/connection
   handling with the Spring-managed datasource; or
2. Replace repository persistence with Spring JDBC/JdbcClient/JPA and port the
   SQL/locking behavior.

Whichever strategy is selected, keep order insertion + item snapshots + stock
decrement + Telegram outbox atomic; status update + notification + outbox
atomic; refresh rotation atomic; customer deactivation + session revocation
atomic; and Telegram update + offset + reply atomic. Keep row locks for status
transitions, refresh rotation, and outbox claims. Ensure exceptions trigger
rollback and do not send irreversible external notifications before commit.

## 7. Spring Boot mapping checklist

| Ktor concern | Spring equivalent to implement |
|---|---|
| `Application.module` and embedded Netty | `@SpringBootApplication`, configuration properties, managed service/repository beans, server port and bind configuration |
| `Route` handlers | `@RestController`/`@Controller` endpoints preserving exact method/path/status/body |
| `call.receive` / `call.respond` | Request DTO binding and response DTOs; explicitly test unknown fields, defaults, explicit nulls, enums, decimal strings, and malformed JSON |
| `ContentNegotiation` | Configured Jackson/Kotlin module or kotlinx.serialization converter with matching behavior |
| `StatusPages` and `ApiException` | `@RestControllerAdvice`, typed domain exceptions, JSON error envelope and generic internal-error mapping |
| Ktor JWT authentication | Spring Security stateless filter chain/custom JWT authentication converter; validate signature, issuer, subject, role, `sid`, expiry, and active server session |
| Role checks and `principalOrThrow` | Method/request authorization plus service-level ownership checks; preserve not-found privacy behavior |
| Ktor rate limiter | Spring filter/interceptor or dedicated limiter preserving keying, limits, and 429 response |
| Ktor CORS | Spring Security/MVC CORS configured by environment; ensure preflight requests work with authorization and idempotency headers |
| Ktor WebSockets | Spring WebSocket handler/configuration, same endpoint/frame JSON and event triggers |
| Ktor application lifecycle jobs | Managed scheduler/worker lifecycle with cancellation, retry, single Telegram polling ownership, and readiness ordering |
| Ktor test host | Spring Boot integration tests using MySQL test DB and actual security/serialization configuration |
| Ktor fat JAR packaging | Spring Boot executable JAR and updated Docker build/copy/entrypoint |

Do not replace an existing behavior with a superficially similar Spring default.
For example, Spring's default error JSON, Jackson null/default handling, session
creation, method authorization, CORS policy, and scheduling semantics may differ.

## 8. Migration sequence

Perform these steps when implementation is explicitly started; they are not
being performed as part of this documentation task.

1. **Freeze the baseline.** Run server tests against a dedicated disposable
   MySQL test database; record the current API responses, migrations, runtime
   environment, and build/deploy commands. Never use development or production
   databases for destructive tests.
2. **Choose module and persistence strategy.** Decide whether Spring replaces
   Ktor inside `:server`, or is introduced as a parallel module during
   cutover. Resolve transaction integration before porting service/repository
   code.
3. **Port startup/configuration.** Bind and validate all variables, preserve
   fail-closed production behavior, configure Hikari/Flyway, define lifecycle
   and health/readiness semantics, and keep secret sources outside clients.
4. **Port serialization and error handling.** Implement response/error DTOs,
   null/default/unknown-field policy, and stable HTTP status codes. Add focused
   converter and exception tests.
5. **Port security before protected APIs.** Implement JWT verification,
   server-side session activity checks, role/ownership policies, public-route
   exceptions, CORS, and rate limiting. Test revoked tokens and account
   deactivation, not only valid login.
6. **Port domain services and routes.** Keep current service rules and DTOs;
   migrate auth, hotels/menu, orders, notifications, admin, push, and ImageKit.
   Keep database authority for role, ownership, price, inventory, and order
   transitions.
7. **Port stateful integrations.** Add WebSockets, Firebase, Telegram login,
   bot polling/outbox and retention. Use idempotent/transactional writes and
   never run duplicate pollers.
8. **Port OpenAPI and integration tests.** Update the hand-maintained
   `documentation.yaml` for route changes only; otherwise confirm it still
   matches actual responses. Run all existing behavioral tests against Spring.
9. **Update packaging/deployment.** Update [`server/build.gradle.kts`](server/build.gradle.kts),
   root Gradle plugin/dependency catalog as needed, [`Dockerfile`](Dockerfile),
   README commands, CI workflows, environment sample, health checks, and
   deployment notes.
10. **Cut over without schema reset.** Deploy against the existing compatible
    MySQL schema, monitor errors and integrations, and keep a rollback path to
    the previous server artifact. Do not run Ktor and Spring Telegram pollers
    simultaneously for one bot.

## 9. Required parity and regression tests

Current tests are under
[`server/src/test/kotlin/dev/livin/nammaoorufood`](server/src/test/kotlin/dev/livin/nammaoorufood).
Port their behavioral intent, not just test names:

- `AuthTest`: registration validation/duplicate handling, owner role, login,
  password hashing, protected roles, refresh rotation, logout revocation,
  login limiting, seed settings, malformed bodies.
- `TelegramInitDataTest`: valid signed data, tampering, duplicate keys,
  stale/future data, Telegram account reuse.
- `HotelTest`: approval visibility, name/address search, hours including
  overnight windows, openness, menu visibility, owner isolation, price and
  image validation, pagination.
- `OrderTest`: server pricing and historical snapshots, closed hotels,
  out-of-hours ordering, invalid/unavailable/foreign items, quantities,
  idempotency including concurrent retries, customer order isolation/history.
- `OwnerOrderTest`: full lifecycle and same order ID, customer cancellation
  constraints, invalid/concurrent transitions, owner-only scope, push-token
  ownership, dashboard and sales reports.
- `NotificationTest` and `CustomerPushNotificationTest`: notification
  idempotency/privacy/read behavior, active-order states and push content.
- `AdminTest`: admin-only access, customer search/deactivation/session revoke,
  password reset, order filters and report date boundaries.
- `ImageKitTest`: signature test vector, token expiry/uniqueness, HTTPS
  validation, owner-only endpoint, private key never returned, no-store.
- `TelegramBotTest` and `TelegramConfigTest`: order receipts, bot commands,
  cancellation, notification text, Mini App URL/button rules, environment
  precedence, retry/delivery/outbox behavior.
- `Phase9Test` and `ApplicationTest`: required config, unknown environment
  fail-closed behavior, schema mappings, Swagger gating, non-disclosing health,
  retention, migration startup.

Add Spring-specific tests for transaction rollback, exception-to-error mapping,
CORS preflight, WebSocket frames, scheduler shutdown, multi-instance worker
configuration, and persistence locking. Run tests only with a dedicated
disposable MySQL database (the current suite uses `SERVER_TEST_DB_URL`, default
`nammaoorufood_test`).

Suggested parity checklist before cutover:

- [ ] Same route/method matrix, status codes, JSON fields, enum values, and
      error envelope.
- [ ] Same JWT issuer/algorithm/claims and immediate revocation semantics.
- [ ] Same business/ownership rules, server pricing and order ID semantics.
- [ ] Same database schema and UTC handling; Flyway migration passes on an
      existing database without data loss.
- [ ] Same idempotency, refresh rotation, stock, order-locking, and atomic
      notification/outbox behavior under concurrency.
- [ ] Same WebSocket and push behavior; Firebase remains optional only where
      current environment rules permit.
- [ ] Telegram signing, polling offset, per-user delivery ordering, retry,
      cancellation, and one-poller rule verified.
- [ ] ImageKit signature and secret-exposure tests pass.
- [ ] Container builds and starts with explicit production config; health
      check succeeds only after required startup work.
- [ ] KMP JVM tests, Android/iOS/desktop/web clients, and Telegram Mini App
      continue to use the unchanged API origins/contracts.

## 10. Existing implementation details to review during migration

These are observations from current source, not a request to change them as part
of this documentation task:

- `AuthRoutes.kt` prints the Telegram login request, which contains raw
  `initData`; `TelegramInitData.kt` also prints a verified Telegram identity.
  Do not reproduce these prints in Spring. Treat raw init data and identities
  as sensitive; log neither token nor credential payload.
- `ServerEventBus` is process-local and its WebSocket endpoint currently has no
  authentication. Spring migration should preserve this only intentionally;
  document any planned access-control or cross-instance behavior change.
- Telegram polling is an in-process worker and must have a single active
  poller per bot. A horizontally scaled Spring deployment needs explicit worker
  ownership/leader strategy or a single enabled instance.
- Current owner FCM send failures are logged and do not roll back an already
  placed order. Push is a best-effort side effect; maintain that distinction
  from transactionally persisted notifications/outbox records.
- `telegram_outbox` uses database locking/leases and stores message content.
  Keep delivery attempts, ordering, retention, and privacy boundaries explicit.
- `logback.xml` currently sets root logging to TRACE. Revisit production log
  levels and redaction during migration; never log passwords, tokens, private
  keys, raw Telegram data, or push credentials.

## 11. Build and deployment files to update during implementation

The server build uses Kotlin/JVM and Spring Boot in
[`server/build.gradle.kts`](server/build.gradle.kts). The version catalog is
[`gradle/libs.versions.toml`](gradle/libs.versions.toml). The root build
declares plugins with `apply false` in [`build.gradle.kts`](build.gradle.kts).
Ktor remains in the project for KMP client networking and the test-only HTTP
proxy; it is no longer the server runtime.

The Dockerfile builds `:server:bootJar` and copies the resulting
`server/build/libs/server.jar`. CI runs the server tests and builds the same
executable Spring Boot JAR.

The README's local server, test database, environment/security, deployment, API
URL, and integration instructions must be updated after implementation. The
Spring service must retain explicit `APP_ENV`, server-only ImageKit/Firebase/
Telegram secrets, production CORS origins, and TLS/database deployment
requirements.

# Security Policy & Production Hardening — Syncora

## Authentication & Token Lifecycle

- **Password Storage**: Passwords are hashed using **BCrypt** (`BCryptPasswordEncoder`). No plaintext passwords or unsalted digests are stored.
- **Access Tokens (JWT)**: Stateless HMAC-SHA256 (`HS256`) JWTs signed using a 256-bit+ key injected via `APP_JWT_SECRET` / `JWT_SECRET`. Tokens embed `sub`, `roles`, `typ=access`, `jti`, `iat`, and `exp`.
- **Refresh Tokens**: Opaque 48-byte CSPRNG tokens returned once on login/activation/registration (`refreshToken`), stored exclusively as **SHA-256** hashes in the PostgreSQL `refresh_tokens` table, rotated on every `/api/auth/refresh` call, and revoked on `/api/auth/logout` or reuse detection.
- **Invalid/Expired JWT Handling**: `JwtAuthFilter` rejects malformed, tampered, or expired Bearer tokens on protected endpoints with `401 Unauthorized` JSON (without stack traces). Unauthenticated requests to protected routes are blocked before controller execution (`403 Forbidden`).

## Production Guardrails (`ProdSecurityValidator`)

When `SPRING_PROFILES_ACTIVE=prod` is active, Syncora validates at startup and fails fast if:
- `APP_JWT_SECRET` / `JWT_SECRET` is blank, shorter than 32 bytes, or matches any known dev/test placeholder.
- `app.auth.dev-mode` is enabled (`true`).
- `spring.h2.console.enabled` is enabled (`true`).

## Role-Based Access Control (RBAC) & Project Ownership

- **Platform & Workspace Roles**: `ADMIN`, `ORGANIZATION_OWNER`, `ORGANIZATION_ADMIN`, `PROJECT_MANAGER`, `TEAM_MEMBER` (with backward-compatible alias mapping for `WORKER`), `CLIENT`, `VENDOR`, and scoped `API_CLIENT`.
- **Method-Level Security (`@PreAuthorize`)**: Project creation/modification/deletion, task assignments, dependency graphs, cost/budget approvals, vendor imports, schedule optimization, and Actuator metrics enforce role-based access control.
- **Project Ownership & Task Assignment Checks (`ProjectAuthorizationService`)**: When a project has an assigned `manager`, non-admin `PROJECT_MANAGER` users cannot modify or delete projects managed by another user (`403 Forbidden`). `TEAM_MEMBER` / `WORKER` users can only update tasks assigned to them.
- **Multi-Tenant Isolation (`TenantFilter` + `TenantContext`)**: Every scoped query and mutation verifies organization membership via `X-Organization-Id` or primary workspace resolution.

## Brute-Force & Abuse Protections

- **IP Sliding-Window Rate Limiting (`LoginRateLimitFilter`)**: Limits `POST /api/auth/login` and `POST /api/auth/password-reset/request` per client IP (`429 Too Many Requests` + `Retry-After` header).
- **Account Lockout**: 5 consecutive failed logins trigger a 15-minute account lockout (`locked_until`).

## Transport, Headers, CORS & CSRF

- **HTTP Security Headers**: `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` (when H2 console is disabled in `test`/`prod`), `Strict-Transport-Security`, `Referrer-Policy: strict-origin-when-cross-origin`, and `Permissions-Policy`.
- **CORS**: Explicit origin allow-list configured via `CORS_ALLOWED_ORIGIN` (`allowed-methods: GET, POST, PUT, PATCH, DELETE, OPTIONS`).
- **CSRF**: Disabled intentionally for stateless Bearer JWT / API-Key APIs (no authentication cookies are set or accepted).

## Frontend Token Storage & XSS Trade-Offs

- **Current Design**: The React SPA stores the active session object (`token`, short-lived access JWT; `refreshToken`, opaque refresh token; and basic user profile metadata) in browser `localStorage` (`prs_user`, `prs_current_org_id`) and sends `Authorization: Bearer <token>` headers rather than ambient cookies.
- **Why / Trade-Offs**:
  - **Pros**: Immune to Cross-Site Request Forgery (CSRF), compatible with cross-origin SPA hosting (`https://tipoponi.github.io` -> cloud API domain), and avoids third-party cookie blocking in modern browsers.
  - **Trade-Off (XSS Exposure)**: Unlike `HttpOnly; Secure; SameSite=Strict` cookies, `localStorage` is readable by same-origin JavaScript if an XSS vulnerability is ever introduced.
- **Compensating Controls**:
  - Strict React JSX auto-escaping (no `dangerouslySetInnerHTML` usage in application views), Content Security Policy (`X-Content-Type-Options: nosniff`, `X-Frame-Options`), short-lived access JWT defaults (`15m` in `prod`), single-use rotating refresh tokens with reuse revocation (`POST /api/auth/logout` + reuse detection), and server-side token revocation on logout.
  - Future migration path to `HttpOnly` refresh cookies (`Path=/api/auth/refresh`) with CSRF double-submit tokens is tracked in `ROADMAP.md` for strict zero-script-readable session compliance.

## Reporting a Vulnerability

Do **not** open public GitHub issues with credentials, exploit payloads, or production stack traces. Contact the repository maintainer directly via private security advisory or email.

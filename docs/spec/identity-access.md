# Identity & Access (#24)

Who may see and do what in the Onboarding Readiness Copilot, and how login works.

## Identity provider: Keycloak, configured as code

- **Keycloak 26.8.2** is the identity provider, started locally with `docker compose up -d keycloak`
  (http://localhost:8081, health on :9001). There is no hosted or shared Keycloak: the brief allows only mocked
  integrations, so every teammate runs the same local one.
- **Realm as code:** everything lives in [`keycloak/realm-onboarding.json`](../../keycloak/realm-onboarding.json),
  written by hand and imported on start (`--import-realm`). Nobody clicks through the admin console. **Only the auth
  owner edits this file.** After pulling a realm change, run `scripts/keycloak-reset.sh`.
- Realm `onboarding` contains:
  - The **six realm roles** from the brief (§2).
  - The confidential client **`onboarding-copilot`**: authorization-code flow with PKCE only, redirect
    `http://localhost:8080/login/oauth2/code/keycloak`, post-logout redirect `http://localhost:8080/`.
  - **Protocol mappers:** realm roles become the multivalued claim **`roles`**, and the user attribute **`case_id`**
    becomes the claim `case_id`. Both are in the ID token, the access token and userinfo.
  - A **declarative user profile** that declares `case_id`, which only admins can view or edit. Keycloak 26 drops
    attributes that are not declared.
  - **Seven fictional demo users** (see below).
  - The client **`onboarding-ci`**: public, direct access grants only. It exists **only** so the CI smoke test can
    fetch tokens. It would not exist in production.
- **No secrets in git.** The realm file contains only the placeholders `${KC_CLIENT_SECRET}` and `${DEMO_PASSWORD}`.
  Keycloak resolves them from the environment at import; this was verified by logging in with the `.env` password,
  while the literal placeholder is refused. Real values live only in `.env`, which is gitignored and documented in
  `.env.example`. `RealmFileTest` fails the build if a real value appears in the file.

## Demo users (fictional)

All demo users share the password `DEMO_PASSWORD` from `.env`. It is a demo value, not a real credential.

| Username | Role | `case_id` |
|---|---|---|
| `coordinator` | PMO_COORDINATOR | – |
| `techlead` | TECHNICAL_LEAD (composite, includes TECH_LEAD) | – |
| `linemanager` (Sara Neri, Leo's manager in `employees.json`) | LINE_MANAGER | – |
| `hr` | HR | – |
| `management` | MANAGEMENT | – |
| `leo.marin` | EMPLOYEE | ONB-002 |
| `eva.stone` | EMPLOYEE | ONB-005 |

## Token claims (contract for the role dashboards, #58)

Every client of the realm (`onboarding-copilot`, the public Angular client `onboarding-web`, and the CI-only
`onboarding-ci`) puts these claims in the **ID token, the access token and userinfo**:

| Claim | Type | Who has it | Example |
|---|---|---|---|
| `roles` | string[] | everyone | `["EMPLOYEE"]`; the Technical Lead gets `["TECHNICAL_LEAD","TECH_LEAD"]` |
| `display_name` | string | everyone | `"Leo Marin"`, `"Sara Neri"` |
| `case_id` | string | EMPLOYEE users only | `"ONB-002"` |
| `manager_name` | string | LINE_MANAGER users only | `"Sara Neri"` (the `manager` in `employees.json`) |
| `preferred_username` | string | everyone (standard) | `"leo.marin"` |

Notes:

- **The Technical Lead role.** `TECHNICAL_LEAD` is the name the dashboards use. It is a composite role that includes
  `TECH_LEAD`, the authority the backend checks. One assignment gives both names in the token, and `/api/me` lists
  both as well.
- **Where the claims come from.** `display_name`, `case_id` and `manager_name` are user attributes, declared in the
  realm's user profile so only an admin can see or change them. Protocol mappers copy them into the tokens.
- **Angular client `onboarding-web`.** It is public, uses the authorization-code flow with **PKCE (S256)**, and
  redirects to `http://localhost:4200/*`. It has no secret. Keycloak refuses a request without a PKCE challenge, and
  any other redirect URI.
- **Checked automatically.** `scripts/keycloak-smoke.sh`, which runs in CI, checks every claim for every demo user.
  `RealmFileTest` checks that every client has the four mappers and that the Line Manager stands for a real tracker
  manager.

## Role → permission matrix

| Role | Can see | Can do |
|---|---|---|
| **PMO_COORDINATOR** | all cases, actions board, audit log, data quality | **the final human decision** (Accept / Override / Request info), re-run analysis, copy follow-up drafts |
| **TECH_LEAD** | all cases | record a **technical validation** of readiness; **no final decision** (403) |
| **LINE_MANAGER** | all cases, read-only | add a **note on a practical blocker** |
| **HR** | case header, start / movement info, checklist items 1–3, data quality | – |
| **MANAGEMENT** | dashboard, risk overview, actions board, audit log (all read-only) | – |
| **EMPLOYEE** | **only their own case** (`case_id`): pending actions, access status, readiness expectations | – |

The matrix is enforced in three layers:

- **On the server**, with `@PreAuthorize` on every API endpoint, plus a case-ownership check for EMPLOYEE.
  Another person's case returns `403`, including its evidence, decisions and inputs.
- **In the UI**, which hides what would be refused. It reads `GET /api/me`, which returns the role, `case_id`, the
  login mode and the permissions (`decisions:write`, `validation:write`, `notes:write`, `actions:read`,
  `audit:read`, ...).
- **In tests:** `RoleMatrixTest` covers every row through the real filter chain with Keycloak-shaped logins.

| Endpoint | Roles |
|---|---|
| `GET /api/cases` | all six (EMPLOYEE: own case only) |
| `GET /api/cases/{id}` | all six (EMPLOYEE: own; HR: reduced view) |
| `GET /api/cases/{id}/evidence/{ev}`, `/decisions`, `/inputs` | all except HR (EMPLOYEE: own) |
| `POST /api/cases/{id}/decisions` | PMO_COORDINATOR |
| `POST /api/cases/{id}/analyze` | PMO_COORDINATOR |
| `POST /api/cases/{id}/technical-validations` | TECH_LEAD |
| `POST /api/cases/{id}/notes` | LINE_MANAGER |
| `GET /api/actions`, `GET /api/audit` | PMO_COORDINATOR, MANAGEMENT |
| `GET /api/cases/{id}/audit` | PMO_COORDINATOR, MANAGEMENT, TECH_LEAD |
| `GET /api/data-quality` | PMO_COORDINATOR, HR |
| `GET /api/ai/traces/*`, `/api/ai/evaluation` | PMO_COORDINATOR, TECH_LEAD |
| `GET /api/me`, `/api/meta`, `/api/ai/status` | any logged-in user |
| `/actuator/health` | public |

## Human in the loop, bound to roles

- **The official readiness status changes only through the PMO Coordinator's decision.** "AI proposes, people
  decide" is enforced by role, not just by convention.
- **The Technical Lead validates; they do not decide.** A technical validation (`POST .../technical-validations`)
  becomes:
  - an evidence item `TV-<n>` from `TECHNICAL_LEAD`, and
  - a `READINESS_CLAIM` fact (origin `HUMAN`).

  The Conflict Resolver's authority matrix weighs it highest on technical readiness. Example: after `techlead`
  validates Eva as Final Ready, the conflict resolves to Final Ready, citing `TV-1`. The status stays unofficial
  until the coordinator accepts it. This matches brief §8: final readiness rests on observed execution and
  technical-owner validation.
- **The Line Manager's blocker notes** become evidence `LM-<n>` from `LINE_MANAGER`. No fact is invented from free
  text.
- **Every audited action is signed with the authenticated username and role**, for example
  `coordinator (PMO_COORDINATOR)`. This covers decisions, re-analyses, validations and notes. A name typed into a
  request is ignored.

## Front door: landing page and themed login (#93)

- **`/welcome` is public.** It is the Angular landing page: the product, the six roles, "how it works", a trust strip
  and the demo usernames (never the password). It holds no case data. `GET /api/meta` (AI badge), the Angular shell
  and its static files are public too. Everything else needs a login: pages without a session redirect to
  `/welcome`, and `/api/*` answers `401`.
- **Sign in** goes to `/sign-in`. That starts the Keycloak login, or opens the local form in local mode.
- **After login** everyone lands on `/my-dashboard`, the dashboard of their role.
- **Logged-in visitors** to `/welcome` go straight to `/my-dashboard`.
- **Logout** ends the Keycloak session and returns to `/welcome`.
- **Themed login.** Keycloak shows the `quadcore` login theme (`keycloak/themes/quadcore`, parent `keycloak.v2`,
  selected by `"loginTheme"` in the realm):
  - a split screen, with the navy brand panel and the three steps on the left and the login card on the right;
  - the app's palette, with self-hosted Bricolage Grotesque and IBM Plex Sans (OFL licences included);
  - Keycloak's own form fields, errors and aria markup, restyled only;
  - one short entrance motion, switched off by `prefers-reduced-motion`.
- **Docker.** Compose mounts the theme at `/opt/keycloak/themes`, with `:z` for SELinux and podman.
- **Dev server.** The client also allows the redirect `http://localhost:4200/login/oauth2/code/keycloak`, so the
  `npm start` dev server can log in.

## Login in the app (Spring Security 7)

- **OIDC login.** `oauth2Login` uses the authorization-code flow. The client registration is built from settings,
  not discovery, so the app starts while Keycloak is down. Inside Docker, the browser uses `KEYCLOAK_URL` and the app
  uses `KEYCLOAK_INTERNAL_URL`.
- **Role mapping.** A `GrantedAuthoritiesMapper` turns the `roles` claim into `ROLE_<NAME>`. `CurrentUser` exposes
  `case_id`, the name and the roles for both login modes.
- **Unauthenticated requests.** Page requests are redirected to Keycloak. `/api/**` answers `401`, and the UI
  reloads into the login.
- **Logout** is RP-initiated: it ends the Keycloak session and returns to `/`.
- **CSRF stays on.** The token is in cookie `XSRF-TOKEN` and header `X-XSRF-TOKEN`, which Angular's HttpClient sends
  automatically. Only requests with an `Authorization` header (HTTP Basic from scripts or CI) skip it, because they
  carry no cookie.

## Fallback: `local` mode (protects the demo)

If Keycloak is down, run in one line:

```bash
APP_AUTH_MODE=local DEMO_PASSWORD=... ./mvnw spring-boot:run      # or SPRING_PROFILES_ACTIVE=local-users
```

- **What it does:** form login (plus HTTP Basic) with the **same usernames, roles and case ids** as the realm, and
  the password from `DEMO_PASSWORD`. No Keycloak is needed.
- **How you can tell:** the sidebar badge says **"Auth: Local fallback"** instead of **"Auth: Keycloak"**.
- **Kept in sync:** `RealmFileTest` checks that the fallback users match the realm file.

## Guardrails

- **No secrets or passwords in git:** placeholders only, `.env` is gitignored, and CI uses repo secrets or random
  per-run values.
- **Fictional users only:** all demo users come from the fictional dataset. No real employee data and no real IdP.
- **Local Keycloak only:** no connection to any hosted Keycloak.
- **Demo-only client:** `onboarding-ci` and direct access grants exist only for the CI smoke test.

## Limitations

- **Demo users live in the realm file.** A real deployment would federate the company IdP and drop `onboarding-ci`.
- **Employee scoping:** an employee is linked to one case through `case_id`. A real system would map users to
  employee records.
- **Tested without Docker locally:** this machine had no Docker, so the realm was tested with the Keycloak 26.8.2
  zip using the same file, ports and environment. CI runs the compose service.

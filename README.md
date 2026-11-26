<div align="center">

# 🧭 Onboarding Readiness Copilot

### *"Is this person actually ready to work independently?"*
**An evidence-based copilot for onboarding & knowledge-transfer coordinators.**
**AI proposes. Rules decide. People confirm.**

![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring%20AI-2.1-6DB33F?logo=spring&logoColor=white)
![Angular](https://img.shields.io/badge/Angular-22-DD0031?logo=angular&logoColor=white)
![Claude](https://img.shields.io/badge/LLM-Claude%20Sonnet%205.5-D97757?logo=anthropic&logoColor=white)
![CI](https://github.com/MateosXhukellari/quad-core/actions/workflows/ci.yml/badge.svg)
![Offline-first](https://img.shields.io/badge/runs-offline%20by%20default-informational)

*Engineering Albania Student Hackathon 2026 · Employee Onboarding & Knowledge Transfer Challenge · Team H "QuadCore"*

**[📽️ Presentation (PDF)](docs/demo/Readiness-Copilot.pdf)** · **[🎬 Demo script](DEMO.md)** · **[📐 Specification](SPEC.md)** · **[🤖 AI agents](docs/spec/ai-agents.md)**

<img src="docs/screenshots/pmo-today.png" alt="The PMO coordinator's Today screen: decisions waiting, pipeline, owners to chase, changes since the last look" width="100%">

[The problem](#the-problem-in-one-picture) · [What it does](#-what-it-does) · [A real journey](#-a-real-journey-leo-marin-onb-002) · [Screens](#️-screens) · [How it works](#️-how-it-works) · [Responsible AI](#-responsible-ai-by-design) · [Quick start](#-quick-start) · [Team](#-team-quadcore)

</div>

---

## The problem in one picture

Onboarding status lives in scattered emails, a spreadsheet tracker, chat messages and project folders. The tracker
says one thing; the evidence often says another:

| The tracker says | What the evidence actually shows |
|---|---|
| Leo Marin: **"Access Pending"** | 3 accounts requested 07-Oct. On 14-Oct: Nova VPN *active* (but nobody confirmed it works), Orion Portal *awaiting application-owner approval*, Helix Service Desk *not provisioned*. |
| Eva Stone: **"Ready with Support"** | The Technical Lead says *Ready with Support*; the Line Manager says *onboarding closed*. Which one counts? |
| Iris Moon: **"On Track"** | Last update 20-Sep. Nothing since. |
| Theo Park: **"Blocked"** | No evidence of any blocker at all. |

The **Onboarding Readiness Copilot** reads the tracker *and* the evidence, finds what is missing, stale or
contradictory, suggests a readiness level **with the quotes that support it**, and proposes concrete next actions
with owners and due dates. A human coordinator makes the final call.

---

## ✨ What it does

- 🔍 **Reveals gaps, not just data.** Eight deterministic rules: missing project, missing manager, stale status,
  unanswered request, incomplete access, unverified status, no readiness date, no KT evidence. Plus coverage of the
  11-item onboarding & KT checklist.
- ⚖️ **Resolves conflicting updates.** A configurable source-authority matrix (Technical Lead > Line Manager > tracker
  > self-report for technical readiness; Access Support > PM > tracker > employee for access). Ties go to the newest
  evidence; anything unresolved goes to a human.
- 🎯 **Suggests readiness with evidence.** A suggested level and confidence, plus supporting, contradicting and missing
  evidence. Safety caps apply: no *Final Ready* without technical-owner validation, incomplete access caps at
  *Supported Execution*, missing project gives *Cannot Assess*.
- 🔑 **Tracks access properly.** *Requested ≠ approved ≠ active ≠ usable*, per system, with the request date, the latest
  signal and its source quote.
- ✅ **Plans the next action.** Each gap or conflict becomes an action with an owner role, a due date, a priority and a
  ready-to-copy email draft. The copilot **never invents people** and **never sends anything**.
- 🧑‍⚖️ **Keeps a human in charge.** The official status changes only through a coordinator decision (Accept /
  Override with a reason / Request more info), stored with a snapshot of the AI suggestion in an audit log.
- 🤖 **Uses AI where it adds value.** Claude extracts cited facts from free-text emails and writes explanations and
  drafts. Every output is validated, traced and has a deterministic fallback.

---

## 🎬 A real journey: Leo Marin (ONB-002)

Output from `GET /api/cases/ONB-002`, captured from the running app in offline mode:

> **Tracker:** Access Pending · **Suggested:** Pre-Onboarding (confidence MEDIUM) · **Risk:** HIGH · **Blocked:** yes

**What's wrong**

| Severity | Finding |
|---|---|
| 🔴 HIGH | Helix Service Desk: not provisioned |
| 🔴 HIGH | Orion Portal: awaiting application-owner approval |
| 🟠 MEDIUM | Nova VPN: active, but usability not confirmed |

**Evidence behind it:** *"Orion Portal is still awaiting application-owner approval."* (Access Support, 14-Oct, `EV-02`)

**What to do next**

| Owner | Due | Priority | Action |
|---|---|---|---|
| Access Support | 15-Oct | HIGH | Provision Leo's Helix Service Desk account (requested 07-Oct) |
| Access Support | 15-Oct | HIGH | Chase the Orion Portal application-owner approval (requested 07-Oct, still pending 14-Oct) |
| Line Manager | 19-Oct | MEDIUM | Confirm with Leo that Nova VPN actually works |

Each action comes with a draft email that quotes the evidence. The coordinator reviews it, copies it and sends it.

### And Eva Stone (ONB-005): a conflict resolved, then explained

> Technical Lead says *Ready with Support* **[EV-03]**; Line Manager says *Independent / Final Ready* **[EV-04]**.
> Technical Lead has higher authority for technical readiness (Technical Lead 100 > Line Manager 60 > PMO Tracker 40),
> so the suggestion is **Ready with Support** until Eva's readiness is validated by the technical owner.

---

## 🖥️ Screens

An Angular 22 UI, served by the same Spring Boot app on http://localhost:8080. Each role signs in and lands on its own
dashboard. Large type and high contrast make it readable on a projector, and colour is never the only signal.

### The PMO coordinator's day

<table>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/pmo-today.png" alt="Today screen" width="100%"><br><b>Today</b> <code>/dashboard/coordinator</code><br>Decisions waiting, the readiness pipeline, owners to chase and what changed since you last looked.</td>
<td width="50%" valign="top"><img src="docs/screenshots/pmo-cases.png" alt="Cases list" width="100%"><br><b>Cases</b> <code>/</code><br>Every case, highest risk first. The tracker status sits next to what the evidence says, with stale, mismatch and blocked flags.</td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/pmo-next-actions.png" alt="Next actions board" width="100%"><br><b>Next actions</b> <code>/actions</code><br>The chase list across all cases, grouped by owner role. Every action has a due date and a draft to copy. Nothing is sent automatically.</td>
<td width="50%" valign="top"><img src="docs/screenshots/pmo-meeting-mode.png" alt="Meeting mode" width="100%"><br><b>Meeting mode</b> <code>/dashboard/coordinator/meeting</code><br>Runs the PMO meeting case by case: decide, assign or skip with one key. Assignments go into the minutes.</td>
</tr>
</table>

### Inside a case

<table>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/case-brief.png" alt="Copilot brief" width="100%"><br><b>Copilot brief</b><br>What it found, what it suggests, the next step and how sure it is. Every claim carries its source id (<code>EV-05</code>, <code>TRK-ONB-009</code>).</td>
<td width="50%" valign="top"><img src="docs/screenshots/case-readiness.png" alt="Readiness ladder" width="100%"><br><b>Readiness</b><br>The suggested level on the readiness ladder, its confidence and the evidence that would raise it.</td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/case-conflict.png" alt="Conflicting updates" width="100%"><br><b>Conflicting updates</b><br>The winning source, the overruled claim, the authority rule that decided it and an AI-drafted explanation.</td>
<td width="50%" valign="top"><img src="docs/screenshots/case-access.png" alt="Access matrix" width="100%"><br><b>Access</b><br>Requested ≠ approved ≠ provisioned ≠ usable, per system, each with the latest quote and its source.</td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/case-timeline.png" alt="Evidence timeline and checklist" width="100%"><br><b>Evidence timeline and checklist</b><br>Every source the analysis used, oldest first, and the 11-item onboarding & KT checklist.</td>
<td width="50%" valign="top"><img src="docs/screenshots/case-decision.png" alt="Coordinator decision" width="100%"><br><b>Your decision</b><br>Accept, Override (reason required) or Request info. The AI suggestion is never official until the coordinator decides.</td>
</tr>
<tr>
<td colspan="2" valign="top"><img src="docs/screenshots/pmo-audit-log.png" alt="Audit log" width="100%"><br><b>Audit log</b> <code>/audit</code><br>Every decision and re-analysis, newest first, stored with a snapshot of the AI suggestion. Entries are never edited or deleted.</td>
</tr>
</table>

### A view for every role

<table>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/employee-home.png" alt="Employee dashboard" width="100%"><br><b>Employee</b><br>Where I stand, who helps me and what is still missing. Employees see only their own case.</td>
<td width="50%" valign="top"><img src="docs/screenshots/employee-access.png" alt="Employee access steps" width="100%"><br><b>Employee: my access</b><br>Each system step by step. "I can use this system" sends a self-report to the PMO.</td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/hr-start-movement.png" alt="HR dashboard" width="100%"><br><b>HR</b><br>Who started correctly: dates, movement, project and role confirmed (checklist C01–C03).</td>
<td width="50%" valign="top"><img src="docs/screenshots/line-manager-team.png" alt="Line manager dashboard" width="100%"><br><b>Line Manager</b><br>The blockers you can remove for your team. What you send becomes evidence on the case.</td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/screenshots/management-overview.png" alt="Management overview" width="100%"><br><b>Management</b> <code>/dashboard/management</code><br>Readiness, risk and delays across all cases. Read-only, and every number opens the cases behind it.</td>
<td width="50%" valign="top"><img src="docs/screenshots/management-intervene.png" alt="Where to intervene" width="100%"><br><b>Management: where to intervene</b><br>Risk by readiness level, risk by project and the areas that need intervention.</td>
</tr>
</table>

The 9-minute demo script is in [`DEMO.md`](DEMO.md), and the presentation is in [`docs/demo/Readiness-Copilot.pdf`](docs/demo/Readiness-Copilot.pdf).

---

## 📊 All 10 cases at a glance

From `GET /api/cases`, highest risk first (offline mode, as-of date 2026-10-14):

| Case | Employee | Tracker says | Copilot suggests | Confidence | Risk | Gaps | Conflicts | Actions |
|---|---|---|---|---|---|---|---|---|
| ONB-003 | Nora Venn | On Track | **Cannot Assess** ⏰ stale | LOW | 🔴 HIGH | 4 | 0 | 3 |
| ONB-002 | Leo Marin | Access Pending | Pre-Onboarding | MEDIUM | 🔴 HIGH | 3 | 0 | 3 |
| ONB-007 | Iris Moon | On Track | **Shadowing** ⏰ stale | LOW | 🔴 HIGH | 3 | 0 | 3 |
| ONB-009 | Lina West | KT Started | **Cannot Assess** | LOW | 🔴 HIGH | 3 | 0 | 3 |
| ONB-004 | Aron Bell | KT Started | Shadowing | LOW | 🔴 HIGH | 2 | 0 | 2 |
| ONB-008 | Theo Park | Blocked | **Cannot Assess** | LOW | 🔴 HIGH | 2 | 0 | 2 |
| ONB-005 | Eva Stone | Ready with Support | Ready with Support | HIGH | 🔴 HIGH | 0 | 1 | 1 |
| ONB-010 | Owen Hart | Partially Ready | Partially Ready | MEDIUM | 🟠 MEDIUM | 1 | 1 | 2 |
| ONB-001 | Mila Rowan | Shadowing | Shadowing | LOW | 🟠 MEDIUM | 1 | 0 | 1 |
| ONB-006 | Noah Lane | Pre-Onboarding | Pre-Onboarding | MEDIUM | 🟢 LOW | 0 | 0 | 0 |

At least four of the ten tracker statuses (Nora and Iris "On Track", Lina "KT Started", Theo "Blocked") are not
supported by the evidence.

---

## 🏗️ How it works

Seven agents in a pipeline. Each one has a single responsibility and a typed contract (`domain/`).
Deterministic agents make the decisions; the LLM only reads free text and writes explanations.

```mermaid
flowchart LR
    T[(Tracker<br/>10 rows)] --> I
    E[(Evidence<br/>8 emails/notes)] --> I
    I[1 · Ingestion<br/><i>normalise + validate</i>] --> X[2 · Evidence Extractor<br/><b>LLM</b> → cited facts]
    X --> G[3 · Gap Detector<br/><i>8 rules + checklist</i>]
    X --> C[4 · Conflict Resolver<br/><i>authority matrix</i>]
    G --> R[5 · Readiness Assessor<br/><i>caps + confidence</i>]
    C --> R
    G --> P[6 · Next-Action Planner<br/><i>owner mapping</i>]
    C --> P
    R --> H{{7 · Human Review<br/>coordinator decides}}
    P --> H
    C -. explanation .-> L((Claude))
    R -. rationale .-> L
    P -. email drafts .-> L
    H --> A[(Audit log<br/>H2 / PostgreSQL)]
```

| # | Agent | Decides with | Package |
|---|---|---|---|
| 1 | Ingestion | Code: parses, normalises, reports data-quality problems (never drops data) | `ingestion` |
| 2 | Evidence Extractor | **LLM**, validated: every fact must quote the source verbatim | `extraction` |
| 3 | Gap Detector | Rules: one class and one test per rule | `rules` |
| 4 | Conflict Resolver | Rules: `source-authority.json`; LLM only explains | `conflict` |
| 5 | Readiness Assessor | Rules: caps and confidence; LLM only writes the rationale | `readiness` |
| 6 | Next-Action Planner | Rules: `owner-mapping.json`; LLM only drafts emails | `planning` |
| 7 | Human Review | **The coordinator**: decisions + audit log (JPA; H2 or PostgreSQL) | `review` |

The `OnboardingPipeline` (`pipeline`) orchestrates the agents and caches results per case. The Angular UI
(`frontend/`) talks only to the JSON API below. Maven builds it into the jar, so there is one process and one port.

---

## 🤖 Responsible AI by design

| Guardrail | How |
|---|---|
| **Grounded** | Every extracted fact carries a quote that must be a *verbatim substring* of the source (≤ 25 words). A fabricated quote is rejected. |
| **Validated** | JSON Schema, enum checks, and the case id must match the evidence. Invalid output is retried once with the validator's feedback, then falls back to a hand-written fixture (confidence LOW). |
| **Non-decisive** | The LLM can only fill text fields (explanation, rationale, draft). Tests assert that the level, the winning source, owners and dates never change. |
| **No invented people** | Drafts that name anyone not involved in the action are rejected. |
| **No secrets** | Credential-like text is refused at extraction and in every output; the API key comes only from the environment and is never logged. |
| **Transparent** | Every fact and text shows its origin (`LLM` / `FIXTURE` / `FALLBACK` / `RULE`). Every AI call is traced with model, prompt version, latency and tokens. |
| **Robust** | At most 3 concurrent LLM calls, provider retries on 429/5xx, graceful fallback. **Offline mode** needs no network at all. |
| **Human-in-the-loop** | The tracker status changes only through a coordinator decision, stored with the AI suggestion snapshot. |

Details: [`SPEC.md`](SPEC.md) (full specification: every agent, data model, guardrails, evaluation) and [`docs/spec/ai-agents.md`](docs/spec/ai-agents.md) (AI agents in depth).

---

## 🚀 Quick start

**Requirements:** JDK 25. Nothing else: Maven comes with the wrapper, the database is embedded H2 by default (PostgreSQL via Docker Compose is optional), and the build
downloads its own Node.js to compile the Angular UI (the first build needs internet access and takes a minute or two
longer).

```bash
git clone https://github.com/MateosXhukellari/quad-core.git
cd quad-core
cp .env.example .env              # fill in KC_ADMIN_PASSWORD, KC_CLIENT_SECRET, DEMO_PASSWORD (ask the auth owner)
docker compose up -d keycloak     # login server on http://localhost:8081 (realm: keycloak/realm-onboarding.json)
set -a; . ./.env; set +a          # PowerShell: Get-Content .env | % { if ($_ -match '^([^#=]+)=(.*)$') { Set-Item "env:$($matches[1])" $matches[2] } }
./mvnw spring-boot:run            # Windows: mvnw.cmd spring-boot:run
```

Open **http://localhost:8080**: the public welcome page opens. Click **Sign in** (themed Keycloak login) and use a demo user, password `DEMO_PASSWORD`; you land on your role's dashboard. Each user has one role:
`coordinator` (PMO Coordinator, makes the decisions), `techlead`, `linemanager`, `hr`, `management`, and the employees
`leo.marin` / `eva.stone` (they see only their own case). Roles, permissions and the security design:
[docs/spec/identity-access.md](docs/spec/identity-access.md).

**Without Docker / Keycloak (fallback, one line):**
`APP_AUTH_MODE=local DEMO_PASSWORD=<pick one> ./mvnw spring-boot:run` uses form login with the same users and roles;
the sidebar then shows "Auth: Local fallback".

> **Realm rule:** only the auth owner edits `keycloak/realm-onboarding.json`. After pulling a realm change run
> `scripts/keycloak-reset.sh`.

After logging in: The app starts in **offline mode**, using hand-written fixtures. It gives the same
results every time and needs no API key. Good first stops: the dashboard, then **Leo Marin** (`/cases/ONB-002`, access
blocker) and **Eva Stone** (`/cases/ONB-005`, conflicting updates).

<details>
<summary><b>Turn on a live LLM (optional, any provider)</b></summary>

Pick a provider and give it its key. One provider is active at a time.

```bash
# Claude (default provider)
export ANTHROPIC_API_KEY=sk-ant-...            # PowerShell: $env:ANTHROPIC_API_KEY="sk-ant-..."
# OpenAI
export APP_AI_PROVIDER=openai OPENAI_API_KEY=sk-...
# Any OpenAI-compatible API (Groq, OpenRouter, DeepSeek, Together, LM Studio, vLLM ...)
export APP_AI_PROVIDER=openai OPENAI_API_KEY=... OPENAI_BASE_URL=https://api.groq.com/openai/v1 APP_AI_MODEL=llama-3.3-70b-versatile
# Google Gemini
export APP_AI_PROVIDER=google-genai GEMINI_API_KEY=...
# Mistral
export APP_AI_PROVIDER=mistral MISTRAL_API_KEY=...
# Local model with Ollama (no key; run `ollama pull llama3.1` first)
export APP_AI_PROVIDER=ollama

./mvnw spring-boot:run                          # badge shows e.g. "AI: LIVE (openai · gpt-4.1-mini)"
```

| `APP_AI_PROVIDER` | Key variable | Default model |
|---|---|---|
| `anthropic` (default) | `ANTHROPIC_API_KEY` | `claude-sonnet-5-5` |
| `openai` | `OPENAI_API_KEY` (+ optional `OPENAI_BASE_URL`) | `gpt-4.1-mini` |
| `google-genai` | `GEMINI_API_KEY` or `GOOGLE_API_KEY` | `gemini-2.5-flash` |
| `mistral` | `MISTRAL_API_KEY` | `mistral-small-latest` |
| `ollama` | none (`OLLAMA_BASE_URL`, default `http://localhost:11434`) | `llama3.1` |

`APP_AI_API_KEY` works as a provider-independent key for any of them. Prompts, guardrails, fallbacks and traces are the
same for every provider; only the `ChatModel` behind Spring AI's `ChatClient` changes.

</details>

<details>
<summary><b>Other ways to run: Docker, PostgreSQL, extra cases, tests, UI live reload</b></summary>

**Or with Docker (no JDK needed):**

```bash
docker build -t quad-core .
# a single container has no Keycloak, so use the local login fallback (same demo users)
docker run --rm -p 8080:8080 -e APP_AUTH_MODE=local -e DEMO_PASSWORD=... quad-core                         # offline
docker run --rm -p 8080:8080 -e APP_AUTH_MODE=local -e DEMO_PASSWORD=... -e ANTHROPIC_API_KEY=... quad-core # with Claude
```

**Or with PostgreSQL (Docker Compose):**

```bash
cp .env.example .env              # set DB_PASSWORD; optionally ANTHROPIC_API_KEY
docker compose up --build         # PostgreSQL 17 + the app on http://localhost:8080
```

Decisions and the audit log are stored in PostgreSQL (volume `pgdata`) and survive restarts. The schema comes from
versioned Flyway migrations (`src/main/resources/db/migration`); Hibernate only validates it. To use your own
PostgreSQL without Compose: `SPRING_PROFILES_ACTIVE=postgres DB_URL=jdbc:postgresql://host:5432/copilot DB_USER=... DB_PASSWORD=... ./mvnw spring-boot:run`.

**More cases to test with (fictional):**

```bash
APP_DATA_INCLUDE_MOCK=true ./mvnw spring-boot:run   # adds ONB-011..ONB-020, each exercising one rule path
```

**Run the tests:**

```bash
./mvnw verify
./mvnw verify -Dskip.installnodenpm -Dskip.npm    # backend only, skips the Angular build
```

**Work on the UI with live reload (needs Node 24+):**

```bash
./mvnw spring-boot:run                              # API on :8080
cd frontend && npm install && npm start             # UI on http://localhost:4200, /api proxied to :8080
```

</details>

<details>
<summary><b>Configuration</b></summary>

| Property / env var | Default | Meaning |
|---|---|---|
| `APP_AI_PROVIDER` (`app.ai.provider`) | `anthropic` | `anthropic`, `openai`, `google-genai`, `mistral` or `ollama` |
| Provider key (see table above) or `APP_AI_API_KEY` | (unset) | Enables LIVE mode. Never commit it. |
| `APP_AI_MODE` (`app.ai.mode`) | `auto` | `auto` = LIVE if the selected provider's key is set (Ollama needs none); `offline` forces fixtures |
| `APP_AI_MODEL` (`app.ai.model`) | provider default | Model id for the selected provider |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | Point the `openai` provider at any OpenAI-compatible API |
| `APP_AI_TEMPERATURE` | `0.0` | Sampling temperature (some reasoning models only accept `1`) |
| `APP_AI_MAX_CONCURRENT` | `3` | Max parallel LLM calls |
| `SPRING_PROFILES_ACTIVE` | (none) | `postgres` switches persistence from embedded H2 to PostgreSQL |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | `jdbc:postgresql://localhost:5432/copilot` / `copilot` / (required) | PostgreSQL connection, `postgres` profile only. Never commit the password. |
| `APP_DATA_INCLUDE_MOCK` (`app.data.include-mock`) | `false` | Also load 10 fictional test cases, ONB-011..ONB-020 ([`data/mock`](src/main/resources/data/mock/README.md)), shown with a **mock** chip |
| `app.reference-date` | `2026-10-14` | The "as-of" date of the dataset (the last day of the evidence) |
| `app.stale-days` | `7` | A tracker row older than this is stale |
| `app.unanswered-business-days` | `3` | A request with no reply after this many business days is unanswered |

</details>

---

## 🔌 API

<details>
<summary><b>REST endpoints</b> (the Angular UI uses only these)</summary>

| Method | Endpoint | Returns |
|---|---|---|
| `GET` | `/api/cases` | All 10 cases, highest risk first (dashboard summary) |
| `GET` | `/api/cases/{caseId}` | Full analysis: facts, findings, conflicts, access, checklist, readiness, actions, AI traces |
| `POST` | `/api/cases/{caseId}/analyze` | Re-runs the pipeline for one case (writes an audit entry) |
| `GET` | `/api/cases/{caseId}/evidence/{evidenceId}?quote=` | One evidence item, its body split around the cited quote (for highlighting) |
| `GET` · `POST` | `/api/cases/{caseId}/decisions` | Official decision + history · record Accept / Override / Request more info (400 if a rule is broken) |
| `GET` | `/api/cases/{caseId}/audit` · `/api/audit` | Audit entries for one case · the latest 200 overall |
| `GET` | `/api/actions` | Every next action, grouped by owner role |
| `GET` | `/api/meta` | AI mode, as-of date and display labels (used by the UI) |
| `GET` | `/api/ai/status` | AI mode, model, reason (for the LIVE/OFFLINE badge) |
| `GET` | `/api/ai/traces/{caseId}` | AI calls for a case: model, prompt version, latency, tokens, outcome |
| `GET` | `/api/ai/evaluation` · `/api/ai/evaluation.md` | Per-agent pass / retry / fallback / rate-limit counts |
| `GET` | `/api/data-quality` · `/data-quality` | Problems found while loading the tracker and evidence |
| `GET` | `/actuator/health` | Health check |

```bash
curl -s localhost:8080/api/cases/ONB-002 | jq '.findings[].title, .actions[].action'
```

</details>

---

## 🗂️ Project structure

<details>
<summary><b>Folder layout</b></summary>

```
src/main/java/al/hackathon/onboarding/
├── domain/        # the shared contract: records & enums (EmployeeCase, Fact, Finding, Conflict, ...)
├── ingestion/     # agent 1: tracker + evidence loading, data-quality report
├── extraction/    # agent 2: LLM + fixture extractors, FactValidator
├── rules/         # agent 3: one class per gap rule, checklist evaluator, access ledger
├── conflict/      # agent 4: authority-matrix resolver + LLM explainer
├── readiness/     # agent 5: rule-based assessor + LLM rationale writer
├── planning/      # agent 6: action planner + LLM draft writer
├── review/        # agent 7: human decisions + audit log (JPA)
├── pipeline/      # orchestrator
├── ai/            # Spring AI gateway, prompts, guardrails, traces, evaluation, concurrency cap
├── web/           # JSON API for the UI, deep-link forwarding to Angular, /data-quality page (Thymeleaf)
└── config/        # properties, JSON config loading
src/main/resources/
├── data/          # employees.json, evidence/EV-01..08.md, config/*.json, fixtures/extractions.json
├── prompts/       # versioned prompt templates (*.st)
└── schemas/       # fact.schema.json, the Evidence Extractor's output contract
frontend/          # Angular 22 UI (built into target/classes/static by Maven)
└── src/app/       # dashboard/, case-page/, actions/, audit/, role-dashboards/ (coordinator, tech lead,
                   # management), employee/, hr/, team/ (line manager), welcome/, ui/ (shared), api.ts
keycloak/          # realm with the demo users and roles
docs/
├── brief/         # the hackathon starter pack
├── demo/          # the presentation (Readiness-Copilot.pdf)
├── screenshots/   # the screenshots in this README
└── spec/          # agent, AI and identity specifications
```

</details>

---

## 🧪 Quality

- **Golden test:** the expected outcome for all 10 cases runs offline in CI.
- **One test per rule**, plus tests for the conflict resolver, readiness caps, planner, human review and the API.
- **Web-layer tests** (`WebLayerTest`, MockMvc) lock the demo path: Leo's blocker, Eva's conflict, the evidence
  highlight, decision validation, the audit log and the actions board.
- **AI guardrail tests** with a scripted LLM: fabricated quotes, invalid JSON, credentials, schema violations,
  rate limits, fallbacks, and "the LLM never changes a decision".
- **Real-key smoke test** (`LiveAiEvaluationTest`): runs only when `ANTHROPIC_API_KEY` is set.
- GitHub Actions runs `./mvnw verify` on JDK 25 for every push and PR.

---

## 🧩 Real vs simulated

| Real | Simulated / mocked |
|---|---|
| The full 7-agent pipeline, rules, conflict resolution, readiness caps, planning | The data: 10 fictional cases and 8 evidence items from the hackathon brief |
| Claude integration through Spring AI (LIVE mode) | Offline mode uses hand-written fixtures in place of LLM extraction |
| Coordinator decisions and audit log, persisted in H2 or PostgreSQL (Flyway migrations) | No real email, HR, ticketing or identity systems; drafts are only copied, never sent |
| REST API, data-quality report, AI trace & evaluation | Dates are evaluated "as of" 2026-10-14, the last day of the evidence |

## ⚠️ Known limitations

- Evaluation measures the *precision* of extracted facts (every quote is checked), not *recall*: the LLM can still
  miss a fact it does not mention.
- The authority weights and owner mapping are our assumptions from the brief. They are configurable in
  `data/config/*.json` and are meant to be validated with the business owner.
- Sign-in uses demo users only (Keycloak, or a local login fallback); there is no connection to a real company directory.
- The UI has no component tests of its own. It is covered through the API it uses (`WebLayerTest`) and a scripted
  browser walkthrough.
- Our working assumptions (e.g. "VPN active" is not "usable", the tracker's "Manager" is the Line Manager) are listed in
  [`ASSUMPTIONS.md`](ASSUMPTIONS.md), with the questions for the business owner.

## 🛣️ Next steps

- Connectors for real sources (mailbox, tracker spreadsheet, ITSM) in place of files.
- Send the approved drafts through the real mailbox, instead of copying them.
- Measure extraction recall on real evidence, not only precision.
- Learning from coordinator overrides, so the authority weights can be tuned on real decisions.

---

## 👥 Team QuadCore

| Member | Role | Focus |
|---|---|---|
| **Mateos Xhukellari** · [@MateosXhukellari](https://github.com/MateosXhukellari) | Backend core & rules | Scaffold, domain contract, dataset, ingestion, gap rules, golden test |
| **Orest Zogju** · [@Orest-Z](https://github.com/Orest-Z) | Decision logic & UI lead | Conflict resolver, readiness, planner, pipeline, human review; the PMO workspace and role dashboards |
| **Orgito Leka** · [@orgito1015](https://github.com/orgito1015) | AI integration | Spring AI, LLM extractor, guardrails, explanations, traces, evaluation |
| **Ledio Kllomollari** · [@Lediokll](https://github.com/Lediokll) | UI, docs & demo | Angular UI (dashboard, case page, decision panel, actions board), web tests, SPEC, demo |

Mentor: Sonela Lici · Business owner: Erjon Rrumbullaku · Technical judge: Federico Memetaj

Workflow: see [`CONTRIBUTING.md`](CONTRIBUTING.md). Built during the Engineering Albania Student Hackathon, 26 November 2026.

<div align="center">

*All data in this repository is fictional. No real employee data, systems or credentials are used.*

</div>

# AgentOrgito: context for Orgito's Claude Code sessions

Owner: **Orgito Leka** (`orgito1015`), role **DEV3: AI integration**, Team H "QuadCore".
Branch: `Orgito` (based on `develop`). Start every session by reading this file, then the issue you are working on.

## The hackathon in one paragraph

Engineering Albania Student Hackathon, "Employee Onboarding & Knowledge Transfer Challenge" (brief: `docs/brief/Hackathon_Student_Starter_Pack.pdf`).
We build an **Onboarding Readiness Copilot**: it reads a flawed tracker (10 cases, ONB-001..010) plus 8 evidence emails/updates, finds gaps and conflicts, suggests a readiness level with evidence, and proposes next actions with owners. **A human coordinator makes the final readiness decision**: "AI proposes, people decide."

- **Deadline:** 22:00 Europe/Tirane, 2026-11-26. Commits after that don't count. Feature freeze 20:30; after 21:00 only docs and fixes.
- **Demo:** Day 2 (2026-11-27) from 10:00, strict 9–10 min. Main story: Leo (ONB-002, access blocker). Backup: Eva (ONB-005, conflicting readiness).
- **Grading:** 40% usable solution, **25% agent SPEC**, **15% purposeful/responsible LLM use (that's my area)**, 15% architecture, 5% presentation.
- **Reviewers:** `federico-memetaj-eng` (technical judge) + mentor Sonela Lici `lici-eng`.

## Team and ownership

| Role | Person | Issues |
|---|---|---|
| DEV1 Backend core & rules | MateosXhukellari | #1–#6 (done: #1–#5), #23, #24 |
| DEV2 Decision logic & persistence | Orest-Z | #7–#11 |
| **DEV3 AI integration** | **orgito1015 (me)** | **#12–#16, #31** |
| DEV4 UI, docs & demo | Lediokll | #17–#22 |

Board: https://github.com/users/orgito1015/projects/9. Pinned workflow: issue #24 / `CONTRIBUTING.md`.

## Stack

Java 25, Spring Boot 4.2.0, Spring AI (`spring-ai-starter-model-anthropic`), Thymeleaf + HTMX, H2 + JPA, virtual threads.
Package root `al.hackathon.onboarding`: `ingestion`, `extraction`, `rules`, `conflict`, `readiness`, `planning`, `review`, `pipeline`, `web`, `ai`, `config`, `domain`.
Build/test: `./mvnw verify` (CI runs it on JDK 25). Run: `./mvnw spring-boot:run`.

Pipeline: Ingestion → **Evidence Extractor (LLM)** → Gap Detector (rules) → Conflict Resolver (rules + **LLM explanation**) → Readiness Assessor (rules + **LLM rationale**) → Next-Action Planner (rules + **LLM drafts**) → Human Review.

## My contract (from #2; announce any change in the #2 thread, don't change it silently)

- `extraction.EvidenceExtractor`: `ExtractionResult extract(EvidenceItem item)`
- `extraction.ExtractionResult(evidenceId, List<Fact> facts, FactOrigin origin, List<String> warnings)`
- `domain.Fact(evidenceId, employeeCase, FactType factType, subject, value, SourceRole sourceRole, LocalDate date, quote, Confidence confidence, FactOrigin origin)`. The quote is **verbatim, ≤ 25 words**. `asFallback()` → LOW confidence, origin FALLBACK.
- `domain.FactType`: ACCESS_STATE, READINESS_CLAIM, MISSING_INFO, REQUEST, DOC_LOCATION, BLOCKER
- `domain.FactOrigin`: LLM, FIXTURE, FALLBACK, TRACKER, RULE (shown in the UI next to every fact)
- `domain.LlmTrace(at, agent, model, promptVersion, latencyMs, inputTokens, outputTokens, outcome, detail)`: the "AI trace" panel
- `domain.EvidenceItem(id, type, date, fromRole, toRole, employeeCase, project, inReplyTo, title, body)`: the body is verbatim, so quotes can be checked
- Evidence files: `src/main/resources/data/evidence/EV-01..EV-08-*.md` (front-matter + body)

Config already in `application.properties`:
`app.ai.mode=${APP_AI_MODE:auto}` (auto = LIVE if `ANTHROPIC_API_KEY` set, else OFFLINE), `app.ai.model=${APP_AI_MODEL:claude-sonnet-5-5}`, temperature 0.0, max-tokens 2048, timeout 60s.
**The key comes only from the `ANTHROPIC_API_KEY` env var. Never commit a key.**

## My issues

| # | Title | Milestone | Key acceptance |
|---|---|---|---|
| #12 | Spring AI + Anthropic setup with offline fallback | M1 12:30 | Starts with no key in OFFLINE; smoke call works in LIVE; `AiMode` bean; LIVE/OFFLINE badge |
| #13 | Offline fixtures | M1 12:30 | `extractions.json` for all 8 evidence items, every quote a substring of its source |
| #14 | Evidence Extractor Agent (LLM) | M3 18:30 | Versioned prompt (`prompts/extractor.v1.st` per issue), JSON schema, verbatim-quote check, retry once → fallback, no credentials |
| #15 | LLM explanations | M3 18:30 | Conflict explanation, readiness rationale, email drafts; **LLM never changes a rule decision**; drafts never auto-sent |
| #16 | AI trace + guardrail tests | M3 18:30 | `AiGuardrailsTest`: schema validation, fabricated quote rejected, invalid JSON → fallback; trace panel |
| #31 | ONLINE mode hardening | M3 | Cap concurrent LLM calls (~30 at warm-up), real-key smoke run, results in SPEC |

| #24 | Keycloak role-based access (realm as code, OIDC login, role matrix, local fallback) | M3 | Merged via PR #80 |
| #58 | Keycloak token contract for the role dashboards | M3 | Merged via PR #92: `roles`, `display_name`, `case_id`, `manager_name`; `TECHNICAL_LEAD`; public client `onboarding-web` |
| #93 | Public landing page + themed Keycloak login | M3 | `/welcome` public; Sign in → themed Keycloak → `/my-dashboard`; logout → `/welcome`; `/api/*` still 401 |

Status: #12–#16 merged via PR #37 (2026-11-26). #31 (now assigned to me): concurrency cap, evaluation endpoint and
live smoke test done; the real-key run still needs `ANTHROPIC_API_KEY=... ./mvnw -Dtest=LiveAiEvaluationTest test`, with
the result pasted into `docs/spec/ai-agents.md`. Demo mode decision: OFFLINE by default.

## Landing page and login: UI/UX instructions (#93)

The landing page (`/welcome`) and the Keycloak login are the **first thing judges see**. They must feel like one calm,
trustworthy product, not a hackathon prototype. Follow these rules for both.

**Design system (reuse, never invent):**
- Use only the tokens in `.claude/agents/OrestAgent.md` §5 and `frontend/src/styles.css`. Navy `--nav-bg` `#24304F`,
  canvas `#EEF4FB`, accent `#1570EF` (fills only), link/accent text `#175CD3`, text `#0F172A` / `#475467`.
- Use Bricolage Grotesque for headings and IBM Plex Sans for body text, both self-hosted. The Keycloak theme ships its
  own copies of the woff2 files because the demo may be offline. Never use a Google Fonts `<link>`.
- Icons: Lucide only, imported one by one. Charts and decoration: SVG + CSS. No new UI or animation library.

**Landing page structure (one screen tells the story):**
1. Hero:
   - the product name;
   - the one-line value: "See who is ready, what is blocked and why, with the evidence behind every answer";
   - **one** primary button, **Sign in**;
   - the AI-mode badge;
   - a small product visual (an SVG mini-ladder or evidence chip), not a stock image.
2. "Who it's for": six role cards (brief §2), each with an icon, the role and one line of what they get. The cards are
   equal height and readable at 360px.
3. "How it works": three numbered steps: evidence in → AI and rules find gaps and conflicts → a human decides.
4. Trust strip: "Fictional demo data · Sign-in by Keycloak · Every AI answer cites its evidence".
5. Demo hint: the usernames only. **Never show or hint at the password.**

**Login (Keycloak theme `quadcore`, parent `keycloak.v2`):**
- Split screen: the navy panel on the left (the brand and the same three steps), the white login card on the right,
  titled "Sign in to Onboarding Readiness Copilot".
- Keep Keycloak's own fields, errors and `aria` markup; only restyle them. On narrow screens the navy panel collapses
  into a compact header above the card.

**Motion (small, professional, purposeful):**
- On page load, the hero and the login card fade and rise once: 8–12px, 300–400ms, ease-out
  `cubic-bezier(.2,.8,.2,1)`. Role cards appear in a short stagger of 40–60ms per card.
- Hover and focus: lift the card by 2px with a soft shadow, and darken the button to `#175CD3` over 150ms. Nothing
  loops, bounces or blinks. No parallax, no autoplay.
- Everything respects `prefers-reduced-motion: reduce`: no transforms, opacity only or nothing.

**UX and accessibility (WCAG 2.1 AA):**
- One primary call to action per screen. A visible 3px focus ring on the accent color, with a logical tab order and a
  skip link.
- Text contrast is at least 4.5:1, and control borders and focus at least 3:1. Status is never shown by color alone.
- Readable at 360px wide with no horizontal scroll. Tap targets are at least 44px.
- Copy is short, plain and specific. No marketing superlatives and no lorem ipsum.

**Security on these pages:**
- `/welcome` shows no case data and no credentials. Passwords are typed only into Keycloak.
- A logged-in visitor to `/welcome` goes straight to `/my-dashboard`. Logout returns to `/welcome`.

## Reuse: `origin/ref/claude-full-pipeline`

Mateos pushed a full reference implementation (not a PR). For my issues it already has:
`ai/` (AiMode, AiModeService, AnthropicLlmGateway, GuardedLlm, JsonOutput, LlmGateway, PromptLibrary, TraceRecorder),
`extraction/` (EvidenceExtractionAgent, FactValidator, FixtureEvidenceExtractor, LlmEvidenceExtractor),
`conflict/ConflictExplainer`, `planning/DraftWriter`, `data/fixtures/extractions.json`, `prompts/*.st`, `schemas/fact.schema.json`.
**Port, review and adapt per issue** (`git checkout origin/ref/claude-full-pipeline -- <path>`) rather than rewriting. Known mismatch: the prompt is `prompts/extraction.st` and the issue asks for `extractor.v1.st`. Either rename it or update #14's criteria.

## Rules for my sessions

1. One issue at a time. Follow its acceptance criteria; keep to the #2 contract.
2. PRs go into `main` (`develop` was removed, #24) with `Closes #N` and green CI; close the issue after the PR is opened. No Claude co-author trailer in commits.
3. Responsible AI (15% of the grade): LLM output is always validated, cited (verbatim quote), traced, and has a fallback; it never makes or changes the decision; nothing is auto-sent; no credentials are extracted or stored.
4. Write my agent's SPEC.md section (Evidence Extractor + LLM-vs-deterministic + guardrails). DEV4 assembles it in #20.
5. Don't push to `main`; don't touch other members' branches or files.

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

Status: #12–#16 merged via PR #37 (2026-11-26). #31 (now assigned to me): concurrency cap, evaluation endpoint and
live smoke test done; the real-key run still needs `ANTHROPIC_API_KEY=... ./mvnw -Dtest=LiveAiEvaluationTest test`, with
the result pasted into `docs/spec/ai-agents.md`. Demo mode decision: OFFLINE by default.

## Reuse: `origin/ref/claude-full-pipeline`

Mateos pushed a full reference implementation (not a PR). For my issues it already has:
`ai/` (AiMode, AiModeService, AnthropicLlmGateway, GuardedLlm, JsonOutput, LlmGateway, PromptLibrary, TraceRecorder),
`extraction/` (EvidenceExtractionAgent, FactValidator, FixtureEvidenceExtractor, LlmEvidenceExtractor),
`conflict/ConflictExplainer`, `planning/DraftWriter`, `data/fixtures/extractions.json`, `prompts/*.st`, `schemas/fact.schema.json`.
**Port, review and adapt per issue** (`git checkout origin/ref/claude-full-pipeline -- <path>`) rather than rewriting. Known mismatch: the prompt is `prompts/extraction.st` and the issue asks for `extractor.v1.st`. Either rename it or update #14's criteria.

## Rules for my sessions

1. One issue at a time. Follow its acceptance criteria; keep to the #2 contract.
2. PRs go into `develop` with `Closes #N`, green CI, and one teammate review. Small PRs, merge at least hourly. `main` only gets the final PR (#23).
3. Responsible AI (15% of the grade): LLM output is always validated, cited (verbatim quote), traced, and has a fallback; it never makes or changes the decision; nothing is auto-sent; no credentials are extracted or stored.
4. Write my agent's SPEC.md section (Evidence Extractor + LLM-vs-deterministic + guardrails). DEV4 assembles it in #20.
5. Don't push to `main`; don't touch other members' branches or files.

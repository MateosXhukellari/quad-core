# SPEC: AI agents (DEV3 contribution)

> Section for `SPEC.md` (#20). Covers the Evidence Extractor (agent 2), the LLM parts of the Conflict Resolver,
> Readiness Assessor and Next-Action Planner, the AI mode, and the guardrails. Owner: orgito1015.

## Principle: LLM writes, code checks, humans decide

| Step | Who decides | LLM role | Why |
|---|---|---|---|
| Evidence extraction | LLM proposes, `FactValidator` accepts/rejects | Turns free-text emails into `Fact` records | Free text is what LLMs are good at. Every fact must quote the source verbatim, so it is checkable |
| Gap detection | Rules | none | Must be reproducible and testable |
| Conflict resolution | Rules (source-authority matrix) | Explains the already-made decision | Authority is a business rule, not an opinion |
| Readiness level | Rules (caps) | Explains the rationale | "Final readiness requires technical-owner validation" (brief §8) |
| Next actions | Rules (owner mapping) | Drafts the follow-up email | Never invent owners; drafts are never auto-sent |
| Final status | **Human coordinator** | none | "AI proposes, people decide" |

## AI mode (`ai.AiModeService`, #12)

- Provider: `app.ai.provider` (`APP_AI_PROVIDER`): `anthropic` (default), `openai` (also any OpenAI-compatible API via
  `OPENAI_BASE_URL`), `google-genai`, `mistral`, `ollama`. `spring.ai.model.chat` follows it, so Spring AI auto-configures
  exactly one `ChatModel`; `SpringAiLlmGateway` talks to it through `ChatClient`. An unknown value fails at start-up with
  the list of valid ones (`ai.AiProvider`).
- `LIVE` when the selected provider's key is set (`ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY`/`GOOGLE_API_KEY`,
  `MISTRAL_API_KEY`, or the generic `APP_AI_API_KEY`; Ollama needs none) and `app.ai.mode` is not `offline`; otherwise
  `OFFLINE`. Another provider's key does not count. A key variable that is set but empty counts as missing
  (`ai.BlankAiKeyGuard`).
- Model: `app.ai.model` (`APP_AI_MODEL`, default per provider), temperature `APP_AI_TEMPERATURE` (0), max 2048 tokens.
- The key is read only from the environment, never logged, never shown. The badge shows
  `AI: LIVE (provider · model)` / `AI: OFFLINE (fixtures)`; `/api/ai/status` also returns `provider`.
- Prompts, JSON schema, verbatim-quote check, retry-then-fallback and traces are provider-independent.
  `MultiProviderGatewayTest` boots the app once per provider against a local fake server speaking that provider's
  wire format (Anthropic Messages, OpenAI Chat Completions, Mistral, Ollama) and checks one real gateway call each;
  Gemini is checked for start-up and bean selection.
- OFFLINE is a first-class mode: the whole demo works without network access (fixtures + deterministic templates).
- Endpoints: `GET /api/ai/status`, `GET /api/ai/traces/{caseId}`. Thymeleaf: `fragments/ai :: badge`, `fragments/ai :: trace(traces)`.

## Agent 2: Evidence Extractor (#13, #14)

**Purpose:** convert each evidence item (email/update/note) into structured, cited facts.
**Trigger:** pipeline analysis of a case. Results are cached per evidence item.
**Input:** `EvidenceItem(id, type, date, fromRole, toRole, employeeCase, project, inReplyTo, title, body)`.
**Output:** `ExtractionResult(evidenceId, facts, origin, warnings)`. Example:

```json
{"facts":[{"employeeCase":"ONB-002","factType":"ACCESS_STATE","subject":"Orion Portal",
  "value":"AWAITING_APPROVAL","sourceRole":"ACCESS_SUPPORT","date":"2026-10-14",
  "quote":"Orion Portal is still awaiting application-owner approval.","evidenceId":"EV-02","confidence":"HIGH"}]}
```

**Implementations:**
- `LlmEvidenceExtractor` (LIVE): prompt `prompts/extractor.v1.st` + `system.st`, JSON Schema `schemas/fact.schema.json`.
- `FixtureEvidenceExtractor` (OFFLINE and FALLBACK): `data/fixtures/extractions.json`, 21 hand-written facts for all 8 evidence items. They are validated by the same `FactValidator` at start-up, so a bad fixture stops the app.
- `EvidenceExtractionAgent`: picks the implementation by mode, caches results, and adds tracker-derived facts.

**Rules enforced by `FactValidator` (each failure is a rejection):**
1. Required fields present; `factType`, `sourceRole`, `confidence` from the allowed enums.
2. `evidenceId` / `employeeCase` must match the evidence item (no cross-case leakage).
3. `ACCESS_STATE` value is a known access state; `READINESS_CLAIM` value is a known readiness level.
4. `quote` is a **verbatim substring** of the evidence body (whitespace/typographic quotes normalised only) and ≤ 25 words.
5. No credential-like text (`password:`, `api key=`, `sk-…`, `ghp_…`) in any field.

**Failure modes and handling:**

| Failure | Handling | Origin shown in UI |
|---|---|---|
| Invalid JSON / schema violation / fabricated quote | Retry once, with the validator errors fed back in the prompt | `LLM` if the retry passes |
| Second attempt also invalid | Fixture facts with confidence LOW | `FALLBACK` |
| Provider error / timeout / no key | Fixture facts immediately (no retry loop) | `FALLBACK` / `FIXTURE` |

## LLM explanations (#15)

- `conflict.ConflictExplainer`: one paragraph explaining an already-resolved conflict (prompt `conflict-explanation.st`). Max 120 words.
- `readiness.ReadinessRationaleWriter`: 2–3 sentences explaining the suggested level (prompt `readiness-rationale.st`). Max 110 words.
- `planning.DraftWriter`: follow-up email drafts per next action (prompt `action-drafts.st`). Max 180 words.

All three go through the same checks (`GuardedLlm.checkExplanation` / `DraftWriter.validate`):
must cite at least one evidence id, and only ids from this case; no email addresses; no credentials; within the word limit;
drafts must mention the employee and may not name any dataset person who is not involved in the action.
On failure: retry once, then the deterministic template (`FALLBACK`). OFFLINE: template (`RULE`).
**They only ever replace a text field** (`explanation`, `rationale`, `draftMessage`); tests assert that level, winner,
confidence, owner, due date and priority are unchanged. Drafts are never sent; the coordinator copies them.

## Observability (#16)

Every LLM call, and every offline substitute, records an `LlmTrace(at, agent, model, promptVersion, latencyMs, inputTokens,
outputTokens, outcome, detail)`. Outcomes: `OK`, `ERROR`, `INVALID_RETRY`, `INVALID`, `FALLBACK`, `PARTIAL_FALLBACK`, `OFFLINE`.
Prompt versions are `system-v1+extractor-v1` etc., so each output can be traced to the exact prompt. Prompts and keys are never stored.

## Evaluation (tests)

| Test | Proves |
|---|---|
| `AiModeServiceTest` | OFFLINE without key, LIVE with key, forced offline, key never in badge/reason |
| `PromptLibraryTest` | every prompt versioned; missing variables fail; JSON extraction from fenced output |
| `FixtureEvidenceExtractorTest` | fixtures cover all 8 items; every quote verbatim; same as rule-test data |
| `AiGuardrailsTest` | valid output accepted; fabricated quote rejected → retry; invalid JSON ×2 → fallback LOW; schema and cross-case violations; credentials refused; 25-word limit; provider failure; offline gateway refuses |
| `ConflictExplainerTest`, `ReadinessRationaleWriterTest`, `DraftWriterTest` | LLM text accepted only when cited and clean; decisions unchanged; fallbacks |
| `AiControllerTest` | `/api/ai/status` reports OFFLINE; per-case trace endpoint |
| `LlmConcurrencyLimiterTest` | 30 parallel calls never exceed the cap of 3; a failed call frees its slot |
| `AiEvaluationTest` | per-agent counts, tokens, latency; rate-limit errors recognised |
| `LiveAiEvaluationTest` (needs key) | real warm-up without 429s; real tokens/latency in the trace |

## LIVE mode hardening and evaluation (#31)

**Load control.** A warm-up of all 10 cases fires about 30 LLM calls at once (8 extractions, 10 rationales,
2 conflict explanations, 10 draft batches). Two layers keep it safe:
1. `LlmConcurrencyLimiter`: at most `app.ai.max-concurrent-calls` (default 3, env `APP_AI_MAX_CONCURRENT`) calls reach the
   provider at the same time; the rest wait in FIFO order. A wait of 100 ms or more is noted in the AI trace.
2. `spring.ai.anthropic.max-retries=3`: the Anthropic client retries HTTP 429 / 5xx with backoff. A call that still fails on a
   rate limit is traced as `RATE_LIMITED` and the agent falls back (fixture / template). The page never breaks.

**Measuring LLM vs fixtures.** `AiEvaluation` aggregates the AI trace per agent: provider calls, OK, rejected → retried,
rejected twice, fallbacks, rate-limited, errors, average/max latency, input/output tokens.
Available at `GET /api/ai/evaluation` (JSON) and `GET /api/ai/evaluation.md` (the table below).

**Real-key smoke run.** `LiveAiEvaluationTest` runs only when `ANTHROPIC_API_KEY` is set. It simulates the LIVE warm-up
(extraction for all 10 cases in parallel, plus Eva's conflict explanation, Leo's readiness rationale and Leo's draft), asserts
no `RATE_LIMITED`, real tokens and latency on every OK call, and peak concurrency ≤ cap, then writes `target/ai-evaluation.md`:

```
ANTHROPIC_API_KEY=... ./mvnw -Dtest=LiveAiEvaluationTest test
```

Results (paste `target/ai-evaluation.md` here after the run):

_Pending: no real-key run yet._

**Demo mode decision: OFFLINE by default.** The demo needs no network and gives identical results every time; the badge
says `AI: OFFLINE (fixtures)` and every fact shows origin `FIXTURE`. If the real-key run above passes cleanly, LIVE can be
shown as an optional second pass (same screens, origins switch to `LLM`, AI trace shows real tokens and latency). The rule
decisions are the same in both modes, because the LLM only extracts cited facts and writes text.

## Responsible AI

- Fictional data only; no credentials are extracted, stored or generated.
- Every AI statement shows its origin (`LLM` / `FIXTURE` / `FALLBACK` / `RULE`) and cites its evidence.
- The LLM never changes a rule decision, and only a human coordinator changes the tracker status (#11).
- Limitations: the LLM may miss a fact that it does not quote (recall is not verified, only precision). Explanations can still be
  vague while passing the checks. LIVE mode depends on provider availability; the demo therefore runs OFFLINE by default (see below).

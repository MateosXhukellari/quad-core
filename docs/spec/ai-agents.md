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

- `LIVE` when `ANTHROPIC_API_KEY` is set (and `app.ai.mode` is not `offline`), otherwise `OFFLINE`.
- Model: `app.ai.model` (default `claude-sonnet-5-5`), temperature 0, max 2048 tokens, timeout 60 s, via Spring AI `ChatClient`.
- The key is read only from the environment, never logged, never shown. The badge shows `AI: LIVE (model)` / `AI: OFFLINE (fixtures)`.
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

## Responsible AI

- Fictional data only; no credentials are extracted, stored or generated.
- Every AI statement shows its origin (`LLM` / `FIXTURE` / `FALLBACK` / `RULE`) and cites its evidence.
- The LLM never changes a rule decision, and only a human coordinator changes the tracker status (#11).
- Limitations: the LLM may miss a fact that it does not quote (recall is not verified, only precision). Explanations can still be
  vague while passing the checks. LIVE mode is rate-limited only by the provider until #31 adds a concurrency cap.

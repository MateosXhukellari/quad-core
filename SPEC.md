# Onboarding Readiness Copilot: specification

Team QuadCore · Engineering Albania Student Hackathon 2026 · Employee Onboarding & Knowledge Transfer Challenge

> **AI proposes. Rules decide. People confirm.**
> The copilot reads an onboarding tracker and the emails around it, finds what is missing, stale or contradictory,
> suggests a readiness level with the quotes behind it, and proposes the next action with an owner and a due date.
> A human coordinator makes every final decision.

**Contents:** [1 Problem and users](#1-problem-and-users) · [2 Terminology](#2-terminology) ·
[3 Architecture](#3-architecture) · [4 Data model](#4-data-model) · [5 Agents](#5-agents) ·
[6 Human checkpoints and audit](#6-human-checkpoints-and-audit) · [7 Guardrails](#7-guardrails) ·
[8 Evaluation](#8-evaluation) · [9 Responsible AI](#9-responsible-ai) · [10 API](#10-api) ·
[11 Limitations and next steps](#11-limitations-and-next-steps)

Related documents: [`README.md`](README.md) (how to run it, screenshots) · [`ASSUMPTIONS.md`](ASSUMPTIONS.md) (A1–A18,
questions for the business owner) · [`docs/spec/ai-agents.md`](docs/spec/ai-agents.md) (prompts, LIVE-mode hardening,
AI evaluation in detail).

---

## 1. Problem and users

Onboarding status is spread over a tracker spreadsheet, emails, chat updates and project folders. The tracker often
disagrees with the evidence: Leo is "Access Pending" while two of his three accounts are not even provisioned; Eva is
"Ready with Support" according to her Technical Lead but "closed" according to her Line Manager; Iris has been
"On Track" for 24 days with no update.

| | |
|---|---|
| **Primary user** | PMO / Onboarding Coordinator (A1): sees every case, decides the official readiness status, chases owners |
| **Secondary user** | Technical Lead (A2): the source of KT evidence and of final-readiness validation |
| **Input** | The tracker (10 rows) and 8 evidence items from the brief, as files: `data/employees.json`, `data/evidence/EV-*.md` |
| **Output** | Per case: findings, resolved conflicts, a readiness suggestion with evidence, access status per system, checklist coverage, next actions with drafts; a coordinator decision with an audit trail |
| **Out of scope** | Sending messages, writing back to the tracker, real HR / ITSM / mail systems, authentication |

**Design principle.** Decisions that must be reproducible and explainable (gaps, conflict winners, readiness caps,
owners, due dates) are made by **deterministic rules** in code and JSON config. The **LLM** is used only where free text
must be read or written: extracting cited facts from emails, and wording explanations and email drafts. A **human**
makes the only decision that changes the official status.

## 2. Terminology

The names below are the shared contract of issue #2 (`al.hackathon.onboarding.domain`) and are used with these
meanings throughout the code, the UI and this document.

| Term | Meaning |
|---|---|
| **Case** (`EmployeeCase`) | One tracker row: one employee's onboarding, id `ONB-00x`. Normalised but never corrected. |
| **Evidence** (`EvidenceItem`) | An email, update or tracker note (`EV-0x`), or the tracker row itself (`TRK-ONB-00x`). The body is kept verbatim. |
| **Fact** (`Fact`) | One structured statement extracted from one evidence item, with a verbatim **quote** (≤ 25 words) and its **origin**. |
| **Finding** (`Finding`) | Something wrong or missing, raised by one gap rule. Always cites evidence. |
| **Claim** (`Claim`) | One source's statement of a readiness level, with its authority **weight**. |
| **Conflict** (`Conflict`) | Claims about the same subject that disagree, resolved to a **winning** claim (or flagged `requiresHuman`). |
| **Readiness level** (`ReadinessLevel`) | The brief's KT scale (Shadowing → Independent / Final Ready) plus *Not Started*, *Pre-Onboarding*, *Cannot Assess* (A11). |
| **Suggestion** (`ReadinessAssessment`) | The copilot's suggested level, confidence and evidence. Never official by itself. |
| **Official level** (`CoordinatorDecision`) | The level set by a coordinator decision. The only official status. The tracker status itself is never changed. |
| **Access state** (`AccessState`) | `REQUESTED → APPROVED → PROVISIONED → USABLE`. An account is complete only when `USABLE`. |
| **Next action** (`NextAction`) | A follow-up with an owner role, an owner name only when the data has it, a due date, a priority and a draft. |
| **Origin** (`FactOrigin`) | Where a fact or text came from: `LLM` (validated), `FIXTURE` (offline), `FALLBACK` (LLM output rejected), `TRACKER`, `RULE`. |
| **Reference date** | The "as-of" date, 2026-10-14 (A3). All staleness and due dates are computed from it. |
| **AI mode** | `LIVE` (Claude via Spring AI, when `ANTHROPIC_API_KEY` is set) or `OFFLINE` (fixtures and templates; the default for the demo). |

## 3. Architecture

### 3.1 Components

```mermaid
flowchart LR
    subgraph Browser
        UI[Angular 22 UI<br/>dashboard · case page · decision panel · actions · audit]
    end
    subgraph "Spring Boot 4.2 (one jar, one port)"
        API[REST API<br/>web/]
        P[OnboardingPipeline<br/>agent 8 · per-case cache]
        A1[1 Ingestion] --> A2[2 Evidence Extractor]
        A2 --> A3[3 Gap Detector]
        A2 --> A4[4 Conflict Resolver]
        A3 --> A5[5 Readiness Assessor]
        A4 --> A5
        A3 --> A6[6 Next-Action Planner]
        A4 --> A6
        R[7 Human Review<br/>ReviewService]
        DB[(H2 / PostgreSQL<br/>decisions · audit)]
        CFG[[data/config/*.json<br/>authority · owners · checklist · levels]]
    end
    LLM((Claude<br/>LIVE mode only))
    UI -- JSON /api --> API
    API --> P
    API --> R
    P --> A1
    R --> DB
    A2 -. cited facts .-> LLM
    A4 -. explanation .-> LLM
    A5 -. rationale .-> LLM
    A6 -. drafts .-> LLM
    A3 & A4 & A5 & A6 --- CFG
```

Java 25, Spring Boot 4.2, Spring AI 2.1 (Anthropic), JPA with Flyway migrations on H2 (default) or PostgreSQL (profile `postgres`), Angular 22. Maven builds the Angular app into the jar
(`frontend-maven-plugin`), so `./mvnw spring-boot:run` serves the UI and the API on one port and needs only JDK 25.

### 3.2 Orchestration (agent 8)

`OnboardingPipeline` runs agents 1 to 6 for one case, caches the `CaseAnalysis`, and warms the cache for all cases on
virtual threads at start-up. Agent 7 is never called by the pipeline: only the coordinator triggers it.

```mermaid
sequenceDiagram
    autonumber
    actor C as Coordinator
    participant UI as Angular UI
    participant API as REST API
    participant P as OnboardingPipeline
    participant I as 1 Ingestion
    participant X as 2 Extractor
    participant G as 3 Gap Detector
    participant K as 4 Conflict Resolver
    participant R as 5 Readiness Assessor
    participant N as 6 Next-Action Planner
    participant L as Claude (LIVE only)
    participant H as 7 Human Review

    C->>UI: open /cases/ONB-002
    UI->>API: GET /api/cases/ONB-002
    API->>P: analysis("ONB-002")
    alt not cached
        P->>I: evidenceFor(case)
        I-->>P: tracker row + emails (verbatim)
        P->>X: extract(case, evidence)
        X->>L: email text + schema (LIVE)
        L-->>X: JSON facts
        X-->>P: validated facts (or fixture / fallback)
        P->>G: detect(context)
        G-->>P: findings + checklist coverage
        P->>K: resolve(context)
        K-->>P: conflicts (rules decide)
        K->>L: explain the decision (LIVE)
        P->>R: assess(context, findings, conflicts)
        R-->>P: suggestion (rules + caps)
        R->>L: write the rationale (LIVE)
        P->>N: plan(context, findings, conflicts)
        N-->>P: actions (owner mapping)
        N->>L: reword the drafts (LIVE)
        P->>P: cache CaseAnalysis
    end
    P-->>API: CaseAnalysis
    API-->>UI: JSON
    C->>UI: Accept / Override + reason / Request info
    UI->>API: POST /api/cases/ONB-002/decisions
    API->>H: decide(analysis, request)
    H-->>API: CoordinatorDecision (+ audit entry with AI snapshot)
```

**Re-analysis.** `POST /api/cases/{id}/analyze` clears that case's cached extractions and traces, re-runs the pipeline
and writes a `REANALYZED` audit entry.

## 4. Data model

```mermaid
classDiagram
    direction LR
    class EmployeeCase {
      caseId · name · startDate
      movement · project? · manager?
      trackerStatus · lastUpdate
    }
    class EvidenceItem {
      id · type · date
      fromRole · toRole · inReplyTo?
      title · body verbatim
    }
    class Fact {
      evidenceId · factType · subject · value
      sourceRole · date · quote ≤25 words
      confidence · origin
    }
    class Finding {
      id · type · qualifier? · severity
      title · detail · evidenceIds (≥1)
    }
    class Claim {
      level · source · weight · date
      evidenceId · quote
    }
    class Conflict {
      subject · resolvedLevel · ruleApplied
      severity · requiresHuman · note
      explanation · explanationOrigin
    }
    class AccessRecord {
      system · requestedOn · reached
      gap · latestQuote · selfReportedOnly
    }
    class ChecklistResult {
      itemId · label · status · note
    }
    class ReadinessAssessment {
      suggestedLevel · confidence · basis
      missingEvidence · rulesApplied
      rationale · rationaleOrigin
    }
    class EvidenceRef {
      evidenceId · quote · source
    }
    class NextAction {
      action · ownerRole · ownerName?
      dueDate · priority · linkedFindingIds
      draftMessage · draftOrigin
    }
    class CaseAnalysis {
      risk · stale · aiMode · analyzedAt
    }
    class CoordinatorDecision {
      decisionType · decidedLevel? · reason
      decidedBy · decidedAt
      aiSuggestedLevel · aiConfidence · aiSnapshot
    }
    class AuditEvent {
      at · actor · caseId · eventType · details
    }

    EmployeeCase "1" --> "*" EvidenceItem : linked by caseId
    EvidenceItem "1" --> "*" Fact : extracted from
    CaseAnalysis --> EmployeeCase
    CaseAnalysis --> "*" EvidenceItem
    CaseAnalysis --> "*" Fact
    CaseAnalysis --> "*" Finding
    CaseAnalysis --> "*" Conflict
    CaseAnalysis --> "*" AccessRecord
    CaseAnalysis --> "*" ChecklistResult
    CaseAnalysis --> ReadinessAssessment
    CaseAnalysis --> "*" NextAction
    Conflict --> Claim : winning
    Conflict --> "*" Claim : supporting · rejected
    ReadinessAssessment --> "*" EvidenceRef : supporting · contradicting
    NextAction --> "*" Finding : linkedFindingIds
    CoordinatorDecision --> CaseAnalysis : snapshot of the suggestion
    CoordinatorDecision ..> AuditEvent : writes
```

| Enum | Values |
|---|---|
| `FactType` | `ACCESS_STATE`, `READINESS_CLAIM`, `MISSING_INFO`, `REQUEST`, `DOC_LOCATION`, `BLOCKER` |
| `FindingType` | `MISSING_PROJECT`, `MISSING_MANAGER`, `STALE_STATUS`, `UNANSWERED_REQUEST`, `ACCESS_INCOMPLETE`, `UNVERIFIED_STATUS`, `NO_READINESS_DATE`, `NO_KT_EVIDENCE` |
| `ReadinessLevel` | `NOT_STARTED`, `PRE_ONBOARDING`, `SHADOWING`, `SUPPORTED_EXECUTION`, `PARTIALLY_READY`, `READY_WITH_SUPPORT`, `FINAL_READY`, `CANNOT_ASSESS` |
| `AccessState` / `AccessGap` | `REQUESTED → APPROVED → PROVISIONED → USABLE` / `NONE`, `AWAITING_APPROVAL`, `NOT_PROVISIONED`, `UNCONFIRMED_USE`, `UNKNOWN` |
| `SourceRole` | Project Manager, Access Support, Application Owner, Technical Lead, Technical Manager, KT Owner, Line Manager, PMO Coordinator, PMO Tracker, Employee (self-report), HR, Unknown |
| `Severity` · `Confidence` | `LOW`, `MEDIUM`, `HIGH` |
| `DecisionType` | `ACCEPT`, `OVERRIDE`, `REQUEST_INFO` |

Only `CoordinatorDecision` and `AuditEvent` are persisted: embedded H2 by default, PostgreSQL with the `postgres` profile (`docker-compose.yml`). The schema is owned by Flyway (`db/migration/V1__decisions_and_audit.sql`, portable SQL for both databases) and Hibernate only validates it, so every schema change is a reviewed, versioned migration. Everything else is recomputed from the input files and
cached in memory.

---

## 5. Agents

Every agent has one interface in its own package (issue #2) and is described with the same nine headings.

| # | Agent | Package · class | Decides with |
|---|---|---|---|
| 1 | Ingestion | `ingestion` · `FileIngestionAgent` | Code |
| 2 | Evidence Extractor | `extraction` · `EvidenceExtractionAgent` | **LLM**, validated by code (fixtures offline) |
| 3 | Gap Detector | `rules` · `RuleBasedGapDetector`, `ChecklistEvaluator` | Rules |
| 4 | Conflict Resolver | `conflict` · `AuthorityConflictResolver` (+ `ConflictExplainer`) | Rules; LLM explains |
| 5 | Readiness Assessor | `readiness` · `RuleBasedReadinessAssessor` (+ `ReadinessRationaleWriter`) | Rules; LLM explains |
| 6 | Next-Action Planner | `planning` · `RuleBasedActionPlanner` (+ `DraftWriter`) | Rules; LLM rewords drafts |
| 7 | Human Review | `review` · `ReviewService` | **The coordinator** |
| 8 | Orchestrator | `pipeline` · `OnboardingPipeline` | Code (see §3.2) |

### 5.1 Agent 1: Ingestion

**Purpose.** Load the tracker and the evidence, normalise dates, names and roles, and link every evidence item to its
case. It **never corrects** data: a missing project or manager stays missing so that the Gap Detector can flag it.

**Trigger.** Once at application start-up.

**Inputs.** `data/employees.json` (the brief's tracker, flaws kept) and `data/evidence/EV-*.md` (Markdown with front
matter: `id`, `type`, `date`, `from_role`, `to_role`, `employee_case`, `in_reply_to`, `title`).

**Outputs.** `EmployeeCase` per row, `EvidenceItem` per file, plus one synthetic `EvidenceItem` per tracker row
(`TRK-ONB-00x`) so that the tracker itself can be cited. Also a `DataQualityReport` (`/api/data-quality`).

```json
{ "id": "EV-02", "type": "EMAIL", "date": "2026-10-14", "fromRole": "ACCESS_SUPPORT", "toRole": "PROJECT_MANAGER",
  "employeeCase": "ONB-002", "inReplyTo": "EV-01", "title": "Email 2 - Delayed account: Leo Marin",
  "body": "Nova VPN is active. Orion Portal is still awaiting application-owner approval. Helix Service Desk has not yet been provisioned." }
```

**Rules.** Dates must be `yyyy-MM-dd`; empty-like values (`""`, `-`, `n/a`, `tbd`, …) become `null`; roles and movement
types are parsed leniently (`"Technical Lead"`, `technical-lead` and `TECHNICAL_LEAD` are the same); evidence is sorted
by date; duplicate case ids keep the first row.

**LLM vs deterministic.** Deterministic. Parsing files has one right answer, so there is nothing for an LLM to add.

**Failure modes.** A malformed row or file never throws: the problem is recorded and the data is kept where possible
(row without an id → skipped; unknown case reference → kept, not linked; unknown evidence type → treated as `EMAIL`;
missing front-matter `id` → file skipped). Problems appear in the UI banner and on `/data-quality` (#32), not only in the log.

**Human checkpoints.** None. Data problems are shown to the coordinator, who fixes the source.

**Interactions.** Feeds every other agent through the pipeline. `IngestionAgent.cases()` also backs the dashboard list.

### 5.2 Agent 2: Evidence Extractor

**Purpose.** Turn each free-text evidence item into structured, cited `Fact`s (access states, readiness claims, missing
information, requests, document locations, blockers).

**Trigger.** Pipeline analysis of a case; results are cached per evidence item and cleared by a re-analysis.

**Inputs.** `EvidenceItem`; in LIVE mode the prompt `prompts/extractor.v1.st` + `system.st` and the JSON Schema
`schemas/fact.schema.json`.

**Outputs.** `Fact`s. Tracker-derived facts (origin `TRACKER`) are added deterministically.

```json
{ "evidenceId": "EV-02", "employeeCase": "ONB-002", "factType": "ACCESS_STATE", "subject": "Orion Portal",
  "value": "AWAITING_APPROVAL", "sourceRole": "ACCESS_SUPPORT", "date": "2026-10-14",
  "quote": "Orion Portal is still awaiting application-owner approval.", "confidence": "HIGH", "origin": "FIXTURE" }
```

**Rules** (enforced by `FactValidator`; any failure rejects the output): required fields and enum values; `evidenceId`
and `employeeCase` must match the item (no cross-case leakage); `ACCESS_STATE` and `READINESS_CLAIM` values must be
known states / levels; the **quote must be a verbatim substring** of the body and at most 25 words; no credential-like
text in any field. The same validator checks the 21 offline fixtures at start-up, so a bad fixture stops the app.

**LLM vs deterministic.** LLM, because reading free-text email is what it is good at and regexes would be brittle. It
is made safe by being checkable: every fact must quote the source, so a fabricated fact fails validation.

**Failure modes.** Invalid JSON, schema violation or fabricated quote → one retry with the validator's errors in the
prompt (origin `LLM` if it passes) → otherwise fixture facts with confidence LOW (`FALLBACK`). Provider error, timeout
or no key → fixtures immediately. At most 3 concurrent LLM calls; HTTP 429 / 5xx are retried by the client and end in a
fallback if they persist. OFFLINE mode uses the fixtures (`FIXTURE`).

**Human checkpoints.** Every fact shows its origin and quote in the UI; the coordinator can open the source email with
the quote highlighted.

**Interactions.** Its facts are the only input of agents 3 to 6 besides the tracker row (`CaseContext`).
Details: [`docs/spec/ai-agents.md`](docs/spec/ai-agents.md).

### 5.3 Agent 3: Gap Detector

**Purpose.** Find what is wrong or missing for each employee, and measure coverage of the brief's 11-item onboarding &
KT checklist.

**Trigger.** Pipeline analysis of a case, after extraction.

**Inputs.** `CaseContext`: the case, its evidence, its facts, the access ledger built from `ACCESS_STATE` facts, and the
settings `app.reference-date`, `app.stale-days`, `app.unanswered-business-days`.

**Outputs.** `Finding`s, and a `ChecklistResult` (`CONFIRMED` / `MISSING` / `UNKNOWN` + note + evidence) per checklist item.

```json
{ "id": "ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL", "caseId": "ONB-002", "type": "ACCESS_INCOMPLETE",
  "qualifier": "AWAITING_APPROVAL", "severity": "HIGH", "title": "Orion Portal: awaiting application-owner approval",
  "detail": "requested 2026-10-07; latest status 2026-10-14 from Access Support: \"Orion Portal is still awaiting application-owner approval.\". Highest confirmed state: REQUESTED (complete = USABLE).",
  "evidenceIds": ["EV-01", "EV-02"] }
```

**Rules.** A sealed set of eight rules, one class and one unit test each (`rules/*Rule.java`):

| Rule | Raises a finding when | Severity |
|---|---|---|
| `MissingProjectRule` | No project in the tracker (role, KT owner and readiness cannot be assessed) | HIGH |
| `MissingManagerRule` | No manager in the tracker (nobody owns practical blockers) | HIGH |
| `StaleStatusRule` | Last update more than 7 calendar days before the reference date (A6) | MEDIUM; HIGH when the stale status is reassuring ("On Track", "Ready…") or has no date |
| `UnansweredRequestRule` | A request has no reply after more than 3 business days (A6, A7); a reply is `in_reply_to` or a later message from the addressee | HIGH |
| `AccessIncompleteRule` | One per system not `USABLE` (A5) | HIGH if awaiting approval / not provisioned / unknown; MEDIUM if provisioned but use unconfirmed |
| `UnverifiedStatusRule` | Tracker says "Blocked" with no stated blocker, or "On Track" with no evidence other than the tracker (A8) | HIGH (Blocked) / MEDIUM (On Track) |
| `NoReadinessDateRule` | The evidence says no (final) readiness date or review is scheduled | MEDIUM |
| `NoKtEvidenceRule` | The tracker implies KT is under way for an employee who has started, but no evidence outside the tracker describes KT activity (A10) | MEDIUM |

`ChecklistEvaluator` maps facts and findings onto the 11 checklist items (verbatim wording in `checklist.json`).

**LLM vs deterministic.** Deterministic: the gaps must be identical on every run, testable one by one, and explainable
by rule name.

**Failure modes.** A rule that finds nothing returns nothing. A `Finding` cannot be created without at least one evidence
id (the constructor throws), so an uncited finding is impossible.

**Human checkpoints.** Findings are shown with their evidence; the coordinator acts on them through the next actions.

**Interactions.** Findings feed the Readiness Assessor (confidence penalties, caps) and the Next-Action Planner (one
action per finding).

### 5.4 Agent 4: Conflict Resolver

**Purpose.** When sources disagree about an employee's readiness, decide which claim counts, and say why.

**Trigger.** Pipeline analysis of a case, after extraction.

**Inputs.** `READINESS_CLAIM` facts (the tracker status counts as a `PMO_TRACKER` claim) and the source-authority matrix
`data/config/source-authority.json`.

**Outputs.** `Conflict`s with the winning, supporting and rejected claims, the rule applied, a severity and an
explanation.

```json
{ "id": "ONB-005-CONFLICT-READINESS", "subject": "Technical readiness", "resolvedLevel": "READY_WITH_SUPPORT",
  "winning":  { "level": "READY_WITH_SUPPORT", "source": "TECHNICAL_LEAD", "weight": 100, "date": "2026-10-13",
                "evidenceId": "EV-03", "quote": "The Technical Lead classifies her as Ready with Support." },
  "rejected": [{ "level": "FINAL_READY", "source": "LINE_MANAGER", "weight": 60, "date": "2026-10-13",
                "evidenceId": "EV-04", "quote": "The Line Manager considers onboarding closed." }],
  "ruleApplied": "Authority (technical readiness): Technical Lead 100 > Line Manager 60 > PMO Tracker 40",
  "severity": "HIGH", "requiresHuman": false,
  "explanation": "Technical Lead says Ready with Support [EV-03]; Line Manager says Independent / Final Ready [EV-04]. …",
  "explanationOrigin": "RULE" }
```

**Rules.**
1. Claims naming more than one level are a conflict.
2. Winner = highest authority weight (A12, A13); on equal weight the newer evidence wins.
3. A `FINAL_READY` claim can only win if it comes from a technical owner (Technical Lead, Technical Manager, KT Owner).
4. Equal weight **and** equal date with different levels → `requiresHuman`, no winner is imposed.
5. Severity HIGH if a rejected claim says `FINAL_READY` (premature closure), the levels are two or more apart, or a human
   is required; otherwise MEDIUM.

| Technical readiness | Weight | | Access state | Weight |
|---|---|---|---|---|
| Technical Lead · Technical Manager · KT Owner | 100 | | Access Support · Application Owner | 100 |
| Line Manager | 60 | | Project Manager | 60 |
| PMO Tracker · PMO Coordinator · Project Manager | 40 | | PMO Tracker · PMO Coordinator | 40 |
| Employee (self-report) | 20 | | Technical roles · Line Manager | 30 |
| Access Support | 10 | | Employee | 20 |

**LLM vs deterministic.** The **winner is decided by rules**: authority is a business rule, and the brief requires
final readiness to rest on technical-owner validation. The LLM (`ConflictExplainer`, prompt `conflict-explanation.st`,
≤ 120 words) only writes the explanation, and tests assert that it never changes the level, winner or severity.

**Failure modes.** An explanation that cites no evidence, cites another case's evidence, contains an email address or a
credential, or is too long is retried once and then replaced by the deterministic template (`FALLBACK`; `RULE` offline).

**Human checkpoints.** `requiresHuman` conflicts are flagged in the UI; every conflict is shown side by side with the
winning source, and the coordinator can override the resulting suggestion (§6).

**Interactions.** The resolved level is the base of the Readiness Assessor; each conflict produces a Technical Lead
action in the planner.

### 5.5 Agent 5: Readiness Assessor

**Purpose.** Suggest a readiness level and a confidence, with the evidence for it, the evidence against it and what is
missing.

**Trigger.** Pipeline analysis of a case, after the Gap Detector and the Conflict Resolver.

**Inputs.** `CaseContext`, findings, conflicts, checklist coverage, `readiness-levels.json`.

**Outputs.** `ReadinessAssessment` (a **suggestion**).

```json
{ "suggestedLevel": "READY_WITH_SUPPORT", "confidence": "HIGH",
  "basis": "Ready with Support — based on Technical Lead [EV-03] after resolving a conflict",
  "contradictingEvidence": [{ "evidenceId": "EV-04", "quote": "The Line Manager considers onboarding closed.", "source": "Line Manager · 2026-10-13" }],
  "missingEvidence": ["Expected readiness date", "Technical-owner validation of final readiness"],
  "rulesApplied": ["R3 Base = conflict resolution (Technical Lead)"], "rationaleOrigin": "RULE" }
```

**Rules** (each applied rule is listed in `rulesApplied`, so the suggestion explains itself):

| Rule | Effect |
|---|---|
| R1 | Missing project (so the role is unknown) → *Cannot Assess* |
| R2 | "Blocked" with no stated blocker and no independent evidence → *Cannot Assess* |
| R3 | Base level = the conflict resolution if there is one, else the most authoritative claim (tracker included); no claim → *Cannot Assess* |
| R4 | Base confidence from the basis source: technical owner HIGH, weight ≥ 40 MEDIUM, else LOW |
| R5 | Any required system not `USABLE` → capped at *Supported Execution* |
| R6 | *Final Ready* without technical-owner validation → capped at *Ready with Support* (brief §8) |
| R7 | Confidence lowered one step each for: stale status, no KT evidence, unverified status, unresolved conflict |

**LLM vs deterministic.** The level and confidence are rules, because "Final readiness must be based on observed
execution AND technical-owner validation" is a safety rule, not a judgment call. The LLM
(`ReadinessRationaleWriter`, ≤ 110 words) only writes the 2–3 sentence rationale.

**Failure modes.** Same text checks and fallback as agent 4. With too little evidence the agent says *Cannot Assess*
instead of guessing.

**Human checkpoints.** The suggestion is shown next to the tracker status and the official level; it becomes official
only through a coordinator decision.

**Interactions.** Its suggestion is the reference point of every coordinator decision and is stored in the decision's
AI snapshot.

### 5.6 Agent 6: Next-Action Planner

**Purpose.** Turn every open finding and conflict into a concrete follow-up: who, what, by when, with a draft message.

**Trigger.** Pipeline analysis of a case, after agents 3 and 4.

**Inputs.** Findings, conflicts, the access records, `owner-mapping.json`, the reference date.

**Outputs.** `NextAction`s.

```json
{ "id": "ONB-002-A2", "employeeName": "Leo Marin",
  "action": "Chase Access Support for Leo's Orion Portal application-owner approval (requested 07-Oct, still pending 14-Oct)",
  "ownerRole": "ACCESS_SUPPORT", "ownerLabel": "Access Support", "ownerName": null,
  "dueDate": "2026-10-15", "priority": "HIGH",
  "linkedFindingIds": ["ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL"],
  "draftMessage": "Subject: [Onboarding ONB-002] Orion Portal approval for Leo Marin\n\nHi Access Support team, …",
  "draftOrigin": "RULE" }
```

**Rules.**
- Owner role = `owner-mapping.json` keyed by finding type and qualifier (A15, A16); the planner can assign only the
  roles listed there.
- Owner **name** only when the dataset has it: the tracker's Manager column for a Line Manager action (A4). Every other
  action says "owner name unknown". **No invented people.**
- Priority = the finding's or conflict's severity; due date = reference date + 1 / 3 / 5 business days for HIGH /
  MEDIUM / LOW (A17).
- An "On Track" unverified finding absorbs the `NO_KT_EVIDENCE` one, so the same owner is not asked twice.

**LLM vs deterministic.** Owners, dates and priorities are rules: a wrong owner is worse than no owner. The LLM
(`DraftWriter`, prompt `action-drafts.st`, ≤ 180 words) may only reword the draft.

**Failure modes.** A draft that does not mention the employee, names a dataset person not involved in the action,
contains an email address or credential, or is too long is retried once and then replaced by the template. Drafts are
**never sent**.

**Human checkpoints.** The coordinator reads, copies and sends each draft themselves (case page and `/actions` board).

**Interactions.** Actions appear on the case page and are grouped by owner role on `/actions`.

### 5.7 Agent 7: Human Review

**Purpose.** Let the coordinator make the final readiness decision, and keep a complete audit trail.

**Trigger.** The coordinator submits the decision panel (`POST /api/cases/{id}/decisions`). Never the pipeline.

**Inputs.** The current `CaseAnalysis` and a `DecisionRequest(type, overrideLevel, reason, decidedBy)`.

**Outputs.** A persisted `CoordinatorDecision` and an `AuditEvent`.

```json
{ "id": 1, "caseId": "ONB-005", "decisionType": "ACCEPT", "decidedLevel": "READY_WITH_SUPPORT", "reason": "",
  "decidedBy": "Coordinator", "decidedAt": "2026-11-26T11:27:55Z",
  "aiSuggestedLevel": "READY_WITH_SUPPORT", "aiConfidence": "HIGH",
  "aiSnapshot": "suggested=READY_WITH_SUPPORT; confidence=HIGH; risk=HIGH; findings=[]; conflicts=[ONB-005-CONFLICT-READINESS→READY_WITH_SUPPORT]; aiMode=OFFLINE; …",
  "trackerStatusAtDecision": "Ready with Support" }
```

**Rules.** `ACCEPT` makes the suggestion official. `OVERRIDE` needs a level and a reason of at least 10 characters.
`REQUEST_INFO` needs a reason (what, from whom) and changes nothing. Each decision stores the AI suggestion it was made
against; the official level is the latest decision that set one. The tracker status is never modified.

**LLM vs deterministic.** No LLM. This is the human checkpoint.

**Failure modes.** A broken rule → HTTP 400 with the reason; nothing is saved and nothing is audited.

**Human checkpoints.** This agent *is* the checkpoint (§6).

**Interactions.** The official level appears on the dashboard and the case header; the audit log is on the case page
and on `/audit`.

---

## 6. Human checkpoints and audit

| Checkpoint | Where | What the human does |
|---|---|---|
| Official readiness decision | Case page → decision panel | Accept, Override with a reason, or Request more information. The only way the official status changes. |
| Unresolvable conflict | Case page, conflict marked "needs a human decision" | Decide which source counts, through an override with a reason. |
| Follow-ups | Case page, `/actions` | Read, copy, edit and send the drafts. The copilot sends nothing. |
| Evidence check | Every citation → evidence panel | Verify any claim against the original email, with the quote highlighted. |
| Data quality | Banner, `/data-quality` | Fix malformed input at its source. |

The audit log (`audit_event`, append-only) records every decision with the AI suggestion, confidence, findings,
conflicts and AI mode at that moment, plus every re-analysis. Overrides therefore remain explainable later: what the
AI said, what the human decided, and why.

## 7. Guardrails

| Risk | Guardrail | Where |
|---|---|---|
| Hallucinated facts | Every fact must carry a **verbatim** quote from its source (≤ 25 words); otherwise it is rejected | `FactValidator` |
| Malformed AI output | JSON Schema and enum checks, one retry with feedback, then fallback with LOW confidence | `LlmEvidenceExtractor`, `GuardedLlm` |
| AI changing decisions | The LLM can only fill `explanation`, `rationale`, `draftMessage`; tests assert level, winner, confidence, owner, dates unchanged | `*ExplainerTest`, `DraftWriterTest` |
| Invented people | Owners only from `owner-mapping.json`; names only from the dataset; drafts naming uninvolved people are rejected | `RuleBasedActionPlanner`, `DraftWriter` |
| Uncited claims | `Finding` requires ≥ 1 evidence id; explanations must cite this case's evidence | `Finding`, `GuardedLlm` |
| Premature closure | *Final Ready* only with technical-owner validation; a non-technical *Final Ready* claim cannot win a conflict | R6, conflict rule 3 |
| Guessing | Missing project or unexplained "Blocked" → *Cannot Assess* | R1, R2 |
| Credentials | Credential-like text refused in extraction and in every output; key only from the environment, never logged or shown | `FactValidator`, `AiModeService` |
| Provider overload | ≤ 3 concurrent calls, retries on 429/5xx, then fallback; the page never breaks | `LlmConcurrencyLimiter` |
| Unreviewed status change | Official status only through a coordinator decision; override needs a reason; audit with AI snapshot | `ReviewService` |
| Unsafe rendering | Evidence highlight is computed on the server and rendered as text (no HTML injection) | `EvidenceView`, Angular interpolation |

## 8. Evaluation

### 8.1 Golden test: expected vs actual for all 10 cases

`GoldenCasesTest` runs the real Spring pipeline offline and compares every case with the expected answer: finding
types, number of conflicts, suggested level, confidence and risk. It also checks that every finding cites evidence,
that every action is linked to a finding and that every draft names the employee. **All 10 cases match.**

| Case | Employee | Tracker | Expected findings | Conflicts | Suggested level | Conf. | Risk |
|---|---|---|---|---|---|---|---|
| ONB-001 | Mila Rowan | Shadowing | NO_KT_EVIDENCE | 0 | Shadowing | LOW | MEDIUM |
| ONB-002 | Leo Marin | Access Pending | ACCESS_INCOMPLETE × 3 | 0 | Pre-Onboarding | MEDIUM | HIGH |
| ONB-003 | Nora Venn | On Track | MISSING_PROJECT, STALE_STATUS, UNVERIFIED_STATUS, NO_KT_EVIDENCE | 0 | Cannot Assess | LOW | HIGH |
| ONB-004 | Aron Bell | KT Started | MISSING_MANAGER, NO_KT_EVIDENCE | 0 | Shadowing | LOW | HIGH |
| ONB-005 | Eva Stone | Ready with Support | – | 1 (TL wins over LM) | Ready with Support | HIGH | HIGH |
| ONB-006 | Noah Lane | Pre-Onboarding | – | 0 | Pre-Onboarding | MEDIUM | LOW |
| ONB-007 | Iris Moon | On Track | STALE_STATUS, ACCESS_INCOMPLETE, UNVERIFIED_STATUS | 0 | Shadowing | LOW | HIGH |
| ONB-008 | Theo Park | Blocked | UNVERIFIED_STATUS, NO_KT_EVIDENCE | 0 | Cannot Assess | LOW | HIGH |
| ONB-009 | Lina West | KT Started | MISSING_PROJECT, UNANSWERED_REQUEST, NO_KT_EVIDENCE | 0 | Cannot Assess | LOW | HIGH |
| ONB-010 | Owen Hart | Partially Ready | NO_READINESS_DATE | 1 (self-report loses) | Partially Ready | MEDIUM | MEDIUM |

Targeted checks in the same test: Eva's Technical Lead (EV-03) beats the Line Manager (EV-04); Owen's self-report has
the lowest weight; Leo's Orion action is owned by Access Support and due the next business day (2026-10-15); owner
names come only from the dataset.

### 8.2 Test inventory

`./mvnw verify` runs **177 tests** offline in CI (GitHub Actions, JDK 25) on every push and pull request, plus a Docker
build and container smoke test.

| Area | Tests |
|---|---|
| Contract and data | `ContractTest` (4), `DatasetTest` (4), `IngestionAgentTest` (6, incl. malformed input) |
| Gap rules | one test class per rule (32 tests), `ChecklistEvaluatorTest` (4) |
| Conflict resolver | `AuthorityConflictResolverTest` (6), `ConflictResolverTest` (6), `ConflictExplainerTest` (4) |
| Readiness | `RuleBasedReadinessAssessorTest` (8), `ReadinessAssessorTest` (6), `ReadinessRationaleWriterTest` (3) |
| Planner | `RuleBasedActionPlannerTest` (6), `NextActionPlannerTest` (4), `DraftWriterTest` (5) |
| Pipeline | `GoldenCasesTest` (15), `OnboardingPipelineTest` (2) |
| Human review | `ReviewServiceTest` (4), `DecisionControllerTest` (3) |
| AI guardrails | `AiGuardrailsTest` (8), `PromptLibraryTest` (8), `FixtureEvidenceExtractorTest` (4), `AiModeServiceTest` (4), `LlmConcurrencyLimiterTest` (3), `AiEvaluationTest` (2), `AiControllerTest` (2); `LiveAiEvaluationTest` runs only with a real key |
| Web layer and UI | `WebLayerTest` (15), `CaseControllerTest` (4), `DataQualityControllerTest` (3), `ApplicationSmokeTest` (1) |

### 8.3 UI checks

`WebLayerTest` locks the demo path through the API the UI is built from: the dashboard lists 10 cases highest risk first
in OFFLINE mode; Leo's page shows *Orion Portal: awaiting application-owner approval* and an Access Support action;
Eva's page shows the conflict with the Technical Lead winning; the evidence endpoint highlights the quote; an override
without a reason is rejected and nothing is saved; an accepted decision appears in the audit log and on the dashboard;
`/actions` is grouped by owner role. The same flow was also driven end to end in a headless browser (override error,
accept, official level, audit, actions board).

### 8.4 AI evaluation

`/api/ai/evaluation` reports, per agent, provider calls, accepted outputs, rejected-then-retried, rejected twice,
fallbacks, rate limits, latency and tokens. Precision of extraction is enforced by construction (every quote is
verified); recall is not measured (see §11). The demo runs OFFLINE by default for identical results; LIVE mode gives the
same rule decisions because the LLM only supplies cited facts and text. See
[`docs/spec/ai-agents.md`](docs/spec/ai-agents.md#live-mode-hardening-and-evaluation-31).

## 9. Responsible AI

- **Human in charge.** The copilot suggests; only a coordinator decision changes the official status, an override needs
  a reason, and the audit log keeps the AI suggestion next to the human decision.
- **Transparent.** Every fact and text shows its origin (`LLM` / `FIXTURE` / `FALLBACK` / `RULE` / `TRACKER`); every
  claim cites evidence that opens with the quote highlighted; every readiness suggestion lists the rules applied and
  the missing evidence; every AI call is traced (model, prompt version, latency, tokens, outcome).
- **Conservative by default.** When evidence is thin the copilot says *Cannot Assess* or lowers its confidence instead of
  guessing; "active" is not "usable"; "closed" by a Line Manager is not final readiness.
- **No invented people, no automatic sending.** Owners come from a reviewed table; names only from the data; drafts are
  copied by a human.
- **Privacy.** All data is fictional. No credentials are extracted, stored or generated; the API key is read only from
  the environment and is never logged or displayed. Only decisions and audit entries are stored.
- **Works without AI.** OFFLINE mode runs the whole product with fixtures and templates; LIVE mode failures fall back
  instead of breaking the page.
- **Assumptions are visible.** Business rules we inferred are listed in [`ASSUMPTIONS.md`](ASSUMPTIONS.md) with the
  questions for the business owner, and live in config files rather than code.

## 10. API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/cases` | Dashboard rows, highest risk first (incl. tracker vs AI mismatch and official level) |
| `GET` | `/api/cases/{id}` | Full `CaseAnalysis` |
| `POST` | `/api/cases/{id}/analyze` | Re-run the pipeline for one case (audited) |
| `GET` | `/api/cases/{id}/evidence/{evidenceId}?quote=` | Evidence item split around the quote, for highlighting |
| `GET` · `POST` | `/api/cases/{id}/decisions` | Official decision and history · record a decision (400 when a rule is broken) |
| `GET` | `/api/cases/{id}/audit` · `/api/audit` | Audit entries for one case · latest 200 |
| `GET` | `/api/actions` | Next actions grouped by owner role |
| `GET` | `/api/meta` · `/api/ai/status` | AI mode, as-of date, labels · AI mode details |
| `GET` | `/api/ai/traces/{id}` · `/api/ai/evaluation` | AI calls per case · per-agent AI evaluation |
| `GET` | `/api/data-quality` · `/data-quality` | Ingestion problems (JSON · page) |

Unknown case ids return 404 (RFC 9457 problem JSON).

## 10a. Identity & Access

Full section: [docs/spec/identity-access.md](docs/spec/identity-access.md). In short:

- **Identity provider.** Keycloak 26.8.2 runs locally from Docker Compose. Its configuration is **realm as code**
  (`keycloak/realm-onboarding.json`): six realm roles from the brief §2, the confidential client
  `onboarding-copilot`, the `roles` and `case_id` claims, and seven fictional demo users. It contains only
  `${ENV}` placeholders, never secrets.
- **Role matrix.**
  - PMO_COORDINATOR: all cases plus **the final human decision**.
  - TECH_LEAD: records the **technical validation**, which becomes the highest-authority evidence for the Conflict
    Resolver. No decision.
  - LINE_MANAGER: read-only plus blocker notes.
  - HR: header, movement and checklist items 1–3.
  - MANAGEMENT: read-only overview.
  - EMPLOYEE: only their own case (`case_id`).
- **Enforcement.** `@PreAuthorize` on every endpoint plus case ownership. The UI hides what would be refused.
  Every audited action is signed with the authenticated username and role.
- **Fallback.** `APP_AUTH_MODE=local` (profile `local-users`) gives form login with the same users and roles, so the
  demo works without Keycloak. The badge shows "Auth: Local fallback".

## 11. Limitations and next steps

**Limitations.**
- Recall of extraction is not measured: a fact the LLM does not mention is simply missing (precision is enforced).
- Authority weights, owner mapping and thresholds are our assumptions (A1–A18) until confirmed by the business owner.
- Single-coordinator prototype: no authentication, roles or multi-user editing; "decided by" is free text.
- File-based input and an as-of date; no live connection to mail, the tracker or ITSM.
- Explanations can pass the checks and still be vague; they never change a decision.

**Next steps.**
- Connectors for real sources (mailbox, tracker spreadsheet, ITSM) in place of files.
- An employee view: what is still missing for me, and who owns it.
- Role-based access and SSO; the Technical Lead validating readiness in the app.
- Learning from coordinator overrides to tune authority weights on real decisions.
- A recall check for extraction on a labelled set of emails.

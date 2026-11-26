# Assumptions and open questions

The brief leaves some business rules open. This file lists every assumption that is **built into the code, the config
or the tests**, where it lives, and what changes if the business owner answers differently. Most of them are config
values (`src/main/resources/data/config/*.json`, `application.properties`), not code.

❓ = to confirm with the business owner, **Erjon Rrumbullaku**, at the Business Owner checkpoint.

## Checkpoint with the business owner

| | |
|---|---|
| Who | Erjon Rrumbullaku (Business Owner) |
| When | Day 1, slot booked: _to fill in_ (windows: 10:00–13:00 or 14:00–16:00) |
| Team members present | _to fill in_ |
| What we bring | the approach (7 agents, rules decide, AI explains, human confirms), the Leo / Eva walkthrough, the ❓ questions below |

Record each answer in the **Answer** column of the tables below. If an answer changes a rule, change the config value
named in **Where**, re-run `./mvnw verify` (the golden test will show which cases change), and note the change here.

## Users and scope

| ID | Assumption | Where | Answer |
|---|---|---|---|
| A1 ❓ | The primary user is the **PMO / Onboarding Coordinator**. They see all cases, decide the official readiness status and send the follow-ups. | UI, `review/` | |
| A2 ❓ | The secondary user is the **Technical Lead**, who supplies KT evidence and validates final readiness, but does not use the app in this prototype. | `source-authority.json` (`technicalOwnerRoles`) | |
| A3 | Readiness is assessed **as of 2026-10-14**, the last date in the evidence. Using today's real date would make every record stale. | `app.reference-date` | |

## Reading the tracker and the evidence

| ID | Assumption | Where | Answer |
|---|---|---|---|
| A4 ❓ | The tracker's **"Manager" column is the Line Manager**. It is the only person's name the copilot may put on an action; every other owner is a role, shown as "owner name unknown". | `EmployeeCase.manager`, `owner-mapping.json` | |
| A5 ❓ | **"VPN is active" does not mean usable.** An account is complete only when the employee has used it. "Active" or "provisioned" proves only *Provisioned*. | `AccessSignal`, `access-states.json` | |
| A6 ❓ | A tracker row is **stale** when its last update is **more than 7 calendar days** before the as-of date. A request is **unanswered** after **more than 3 business days** with no reply. | `app.stale-days`, `app.unanswered-business-days` | |
| A7 | Business days are Monday to Friday. **Public holidays are ignored.** | `BusinessDays` | |
| A8 | Tracker statuses map to readiness levels as follows: "Access Pending" → *Pre-Onboarding*, "KT Started" → *Shadowing*. **"On Track" and "Blocked" are not readiness levels**: they say nothing verifiable about KT progress, so they need evidence (finding `UNVERIFIED_STATUS`). | `ReadinessLevel.fromTrackerStatus` | |
| A9 | Email 8 (Project Atlas documentation) belongs to **Noah Lane**, the only Atlas case. | `EV-08` front matter | |
| A10 | **Lina West also gets `NO_KT_EVIDENCE`**: her tracker says "KT Started", but no KT owner has been assigned (her request for one is unanswered). | `NoKtEvidenceRule`, golden test | |
| A11 | *Not Started*, *Pre-Onboarding* and *Cannot Assess* are copilot-only levels added to the brief's KT scale, for states the brief does not name. | `readiness-levels.json` | |

## Resolving conflicts and suggesting readiness

| ID | Assumption | Where | Answer |
|---|---|---|---|
| A12 ❓ | **Technical readiness authority:** Technical Lead = Technical Manager = KT Owner (100) > Line Manager (60) > PMO tracker / PMO Coordinator / Project Manager (40) > employee self-report (20). On equal weight the newer evidence wins; equal weight and equal date go to a human. | `source-authority.json` | |
| A13 ❓ | **Access authority:** Access Support = Application Owner (100) > Project Manager (60) > PMO tracker (40) > technical roles and Line Manager (30) > employee (20). | `source-authority.json` | |
| A14 | **Final readiness** needs observed execution **and** technical-owner validation (from the brief). Without them the suggestion is capped at *Ready with Support* (rule R6). Access that is not usable caps it at *Supported Execution* (R5). A missing project or role gives *Cannot Assess* (R1). | `RuleBasedReadinessAssessor` | |

## Planning next actions

| ID | Assumption | Where | Answer |
|---|---|---|---|
| A15 ❓ | **Application-owner approvals are chased by Access Support.** Only the application owner can approve, but Access Support owns the follow-up. | `owner-mapping.json` | |
| A16 ❓ | Owner roles per gap: a missing project goes to the **Technical Manager**, a missing manager to **HR**, a stale tracker to the **PMO Coordinator**, KT evidence and the readiness date to the **Technical Lead**, and an unexplained "Blocked" to the **Line Manager**. | `owner-mapping.json` | |
| A17 | Due dates are counted in business days from the as-of date: **HIGH → 1, MEDIUM → 3, LOW → 5**. | `Severity.dueInBusinessDays` | |
| A18 | Drafts are **never sent** by the copilot. The coordinator copies, checks and sends them. | UI, `DraftWriter` | |

## Questions for Erjon

1. Who uses this day to day: the PMO / Onboarding Coordinator alone, or also Technical Leads and Line Managers? (A1, A2)
2. Is the tracker's "Manager" column the Line Manager, or the Project / Technical Manager? (A4)
3. When Access Support says an account is "active", do you treat it as done, or only once the employee has used it? (A5)
4. When is a tracker row too old to trust: after one week? And how long can a request stay unanswered before it is escalated? (A6)
5. When the Technical Lead and the Line Manager disagree about readiness, whose word counts? Is the order Technical Lead > Line Manager > tracker > self-report right? (A12, A13)
6. Who chases an application-owner approval: Access Support, the Project Manager or the coordinator? (A15)
7. Are the owner roles in A16 the people you would actually chase?
8. What makes onboarding "closed" for you: the Line Manager's word, or technical-owner validation of observed work? (A14)
9. Would the coordinator rather have the copilot draft the follow-up emails, or also send them after approval? (A18)

---
marp: true
theme: default
paginate: true
size: 16:9
title: Onboarding Readiness Copilot
style: |
  section { font-family: "Segoe UI", system-ui, Arial, sans-serif; font-size: 30px; color: #111418; padding: 50px 70px; }
  h1 { font-size: 54px; color: #111418; }
  h2 { font-size: 40px; color: #0b4fa3; margin-bottom: 0.4em; }
  strong { color: #0b4fa3; }
  table { font-size: 24px; }
  th { background: #111418; color: #fff; }
  section.lead { background: #111418; color: #fff; }
  section.lead h1, section.lead strong { color: #fff; }
  section.lead p { color: #d7dce3; }
  .small { font-size: 20px; color: #3d4450; }
  img { box-shadow: 0 4px 18px rgba(0,0,0,.18); border-radius: 6px; }
---

<!-- _class: lead -->
<!-- _paginate: false -->

# Onboarding Readiness Copilot

**"Is this person actually ready to work independently?"**

An evidence-based copilot for onboarding & knowledge-transfer coordinators.
*AI proposes. Rules decide. People confirm.*

Team QuadCore · Engineering Albania Student Hackathon 2026

---

## The tracker says one thing. The evidence says another.

| Employee | Tracker | What the emails actually show |
|---|---|---|
| Leo Marin | Access Pending | 3 accounts requested 07-Oct. 14-Oct: VPN *active* (unconfirmed), Orion *awaiting approval*, Helix *not provisioned* |
| Eva Stone | Ready with Support | Technical Lead: *Ready with Support*. Line Manager: *onboarding closed* |
| Iris Moon | On Track | Last update 20-Sep. Nothing since. |
| Theo Park | Blocked | No blocker named anywhere |

Coordinators reconcile this by hand, case by case, email by email.

---

## Our answer: seven agents, one human decision

1. **Ingestion**: tracker + emails, flaws kept, problems reported
2. **Evidence Extractor** (LLM): facts with a **verbatim quote**, validated
3. **Gap Detector**: 8 rules + the 11-item checklist
4. **Conflict Resolver**: source-authority matrix decides, LLM explains
5. **Readiness Assessor**: suggestion + caps (*no Final Ready without the technical owner*)
6. **Next-Action Planner**: owner, due date, draft. **Never invents people, never sends.**
7. **Human Review**: the coordinator decides; every decision audited

<span class="small">Java 25 · Spring Boot 4.2 · Spring AI + Claude · Angular 22 · runs fully offline</span>

---

## Live demo: the dashboard

![w:1050](../screenshots/01-dashboard.png)

---

## Leo: the access blocker, with its evidence

![w:1050](../screenshots/02-leo-evidence.png)

---

## Leo: what the coordinator does next

![w:1050](../screenshots/03-leo-access-actions.png)

---

## Eva: the conflicting update, resolved and explained

![w:1050](../screenshots/04-eva-conflict.png)

---

## A human makes the call

![w:540](../screenshots/05-decision-validation.png) ![w:540](../screenshots/06-actions-board.png)

Accept · Override **with a reason** · Request more info. Stored with the AI suggestion it was made against.

---

## Responsible AI, by construction

- **Grounded:** every fact quotes its email verbatim, or it is rejected
- **Non-decisive:** the LLM writes explanations and drafts only; tests prove it cannot change a level, winner, owner or date
- **Transparent:** every fact and text shows its origin; every claim opens its source
- **Conservative:** thin evidence → *Cannot Assess*; "active" ≠ usable; "closed" ≠ final ready
- **Works without AI:** offline by default, graceful fallback in live mode
- **Tested:** 177 tests in CI, including a golden test for all 10 cases

---

## Real vs simulated · limitations · next

| Real | Simulated |
|---|---|
| 7-agent pipeline, rules, conflict resolution, readiness caps, planning | The 10 cases and 8 emails (fictional, from the brief) |
| Claude via Spring AI (live mode), guardrails, traces | Offline fixtures in place of live extraction |
| Decisions + audit log, Angular UI, REST API | No real mailbox, HR or ticketing; drafts are copied, not sent |

**Limitations:** extraction recall not measured · weights and owners are assumptions to confirm · no login yet
**Next:** connectors to the real mailbox and tracker · an employee view · learning from coordinator overrides

---

<!-- _class: lead -->
<!-- _paginate: false -->

# Thank you

**AI proposes. Rules decide. People confirm.**

github.com/MateosXhukellari/quad-core · `./mvnw spring-boot:run` → http://localhost:8080

# Demo script (9 minutes)

**Story:** Leo Marin's access blocker is the main story. Eva Stone's conflicting readiness update is the second story,
and the backup if time is short. The slot is strict (kickoff slide 14 says 10 minutes, slide 8 says 9), so we aim for
**9:00**. What the judges must see (slide 14): the access blocker or the conflicting update, **the evidence trail**,
and **what the user does next**.

Slides: [`docs/demo/slides.md`](docs/demo/slides.md) (Marp), exported to [`docs/demo/slides.pdf`](docs/demo/slides.pdf).
They include screenshots of every demo step, so the talk works even if the laptop or the projector fails.

## Before the demo (10 minutes before)

```bash
./mvnw -q clean package -DskipTests
APP_AI_MODE=offline java -jar target/onboarding-readiness-copilot-0.1.0-SNAPSHOT.jar --spring.datasource.url=jdbc:h2:mem:demo
```

- **Offline mode** (badge "AI OFFLINE"): no network needed, identical results every run.
- **`jdbc:h2:mem:demo`** starts with an empty decision log, so no rehearsal decisions show up on stage. (The default
  `./mvnw spring-boot:run` keeps decisions in `./.h2/`; delete that folder for a clean run.)
- Browser: one window, zoom 110–125 %, bookmarks bar hidden. Open these tabs in order:
  1. `http://localhost:8080/`
  2. `http://localhost:8080/cases/ONB-002`
  3. `http://localhost:8080/cases/ONB-005`
  4. `http://localhost:8080/actions`
- Slides open in a second window (PDF or Marp preview), on slide 1.
- Check: dashboard shows **10 of 10 cases**, the header shows **AI OFFLINE** and **Input data: OK**.

## Login (#24)

- Before the demo: `docker compose up -d keycloak`, then start the app with `.env` loaded, and open
  http://localhost:8080.
- **Log in as `coordinator`** for the Leo / Eva flow. Only the PMO Coordinator sees the decision panel.
- Optional, 30 seconds each:
  - `leo.marin` sees **only his own case**: the list has one row, and opening ONB-005 returns 403.
  - `techlead` has **no decision panel**. Instead, record a **Technical validation** on Eva; her conflict now cites
    `TV-1`, and the official status still waits for the coordinator.
- **If Keycloak is down:** `APP_AUTH_MODE=local DEMO_PASSWORD=... ./mvnw spring-boot:run` uses the same users. The
  badge says "Auth: Local fallback".

## Running order

| Time | Who | Screen | What to show and say |
|---|---|---|---|
| 0:00–1:00 | Presenter 1 | Slides 1–2 | **The problem.** "Is this person actually ready to work independently?" The tracker says one thing, the evidence another: Leo "Access Pending", Eva "Ready with Support" *and* "closed", Iris "On Track" for 24 days with no update. Coordinators reconcile this by hand. |
| 1:00–1:45 | Presenter 1 | Slide 3 | **Our answer.** Seven agents. *AI proposes, rules decide, people confirm.* The LLM reads the emails and writes text; rules decide gaps, conflicts, readiness and owners; the coordinator makes the official call. |
| 1:45–2:30 | Presenter 2 | Tab 1 `/` | **Dashboard.** 10 cases, highest risk first. Point at the counts (7 high risk, 3 blocked, 2 stale, 10 awaiting a decision), the **Needs attention because** column and the **Tracker differs from evidence** chip: *"4 of 10 tracker statuses are not supported by the evidence."* Click the **Blocked** count to filter, then **All cases**. (Press `/` to search.) |
| 2:30–4:30 | Presenter 2 | Tab 2 Leo | **The access blocker.** Header: *tracker says Access Pending, AI suggests Pre-Onboarding, official: not decided.* **What's wrong:** three findings. Click **EV-02** on *Orion Portal: awaiting application-owner approval*: the side panel opens the email with the quote highlighted. *"Every claim cites its evidence."* Close the panel, open **Access**: requested ✔, approved ✘, provisioned ✘, usable ✘. *"Active is not usable: Nova VPN is active, but nobody confirmed Leo can use it."* |
| 4:30–5:30 | Presenter 2 | Tab 2 Leo, **Next actions** | **What the user does next.** *Chase Access Support for Leo's Orion Portal approval*, owner **Access Support**, due **15 Oct** (next business day), HIGH. Owner name says *unknown*: *"we never invent people."* Click **Copy draft**: *"the copilot never sends anything; the coordinator does."* |
| 5:30–6:15 | Presenter 2 | Tab 2 Leo, **Decision** | **Human in charge.** Choose **Override** and click **Review decision…** without a level or reason: inline errors and a character counter (*"Explain the override in at least 10 characters"*). Then **Accept** → **Review decision…** → the confirmation dialog → **Accept suggestion**: a toast confirms, the official status becomes *Pre-Onboarding* everywhere on the page, and the new entry slides into the decision record with the AI suggestion it was made against. |
| 6:15–7:30 | Presenter 3 | Tab 3 Eva | **The conflicting update** (cut this block if behind time). Technical Lead says *Ready with Support* [EV-03], Line Manager says *onboarding closed* [EV-04]. **Wins / Rejected** side by side, rule: *Technical Lead 100 > Line Manager 60*. *"Final readiness needs technical-owner validation, so the copilot will not close Eva's onboarding."* Click **EV-04** to show the quote. |
| 7:30–8:00 | Presenter 3 | Tab 4 `/actions` | **The coordinator's chase list**, grouped by owner: Access Support, Technical Manager, PMO, Technical Lead… One screen to start the day. |
| 8:00–8:40 | Presenter 1 | Slides 8–9 | **Responsible AI, and what is simulated.** Quotes are verified verbatim; the LLM cannot change a decision; offline mode by default; 177 tests including a golden test for all 10 cases. Simulated: the data (from the brief), offline fixtures instead of live extraction, no real email or HR systems. |
| 8:40–9:00 | Presenter 1 | Slide 10 | **Limitations and next improvement.** Connectors to the real mailbox and tracker; an employee view ("what's still missing for me"); learning from coordinator overrides. Thank you. |

**If behind schedule:** at 6:15, skip Eva (say one sentence and show slide 6 instead) and go straight to `/actions`.
**If ahead:** after Eva, open `/audit` to show both decisions with their AI snapshots.

## What we say is simulated

- **The data:** the 10 tracker rows and 8 evidence items are the fictional dataset from the brief, encoded verbatim with
  its flaws.
- **The AI in the demo:** offline mode uses hand-written fixtures that pass the same validator as live LLM output.
  With `ANTHROPIC_API_KEY` set, Claude extracts the facts and writes the texts; the rule decisions are the same.
- **No real systems:** no mailbox, HR system, ticketing or identity provider. Drafts are copied, not sent.
- **The date:** everything is evaluated as of 2026-10-14, the last day of the evidence.

## Limitations (if asked)

- Recall of extraction is not measured: precision is enforced (every quote is verified), but a fact the LLM does not
  mention is missed.
- Authority weights, owner mapping and thresholds are our assumptions until the business owner confirms them
  ([`ASSUMPTIONS.md`](ASSUMPTIONS.md)); they are config, not code.
- Single-coordinator prototype: no login or roles.

## Likely questions

| Question | Answer |
|---|---|
| What if the LLM makes something up? | Every fact must quote the email verbatim; the validator rejects anything else, retries once, then falls back. The UI shows where every fact came from. |
| Why not let the AI decide readiness? | The brief requires final readiness to rest on observed execution and technical-owner validation. That is a rule, so code enforces it, and a human makes the official call. |
| Who decides the authority order? | It is a config table (`source-authority.json`) we propose and the business owner confirms. |
| What happens with a real API key? | Same screens; facts show origin "AI (validated)" and the AI trace shows real model calls, latency and tokens. |
| How do you know it is right? | A golden test checks all 10 cases (findings, conflicts, level, confidence, risk); 177 tests run in CI. |

## Rehearsal log

Rehearse once with a timer, in the real room setup if possible (projector resolution, zoom).

| Date / time | Presenters | Total time | Over-running block | Fix |
|---|---|---|---|---|
| _to fill in_ | | | | |

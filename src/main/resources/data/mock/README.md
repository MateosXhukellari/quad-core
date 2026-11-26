# Mock test cases (#54)

**Fictional** onboarding cases for testing the copilot beyond the 10 Starter Pack cases. Off by default; turn on with
`APP_DATA_INCLUDE_MOCK=true` (property `app.data.include-mock`). The Starter Pack data in `data/employees.json` and
`data/evidence/` is never changed, and the golden test for ONB-001..ONB-010 is unaffected. Mock cases carry a
**mock** chip on the dashboard and `"mock": true` in `GET /api/cases`.

| Case | Employee | Tracker says | What it exercises | Expected outcome (offline) |
|---|---|---|---|---|
| ONB-011 | Ada Quinn | Partially Ready | Technical Lead validates observed execution; all access used | **Final Ready**, no gaps |
| ONB-012 | Ben Ortiz | Blocked | "Blocked" **with** a stated blocker and owner (BLOCKER fact) | not flagged as unverified; Cannot Assess |
| ONB-013 | Cara Lind | On Track | Stale "On Track", tracker is the only source | stale + unverified + no KT evidence |
| ONB-014 | Dev Arun | KT Started | Missing manager; request to HR unanswered for 6 business days | missing manager + unanswered request |
| ONB-015 | Elin Shaw | Pre-Onboarding | Future start, project not allocated | missing project → Cannot Assess |
| ONB-016 | Finn Rao | Ready with Support | Technical Lead vs KT Owner (equal authority, same day) disagree | conflict left to a human, confidence lowered |
| ONB-017 | Gia Moss | Access Pending | PM says accounts are in use; Access Support later says Orion awaits approval | probe for access conflicts (see note) |
| ONB-018 | Hugo Lee | Shadowing | Shadowing evidence, KT folder reference, no readiness date | no readiness date |
| ONB-019 | Ines Vale | Partially Ready | Stale tracker, self-report only | stale; Partially Ready |
| ONB-020 | Jae Moon | Pre-Onboarding | Access requested yesterday | access incomplete, not yet unanswered |

Note on ONB-017: the access ledger only moves states forward, so the Project Manager's earlier "already using them"
(USABLE) outweighs Access Support's later "awaiting approval" and no access gap is raised today. The case is kept as a
probe for that behaviour; it is not pinned by a test.

Files: `employees.json` (tracker rows), `evidence/EV-M*.md` (front-matter + verbatim body), `fixtures/extractions.json`
(offline extractions, validated by `FactValidator` at start-up like the Starter Pack fixtures).

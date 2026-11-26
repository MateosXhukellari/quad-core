# Contributing

## Team Git workflow

- **Branches:** `main` (protected, final PR only) ← `develop` (integration) ← `feat/<issue-number>-<slug>`.
- Each person runs Claude Code on **their own issue in their own branch**: "Implement issue #N, follow its acceptance criteria, keep to the contracts in issue #2".
- PRs into `develop` must link `Closes #N`, pass CI, and get one teammate's review. Keep them small; merge at least once per hour.
- Don't change the shared domain model without telling the team in the issue #2 thread.
- Stop adding features at **20:30**; after **21:00** only docs and fixes. Deadline **22:00 Albania time** — commits after that don't count.

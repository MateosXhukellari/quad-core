# Contributing

## Team Git workflow

- **Branches:** `main` is the only integration branch (`develop` was removed). Work in a personal branch or `feat/<issue-number>-<slug>`, branched from `main`.
- Each person runs Claude Code on **their own issue in their own branch**: "Implement issue #N, follow its acceptance criteria, keep to the contracts in issue #2".
- Run `git pull origin main` before you start an issue and again before you merge, and resolve conflicts in your branch, never on `main`.
- PRs into `main` must link `Closes #N`, pass CI (`./mvnw -B clean verify`), and get one teammate's review. Keep them small; merge at least once per hour.
- Never force-push `main` and never merge with a red build.
- Don't change the shared domain model without telling the team in the issue #2 thread.
- Stop adding features at **20:30**; after **21:00** only docs and fixes. Deadline **22:00 Albania time** — commits after that don't count.

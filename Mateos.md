# Mateos.md — agent instructions for Mateos (MateosXhukellari)

Read this first when Claude Code works for **Mateos** in this repo. It covers which issues are his,
the order to do them in, and the Git workflow to follow for each one.

- Repo: `MateosXhukellari/quad-core` · personal branch: **`mateos`** · integration target: **`main`**
- Deadline: **22:00 Europe/Tirane** (commits after it don't count). Feature freeze **20:30**; after **21:00** only docs and fixes.
- Team contract: issue #2 (`src/main/java/al/hackathon/onboarding/domain` + one interface per agent).
  Don't change it without posting in the #2 thread first.

## My issues (in working order)

| # | Issue | Milestone | Status | Notes |
|---|---|---|---|---|
| 1–5 | Scaffold, contract, dataset, ingestion, gap detector | M1/M2 | ✅ done | Merged into `main` (PRs #25–#29, #35) |
| 32 | Show data-quality problems from ingestion | M3 18:30 | ✅ done | `GET /api/data-quality`, `GET /data-quality`, banner fragment `fragments/data-quality :: banner` (handed to Lediokll on #17) |
| 34 | Optional Dockerfile | M4 21:00 | ✅ done | PR #36; verified by the CI `docker` job (no Docker on this laptop); README note goes through #21 |
| 6 | Golden test, all 10 cases offline | M2 15:30 | ✅ done | `GoldenCasesTest`, 15 tests green on `main` |
| 7–11 | Conflict resolver, readiness, planner, pipeline + REST, human review (Orest-Z's) | M2/M3 | ✅ done | Ported from `ref/claude-full-pipeline` onto orgito's #37, at Mateos's request |
| 23 | Final integration PR + handover | M4 21:00 | 🟡 in review | Fresh-clone verify ✅ (177 tests). Reviewers `federico-memetaj-eng` + `lici-eng` invited, final PR open. To do: email the organisers |
| 24 | Team Git workflow | – | ✅ done | CONTRIBUTING.md updated to the main-only workflow (`develop` removed) |

Other people's issues (don't implement them unless Mateos asks): #33 Orest-Z ·
#31 orgito1015 (#12–#16 done in PR #37) · #17–#22 + #30 Lediokll.

## Workflow for every issue (do these steps in order)

```bash
# 0. Start on my branch and bring in everything new from main
git checkout mateos
git pull --no-rebase origin main          # resolve conflicts here, never on main

# 1. Implement the issue (follow its scope + acceptance criteria), with tests
./mvnw -B clean verify                    # must be green before committing

# 2. Commit with a conventional message that references the issue
git add <files>
git commit -m "feat: <what> (#<issue>)"   # or test: / docs: / fix: / chore:
git push origin mateos

# 3. Merge into main only if there is no conflict
git checkout main
git pull origin main
git merge --no-ff mateos -m "Merge branch 'mateos': <what> (#<issue>)"
#   ├─ no conflict → ./mvnw -B clean verify → git push origin main → close the issue with a short comment
#   └─ conflict    → git merge --abort, go back to mateos, `git pull origin main`, fix it there, then retry step 3

# 4. Go back to mateos and start the next issue at step 0
git checkout mateos
```

Rules:
- **One issue at a time**: steps 0→4 per issue, merged before the next one starts.
- **Always `git pull origin main` before starting an issue** (step 0) and before merging (step 3).
- Never force-push `main`. Never merge with a red build.
- Close the issue only after its work is on `main` and CI is green (`gh run list --limit 1`).
- Keep the dataset's flaws: don't "fix" `employees.json`.
- No secrets: the API key comes only from `ANTHROPIC_API_KEY`, and `.env` is gitignored.

## Setup notes for this machine

- JDK 25 (Temurin) + Maven wrapper: `./mvnw spring-boot:run` → http://localhost:8080 (offline mode needs no key).
- Remotes: `origin` = quad-core, `old-copilot` = the first repo created by mistake (leave it alone).
- Pushing over HTTPS: the system git credential helper (libsecret) is missing. Either run `gh auth setup-git` once,
  or push with `git -c credential.helper= -c 'credential.helper=!gh auth git-credential' push origin <branch>`.
- Adding collaborators (#23) must be done by Mateos himself:
  `gh api -X PUT repos/MateosXhukellari/quad-core/collaborators/<login> -f permission=push`

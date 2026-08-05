# Branching strategy

This project uses **GitFlow**, the model most large enterprise teams run because it
supports scheduled releases, parallel work and emergency fixes at the same time.

## The branches

| Branch | Lives | Deploys to | Protected |
|---|---|---|---|
| `main` | Forever | PRODUCTION | Yes — PR + approval + green CI |
| `develop` | Forever | DEV | Yes — PR + green CI |
| `feature/PAY-###-*` | Days | — | No |
| `bugfix/PAY-###-*` | Days | — | No |
| `release/x.y.z` | Days | UAT | No |
| `hotfix/PAY-###-*` | Hours | PRODUCTION | No |

```
main     ●───────────────────────●──────────●        ← production, tagged v0.1.0, v0.2.0
          \                     /          /
release    \          ●────────●          /          ← stabilise, UAT sign-off
            \        /                   /
develop  ●───●──●───●──●────────────●───●            ← integration, auto-deploys to DEV
              \    /    \          /
feature        ●──●      ●────────●                  ← your day-to-day work
```

**Why not just commit to `main`?** Because `main` must always be deployable to
production. If unfinished work sits on it, you cannot ship an urgent fix without
also shipping whatever half-done feature is in the way.

---

## Everyday flow

```bash
git checkout develop
git pull origin develop
git checkout -b feature/PAY-104-reject-currency-mismatch

# …work, commit in small pieces…

./mvnw spotless:apply && ./mvnw verify     # green locally before pushing
git push -u origin feature/PAY-104-reject-currency-mismatch
gh pr create --base develop --title "PAY-104: reject cross-currency transfers"
```

Merge with **squash** into `develop`: one ticket becomes one commit, so the history
reads as a list of delivered changes rather than "wip", "fix", "fix again".

### Keeping a long-lived branch current

```bash
git checkout feature/PAY-104-reject-currency-mismatch
git fetch origin
git rebase origin/develop        # replay your work on top of the latest develop
# resolve conflicts, then:
git push --force-with-lease      # NEVER plain --force
```

`--force-with-lease` refuses to push if someone else has pushed since you last
fetched. Plain `--force` silently deletes their work.

> Rebase only branches that are yours alone. Rewriting history on a branch a
> colleague has already pulled will corrupt their local copy.

---

## Release flow

```bash
git checkout -b release/0.2.0 develop     # cut the release; develop is now open for 0.3.0
# only bug fixes go onto the release branch — no new features
# deploy to UAT, business signs off

git checkout main && git merge --no-ff release/0.2.0
git tag -a v0.2.0 -m "Release 0.2.0"
git push origin main --tags               # triggers cd-prod.yml → approval gate

git checkout develop && git merge --no-ff release/0.2.0   # fold fixes back
```

Merging the release branch back into `develop` is the step people forget, and the
result is a bug that was fixed for the release reappearing in the next one.

---

## Hotfix flow

Production is broken. You cannot wait for the normal cycle.

```bash
git checkout -b hotfix/PAY-311-transfer-timeout main    # branch from MAIN, not develop
# minimal fix — smallest change that resolves the incident, nothing else
git commit -m "PAY-311: raise connection timeout to prevent transfer failures"

git checkout main && git merge --no-ff hotfix/PAY-311-transfer-timeout
git tag -a v0.2.1 -m "Hotfix 0.2.1"
git push origin main --tags

git checkout develop && git merge --no-ff hotfix/PAY-311-transfer-timeout
```

Branch from `main` because `develop` contains unreleased work you must not ship
during an incident. Merge back into `develop` or the fix disappears at the next release.

---

## Naming

**Branches** — `<type>/PAY-<number>-<short-description>`, lowercase, hyphenated.
Types: `feature`, `bugfix`, `hotfix`, `release`, `chore`. Enforced by CI.

**Commits**
```
PAY-104: reject transfers where account currency differs
│        │
│        └─ imperative mood, under ~70 chars, no trailing full stop
└─ ticket id, always
```
Then a blank line and a body explaining **why**, not what — the diff already shows what.

**PR titles** must start with the ticket id. The `traceability` job in CI enforces
this, which is how the repo stays auditable.

---

## Branch protection on `main` and `develop`

Configured in repo Settings → Branches:

- Require a pull request before merging
- Require the `CI passed` status check
- Require review from Code Owners (see [`.github/CODEOWNERS`](../.github/CODEOWNERS))
- Require branches to be up to date before merging
- Block force pushes and deletions

These rules are the reason nobody can push a broken build straight to production —
including you, including the tech lead. That is the point.

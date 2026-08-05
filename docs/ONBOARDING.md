# Onboarding — How work actually gets done here

Written for someone joining their first enterprise delivery team. It describes the
rhythm of the job at a large services company (TCS, Cognizant, Infosys, Accenture,
Capgemini) and maps each step onto something concrete in this repository.

---

## 1. The people around you

You will hear these titles constantly. Knowing who decides what saves you weeks.

| Role | What they actually do | When you go to them |
|---|---|---|
| **Product Owner / BA** | Owns the backlog and decides *what* gets built and in what order | The requirement is ambiguous or contradictory |
| **Scrum Master / Delivery Lead** | Runs the ceremonies, removes blockers, protects the sprint scope | You are blocked, or someone is adding work mid-sprint |
| **Tech Lead / Architect** | Owns technical design and standards; usually a mandatory PR reviewer | Design decisions, "which pattern should I use here" |
| **Senior / Module Lead** | Your day-to-day reviewer and mentor | Stuck for more than ~an hour |
| **QA** | Writes and runs test cases against acceptance criteria | Before you mark a ticket Done |
| **DevOps / SRE** | Owns pipelines, environments, deployments, monitoring | Pipeline broken, environment down, need a secret configured |
| **DBA** | Reviews and approves schema changes in regulated shops | Any Flyway migration touching a large or sensitive table |

> **The single most valuable habit for a fresher:** ask early, but ask well.
> "It doesn't work" wastes a senior's time. "PAY-104 fails with `CURRENCY_MISMATCH`;
> I expected the transfer to succeed because both accounts show INR — here's the
> correlation id" gets you an answer in two minutes.

---

## 2. The sprint

Most teams run **two-week sprints**. The ceremonies:

| Ceremony | When | What happens | What you do |
|---|---|---|---|
| **Sprint Planning** | Day 1, 2–3 hrs | Team pulls stories from the backlog into the sprint and commits | Ask questions about anything unclear. This is your last cheap chance. |
| **Daily Stand-up** | Every day, 15 min | Yesterday / today / blockers | Be specific and short. Raise blockers *here*, not silently. |
| **Backlog Refinement** | Mid-sprint, 1 hr | Estimate and clarify upcoming stories | Learn how estimation works by listening |
| **Sprint Review / Demo** | Last day | Demo working software to stakeholders | You may demo your own ticket |
| **Retrospective** | Last day | What went well / badly, and one action to change | Speak honestly. Retros are about process, not blame. |

**Story points** measure relative effort and uncertainty, not hours. A 1 is trivial,
a 13 is "too big, split it". Do not try to convert points to hours — the whole point
is that humans estimate relative size well and absolute time badly.

**Velocity** is the number of points a team completes per sprint. It is a planning
tool for the team, not a performance measure for individuals. Anyone using it to
compare developers is misusing it.

---

## 3. The environments

Code moves right, one gate at a time. Nothing skips a stage.

```
LOCAL  →  DEV  →  SIT/QA  →  UAT  →  PRODUCTION
```

| Environment | Purpose | Who deploys | Data |
|---|---|---|---|
| **LOCAL** | Your laptop, `docker compose up` | You, constantly | Fake |
| **DEV** | Integration between teams | Automatic on merge to `develop` | Fake |
| **SIT / QA** | QA runs the full regression suite | Automatic or scheduled | Masked |
| **UAT** | Business users sign off | Release manager | Masked production-like |
| **PRODUCTION** | Real customers, real money | Approved release only | Real — treat with fear |

In this repo: [`cd-dev.yml`](../.github/workflows/cd-dev.yml) deploys DEV automatically,
and [`cd-prod.yml`](../.github/workflows/cd-prod.yml) pauses for human approval on the
`production` GitHub Environment. That pause is your change-control gate.

**You will never have production write access as a fresher.** This is not distrust —
it is that access must be auditable and limited. Read-only log access is normal.

---

## 4. A ticket, end to end

This is the loop you will repeat for years. Follow it exactly.

### Step 1 — Pick up the ticket

At planning you are assigned `PAY-104: Reject transfers between different currencies`.
Move it from **To Do** to **In Progress** *before* you start. The board is how everyone
else knows what you are doing; a stale board causes duplicated work.

Read the acceptance criteria. If you cannot restate them in your own words, ask now.

### Step 2 — Branch from `develop`

```bash
git checkout develop
git pull origin develop          # ALWAYS pull first — never branch from stale code
git checkout -b feature/PAY-104-reject-currency-mismatch
```

The ticket id goes in the branch name. Six months later this is how anyone finds
the discussion behind a line of code.

### Step 3 — Write the test first, then the code

The acceptance criteria *are* your test names:

```java
@Test
@DisplayName("this service refuses to guess an exchange rate")
void rejectsCurrencyMismatch() { … }
```

Writing the test first forces you to decide what "done" means before you have
convinced yourself that whatever you built is fine.

### Step 4 — Commit in small, meaningful pieces

```bash
git add src/main/java/… src/test/java/…
git commit -m "PAY-104: reject transfers where account currency differs

Transfers between accounts of different currencies were silently
succeeding, moving a numerically equal amount and inventing value.
Now returns 422 CURRENCY_MISMATCH.

- add CurrencyMismatchException with stable error code
- validate both source and destination currency in TransferExecutor
- add integration test covering INR -> USD"
```

Format: `PAY-104: <imperative summary under ~70 chars>`, blank line, then *why*.
Not "fixed stuff", not "changes", not "asdf". Your commit history is read far more
often than it is written.

### Step 5 — Run the build locally before pushing

```bash
./mvnw spotless:apply   # auto-format
./mvnw verify           # everything CI will run
```

Pushing a build that fails formatting wastes ten minutes of CI and signals
carelessness. Run it locally first, every time.

### Step 6 — Push and open a PR

```bash
git push -u origin feature/PAY-104-reject-currency-mismatch
gh pr create --base develop --title "PAY-104: reject cross-currency transfers"
```

Fill in the PR template honestly. Then **read your own diff first** — you will catch
a debug print, a commented-out block, or a stray file most of the time.

### Step 7 — CI runs

[`ci.yml`](../.github/workflows/ci.yml) checks formatting, runs 90 tests against a
real PostgreSQL, enforces the coverage gate, builds the Docker image and smoke-tests
that the container actually starts, then scans for vulnerabilities.

**A red pipeline is your problem to fix, immediately.** Leaving CI broken blocks the
whole team.

### Step 8 — Code review

Expect comments. Everyone gets them; they are about the code, not about you.

- Respond to every comment — fix it, or explain why not.
- Disagreeing is fine and often correct. Do it with reasoning: *"I used pessimistic
  locking rather than optimistic because under contention the retry storm costs more
  than the lock."*
- Never merge over an unresolved objection from a reviewer.
- When you review others: be specific, suggest the fix, and separate "this is broken"
  from "I would have written it differently".

### Step 9 — Merge

Squash-merge into `develop`. The ticket auto-closes because the PR body said
`Closes #12`. DEV deploys automatically.

### Step 10 — Verify and hand over

Check DEV actually works, then move the ticket to **Ready for QA** and tell QA what
changed. **A ticket is not Done when the code is merged** — it is Done when it meets
the Definition of Done below.

---

## 5. Definition of Done

Teams differ, but this is representative. All of it, or the ticket is not Done.

- [ ] Code merged into `develop`
- [ ] Unit and integration tests written and passing
- [ ] Coverage gate satisfied
- [ ] Peer reviewed and approved
- [ ] Deployed to DEV and verified working
- [ ] QA has tested against the acceptance criteria
- [ ] API documentation (OpenAPI) updated
- [ ] No new critical or high vulnerabilities
- [ ] Ticket updated with what was actually done

---

## 6. Ticket statuses

```
Backlog → To Do → In Progress → In Review → Ready for QA → In QA → Done
                       ↑                                      │
                       └──────────── reopened ────────────────┘
```

Keep the board accurate in real time. Updating your tickets once a week at status-report
time is the single most common complaint managers have about junior developers.

---

## 7. Your first week

**Days 1–2 — get it running.**
```bash
git clone <repo> && cd payment-service
docker compose up --build
open http://localhost:8080/swagger-ui.html
```
Make a transfer through Swagger. Break it deliberately — send a negative amount,
a bad currency, a repeated idempotency key — and read the errors.

**Day 3 — read the code in this order.** Follow one request all the way down:
`TransferController` → `TransferService` → `TransferExecutor` → `AccountRepository`.
Then read [ARCHITECTURE.md](ARCHITECTURE.md).

**Day 4 — read the tests.** `TransferConcurrencyIT` is the most valuable file in the
repo for understanding why the code is shaped the way it is.

**Day 5 — ship something tiny.** A doc fix, a log message, one extra test. The goal is
to run the entire pipeline end to end once, while the stakes are zero.

---

## 8. Mistakes freshers make (and how to avoid them)

| Mistake | Why it hurts | Do this instead |
|---|---|---|
| Branching from a stale `develop` | Painful merge conflicts later | `git pull origin develop` before every new branch |
| One giant PR with 40 files | Nobody can review it properly, so nobody does | Keep PRs under ~400 lines; split the ticket |
| Committing secrets | Rewriting git history is painful, and the secret is already leaked | Environment variables only; check your diff |
| `git push --force` on a shared branch | Destroys teammates' commits | `--force-with-lease`, and only on your own branch |
| Staying silent when stuck | A two-hour block becomes a two-day slip | Ask after ~an hour, with specifics |
| Marking Done when code is merged | QA finds it broken, the sprint slips | Follow the Definition of Done |
| Testing only the happy path | Bugs live in the edge cases | Test the failures: empty, zero, negative, concurrent, duplicate |
| `float`/`double` for money | Silent, compounding financial error | Minor units as `long` — see [`Money`](../src/main/java/com/subharjun/paymentservice/domain/Money.java) |
| Editing an already-applied Flyway migration | Checksum mismatch; the app refuses to start | Always add a new `V<n>__…sql` |
| Ignoring a red pipeline | Blocks everyone behind you | Fix it or revert, now |

---

## 9. Vocabulary you will hear on day one

**Sprint** two-week delivery cycle · **Velocity** points completed per sprint ·
**Burndown** chart of work remaining · **Blocker** something stopping you ·
**Spike** timeboxed investigation · **Regression** something that used to work and now doesn't ·
**Smoke test** quick check that the deploy is alive · **Rollback** revert to the previous version ·
**RCA** root cause analysis after an incident · **SLA** contractual response/uptime commitment ·
**Sev1** highest-severity production incident · **Prod push** production release ·
**Code freeze** no merges before a release · **Hypercare** heightened support right after go-live ·
**WAR room** all-hands incident call · **Shift-left** find defects earlier · **Tech debt** shortcuts you owe interest on

---

## 10. Where to go next

- [BRANCHING.md](BRANCHING.md) — the git model in detail, plus releases and hotfixes
- [ARCHITECTURE.md](ARCHITECTURE.md) — why the code is structured this way
- [RUNBOOK.md](RUNBOOK.md) — what to do when production breaks

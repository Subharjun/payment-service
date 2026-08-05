<!--
Title format:  PAY-123: short imperative summary
The CI "Ticket traceability" job enforces this.
-->

## Ticket

Closes #<!-- issue number. The `Closes` keyword auto-moves the ticket to Done on merge. -->

## What changed

<!-- Two or three sentences. The reviewer should understand the shape of the
change before opening a single file. -->

## Why

<!-- The business or technical reason. In six months this is the only record of
why the code looks like this — `git blame` leads here. -->

## How it was tested

- [ ] Unit tests added or updated
- [ ] Integration tests added or updated
- [ ] Tested locally against `docker compose up`
- [ ] Manual verification steps documented below

<!-- Paste the actual commands / requests you ran. -->

## Database changes

- [ ] No schema change
- [ ] New Flyway migration added (never edit a migration that has already been applied)
- [ ] Migration is backward compatible with the currently running version

> The running pods are the *old* version for the whole rollout. A migration that
> drops or renames a column the old code still reads takes production down
> mid-deploy. Expand first, contract in a later release.

## Risk and rollback

**Risk level:** Low / Medium / High

**Rollback plan:**

## Checklist

- [ ] Branch follows `feature|bugfix|hotfix|release|chore/PAY-123-description`
- [ ] Self-reviewed the diff
- [ ] No secrets, credentials or customer data in code, config or logs
- [ ] Money handled in minor units — no `double` or `float` anywhere near an amount
- [ ] New endpoints documented in OpenAPI and errors return a stable `errorCode`
- [ ] Logging added at the right level, with no PII in the message
- [ ] CI is green

## Screenshots / evidence

<!-- API responses, Swagger UI, test output. -->

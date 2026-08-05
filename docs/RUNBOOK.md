# Runbook — operating this service

For whoever is on call. Written to be followed at 2am by someone who did not write
the code.

## Severity and response

| Sev | Meaning | Response | Who |
|---|---|---|---|
| **Sev1** | Service down, or money is wrong | Immediate, 24×7 | On-call + lead + incident manager |
| **Sev2** | Major feature broken, no workaround | Within 1 hour, business hours | On-call |
| **Sev3** | Degraded, workaround exists | Next business day | Team |
| **Sev4** | Cosmetic | Next sprint | Team |

**Any ledger imbalance is a Sev1**, even for one paisa. It means money was created or
destroyed, and the cause will not stay small.

---

## First five minutes of any incident

1. **Confirm the blast radius.**
   ```bash
   curl -s https://payments.example.com/actuator/health | jq
   ```
2. **Announce it.** Post in the incident channel: what is broken, since when, who is on it.
   Do not investigate silently — others are already noticing.
3. **Check what changed.** Most incidents follow a deploy.
   ```bash
   gh run list --workflow=cd-prod.yml --limit 5
   git log --oneline -10 origin/main
   ```
4. **Decide: mitigate or diagnose.** Restoring service comes first. Roll back now,
   understand later. A root cause found while customers are down is expensive knowledge.
5. **Keep a timeline.** Timestamped notes as you go. You will need them for the RCA and
   you will not remember accurately afterwards.

---

## Rollback

The fastest and safest mitigation for a bad deploy.

```bash
kubectl rollout undo deployment/payment-service -n production
kubectl rollout status deployment/payment-service -n production --timeout=5m
curl -s https://payments.example.com/actuator/health | jq -r .status   # expect UP
```

**Before rolling back, check whether the bad release included a database migration.**
Code rolls back in seconds; schema does not. If the new version added a NOT NULL column
the old code does not populate, rolling back the application alone will fail. This is
exactly why migrations must be backward compatible — see [ARCHITECTURE.md](ARCHITECTURE.md).

---

## Diagnosing by symptom

### Health endpoint reports DOWN

```bash
curl -s https://payments.example.com/actuator/health | jq
```

| Failing component | Meaning | Action |
|---|---|---|
| `db` | Database unreachable | Check Postgres, connectivity, credentials, connection count |
| `ledgerBalance` | **Books do not balance — Sev1** | See below. Do not restart and hope. |
| `diskSpace` | Disk filling | Usually runaway logs; rotate and clean |

### `ledgerBalance` is DOWN — money is wrong

Stop and escalate. Do not deploy a "fix" without understanding the cause.

```sql
-- How far out of balance are we?
SELECT SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -amount_minor END)
FROM ledger_entries;

-- Which transfers do not have exactly one debit and one credit?
SELECT transfer_id, COUNT(*) AS entries,
       SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -amount_minor END) AS net
FROM ledger_entries
GROUP BY transfer_id
HAVING COUNT(*) <> 2 OR SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -amount_minor END) <> 0;

-- Does any stored balance disagree with its ledger history?
SELECT a.id, a.account_number, a.balance_minor,
       COALESCE(SUM(CASE WHEN e.direction = 'CREDIT' THEN e.amount_minor ELSE -e.amount_minor END), 0) AS ledger_net
FROM accounts a LEFT JOIN ledger_entries e ON e.account_id = a.id
GROUP BY a.id, a.account_number, a.balance_minor;
```

Escalate to the lead and to Finance. **Never** correct a balance with a manual `UPDATE` —
write compensating ledger entries so the audit trail explains what happened and why.

### Slow or timing-out requests

```bash
curl -s -u ops:$OPS_PASSWORD https://payments.example.com/actuator/metrics/hikaricp.connections.pending
curl -s -u ops:$OPS_PASSWORD https://payments.example.com/actuator/metrics/http.server.requests
```

Common causes, most likely first:

1. **Connection pool exhausted** (`connections.pending` > 0). Something is holding
   connections too long. Check for a newly introduced long transaction, or an accidental
   re-enabling of `open-in-view`.
2. **Lock contention.** Many transfers against one hot account serialise on the row lock.
   ```sql
   SELECT pid, state, wait_event_type, wait_event, query_start, LEFT(query, 120)
   FROM pg_stat_activity WHERE state <> 'idle' ORDER BY query_start;
   ```
3. **Missing index** after a schema change. `EXPLAIN ANALYZE` the slow query.

### Application will not start

| Log message | Cause | Fix |
|---|---|---|
| `Schema validation: wrong column type…` | Entity and migration disagree | Fix the entity or add a corrective migration |
| `Validate failed: migration checksum mismatch` | An applied migration was edited | Restore the original file; add a new migration instead |
| `Could not resolve placeholder 'payments.security…'` | Required secret missing | Set the env var. This failure is intentional. |
| `Connection refused` to Postgres | DB down or wrong `DB_URL` | Check the database and configuration |

### High error rate

```bash
kubectl logs -n production -l app=payment-service --tail=500 | grep -E '"level":"ERROR"'
```

Check whether errors are 4xx or 5xx. A spike in `INSUFFICIENT_FUNDS` is customer
behaviour, not an outage. A spike in `INTERNAL_ERROR` is ours.

---

## Tracing one customer complaint

The correlation id is the fastest path from "my payment failed" to the cause.

```bash
# The customer or the client team has the X-Correlation-Id from the response
kubectl logs -n production -l app=payment-service --since=24h | grep "$CORRELATION_ID"
```

Without an id, search by account and time window:

```sql
SELECT id, status, failure_reason, amount_minor, created_at
FROM transfers
WHERE source_account_id = '<uuid>' AND created_at > now() - interval '2 hours'
ORDER BY created_at DESC;
```

---

## Routine operations

**Check what version is live**
```bash
curl -s https://payments.example.com/actuator/info | jq
kubectl get deployment payment-service -n production -o jsonpath='{.spec.template.spec.containers[0].image}'
```

**Scale up under load**
```bash
kubectl scale deployment/payment-service -n production --replicas=6
```
Watch the connection pool — more pods means more connections. Postgres has a finite
`max_connections`, and scaling the app can exhaust the database instead of helping.

**Raise log level temporarily** (reverts on restart)
```bash
curl -X POST -u ops:$OPS_PASSWORD \
  https://payments.example.com/actuator/loggers/com.subharjun.paymentservice \
  -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}'
```

---

## After the incident

Write the RCA within 48 hours, while memory is fresh.

- **Timeline** — detection, diagnosis, mitigation, resolution
- **Impact** — customers affected, duration, money at risk
- **Root cause** — the actual mechanism, not "human error"
- **Why our safeguards missed it** — which test, gate or alert should have caught this?
- **Actions** — each with an owner and a ticket

The purpose is to fix the *system*, not to identify who to blame. A culture that
punishes people for incidents gets fewer reported incidents, not fewer incidents.

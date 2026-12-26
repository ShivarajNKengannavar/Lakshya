# The auto-apply queue

How Lakshya hands approved applications to browser workers: reliably, exactly once, within seconds, and on a free
database. This is the design write-up; the code is in
[`backend/src/main/java/com/lakshya/queue`](../backend/src/main/java/com/lakshya/queue) and
[`scripts/autoapply-worker`](../scripts/autoapply-worker).

## The problem

When you approve a job, a worker (a real Chrome, driven by Playwright) must open the employer's application form, fill
it from your profile, and either stop for your check (Practice) or submit (Auto-submit). Requirements:

| Requirement | Why |
|---|---|
| **Never apply twice** | A duplicate application is visible to the employer and cannot be taken back. |
| **Survive crashes** | A worker can die mid-form (browser crash, laptop closed, pod evicted). The job must not be lost. |
| **Several workers** | One laptop, one cloud runner, a few Kubernetes pods: each job goes to exactly one of them. |
| **Fast** | A job approved on the phone should start within seconds, not at the next 2-hour batch. |
| **Free to run** | The hosted copy uses Neon's free PostgreSQL, which suspends after 5 minutes idle and allows 100 compute-hours a month. Anything that queries every few seconds around the clock would use it up in two weeks. |

## Design at a glance

```mermaid
flowchart LR
  phone[Phone / website<br/>Approve] -->|enqueue| db[(PostgreSQL<br/>work_item)]
  subgraph backend[Backend instances]
    a[Instance A]:::b
    b[Instance B]:::b
  end
  a <-->|LISTEN / NOTIFY| db
  b <-->|LISTEN / NOTIFY| db
  w1[Worker<br/>laptop] -->|long poll /next?wait=50| a
  w2[Worker pod] -->|long poll| b
  w3[Worker pod] -->|long poll| b
  a -->|claim: FOR UPDATE SKIP LOCKED| db
  b -->|claim| db
  keda[KEDA] -->|queue depth| db
  keda -->|scale| w2
  classDef b fill:#002fa7,color:#fff,stroke:#002fa7
```

- **The queue is a PostgreSQL table** (`work_item`, migration V13), not a separate broker.
- **Workers never touch the database.** They call the backend's HTTP API with a revocable device key.
- **A waiting worker costs nothing:** the backend holds its request (long poll) and wakes it from memory.

## The state machine

```mermaid
stateDiagram-v2
  [*] --> READY: approve (enqueue)
  READY --> RUNNING: claim (lease 10 min)
  RUNNING --> RUNNING: heartbeat (extend lease)
  RUNNING --> DONE: submitted / filled for review / needs you
  RUNNING --> READY: failed, attempts left (backoff 1, 2, 4... min)
  RUNNING --> READY: lease expired (worker vanished)
  RUNNING --> DEAD: failed on the last attempt
  RUNNING --> DEAD: lease expired on the last attempt
  READY --> CANCELLED: skipped / applied by hand
  DEAD --> READY: owner presses Retry (fresh item)
  DONE --> [*]
```

`DEAD` is the dead-letter queue: nothing claims it again until a person decides to.

## Claiming exactly once

```sql
update work_item
   set state = 'RUNNING', lease_owner = :worker, lease_until = now() + :lease,
       attempts = attempts + 1, started_at = now()
 where id = (
   select id from work_item
    where kind = :kind and attempts < max_attempts
      and ((state = 'READY' and run_after <= now())          -- due
        or (state = 'RUNNING' and lease_until < now()))      -- abandoned
    order by priority desc, run_after, id
    for update skip locked
    limit 1)
returning id, ref_id, attempts, max_attempts;
```

- `FOR UPDATE SKIP LOCKED` lets any number of claimers run this at once: each locks a different row, none waits for
  another. Proven by a test where 8 threads race for 30 items and each item is claimed exactly once.
- **Idempotent enqueue:** a partial unique index allows one live item per application, so "approve" can be retried
  safely:
  `create unique index work_item_live on work_item (kind, ref_id) where state in ('READY','RUNNING');`
- **All times come from the database clock** (`now()`), so workers and instances never disagree about leases.

## Leases, heartbeats and "never twice"

- A claim is a **lease** of 10 minutes. The worker sends a **heartbeat** every minute while filling, which extends it.
- If the worker vanishes, the lease runs out and another worker reclaims the job (counted as an attempt). On the last
  attempt it goes to `DEAD` instead.
- **Submit is the line that is never crossed twice.** Before pressing Submit, a failure is safe to retry. After Submit,
  the worker always reports the outcome as finished (`DONE`), never as a retryable failure. The queue retries only what
  is safe to retry.

## Retries: exponential backoff with jitter

A failed attempt goes back to `READY` with `run_after = now() + backoff`: about 1, 2, 4, 8 minutes (plus or minus 20%
jitter so a burst of failures does not retry in lockstep), capped at 30 minutes. After `max_attempts` (3) it is `DEAD`,
and you get a notification with the reason.

## Applying within seconds, on a database that sleeps

Polling `/next` every few seconds would keep Neon awake permanently. Instead:

1. The worker asks `GET /api/autoapply/next?wait=50`; the backend **holds the request** for up to 50 seconds.
2. While it waits, it touches the database only when an **in-memory signal** says something changed: a job was queued
   or retried, the mode changed, or a remembered time arrived (a retry's backoff ends, a lease expires). A check at
   least every 10 minutes is the safety net.
3. Approving a job enqueues it and bumps the signal: the waiting worker is woken and gets the job **in under a second**
   (measured end to end: 0.00 s from approval to hand-over with the worker already waiting).

With nothing happening, an idle worker makes one database query per 10 minutes, so the free database still sleeps.

## Several backend instances

| Concern | Solution |
|---|---|
| Two instances claiming the same job | `SKIP LOCKED` in one database: impossible by construction. |
| A job queued on A must wake a worker waiting on B | **PostgreSQL LISTEN/NOTIFY** (`LAKSHYA_QUEUE_NOTIFY=true`). Every queue change sends `NOTIFY lakshya_queue, 'kind;wakeAt;instance'`; each instance listens, ignores its own messages, and wakes its waiters (now, or at the time carried). Off by default: the listening connection would keep a free auto-suspending database awake. |
| Scheduled jobs (discovery, shortlisting, clean-up) running on every instance | **Advisory locks**: `pg_try_advisory_lock` around each job, so one instance runs it and the others skip that round. Tested with two racing "instances". |
| Worker list on the dashboard | Kept in memory per instance (a worker appears on the instance it polls). Good enough for a dashboard; a table would make it global. |

## Scaling the workers

- **Docker Compose:** `docker compose --profile workers up -d --scale worker=3`
- **Kubernetes:** [`k8s/`](../k8s) (Kustomize). The backend runs 2 replicas; the workers run as a Deployment.
- **Autoscaling on queue depth with KEDA** ([`k8s/overlays/autoscale`](../k8s/overlays/autoscale)): about one worker per
  job that is due or being filled, between 1 and 5. The minimum is 1, not 0: a waiting worker is free, while scaling
  from zero adds Chromium's 30-60 s start-up to the first job. Scale-down removes at most one worker a minute, and a
  stopping worker finishes its current job first (SIGTERM, 5-minute grace period).
- **Metrics:** `/actuator/prometheus` (opt-in with `LAKSHYA_MANAGEMENT_EXPOSE`) publishes `lakshya_queue_items{state}`,
  `lakshya_queue_due`, `lakshya_queue_scheduled`, `lakshya_queue_oldest_due_seconds` and `lakshya_queue_done_last_hour`.

## Failure modes

| What fails | What happens |
|---|---|
| Worker crashes mid-form | Lease expires (10 min), another worker reclaims it; last attempt goes to `DEAD`. |
| Worker loses the network | Heartbeats stop; same as a crash. The worker reconnects with backoff (5 s to 5 min). |
| Backend restarts | Workers get 502/503, back off, reconnect. Queue state is in PostgreSQL; in-memory signals rebuild themselves (first poll checks the database). |
| Database unavailable | Claims fail, workers back off; nothing is lost (no state outside PostgreSQL). |
| A form keeps failing | 3 attempts with growing gaps, then `DEAD` and a notification. Never an endless loop. |
| CAPTCHA or bot check | Never solved: the job finishes as "Needs you". |
| Pod evicted by Kubernetes | SIGTERM: the worker finishes the current job (5-minute grace period), then exits. |

## Why PostgreSQL and not Kafka, RabbitMQ or Redis?

- **One system to run.** The data (applications) and the queue live in the same database, so "approve" and "enqueue"
  happen in one transaction: no dual-write problem, no outbox needed.
- **Exactly the guarantees needed.** `SKIP LOCKED` gives competing consumers; a lease column gives visibility
  timeouts; a unique index gives idempotency; `NOTIFY` gives push wake-ups.
- **The load is small.** A person approves tens of jobs a day; even thousands of users would be a few jobs a second,
  well within one PostgreSQL. A broker would add cost and an extra failure point for no gain.
- **It fits the free tier.** Long polling plus in-memory signals keeps an idle system from touching the database.

**What would change at 100x** (many users, thousands of jobs a minute):
- Partition `work_item` by kind or tenant, and archive `DONE` rows to keep the hot table small.
- Batch claims (`LIMIT n`) and an index on `(kind, run_after) where state = 'READY'`.
- Move wake-ups from in-process signals to a shared channel (NOTIFY already does this) and keep the worker list in a table.
- At that point a dedicated broker (e.g. RabbitMQ with per-tenant queues) becomes worth its operational cost; the
  worker contract (claim, heartbeat, report) would not change.

## Tests

| What | Where |
|---|---|
| 8 threads race for 30 items: each claimed exactly once | `WorkQueueIntegrationTest` (real PostgreSQL) |
| Backoff timing, dead-letter after the last attempt, lease expiry and reclaim, heartbeat, requeue, stats | `WorkQueueIntegrationTest` |
| Long poll hands a job over within a second; an idle wait makes one check, not one per second; a due retry wakes the waiter | `AutoApplyServiceTest` |
| A NOTIFY from another instance wakes local waiters; wake times are honoured; our own are ignored; enqueue sends NOTIFY | `QueueNotifyIntegrationTest` (real PostgreSQL) |
| Two instances racing for a scheduled job run it once, never at the same time | `SingleRunnerIntegrationTest` (real PostgreSQL) |
| Queue depth published for Prometheus | `QueueNotifyIntegrationTest` |
| Worker end to end: job handed over 0.00 s after approval, form filled in Practice, survives a server restart | local mock (see the phase 2 commit) |

# T16 — 200-reviewer capacity and stress acceptance

Date: 2026-12-17 (UTC+08:00). **Result: PASS on the recorded hardware and workload.**

T16 is complete. All initial performance targets and correctness checks passed;
no application change was necessary. The private `application.yaml` and external
Python reference are checksum-verified unchanged. This is local acceptance,
with no production deployment. Machine-readable results and artifact hashes:
[T16 acceptance results](t16-acceptance-results.json).

## Test environment and scope

The existing packaged `se-vote:t15` image is running against a new, isolated
PostgreSQL 14 database. Application sources and Dockerfile have no differences
from T15's tested source commit `7bc1a9326f4791dbe10e0dbcf21883da758b9501`.
The image ID is recorded in the runtime environment evidence. No application
change, credential-cost reduction, pool-size tuning or private configuration
change is part of this task.

| Component | Recorded configuration |
| --- | --- |
| Host | Windows; Intel Core i7-11700, 16 logical processors, approximately 16 GiB RAM |
| Docker Desktop | Engine 29.7.2; 16 logical processors, approximately 7.57 GiB available to Docker |
| Packaged application | Limit: 8 CPUs / 2 GiB; Temurin 25.0.5.1+2-LTS; heap initial 256 MiB / max 1 GiB; GC log enabled |
| Database | Dedicated PostgreSQL 14.24 container; limit: 2 CPUs / 1 GiB; fresh seven-table schema |
| Connection/request pools | Existing defaults: Hikari maximum 10; Tomcat maximum 200 request threads |
| Load generator | Node 24.20.0, standard library only; Windows host, independent authenticated identities |
| Network | Host loopback port 18096 → dedicated Docker bridge → isolated database; database has no published port |
| Configuration | Read-only mount of generated synthetic YAML; UTC+8 course clock, container host timezone America/New_York |
| Fixture | 200 fictional daytime reviewers and four in-service presenters, imported through the real CSV API |

## Workload and interpretation

- Run all 200 identities at concurrency limits 50, 100 and 200 for login,
  context, first save and replacement. Two-/three-/four-presenter voting uses
  200 ballots: 196 aligned and four reversed. Login work is reported separately
  from authenticated requests; BCrypt uses its existing strength.
- Launch 200 first-save requests within one second. Also send two simultaneous
  identical retries per identity (400 in-flight requests) to test serialization
  and one-row-per-reviewer/week persistence.
- Sustain 200 sessions for 15 minutes: each schedules one operation every three
  seconds, with starts staggered over that interval. Approximately 66.7 requests
  per second: three context reads for each save. Record all request starts,
  completion latency and failures; capture container, process, connection and
  generator telemetry every ten seconds.
- Perform a five-minute recovery observation, then repeat a 200-reviewer save
  burst and context/read-back checks without restarting the application.
- Finish the four-presenter week only after submissions stop. Use an eligible
  override, followed by presenter-only recalculation; never conclude after an
  override. Then test 200-person roll call with presenter 100/0/NULL outcomes,
  a balanced 200-ballot cohort requiring the common shift, and consecutive
  absence weeks with 75/0/NULL outcomes. These are synthetic week fixtures;
  the UI's configured current week remains 1. No new deadline/state policy is
  inferred from the API's accepted week parameter.
- Parse all five export kinds for each of seven weeks. Compare initial reviewer
  support/grades with the unchanged external Python reference; independently
  compute presenter averages and common shift from final-grade-100 ballots.
  Reconcile saved intent, API read-back and persisted grade/row counts.

Latency budgets are the initial T16 planning targets: context/save p95 ≤2 s and
p99 ≤5 s; login p95 ≤5 s and p99 ≤10 s; each conclusion, presenter recalculation
and individual export ≤10 s. Percentiles use the nearest-rank method. Valid
workloads require zero unexpected errors/timeouts; deliberate 422/403 checks
are counted separately. Latency includes HTTP connection/queue time and response
body consumption. The 200-session soak is paced activity, not a claim of 200
continuously outstanding requests; separate bursts exercise actual concurrency.

## Recorded burst and soak results

| Workload | Requests | p95 | p99 | Result |
| --- | ---: | ---: | ---: | --- |
| Login, 200 concurrent | 200 | 2,429.7 ms | 2,510.4 ms | PASS |
| Context, 200 concurrent | 200 | 238.0 ms | 241.5 ms | PASS |
| First save, 200 concurrent | 200 | 336.5 ms | 354.8 ms | PASS |
| Replacement, 200 concurrent | 200 | 698.5 ms | 710.0 ms | PASS |
| Same-identity simultaneous retries, 400 outstanding | 400 | 1,489.3 ms | 1,548.6 ms | PASS |
| 15-minute soak context reads | 44,889 | 24.7 ms | 30.6 ms | PASS |
| 15-minute soak saves | 14,964 | 32.5 ms | 39.2 ms | PASS |
| Recovery save burst, 200 concurrent | 200 | 437.4 ms | 448.8 ms | PASS |
| Recovery context burst, 200 concurrent | 200 | 153.5 ms | 155.9 ms | PASS |
| Roll-call save burst, 200 concurrent | 200 | 182.0 ms | 186.7 ms | PASS |

The 200 first saves launched within **26.0 ms**; the replacement burst launched
within 20.8 ms. The 50/100-concurrency stages also passed. The soak completed
59,853 mixed operations (approximately 66.5/s), followed by 201 list/read-back
requests, with no unexpected HTTP failure or timeout. All 200 final comments
match the generated last acknowledged save for their identity; all best/worst
choices match the fixture, and admin reads agree with each reviewer's context.
Percentiles were independently recalculated from complete request traces.

Soak process RSS warmed from 636.2 MiB to approximately 713 MiB in its first
100 seconds, then reached 716.8 MiB at the end. Container memory stayed near
760 MiB late in the run; this includes memory beyond the Java live heap. The
last ten young collections each returned the live heap to 62 MiB. There was
no sampled connection growth (10 application connections plus one monitoring
query), deadlock or OOM event. Three transient lock waiters were sampled during
the intentional same-identity retry burst; all cleared, and no waits were
sampled during the soak. This is expected row-lock serialization, not a deadlock.

The soak generator consumed about 54.7 CPU seconds over 906 elapsed seconds
(approximately 6% of one core); event-loop p99 was 34.0 ms and maximum delay
63.4 ms. It achieved approximately 99.8% of the planned request rate, with no
evidence that generator saturation limited the test.

## Final correctness, recovery and operational results

**65,786 scripted HTTP requests** completed with no unexpected error or timeout:
65,748 HTTP 200, 36 HTTP 201 (one import plus 35 exports), and one each of the
deliberate HTTP 422 invalid-ballot and HTTP 403 disqualified-reviewer checks.
The real browser's login/context/save requests are additional and are not
included in that scripted count. The independent verifier passed **3,614 checks**.

| Acceptance area | Observed result |
| --- | --- |
| Five-minute recovery | 305.5-second phase including observation and final bursts; no restart, OOM, stuck request or retained lock; saved contents/read-back correct |
| Reviewer reference parity | Four 200-reviewer cohorts / 800 initial reviewer results; all grades identical to the unchanged Python reference; maximum support error 2.220446049250313e-16, below 1e-12 |
| Outliers and overrides | Each aligned cohort initially has 196 grade-100 and four grade-60 reviewers; one eligible override yields 197 contributors, preserves supports and survives presenter-only recalculation |
| Presenter average | Independent final-grade-100 mean matches every result; overridden reversed ballot included, remaining three outliers excluded |
| Common score adjustment | Balanced 200-ballot cohort: raw 85.15 / 84.925 / 84.925, common +4.85, final 90 / 89.775 / 89.775; display/export 90.0 / 89.8 / 89.8 |
| Roll call | All 200 attending reviewers get 100 with NULL supports; presenters get 100 / 0 / NULL for present / unexcused absence / approved leave |
| Attendance and qualification | First unexcused absence 75; approved leave NULL; second unexcused absence immediately 0 and disqualified; earlier JWT denied submission; leave return gets 100 |
| Persisted database | 204 students, 200 retained reviewers (198 qualified / two disqualified), 1,395 unique submissions, 1,400 reviewer grades; exact per-week counts and every stored reviewer grade/support match API results |
| Exports | All 35 CSVs / 5,219 data rows parsed; exact columns/order/content, full supports, half-up one-decimal grades, NULL empties, multiline/quoted Chinese comments and UTC+8 timestamps verified |
| Grading/recalculation/export time | Every operation below the 10-second target; slowest observed operation was conclusion at 756.3 ms |
| Logs and resource stability | 131 resource samples; no backend ERROR, deadlock, OOM, full GC or restart; logs omit credentials, JWTs and raw comments |
| Artifact/protected files | Running JAR SHA-256 equals T15's tested image JAR; application/build sources unchanged; private YAML checksum unchanged |

The one-time sequential 200-reviewer roster import took 12.23 seconds, including
normal BCrypt credential creation. Import has no latency budget in T16; the
10-second administrative budget applies to conclusion, recalculation and each
export. It is recorded separately from interactive reviewer timings.

During recovery, RSS declined as low as 695.0 MiB and ended at 710.5 MiB after
the final burst. The later grading/export fixtures warmed it to 728.7 MiB;
post-GC live heap moved from 62 MiB during steady load to 73 MiB after these new
workflow paths. Maximum recorded GC pause was 42.0 ms. No material steady-load
heap growth or resource exhaustion was observed; minor native/RSS warm-up and
new-path cache growth are retained in the raw samples rather than hidden.

Owned application/database containers, the database's anonymous volume and the
dedicated network were removed after ownership checks. Temporary session tokens
were deleted. Existing unrelated containers were unchanged. Logs, exports,
request timings, snapshots and their hashes remain available locally.

## Browser observations during the soak

One actual in-app browser signed in as `116502001` while all 200 API sessions
were active. The four-presenter controls and implicit B summary rendered,
duplicate best/worst selection was disabled, a draft restored its exact comment
and step after reload, and a real submission showed the saved comment and
`2026-12-17T15:02:06+08:00` confirmation. Logout returned to sign-in and the test
tab was closed.

The generator deliberately uses that same identity too. Reload after its next
save correctly showed the newer server comment, `soak-55`; an older local draft
did not override the new server timestamp. The browser draft check was performed
with an unchanged base timestamp. No browser rendering percentile, visually
captured short-lived loading indicator, or 200-browser rendering claim is made.
The existing [T11 UI verification](t11-verification.md) covers loading-state behavior; this run
adds real interactions during API load.

## Reproduction and retained evidence

Use a local packaged image whose source matches the checkout, Node 24+,
PowerShell 7.5+, Docker and Python. Run from the repository root. The environment
helper refuses to overwrite an existing evidence run; archive its output first
before attempting a new fresh run. Pass `-Image` to select a rebuilt image.

Use the maintainer-provided `docs/revised_support.py`, or set
`SEVOTE_T16_REFERENCE` to another local copy of the original T16 reference.
The SHA-256 must match `referenceSha256` in the tracked acceptance results.

```powershell
$reference = $env:SEVOTE_T16_REFERENCE
if (-not $reference) { $reference = './docs/revised_support.py' }
if (-not (Test-Path -LiteralPath $reference -PathType Leaf)) {
    throw 'Place the original in docs/revised_support.py or set SEVOTE_T16_REFERENCE.'
}
$expected = (Get-Content -Raw .agent/tasks/t16-acceptance-results.json | ConvertFrom-Json).referenceSha256
if ((Get-FileHash -LiteralPath $reference -Algorithm SHA256).Hash -ine $expected) {
    throw 'The reference does not match the recorded T16 SHA-256.'
}

& ./.agent/tasks/t16-environment.ps1 -Phase Setup -Image se-vote:t15
node .agent/tasks/t16-stress.mjs prepare
node .agent/tasks/t16-stress.mjs soak
$runtime = 'apps/SE-form-backend/target/t16-runtime'
Copy-Item -LiteralPath "$runtime/output/week-1-submissions.json" -Destination "$runtime/output/post-soak-retained-submissions.json"
node .agent/tasks/t16-stress.mjs recovery
node .agent/tasks/t16-stress.mjs finish
& ./.agent/tasks/t16-environment.ps1 -Phase Cleanup
py .agent/tasks/t16-verify.py --reference $reference
```

Each command must succeed before the next. Recreate the browser walkthrough
during the soak and save its actual observations as a JSON object in
`output/browser-evidence.json`. The verifier requires the Boolean fields
`passed` and `duringSoak` to be true for a successful full run. Record the tested
`origin`, synthetic `reviewerId`, ISO 8601 `observedAt`, and a `checks` array
covering sign-in, choices, draft restoration, save and reload of the latest
server result. Include a `limitations` array for any untested behavior.
On a T17 build, the harness completes first-login password changes before the
timed login scenarios. Use the activated synthetic credentials for the browser
walkthrough. Reviewer `116502001` uses the fixture password
`t16-synthetic-reviewer-1`.
The harness rejects phase replay to prevent overwriting evidence or
accidentally concluding a week again after overrides. Session tokens are held
only in ignored `sessions.local.json`; the cleanup helper removes that file.

Tracked tools: [environment lifecycle](t16-environment.ps1),
[load harness](t16-stress.mjs), [independent verifier](t16-verify.py).
Runtime evidence stays under ignored `apps/SE-form-backend/target/t16-runtime`:

- `environment.json`: resource limits, host/tool versions, image ID and initial
  private configuration checksum; no private YAML contents.
- `output/*-results.json`, `*-requests.json`, `*-resources.json`: phase summaries,
  complete sanitized request timings and resource samples.
- `output/week-*-snapshot.json`, attendance/detail/submission read-backs and
  `post-soak-retained-submissions.json`: deterministic correctness inputs/results.
- `output/database-final.json`, `browser-evidence.json`, `verification-results.json`:
  final persisted counts/grades, real UI observations and independent checks.
- `output/grades`, `forms`, `records`, `logs/se-vote.log`, `gc.log*`: actual CSVs,
  persisted diagnostic log and GC evidence; phase console logs reside in the
  runtime root. No bearer tokens/passwords are included in request traces.

## Limits

This is local capacity acceptance on the recorded resources and workload, not
a production deployment or a guarantee about smaller hosts, WAN latency,
unbounded request rates or every possible long-term memory leak. A finite soak
and recovery observation can show stable behavior within the tested period.
Synthetic week fixtures preserve submission-before-grading and override order;
they do not change the TA manual's real calendar and same-week leave procedure.
No unrelated build/regression suite is repeated because application/build files
are unchanged and T15 already verified the exact packaged application.

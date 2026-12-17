# T14 TA manual and runnable examples — 2026-12-16

T14 is complete. T15 has not started. Application code, schema, build configuration,
the three authoritative specifications and all original private application.yaml
copies remain unchanged.

## Deliverables

- Replaced the obsolete README manual with a Traditional Chinese TA runbook:
  fresh-schema startup, Java 25/Node 24.20.0/PowerShell 7.5 prerequisites, host DB
  port 5433 versus container 5432, private configuration, UTC+8 and grading
  settings, local/Docker startup, annual use of a new explicit database, account
  and roster management, before-class schedule/absence, voting/roll-call/no-class
  branches, conclude order, same-week leave, restricted override and exports/logs.
- Added docs/examples/ta-api.ps1: a reusable request helper with JSON/multipart
  handling, credentials supplied interactively, explicit expected statuses, and
  method/path/status traces without tokens or passwords. Loading it sends no
  request. It preserves JSON timestamp strings with -DateKind String.
- Added docs/examples/demo-roster.csv: 64 fictional daytime reviewers and four
  in-service presenters, UTF-8 CSV with exact agreed columns and invalid-domain
  addresses.
- Added docs/examples/verify-ta-examples.ps1: four selectable fictional workflows
  requiring explicit AllowSyntheticData, a localhost target, matching week and
  an empty roster. It never clears existing course data. Uses canonical APIs,
  validates results and compares actual exported files with grade/submission
  reads. Reports omit credentials and raw request bodies.
- Updated technical-guide links/status notes to point to the completed manual.

## Requirements review

| Confirmed requirement | Manual treatment / evidence |
| --- | --- |
| Empty annual database, no migration | Explicit new-database identity check and guarded schema setup; no DROP/TRUNCATE reset command |
| Exactly one A and different C; B inferred | Own-reviewer compact PUT example; no score arrays, client identities, week body fields or timestamps |
| Max four scheduled presenters | Before-class single/batch upsert semantics and limit including absentees |
| Modes from same-week participation | Separate 2–4 voting, one roll call, zero no-class branches |
| Attendance before grading | One conclude call performs attendance/qualification, reviewer grades, then presenter grades |
| Repeat-safe absence | Same-week records are not duplicated and approved leave is preserved |
| Immediate second-absence disqualification | Fixture replay plus same-week 0; account retained; password reset preserves disqualification |
| Reviewer precedence | Disqualified 0, qualified leave NULL, first unexcused absence 75, roll-call attendee 100, otherwise threshold-based 60/100 |
| Formula and final-100 presenter population | Links three source specs; fixed L<=0.3815, one peer-support pass, no stored L/z-score; final grade=100 including valid overrides |
| Approved leave | Only genuine absentee with existing Absence, within that week; recount through-week absences; NULL when qualified, otherwise 0 |
| Valid-ballot/leave restriction | Explicit procedural prohibition on marking a valid submitter absent or approving same-week leave; no fabricated withdrawal policy |
| Override order/eligibility | Full reviewer grading first; only eligible support-60 valid voting ballot can become 100; preserve supports/recompute whole presenter group |
| No full regrade after override | Bold prohibition; presenter-only recalculation example and snapshot comparison |
| Roll call / no class | Explicit null choices and optional comment; no-class skips reviewer absences/grades but preserves scheduled presenter 0/NULL |
| Grade precision and NULL | One decimal HALF_UP from unrounded storage, no double rounding; NULL distinct from zero and from a missing row; semester average remains external |
| Five CSV kinds | Exact headers/roots, relative metadata, UTF-8/no BOM/CRLF/escaping, raw ballots versus grade=100 grading input |
| Operational logs | Host/container locations, UTC+8/operation/route/week/code/kind, safe diagnostics, secret/comment omission and retry guidance |

The table workflow's generic comment override is narrowed by the already-confirmed
eligibility decision; no new override policy was invented. Deadlines and the
submission/conclusion sequence remain TA procedure, not a newly claimed server
lock or state machine. No unresolved contradiction was found against the
confirmed decisions and current controllers/services.

## Executed verification

Used the unchanged T13 packaged backend with public classpath example
configuration, synthetic command-line settings, current week 2
(semester start 2026-12-07), and PostgreSQL 14 in the labelled disposable
se-vote-t14-db-1216 container. Four independent fresh databases were initialized
with the guarded schema script. Every request was actual localhost HTTP;
verification used IPv4 127.0.0.1:18094. No private YAML or user database was loaded.

| Scenario | Database | Requests | Expected and observed |
| --- | --- | --- | --- |
| Voting | t14_vote_verified | 241 | 61 valid voters; first absence 75; second absence 0; current-week leave restores qualification/NULL; support-60 override to 100; whole-group displays 99.5/70.5/85.0; absent presenter NULL |
| RollCall | t14_rollcall | 240 | Null choices; present reviewer/presenter 100; first absence 75; disqualified 0; leave NULL; no calculated supports or raw votes |
| NoClass | t14_no_class | 43 | All scheduled presenters absent: 0/0/NULL; no reviewer absences or grades; no votes |
| EmptyWeek | t14_empty_week | 36 | No schedule: no reviewer absence/grade and no presenter grade; empty exports |

All **560 requests passed**. The request-pattern review matched all **32**
documented API method/path patterns to executed traces, including login, public
metadata, role reads, profile CRUD, import, password change/reset, registration,
presenter absence, context/submission, conclude, absence/grade reads, leave,
override, presenter-only recalculation and all exports.

All **20 CSV exports** were read from the configured output roots and parsed:
exact headers, row counts, UTF-8/no BOM/CRLF, Chinese comma/quote/multiline comments,
UTC+8 timestamp text, null choices/supports/grades, one-decimal grades matching
gradeDisplay, support round-trip values and no reviewer changes after export.
The examples verify replacement submissions and repeat conclusion before
overrides. They do not run full conclusion after an override.

Persisted host-readable logs contain the deliberately failed synthetic login's
UNAUTHENTICATED route/code and UTC+8 timestamps. They omit demo/admin passwords
and raw comments. The README's host/container log locations were also checked
against the implemented T13 configuration and existing logging guide.

Static checks: all 20 README PowerShell blocks and both example scripts parse;
all 93 checked local Markdown links across the README, technical guides and
updated planning/evidence documents resolve; no stale executable API instructions remain.
Private YAML SHA-256 comparisons and git diff --check passed.

The first example run found PowerShell's automatic JSON date conversion; the
helper was corrected to preserve original offset strings and requires 7.5+.
A test-driver localhost readiness probe timed out despite successful startup;
IPv4 and a longer probe resolved it. These were client/verification issues, not
application failures. The abandoned synthetic targets stayed isolated and were
removed with the disposable container.

## Evidence and scope

Ignored development evidence is under apps/SE-form-backend/target:

- t14-all-examples.json and t14-request-coverage.json
- t14-examples-verification.log
- t14-manual/{Voting,RollCall,NoClass,EmptyWeek}/verified-examples.json
- each scenario's examples.log, configured logs/se-vote.log and CSV categories
- t14-private-checksums.json (checksums only, no YAML contents)

The owned Java process was stopped after command-line ownership checks; the
labelled disposable PostgreSQL container and its own anonymous volume were
removed. Synthetic CSV/log/report artifacts remain for review.

No application change, dependency upgrade, deployment or full release suite was
performed for this documentation task. T15 release-level acceptance remains
unstarted.

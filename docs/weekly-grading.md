# Weekly grading orchestration (T09)

WeeklyGradingService composes [attendance](attendance.md),
[reviewer support](reviewer-support.md) and [presenter scoring](presenter-scoring.md)
in transactions. T10 now exposes the [administrative API](backend-api.md), public
grade display formatting and [safe UTF-8 file logs](backend-logging.md). Private
application.yaml and the schema remain unchanged. T11 provides the UI, T12
provides exports, and T13 removes obsolete internal services.

## Service boundary

| Method | Behavior |
| --- | --- |
| conclude(week) | Attendance/qualification, reviewer direct/support grades, then all scheduled presenter grades |
| approveLeave(studentId, week) | Approve existing same-week absence, recount qualification and update applicable existing grade |
| overrideReviewer(reviewerId, week) | Eligible support-based 60 -> 100 and recompute participating presenter group |
| recalculatePresenters(week) | Recompute presenters from final reviewer grades without changing reviewer results |

Call WeeklyGradingService, which delegates to WeeklyGradingTransactions. The worker
owns the transaction; the facade catches failures after the transaction proxy
returns, including commit-time failures. Each operation commits all its changes
or rolls them back together. No request-local calculation data lives in shared
service fields. Existing pure calculator settings remain immutable.

The services lock reviewer rows in reviewerId order, then that week's schedule
rows in presentation order. These locks share the T05/T06 reviewer lock discipline
and serialize concurrent mutations/first grade upserts without adding workflow
state. Different weeks use separate grade keys and calculation inputs. The caller
is responsible for the supported TA sequence described below.

## Conclusion and grade precedence

Attendance runs first and finishes qualification recounting before any grade
calculation. Reviewer absences come only from missing same-week submissions;
existing approved leave is never revoked. The second unexcused absence immediately
disqualifies the reviewer. Present reviewers with only prior absences do not acquire
a current absence. No student or credential is deleted or reset.

The no-class branch runs before reviewer processing. With no participating
presenters, create no reviewer absences or grades. Still upsert each scheduled
absent presenter's grade: zero for unexcused absence and NULL for approved leave.
With no scheduled presenters, there are no presenter results to create.

For a class that takes place, reviewer outcomes are evaluated in order:

1. Disqualified: grade 0, both supports NULL.
2. Qualified with approved same-week leave: grade NULL, both supports NULL.
3. Qualified with unexcused same-week absence: grade 75, both supports NULL.
4. Qualified roll-call attendee: grade 100, both supports NULL.
5. Qualified present voting reviewer: use T07 once on the entire eligible present
   voting cohort and persist its unrounded supports and 60/100 grade.

Absent, leave and disqualified reviewers are removed before peer support is
calculated. Grade-60 ballots remain peers during that one support pass. Presenter
voting scores then use only valid original ballots with final weekly grade=100.
T08 recomputes raw scores and the common shift; only final unrounded results are
persisted. The one participating roll-call presenter gets 100. Presenter absence
0/NULL results are never part of the group maximum or shift.

Grade writes upsert by reviewer/week and presenter/week, reusing existing entities
on repeat. Repeating conclusion with unchanged inputs **before overrides** produces
the same supports/grades and no duplicate absences. Summary counts mean rows
created/replaced by the operation, including unchanged repeated upserts, rather
than a count of SQL UPDATE statements. No L, raw presenter grade or shift is stored.
The agreed sufficient-reviewer assumptions still apply; invalid mathematical
inputs fail and roll back instead of receiving fallback grades.

## Leave approval

Only an existing absence can be approved; a missing record is NOT_FOUND. T06's
approval and qualification recount and T09's grade correction share a transaction.
For reviewers, an existing grade becomes NULL when qualification is restored, or
0 when at least two unexcused absences still remain through that week. Supports
are NULL in either case. For presenters, an existing grade becomes NULL; approved
leave continues to exclude presenter participation.

Approval before grading leaves the applicable grade result absent (returned as
null), rather than creating a fabricated grade row. Later conclusion uses the
approved leave. Repeat approval is idempotent. It does not recalculate peer support
or other grades: the supported procedure only approves genuinely absent reviewers
who have no valid same-week ballot.

## Restricted override and presenter-only recalculation

The only override target is 100. An eligible reviewer must be currently qualified,
present (no same-week Absence), have a valid same-week voting ballot and an
existing support-based 60 result with calculated supports. Supports are preserved.
Non-voting mode, absence/leave/disqualification, 75/0/NULL grades, missing ballot,
missing/inconsistent supports and other ineligible outcomes return
OVERRIDE_NOT_ELIGIBLE (422); a missing weekly grade returns NOT_FOUND (404).

A valid override sets that grade to 100 and recomputes the entire participating
presenter group from all original final-grade-100 ballots. All affected changes
commit together. An already-100 result satisfying the present/qualified/voting
conditions is a retry no-op, with zero presenter recalculations. No persisted
override flag or inference of an original override is introduced.

Presenter-only recalculation reads final weekly reviewer grades and original
submissions, reapplies presenter direct outcomes, and computes the weighted group
without running reviewer support or modifying any reviewer field. Voting requires
the reviewer grade set to be ready for the roster; absent/partial results return
GRADING_NOT_READY (409), without silently concluding the class. Roll-call and
no-class presenter-only recalculations apply direct grades without reviewer support.

## Required TA procedure (confirmed C3/C4)

The [TA manual](../README.md) provides runnable examples. These confirmed restrictions apply:

- Register roster/schedule and mark presenter absence before reviewers submit.
- Finish submissions/replacements before concluding the class. Repeated full
  conclusion is supported only before any TA override.
- Conclude weeks chronologically during normal operation. If a week must be
  concluded late, that week's grades use attendance through that week. Current
  reviewer eligibility uses attendance through the latest graded week. A later
  week's stored grades are kept as recorded.
- Review comments and apply eligible overrides after full grading. **Do not run
  full conclusion/reviewer grading again after an override.** Use presenter-only
  recalculation if needed; it preserves final reviewer results.
- Approve genuine absence/leave corrections within that week. A correction to
  an older recorded absence updates that week's grade and recalculates live
  eligibility using the latest graded week. **Do not mark a
  valid-ballot reviewer absent or approve leave for that same week.** No ballot
  withdrawal or peer-recalculation policy is provided for that unsupported sequence.
- Do not submit late appeals after the week has passed. TA procedure enforces
  the deadline/order; the services add no scheduler or persisted lifecycle state.

## Error reporting and T10 integration

WorkflowErrorReporter is the shared synchronous reporting boundary. Failed
conclusion, approval, override and recalculation carry operation, week, actor
(or system), record identifier, result/code and an explicit UTC+08:00 timestamp.
Expected rejections are warnings. Unexpected failures include safe exception
class/cause stack frames and SQL state when available. Exception messages, raw
SQL values, credentials, tokens, bodies and comments are not passed to this logger.
Normal grade outcomes, including support 60 or attendance 0/75, are not errors.

The facade reports each workflow failure once after rollback; a deferred commit
failure is included. Tests attach a temporary UTF-8 file sink to verify safe
diagnostics and readable Chinese text. T10 adds configurable host-accessible file
output and HTTP request/security/CORS context, replaces unsafe audit logging and
redacts framework message payloads. Its global error advice renders localized
responses; the filter skips errors already reported by this workflow boundary.

T10 exposes the agreed endpoints with admin authorization, strict request payloads,
localized errors and one-decimal half-up gradeDisplay fields. Internal T09 records
still preserve raw numeric NULL versus 0. Old administrative controller aliases
and obsolete internal services are removed through T13.

## Verification

WeeklyGradingIT runs in its own disposable t09_grading schema with synthetic
credentials/public classpath configuration, never private YAML. It checks full
voting/roll-call/no-class flows, direct precedence, eligible peer population,
common shift, repeat safety, leave restoration/retained disqualification,
override retries/rejections, presenter-only preservation, mathematical/readiness
failures, concurrent different-week calls and rollback of every phase. A deferred
PostgreSQL constraint trigger verifies failure reporting after transaction commit
fails, with no partial stored results.

Use the postgres-tests command in [database-schema.md](database-schema.md) with a
fresh disposable database: public is empty and t04_accounts, t05_ballots,
t06_attendance, t09_grading and t10_api do not already exist. The ordinary unit suite also
checks reporting into a UTF-8 sink and exactly-once facade failure delegation,
alongside unchanged T07/T08 calculator tests.

Final verification used an isolated Maven output directory, target/t09-verification,
after generated classes in the normal target/classes directory were overwritten
with unresolved-compilation stubs. A temporary copy of pom.xml changed only the
build output directory; the tracked POM/dependencies/toolchain are unchanged and
the temporary POM was removed. The verified packaged JAR and reports remain under
target/t09-verification; the final run log is target/t09-isolated-verify.log.

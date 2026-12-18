# Attendance and qualification (T06)

T06 adds the Absence ledger workflows and qualification recounting, using the
same participation definition as the [weekly ballot APIs](weekly-ballots.md).
It does not calculate or update grades. T07 now provides a separate pure
[reviewer support calculator](reviewer-support.md). T09 now wraps this service in
[weekly grading orchestration](weekly-grading.md).

## Available admin APIs

| Method and path | Request | Success |
| --- | --- | --- |
| PUT /api/weeks/{week}/presenters/{presenterId}/absence | No body | 200 absence record |
| GET /api/weeks/{week}/absences | No body | 200 weekly list |

Both require an ADMIN bearer token. Weeks use positive decimal 32-bit integer
syntax, matching T05. Presenter IDs remain strings, preserving leading zeros.

The presenter must have a schedule record for that same week and be an in-service
student. An unknown presenter, reviewer or missing same-week schedule returns
404 NOT_FOUND. A body on the PUT returns 400 INVALID_REQUEST. This endpoint
cannot mark arbitrary reviewers absent or change a leave decision.

Example PUT response:

```json
{"studentId":"00456","week":14,"leave":false}
```

The insert is conditional on the (studentId, week) key being absent. Repeated or
concurrent requests return the existing row unchanged, including leave=true.
No counter, qualification change or grade write occurs when marking a presenter.

The list returns all reviewer/presenter absences for the requested week, sorted
by studentId, and does not recount qualification:

```json
{"week":14,"items":[{"studentId":"00456","week":14,"leave":true}]}
```

An empty list is items=[]. Both endpoints use the existing API error envelope.

## Reviewer attendance phase

AttendanceService.recordReviewerAttendance(week) is a transactional service
operation used by T09's conclusion workflow. T10 publishes the complete conclude
API through that transaction boundary; there is no separate mutating attendance GET.

The operation derives participation from same-week scheduled presenters minus
same-week Absence records. Approved presenter leave also removes participation.
Past/future absence records cannot remove a presenter from another week's class.
The shared ClassParticipationService keeps the ballot and attendance modes aligned.

With no participating presenters, attendance returns NO_CLASS and skips reviewer
absence detection and qualification changes. Scheduled presenter absence/leave
grades remain T09's responsibility. No grade rows are written here.

For a class that takes place, the service:

1. Locks the Reviewer roster in reviewerId order, using the same row locks as
   ballot submission and leave approval.
2. Reads same-week submissions. A roll-call comment-only submission also counts
   as attendance. A different week's submission does not.
3. Inserts a missing unexcused Absence for each reviewer without a submission,
   preserving every existing row and approved leave. Disqualified reviewers stay
   in the roster and are included in this detection.
4. Counts each reviewer's unexcused absences through the processed week for
   that week's grade. The persistent `Reviewer.isQualified` uses the count
   through the later of the processed week and the latest graded reviewer week.
5. Returns the derived mode, newly inserted reviewer-absence count, qualification
   and same-week absence record for each reviewer. A present reviewer with only
   past absences has no current absence record in that result.

A first current unexcused absence leaves the reviewer qualified with count=1;
this is the condition for T09's direct grade of 75. The second immediately sets
qualification false before the service returns or any grading runs. No student,
reviewer, password, profile, submission or grade is deleted or reset. T05 rechecks
the persisted qualification, so a previously issued JWT cannot bypass the change.

Repeating attendance creates no duplicate absence rows or counters and never
revokes leave. Concurrent passes serialize and report only their own new inserts.

## Leave approval service and remaining integration

AttendanceService.approveLeave(studentId, week) requires an existing same-week
Absence, returning 404 otherwise. It sets leave=true; there is no leave-revocation
operation. For a reviewer, the response describes qualification through that
week. Live qualification also accounts for any later graded week. Live
qualification is restored only when fewer than two unexcused absences remain
within that period.
For a presenter, its returned reviewer qualification is null and the absence
continues to exclude that presenter from participation.

Approval is idempotent. Its ledger and qualification updates share one transaction;
a failure rolls both back. It joins an outer caller transaction, as does reviewer
attendance; T09 now includes later grade writes in the same atomic operation.

The public leave endpoint and POST /api/weeks/{week}/conclude are now available
through the [T10 API](backend-api.md).
Existing grade rows remain unchanged when calling AttendanceService alone. Use
T09's WeeklyGradingService boundary to include approved-leave NULL/disqualification-0
grade corrections atomically; approval before grading creates no grade rows.
The supported manual procedure still excludes late appeals and leave
approval for valid same-week ballot submitters. No deadline or lifecycle state
machine has been introduced.

The old GET /api/form-processing/participant/{week},
GET /api/presenter/participant/{week} and POST /api/presenter/participants handlers
are removed. Use the [weekly admin API](backend-api.md) for schedule and grading
operations and the [weekly export API](exports.md) for CSV exports.
The revised [TA manual](../README.md) includes the supported procedure and runnable examples.

## Verification

AttendanceIT runs with the postgres-tests profile in a separate disposable
t06_attendance schema, using synthetic credentials and the public classpath
example. It never loads private application.yaml. Each profile run requires a
fresh database: public must be empty and t04_accounts, t05_ballots and
t06_attendance, t09_grading and t10_api must not already exist. See [database-schema.md](database-schema.md)
for the command and disposable database requirements.

Checks cover repeat/concurrent inserts, first/second absences, week isolation,
approved leave preservation/restoration, no-class protection, roll-call attendance,
API permissions, stale JWT enforcement, and rollback of whole attendance/approval
transactions. Injected database failures and outer-transaction rollback verify
that ledger and qualification cannot be partially committed. Existing account,
ballot and schema integration suites run alongside these checks.

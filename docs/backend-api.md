# Backend API contract (T10/T12)

T10 exposes the weekly administrative workflows on the T03 repositories and T09
transactional service boundary. T11 provides the student best/worst and roll-call
frontend; T12 implements [weekly CSV exports](exports.md). The old UI/manual request examples below README's current-version
notice do not apply to these endpoints. Private application.yaml is unchanged.

All paths start with /api. JSON uses camelCase, string IDs, actual JSON booleans,
positive integer weeks/orders and no trailing slash. Path week and JWT reviewer
identity are authoritative. Reject unknown/read-only fields rather than ignoring
client identity, grades or timestamps. Reads never conclude attendance or grading.

## Access and retained endpoints

Login POST /api/auth/login accepts username/password and returns {"token":"..."}.
Send Authorization: Bearer <token>. Configured admins need no Student row. See
[accounts.md](accounts.md) for roster/password operations and role-aware /auth/me.
Public course metadata routes /info/email/ta, /info/week/current and /info/semester
are retained. Reviewer context/submission and admin submission reads are documented
in [weekly-ballots.md](weekly-ballots.md).

Admin tokens are not reviewer identities even when they also have USER authority.
Disqualified reviewers can read their account/context but cannot submit. Current
qualification is checked on every submission, including with older tokens.

## Administrative endpoints

Every endpoint in this table requires ADMIN:

| Method and path | Input | Success |
| --- | --- | --- |
| GET /weeks/{week}/presenters | None | 200 {week,items} full schedule |
| PUT /weeks/{week}/presenters/{presenterId} | {"presentOrder":1} | 200 presenter |
| POST /weeks/{week}/presenters/batch | {"presenters":[{"presenterId":"P01","presentOrder":1}]} | 200 {week,items} resulting schedule |
| PUT /weeks/{week}/presenters/{presenterId}/absence | No body | 200 absence |
| GET /weeks/{week}/absences | None | 200 {week,items} |
| GET /weeks/{week}/submissions | None | 200 {week,items} |
| POST /weeks/{week}/conclude | No body | 200 conclusion summary |
| PUT /weeks/{week}/absences/{studentId}/leave | {"leave":true} | 200 approval and existing grade results |
| GET /weeks/{week}/reviewer-grades | None | 200 {week,items} |
| GET /weeks/{week}/presenter-grades | None | 200 {week,items} |
| PUT /weeks/{week}/reviewer-grades/{reviewerId}/override | {"grade":100} | 200 override result |
| POST /weeks/{week}/presenter-grades/recalculate | No body | 200 recalculation summary |

Schedule students must exist and be in-service. Single and batch registration
upsert requested IDs, never replace the entire schedule, erase absence or create
grades. Duplicate batch IDs and invalid types/orders fail with 400. The resulting
whole week may contain at most four presenters; overflow is 409
PRESENTER_LIMIT_EXCEEDED and rolls back all updates. A PostgreSQL transaction-local
advisory lock protects this limit even for concurrent registration into an empty
week, without a new table or lifecycle state. Presentation orders need not be
unique; lists sort by order then presenterId.

Presenter representation:

```json
{"presenterId":"P01","week":14,"presentOrder":1,"presenterName":"報告者","participating":true,"leave":null}
```

participating is false exactly when the same student/week has an Absence row.
leave is null when present, false for unexcused absence, true for approved leave.
Full admin schedule reads retain absent presenters; reviewer context omits them.

## Grading payloads and NULL handling

Conclude summary (illustrative voting week):

```json
{"week":14,"mode":"VOTING","reviewerAbsencesCreated":0,"reviewerGradeRowsWritten":61,"presenterGradeRowsWritten":3}
```

Grade reads return persisted raw numeric grade and a separate gradeDisplay string
with one decimal, rounding once with HALF_UP. Both fields are literal JSON null
for approved-leave grades. A missing grade row produces no list item, not a
fabricated null-grade row. Empty lists are items=[]. Supports remain unrounded
numbers or null and L is neither returned nor stored.

```json
{"reviewerId":"R060","week":14,"supportA":0,"supportC":0,"grade":60,"gradeDisplay":"60.0"}
```

An eligible override preserves supports and returns:

```json
{"week":14,"reviewerGrade":{"reviewerId":"R060","week":14,"supportA":0,"supportC":0,"grade":100,"gradeDisplay":"100.0"},"presenterGradesRecalculated":3}
```

Retrying an already-100 eligible result is a no-op with recalculated count 0.
No original override flag is inferred. An example presenter result after that
override is raw grade 99.50819672131148 and gradeDisplay "99.5". A stored 88.25
displays "88.3", while 88.249 displays "88.2" without changing either raw value.

Leave accepts only literal true and cannot revoke leave. It requires an existing
absence. The response contains absence, reviewer qualification (or null for a
presenter), reviewerGrade and presenterGrade. Grade objects remain null if no row
exists yet. An existing reviewer grade becomes NULL or disqualification 0;
an existing presenter grade becomes NULL. See [weekly-grading.md](weekly-grading.md)
for precedence, override eligibility, retry behavior and atomic rollback.

For example, approving a genuinely absent reviewer's second absence restores
qualification and returns the existing NULL grade:

```json
{"absence":{"studentId":"R060","week":14,"leave":true},"reviewer":{"reviewerId":"R060","isQualified":true,"unexcusedAbsencesThroughWeek":1},"reviewerGrade":{"reviewerId":"R060","week":14,"supportA":null,"supportC":null,"grade":null,"gradeDisplay":null},"presenterGrade":null}
```

Presenter-only recalculation returns {week,mode,presenterGradeRowsWritten} and
preserves every reviewer support/grade. Voting without a complete reviewer grade
set returns 409 GRADING_NOT_READY instead of running conclusion implicitly.

## Supported procedure and removed routes

Finish roster/schedule/presenter-absence setup before class, then submit ballots,
conclude attendance/grading, and review eligible overrides. Do not repeat full
conclusion after an override; use presenter-only recalculation. Do not mark a
valid-ballot submitter absent or approve same-week leave for that reviewer.
Same-week genuine absence corrections remain supported; late appeals and lifecycle
state enforcement are outside the confirmed procedure. These are the existing
C3/C4 restrictions, not newly introduced server deadlines.

There are no handlers/aliases for the old singular /student, /presenter,
/form-processing, /grade, /form-score or /export routes. This removes single-presenter
grading, arbitrary numeric grade editing, score-row CRUD, mutating attendance GETs,
destructive eligibility and legacy GET exports. The five replacement POST export kinds are documented in
[exports.md](exports.md). Legacy internal adapters await T13 cleanup but are not reachable
through those old administrative controllers.

## Error responses and operational logs

All API errors use {"error":{"code":"...","message":"...","details":[]}} with
Traditional Chinese/Taiwan messages and sanitized field/row details. Codes remain
stable: 400 INVALID_REQUEST/INVALID_CSV, 401 UNAUTHENTICATED, 403 FORBIDDEN or
REVIEWER_DISQUALIFIED, 404 NOT_FOUND, 409 conflicts/readiness, 422 INVALID_BALLOT or
OVERRIDE_NOT_ELIGIBLE, and 500 EXPORT_FAILED for export failures or generic INTERNAL_ERROR. Standard unsupported-method
and content-type statuses retain the same envelope. No stack traces, raw exception
messages or secret settings are returned.

The shared request filter includes security/CORS rejection, routing, validation and
unexpected failures. Workflow errors already reported after rollback are not
logged a second time. [backend-logging.md](backend-logging.md) explains persisted
UTF-8 logs, configuration and host/container access.

## Verified examples for the revised TA manual

The T10 integration suite uses the exact request/response shapes above for a
61-reviewer voting week, leave restoration, override and retry. It also checks
the combined batch/single maximum, concurrent empty-week registration, all roles,
strict payloads, NULL/rounding, no side effects on reads and removed routes.
The packaged JAR was separately exercised over real localhost HTTP with synthetic
credentials: admin/reviewer login, roster creation, one-presenter registration,
ROLL_CALL context and null-choice submission, conclusion, both 100.0 grade reads,
and a logged 401 rejection. No private configuration or production database was used.

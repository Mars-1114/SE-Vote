# Weekly reviewer context and ballots (T05)

T05 connects weekly context and compact submissions to the new repositories.
T11 integrates the best/worst and roll-call frontend. T06 adds [attendance and qualification](attendance.md),
including presenter absence APIs and internal attendance/leave services. T09/T10
now provide grading orchestration and [administrative APIs](backend-api.md),
including registration and grade-aware conclusion/leave. The complete revised
[TA manual](../README.md) provides the runnable procedure; T13 removes the obsolete internal paths.

See [accounts.md](accounts.md) for login and bearer tokens, and
[database-schema.md](database-schema.md) for fresh database initialization.

## Endpoints

| Method and path | Access | Purpose |
| --- | --- | --- |
| GET /api/weeks/{week}/context | Reviewer | Current mode, participating presenters, qualification and own saved submission |
| PUT /api/weeks/{week}/submission | Qualified reviewer | Create or replace own weekly ballot |
| GET /api/weeks/{week}/submissions | Admin | Read all stored submissions/comments for that week, sorted by reviewerId |

Path weeks must use positive decimal integer syntax within the Java/PostgreSQL
32-bit integer range. The API returns numeric integer weeks. There is no new
current-week restriction or submission deadline; the agreed manual procedure
controls ordering. Reviewer identity always comes from the JWT, never a request
body. Admin authority does not grant a reviewer identity, even when the token also
has USER authority.

Context is available to disqualified reviewers, with canSubmit=false. Every PUT
checks the current Reviewer row rather than trusting qualification at token issue
time. Missing/non-reviewer and in-service identities are rejected with 403.
Reads and writes never run attendance or grading.

## Context and participation

For example, GET /api/weeks/14/context returns:

~~~json
{
  "week": 14,
  "mode": "VOTING",
  "reviewer": {"reviewerId": "00123", "isQualified": true},
  "canSubmit": true,
  "presenters": [
    {"presenterId": "00456", "presenterName": "Presenter One", "presentOrder": 1},
    {"presenterId": "00789", "presenterName": "Presenter Two", "presentOrder": 2}
  ],
  "submission": null
}
~~~

Participation is the same-week Presenter schedule minus same-week Absence rows.
Approved presenter leave also removes participation. Prior/future absence records
and presenters scheduled in other weeks do not affect this week's presenter set.
Presenters are ordered by presentOrder, then presenterId for ties.

Zero participating presenters gives NO_CLASS, presenters=[] and canSubmit=false.
One gives ROLL_CALL. Two through four give VOTING. canSubmit additionally requires
current qualification. Unexpected counts above four fail without inventing a
fallback mode; enforcing registration maximum belongs to the registration task.

The optional submission field contains only the authenticated reviewer's stored
row, or literal null. A read never fabricates, changes or deletes that row when
the current mode changes. All fields are revalidated against the current mode
on replacement. Context is read within one repeatable-read transaction.

## Voting and implicit B

PUT /api/weeks/14/submission accepts:

~~~json
{"bestPresenterId":"00456","worstPresenterId":"00789","comment":"Clear examples today."}
~~~

Both choices must be non-null, different participating IDs from that week.
Same, missing, null, unknown, absent or other-week choices return
422 INVALID_BALLOT. IDs must be strings; numeric or blank IDs return
400 INVALID_REQUEST.

No individual score rows are stored. VotingChoices derives exactly one A for
best, one C for worst and B for every other member of the same supplied
participating presenter set. The helper validates the common set and choices
before expansion; it does not calculate supports or grades.

## Roll call and no class

With one participating presenter, send both choice fields explicitly as null:

~~~json
{"bestPresenterId":null,"worstPresenterId":null,"comment":"Thank you for today's class."}
~~~

Omitted choice fields and non-null choices are invalid in roll call. No-class
submissions return 409 NO_CLASS and write nothing. T05 creates no absence or
grade rows, including when every scheduled presenter is absent. The later
conclusion workflow will assign the confirmed absence/leave grades.

## Saved representation and replacement

Successful create and replacement both return 200:

~~~json
{
  "reviewerId":"00123",
  "week":14,
  "bestPresenterId":"00456",
  "worstPresenterId":"00789",
  "comment":"Clear examples today.",
  "submissionDateTime":"2026-12-13T00:00:01+08:00"
}
~~~

Roll call returns the same shape with both choices null. The timestamp is
generated on the server using CourseTime's fixed UTC+08:00 clock, at second
precision, for each successful PUT. No browser timestamp is accepted.

An omitted comment becomes the empty string. Explicit null, non-string comments
and text exceeding 200 UTF-16 code units return 400 INVALID_REQUEST. Java's
String.length matches the planned TypeScript string.length check, including
surrogate pairs. Whitespace, Unicode, commas, quotes and line breaks are preserved.

The only allowed request fields are bestPresenterId, worstPresenterId and comment.
Client identity, week, mode, scores, supports, grades and timestamps are rejected
as unknown/read-only fields. Error responses use the existing JSON envelope in
the [API contract](../.agent/tasks/grading-redesign-implementation-plan.md).

The (reviewerId, week) key identifies a single submission. Replacements update its
choices, comment and timestamp without touching other reviewers or weeks. A
Reviewer row lock serializes concurrent submissions, including first inserts.
Invalid input or a database failure leaves the prior row unchanged. No attendance,
grade calculation, deadline, lifecycle state or automatic closing is added.

The admin list returns {"week":14,"items":[saved representations]}, or an empty
items array. It includes all stored submissions without recalculation or filtering
by qualification.

## Legacy boundary and verification

The old POST /api/form-processing/ and reviewer GET /api/presenter/ handlers are
removed without aliases. T06 also removes the obsolete attendance handlers.
T10 removes the old admin registration/grading/export controllers. T12 provides
[canonical CSV exports](exports.md); T13 removes the obsolete internal adapters.

The ordinary Maven suite includes exhaustive implicit-B reconstruction for every
best/worst pair with two, three and four presenters. The postgres-tests profile
adds WeeklyBallotApiIT in its own disposable t05_ballots schema, alongside the T03
and T04 tests. It uses the public example configuration, synthetic credentials,
a controllable clock with a different native offset, and explicitly supplied test
database properties. Private application.yaml is never loaded.

Each integration profile run requires a fresh disposable PostgreSQL database:
public must be empty and t04_accounts/t05_ballots/t06_attendance/t09_grading/t10_api/t12_exports must not already exist. The tests
cover modes, week-scoped absence, choice/type validation, role/current qualification
checks, comment boundaries, UTC+8 precision, own-week replacement, concurrent first
submissions and database rollback. See database-schema.md for the profile command.

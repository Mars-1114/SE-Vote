# T12 implementation and verification — 2026-12-15

T12 is complete. T13 has not started.

## Changes

- Added admin-only POST /api/weeks/{week}/exports/{kind} for reviewer-grades,
  presenter-grades, submissions, votes and absences, using the exact T01 schemas.
- Replaced the legacy export service/writer and their direct bean wiring. The
  new reader uses only canonical repositories and a read-only REPEATABLE_READ
  snapshot. The read transaction completes before filesystem output begins.
- Writes UTF-8 without BOM, CRLF records, CSV escaping and explicit nullable
  fields. Uses shared GradeViews one-decimal HALF_UP from unrounded storage;
  supports retain round-trip double precision. Stored values are unchanged.
- Expands every valid raw compact ballot to ordered A/B/C rows for the common
  participating set, without grade/qualification filtering. Null/stale choices
  do not expand; roll call/no class produce no vote rows.
- Uses existing category roots, relative metadata, UTC+8 timestamps and UUID
  filenames. Writes and closes a temporary file before atomic publication;
  failures do not publish a complete-looking partial CSV.
- Maps persistence/I/O/publication failure to 500 EXPORT_FAILED without metadata.
  Logs one primary export failure with kind/week/actor and sanitized cause
  diagnostics, excluding exception messages, private paths, payloads and secrets.
- Added docs/exports.md and aligned API/development/logging references. Full TA
  manual revision remains T14. Old GET/score-records routes remain retired.

## Verification

| Check | Result |
| --- | --- |
| All backend unit tests | PASS: 134 cases, zero failures/errors/skips |
| Full PostgreSQL integration suite | PASS: 176 cases, zero failures/errors/skips |
| New ExportApiIT | PASS: 20 of those integration cases |
| Maven package | PASS: executable backend JAR produced |
| Actual packaged HTTP exports | PASS: all five endpoints returned 201; generated CSVs parsed |
| Packaged I/O failure | PASS: 500 EXPORT_FAILED, no success metadata, diagnostic persisted |
| Private application.yaml | SHA-256 unchanged for every recorded private copy |
| Scope and whitespace | Original POM, schema, example configuration, three authoritative specs and frontend unchanged; git diff --check passed |

Unit coverage includes CSV byte/parse checks for Chinese text, commas, quotes and
embedded CR/LF; unquoted NULL fields; leading-zero IDs; fixed UTC+8 across a year
boundary; same-second filenames; header-only output; propagated I/O failures;
mid-write cleanup; persistence failure preventing filesystem output; error
mapping and safe logging. The existing clock export test now targets all five
new kinds.

Integration coverage includes exact headers and roots; row counts/order;
100.0/60.0/75.0/0.0/NULL grades; half-up 88.25 and 88.24 boundaries and no double
rounding for 88.249; full support precision and unchanged storage; same-second
uniqueness; strict no-body/week/kind validation; administrator permissions;
retired routes; raw ballots across 2–4 presenters including flagged/disqualified
reviewers; exclusion of absent presenters and invalid/null ballots; roll-call
null choices/supports; real concluded roll-call and no-class direct outcomes;
61-reviewer conclude/override/re-export preserving supports and raw ballots;
actual I/O and PostgreSQL read failures with sanitized persisted diagnostics.

The full suite was run once after focused export verification because shared
bean wiring and logging changed. It retained all prior account, schema, ballot,
attendance, grading and API checks. No frontend tests were repeated because no
frontend files changed. Existing Mockito dynamic-agent/JVM advisories remain;
no dependencies were added or upgraded.

## Isolated execution and evidence

Used Java 25.0.5, the existing Maven wrapper/cache and PostgreSQL 14 in container
se-vote-t12-db-1215 labelled se-vote.task=T12, with no host database mounts.

A temporary POM changed only build.directory to target/t12-verification to avoid
the previously observed IDE-generated class interference. The original POM
remains unchanged, and the temporary POM was removed after verification.

Focused run used fresh t12/t12_exports; full verification used fresh t12_full
with public and independent per-task schemas. The new full integration suite
includes 20 T12 export cases in t12_exports. All use classpath
application-example.yaml plus synthetic settings, never private YAML.

Full command from apps/SE-form-backend:

    .\mvnw.cmd -f pom-t12-verification.xml -Ppostgres-tests "-Dtest.database.url=jdbc:postgresql://localhost:<disposable-port>/t12_full" -Dtest.database.username=t12 -Dtest.database.password=<synthetic-test-password> verify

Development evidence (ignored target output):

- target/t12-complete-verify.log
- target/t12-verification/surefire-reports and failsafe-reports
- target/t12-export-logs/se-vote.log
- target/t12-exports-* (temporary integration output)
- target/t12-smoke-results.json
- target/t12-smoke/{grades,forms,records,logs}

The packaged smoke test used a third fresh database t12_smoke, the newly built
JAR on localhost:18092, and task-local output/log directories. Fictional fixtures
produced 3 reviewer grades, 3 presenter grades, 2 submissions, 4 raw votes and
2 absences. Real HTTP CSVs verified half-up/NULL formatting, flagged-ballot
inclusion, Chinese multiline/quoted text, UTC+8 submission timestamps and 201
metadata. Blocking a synthetic week directory produced the expected 500
EXPORT_FAILED and an accessible sanitized log event.

After verification, the owned backend process was stopped following a command
ownership check. The labelled disposable container and its anonymous volume were
removed. No user database, private configuration, application dependencies,
grading formula or frontend code was modified. T13 legacy internal cleanup and
development tooling changes remain unstarted.

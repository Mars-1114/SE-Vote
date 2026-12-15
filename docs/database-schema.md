# Fresh persistence model (T03)

The mapped entities are in `com.isslab.se_form_backend.persistence.entity` and
the Spring Data repositories are in `com.isslab.se_form_backend.persistence.repository`.
`PersistenceConfig` restricts entity/repository scanning to these packages.

The seven tables are `student`, `presenter`, `reviewer`, `presenter_grade`,
`reviewer_grade`, `form_submission`, and `absence`. The mapping implements
[the model specification](model/table-desc.md), including these identities:

| Table | Primary key | Foreign keys |
| --- | --- | --- |
| student | student_id (String) | none |
| presenter | presenter_id, week | presenter_id -> student |
| reviewer | reviewer_id | reviewer_id -> student |
| presenter_grade | presenter_id, week | same pair -> presenter |
| reviewer_grade | reviewer_id, week | reviewer_id -> reviewer |
| form_submission | reviewer_id, week | reviewer_id -> reviewer; best_presenter_id/week and worst_presenter_id/week -> presenter |
| absence | student_id, week | student_id -> student |

Weeks are positive integers. Student class_type is a PostgreSQL Boolean:
false means in-service and true means daytime. Credentials and qualification
exist only in Reviewer; Student has no password or absence counter. Grades and
supports use nullable Double values. There is no L column or individual score
record table. No relationship cascades course-record deletion.

## Initialize an explicitly selected empty database/schema

The authoritative fresh DDL is
`apps/SE-form-backend/src/main/resources/db/schema-v1.sql`. It creates all tables,
keys and checks in one transaction. It **refuses any existing table in the target
schema**, including old empty tables; it does not drop or migrate them. A failed
initialization rolls back the transaction.

1. Select a dedicated fresh database/schema and verify its identity. Do not run
   setup against an existing shared database merely because it currently has no
   student data. If old tables exist, choose a new empty database/schema instead.
2. From the repository root, apply the script with PostgreSQL's `psql` client:

```powershell
psql -h localhost -p 5433 -U <database-user> -d <fresh-database> -v ON_ERROR_STOP=1 -f apps/SE-form-backend/src/main/resources/db/schema-v1.sql
```

`psql` can prompt for the password. For a separate schema in a database, explicitly
select that schema in the connection's search_path and use the matching JDBC
`currentSchema` parameter afterward. The default database schema is public.
Do not remove the empty-schema guard or change this into an upgrade script.

3. Launch the backend against **that same target** with Hibernate validation,
   using command-line overrides if the private YAML should remain unchanged:

```powershell
Set-Location apps/SE-form-backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--spring.config.location=file:./application.yaml --spring.datasource.url=jdbc:postgresql://localhost:5433/<fresh-database> --spring.jpa.hibernate.ddl-auto=validate'
```

Use a matching existing database username/password from the private config, or
provide local command-line connection overrides. This command does not edit
`application.yaml`. The bundled Compose port is 5433 on the host, 5432 inside the
container. The fresh SQL script is not automatically rerun at every app startup.
`ddl-auto: update` is not a migration from the old model.

## Constraints and timezone

- The SQL and ORM checks constrain positive weeks/orders, grades to 0–100 and
  supports to 0–1 while preserving NULL. NaN/infinity cannot satisfy those bounds.
- Best and worst choices are either both NULL or both non-NULL and different.
  Each non-NULL choice must reference a scheduled presenter in that exact week.
  Determining voting/roll-call mode and excluding absent presenters still belongs
  to the T05/T06 workflow, not a table-count trigger or session state table.
- Submission timestamps use PostgreSQL `timestamp(0) with time zone`, which stores
  an instant. The entity exposes it at fixed +08:00 and truncates to whole seconds
  before writes, independent of the database/session/JVM timezone. No extra
  timezone column is created. Grade/support values are not rounded in storage.
- Database foreign keys enforce referential identity; imports and services in
  later tasks enforce the student role rules and four-presenter registration cap.

## Intermediate application boundary: T04 accounts, T05 ballots and T06 attendance

T03 introduces the new persistence model without implementing credential/import,
attendance, submission, grading or export workflows ahead of their tasks.
The old `entity` package now contains **unmapped legacy DTOs only**, retained so
existing callers compile during this staged change. The old `repository` package
contains deprecated fail-fast adapters; every operation throws
`LegacyPersistenceUnavailableException` rather than accessing removed tables or
silently losing data. Its bean names are prefixed with `legacy`, distinct from
the real repositories in `persistence.repository`.

T04 now connects roster creation/import, reviewer credentials and account APIs to
the new repositories; see [accounts.md](accounts.md). New daytime students receive
a Reviewer automatically, while in-service students do not. T05 connects weekly context and compact
submissions, with participation derived from existing Absence rows; see
[weekly-ballots.md](weekly-ballots.md). T06 adds [attendance and qualification](attendance.md),
with presenter absence APIs and internal repeat-safe attendance/leave services.
Remaining legacy schedule/grading/export operations that depend on the adapters remain unavailable. This
is not a production-ready release. Public week/TA-email endpoints remain available.
T07 now adds a pure [reviewer support calculator](reviewer-support.md) without
database writes. T08 adds a pure [presenter scoring calculator](presenter-scoring.md)
using final grade-100 ballots and a common weekly adjustment. T09 adds
[transactional grading, leave and override services](weekly-grading.md), which
persist results through canonical repositories. T10 exposes the complete
[backend API](backend-api.md), enforces schedule registration limits and removes
old administrative controllers. Remaining internal adapters await T13 cleanup;
the calculators themselves remain pure. T11/T12 UI/export replacements are pending.

## PostgreSQL integration verification

Ordinary `mvnw.cmd test` runs the non-database suite. `PersistenceSchemaIT` runs
only with the explicit `postgres-tests` Maven profile and an empty target:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress -Ppostgres-tests verify '-Dtest.database.url=jdbc:postgresql://127.0.0.1:<isolated-port>/<isolated-database>' '-Dtest.database.username=<test-user>' '-Dtest.database.password=<test-password>'
```

Use a disposable PostgreSQL 14 instance without user data or host database mounts.
When removing that test container, include `docker rm -v` to clean up its own
anonymous PostgreSQL volume; never remove an existing Compose database volume.
The test initializes the complete SQL script, validates it against the Hibernate
mappings, and tests repositories/constraints. Every test case rolls back its data.
The profile also runs AccountApiIT with real security, controllers and services in
a separate t04_accounts schema. It verifies atomic imports and reference-checked
deletions, credentials and role-aware account responses. Each test cleans only its
own disposable fixtures. WeeklyBallotApiIT additionally tests real context/submission routes in a separate
t05_ballots schema, with a controllable clock and no attendance/grading mutations.
AttendanceIT adds t06_attendance for the attendance/leave services, presenter
absence/list APIs, qualification, concurrency and rollback checks. It writes no grades.
WeeklyGradingIT adds t09_grading for full grade persistence, overrides, leave,
presenter-only recalculation, concurrency and commit/rollback reporting.
WeeklyAdminApiIT adds t10_api for strict admin APIs, concurrent registration,
grade display/null handling and real configured UTF-8 log privacy checks.
None of these contexts loads private YAML: the schema context
uses an optional classpath location; the account context uses the public example
with synthetic credentials. Only the three test.database properties supply their
database connection. It will refuse to initialize a nonempty schema, including
one from a previous run; t04_accounts, t05_ballots, t06_attendance, t09_grading and t10_api must also be absent. Use a fresh
disposable database for every profile run.

The suite checks table/column/PK/FK metadata, String IDs, Boolean role mapping,
same-person multiweek identities, nullable/unrounded grades/supports, both choice
foreign keys, invalid ballots, bounds, timestamp offset/precision, absence queries,
duplicate keys, no cascading deletion and the non-destructive initialization guard.
Private configuration checksums can be compared before/after verification without
printing their contents.

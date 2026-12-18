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
- Database foreign keys enforce referential identity. The
  [account](accounts.md) and [weekly admin](backend-api.md) services enforce
  student role rules and the four-presenter registration cap.

## Updating a T16 database

For an existing database, back it up and confirm the target database and schema.
Apply [the T17 credentials update](../apps/SE-form-backend/src/main/resources/db/t17-reviewer-credentials.sql)
before starting the updated app. The transaction adds the password-change flag
and credential version to Reviewer. Existing reviewers sign in with their
current password and change it once. Earlier reviewer JWTs require a fresh
login. New installations get both columns from the fresh schema automatically.

## Canonical application boundary (T13)

All runtime entities and repositories live in persistence.entity and
persistence.repository. The old unmapped DTOs, fail-fast repository adapters,
abstract services, mock beans and grading/storage paths have been removed.

[Accounts](accounts.md), [weekly ballots](weekly-ballots.md),
[attendance](attendance.md), [grading](weekly-grading.md) and
[exports](exports.md) use the seven-table model. Presenter/reviewer calculators
remain pure; orchestration owns transactions and persistence. Public course
metadata uses the UTC+8 clock directly. No compatibility storage or historical
data migration is provided.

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
ExportApiIT adds t12_exports for real CSV files, workflow comparisons and failure logging.
WeeklyAdminApiIT adds t10_api for strict admin APIs, concurrent registration,
grade display/null handling and real configured UTF-8 log privacy checks.
None of these contexts loads private YAML: the schema context
uses an optional classpath location; the account context uses the public example
with synthetic credentials. Only the three test.database properties supply their
database connection. It will refuse to initialize a nonempty schema, including
one from a previous run; t04_accounts, t05_ballots, t06_attendance, t09_grading, t10_api and t12_exports must also be absent. Use a fresh
disposable database for every profile run.

The suite checks table/column/PK/FK metadata, String IDs, Boolean role mapping,
same-person multiweek identities, nullable/unrounded grades/supports, both choice
foreign keys, invalid ballots, bounds, timestamp offset/precision, absence queries,
duplicate keys, no cascading deletion and the non-destructive initialization guard.
Private configuration checksums can be compared before/after verification without
printing their contents.

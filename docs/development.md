# Local development and build baseline (T02)

T02 established validated settings, a fixed UTC+8 clock and checked builds.
T03 now provides the [fresh persistence model](database-schema.md). Read that
guide before starting a database. T04 now implements the [account and roster APIs](accounts.md).
T05 implements [weekly context and compact ballots](weekly-ballots.md).
T06 implements [attendance and qualification](attendance.md), with presenter
absence APIs and services used by weekly grading. T10 provides schedule
registration and grading APIs. T11 provides the student voting/roll-call UI;
T12 provides [weekly CSV exports](exports.md).
T07 supplies the pure [reviewer support calculator](reviewer-support.md), verified
against the supplied Python reference. T08 supplies the pure
[presenter weighted average and adjustment](presenter-scoring.md). The best/worst UI
and comment-only roll call are implemented in T11. T09 provides transactional
[weekly grading, leave and override services](weekly-grading.md); T10 exposes the
[complete backend API](backend-api.md) and [safe persisted logs](backend-logging.md).

## Toolchain

- Java 25 (the Maven project and Docker runtime both target 25).
- Maven Wrapper 3.9.9: use `mvnw.cmd` on Windows or `./mvnw` on Unix.
- Node **24.20.0**, recorded in `apps/react-app/.nvmrc` and the Docker frontend
  image. `package.json` accepts Node 24.20.0 up to, but excluding, 25.
- Docker for the bundled PostgreSQL service or an equivalent local database.

The locked Vite 8.3.7, React plugin 6.3.0 and Rolldown 1.2.18 declare
`^20.19.0 || >=22.12.0`; the project's Node 24 baseline satisfies all three.
No dependency upgrade is required for T02.

## PostgreSQL and configuration

Start your PostgreSQL server before starting the backend. The bundled Compose
setup is described in [middleware setup](../middleware/READMD.md); its PostgreSQL
container password is configured separately from Spring Boot. Editing Spring's
`application.yaml` does not change the database server's password or supply the
variables required by that Compose file.

Compose maps **host port 5433** to container port 5432. A backend running on the
host therefore uses `jdbc:postgresql://localhost:5433/isslab`. If the backend runs
in a container, set `spring.datasource.url` to a DB address reachable from that
container instead.

Create the ignored backend configuration only if it does not already exist:

```powershell
Set-Location apps/SE-form-backend
if (-not (Test-Path application.yaml)) {
    Copy-Item src/main/resources/application-example.yaml application.yaml
}
```

Edit the private, Git-ignored `apps/SE-form-backend/application.yaml` directly:

- Set `spring.datasource.url`, `username` and `password` to match your database.
- Set `admin.username` and `admin.password` for the TA account.
- Replace `jwt.secretKey` with a private random key containing at least 32 bytes
  for HS256. Keep it stable across restarts; changing it invalidates login tokens.
- Set `date.semesterStartDay` to the semester's actual first Monday and
  `app.frontEnd.taEmail` to the TA email address.
- Adjust `csv.output-path` values if needed. The example paths resolve to
  `apps/backend-output` when launched from the backend project directory.

For example, the database section has direct values rather than environment
placeholders:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5433/isslab
    username: isslab
    password: "<database-password>"
```

Replace all credential placeholders in your private copy before running it; they
are not usable production secrets. Keep real credentials out of the tracked
`application-example.yaml`. The backend reads the private file on each startup,
so no terminal environment-variable setup is needed for these settings.
If your existing private file uses `${...}` placeholders, replace them manually
with direct values if desired; copying the example above never overwrites it.

Run the backend with the explicit external file:

```powershell
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--spring.config.location=file:./application.yaml'
```

The example uses port 8080 and now sets `ddl-auto: validate`. First initialize an
empty target using the [T03 schema procedure](database-schema.md). An existing
private config is not overwritten; if it still says `update`, use the command-line
validation override shown there. Do not use Hibernate update to migrate old tables.

### Grading properties

```yaml
grading:
  t: 0.25
  presenter-target: 90.0
  scores:
    A: 100.0
    B: 85.0
    C: 70.0
```

Defaults are available even if the `grading` section is absent. If a custom
`scores` section is supplied, include exactly A, B and C. Startup rejects
non-finite values, t outside 0–1, a mapping that violates
`100 >= A > B > C >= 0`, or a target that violates `A > target > B`.
The reviewer threshold is the fixed policy constant **0.3815** in
`GradingProperties.REVIEWER_THRESHOLD`, not an editable setting.

The previous top-level `score: "{A: ..., B: ..., C: ...}"` setting is replaced by
`grading.scores`; move any custom mapping when updating an existing private
configuration. T02 does not edit private `application.yaml` files. The current
legacy calculator consumes the validated mapping, but its algorithm is unchanged.
T07 uses t and the fixed reviewer threshold in its pure support calculator.
T08 uses the configured mapping and presenter target in its pure presenter
calculator. T09 composes both calculators with attendance and grade persistence;
T10 exposes the admin API and public gradeDisplay formatting without rounding storage.

### Time contract

`CourseTime` uses an injectable `Clock` with the fixed offset **UTC+08:00**.
Week calculation uses the course date, not the host timezone. Before the semester
start, the existing week-1 behavior is preserved. T02's service clock creates
server-side text at second precision, for example `2026-12-10T14:05:09+08:00`.
T03's mapped submission uses OffsetDateTime and a native PostgreSQL timestamp
with time zone. T05 now saves validated best/worst or roll-call ballots using that
mapping and server-side timestamps. The legacy service/CSV
helpers still use the clock, but their legacy repository-backed operations are unavailable
until their callers are replaced. Legacy export columns/precision and filename
collision handling remain T12 work.

## Frontend

In another PowerShell window, from `apps/react-app`:

```powershell
npm ci
$env:VITE_API_BASE = 'http://localhost:8080'
npm run dev
```

Open the URL Vite prints (normally `http://localhost:5173`). The environment value
targets the local backend and avoids the existing fixed remote Vite proxy. For a
same-origin packaged frontend, leave `VITE_API_BASE` unset when building.

## Verification and packaging

From `apps/SE-form-backend`:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress test
.\mvnw.cmd --batch-mode --no-transfer-progress package
```

The T02 tests use isolated configuration contexts, mocks and temporary output
directories; they do not connect to a database or load the private configuration.
They check property binding/validation, UTC+8 midnight and semester boundaries,
service use of the injected clock, server-generated submission time and every
existing export filename path.

From `apps/react-app`:

```powershell
npm run build
npm run lint
```

`build` runs TypeScript before Vite. The Dockerfile and frontend build script use
this same command; neither bypasses type checking. The backend script uses the
Maven Wrapper and packages with tests enabled. Unix build scripts stop on command
failure, so they cannot copy stale output after a failed build. Frontend lint
findings are reported separately from type-check/build results.

From the repository root:

```powershell
docker build -t se-vote:t02 .
```

The image exposes port 8080 and packages frontend assets in the Spring Boot JAR.
Runtime still needs external configuration/credentials and a reachable database;
no secrets are copied into the image. The image includes the T03 mappings and
requires the initialized schema. Account/roster APIs use the new repositories;
T05 also supplies context/submission APIs. T07/T08 reviewer and presenter
calculators are available as configured beans; they do not persist grades.
T09 adds grading orchestration/persistence services; T10 adds the admin APIs and
safe UTF-8 file logging. UI and replacement exports remain T11/T12 work.

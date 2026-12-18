# Local development and packaging (T13)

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
.\mvnw.cmd '-Dsevote.build-directory=target/dev' clean spring-boot:run '-Dspring-boot.run.arguments=--spring.config.location=file:./application.yaml'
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
configuration. T02 does not edit private `application.yaml` files. The canonical
calculators consume the validated mapping; legacy calculators are removed.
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
mapping and server-side timestamps. T12 applies the same UTC+8 clock to export
metadata/filenames and preserves timestamp offsets in CSV. T13 removes the
legacy service, storage and mock paths. Public current-week metadata now uses
the clock directly and returns an integer.

## Frontend development

From apps/react-app:

```powershell
npm ci
npm run dev
```

Open http://localhost:5173. The dev server uses a strict port 5173 and proxies
/api/ to http://localhost:8080 by default. There is no fixed remote target.
For a backend on a different local port, set the server-only proxy setting before
starting Vite:

```powershell
$env:API_PROXY_TARGET = 'http://localhost:18093'
npm run dev
```

VITE_API_BASE can still select an explicit API origin when needed. Leave it unset
for ordinary proxy development. Packaged builds produced by the supported scripts
and Dockerfile force VITE_API_BASE=/ so the browser uses its own backend origin.
The obsolete mock server and rating-array generator are retired; use the real
local backend with synthetic accounts and an isolated fresh schema.

## Verification

Backend unit tests do not load private YAML or need a database. Use the Maven
wrapper with Java 25. To keep generated classes separate from an IDE compiler:

```powershell
Set-Location apps/SE-form-backend
.\mvnw.cmd --batch-mode --no-transfer-progress '-Dsevote.build-directory=target/verification' clean test
```

The build directory defaults to target. The project property is spelled
sevote.build-directory; quote the complete -D argument in PowerShell. The
postgres-tests profile runs schema/account/ballot/attendance/grading/API/export
integration tests. Follow [database-schema.md](database-schema.md), using a new
disposable database and explicit test.database.url, username and password for
each run. No profile silently initializes a shared database.

Frontend checks from apps/react-app:

```powershell
npm test
npm run lint
npm run build
```

The built-in Node test harness checks draft isolation and submission contracts.
Build always type-checks before Vite. Existing lint/bundle advisories are separate
from errors; no check is bypassed by packaging.

## Combined local packaging

From the repository root on Windows:

```powershell
& ./apps/scripts/build.ps1
```

On a Unix system with Node 24.20.0 and Java 25:

```bash
bash apps/scripts/build-backend.sh
```

Both paths install the locked frontend dependencies, run frontend tests/lint/build
and package the backend with unit tests enabled. They stop on failure and do not
copy generated assets into src/main/resources/static. The shell scripts invoke
the Maven wrapper through sh and do not require its executable bit; shell files
and the wrapper use LF as declared in .gitattributes.

The combined JAR is
apps/SE-form-backend/target/package/SE_form_backend-0.0.1-SNAPSHOT.jar.
Run it from apps/SE-form-backend with the existing external configuration:

```powershell
java -jar target/package/SE_form_backend-0.0.1-SNAPSHOT.jar --spring.config.location=file:./application.yaml
```

The Maven frontend profile packages ../react-app/dist as static resources and
can be given another source using -Dfrontend.dist=<built-dist-directory>.
Without this profile, Maven packages an API-only JAR. Private application.yaml
and old generated src/main/resources/static content are excluded from the base
resources. The public example configuration is retained. The supported build
scripts always build a fresh frontend before enabling the profile.

## Docker packaging and runtime

From the repository root:

```powershell
docker build -t se-vote:local -f Dockerfile .
```

The image builds with Node 24.20.0 and Java 25, runs frontend tests/lint/type-checked
build and backend unit tests, then includes the combined JAR in a Java 25 JRE.
It excludes private YAML, .env files, host node_modules/target/dist and stale
generated source assets from the build context. PostgreSQL integration tests
remain an explicit separate verification step.

The default image command requires /config/application.yaml, binds inside the
container to 0.0.0.0:8080, and exposes port 8080. Mount a separate container-ready
configuration read-only. Set its datasource URL to a database reachable from
inside the container: a shared Docker-network service name on port 5432, or
host.docker.internal:5433 for the bundled host-published database on Docker
Desktop. localhost inside the application container is not the host database.

Configure logging.file.path and csv.output-path categories under /output, then
mount a host directory there to retain [logs](backend-logging.md) and
[exports](exports.md). For example, after preparing those host directories:

```powershell
docker run --name se-vote-local -p 127.0.0.1:8080:8080 --mount type=bind,source=C:/SE-Vote-config,target=/config,readonly --mount type=bind,source=C:/SE-Vote-output,target=/output se-vote:local
```

The mounted configuration contains your own connection/credential settings;
building the image never reads or edits it. To replace the image's default
command, supply the explicit external config location and container bind/port
arguments together. The image serves /, /form, /form/, /user/password/change and
/user/password/reset as SPA routes. The reset URL opens the TA contact guidance
on the sign-in page. Missing assets and unknown APIs retain their
normal errors, and /api/** remains authenticated. The browser's API calls use the
same origin as the served frontend.

The docker-push-*.sh scripts now build from the repository root and require an
explicit IMAGE_REPOSITORY pointing to your authorized registry/repository.
They publish only when intentionally invoked; T13 verification does not push or
deploy anything.

The [TA manual](../README.md) supplies the revised operator procedure and runnable examples. No grading rule, database schema or
private application.yaml is changed by this cleanup.

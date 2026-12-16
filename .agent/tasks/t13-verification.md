# T13 implementation and verification — 2026-12-16

T13 is complete. T14 has not started. README's TA manual and the three authoritative
model/grading specifications remain unchanged.

## Cleanup

Removed 74 obsolete tracked source/fixture/tool files: the old entity/model and
fail-fast repository layers, abstract service hierarchy, old grading/z-score
helper, per-presenter reviewer grades, score-record storage/importers, old
submission processing, mock beans, commented legacy tests and old CSV fixtures.
The obsolete mock-server runtime and rating-array generator are retired with
pointers to the supported local backend. Existing ignored local files in those
directories were not removed.

StudentService now exposes only canonical account operations and does not extend
a compatibility abstract class. Configuration wires only the real account/CSV
components. InformationController no longer depends on legacy PresenterService:
it uses CourseTime directly and returns the agreed numeric current-week field.
The semester year and email response contracts are preserved. The unused raw
JWT signing-key log statement was removed along with its unused logger.

commons-math3 is removed with the old statistical helper. The unused direct
jackson-core 2.18.0 override is removed; Spring Boot now supplies the matching
managed transitive Jackson core (2.21.4), with JSON/auth/export regressions passing.
No Spring/Java/Node versions or remaining explicit backend dependencies were
upgraded. Removed unused Mantine notifications/dayjs and 25 frontend packages:
lockfile comparison found zero changed retained versions and zero added packages.

## Tooling and packaging

- Vite defaults to localhost:8080 for /api/ and supports server-only
  API_PROXY_TARGET. No fixed remote proxy remains. Port 5173 is strict.
- Windows build.ps1 and Unix build scripts run locked frontend installation,
  11 frontend tests, lint and type-checked build, then backend clean package with
  unit tests. Combined output is target/package. Shell scripts invoke bash/sh
  explicitly rather than relying on executable bits.
- Added optional Maven frontend resources and sevote.build-directory. Builds
  read the current dist directly; private YAML and generated source static files
  are excluded from base resources. API-only builds remain supported.
- Docker uses Node 24.20.0, Maven/Java 25 and Java 25 JRE, with checks enabled.
  It packages the combined JAR, defaults to read-only external
  /config/application.yaml and binds to 0.0.0.0:8080 inside the container.
  Private YAML/.env/host build outputs/stale source static assets stay out of the
  Docker build context.
- Only actual SPA routes forward to index.html. Missing assets/unknown APIs
  retain errors; API authentication remains enforced.
- Push scripts now build from the repository root and require explicit
  IMAGE_REPOSITORY. They were syntax-checked, never executed or published.
- Technical development/API/schema guides now describe the completed canonical
  paths and packaging. Full TA procedure revision remains T14.

## Verification

| Check | Result |
| --- | --- |
| Windows complete build.ps1 | PASS: npm ci, 11 frontend tests, lint, TypeScript/Vite build, 131 backend unit cases, combined JAR |
| Full backend PostgreSQL verify | PASS: 131 unit + 176 integration cases; zero failures/errors/skips |
| Docker image build | PASS: se-vote:t13; frontend checks and 131 Linux backend unit cases |
| Shell portability | PASS: bash syntax for all scripts and sh syntax for LF wrapper in the supported Maven image |
| Combined host and image JAR inspection | Current static/index.html and public example present; private application.yaml and obsolete compiled layers/math dependency absent |
| Container startup | PASS: fresh PostgreSQL schema validation, external read-only synthetic config, mapped port 18093→8080 |
| Packaged HTTP routes | /, /form, /form/, /user/password/change, /user/password/reset return SPA HTML; current asset returns 200; unknown authenticated API returns localized JSON 404 |
| Packaged actual browser | Direct /form/ loads sign-in; fictional login loads week-1 roll call; comment submission succeeds; full page reload restores server result; logout works |
| Persistence proof | Browser comment found only in task database's compact submission row |
| Container host output | Real submissions export returns 201 and parses on the host with expected null choices/comment |
| Dev proxy | Task-owned Vite /api/info routes reach the configured localhost image, verified by unique synthetic TA email and integer week |
| Static scan | No live old layers, GradeHelper, counter eligibility, z-score implementation, score-record persistence or remote address; old-name source matches are negative API regression assertions only |
| Private configuration | All original application.yaml SHA-256 checksums unchanged |
| Scope/whitespace | README/manual, authoritative specifications, schema/example config unchanged; git diff --check passed |

The unit count changed from 134 to 131 because two obsolete adapter-boundary
cases and two legacy-clock caller cases were removed, with one canonical
clock/controller case added. Canonical grading/reference, account, attendance,
ballot, export, API and schema coverage remains. No tests were weakened to retain
an obsolete path.

Existing AuthContext fast-refresh and bundle-size advisories remain. The locked
ESLint installation emits its upstream deprecation notice; existing security/JVM
agent advisories remain. These are not build failures and no checks were skipped.

A first PowerShell Maven command was rejected before compilation because its -D
argument was unquoted; the corrected complete command passed. The first shell
wrapper check detected CRLF in the existing working checkout; normalizing to the
already-declared .gitattributes LF convention and using explicit sh passed.
There were no application test failures.

## Evidence and isolation

Development artifacts (ignored target output):

- target/t13-build-script.log
- target/t13-complete-verify.log
- target/t13-verification/{surefire-reports,failsafe-reports}
- target/t13-docker-build.log
- target/t13-image-http-results.json
- target/t13-proxy-browser-results.json
- target/t13-image-artifact-results.json
- target/t13-image-output (host-visible export/log evidence)
- target/package/SE_form_backend-0.0.1-SNAPSHOT.jar

Full verification used the real POM with
-Dsevote.build-directory=target/t13-verification and -Ppostgres-tests, plus the
three explicit test.database.* properties. PostgreSQL 14 container
se-vote-t13-db-1216 was labelled se-vote.task=T13 with no user database mounts.
The integration database was fresh t13; image verification used a separate fresh
t13_image database. All settings/credentials were synthetic.

The packaged app ran as se-vote-t13-app-1216 on the labelled dedicated Docker
network, with synthetic target/t13-image-config mounted read-only at /config
and task output mounted at /output. It verified the container CMD overrides an
external loopback bind so port publishing actually works. No private config was
loaded and the old remote proxy was never contacted.

After verification the temporary browser tab was closed, owned Vite process
stopped after command-line ownership checks, and labelled app/database containers,
database anonymous volume and dedicated network removed. The local image and
combined JAR remain available for review. No deployment or registry push occurred.

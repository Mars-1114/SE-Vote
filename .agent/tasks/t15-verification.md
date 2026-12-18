# T15 release acceptance — 2026-12-17

**Result: PASS under the confirmed requirements and procedural assumptions.**
T01–T15 are complete. No release-blocking application defect was found and no
application code change was required. This is local acceptance, not a production
deployment.

Machine-readable results: [t15-acceptance-results.json](t15-acceptance-results.json).
Staged runtime assertions: [t15-acceptance.ps1](t15-acceptance.ps1).

## Build and regression results

| Check | Observed result |
| --- | --- |
| Supported Windows build script | PASS: locked npm install, 11 frontend tests, lint, TypeScript/Vite build, backend test/package |
| Backend unit suite | 131 passed; no failures, errors or skips |
| PostgreSQL integration suite | 176 passed; no failures, errors or skips |
| Docker image build | PASS: local se-vote:t15 using the supported Node/Java stages |
| Original Python reference regeneration | 20 cohorts / 1,253 reviewer results; identical to the stored oracle |
| Java versus Python | Same grades; maximum absolute support error 1.1102230246251565e-16, below 1e-12 tolerance |
| Packaged runtime | 737 traced scripted API requests, 3 browser submissions and 35 parsed CSV exports passed |
| Private configuration | All original application.yaml SHA-256 values unchanged |
| Scope and whitespace | Application/manual/specification/build files unchanged; git diff --check passed |

Java 25.0.5, Node 24.20.0, PowerShell 7.7.0, Python 3.14.7, PostgreSQL 14 and
Docker Engine 29.7.2 were used. The source commit and Windows/container JAR SHA-256
values are recorded in the JSON result. Build advisories remain the existing
AuthContext fast-refresh warning, bundle-size advisory, locked ESLint
deprecation notice and Java/Mockito notices. No check was skipped or dependency
upgraded.

The reference file was the user's unchanged
C:/Users/Mars/Desktop/軟工助教/outlier detection/revised_result/revised_support.py.
Its SHA-256 matched the existing oracle before execution; regeneration wrote
only task output and did not modify the reference or committed oracle.
Exact threshold boundaries, one-pass peer behavior, custom configuration,
precision and the rare final-grade-100 ballot that the old z-score filter would
have rejected are covered by the passing calculator/integration suites.

## Requirements matrix

| Requirement | Evidence / observed result | Result |
| --- | --- | --- |
| Seven tables and composite week keys; no L/counter/score rows | Fresh schema/repository suite plus final runtime metadata: exactly seven tables, no obsolete columns | PASS |
| Roster, automatic Reviewer and hashed credentials | Account suite and executed TA import/change/reset/profile examples; 64 Reviewers retained through disqualification | PASS |
| Same-week participation and four-person maximum | Runtime absent presenters omitted from context; fifth registration rejected 409 without changing four-person schedule | PASS |
| One best and different worst; B implicit | Packaged three/four-presenter UI, disabled duplicate choice, missing-selection message and API 422; implicit B summary | PASS |
| Roll-call null choices and optional comment | Actual browser week-3 submission, persisted compact row, CSV with empty choices and no fabricated votes | PASS |
| Repeat-safe attendance and qualification | Initial manual replay plus subsequent roll-call; repeat conclude adds no duplicate absence, second absence gives immediate 0, old token denied 403 | PASS |
| Reviewer 0 / NULL / 75 / 60 / 100 | Real workflow: support 60, override 100, first absence 75, second absence 0 and same-week leave NULL; direct outcomes excluded before support | PASS |
| Python parity, threshold and no stored L | Regenerated unchanged reference, all 20 Java parity cohorts and schema inspection | PASS |
| Final grade=100 population; no old z-score | Rare reversed ballot changes presenter grades after override to 99.50819672131148 / 70.49180327868852 / 85; old layers absent from source/image | PASS |
| Common shift and configurable target | 63 balanced ballots give raw 85/85/85, final 90/90/90; target 92 gives 92/92/92 after repeated presenter-only recalculation, with unchanged reviewer results | PASS |
| UTC+8 independent of host/container zone | Container TZ America/New_York reports EST -0500; API, browser and CSV retain +08:00; date/year boundaries also pass unit checks | PASS |
| No class protects reviewers | Week 4 all scheduled presenters absent: no reviewer grades or absences, presenters 0/NULL/0; week 7 empty schedule creates no results | PASS |
| Safe host-accessible error logs and rollback | Actual container grading fault returns sanitized 500; absence and both grade groups roll back; one primary event includes week/operation/SQL state; host file survives container removal | PASS |
| Traditional Chinese/Taiwan UI and responsive layout | Packaged sign-in, voting, roll call, no class, errors, mobile summary, saved results and logout inspected; zh-Hant-TW HTML | PASS |
| CSV schema, sorting, quoting, NULL and precision | Export suite plus 35 runtime files parsed and compared with API grades; multiline Chinese/quotes, headers, CRLF, no BOM, UTC+8, empty NULL fields and raw votes checked | PASS |
| Revised TA procedure and annual empty-target model | README examples executed from a fresh target, then subsequent weeks; no regrade after override; final earlier-week snapshots unchanged; fresh-schema guard suite passes | PASS |

## Integrated timeline

The packaged container started against an empty t15_release database. The
[TA example workflow](../../docs/examples/verify-ta-examples.ps1) imported
64 fictional reviewers (115502001–115502064) and four in-service presenters
(115552001–115552004). A fifth in-service fixture, 115552005, was created only
to prove registration rejection and never scheduled.

To exercise successive academic weeks without changing the host clock, the
test restarted only the synthetic container configuration with semester start
dates selecting current weeks 2–7. Its signing key stayed stable. This is
calendar simulation, not a claim that real weeks elapsed or that an API deadline
is enforced. Real TAs must follow the manual's submission and same-week leave
procedure.

| Week | Scenario and observed result |
| --- | --- |
| 1 | Fixture history replay: roll call; reviewers 63/64 receive their first unexcused absence |
| 2 | 61 eligible voters, three participating presenters and one approved-leave presenter; reviewer 62 gets first-absence 75, 63/64 initially get second-absence 0; current-week leave restores reviewer 63 to qualified/NULL; reversed voter 61 gets support 60 then eligible override 100 |
| 3 | Browser plus API roll-call submissions from 62 attendees; reviewer 62's next absence immediately gives 0; a JWT issued before conclusion cannot submit afterward; current-week approved leave restores qualification/NULL; presenter outcomes 100/0/NULL |
| 4 | All three scheduled presenters absent, one with approved leave; no reviewer absence/result rows, presenter outcomes 0/NULL/0 |
| 5 | 63 eligible balanced ballots produce raw 85 for all three presenters and shared +5 adjustment to 90; configured target 92 recomputes +7 from original ballots, not from prior adjusted grades |
| 6 | Four-presenter voting; actual mobile/desktop browser ballot plus 62 API ballots; runtime grading failure/rollback, then clean retry with expected 100/70/85/85 |
| 7 | No presenters scheduled; no reviewer/presenter results or reviewer absences, header-only exports |

No full reviewer conclusion was run after week 2's override. Week-2 reviewer
support/grade and presenter snapshots remained identical through the end of the
later-week walkthrough. All 64 Reviewer records remained present; disqualification
never deleted an account.

The 737 request count covers the recorded API scripts (241 initial manual
requests plus 496 staged requests). It excludes additional browser context/login
reads and standalone route/artifact checks. Three real browser submissions were
performed before their weeks were graded.

## Packaged browser and API observations

- Direct SPA route loading reaches sign-in; real fictional login reaches the
  authoritative week/context on the same container origin.
- Roll call has no voting selectors, retains the comment and saves null choices.
- Switching to a no-class week hides submission controls and prior-week choices.
- Three/four-presenter voting uses only best/worst radio groups and inferred B.
- At 390×844, the mobile summary drawer opens/closes and top controls are usable.
  Missing choices show a localized message; a selected best is disabled as worst.
- A multiline draft survives a full reload. Actual submission returns success
  and a server +08:00 timestamp; full reload restores the saved server result.
- At 1280×900, the desktop result/summary is readable. Logout returns to sign-in;
  the temporary viewport override was reset and test tab closed.
- All supported SPA paths return HTML; the compiled asset returns 200. Unknown
  authenticated APIs and missing assets return 404 rather than SPA HTML.
- Anonymous admin-data access returns 401, reviewer admin access and admin
  submission return 403, duplicate best/worst returns 422, readonly profile
  qualification edit returns 400, and the fifth presenter returns 409.
- The actual container JAR contains frontend resources and public example
  configuration, without private application.yaml, obsolete storage layers,
  GradeHelper or commons-math3. Live source scan finds no old counter/z-score/
  score-record path or fixed remote proxy.

## Packaged operational failure

A temporary trigger in the owned disposable database rejected week-6 presenter 3
during conclusion with a unique fake secret marker. The API returned
INTERNAL_ERROR without SQL text, marker or stack trace. Follow-up reads showed
zero week-6 reviewer grades, presenter grades and new absences: the entire
attendance/grading transaction rolled back.

The host-mounted log contained exactly one primary conclude failure event with
UTC+8, operation=conclude, week=6, code=INTERNAL_ERROR, safe cause/stack and
sqlState=P0001. It omitted the marker, admin password/token and raw comments.
The trigger/function were removed immediately; recovery conclusion succeeded
and subsequent exports matched the persisted results. Final metadata confirms
no test trigger remained.

The image used a read-only synthetic /config mount and a host /output mount.
Logs and exports remained accessible after requests and after container removal.
No real configuration or user database was loaded.

## Commands and retained evidence

From the repository root:

    & ./apps/scripts/build.ps1
    docker build --progress=plain -t se-vote:t15 -f Dockerfile .

From apps/SE-form-backend, using the disposable database's generated port:

    .\mvnw.cmd --batch-mode --no-transfer-progress '-Dsevote.build-directory=target/t15-verification' -Ppostgres-tests '-Dtest.database.url=jdbc:postgresql://127.0.0.1:<port>/t15_tests' '-Dtest.database.username=t15' '-Dtest.database.password=<synthetic-password>' clean verify

Python regeneration used src/test/reference/generate_reviewer_support.py with
explicit --reference and --output under target. Runtime used the README helper,
initial Voting example and the committed staged acceptance script. Browser steps
were performed against http://localhost:18095, not the retired remote proxy.

Ignored evidence under apps/SE-form-backend/target:

- t15-build.log, t15-complete-verify.log and t15-docker-build.log
- t15-verification/surefire-reports and failsafe-reports
- t15-python-reference.json and t15-python-parity.json
- t15-acceptance-summary.json and t15-image.jar
- t15-runtime/output/verified-examples.json and per-phase JSON traces
- t15-runtime/output/schema-final.json and packaged-http-artifacts.json
- t15-runtime/output/logs/se-vote.log and grades/forms/records CSV directories

The local image se-vote:t15 and combined Windows JAR remain available for review.
Temporary test containers, database anonymous volume and dedicated network were
removed after ownership-label checks; output bind mounts were retained.
Private YAML and the original Python reference were checksum-verified unchanged.

## Practical limits and remaining findings

There are no unresolved release-blocking findings within the confirmed scope.
The existing sufficient-reviewer/presenter assumptions and TA-enforced workflow
order/deadlines still apply; this acceptance does not introduce a session state
machine, late-appeal policy, historical migration or semester-average calculation.
Negative API cases and the injected failure were expected rejection tests, not
fallback grades. Production credentials, shared databases, live deployment,
registry publication and production-host capacity were not exercised.

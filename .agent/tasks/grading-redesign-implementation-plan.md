# Grading redesign: implementation plan and ordered tasks

Status: planning only; no application changes authorized by this document.

Prepared against the working tree on 2026-12-08. Existing edits to `.gitignore` and the grading documents are user changes and must be preserved.

## 1. Requirements and boundaries

Authoritative repository sources:

- `docs/model/table-desc.md`: entities, keys, attendance, qualification, and TA workflow.
- `docs/grading/reviewer-grading.md`: reviewer support formula and weekly 60/100 result.
- `docs/grading/presenter-grading.md`: filtered weighted average and weekly adjustment.

Confirmed conversation decisions supplement those documents:

1. The database is empty and resets annually. Build a fresh schema; no historical transformation, backfill, or old-client compatibility project is required.
2. A voting ballot selects exactly one best and one different worst presenter. Every other participating presenter implicitly receives B. Only participating presenters for the same week are selectable.
3. Determine participation from scheduled presenters minus same-week `Absence` records, regardless of leave approval. Zero participating presenters means no class and no reviewer absence detection or reviewer grading; one means roll call; two to four means voting. Registration enforces the maximum of four. TAs record presenter absences through APIs before reviewers submit.
4. Use UTC+08:00 consistently. TAs follow the revised manual; do not add a persisted session state machine, approval gate, or session-status table.
5. Determine reviewer attendance before calculating grades. Insert a missing absence once per student/week; an existing approved leave must never be reset by repeated attendance detection.
6. Count unexcused absences through the graded week. The second absence disqualifies immediately. Keep the student and reviewer records; update qualification instead of deleting students.
7. Reviewer grade precedence: disqualified = 0; otherwise approved leave = NULL; otherwise absent this week = 75; otherwise attending in roll call = 100; otherwise support formula. Leave approval can restore qualification when the count falls below two. No appeals after the week has passed.
8. Support uses eligible, present reviewers, with leave-one-reviewer-out peer distributions. Use t = 0.25, zero entropy terms = 0, and beta A = beta C = 0.5 when peer A+C probability is zero. Run one pass; do not recompute support after detecting outliers. Unrounded L <= 0.3815 gives 60; otherwise 100. Store supportA/supportC, not L. Non-calculated supports remain NULL.
9. Presenter grades use ballots whose final weekly reviewer grade equals 100, including TA overrides. No previous z-score filter remains in either grading path. Map A/B/C to 100/85/70 by default, then apply one common shift: delta = max(0, T - max(raw presenter scores)), with default T = 90. Configuration must satisfy 100 >= f(A) > f(B) > f(C) >= 0 and f(A) > T > f(B).
10. Presenter approved leave = NULL; unexcused absence = 0; a participating presenter in roll call = 100. These direct grades are outside the voting adjustment group.
11. A TA reviewer override to 100 changes ballot inclusion and triggers recalculation of the entire participating presenter group from original ballots, including the common adjustment.
12. Assume more than 50 eligible participating reviewers and at least one surviving ballot under the agreed 2–4-presenter conditions. Do not invent a fallback grade or extra attendance policy for conditions outside these assumptions.

Out of scope: final semester attendance averages, an admin dashboard, historical data migration, new late-submission/appeal policies, and proving the threshold experiment's research claims. Existing account pages and the 200-character optional comment remain unless a requirement says otherwise.

## 2. Inspection findings and affected implementation

Paths below are relative to the repository. Backend Java paths share `apps/SE-form-backend/src/main/java/com/isslab/se_form_backend/`.

| Existing implementation inspected | Difference from required behavior |
| --- | --- |
| `entity/StudentEntity.java`, `repository/StudentRepository.java` | Student contains password and `classSkipped`; repository declares a Long identifier although the student key is String. New Student has neither password nor absence counter. |
| `entity/PresenterGradeEntity.java`, `repository/PresenterRepository.java`, `service/impl/PresenterService.java` | Schedule, grade, and participation are combined in one generated-ID record; week is String and grade is primitive double. Requirements separate Presenter and nullable PresenterGrade, both keyed by presenter/week. |
| `entity/ReviewerGradeEntity.java`, `entity/id/ReviewerGradeEntityId.java`, `repository/ReviewerRepository.java`, `service/impl/ReviewerService.java` | Reviewer grades are keyed by reviewer/presenter/week; Reviewer identity/qualification is absent. Reads and exports return a list of presenter-related grades. |
| `entity/FormSubmissionEntity.java`, `entity/FormScoreRecordEntity.java`, submission/score repositories and services | Submission has generated ID and String timestamp; individual A/B/C rows live separately. Requirements use a reviewer/week ballot with best/worst IDs and a timestamp. Existing submissions update on repeat submission. |
| `service/AbstractGradeService.java`, `service/impl/GradeService.java`, `GradeHelper.java` | Shared mutable maps, z-score detection and a second pass couple reviewer and presenter calculation. Weekly saves still produce per-presenter reviewer grades. Replace this computation rather than layering the new filter on it. |
| `service/impl/FormProcessingService.java`, `StudentService.java` | Participation check increments a mutable counter on every invocation; eligibility operation deletes daytime students after two absences. No Absence table or leave workflow exists. |
| `security/service/StudentUserDetailsService.java`, `service/impl/PasswordService.java`, `controller/AuthController.java` | Credentials are read from Student; in-service users are already barred from reviewer login. Move credentials to Reviewer while preserving separate configured admin authentication. `/auth/me` assumes every principal is a Student, including admin. |
| Controllers: `GradeController`, `FormProcessingController`, `PresenterController`, `StudentController`, `FormScoreRecordController` | Existing routes expose single-presenter calculation, raw score-record changes, arbitrary grade changes, participation mutation through GET, and destructive eligibility. There are no leave approval APIs. Contracts must be reconciled with the new weekly workflow. |
| `helper/CsvReader.java`, `CsvWriter.java`, `service/impl/ExportService.java` | Roster import embeds password/counter initialization; reviewer grade export splits by presenter; submissions lack best/worst fields; CSV comments are concatenated without escaping and grades use one decimal. |
| `config/SeFormBackendConfig.java`, abstract role services, `service/impl/mock/*`, CSV importers | Explicit bean wiring and multiple role abstractions retain old entities and algorithms. Adapt callers as increments land; retire obsolete wiring and helpers after replacement paths exist. |
| `apps/react-app/src/components/form/{FormPage,Score,Rule,Info,InfoMobile,ScoreSummary}.tsx`, `hook/usePresenters.ts`, `types/presenter.ts` | UI assigns A/B/C to every presenter, allows multiple extremes for larger lists, filters `participate` client-side, and sends a scores array plus browser-local formatted time. No roll-call/no-class rendering. Draft storage keys are not scoped to reviewer/week. |
| `apps/react-app/src/context/AuthContext.tsx`, account components | AuthContext declares `login` but provides `setToken`/`setName`; sign-in consumes the latter. This is a source-level type mismatch, not a verified build result. |
| `application-example.yaml`, `PresenterService.getCurrentWeek()`, frontend Axios/Vite config | Example lacks semester date, score map, TA email, and new grading parameters. Week calculation uses host-default LocalDate; submission time comes from the browser. Dev proxy points at a fixed remote server. |
| `pom.xml`, frontend `package.json`, `Dockerfile`, scripts, middleware Compose | Checkout now targets Java 25/Spring Boot 3.5.16 and Vite 8.3.7, not the versions discussed earlier. Docker uses Java 25 but Node 20; establish a supported exact Node version from the installed dependency metadata. Docker/scripts bypass TypeScript checks and skip backend tests. Compose exposes PostgreSQL on host 5433, while the example assumes 5432. |
| `src/test/.../GradeServiceTest.java`, `GradeHelperTest.java` | Both test classes are commented out; existing CSV fixtures describe the old grading model. No frontend test script exists. |
| `README.md` | TA runbook performs attendance after grading, describes eligibility deletion, per-presenter reviewer grades, and old request payloads. Replace those steps and examples. |
| `apps/mock-server/server.js` | Mock routes/payloads do not match even the existing presenter endpoint. Either update it with the new contract or clearly retire it from the supported development procedure. |

Inspection was read-only. No build, test, dependency installation, database creation, or schema reset was run while preparing this plan.

## 3. Remaining contradictions and decisions

Do not silently resolve the following by adding new grading policy. T01 records the resolution; unaffected foundational work can proceed without blocking on unrelated items.

| ID | Evidence and issue | Required resolution / affected work |
| --- | --- | --- |
| C1 | Presenter section 3 says all raw scores are below 90, but its equation uses configurable T. Its notice also refers to comparing reviewer L, which is not used by presenter adjustment. | Confirmed configurable target takes precedence: document the trigger as max(raw scores) < T, default 90. Correct the copied precision notice. Presenter rounding/storage/export precision is still unspecified; decide before introducing quantization (T08/T12). |
| C2 | The workflow permits a comment-based override to 100 without restricting the original grade, while other confirmed rules assign disqualified reviewers 0 and approved leaves NULL. | Specify whether override is only for present support-flagged reviewers, or can override direct attendance/disqualification results. Also specify behavior if no valid ballot exists. Do not fabricate a ballot or broaden override precedence (T09/T10). |
| C3 | There is no override marker in the schema; reviewer formula recomputation would overwrite a manual 100. The manual lifecycle is assumed, but behavior on a repeated full conclude after override is unspecified. | Decide whether manual procedure forbids that sequence or overrides must persist through regrading. Do not add an override column/table without agreement (T09/T14). Presenter-only recalculation must always preserve final reviewer grades. |
| C4 | Leave approval updates qualification and the reviewer's grade, but the documents do not specify undoing a valid same-week submission if such a reviewer is later marked on leave. That would affect the support peer population. | Either make this an excluded sequence in the manual, or define the same-week recalculation scope. Late appeals remain out of scope; do not introduce multiweek appeal handling (T09/T14). |
| C5 | Zero participating presenters means no class; confirmed decisions skip reviewer attendance and grading. With scheduled presenters all absent, the workflow separately assigns absent-presenter 0/NULL. | Clarify whether those scheduled presenter direct grades are still recorded for a cancelled week. No-class must never mark reviewers absent regardless of this answer (T09). |

Technical contract choices to document, not new grading policies: route names, obsolete route disposition, integer week serialization, UTF-8 CSV headers/NULL representation, and final decimal display precision. Retain current valid-submission replacement behavior unless the contract decision changes it. No new session states or automatic closing scheduler are needed.

## 4. Target implementation structure and execution order

Use the existing Spring Boot/React architecture. Separate deterministic reviewer and presenter calculators from persistence and from a weekly workflow service. Compute request-local values; do not keep per-week grade maps in singleton fields. Reconstruct A/B/C from the compact ballot and a common participating-presenter list; do not store derived L or recreate the legacy score-record table.

Normal execution: roster/schedule setup -> presenter absence recording -> mode/context lookup -> reviewer submission -> conclude: absence detection and qualification -> reviewer direct grades/support -> presenter direct grades/weighted averages/shift -> optional override and presenter-only recalculation -> exports. Same-week leave approval follows the documented grade precedence and the resolution of C4.

Each increment below is a review boundary. Intermediate commits must compile with focused adapters where required; they are not independent production releases. Retire replaced code only after callers move. Exact API paths are finalized in T01/T10, not implied requirements.

| Increment | Ordered tasks | Review outcome |
| --- | --- | --- |
| A: contract and runtime foundation | T01, T02 | Requirements decisions and coherent configuration/time contract |
| B: fresh model and identity | T03, T04 | Required schema, roster import, reviewer credentials |
| C: class context and attendance | T05, T06 | Valid compact ballots, modes, repeat-safe absence/qualification |
| D: independent grading formulas | T07, T08 | Formula parity and presenter adjustment without z-scores |
| E: weekly administration | T09, T10 | Ordered workflow, leave/override handling, usable admin APIs |
| F: student form | T11 | Best/worst voting and comment-only roll call |
| G: exports and old-path removal | T12, T13 | New weekly exports and one authoritative calculation path |
| H: operating procedure and release evidence | T14, T15 | Revised manual and verified fresh-system walkthrough |

## 5. Ordered task list

### T01 — Reconcile specification and freeze contracts

- **Scope:** Resolve C1–C5 with the user where necessary; record answers in the requirements/manual drafts. Map existing endpoints to retained, replaced, or removed endpoints; define integer weeks, nullable grades, ballot/mode/qualification context, and CSV contracts. State which contracts are technical proposals. Preserve manual procedure assumptions.
- **Dependencies:** None; inspection above is complete.
- **Acceptance criteria:** No unresolved grading precedence is implemented by inference. Voting, roll call, no class, leave, second absence, and override are each represented in a decision table. Dependent tasks explicitly identify any still-pending decision. No historical compatibility requirement is added.
- **Verification:** Document review tracing each decision to one of the three source documents or a confirmed user answer; inspect request/response examples for NULL versus 0 and same-week scoping. No application test required.

### T02 — Establish grading configuration, UTC+8 clock, and build baseline

- **Scope:** Define validated settings for t (default 0.25, range 0–1), reviewer threshold 0.3815, A/B/C map, and presenter target T = 90. The support threshold is the agreed policy value; exposing it as editable is not required. Complete `application-example.yaml` with semester start, TA email, DB/output settings. Use an explicit fixed UTC+08:00 clock for current week, submission timestamps, and export filenames. Align Node/build scripts/Docker with actual manifests and use the normal type-checked frontend build. Document host DB port 5433 for bundled Compose; do not edit private local credentials.
- **Dependencies:** T01 for configuration naming and precision contract; formula defaults are already settled.
- **Acceptance criteria:** Mapping and target constraints from the presenter document are validated; UTC+8 behavior does not depend on host/browser timezone. A documented fresh configuration starts the app. Java 25 is preserved unless an actual build blocker justifies a separate change. Build checks cannot silently bypass TypeScript. No dependency upgrade project is introduced.
- **Verification:** Focused config validation cases for defaults and invalid t/map/T; clock tests across UTC+8 midnight and semester week boundaries. Compile/package with the declared toolchain; check exact Node engine requirements from dependency metadata. Record pre-existing unrelated failures rather than claiming they are caused by this redesign.

### T03 — Implement the seven-table fresh schema and repository identities

- **Scope:** Map Student, Presenter, Reviewer, PresenterGrade, ReviewerGrade, FormSubmission, and Absence exactly to the model. Add composite keys for presenter/week, reviewer/week and student/week; correct String student repository IDs. Use integer weeks, nullable Double grades/support, compact best/worst choices, and timestamp mapping with the agreed UTC+8 contract. Add documented FKs and ballot integrity constraints. Adapt DTO callers and bean wiring enough to compile; remove Student password/counter dependencies as their callers move in T04/T06. Establish a repeatable fresh-schema creation procedure.
- **Dependencies:** T01, T02.
- **Acceptance criteria:** Fresh PostgreSQL schema matches specified keys/FKs; repeated IDs in different weeks are allowed, duplicates within a key are not. NULL grades round-trip without becoming 0. Required role data is separated from Student. No L column or data migration/backfill is added. Old physical tables are not assumed to be transformed by `ddl-auto: update`; any reset procedure targets only the explicitly selected empty development database.
- **Verification:** PostgreSQL repository/schema integration tests for composite identity, FK rejection, same-week best/worst references, nullable values and classType mapping (false=in-service, true=daytime). Inspect generated DDL or schema metadata. No reset against a shared/nonempty database.

### T04 — Adapt roster initialization, reviewer credentials, and account APIs

- **Scope:** Update StudentService, CsvReader, authentication user lookup, PasswordService, DTOs and wiring. Import/create Reviewer rows only for daytime students, initialize qualification true and a hash of `000000`; read/change/reset reviewer hashes there. Preserve configured admin login and in-service exclusion from reviewer login. Adapt `/auth/me` so admin API use does not require a fictitious Student. Remove raw-password logging in the touched password flow.
- **Dependencies:** T03.
- **Acceptance criteria:** Imported students map to the documented classType; reviewer creation/password hashing is consistent between single and CSV import. Password change/reset preserves eligibility and profile data. Import/response contracts do not expose hashes. Existing tokens do not bypass qualification checks at voting submission (T05).
- **Verification:** Import tests for both roles, UTF-8 names, malformed CSV and duplicate handling per the agreed contract; authentication integration checks for reviewer/admin/in-service, password change and default reset. Confirm admin operations work without an admin Student row.

### T05 — Provide weekly context and validated best/worst submission

- **Scope:** Replace generated-form/score-row persistence with compact weekly ballots. Derive mode and ordered participating presenters from same-week schedule minus Absence. Expose context containing integer week, mode, presenters and reviewer qualification for the UI. Bind reviewer identity to JWT, use UTC+8 timestamp handling, and preserve valid weekly resubmission as a replacement. Voting requires two distinct current participating IDs; roll call stores null choices and permits a comment-only submission. No-class accepts no ballot. Preserve the current optional comment limit unless revised in T01.
- **Dependencies:** T02–T04; route contract from T01. Absence records can be supplied through repositories until T06 lands.
- **Acceptance criteria:** Server enforces all ballot rules even if UI validation is bypassed. Ineligible/non-reviewer principals cannot cast ballots, including with previously issued tokens. Implicit B reconstruction covers exactly the same presenter set for all ballots. No client-supplied identity is trusted; no cross-week/absent presenter can be selected. Repeated valid submission yields one row with updated choices/comment.
- **Verification:** Service/API tests for two-, three- and four-presenter ballots, same best/worst, missing/unknown/absent/cross-week choice, unauthorized user, null roll-call choices, no class, comment length, integer week and UTC+8 timestamp. Verify failure leaves no partial submission rows.

### T06 — Implement Absence ledger, presenter absence API service, and qualification

- **Scope:** Add repeat-safe presenter absence recording and reviewer absence detection from roster versus submissions. Scope every join to student and week. Insert missing Absence records with leave=false, preserving existing rows. Count unexcused records through the graded week and update qualification; replace counter/deletion eligibility behavior. Add the service operation for leave approval and recounting, leaving grade cascades to T09.
- **Dependencies:** T03–T05.
- **Acceptance criteria:** Attendance runs before grades. First current unexcused absence qualifies for 75; second immediately disqualifies. Past absence alone does not classify a present reviewer as absent. Repeats create neither extra records nor counters and never revoke leave. No-class does not record reviewer absences. Students remain in the roster. Approved presenter leave still removes that presenter from voting participation.
- **Verification:** Repository-backed tests for repeat attendance calls, approved leave preservation, old/future absence records, first/second absence, leave restoring qualification, same student in multiple weeks, presenter absence changing mode, and cancelled-class reviewer protection. Exercise concurrent duplicate insertion against the composite unique key.

### T07 — Implement deterministic reviewer support calculation

- **Scope:** Implement the documented weights/entropy/leave-one-out calculation as a pure calculator over eligible present ballots. Derive A/C from chosen IDs and B for others; retain all those eligible ballots for the single support pass. Return supportA/supportC and the weekly grade without persisting L. Remove old z-score computation from this path; orchestration handles absence/direct grades separately.
- **Dependencies:** T01/T02 for formula contract/settings; T05 for ballot representation. Can be developed independently of T06's persistence work.
- **Acceptance criteria:** Matches `revised_support.py` at t=0.25; natural log normalization or equivalent is correct; zero terms skipped, zero A+C uses beta=0.5, clamps retained. Exclude own ballot from probabilities and weights. Unrounded L <= 0.3815 gives 60, including equality; above gives 100. No iterative outlier removal.
- **Verification:** Focused numerical unit tests for unanimous/mixed peers, all-B peer fallback, reviewer exclusion, symmetry, one-pass behavior and threshold below/equal/above. Use deterministic common ballots for 2/3/4 presenters and >50 reviewers and compare support outputs with the supplied Python reference using an explicit numerical tolerance (e.g. 1e-12 for double results). Generate expected values without changing the external reference or making it a runtime dependency. Small synthetic inputs may test calculator components without changing production assumptions.

### T08 — Implement presenter weighted average and weekly adjustment

- **Scope:** Add a pure presenter calculator over final grade-100 ballots for the week. Compute all raw scores using configured mapping, then delta=max(0,T-max(raw scores)), then adjusted scores for participating presenters only. No z-score code is called. Apply agreed output precision only after calculations; do not calculate from stored adjusted grades.
- **Dependencies:** T01/C1 and T02; ballot representation from T05 and reviewer-result contract from T07.
- **Acceptance criteria:** TA-overridden 100 ballots are included exactly as automatic 100 ballots. Other grades and NULL are excluded. Default 88/85/82 shifts to 90/87/84; max=T or max>T leaves all raw scores unchanged. Ties and gaps remain intact. No absent/leave/roll-call grade participates in max or shift. With default mapping the raw presenter mean is 85 for complete ballots. No silent fallback score is invented if required assumptions fail.
- **Verification:** Unit tests covering 2–4 presenters, default and valid custom map/T, max below/equal/above T, ties, grade-100 inclusion and exclusions, unchanged pairwise gaps, raw-mean invariant, and recomputation from ballots rather than prior grades. Demonstrate a result that would differ under legacy z-score removal to prove that filter is absent.

### T09 — Compose weekly grading, leave approval, and TA override workflows

- **Scope:** Replace shared singleton calculation state with request-local weekly processing and transactional persistence. Order attendance/qualification, direct reviewer outcomes, support grades, direct presenter outcomes, and presenter formula. Integrate same-week leave approval and reviewer override to 100; recalculate all affected presenter scores without rerunning reviewer support on the presenter-only path. Upsert grade rows rather than accumulating duplicates. Implement C2–C5 only after their resolution.
- **Dependencies:** T06–T08; C2–C5 decisions for affected branches.
- **Acceptance criteria:** Decision-table precedence in section 1 holds for both modes. Roll-call attendees get 100 and null supports/choices; disqualified reviewers remain 0. Leave is NULL only for qualified reviewers, and approved presenters are NULL. Repeating conclusion with unchanged inputs before overrides gives identical results and no duplicate absences. TA override preserves support evidence, includes an existing valid ballot and recalculates the entire presenter group/shift. Different weeks cannot share mutable calculation state. No-class follows the scoped C5 decision.
- **Verification:** PostgreSQL workflow tests for full conclude, second absence, present reviewer with one previous absence, leave restoring qualification, direct-grade precedence, roll call, no class, repeated conclude, override inclusion, unchanged support on presenter-only recalculation, and leave handling per C4. Test transaction rollback on persistence failure and independent calculations for two weeks. Test repeated conclusion after override only against the C3 decision, not an invented policy.

### T10 — Finish API contracts and retire unsafe administrative entry points

- **Scope:** Wire weekly context/submission, roster/schedule registration, presenter absence, conclude, reviewer override, leave approval, and read/export operations to the new services. Enforce registration maximum across the entire week, not just the batch size. Update GradeInput/response DTOs to reviewer/week and nullable grades. Decide old route disposition per T01: single-presenter grade calculation cannot calculate the weekly shift independently; old score-record CRUD and destructive eligibility routes must not invoke legacy behavior. Prefer mutation verbs for mutating operations. Update SecurityConfig and exception responses.
- **Dependencies:** T04–T09 and endpoint decisions in T01. T05/T06 may expose focused routes earlier as part of their increment.
- **Acceptance criteria:** Reviewer access is limited to own submission/context; administrative changes require ADMIN. Wrong-week references and malformed IDs/choices are rejected consistently. API responses distinguish grade NULL from 0 and expose qualification/mode without leaking hashes. Old routes are removed or explicitly routed to agreed new semantics, never an old algorithm. No new persisted states or invented late-appeal enforcement are introduced; manual-only restrictions are documented.
- **Verification:** Controller/security integration tests for each role and operation, spoofed reviewer IDs, stale JWT qualification, missing records, null serialization, repeated admin calls, batch+single registration exceeding four, and any retained old-route contract. Capture working example requests/responses for T14.

### T11 — Replace the student rating interface with best/worst and roll-call views

- **Scope:** Update FormPage, Score, Rule, Info/InfoMobile/ScoreSummary, presenter types/hooks and form payload. Provide exactly two distinct choices in voting mode, implicit B explanation and optional comment; omit voting entirely in roll call while keeping comment/submission; show no-class and unqualified outcomes from authoritative context. Preserve theme, account navigation and responsive layout. Scope draft data to reviewer/week/mode; avoid stale scores after logout, mode changes or errors. Fix AuthContext's declaration/provider mismatch as required for the normal build.
- **Dependencies:** T05 and finalized public contracts in T10; T02 build baseline.
- **Acceptance criteria:** For 2–4 participating presenters the user selects one best and one different worst and never rates each presenter A/B/C. Roll call submits null IDs plus optional comment. A failed context request is not displayed as a legitimate no-class result. Qualification changes or invalid choices are handled using backend errors. Old quota text and per-presenter score-array/time construction are removed. Drafts do not leak to another reviewer or week.
- **Verification:** TypeScript-checked production build and lint, noting pre-existing unrelated warnings. Focused interaction checks/tests for distinct selection, all supported counts, mobile/desktop, loading/error, no class, roll call, qualification denial, draft restoration/isolation and successful submit. There is no existing frontend test framework: select a small appropriate interaction harness only if needed, and include a browser walkthrough against the real API; do not introduce a large test platform solely for this task.

### T12 — Update weekly exports and CSV handling

- **Scope:** Change ExportService/CsvWriter to export one reviewer result per reviewer/week with grade and support fields, presenter weekly grades, and compact submission choices/comments/time. Agree the future of `/score-records/{week}` in T01: remove it, or derive explicit A/B/C rows for analysis without a legacy table. Specify headers, NULL representation and final precision; preserve UTF-8 and correctly escape commas, quotes and newlines. Preserve the existing server-output-directory delivery model unless changed explicitly.
- **Dependencies:** T01/C1, T02, T03, T09/T10 contracts.
- **Acceptance criteria:** Exported grade 0, NULL and 100 remain distinguishable; weekly reviewer grades are not split by presenter. Roll-call supports/choices are empty per the agreed NULL convention. UTC+8 timestamps and filenames agree. Re-export after an override reflects all adjusted presenter results. No hashed credentials are exported. Derived vote exports, if retained, exclude roll-call fabricated ratings.
- **Verification:** Parse exported files back with a CSV reader using Chinese text, commas, quotes and multiline comments; assert row/key counts, nullable fields, exact agreed columns, integer week and precision. Compare exports against persisted workflow fixtures before/after overrides. Test output failure reporting rather than returning success after a swallowed write error.

### T13 — Remove superseded grading/storage paths and align development tooling

- **Scope:** After callers move, remove old z-score state/GradeHelper usages, per-presenter reviewer grade APIs/models, score-record entities/repositories/importers and unused abstract/mock wiring. Adapt or retire `apps/mock-server` and old fixtures to match the supported dev flow. Keep only genuinely used dependencies. Update scripts/Docker to package the new frontend/backend through the checks established in T02; update deployment configuration references and ports.
- **Dependencies:** T04–T12 replacement paths complete.
- **Acceptance criteria:** Searches find no live classSkipped/deletion-based eligibility, legacy per-presenter reviewer result, old z-score filter or score-row persistence dependency. Remaining references are explanatory documentation only. Application context starts without obsolete/ambiguous bean wiring. Mock development, if retained, uses the real public contract. No unrequested broad dependency upgrades.
- **Verification:** Static reference scan plus backend compile/test/package and frontend build; application context smoke check with fresh PostgreSQL. Build the image using supported toolchains and external configuration. Verify that packaged app serves the SPA routes and calls its intended API; no testing against the hardcoded remote proxy.

### T14 — Revise the TA manual and runnable API examples

- **Scope:** Rewrite the affected README/runbook sections in the existing TA-oriented style. Document fresh-schema startup, Java/Node prerequisites, DB port, config including formula parameters/UTC+8, student/reviewer import/default password, schedule maximum, presenter absence before class, mode selection, submit/conclude order, repeat-safe attendance, grade precedence, leave approval deadline, override consequences, export format and annual reset procedure. Link the three authoritative specifications; remove instructions to grade before attendance or delete disqualified reviewers.
- **Dependencies:** T01 decisions and stable T10/T12/T13 contracts. Draft alongside earlier increments; finalize after endpoints work.
- **Acceptance criteria:** A TA can follow exact requests for voting, roll call and no class without reading source. C3 override/re-conclude order and C4 leave restrictions are explicit. Null leave grades are explained without implementing semester-average logic. Examples show current fields and responses, not the previous scores-array/presenter-specific reviewer grades. No reset command silently targets a shared database.
- **Verification:** Execute every documented request against a dedicated fresh local database in manual order using fictional student data. Check all examples/links and compare exported files. Have a review pass trace steps back to specifications; report discrepancies rather than creating new procedural rules.

### T15 — Perform release-level acceptance walkthrough and record evidence

- **Scope:** Exercise the integrated system and record results against the requirements matrix below. Use only synthetic reviewers and presenters. Run focused suites introduced by prior tasks plus the normal backend/frontend/package checks; avoid repeating already-passed unrelated suites without a reason.
- **Dependencies:** T01–T14 complete; all policy decisions affecting shipped behavior resolved.
- **Acceptance criteria:** All agreed modes, grades, workflow order, API permissions and exports work from an empty database. Formula parity and the absence of z-score filtering are demonstrated. No application artifacts or docs claim unperformed checks. Any unsupported assumption violation is reported as such, not given a fabricated fallback grade. No production deployment is implied.
- **Verification:** `./mvnw.cmd test` and `./mvnw.cmd package` from the backend on Windows; `npm run build` and `npm run lint` from the frontend; isolated PostgreSQL integration tests and packaged SPA smoke check. Follow T14 for a representative >50-reviewer voting week and subsequent weeks yielding first/second absence, plus roll call, no class, same-week leave, TA override and export. Record commands, toolchain versions, fixture IDs, expected/actual results and remaining issues.

## 6. Cross-increment acceptance matrix

| Requirement | Owner tasks | Evidence |
| --- | --- | --- |
| Seven tables, composite keys, integer weeks, no L/counter | T03/T13 | Fresh PostgreSQL schema metadata and repository tests |
| Roster/reviewer identity and hashed default/reset password | T04 | Import and authentication tests |
| Same-week participating presenter set; registration maximum | T05/T10 | Context and registration API checks |
| Exactly one best/worst; B inferred; roll-call null choices | T05/T11 | Backend rejection tests and UI interaction walkthrough |
| Repeated absence checks safe; qualification not deletion | T06/T09 | First/second/repeat/leave workflow tests |
| Reviewer 0 / NULL / 75 / 60 / 100 precedence | T07/T09 | Decision-table cases, exact support threshold boundary |
| Python support parity, one pass, no stored L | T07 | Common deterministic fixture outputs and schema inspection |
| Final-grade-100 ballot filter, no z-scores | T08/T09/T13 | Override/differential tests and live-call reference scan |
| Common shift, default/configured T, no shift for direct grades | T08/T09 | Numerical tests and persistence comparison |
| UTC+8 independent of host/browser timezone | T02/T05/T12 | Boundary clock tests and timestamp/CSV round trip |
| No-class reviewer protection; roll-call 100 | T06/T09/T11 | API/workflow/UI walkthrough |
| Nullable exports and correct CSV quoting | T12 | Parsed export fixtures |
| Revised TA order and annual empty-schema operation | T14/T15 | Executed runbook and packaged startup evidence |

## 7. Planning deliverable and next action

All T01–T15 tasks are pending. This file is the only artifact created by the planning request. Application code, requirements documents, configuration, database and manual remain unchanged. No tests were run for this documentation-only planning task.

Next implementation action: settle T01's remaining policy decisions, then start increment A. `.agent/` is currently ignored by Git; this plan is local unless the user later chooses to track or relocate it. Do not change `.gitignore` merely to publish this plan.

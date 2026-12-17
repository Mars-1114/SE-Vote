# Grading redesign: implementation plan and ordered tasks

Status: T01–T16 complete. Release and 200-reviewer capacity acceptance passed on 2026-12-17 on the recorded test environment; no production deployment performed.

Prepared against the working tree on 2026-12-08. Existing edits to `.gitignore` and the grading documents are user changes and must be preserved.

T01 completed on 2026-12-10: policy decisions, endpoint disposition, payload examples and CSV contracts are recorded below. At that planning checkpoint the redesigned API contracts were not yet implemented; subsequent T02–T05 work is recorded separately.

T02 implemented and verified on 2026-12-10 under the subsequent explicit implementation request. T02 changes only configuration/time integration and the checked build baseline. T03's subsequent schema work is recorded separately below; the redesigned application APIs remain future work.

T02 configuration follow-up on 2026-12-11: the example and development guide now use direct YAML values with credential placeholders instead of backend environment-variable substitution. All 17 configuration tests passed again; private `application.yaml` remains unchanged. T03 had not started at that checkpoint.

T03 implemented and verified on 2026-12-11: seven mapped tables/entities/repositories, guarded fresh DDL, PostgreSQL verification and documentation. Private configuration checksums are unchanged. T04 credentials/import workflows have not started.

## 1. Requirements and boundaries

Authoritative repository sources:

- `docs/model/table-desc.md`: entities, keys, attendance, qualification, and TA workflow.
- `docs/grading/reviewer-grading.md`: reviewer support formula and weekly 60/100 result.
- `docs/grading/presenter-grading.md`: filtered weighted average and weekly adjustment.

Confirmed conversation decisions supplement those documents:

1. The database is empty and resets annually. Build a fresh schema; no historical transformation, backfill, or old-client compatibility project is required.
2. A voting ballot selects exactly one best and one different worst presenter. Every other participating presenter implicitly receives B. Only participating presenters for the same week are selectable.
3. Determine participation from scheduled presenters minus same-week `Absence` records, regardless of leave approval. Zero participating presenters means no class and no reviewer absence detection or reviewer grading; still record 0 for scheduled presenters with unexcused absence and NULL for those with approved leave. One participating presenter means roll call; two to four means voting. Registration enforces the maximum of four. TAs record presenter absences through APIs before reviewers submit.
4. Use UTC+08:00 consistently. TAs follow the revised manual; do not add a persisted session state machine, approval gate, or session-status table.
5. Determine reviewer attendance before calculating grades. Insert a missing absence once per student/week; an existing approved leave must never be reset by repeated attendance detection.
6. Count unexcused absences through the graded week. The second absence disqualifies immediately. Keep the student and reviewer records; update qualification instead of deleting students.
7. Reviewer grade precedence: disqualified = 0; otherwise approved leave = NULL; otherwise absent this week = 75; otherwise attending in roll call = 100; otherwise support formula. Leave approval can restore qualification when the count falls below two. No appeals after the week has passed.
8. Support uses eligible, present reviewers, with leave-one-reviewer-out peer distributions. Use t = 0.25, zero entropy terms = 0, and beta A = beta C = 0.5 when peer A+C probability is zero. Run one pass; do not recompute support after detecting outliers. Unrounded L <= 0.3815 gives 60; otherwise 100. Store supportA/supportC, not L. Non-calculated supports remain NULL.
9. Presenter grades use ballots whose final weekly reviewer grade equals 100, including TA overrides. No previous z-score filter remains in either grading path. Map A/B/C to 100/85/70 by default, then apply one common shift: delta = max(0, T - max(raw presenter scores)), with default T = 90. Configuration must satisfy 100 >= f(A) > f(B) > f(C) >= 0 and f(A) > T > f(B).
10. Presenter approved leave = NULL; unexcused absence = 0; a participating presenter in roll call = 100. These direct grades are outside the voting adjustment group.
11. A TA reviewer override to 100 is permitted only for a present, qualified reviewer with a valid voting ballot and a support-formula grade of 60. It cannot override attendance-based 75, disqualification-based 0, or approved-leave NULL. The override changes ballot inclusion and triggers recalculation of the entire participating presenter group from original ballots, including the common adjustment; support evidence is preserved.
12. Assume more than 50 eligible participating reviewers and at least one surviving ballot under the agreed 2–4-presenter conditions. Do not invent a fallback grade or extra attendance policy for conditions outside these assumptions.
13. Complete full reviewer grading before TA overrides. The manual forbids repeating full reviewer grading/conclusion after an override; subsequent presenter-only recalculation preserves final reviewer grades. Do not add an override marker or persisted lifecycle state to support a prohibited sequence.
14. The manual excludes marking a reviewer absent and approving leave for a week in which they already submitted a valid ballot. Do not define ballot withdrawal or peer-population recalculation for that excluded sequence. Same-week leave approval for genuinely absent reviewers still follows the qualification and grade rules above.
15. Retain unrounded calculation precision in grade storage. Compare thresholds and calculate the presenter shift using unrounded values. Format non-NULL grades for display and export to exactly one decimal place using half-up rounding, applied once at the output boundary. Never feed formatted grades back into calculations. This grade-formatting rule does not round supportA/supportC to one decimal.

16. All website user-facing text must use Traditional Chinese with Taiwanese wording (zh-Hant-TW), including headings, navigation, buttons, form labels, validation/error messages, dialogs, tooltips, accessibility labels and UI-library defaults. Use Taiwan terms such as「軟體」「資訊」「登入」「回饋」「重設密碼」「送出」; avoid Simplified Chinese and Mainland Chinese terminology such as「軟件」「信息」「登錄」「反饋」. Set the document language to zh-Hant-TW. Proper names/acronyms (e.g. NCU, ISSLAB), A/B/C rating symbols, student data and technical API/CSV identifiers may retain their canonical form. Map API error codes to localized user-facing messages rather than rendering raw English backend messages. This rule also applies to all future/replaced components.

17. Record errors during website activities and backend workflows in persisted UTF-8 backend log files at a configurable location that administrators can inspect on their machine; document host access for both direct and container deployments. Log messages may be Chinese or English (the Traditional Chinese/Taiwan wording rule applies to the website interface). Cover account/authentication/roster, context/submission, registration/attendance/leave, conclusion/grading/overrides/recalculation and exports as implemented. Include UTC+08:00 timestamp, severity, operation/route, authenticated actor when available, applicable week/record identifiers, error code/result and diagnostic cause. Unexpected failures require safe exception/stack information, not only HTTP status; distinguish expected request rejections from system failures. Exclude passwords, hashes, bearer tokens, secret configuration and raw request bodies/comments; sanitize exception details and token-bearing URLs. Client errors stay localized/sanitized. Logging must preserve rollback and does not introduce an admin dashboard, database log table or workflow state.

18. Support a class of up to 200 reviewers, including 200 concurrently active reviewer sessions and a synchronized submission burst. Verify responsiveness, successful saves, grading/export correctness and recovery under that load in T16. This capacity requirement does not change the >50 eligible-reviewer formula assumption or any attendance/grading policy. T15's sequential API walkthrough is not evidence of 200-reviewer concurrency.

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

## 3. T01 decisions and API/CSV contracts

C1–C5 are resolved by the user's confirmation on 2026-12-10. These decisions supplement the source documents until the corresponding specification/manual wording is updated. No policy clarification remains open in this list.

| ID | Original issue | Confirmed resolution / affected work |
| --- | --- | --- |
| C1 — resolved | The target wording and precision notice were inconsistent; storage/output precision was unspecified. | The latest presenter document now uses configurable T and unrounded comparisons. Default T remains 90. Store unrounded grades; display/export non-NULL grades to one decimal using half-up rounding, without double rounding. Keep supports at calculation precision (T02/T08/T11/T12). |
| C2 — resolved | The comment-based override did not identify eligible original grades or require a ballot. | Override only present, qualified reviewers with a valid voting ballot and a support-based grade of 60. Set that grade to 100 and recalculate all participating presenter grades. Attendance 75, disqualification 0, approved-leave NULL and missing-ballot cases are ineligible (T09/T10/T14). |
| C3 — resolved | Repeating full grading could overwrite an override, and there is no override marker. | Manual procedure requires full grading before overrides and forbids repeating full reviewer grading/conclusion afterward. Presenter-only recalculation preserves final reviewer grades. No override column/table or lifecycle state is added (T09/T14). |
| C4 — resolved | Approving leave after a valid submission would change the support peer population. | Exclude marking a valid-ballot submitter absent and approving leave for that same week from the manual procedure. No ballot-withdrawal or peer-recalculation policy is added for this unsupported sequence. Genuine absence/leave corrections remain supported within the week (T09/T14). |
| C5 — resolved | All scheduled presenters could be absent even though no class means no reviewer attendance or grading. | Still record scheduled presenter grades: unexcused absence = 0, approved leave = NULL. Do not create reviewer absence or grade rows for that cancelled class. With no scheduled presenters there are no presenter grade rows to create (T09/T14). |

Sections 3.1–3.9 complete the technical contract draft requested for T01. Route naming, HTTP status codes, output schemas and CSV syntax below are technical design choices; C1–C5 and section 1 remain the grading requirements. Retain current valid-submission replacement behavior. There is no old-client compatibility layer, new session state or automatic closing scheduler. Applying this plan to source code and updating the final TA manual remain later tasks.

### Confirmed grading decision table

Apply the no-class branch first. For a class that takes place, reviewer rows below are evaluated in order.

| Case | Reviewer result | Presenter result / override consequence |
| --- | --- | --- |
| No participating presenters | No reviewer absence detection or grade rows | Scheduled absent presenters: 0 unexcused, NULL approved leave |
| Reviewer disqualified through this week, including the second unexcused absence | 0; supports NULL | No ballot contribution; not eligible for override |
| Qualified reviewer with approved leave | NULL; supports NULL | No ballot contribution; not eligible for override |
| Qualified reviewer absent this week without approved leave | 75; supports NULL | No ballot contribution; not eligible for override |
| Qualified attending reviewer in roll call | 100; supports NULL; choices NULL | Participating presenter gets 100; absent presenters retain 0/NULL |
| Qualified attending reviewer in voting, unrounded L <= 0.3815 | 60, with calculated supports | Ballot excluded until an eligible TA override |
| Qualified attending reviewer in voting, unrounded L > 0.3815 | 100, with calculated supports | Ballot included in weighted averages and common adjustment |
| TA overrides eligible support-based 60 to 100 after full grading | 100; existing supports preserved | Include ballot and recalculate the entire participating presenter group only |

In voting mode, presenter direct grades remain 0 for unexcused absence and NULL for approved leave; neither is shifted. All display/export grade values use the confirmed output rounding rule, and NULL remains distinct from 0.0.

### 3.1 Common API conventions

- Base path `/api`; canonical new resource paths have no trailing slash. JSON uses camelCase. Except roster file upload, request bodies use `application/json`.
- IDs are nonempty strings, never numbers; preserve leading zeros. Weeks and presentation orders are positive JSON integers. Path weeks use decimal integer syntax; body weeks are not quoted strings. Boolean classType maps false to in-service and true to daytime. Boolean leave/isQualified are JSON booleans, not 0/1 strings.
- Bind reviewer identity from the bearer token. Ballot requests never accept reviewerId, submitterId, mode, grade, supports or client timestamps. Reject unexpected/read-only body fields with 400 rather than trusting them. Path week is authoritative; payloads do not duplicate it.
- PUBLIC means no token; REVIEWER means a token whose subject has a Reviewer record; ADMIN means configured admin authority. An admin token having USER authority is not a reviewer ballot identity. Reads requiring REVIEWER remain available to a disqualified reviewer; submission additionally requires current qualification. No presenter self-check-in is added.
- All current-week calculations and generated timestamps use fixed UTC+08:00. Timestamp text is ISO 8601 with explicit offset and seconds, for example `2026-12-10T14:05:09+08:00`; serialize at second precision. Generate submissionDateTime on the server for each successful create/replacement. This is the new contract, replacing browser-supplied local time.
- Mode is derived, not stored: `NO_CLASS`, `ROLL_CALL`, or `VOTING`. A response mode is a view of the schedule/absence data, not a lifecycle state.
- Successful resource reads/writes return their JSON representation directly; list responses use an `items` array and a `week` field where applicable. Bodyless success is 204. Resource PUT operations return 200 for create or replacement to keep client retries simple. Student POST creates return 201. No response exposes password hashes or secret configuration.
- JSON `grade` is the unrounded stored number or literal null. Add `gradeDisplay` as a string with exactly one decimal using half-up rounding, or literal null. Example: `{"grade":88.25,"gradeDisplay":"88.3"}`; never stringify the raw grade or convert null to 0. Support values are unrounded JSON numbers or null and do not use one-decimal grade formatting. L is neither stored nor returned.
- An empty result list is `items: []`. A missing individual row is 404, not a fabricated null-grade row. A persisted null grade represents the documented approved-leave result. Reads and exports do not create missing grade rows or run grading implicitly.
- Reuse the existing JWT login mechanism. No persisted override/session flag, appeal scheduler, or new grade policy is introduced. TAs enforce the supported submission/conclude/override/leave order through the manual. Do not promise server detection of a full regrade after an override, because no override marker exists.

Error envelope:

```json
{
  "error": {
    "code": "INVALID_BALLOT",
    "message": "Best and worst presenters must be different.",
    "details": [{"field":"worstPresenterId","reason":"must differ from bestPresenterId"}]
  }
}
```

Use 400 for malformed/type-invalid JSON or CSV (`INVALID_REQUEST`, `INVALID_CSV`); 401 for invalid/missing credentials (`UNAUTHENTICATED`); 403 for wrong role or unqualified submission (`FORBIDDEN`, `REVIEWER_DISQUALIFIED`); 404 for missing records (`NOT_FOUND`); 409 for resource conflicts such as duplicate student, presenter registration overflow or no-class submission (`DUPLICATE_STUDENT`, `PRESENTER_LIMIT_EXCEEDED`, `NO_CLASS`); 422 for a structurally valid but invalid ballot or ineligible override (`INVALID_BALLOT`, `OVERRIDE_NOT_ELIGIBLE`); 500 for unexpected persistence/export failures (`INTERNAL_ERROR`, `EXPORT_FAILED`). Return field/CSV-row details where useful and no stack traces or secrets. A mathematical precondition failure must fail the operation without partial results, never invent a fallback grade; the agreed sufficient-reviewer assumptions remain the operating contract.

### 3.2 Endpoint inventory and legacy disposition

New routes are the canonical contract for the replacement application; removed legacy routes have no aliases and no mutating handlers. They may return normal 404/405 routing errors. Do not retain old paths that silently apply the z-score algorithm or delete disqualified students.

| Access | Method and new/retained path | Purpose / old endpoint disposition |
| --- | --- | --- |
| PUBLIC | `POST /api/auth/login` | Retain username/password login and token response; reviewer hashes now come from Reviewer. |
| REVIEWER or ADMIN | `GET /api/auth/me` | Retain with role-aware response below; admin does not need a Student row. |
| PUBLIC | `GET /api/info/email/ta` | Retain `{"email":"ta@example.edu"}`. |
| PUBLIC | `GET /api/info/semester` | Return `{"year":2026}` from the year of `date.semesterStartDay` in the backend configuration; the sign-in heading displays NCU plus this configured calendar year. |
| PUBLIC | `GET /api/info/week/current` | Retain path; return `{"week":14}` with integer week, calculated in UTC+8. |
| REVIEWER | `POST /api/password/change` | Retain `{oldPassword,newPassword}`; 204 on success. Uses authenticated Reviewer credentials. |
| ADMIN | `POST /api/password/reset` | Retain `{studentId}` to identify a Reviewer; 204. Reset hash to configured existing default `000000`, preserve qualification. |
| ADMIN | `POST /api/students` | Replace `POST /api/student/`; create student and corresponding Reviewer if daytime. |
| ADMIN | `POST /api/students/import` | Replace `POST /api/student/batch`; multipart field `file`, exact roster columns below. |
| ADMIN | `GET /api/students` and `GET /api/students/{studentId}` | List/read profiles without hashes. Replace singular student lookup. |
| ADMIN | `PATCH /api/students/{studentId}` | Replace `PUT /api/student/`; update name/email only, not role/qualification/credentials. |
| ADMIN | `DELETE /api/students/{studentId}` | Replace existing explicit manual student-delete operation, not eligibility handling. Return 204 only when no schedule, ballot, absence or grade references exist; otherwise 409 `STUDENT_IN_USE`. Never cascade historical course records. Delete an otherwise unreferenced dependent Reviewer with the student in one transaction. |
| ADMIN | `GET /api/weeks/{week}/presenters` | Replace admin `GET /api/presenter/{week}` and presenter participation read. Return the full schedule with derived attendance/participation. |
| ADMIN | `PUT /api/weeks/{week}/presenters/{presenterId}` | Replace single presenter POST; create/update schedule entry's presentOrder, before class per manual. |
| ADMIN | `POST /api/weeks/{week}/presenters/batch` | Replace presenter batch POST; transactional batch registration, shared weekly maximum of four. |
| REVIEWER | `GET /api/weeks/{week}/context` | Replace reviewer `GET /api/presenter/` plus client-side participation/mode inference. Also supplies current user's qualification and existing submission. |
| REVIEWER | `PUT /api/weeks/{week}/submission` | Replace `POST /api/form-processing/`; create/replace authenticated reviewer's compact ballot or roll-call submission. |
| ADMIN | `GET /api/weeks/{week}/submissions` | Read all stored submissions/comments for TA review. No grade or attendance mutation. |
| ADMIN | `PUT /api/weeks/{week}/presenters/{presenterId}/absence` | Replace `POST /api/presenter/participants`; insert absence with leave=false only if absent row is missing, otherwise leave unchanged. No request body. |
| ADMIN | `GET /api/weeks/{week}/absences` | Read same-week Absence records, no qualification mutation. |
| ADMIN | `PUT /api/weeks/{week}/absences/{studentId}/leave` | Approve existing absence using `{"leave":true}`; recount qualification and update applicable existing grade as documented. No leave-revocation feature is added. |
| ADMIN | `POST /api/weeks/{week}/conclude` | Replace weekly `POST /api/grade/save/batch/{week}`, mutating `GET /api/form-processing/participant/{week}`, and destructive `GET /api/student/eligibility`. Bodyless operation performs attendance/qualification before reviewer grades, then presenter grades. |
| ADMIN | `GET /api/weeks/{week}/reviewer-grades` and `GET /api/weeks/{week}/presenter-grades` | Read the new weekly result sets, without recalculation. |
| ADMIN | `PUT /api/weeks/{week}/reviewer-grades/{reviewerId}/override` | Replace arbitrary `PUT /api/grade/update/reviewer`; accept only `{"grade":100}` under C2 and recalculate all participating presenters atomically. |
| ADMIN | `POST /api/weeks/{week}/presenter-grades/recalculate` | Presenter-only recalculation from final reviewer grades and original ballots; bodyless, preserves all ReviewerGrade fields. |
| ADMIN | `POST /api/weeks/{week}/exports/{kind}` | Replace all four legacy GET export routes; writes a CSV under the configured server output directory and returns metadata. Kinds defined in section 3.7. |

Explicit removals: `POST /api/grade/save` (single-presenter grading), `PUT /api/grade/update/presenter` (arbitrary presenter grade editing is not part of the confirmed workflow), all `/api/form-score` CRUD (derived votes have no independent mutable records), old singular `/api/student` routes, old `/api/presenter` routes, old `/api/form-processing` routes, old `/api/grade` routes and old `/api/export` routes. Roster deletion remains an explicit, reference-checked operation above; it is never used for disqualification. Presenter absence is recorded by the TA, not by a presenter login. Leave approval changes absence results, not presenter participation membership.

### 3.3 Identity, initialization and schedule payloads

Login request and response remain:

```json
{"username":"115502001","password":"000000"}
```

```json
{"token":"<jwt>"}
```

`GET /api/auth/me` for a reviewer (role names omit Spring's internal `ROLE_` prefix):

```json
{
  "username":"115502001",
  "roles":["USER"],
  "studentId":"115502001",
  "name":"Reviewer One",
  "classType":true,
  "isQualified":true
}
```

For an admin, `roles` contains `ADMIN`; `username` is the token subject and studentId/name/classType/isQualified are all null. Additional existing USER authority on an admin token does not supply a Reviewer identity. Qualification here is current eligibility, not a substitute for the through-week absence count used by grading.

Create student (`POST /api/students`):

```json
{"studentId":"115502001","name":"Reviewer One","classType":true,"email":"reviewer1@example.edu"}
```

201 response:

```json
{"studentId":"115502001","name":"Reviewer One","classType":true,"email":"reviewer1@example.edu"}
```

Student create rejects a duplicate ID with 409; it must not reset an existing password or qualification. Roster import is atomic with the same duplicate rule: reject duplicate IDs within the file or against the existing roster, report row numbers, and insert nothing on failure. A successful import returns 201 with `{"studentsCreated":3,"reviewersCreated":2}`. These are import mechanics, not a change to grading policy. Use the existing hashed default only when creating a new Reviewer.

`PATCH /api/students/115502001` accepts `{"name":"Updated Name","email":"updated@example.edu"}` and returns the full profile, 200. Either field may be omitted to leave it unchanged; explicit null or unknown fields are rejected. Student reads use the same profile shape; lists return `{"items":[...]}`.

Register a presenter (`PUT /api/weeks/14/presenters/115552001`):

```json
{"presentOrder":1}
```

200 response:

```json
{"presenterId":"115552001","week":14,"presentOrder":1,"presenterName":"Presenter One","participating":true,"leave":null}
```

The student must exist and be in-service. `participating` is false exactly when the same student/week has an Absence row. `leave` is null if no absence exists, false for unexcused absence, true for approved leave; it is not an attendance flag for non-absent students. Schedule writes never create a grade or erase an absence. TAs complete schedule edits before class, as already assumed.

Batch registration (`POST /api/weeks/14/presenters/batch`):

```json
{"presenters":[{"presenterId":"115552001","presentOrder":1},{"presenterId":"115552002","presentOrder":2}]}
```

Return 200 with `{"week":14,"items":[...]}` using the presenter representation above. Batch updates/creates those IDs atomically rather than replacing the entire schedule. Duplicate IDs in a batch are 400. Validate the resulting weekly schedule, including already registered rows, has at most four presenters; reject overflow without partial writes. Sort presenter lists by presentOrder then presenterId for deterministic output. A positive presentOrder is required; no new unique-order database constraint is implied by this draft.

### 3.4 Weekly reviewer context and submission payloads

`GET /api/weeks/14/context` (REVIEWER):

```json
{
  "week":14,
  "mode":"VOTING",
  "reviewer":{"reviewerId":"115502001","isQualified":true},
  "canSubmit":true,
  "presenters":[
    {"presenterId":"115552001","presenterName":"Presenter One","presentOrder":1},
    {"presenterId":"115552002","presenterName":"Presenter Two","presentOrder":2}
  ],
  "submission":null
}
```

Only participating presenters appear in this context. An existing `submission` contains the canonical stored representation below, not a grade. `canSubmit` is derived from current qualification and a class-taking-place mode; it is not a persisted state or a promise that submission cannot fail validation. The server rechecks qualification/choices on every PUT, including for stale JWTs. Approved leave is handled by the manual's no-valid-ballot restriction, not a new online leave/submission state machine.

For roll call, mode=`ROLL_CALL`, one participating presenter is listed, and a qualified reviewer has canSubmit=true. For no class: mode=`NO_CLASS`, presenters=[], canSubmit=false, and no reviewer absence/grade creation. An unqualified reviewer can read context but has canSubmit=false in either class mode. A fetch/network failure is not a NO_CLASS response.

Voting `PUT /api/weeks/14/submission`:

```json
{"bestPresenterId":"115552001","worstPresenterId":"115552002","comment":"Clear examples today."}
```

200 response:

```json
{
  "reviewerId":"115502001",
  "week":14,
  "bestPresenterId":"115552001",
  "worstPresenterId":"115552002",
  "comment":"Clear examples today.",
  "submissionDateTime":"2026-12-10T14:05:09+08:00"
}
```

Roll-call `PUT /api/weeks/15/submission`:

```json
{"bestPresenterId":null,"worstPresenterId":null,"comment":"Thank you for today's class."}
```

Roll-call response uses the same stored shape with week=15, both IDs=null and server-generated timestamp. In roll call, both choice fields must be explicitly null; in voting both must be non-null distinct participating IDs. Comment may be omitted (normalize to empty string), or be a string of at most the existing UI's 200 UTF-16 code units; an explicit null is invalid. Define the same length check in Java and TypeScript. Submitted text is preserved, not stripped or interpreted as CSV.

Repeated valid PUT replaces the same reviewer/week row and its timestamp. It does not conclude the class, change attendance or run grading. The manual requires submissions/replacements to finish before conclusion; no deadline/state-machine implementation is added. `GET /api/weeks/{week}/submissions` returns `{"week":14,"items":[...]}` in reviewerId order with this same shape and all stored submissions, including comments. The UI uses context.submission to restore server data and scopes its own drafts by reviewer/week/mode.

### 3.5 Attendance, qualification, conclusion and leave

Presenter absence: `PUT /api/weeks/14/presenters/115552002/absence` has no body. Return 200:

```json
{"studentId":"115552002","week":14,"leave":false}
```

An existing absence is returned unchanged, including leave=true; this endpoint cannot revoke approved leave or mark a reviewer absent. Missing schedule record returns 404. `GET /api/weeks/14/absences` returns `{"week":14,"items":[{"studentId":"115552002","week":14,"leave":false}]}`, sorted by studentId. An absent presenter's name remains available in the full admin schedule response, not the reviewer ballot list.

`POST /api/weeks/14/conclude` has no body. It performs the full ordered workflow in section 1; this replaces a separate mutating GET attendance check. Return a summary, 200:

```json
{
  "week":14,
  "mode":"VOTING",
  "reviewerAbsencesCreated":3,
  "reviewerGradeRowsWritten":60,
  "presenterGradeRowsWritten":3
}
```

The numbers above are illustrative for a 60-reviewer, three-presenter week. On a repeat before overrides, new absence count is 0 and existing grade rows are updated without duplicates. GradeRowsWritten counts rows created or updated, not only new rows. An all-presenters-absent week returns mode=NO_CLASS, reviewerAbsencesCreated=0, reviewerGradeRowsWritten=0 and presenterGradeRowsWritten equal to the number of scheduled presenters, with 0/NULL as required. A week with no schedule returns all three counts as 0. Summary counts are not a substitute for the grade reads below.

Leave approval (`PUT /api/weeks/14/absences/115502003/leave`):

```json
{"leave":true}
```

200 response for a reviewer whose approval restores qualification:

```json
{
  "absence":{"studentId":"115502003","week":14,"leave":true},
  "reviewer":{"reviewerId":"115502003","isQualified":true,"unexcusedAbsencesThroughWeek":1},
  "reviewerGrade":{"reviewerId":"115502003","week":14,"supportA":null,"supportC":null,"grade":null,"gradeDisplay":null},
  "presenterGrade":null
}
```

If still disqualified, isQualified=false and the reviewer's existing grade is 0 with gradeDisplay="0.0". For a presenter, reviewer and reviewerGrade are null; presenterGrade contains presenterId/week with grade=null and gradeDisplay=null. If grades have not yet been generated, the corresponding grade object is null (no row) rather than a fabricated grade record; later conclusion applies the approved leave. Approve only an existing absence (404 otherwise); false is not accepted. A repeated approval is idempotent and leaves qualification/grades consistent. Late approval and leave after a valid same-week reviewer submission remain excluded by the manual; this contract adds no cross-week appeal or ballot-withdrawal behavior.

### 3.6 Grade reads, eligible override and presenter-only recalculation

Reviewer grade list (`GET /api/weeks/14/reviewer-grades`):

```json
{
  "week":14,
  "items":[
    {"reviewerId":"115502001","week":14,"supportA":0.4,"supportC":0.5,"grade":100,"gradeDisplay":"100.0"},
    {"reviewerId":"115502002","week":14,"supportA":0.2,"supportC":0.3,"grade":60,"gradeDisplay":"60.0"},
    {"reviewerId":"115502003","week":14,"supportA":null,"supportC":null,"grade":null,"gradeDisplay":null}
  ]
}
```

Items sorted by reviewerId. Supports in this example are illustrative; no peer fixture is implied. Non-calculated supports stay null for absent/disqualified/leave/roll-call rows. No L or per-presenter reviewer grades are returned. A week not yet graded returns items=[]; a no-class week also has no reviewer grade rows.

Presenter grade list (`GET /api/weeks/14/presenter-grades`):

```json
{
  "week":14,
  "items":[
    {"presenterId":"115552001","week":14,"grade":90,"gradeDisplay":"90.0"},
    {"presenterId":"115552002","week":14,"grade":88.25,"gradeDisplay":"88.3"},
    {"presenterId":"115552003","week":14,"grade":null,"gradeDisplay":null}
  ]
}
```

Sort by the referenced schedule's presentOrder, then presenterId. No raw pre-adjustment score or shift is stored/required by the schema; grade is the final unrounded persisted result. Null is approved-leave grade, not the string "NULL".

Eligible override (`PUT /api/weeks/14/reviewer-grades/115502002/override`):

```json
{"grade":100}
```

200 response:

```json
{
  "week":14,
  "reviewerGrade":{"reviewerId":"115502002","week":14,"supportA":0.2,"supportC":0.3,"grade":100,"gradeDisplay":"100.0"},
  "presenterGradesRecalculated":3
}
```

Validate a present, qualified reviewer with an existing valid voting ballot, calculated supports and a support-based grade of 60; only the target 100 is accepted. Existing 75/0/NULL, no ballot or roll-call records return 422 OVERRIDE_NOT_ELIGIBLE. Missing grade row returns 404. If already 100 with the same present/qualified/valid-voting-ballot conditions, a retried PUT is a 200 no-op with presenterGradesRecalculated=0; no original override marker is inferred. A new valid override and all participating presenter changes commit together or roll back together. Preserve the supports. No generic reviewer/presenter numeric edit API is provided.

`POST /api/weeks/14/presenter-grades/recalculate` has no body and returns `{"week":14,"mode":"VOTING","presenterGradeRowsWritten":3}`, 200. It never reruns reviewer support or changes a reviewer grade. In voting mode, use final grade=100 ballots and recompute raw averages and shift for the whole participating group; also preserve/reapply presenter direct 0/NULL rules. In roll call, use 100 for the participating presenter and direct grades for absentees. In no-class, only scheduled presenter 0/NULL rows are written. If voting reviewer grades do not yet exist, return 409 GRADING_NOT_READY; do not silently run full conclusion. The manual remains authoritative for order, particularly prohibiting full conclusion after an override.

### 3.7 CSV exports: delivery and exact schemas

Keep server-side CSV delivery rather than introducing browser download/storage services. Export creation is a POST because it writes a file; GET grade/submission reads remain side-effect free. Supported `kind` values are `reviewer-grades`, `presenter-grades`, `submissions`, `votes`, and `absences`. The votes kind explicitly retains the analytical use of the former score-record export, reconstructed from compact ballots; there is no separate score-record table or CRUD API.

`POST /api/weeks/14/exports/reviewer-grades`, no body, returns 201 only after a successful complete write:

```json
{
  "week":14,
  "kind":"reviewer-grades",
  "fileName":"reviewer-grades_20261210T150000+0800_a1b2c3.csv",
  "relativePath":"14/reviewer-grades_20261210T150000+0800_a1b2c3.csv",
  "rowCount":60,
  "encoding":"UTF-8",
  "generatedAt":"2026-12-10T15:00:00+08:00"
}
```

The path is relative to the configured output root for that kind, never a client-controlled or absolute host path. Retain existing configured categories: reviewer/presenter grades under `csv.output-path.grades`; submissions/absences under `csv.output-path.forms`; votes under `csv.output-path.records`. Filenames use kind, UTC+8 timestamp and an opaque uniqueness suffix so two exports in the same second cannot append to one another. rowCount excludes the header. No matching rows produces a header-only CSV and rowCount=0; export never fills missing grades or triggers calculations. I/O failure returns 500 EXPORT_FAILED with no success metadata and no apparently complete partial export.

Column order and meaning are fixed:

| kind | Exact ordered header | Rows and ordering |
| --- | --- | --- |
| `reviewer-grades` | `week,reviewerId,supportA,supportC,grade` | One persisted ReviewerGrade per reviewer/week, sorted by reviewerId. Include all outcomes, including 0, 75 and NULL, not just grade=100. |
| `presenter-grades` | `week,presenterId,grade` | One persisted PresenterGrade per scheduled presenter with a result, sorted by presentOrder then presenterId. Include absent/approved-leave results. |
| `submissions` | `week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime` | All stored same-week submissions, sorted by reviewerId, including roll call with null choices. |
| `votes` | `week,reviewerId,presenterId,score` | Expand all stored valid voting ballots to A/B/C for the common participating presenter set. Sort reviewerId, then presentOrder/presenterId. No grade=100 filter here: this is a raw ballot export, not presenter-grading input. Roll call/no class emits no vote rows. |
| `absences` | `week,studentId,leave` | Existing same-week absence records for either role, sorted by studentId. A present student has no row. |

Raw vote export includes all stored valid voting ballots, including support-flagged reviewers. Analysis must join reviewer-grade/absence data when it needs the eligible support population or grade=100 presenter population. Export must not infer deleted/withdrawn ballots or create votes for roll-call records. The existing Python reference tolerates extra CSV fields, so adding week preserves its required reviewerId/presenterId/score columns. This export alone does not implement qualification filtering for an external analysis script.

### 3.8 CSV syntax, NULLs, precision and input roster

- Write UTF-8 without BOM, a single header, comma delimiters and CRLF record separators. Accept UTF-8 with or without BOM for roster input. Quote any text field containing a comma, double quote, carriage return or newline; escape each double quote by doubling it. Preserve comment text and line breaks inside quoted fields.
- NULL in nullable grade/support/choice columns is an empty unquoted CSV field, never 0, "null", "NULL" or "NaN". Schema identifies these nullable fields. comment is a non-null string; an empty comment may be emitted as `""` so its textual emptiness is explicit. GradeDisplay is not a CSV column: CSV grade itself is the one-decimal display/export value.
- Every non-NULL exported grade has exactly one fractional digit and uses HALF_UP on the original unrounded grade once: 88.25 -> 88.3; 88.24 -> 88.2; 88.249 -> 88.2. In Java, use decimal conversion of the stored number such as BigDecimal.valueOf(value), then setScale(1, HALF_UP), not binary float formatting or a two-stage rounding process. Use equivalent decimal handling for any UI grade rendering, or consume the API's gradeDisplay. Decimal separator is always a period, never locale-specific grouping.
- Support columns use a locale-independent shortest round-trip decimal representation of their stored double, without fixed one-decimal quantization. If exact output differs in number of trailing digits, it must parse back to the same stored value. Never round support before deciding reviewer grade.
- IDs stay textual; preserve leading zeros in the file. Spreadsheet tools may need those columns explicitly imported as text. Weeks are unquoted decimal integers; leave is lowercase `true`/`false`. All timestamps carry `+08:00` in the API format above.
- CSV exports are observational output, not an import/backfill format for persisted grades. No semester attendance aggregation is performed. NULL grade rows remain present in grade exports so external attendance processing can omit excused weeks without mistaking them for zero.

Representative reviewer grade output (supports illustrative):

```csv
week,reviewerId,supportA,supportC,grade
14,115502001,0.4,0.5,100.0
14,115502002,0.2,0.3,60.0
14,115502003,,,
14,115502004,,,0.0
14,115502005,,,75.0
```

Representative presenter output showing half-up formatting and NULL distinction:

```csv
week,presenterId,grade
14,115552001,90.0
14,115552002,88.3
14,115552003,
14,115552004,0.0
```

Representative voting submission with CSV-escaped comment, followed by a roll-call submission example from a separate week's file (do not combine weeks in a per-week export):

```csv
week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime
14,115502001,115552001,115552002,"Clear examples, especially ""testing"".",2026-12-10T14:05:09+08:00
```

```csv
week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime
15,115502001,,,"",2026-12-17T14:05:09+08:00
```

Expanded votes from a three-presenter ballot and absence output:

```csv
week,reviewerId,presenterId,score
14,115502001,115552001,A
14,115502001,115552002,C
14,115502001,115552003,B
```

```csv
week,studentId,leave
14,115502003,true
14,115552004,false
```

Roster import (`POST /api/students/import`, multipart `file`) uses this exact header and no password/qualification/counter columns:

```csv
studentId,name,classType,email
115502001,Reviewer One,true,reviewer1@example.edu
115552001,Presenter One,false,presenter1@example.edu
```

CSV classType is exactly true/false, matching JSON Boolean mapping (not the old enum labels DAY/ON_SERVICE). IDs/names/email are non-null strings; blank required fields, invalid Boolean, malformed row, repeated ID or unknown/missing header are rejected with row details and no partial import. This is an intentionally new input contract for the empty system; update the manual's old column order and enum examples. Headers and parsing must use a CSV library rather than splitting on commas. No change to password policy is implied: new reviewers get a hash of `000000` and in-service students get no Reviewer row.

### 3.9 T01 document reconciliation and handoff

T01 is complete as a planning deliverable. The following requirements supplements are now recorded here and must be carried into implementation/manual edits, without reopening the settled grading policies:

| Source area | Reconciled wording / destination |
| --- | --- |
| Table workflow's generic comment-based override | Only valid-ballot, present, qualified support-60 reviewers may be set to 100; retain supports and recalculate all participating presenters. Implement in T09/T10; explain in T14. |
| Grading/conclusion order | Full reviewer grading precedes all overrides; no full conclusion after overrides. No override state column is added. Document in T14; presenter-only route in T09/T10. |
| Leave procedure | Do not approve absence/leave after a valid same-week ballot. Genuine absentee approvals restore qualification/grade using through-week counts, even if previously disqualified. T06/T09/T14. |
| No-class branch | Skip reviewers entirely but still write scheduled absent presenters' 0/NULL grades. T09/T14. |
| Presenter precision | Store/compare unrounded results; output exactly one decimal HALF_UP. T08/T11/T12/T14. |
| Old manual/API examples | Replace old routes, quoted week values, scores arrays, client timestamps, per-presenter reviewer grades, unescaped CSV and destructive eligibility with sections 3.1–3.8. T04–T14. |

The three source documents and README are not edited by this planning request. This reconciliation table, the confirmed decision table and the API/CSV contracts together satisfy T01's planning scope; final runnable manual examples are validated in T14. No code is claimed to expose these routes yet.

## 4. Target implementation structure and execution order

Use the existing Spring Boot/React architecture. Separate deterministic reviewer and presenter calculators from persistence and from a weekly workflow service. Compute request-local values; do not keep per-week grade maps in singleton fields. Reconstruct A/B/C from the compact ballot and a common participating-presenter list; do not store derived L or recreate the legacy score-record table.

Normal execution: roster/schedule setup -> presenter absence recording -> mode/context lookup -> reviewer submission -> conclude: absence detection and qualification -> reviewer direct grades/support -> presenter direct grades/weighted averages/shift -> optional eligible override and presenter-only recalculation -> exports. No full reviewer regrading follows overrides. Same-week leave approval applies to genuinely absent reviewers under C4, not valid-ballot submitters. No-class skips reviewer processing while recording scheduled presenter absence grades under C5.

Each increment below is a review boundary. Intermediate commits must compile with focused adapters where required; they are not independent production releases. Retire replaced code only after callers move. Sections 3.1–3.8 define T01's exact technical API/CSV contracts; T10 implements them rather than choosing new route semantics.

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
| I: capacity and stress acceptance | T16 | Measured responsiveness and correctness for up to 200 concurrent reviewers |

## 5. Ordered task list

### T01 — Reconcile specification and freeze contracts

- **Status:** Complete as a planning deliverable on 2026-12-10. Resolved C1–C5 policies, decision table, endpoint disposition, payload examples, CSV schemas and document reconciliation are recorded in section 3. Implementation and runnable manual edits remain T02–T15 work.
- **Scope:** Record resolved C1–C5 and the grading decision table; draft exact technical contracts with retained/replaced/removed endpoints, integer weeks, nullable grades, ballot/mode/qualification context and CSV examples. Record source/manual reconciliation as a handoff without modifying application code or the authoritative documents in this planning request. Preserve the confirmed manual procedure restrictions and one-decimal half-up display/export rule.
- **Dependencies:** None; inspection above is complete.
- **Acceptance criteria:** C1–C5 are recorded as resolved and propagated consistently into dependent tasks; section 3.9 assigns all source/manual wording changes to later implementation tasks. Technical contracts/examples distinguish NULL/0, use integer weeks, specify supported route behavior and exact CSV headers, and preserve the server-side export delivery model. The decision table covers voting, roll call, no class, leave, second absence and eligible overrides. Full reviewer grading after override and leave-after-valid-ballot are explicitly outside the procedure. No extra persisted state, override marker or historical compatibility requirement is added.
- **Verification:** Planning review checks the contracts against the source documents and confirmed decision table, matches old endpoint inventory to explicit replacements/removals, validates JSON/CSV example syntax and nullable column positions, and checks half-up examples 88.25 -> 88.3, 88.24 -> 88.2 and 88.249 -> 88.2. Confirm no resolved policy or technical contract is still described as pending. No application tests, database operations or endpoint calls are required for this documentation-only task.

### T02 — Establish grading configuration, UTC+8 clock, and build baseline

- **Status:** Complete, initially implemented and verified on 2026-12-10; direct-YAML configuration follow-up verified on 2026-12-11 with all 17 configuration tests passing. At that checkpoint T03 had not started and no entity/repository definitions had changed. Subsequent T03 work is recorded below.
- **Scope:** Define validated settings for t (default 0.25, range 0–1), reviewer threshold 0.3815, A/B/C map, and presenter target T = 90. The support threshold is the agreed policy value; exposing it as editable is not required. Complete `application-example.yaml` with semester start, TA email, DB/output settings. Use an explicit fixed UTC+08:00 clock for current week, submission timestamps, and export filenames. Align Node/build scripts/Docker with actual manifests and use the normal type-checked frontend build. Document host DB port 5433 for bundled Compose; do not edit private local credentials.
- **Dependencies:** Completed T01 for the precision/API timestamp contract; setting names are selected within T02 and documented consistently. Formula defaults are already settled.
- **Acceptance criteria:** Mapping and target constraints from the presenter document are validated; UTC+8 behavior does not depend on host/browser timezone. A documented fresh configuration starts the app. Java 25 is preserved unless an actual build blocker justifies a separate change. Build checks cannot silently bypass TypeScript. No dependency upgrade project is introduced.
- **Verification:** Focused config validation cases for defaults and invalid t/map/T; clock tests across UTC+8 midnight and semester week boundaries. Compile/package with the declared toolchain; check exact Node engine requirements from dependency metadata. Record pre-existing unrelated failures rather than claiming they are caused by this redesign.

#### T02 implementation and verification record

- `GradingProperties` binds `grading.t`, `grading.presenter-target` and `grading.scores`; validates finite values, t bounds, exact A/B/C categories, mapping order/range and target bounds. Defaults are 0.25, 90 and 100/85/70. The reviewer policy threshold remains the constant 0.3815. The current legacy calculator consumes the validated score mapping only; T07/T08 formulas are not implemented early.
- `CourseTimeConfig` provides an injectable Clock fixed to UTC+08:00; `CourseTime` supplies course date/week, offset submission text and filename timestamps. PresenterService, FormProcessingService and all four CsvWriter paths now use it. Submission time is server-generated, replacing client time. Existing String week/timestamp entity fields and old endpoints stay in place until their scheduled tasks.
- The public example YAML uses direct values for host DB port 5433, semester start, TA email, grading settings, Jackson timezone and output paths, with explicit non-secret placeholders for the database password, admin password and JWT key. Users replace those placeholders in their Git-ignored private copy; no backend terminal environment-variable setup is required. `docs/development.md` explains that Docker Compose's separate PostgreSQL credential setup is not supplied by Spring YAML. It also documents replacing legacy top-level `score` with `grading.scores`. Private application files were not modified. New t/target settings are groundwork and do not claim to activate future formulas.
- Node baseline is 24.20.0 in `.nvmrc`, package engines and Docker; installed Vite/plugin/Rolldown engine declarations support it. Java 25 is retained. Docker and scripts run the normal TypeScript-checked build and Maven packaging with tests; backend script uses the Maven Wrapper. Scripts fail fast. `.gitattributes` enforces LF for shell scripts and the Unix wrapper after a Bash check exposed CRLF parsing failure.
- Existing frontend baseline failures were corrected with unused-declaration cleanup, accurate AuthContext setter types, valid MUI Chip size and equivalent typed theme-shadow construction. The installed ESLint rule-wrapper crash was fixed with explicit options; stale references to an unavailable lint rule were removed. No dependencies were upgraded and the voting UI behavior was not redesigned. AuthContext's type fix originally listed in T11 is already complete as a T02 build prerequisite.

| Check performed | Result |
| --- | --- |
| 2026-12-11: `./mvnw.cmd --batch-mode --no-transfer-progress -Dtest=GradingPropertiesTest test` after direct-YAML update | PASS: 17 tests, 0 failures/errors/skips. The example loads without injected credential environment properties and its direct credential placeholders are asserted. No database connection or private configuration was used. |
| `java -version`, `node --version`, installed package engine metadata | Temurin 25.0.5; Node 24.20.0; locked Vite 8.3.7 / plugin-react 6.3.0 / Rolldown 1.2.18 each accept `^20.19.0 || >=22.12.0` |
| Windows `./mvnw.cmd --batch-mode --no-transfer-progress test` | PASS: 24 tests, 0 failures/errors/skips (17 settings cases, 4 clock cases, 3 existing-service integration cases) |
| Windows `./mvnw.cmd --batch-mode --no-transfer-progress package` | PASS, including those 24 tests and executable JAR creation |
| `npm run build` | PASS with TypeScript checks enabled; non-blocking Vite >500 kB chunk warning remains |
| `npm run lint` | PASS, 0 errors; one existing AuthContext fast-refresh warning remains |
| `docker build -t se-vote:t02 .` with final application sources | PASS: Node 24 frontend build, Java 25 backend compile/package, all 24 tests in the Linux builder |
| Both build scripts checked by Bash in a read-only container mount | PASS after LF normalization |
| Packaged JAR using public example config and disposable PostgreSQL 14 | PASS: starts and current-week endpoint returns week 14 for the configured semester/date |
| Final image using public example config and disposable PostgreSQL 14 | PASS: page and built JS asset return HTTP 200; week=14, TA email resolves, test admin login returns a token |
| `git diff --check`; entity/repository diff inspection | PASS; no T03 schema/entity/repository changes |

The undated full-suite, packaging, Docker and startup results above are the original 2026-12-10 baseline evidence, before the direct-YAML follow-up; they were not rerun on 2026-12-11. The follow-up reran only the affected configuration tests and verified the private file's checksum stayed unchanged. All settings/clock tests avoid the private configuration and real database. Original startup smoke checks used synthetic credentials and a dedicated disposable database without host volumes; only the existing implementation's tables were initialized there. Temporary smoke services were cleaned up after that verification. No production deployment, user-database reset or schema redesign is part of T02. Java/Maven/Mockito deprecation and dynamic-agent warnings are non-blocking existing toolchain warnings. Configuration-binding warnings from invalid-setting test cases are expected; the 17-test follow-up suite completed successfully.

### T03 — Implement the seven-table fresh schema and repository identities

- **Status:** Complete on 2026-12-11. At the T03 checkpoint, T04 had not started and StudentService, CsvReader, PasswordService and authentication workflow code had not been rewritten; subsequent T04 work is recorded below.
- **Scope:** Map Student, Presenter, Reviewer, PresenterGrade, ReviewerGrade, FormSubmission, and Absence exactly to the model. Add composite keys for presenter/week, reviewer/week and student/week; correct String student repository IDs. Use integer weeks, nullable Double grades/support, compact best/worst choices, and timestamp mapping with the agreed UTC+8 contract. Add documented FKs and ballot integrity constraints. Adapt DTO callers and bean wiring enough to compile; remove Student password/counter dependencies as their callers move in T04/T06. Establish a repeatable fresh-schema creation procedure.
- **Dependencies:** T01, T02.
- **Acceptance criteria:** Fresh PostgreSQL schema matches specified keys/FKs; repeated IDs in different weeks are allowed, duplicates within a key are not. NULL grades round-trip without becoming 0. Required role data is separated from Student. No L column or data migration/backfill is added. Old physical tables are not assumed to be transformed by `ddl-auto: update`; any reset procedure targets only the explicitly selected empty development database.
- **Verification:** PostgreSQL repository/schema integration tests for composite identity, FK rejection, same-week best/worst references, nullable values and classType mapping (false=in-service, true=daytime). Inspect generated DDL or schema metadata. No reset against a shared/nonempty database.

#### T03 implementation boundary and evidence

- New mapped code lives in `persistence.entity` and `persistence.repository`, selected explicitly by `config/PersistenceConfig`. There are exactly seven JPA entities and seven real Spring Data repositories. Student/Reviewer repository keys are String; PresenterWeekId, ReviewerWeekId and StudentWeekId provide the composite identities. Canonical Student has no password/counter, and canonical ReviewerGrade has no presenter dimension or stored L.
- Read-only JPA associations describe all eight foreign keys while scalar IDs remain the write contract. Nullable grades/supports use Double. Week/order checks are positive; grade/support bounds reject NaN/infinity. A ballot has either two distinct non-NULL choices or two NULL choices, with both presenter references including the same week. Mode/qualification/registration business checks remain later tasks.
- `db/schema-v1.sql` initializes an explicitly selected empty schema in one transaction. It refuses existing tables, including empty legacy tables, and contains no DROP, backfill, migration or destructive reset. The public example now uses `ddl-auto: validate`; the private file was not edited. `docs/database-schema.md` documents explicit initialization, validation startup and the integration profile.
- Submission timestamps use native `timestamp(0) with time zone` and OffsetDateTime. Persist/update normalizes to whole seconds; reads expose fixed UTC+08:00. Tests use a UTC JDBC session and verify the same instant and +08:00 entity output. No extra timezone column or grade rounding was introduced.
- **Intermediate application limitation:** old `entity` classes are now unmapped, deprecated DTOs only. Old `repository` classes are deprecated, fail-fast adapters with distinct `legacy...` bean names; they do not read/write obsolete tables. This preserves compilation/bean wiring without implementing T04 credentials/import or T05–T13 workflows early. Legacy repository-backed account/import/schedule/form/grading/export operations are temporarily unavailable and this increment is not a production release. Later tasks must import and use the new persistence types and remove the adapters. This is documented in README and both development/schema guides.

| Check performed on 2026-12-11 | Result |
| --- | --- |
| `mvnw.cmd test` / final `mvnw.cmd package` | PASS: 26 unit/config/clock/boundary tests, 0 failures/errors/skips; executable JAR packaged |
| `mvnw.cmd -Ppostgres-tests verify` with explicit disposable PostgreSQL URL/user/password | PASS: final 34 PostgreSQL integration cases, 0 failures/errors/skips, plus the 26-unit suite; profile also packages the app |
| Schema metadata inspection | Exactly student, presenter, reviewer, presenter_grade, reviewer_grade, form_submission, absence; all seven PK definitions and eight FKs verified; five integer week columns; native timestamp type |
| Repository and constraint verification | String leading-zero IDs, Boolean roles/defaults, schedule/grade/submission multiweek keys, nullable/unrounded grades/supports, absence queries, both same-week choice FKs, rejected malformed ballots/out-of-range values, duplicate PK rejection and no cascading student deletion |
| Guard rerun against initialized schema | PASS: explicit empty-schema error; existing table/data markers remain intact; no reset |
| Final packaged app with public example and test connection overrides only | PASS: default Hibernate validation starts successfully; public week/email endpoints respond; no private YAML loaded for startup |
| Private configuration SHA-256 before/after | Unchanged; values were not displayed or copied into tracked files |
| `git diff --check` / T04 service diff inspection | PASS; no credential/import service implementations changed |

PostgreSQL verification used only a newly created disposable PostgreSQL 14 container, with no host database mounts or real course data. Each integration case rolled back its fixtures. The test profile explicitly avoids private ConfigData and requires test.database connection properties. Negative constraint tests intentionally emit SQL constraint-error logs; they passed their rejection assertions. Temporary verification services/anonymous test volume are removed after checks. The existing database and private configuration are not reset, migrated or edited. No frontend/Docker-image rebuild was needed because this increment changes backend persistence, not frontend/build tooling.

### T04 — Adapt roster initialization, reviewer credentials, and account APIs

- **Status:** Complete on 2026-12-11. At the T04 checkpoint T05 had not started; subsequent T05 work is recorded below.
- **Scope:** Update StudentService, CsvReader, authentication user lookup, PasswordService, DTOs and wiring. Import/create Reviewer rows only for daytime students, initialize qualification true and a hash of `000000`; read/change/reset reviewer hashes there. Preserve configured admin login and in-service exclusion from reviewer login. Adapt `/auth/me` so admin API use does not require a fictitious Student. Remove raw-password logging in the touched password flow.
- **Dependencies:** T03.
- **Acceptance criteria:** Imported students map to the documented classType; reviewer creation/password hashing is consistent between single and CSV import. Password change/reset preserves eligibility and profile data. Import/response contracts do not expose hashes. Existing tokens do not bypass qualification checks at voting submission (T05).
- **Verification:** Import tests for both roles, UTF-8 names, malformed CSV and duplicate handling per the agreed contract; authentication integration checks for reviewer/admin/in-service, password change and default reset. Confirm admin operations work without an admin Student row.

#### T04 implementation and verification

- Student creation and atomic CSV import now use the canonical Student/Reviewer repositories. Only daytime students receive a qualified Reviewer and a salted BCrypt hash of 000000. Student insertion uses PostgreSQL ON CONFLICT DO NOTHING so duplicate requests, including concurrent insert races, cannot merge over existing profiles or credentials.
- Implemented the section 3 account contract: admin-only /api/students create/import/list/read/name-email patch/reference-checked delete, reviewer password change, admin password reset, role-aware /api/auth/me, and configured admin/reviewer login. Admin identity uses the configured username and requires no Student row. In-service users cannot log in; disqualified reviewers retain account access. Password operations preserve qualification and profiles.
- JSON validation rejects coerced numeric IDs/string booleans, null/blank required values and unknown/read-only fields. CSV uses Commons CSV with strict UTF-8, optional BOM, exact headers, quoted/multiline values, logical record-number details and atomic duplicate/failure handling. No hash/credential fields are returned. Raw-password and JWT-secret logging were removed from the touched flows; account failures use sanitized error envelopes.
- Removed singular /api/student handlers, including destructive eligibility. Routing errors remain 404/405. Student deletion checks real FK restrictions, rolls back any dependent Reviewer deletion on failure and never cascades course records. Legacy read adapters remain for later callers; old attendance/write adapters still fail fast.
- Added docs/accounts.md and updated README/development/schema intermediate-version notes. The complete revised TA manual remains T14. No frontend, voting/context, attendance, formula or export workflow was implemented. At that checkpoint qualification checks on ballot submission remained a T05 acceptance item; T05 verification is recorded below.

| Verification | Result |
| --- | --- |
| Maven postgres-tests verify, final fresh disposable PostgreSQL 14 database | PASS: 39 unit cases plus 51 integration cases (17 account API + 34 schema), zero failures/errors/skips; backend packaging passed |
| Atomic import failures | PASS: malformed late CSV record, within-file/existing duplicate, and injected database failure after the first inserted reviewer all leave no partial rows |
| Account/credential integration | PASS: both class types, salted defaults, UTF-8/quoted CSV, strict payloads, admin without Student/custom username, disqualified login, authorization, old-password failure/change/reset, profile/qualification preservation |
| Roster deletion and removed routes | PASS: safe deletion, Student/Reviewer FK restrictions with rollback, no mutating singular routes |
| Private configuration and scope | SHA-256 comparison unchanged; no private YAML edits, no T05 implementation |

The integration profile uses explicit synthetic credentials, the public classpath example and separate disposable public/t04_accounts schemas. It never loads the private application.yaml or connects to the user's database. Each run requires a fresh target database. Disposable T04 containers/anonymous volumes were removed after verification. No frontend checks were repeated because T04 changes no frontend files.

### T05 — Provide weekly context and validated best/worst submission

- **Status:** Complete on 2026-12-13. At the T05 checkpoint T06 had not started; subsequent T06 work is recorded below.
- **Scope:** Replace generated-form/score-row persistence with compact weekly ballots. Derive mode and ordered participating presenters from same-week schedule minus Absence. Expose context containing integer week, mode, presenters and reviewer qualification for the UI. Bind reviewer identity to JWT, use UTC+8 timestamp handling, and preserve valid weekly resubmission as a replacement. Voting requires two distinct current participating IDs; roll call stores null choices and permits a comment-only submission. No-class accepts no ballot. Preserve the current optional comment limit unless revised in T01.
- **Dependencies:** T02–T04; context/submission contracts in sections 3.1/3.4. Absence records can be supplied through repositories until T06 lands.
- **Acceptance criteria:** Server enforces all ballot rules even if UI validation is bypassed. Ineligible/non-reviewer principals cannot cast ballots, including with previously issued tokens. Implicit B reconstruction covers exactly the same presenter set for all ballots. No client-supplied identity is trusted; no cross-week/absent presenter can be selected. Repeated valid submission yields one row with updated choices/comment.
- **Verification:** Service/API tests for two-, three- and four-presenter ballots, same best/worst, missing/unknown/absent/cross-week choice, unauthorized user, null roll-call choices, no class, comment length, integer week and UTC+8 timestamp. Verify failure leaves no partial submission rows.

#### T05 implementation and verification

- Added WeeklyBallotService and the canonical GET /api/weeks/{week}/context, PUT /api/weeks/{week}/submission, and admin GET /api/weeks/{week}/submissions routes. Context returns only the caller's stored submission and participating presenters in presentOrder/presenterId order; admin lists are ordered by reviewerId.
- Participation uses same-week Presenter minus all same-week Absence rows, including approved leave. Zero/one/two-to-four participating presenters derive NO_CLASS/ROLL_CALL/VOTING respectively. Context uses a repeatable-read transaction. An unexpected out-of-range count fails without a fallback mode; registration limits remain T10 work.
- Every PUT binds identity to the JWT and reads the current Reviewer qualification. Admin tokens (even with USER authority), absent Reviewer records and in-service principals cannot submit. Disqualified reviewers retain context access with canSubmit=false but cannot submit or replace ballots. No reviewer absence/leave state machine or additional deadline policy was added.
- Ballots validate distinct same-week participating choices for voting and explicit null choices for roll call. VotingChoices reconstructs A/C and implicit B over exactly the supplied common presenter set; no score rows or grades are written. Strict JSON rejects client identity, week, mode, scores, supports, grades and timestamps. Comments preserve text, default omitted values to empty, reject explicit null and use the specified 200 UTF-16-code-unit limit.
- Each successful create/replacement writes one reviewer/week row with a server-generated fixed UTC+08:00 timestamp at second precision. A Reviewer row lock serializes concurrent first inserts and replacements; validation/persistence failures preserve the prior row. CourseTime now supplies a native OffsetDateTime as well as the existing text form.
- Removed only the replaced legacy POST /api/form-processing/ and reviewer GET /api/presenter/ handlers. Remaining legacy admin attendance/registration and grading/export callers stay at their existing fail-fast boundary pending their tasks. T06 was not started; no attendance detection, leave approval, qualification recount, grade orchestration, registration API or UI was implemented.
- Added docs/weekly-ballots.md and updated README, account/development/schema guides to reflect the intermediate application boundary. The full revised TA manual remains T14.

| Verification | Result |
| --- | --- |
| Maven test | PASS: 44 unit cases, zero failures/errors/skips; includes exhaustive implicit-B checks for every valid best/worst pair across 2/3/4 presenters |
| Maven postgres-tests verify on disposable PostgreSQL 14 | PASS: the 44-unit suite plus 80 integration cases (29 T05 ballot + 17 account + 34 schema), zero failures/errors/skips; backend packaged successfully |
| Ballot/context API validation | PASS: integer weeks, role/identity/current qualification including stale tokens, all three modes, approved/unexcused same-week absences, old/future absences, absent/unknown/cross-week/missing/same/null choices |
| Replacement, text and time | PASS: own-reviewer/week isolation, context restoration, mode-change revalidation, omitted/Unicode/multiline comments and UTF-16 boundaries, UTC+8 midnight/second precision with a controllable non-course-zone clock |
| Transactions and removed routes | PASS: simultaneous first submissions both return 200 with one row; invalid and database-failed replacements preserve the original; removed routes have no compatibility writes; no attendance or grades created |
| Private configuration / scope / whitespace | Private YAML SHA-256 baseline unchanged; authoritative requirement documents/schema unchanged; git diff --check passed; T06 untouched |

The profile requires an explicit fresh disposable database with an empty public schema and no t04_accounts/t05_ballots schemas. It loads isolated/public classpath configuration with synthetic credentials, never the private application.yaml. T05 fixtures populate schedule and absence records directly, without implementing T06. The labelled disposable T05 container and its own anonymous volume were removed after verification. No frontend checks were repeated because T05 changes no frontend files.

### T06 — Implement Absence ledger, presenter absence API service, and qualification

- **Status:** Complete on 2026-12-13. At the T06 checkpoint T07 had not started; subsequent T07 work is recorded below.
- **Scope:** Add repeat-safe presenter absence recording and reviewer absence detection from roster versus submissions. Scope every join to student and week. Insert missing Absence records with leave=false, preserving existing rows. Count unexcused records through the graded week and update qualification; replace counter/deletion eligibility behavior. Add the service operation for leave approval and recounting, leaving grade cascades to T09.
- **Dependencies:** T03–T05.
- **Acceptance criteria:** Attendance runs before grades. First current unexcused absence qualifies for 75; second immediately disqualifies. Past absence alone does not classify a present reviewer as absent. Repeats create neither extra records nor counters and never revoke leave. No-class does not record reviewer absences. Students remain in the roster. Approved presenter leave still removes that presenter from voting participation.
- **Verification:** Repository-backed tests for repeat attendance calls, approved leave preservation, old/future absence records, first/second absence, leave restoring qualification, same student in multiple weeks, presenter absence changing mode, and cancelled-class reviewer protection. Exercise concurrent duplicate insertion against the composite unique key.

#### T06 implementation and verification

- Added AttendanceService with transactional presenter absence recording, reviewer attendance detection and leave approval/recounting. Added admin PUT /api/weeks/{week}/presenters/{presenterId}/absence and GET /api/weeks/{week}/absences, with the canonical payloads, positive integer weeks, authorization and error envelope. Presenter absence accepts no body, requires a same-week in-service schedule record, and cannot mark an arbitrary reviewer absent.
- Missing Absence records use PostgreSQL ON CONFLICT DO NOTHING against (studentId, week). Repeats and concurrent writes preserve existing leave=true records; no counter, deletion, password reset or profile rewrite occurs. Reviewer detection uses the Reviewer roster versus same-week FormSubmission, including null-choice roll-call submissions. Already disqualified reviewers remain in the roster.
- Shared ClassParticipationService derives the identical presenter set/mode for T05 ballots and attendance, excluding all same-week presenter Absence records regardless of leave approval. No-class returns before reviewer absence detection or qualification changes. Participation reads scalar absent IDs rather than caching reviewer Absence entities before the reviewer locks, preventing stale leave values when approval completes while attendance waits.
- Reviewer qualification is recounted through the processed week using leave=false and week <= that week. A first current unexcused absence leaves qualification true and exposes the T09 direct-75 condition; the second immediately sets it false before the service returns. Past absences do not manufacture a current absence for a present reviewer; future records do not count. Shared reviewer locks in stable order serialize detection, leave approval and T05 submission checks.
- Leave approval is an internal transactional service operation: only existing same-week absence rows can be approved; repeated approval is idempotent; no revocation operation was added. Reviewer qualification is restored only if fewer than two unexcused absences remain through that week. Presenter leave does not restore participation. Attendance and approval join an outer transaction so T09 can atomically include later grading and roll back the attendance changes if grading fails.
- Removed old GET /api/form-processing/participant/{week}, GET /api/presenter/participant/{week} and POST /api/presenter/participants handlers. No compatibility alias or replacement mutating GET was added. Remaining legacy registration/grading/export adapters and methods await their own tasks/T13 cleanup.
- **T09/T10 handoff:** Full POST /api/weeks/{week}/conclude and PUT /api/weeks/{week}/absences/{studentId}/leave remain unpublished until their required grade updates and complete response objects are implemented. T06 services do not create or alter grade rows, including existing grades during leave approval. T09 must call attendance before grading, apply the confirmed 75/0/NULL/roll-call grades, and wrap leave approval with existing-grade updates; approval before grading must not fabricate grades. No new late-appeal policy, ballot-withdrawal behavior or lifecycle state was added. T07 was not started.
- Added docs/attendance.md and updated README/account/development/schema/ballot guides for the current intermediate version. The full revised TA manual remains T14. Private YAML, the authoritative requirement documents and database schema were not modified.

| Verification | Result |
| --- | --- |
| Maven test | PASS: 46 unit cases, zero failures/errors/skips |
| Final Maven postgres-tests verify on fresh disposable PostgreSQL 14 | PASS: 46 unit cases plus 115 integration cases (35 attendance + 29 ballot + 17 account + 34 schema), zero failures/errors/skips; backend packaging passed |
| Attendance and qualification | PASS: first/second absence, same student across weeks, old/future absence and submission isolation, repeat detection, approved leave preservation, already disqualified roster members, roll-call attendance, no-schedule/all-presenters-absent protection |
| Leave and T05 integration | PASS: existing-record requirement, idempotent approval, qualification restored at count 1 but retained false at count 2, presenter participation still excluded, account retained, stale-token submission blocked after disqualification and current qualification visible after restoration |
| Concurrency | PASS: simultaneous presenter absence inserts preserve one composite-key row; repeated attendance passes report 2/0 new records; concurrent leave/detection remain consistent; forced approval between mode lookup and reviewer locking returns current leave=true in the attendance handoff |
| Atomicity | PASS: injected qualification failure rolls back whole attendance pass; failed restoration rolls back leave approval; synthetic later-phase failure in an outer transaction rolls back ledger and qualification together |
| APIs and scope | PASS: admin-only access, positive integer weeks, sorted week-scoped lists, no-body validation, removed old routes, and absence of incomplete conclude/leave APIs; no grade writes or frontend changes |
| Private configuration / whitespace | Private application.yaml SHA-256 baseline unchanged; git diff --check passed |

The final profile run used explicit synthetic test credentials and separate disposable public/t04_accounts/t05_ballots/t06_attendance schemas. No private YAML or user database was loaded. Each run requires a fresh test database. The labelled T06 container and its own anonymous PostgreSQL volume were removed afterward. No frontend checks were repeated because T06 changes no frontend files.

### T07 — Implement deterministic reviewer support calculation

- **Status:** Complete on 2026-12-14. At the T07 checkpoint T08 had not started; subsequent T08 work is recorded below.
- **Scope:** Implement the documented weights/entropy/leave-one-out calculation as a pure calculator over eligible present ballots. Derive A/C from chosen IDs and B for others; retain all those eligible ballots for the single support pass. Return supportA/supportC and the weekly grade without persisting L. Remove old z-score computation from this path; orchestration handles absence/direct grades separately.
- **Dependencies:** T01/T02 for formula contract/settings; T05 for ballot representation. Can be developed independently of T06's persistence work.
- **Acceptance criteria:** Matches `revised_support.py` at t=0.25; natural log normalization or equivalent is correct; zero terms skipped, zero A+C uses beta=0.5, clamps retained. Exclude own ballot from probabilities and weights. Unrounded L <= 0.3815 gives 60, including equality; above gives 100. No iterative outlier removal.
- **Verification:** Focused numerical unit tests for unanimous/mixed peers, all-B peer fallback, reviewer exclusion, symmetry, one-pass behavior and threshold below/equal/above. Use deterministic common ballots for 2/3/4 presenters and >50 reviewers and compare support outputs with the supplied Python reference using an explicit numerical tolerance (e.g. 1e-12 for double results). Generate expected values without changing the external reference or making it a runtime dependency. Small synthetic inputs may test calculator components without changing production assumptions.

#### T07 implementation and verification

- Added pure ReviewerSupportCalculator over a common 2–4 presenter set and identified compact ballots from the already eligible/present reviewer cohort. It reuses VotingChoices for implicit A/B/C reconstruction, validates the entire cohort, tallies once, and subtracts the examined reviewer's vote before deriving peer probabilities, entropy and weights. All calculation state is local to the call; output is immutable and sorted by reviewerId.
- The calculation uses natural-log entropy normalized by ln(3), skips zero-probability terms, uses beta=0.5 with zero peer A+C, and retains both max(0, value) clamps. supportA/supportC remain unrounded. Their unrounded average <= 0.3815 gives 60, including equality; above gives 100. Grade-60 ballots remain peers for the single pass. No legacy z-score calculation is called.
- Added ReviewerSupportConfig to provide the calculator from validated grading.t, default 0.25. No config file edits were needed. Results contain only reviewerId/supportA/supportC/grade: L is a local intermediate and is neither returned nor persisted. The pure helper requires at least two reviewers for the mathematical leave-one-out precondition, enabling small component tests; the agreed production >50-reviewer assumption is unchanged.
- Added a reproducible test-only generator at src/test/reference/generate_reviewer_support.py. It imports the supplied external revised_support.py unchanged, disables adjacent bytecode writes, checks that the source bytes remain unchanged, and calls score_record for full-precision values. It does not use the reference CLI's eight-decimal CSV or execute its default output-writing workflow. The checked-in JSON oracle records the source SHA-256, Python 3.14.7 and 1e-12 absolute tolerance, with no external file or Python requirement for ordinary Maven builds/runtime.
- Oracle cases cover 20 cohorts / 1,253 reviewer results with 61 or 72 reviewers, 2–4 presenters, unanimous/mixed/uniform ballots, reversed outliers, all-B peer fallback and t=0/0.25/1. Every grade matches the threshold applied to Python's unrounded L. Additional focused cases verify exact/neighboring threshold values, no early rounding, self-exclusion, maximum entropy, clamps, A/C symmetry, input-order and repeated-call independence, immutable output, configuration wiring and invalid-input rejection.
- **T09 handoff:** Attendance/direct grades, selection of eligible voting peers and ReviewerGrade persistence remain orchestration work. No grading endpoint or persistence path was activated. T08 presenter grading was not started; remaining legacy grading code/callers stay behind the existing fail-fast persistence boundary until their own tasks/T13 cleanup.
- Added docs/reviewer-support.md with the calculator contract, regeneration command, comparison precision and integration boundary. Updated README/development/schema/attendance notes. Authoritative requirement documents, database schema and private application.yaml remain unchanged.

| Verification | Result |
| --- | --- |
| Python reference execution | PASS: 20 deterministic cohorts / 1,253 full-precision reviewer results generated by the unchanged external score_record function; source SHA-256 5aa060ad4dc5c681c986435068765125f142eba9bec4972c6c668d36baa3c7a1 unchanged afterward |
| Java/Python support and grade parity | PASS: maximum absolute support error 1.1102230246251565e-16, below tolerance 1e-12; all 1,253 grades match |
| Maven test | PASS: 93 unit cases, including 44 reviewer-calculator cases and 3 configuration-wiring cases; zero failures/errors/skips |
| Maven postgres-tests verify on disposable PostgreSQL 14 | PASS: 93 unit plus 115 integration cases (17 account + 35 attendance + 29 ballot + 34 schema), zero failures/errors/skips; backend packaging passed with the new bean in the application contexts |
| Threshold / peer population | PASS: below/equal threshold = 60; immediately above = 100; no premature rounding, self-support or iterative outlier removal |
| Configuration / scope / whitespace | Private YAML SHA-256 unchanged; no schema, authoritative requirements or frontend edits; git diff --check passed; T08 untouched |

The database profile used explicit synthetic credentials and fresh disposable public/t04_accounts/t05_ballots/t06_attendance schemas, without loading private YAML or the user's database. The labelled T07 container and its own anonymous volume were removed after verification. No frontend checks were repeated because no frontend files changed. Python is used only to regenerate the oracle, not as a production or normal-test dependency.

### T08 — Implement presenter weighted average and weekly adjustment

- **Status:** Complete on 2026-12-14. At the T08 checkpoint T09 had not started; subsequent T09 work is recorded below.
- **Scope:** Add a pure presenter calculator over final grade-100 ballots for the week. Compute all raw scores using configured mapping, then delta=max(0,T-max(raw scores)), then adjusted scores for participating presenters only. No z-score code is called. Store unrounded results; format display/export grades only at the output boundary to one decimal using half-up rounding. Do not calculate from stored adjusted grades or formatted output.
- **Dependencies:** T01/C1 and T02; ballot representation from T05 and reviewer-result contract from T07.
- **Acceptance criteria:** TA-overridden 100 ballots are included exactly as automatic 100 ballots. Other grades and NULL are excluded. Default 88/85/82 shifts to 90/87/84; max=T or max>T leaves all raw scores unchanged. Ties and gaps remain intact. No absent/leave/roll-call grade participates in max or shift. With default mapping the raw presenter mean is 85 for complete ballots. No silent fallback score is invented if required assumptions fail.
- **Verification:** Unit tests covering 2–4 presenters, default and valid custom map/T, max below/equal/above T, ties, grade-100 inclusion and exclusions, unchanged pairwise gaps, raw-mean invariant, and recomputation from ballots rather than prior grades. Demonstrate a result that would differ under legacy z-score removal to prove that filter is absent.

#### T08 implementation and verification

- Added pure PresenterScoreCalculator and its PresenterScoreConfig bean, using the existing validated grading.scores and grading.presenter-target properties. It accepts an ordered common 2–4 participating presenter set and FinalBallot(reviewerId, VotingChoices, final weekly grade) rows. Only grade exactly 100 contributes, with no distinction between automatic grades and TA overrides. NULL, 0, 60, 75 and other non-100 grades are excluded before inspecting their choices.
- Each contributing ballot must have distinct same-week participating choices. It reuses VotingChoices to reconstruct A/B/C. Raw scores sum configured vote-count weights then divide once by the contributor count, algebraically equivalent to the documented probability-weighted average. This avoids premature probability-division drift at exact target boundaries without rounding or introducing an epsilon policy. Delta is max(0, target - max(raw scores)), added unchanged to all participating raw grades.
- Returns immutable WeeklyResult data with contributor count, adjustment and ordered presenter results (presenterId/rawGrade/final grade), with all values unrounded. Raw grades/adjustment are internal calculation evidence, not added schema columns or public grade-response fields. Calls share only immutable settings and always recompute from original ballots and current final reviewer grades, never from stored/adjusted/display grades.
- Rejects no-class/roll-call presenter sets, invalid grade-100 choices, duplicate/unidentified reviewers, invalid final numeric grades and zero contributors rather than inventing fallback scores. Excluded direct-grade rows can have no ballot. Absent presenters are excluded by the caller's common participation set; their direct grades never enter this calculator's maximum or shift. The production >50-participating-reviewer assumption is unchanged; the contributing grade-100 count can be smaller.
- The new path invokes no legacy z-score filtering or reviewer support recalculation. A 61-reviewer fixture includes one reversed grade-100 ballot with absolute legacy z-score >2.5; the new result retains that ballot and differs from the legacy filter's 100/70 outcome. Override recalculation tests change a final 60 to 100, recompute the entire raw group/shift from ballots, and preserve the earlier output and inputs.
- **T09 handoff:** Join same-week original submissions to final ReviewerGrade rows, provide only participating presenter IDs and persist Result.grade unrounded. Attendance/direct presenter absence/leave/roll-call outcomes, conclude/leave/override orchestration and API/export formatting remain later tasks. No endpoint, database write, grading orchestration or support recalculation was activated. T09 has not started; legacy callers remain at the fail-fast persistence boundary until replacement/T13 cleanup.
- Added docs/presenter-scoring.md and updated README/development/schema/reviewer-support notes. Private application.yaml, authoritative grading/model requirements, database schema, existing reviewer calculator and Python reference/oracle were unchanged.

| Verification | Result |
| --- | --- |
| Final Maven postgres-tests verify | PASS: 121 unit cases plus 115 integration cases (17 account + 35 attendance + 29 ballot + 34 schema), zero failures/errors/skips; backend packaging passed with both calculator beans wired |
| Presenter tests | PASS: 26 calculator cases plus 2 isolated configuration cases, covering 2/3/4 presenters, 60-contributor default 88/85/82 -> 90/87/84, default mean 85, ties and pairwise gaps |
| Adjustment/precision | PASS: max below/equal/above target, adjacent floating-point target values with no comparison tolerance, unrounded fractional outputs, custom symmetric/asymmetric score mappings and targets |
| Final-grade selection/recalculation | PASS: only exact 100 contributes, TA override inclusion, exclusions including NULL and near-100, recomputation from original ballots, no legacy z-score removal, and no use of earlier adjusted output |
| Safety/independence | PASS: invalid/no-class/roll-call inputs and zero contributors fail; outside-participation choices rejected; immutable output, input-order invariance and independent concurrent cohorts |
| Existing T07 behavior | PASS: all Python parity and reviewer-support tests remain unchanged and pass within their 1e-12 tolerance |
| Configuration / scope / whitespace | Private application.yaml SHA-256 unchanged; no schema, authoritative requirements or frontend edits; git diff --check passed; T09 untouched |

The final run used explicit synthetic credentials and disposable public/t04_accounts/t05_ballots/t06_attendance schemas, without private YAML or the user database. The labelled T08 container and its own anonymous volume were removed afterward. No frontend checks were repeated because no frontend files changed. The initial exact-target test exposed probability-division drift; the equivalent single-division weighted-total calculation corrected it, and the final complete verification passed.

### T09 — Compose weekly grading, leave approval, and TA override workflows

- **Status:** Complete on 2026-12-14. At the T09 checkpoint T10 had not started; subsequent T10 work is recorded below.
- **Scope:** Replace shared singleton calculation state with request-local weekly processing and transactional persistence. Order attendance/qualification, direct reviewer outcomes, support grades, direct presenter outcomes, and presenter formula. Integrate same-week leave approval for genuinely absent reviewers and eligible support-based 60-to-100 overrides per resolved C2–C4; recalculate all affected presenter scores without rerunning reviewer support on the presenter-only path. Upsert grade rows rather than accumulating duplicates. For no-class, skip reviewer absence/grade creation but record scheduled presenters' 0/NULL absence grades under resolved C5. No new override marker or lifecycle state is required.
- **Dependencies:** T06–T08 and completed T01 contracts in sections 3.5/3.6. C2–C5 policies are resolved; later manual reconciliation follows section 3.9.
- **Acceptance criteria:** Decision-table precedence in section 3 holds for both modes. Roll-call attendees get 100 and null supports/choices; disqualified reviewers remain 0. Leave is NULL only for qualified reviewers, and approved presenters are NULL. Repeating conclusion with unchanged inputs before overrides gives identical results and no duplicate absences. TA override accepts only a present, qualified reviewer with a valid voting ballot and support-based 60; it preserves support evidence and recalculates the entire presenter group/shift. Different weeks cannot share mutable calculation state. An all-presenters-absent week records their 0/NULL results and no reviewer absence/grade rows.
- **Verification:** PostgreSQL workflow tests for full conclude, second absence, present reviewer with one previous absence, leave restoring qualification, direct-grade precedence, roll call, no class with mixed presenter leave statuses, repeated conclude before overrides, eligible override inclusion, rejection of 75/0/NULL/missing-ballot overrides, and unchanged support/final reviewer grades on presenter-only recalculation. Test transaction rollback and independent calculations for two weeks. Verify C3/C4 restrictions in the manual; do not invent persistent override recovery or ballot-withdrawal tests for excluded sequences.

- **Error logging:** Provide operation/week/error context for failed conclusion, leave approval, override and recalculation to the shared rule-17 logging boundary. Preserve rollback; ordinary grading outcomes are not system errors.

#### T09 implementation and verification

- Added WeeklyGradingService as the public service boundary and WeeklyGradingTransactions as its transactional worker. Conclusion runs attendance/qualification, direct reviewer results/support calculation, then direct presenter results/weighted average and adjustment. Existing reviewer/week and presenter/week entities are reused for upserts, keeping result fields unrounded and avoiding replacement of immutable associations. All calculation collections are local to the request; no legacy singleton grading maps or z-score paths are used.
- Reviewer precedence is disqualification 0, qualified approved leave NULL, qualified current unexcused absence 75, roll-call attendance 100, then the single T07 support pass for eligible present voting ballots. Direct results have NULL supports. Presenter grading uses final weekly grade=100 ballots and T08's common shift; absent presenter 0/NULL and roll-call 100 bypass that shift. No-class skips reviewer attendance/grade processing while writing all scheduled absent presenter 0/NULL rows, with no rows when the schedule is empty.
- Added grade-aware leave approval around T06's ledger/qualification operation. Existing reviewer grades become NULL or 0 according to restored/retained qualification with NULL supports; existing presenter grades become NULL. Approval before grading does not fabricate grade rows. Repeats are idempotent and other peer/support/presenter results are unchanged for the supported genuine-absence correction sequence.
- Added restricted reviewer override to 100: present, currently qualified, valid same-week voting ballot, calculated support-based 60. Supports are preserved and all participating presenter scores are recomputed atomically from original ballots and final grades. Eligible already-100 retries are no-ops with zero recalculations; no override marker is stored/inferred. Presenter-only recalculation preserves all reviewer fields, reapplies presenter direct grades in every mode, and returns GRADING_NOT_READY (409) for missing/partial voting reviewer grade sets without silently concluding the class.
- Shared reviewer locks are acquired in stable reviewerId order, then same-week schedule locks in presentation order. Full grading, override, leave and recalculation commit together or roll back together, including deferred commit failures. Different weeks cannot share mutable calculation state. Manual C3/C4 sequencing remains authoritative; no lifecycle state, late-appeal enforcement, ballot withdrawal or recovery policy was added.
- Added reusable synchronous WorkflowErrorReporter with UTC+08:00 operation/week/actor/record/code context. Expected rejections are warnings; unexpected failures report safe exception/cause stack frames and SQL state while omitting raw exception messages/SQL values/credentials/tokens/bodies/comments. The nontransactional facade reports each failed workflow once, including failure at commit after the worker returns. Ordinary grading outcomes are not logged as errors.
- **T10 handoff:** No new HTTP endpoint, public grade DTO/display formatting, API authorization/validation, registration limit or legacy route removal was implemented. Expose the agreed conclude/leave/override/recalculation routes through WeeklyGradingService, map internal numeric/null results to gradeDisplay at the output boundary, and render errors without duplicate workflow exception logging. Complete configurable host-accessible UTF-8 logging and audit/framework-wide redaction/route context in T10; T09 only establishes/tests the shared workflow reporting boundary. Legacy administrative grading callers remain fail-fast until their own removal task. T10 has not started.
- Added docs/weekly-grading.md with explicit supported TA procedure, including no full conclusion after overrides, no absence/leave for valid same-week ballot submitters, same-week genuine correction and no late appeals. Updated README/development/schema/attendance/calculator guides. No authoritative requirement documents, private application.yaml, database schema or calculator formulas changed.

| Verification | Result |
| --- | --- |
| Final Maven postgres-tests verify with isolated output | PASS: 124 unit cases plus 139 PostgreSQL integration cases (24 weekly grading + 17 account + 35 attendance + 29 ballot + 34 schema), zero failures/errors/skips; verified backend JAR packaged |
| Full grading and precedence | PASS: voting pure-calculator parity, first/second absence, past/future week scoping, qualified leave NULL vs disqualified 0, roll-call 100 with NULL supports, default 90/87/84 shift and absent presenter direct 0, no-class mixed 0/NULL and empty schedule |
| Repeats and recalculation | PASS: repeated pre-override conclusion gives identical supports/results without duplicate keys; eligible override preserves supports and changes whole presenter group; already-100 retry is no-op; presenter-only path preserves all reviewer fields; incomplete grade readiness rejects without attendance writes |
| Leave and override eligibility | PASS: leave restores qualification/NULL grade or retains disqualification/0; no grade fabricated before grading; presenter zero becomes NULL without restoring participation; repeats stable; missing grade, 75/0/NULL, absent/disqualified/missing-ballot/missing or inconsistent supports and roll-call overrides rejected |
| Atomicity/concurrency | PASS: presenter-phase failure rolls back attendance/qualification/reviewer/presenter results; override, leave-grade update and recalculation failures leave no partial state; missing mathematical cohort rolls back detected absences; concurrent different-week conclusions remain isolated |
| Workflow error boundary | PASS: deferred commit failure rolls back and reports once; facade unit check covers every operation; UTF-8 temporary file sink includes readable actor/context and safe stack/SQL-state diagnostics, excludes secret/comment/token sentinels, and separates expected rejection warnings from system errors |
| Scope/configuration | Private YAML SHA-256 unchanged; tracked POM, schema, authoritative specs, frontend and T07/T08 formulas unchanged; git diff --check passed; T10 untouched |

Final verification required an isolated output directory because another compiler wrote unresolved-compilation stubs into normal target/classes. A temporary POM copy changed only build.directory to target/t09-verification; the original POM was unchanged, and the temporary POM/checksum backup were removed afterward. Verified JAR/reports are under target/t09-verification and the final log is target/t09-isolated-verify.log. The final run used synthetic credentials and fresh disposable public/t04_accounts/t05_ballots/t06_attendance/t09_grading schemas, never private YAML or the user's database. The labelled T09 container and its own anonymous volume were removed after verification. Frontend checks were not repeated because no frontend files changed.

### T10 — Finish API contracts and retire unsafe administrative entry points

- **Status:** Complete on 2026-12-14. At that checkpoint T11 had not started.
- **Scope:** Implement sections 3.1–3.6: weekly context/submission, roster/schedule registration, presenter absence, conclude, restricted reviewer override, leave approval and grade reads. Enforce registration maximum across the entire week, not just the batch size. Update GradeInput/response DTOs to reviewer/week and nullable raw/display grades. Apply the exact legacy disposition in section 3.2, including removal of single-presenter calculation, arbitrary grade edits, score-record CRUD and destructive eligibility. Use the documented mutation verbs, authentication and error envelope; update SecurityConfig and exception responses. Export routes follow section 3.7 with T12.
- **Dependencies:** T04–T09 and completed T01 endpoint contracts. T05/T06 may expose focused routes earlier as part of their increment.
- **Acceptance criteria:** Reviewer access is limited to own submission/context; administrative changes require ADMIN. Wrong-week references and malformed IDs/choices are rejected consistently. API responses distinguish grade NULL from 0, provide gradeDisplay with half-up formatting, and expose qualification/mode without leaking hashes. Override validation enforces resolved C2 and the retry no-op specified in section 3.6. Removed routes have no handlers or compatibility aliases. No new persisted states or invented late-appeal enforcement are introduced; manual-only restrictions are documented.
- **Verification:** Controller/security integration tests for each role and operation, spoofed reviewer IDs, stale JWT qualification, missing records, null serialization, repeated admin calls, batch+single registration exceeding four, and any retained old-route contract. Capture working example requests/responses for T14.

- **Operational logging (rule 17):** Complete shared error logging and configurable host-accessible UTF-8 file output for all API/workflow paths, including existing T04/T05 routes. Adapt existing audit/exception infrastructure; current console/status logging alone is insufficient. Distinguish rejections from unexpected failures and include useful context and sanitized diagnostics. Log failures even when their database transactions roll back, without duplicate exception logging across layers. Add non-secret example settings only; leave private application.yaml unchanged.
- **Logging verification:** Capture representative authentication/validation rejection and unexpected account/submission/grading failures in a temporary configured log file. Check UTC+8 time, operation/week/actor/error context, readable Chinese/English text and safe exception diagnostics. Sentinel passwords, hashes, tokens, secrets and raw bodies/comments must not appear. API errors remain sanitized and failed transactions leave no partial writes.

#### T10 implementation and verification

- Added admin weekly presenter list/single PUT/batch POST registration, grade reads, conclude, leave approval, restricted reviewer override and presenter-only recalculation APIs with exact section 3.1–3.6 request/response shapes. The new admin controller delegates grading mutations to T09's transaction/logging boundary; T04/T05/T06 account, context, submission and attendance routes remain canonical. Public semester metadata and configured admin-without-Student behavior are preserved.
- PresenterRegistrationService validates existing in-service students, strict positive JSON integer order, string IDs, duplicate batch IDs and the complete resulting schedule. A PostgreSQL transaction-local per-week advisory lock protects the shared maximum of four, including concurrent registration into an empty week. Batch writes are atomic upserts, never schedule replacement; they preserve absences/leave and do not create grades. Lists sort by presentOrder/presenterId with derived participation/nullable leave.
- Added GradeReadService and canonical GradeViews response DTOs: numeric raw grade or literal NULL, gradeDisplay with exactly one decimal using one BigDecimal HALF_UP operation, unrounded nullable supports, reviewerId/week identity and presentation-order reads. Empty lists do not create grades or run attendance. Leave/override results use the same views; already-100 eligible override retry remains a no-op. Legacy GradeInput remains only inside the unreachable internal adapters pending T13, not in any public replacement API.
- Replaced scoped/legacy exception handling with a shared localized/sanitized API envelope. Messages and actionable field reasons use Traditional Chinese/Taiwan wording while codes/field names remain machine-readable. Strict JSON rejects unknown/read-only fields, coerced integer/boolean values, false leave approval, non-100 override targets and bodies on bodyless operations. Admin authorization, current-reviewer qualification checks, integer weeks and no client-controlled reviewer/timestamp semantics remain enforced. CORS rejection also uses localized JSON and approved PATCH preflight remains supported.
- Removed legacy GradeController, PresenterController, FormScoreRecordController and ExportController, with no aliases. This retires old /grade, /presenter, /form-score and GET /export operations; earlier singular /student and /form-processing removals remain intact. Replacement export APIs remain T12; no T11/frontend change or T12 export implementation was started. Remaining legacy internal beans/models are T13 cleanup.
- Replaced the old raw-URI/query/exception audit interceptor/service with ApiAuditFilter and the shared WorkflowErrorReporter. All API failures, including authentication/CORS/routing/validation and unexpected account/submission failures, carry safe matched route/method, actor, week/record where applicable, result/code and UTC+08:00 context. Query strings, raw bodies/comments and token-like identifiers are never logged; workflow-reported failures are marked per request and not reported twice. Failed transactions still roll back normally.
- Added logback-spring.xml, configurable logging.file.path and 14-day configurable daily rotation to the non-secret public example. UTF-8 console/file SafeLogLayout renders safe workflow context and replaces arbitrary framework message/exception payloads with source/cause/stack metadata. Unexpected application errors retain safe exception/cause frames and SQL state; expected rejections are WARN, system failures ERROR, normal grades are not errors. Default log path is apps/backend-output/logs when launched from the backend folder. Private application.yaml is unchanged.
- Added docs/backend-api.md with verified endpoint/payload/NULL/rounding/retry examples and docs/backend-logging.md with direct host access, container bind-mount configuration and incident guidance. Updated README and intermediate-version guides. The complete TA manual rewrite remains T14. Confirmed C3/C4 procedure restrictions remain unchanged; no state/late-appeal policy or override marker was introduced.

| Verification | Result |
| --- | --- |
| Final isolated-output Maven postgres-tests verify | PASS: 127 unit cases plus 156 integration cases (17 T10 API + 24 grading + 17 account + 35 attendance + 29 ballot + 34 schema), zero failures/errors/skips; backend packaged successfully |
| Registration and concurrency | PASS: mixed batch/single upserts enforce whole-week maximum, atomic rollback retains prior order, duplicates/types/non-presenter/missing students rejected, concurrent empty-week batches yield 200/409 with no overflow |
| API contracts/security | PASS: admin-only registration/grading/leave/override/recalculation/reads, 401 without credentials, strict payloads/positive integer weeks, no bodies on bodyless operations, 100-only override and true-only approval, localized codes/messages, approved PATCH CORS and rejected unapproved origin |
| Grade/public workflow views | PASS: real conclude/repeat/override/no-op retry/presenter-only preservation, leave restores nullable grade and qualification, missing/readiness codes, order/raw/display output, 88.25 -> 88.3 and 88.249 -> 88.2, NULL versus 0.0, side-effect-free reads |
| Persisted operational log privacy | PASS: configured UTF-8 file contains UTC+8, readable Chinese actor, route/operation/week/code, safe stack/SQL-state diagnostics; login/validation and injected account/submission/grading failures recorded, credential/hash/token/JWT-key/comment/query sentinels absent, exactly one primary event per unexpected failure, no partial DB writes |
| Packaged real HTTP smoke | PASS: hidden JAR on localhost with synthetic config/disposable DB; admin/reviewer login, roster creation, one-presenter registration, ROLL_CALL null-choice submission, conclude, both 100.0 grade reads, real 401 and configurable file log verified; smoke process stopped afterward |
| Scope/private config/whitespace | Private YAML SHA-256 unchanged; original POM/schema/authoritative requirements/frontend unchanged; git diff --check passed; T11 untouched |

Verification retained the isolated Maven build directory target/t10-verification to avoid the previously observed generated-class interference. The temporary POM changed only build.directory and was removed afterward; the original POM remains unchanged. The final full verification log is target/t10-complete-verify.log; packaged smoke evidence is target/t10-smoke-results.json. Each database run used fresh public/t04_accounts/t05_ballots/t06_attendance/t09_grading/t10_api schemas and synthetic credentials, never private YAML or the user's database. The logging test explicitly initializes the shared Logback system for its test environment (Spring caches it across contexts); the independent real JAR smoke also verified configured-path logging. The labelled T10 container and its own anonymous volume were removed after verification. Frontend tests were not repeated because no frontend files changed.

### T11 — Replace the student rating interface with best/worst and roll-call views

- **Status:** Complete on 2026-12-15. Best/worst and comment-only roll-call UI now use the authoritative context/submission APIs. Private YAML unchanged; at that checkpoint T12 had not started.
- **Evidence:** [T11 verification](t11-verification.md): 11 focused tests passed, production TypeScript/Vite build and lint passed (existing warnings only), real API browser walkthrough across 2–4 presenters, mobile/desktop, draft/server restoration, account isolation, invalid ballots, qualification changes, no class, roll call, loading, network failure and retry. No backend code or dependencies changed.

- **Scope:** Update FormPage, Score, Rule, Info/InfoMobile/ScoreSummary, presenter types/hooks and form payload. Provide exactly two distinct choices in voting mode, implicit B explanation and optional comment; omit voting entirely in roll call while keeping comment/submission; show no-class and unqualified outcomes from authoritative context. Preserve theme, account navigation and responsive layout. Scope draft data to reviewer/week/mode; avoid stale scores after logout, mode changes or errors. AuthContext's declaration/provider mismatch was already fixed in T02; preserve that checked-build baseline while adapting new context contracts.
- **Dependencies:** T05 and finalized public contracts in T10; T02 build baseline.
- **Acceptance criteria:** For 2–4 participating presenters the user selects one best and one different worst and never rates each presenter A/B/C. Roll call submits null IDs plus optional comment. A failed context request is not displayed as a legitimate no-class result. Qualification changes or invalid choices are handled using backend errors. Old quota text and per-presenter score-array/time construction are removed. Drafts do not leak to another reviewer or week. All existing and replacement UI text, accessible names and UI-library defaults must follow the Traditional Chinese/Taiwan wording requirement in section 1; preserve this language baseline when replacing components. Wherever grades are displayed, format them to one decimal with half-up rounding consistent with exports; do not coerce NULL to 0.0 or alter stored/calculation values.
- **Verification:** TypeScript-checked production build and lint, noting pre-existing unrelated warnings. Review all visible and screen-reader text for Traditional Chinese/Taiwan wording, including errors and mobile views. Focused interaction checks/tests for distinct selection, all supported counts, mobile/desktop, loading/error, no class, roll call, qualification denial, draft restoration/isolation and successful submit. There is no existing frontend test framework: select a small appropriate interaction harness only if needed, and include a browser walkthrough against the real API; do not introduce a large test platform solely for this task.

### T12 — Update weekly exports and CSV handling

- **Status:** Complete on 2026-12-15. All five canonical POST export kinds, exact CSV schemas, NULL/precision rules, safe file publication and persisted failure diagnostics are implemented. Private YAML unchanged; at that checkpoint T13 had not started.
- **Evidence:** [T12 verification](t12-verification.md): 134 unit tests and 176 PostgreSQL integration cases passed (including 20 export API cases), executable JAR packaged, and all five exports plus I/O-failure reporting passed over real localhost HTTP. [Export API guide](../../docs/exports.md) documents delivery, columns, roots, precision and failure behavior.

- **Scope:** Implement the five POST export kinds, exact ordered schemas, metadata response and server-side output roots in sections 3.7/3.8. Export weekly reviewer/presenter grades, compact submissions, absences and derived raw A/B/C votes. Retire the legacy `/score-records/{week}` route; its analytical use moves to the `votes` export without a legacy table. Use UTF-8 without BOM, CRLF records, schema-defined empty NULL fields and proper CSV quoting. Format grades to one decimal HALF_UP from unrounded storage; keep supports at round-trip precision. Do not filter raw vote export to grade=100 or fabricate votes in roll call.
- **Dependencies:** Completed T01/C1 and sections 3.7/3.8, T02, T03, T09/T10.
- **Acceptance criteria:** Exported grade 0.0, NULL and 100.0 remain distinguishable; weekly reviewer grades are not split by presenter. Roll-call supports/choices are empty per the fixed NULL convention. UTC+8 timestamps and collision-resistant filenames agree. Grade formatting uses one half-up rounding step and leaves database values unchanged. Re-export after an override reflects all adjusted presenter results. No hashed credentials are exported. Derived votes exclude roll-call fabricated ratings. Header-only empty exports, exact row sorting, successful metadata and I/O failure behavior match section 3.7.
- **Verification:** Parse exported files back with a CSV reader using Chinese text, commas, quotes and multiline comments; assert row/key counts, nullable fields, exact agreed columns, integer week and precision. Check half-up boundaries (88.25 -> 88.3, 88.24 -> 88.2), no double rounding (88.249 -> 88.2), unchanged stored grades and unrounded support fields. Compare exports against persisted workflow fixtures before/after overrides. Test output failure reporting rather than returning success after a swallowed write error.

- **Error logging:** Verify that export I/O/persistence failures appear in the backend log with export kind/week and sanitized cause, while preserving EXPORT_FAILED and no partial success.

### T13 — Remove superseded grading/storage paths and align development tooling

- **Status:** Complete on 2026-12-16. Obsolete layers, adapters, statistical helper, mock tooling and fixtures are removed. Canonical wiring, clock metadata, local proxy, combined packaging, image runtime configuration and SPA routing are verified. Private YAML unchanged; at that checkpoint T14 had not started.
- **Evidence:** [T13 verification](t13-verification.md): complete Windows build, 11 frontend tests/lint/type-checked build, 131 backend unit + 176 PostgreSQL integration cases, Linux image build/unit checks, shell syntax checks, host/image artifact scans and actual packaged HTTP/browser/proxy/export checks passed. [Development guide](../../docs/development.md) describes supported tooling and external configuration.

- **Scope:** After callers move, remove old z-score state/GradeHelper usages, per-presenter reviewer grade APIs/models, score-record entities/repositories/importers and unused abstract/mock wiring. Adapt or retire `apps/mock-server` and old fixtures to match the supported dev flow. Keep only genuinely used dependencies. Update scripts/Docker to package the new frontend/backend through the checks established in T02; update deployment configuration references and ports.
- **Dependencies:** T04–T12 replacement paths complete.
- **Acceptance criteria:** Searches find no live classSkipped/deletion-based eligibility, legacy per-presenter reviewer result, old z-score filter or score-row persistence dependency. Remaining references are explanatory documentation only. Application context starts without obsolete/ambiguous bean wiring. Mock development, if retained, uses the real public contract. No unrequested broad dependency upgrades.
- **Verification:** Static reference scan plus backend compile/test/package and frontend build; application context smoke check with fresh PostgreSQL. Build the image using supported toolchains and external configuration. Verify that packaged app serves the SPA routes and calls its intended API; no testing against the hardcoded remote proxy.

### T14 — Revise the TA manual and runnable API examples

- **Status:** Complete on 2026-12-16. README now supplies the revised Traditional Chinese TA procedure, configuration/startup/annual setup, canonical API examples, grades/leave/override restrictions, CSV delivery and host/container log guidance. Application code and private YAML unchanged; at that checkpoint T15 had not started.
- **Evidence:** [T14 verification](t14-verification.md): all 32 documented API request patterns exercised through 560 real HTTP requests across four fresh fictional-data workflows; 20 CSV exports parsed/compared; logs and secret omission checked; 20 README PowerShell blocks, runnable scripts and local links checked. [Runnable examples](../../docs/examples/verify-ta-examples.ps1) use the shared [request helper](../../docs/examples/ta-api.ps1).

- **Scope:** Rewrite the affected README/runbook sections in the existing TA-oriented style. Document fresh-schema startup, Java/Node prerequisites, DB port, config including formula parameters/UTC+8, student/reviewer import/default password, schedule maximum, presenter absence before class, mode selection, submit/conclude order, repeat-safe attendance, grade precedence, leave approval deadline, override consequences, export format and annual reset procedure. Link the three authoritative specifications; remove instructions to grade before attendance or delete disqualified reviewers.
- **Dependencies:** T01 decisions and stable T10/T12/T13 contracts. Draft alongside earlier increments; finalize after endpoints work.
- **Acceptance criteria:** A TA can follow exact requests for voting, roll call and no class without reading source. Manual explicitly limits overrides to eligible support-based 60s with valid ballots, requires full reviewer grading before overrides, forbids full reviewer regrading afterward, and excludes absence/leave approval after a valid same-week ballot. No-class examples retain scheduled presenters' 0/NULL grades but create no reviewer absences or grades. Null leave grades and one-decimal half-up display/export are explained without implementing semester-average logic. Examples show current fields and responses, not the previous scores-array/presenter-specific reviewer grades. No reset command silently targets a shared database.
- **Verification:** Execute every documented request against a dedicated fresh local database in manual order using fictional student data. Check all examples/links and compare exported files. Have a review pass trace steps back to specifications; report discrepancies rather than creating new procedural rules.

- **Logging manual:** Explain host/container log locations, configuration and how administrators examine a failed operation using timestamp/week/error information. Chinese or English diagnostics are allowed; examples contain no real credentials.

### T15 — Perform release-level acceptance walkthrough and record evidence

- **Status:** Complete on 2026-12-17. Release acceptance passed under the confirmed requirements/TA procedure; no application change was required and private YAML remains unchanged. No production deployment was performed.
- **Evidence:** [Release acceptance report](t15-verification.md), [structured results](t15-acceptance-results.json) and [staged runtime assertions](t15-acceptance.ps1): 131 backend unit + 176 PostgreSQL integration cases, 11 frontend tests/lint/build, packaged image/browser checks, 20 Python-reference cohorts, 737 traced scripted API requests, three browser submissions, 35 parsed exports and real packaged failure/rollback/log-recovery acceptance passed.

- **Scope:** Exercise the integrated system and record results against the requirements matrix below. Use only synthetic reviewers and presenters. Run focused suites introduced by prior tasks plus the normal backend/frontend/package checks; avoid repeating already-passed unrelated suites without a reason.
- **Dependencies:** T01–T14 complete; all policy decisions affecting shipped behavior resolved.
- **Acceptance criteria:** All agreed modes, grades, workflow order, API permissions and exports work from an empty database. Formula parity and the absence of z-score filtering are demonstrated. No application artifacts or docs claim unperformed checks. Any unsupported assumption violation is reported as such, not given a fabricated fallback grade. No production deployment is implied.
- **Verification:** `./mvnw.cmd test` and `./mvnw.cmd package` from the backend on Windows; `npm run build` and `npm run lint` from the frontend; isolated PostgreSQL integration tests and packaged SPA smoke check. Follow T14 for a representative >50-reviewer voting week and subsequent weeks yielding first/second absence, plus roll call, no class, same-week leave, TA override and export. Record commands, toolchain versions, fixture IDs, expected/actual results and remaining issues.

- **Operational logging acceptance:** Trigger a representative workflow failure in the packaged host/container walkthrough. Confirm persisted logs remain accessible from the administrator's machine after the request ends, contain useful diagnostics, redact secrets and agree with the manual; confirm transaction rollback.

### T16 — Verify capacity and stress behavior for up to 200 reviewers

- **Status:** Complete on 2026-12-17. All original latency/correctness targets passed on the recorded 8-CPU/2-GiB application and 2-CPU/1-GiB database limits. No application change or private configuration change was required; no production deployment performed.
- **Evidence:** [T16 verification](t16-verification.md), [structured results and artifact hashes](t16-acceptance-results.json), [environment lifecycle](t16-environment.ps1), [load harness](t16-stress.mjs) and [independent verifier](t16-verify.py). 65,786 scripted requests, a 15-minute 200-session soak, five-minute recovery, 35 parsed exports, four 200-reviewer Python-reference cohorts and 3,614 independent checks passed. First-save burst p95 336.5 ms; login surge p95 2,429.7 ms; steady-load save p95 32.5 ms; zero unexpected errors/timeouts. Temporary owned containers/network/tokens were removed; logs, snapshots and timings retained.
- **Scope:** Add a repeatable load-test harness and release acceptance evidence for the packaged frontend/backend with isolated PostgreSQL and 200 synthetic reviewer accounts. Cover login, weekly context, first submission, replacement/retry, draft restoration, roll-call comments, weekly conclusion, presenter-only recalculation and all five exports. Keep private `application.yaml` unchanged; use a separate synthetic configuration and disposable database. Performance fixes, if required, must preserve existing contracts and grading rules.
- **Dependencies:** T01–T15 complete; a documented representative deployment environment, resource limits and load-generator setup. Record CPU, memory, JVM/database/pool settings, software versions and network placement so results are reproducible. Report load-generator saturation separately from server capacity.
- **Workload:** Stage concurrent active sessions at 50, 100 and 200; use fixtures with >50 eligible voting reviewers and each of 2, 3 and 4 participating presenters. At 200, separately exercise a login surge, context reads and a synchronized first-save burst (all 200 requests launched within one second), followed by updates/retries. Run a 15-minute mixed read/save soak at 200 sessions, and a 200-reviewer roll-call scenario. Each session has its own authenticated identity. Use realistic comments within the existing limit and seeded ballots with independently computed expected results. Reuse representative browser checks for visible loading, successful save and restored data while the API load runs; 200 API sessions alone do not verify browser rendering.
- **Acceptance criteria — responsiveness:** Initial planning targets, rather than previously agreed service-level guarantees: p95 <= 2 seconds and p99 <= 5 seconds for context and submission requests; p95 <= 5 seconds and p99 <= 10 seconds for login. Measure end-to-end latency, including queues, across all scheduled requests; timeouts/failures cannot be dropped from the report. Each conclusion, presenter recalculation and individual export must complete within 10 seconds for the 200-reviewer fixture. Report endpoint/scenario sample counts, throughput, p50/p95/p99/max, timeouts and error rates separately; do not hide the submission burst in aggregate averages. Record any proposed target revision explicitly before treating acceptance as passed.
- **Acceptance criteria — correctness and stability:** Zero unexpected HTTP errors, timeouts, deadlocks or connection exhaustion in valid workloads; no lost acknowledged saves, duplicate reviewer/week rows or cross-user data. Deliberate invalid-request checks report expected 4xx separately. Reconcile every acknowledged final submission with persisted/read-back data; verify attendance, qualification, NULL/direct grades, support values and presenter grades against independent expected results. Parse all exports and compare exact rows/precision/NULL handling. Monitor CPU, memory/GC, database connections and logs through the soak and a five-minute recovery observation; no crashes, leaks indicated by continued growth under steady load, stuck requests or restart needed. After the peak, repeat ordinary save/read operations and confirm the context/save latency targets still pass.
- **Verification:** Run the harness against the packaged application, recording reproducible commands, seed, actual achieved concurrency, per-scenario assertions, resource time series and sanitized results in a T16 report. Follow TA sequencing: finish submissions before conclusion, apply eligible overrides only afterward, then use presenter-only recalculation and exports. Verify that 200-row grading includes only final-grade-100 ballots and preserves existing absence/leave rules; no new fallback or workflow-state policy. Run focused regressions for any fixes, then rerun affected load scenarios. Mark T16 complete only when the documented targets and correctness checks pass; retain failures/limitations honestly. No production load or deployment is implied.

## 6. Cross-increment acceptance matrix

| Requirement | Owner tasks | Evidence | Acceptance status |
| --- | --- | --- | --- |
| Seven tables, composite keys, integer weeks, no L/counter | T03/T13 | Fresh PostgreSQL schema metadata and repository tests | PASS — Seven-table suite and final runtime metadata |
| Roster/reviewer identity and hashed default/reset password | T04 | Import and authentication tests | PASS — Roster/password suite; 64 reviewers retained |
| Same-week participating presenter set; registration maximum | T05/T10 | Context and registration API checks | PASS — Context and fifth-person 409 rejection |
| Exactly one best/worst; B inferred; roll-call null choices | T05/T11 | Backend rejection tests and UI interaction walkthrough | PASS — Three/four-person UI, distinct choices and implicit B |
| Repeated absence checks safe; qualification not deletion | T06/T09 | First/second/repeat/leave workflow tests | PASS — Consecutive-week absences, stale-token denial and leave restoration |
| Reviewer 0 / NULL / 75 / 60 / 100 precedence | T07/T09 | Decision-table cases, exact support threshold boundary | PASS — Real 0/NULL/75/60/100 outcomes |
| Python support parity, one pass, no stored L | T07 | Common deterministic fixture outputs and schema inspection | PASS — 20 cohorts, 1,253 oracle results; max error 1.11e-16 |
| Final-grade-100 ballot filter, no z-scores | T08/T09/T13 | Override/differential tests and live-call reference scan | PASS — Rare reversed overridden ballot included; old paths absent |
| Common shift, default/configured T, no shift for direct grades | T08/T09 | Numerical tests and persistence comparison | PASS — 85→90 and configured 85→92; no accumulated shift |
| UTC+8 independent of host/browser timezone | T02/T05/T12 | Boundary clock tests and timestamp/CSV round trip | PASS — EST container; API/browser/CSV +08:00 and boundary tests |
| No-class reviewer protection; roll-call 100 | T06/T09/T11 | API/workflow/UI walkthrough | PASS — Real roll call and both no-class branches |
| Administrator-accessible workflow error logs; Chinese or English diagnostics | T09/T10/T12/T14/T15 | Configured UTF-8 file capture, host/container access, context/redaction and rollback checks | PASS — Packaged failure, full rollback, sanitized persisted log and recovery |
| Traditional Chinese and Taiwanese UI wording, including accessible labels | T11/T15; existing-component follow-up complete | Locale/text review, frontend build and lint | PASS — Packaged desktop/mobile locale and accessible labels inspected |
| Nullable exports and correct CSV quoting | T12 | Parsed export fixtures | PASS — 35 runtime exports plus all CSV edge integration cases |
| Revised TA order and annual empty-schema operation | T14/T15 | Executed runbook and packaged startup evidence | PASS — Fresh target and manual workflow followed across simulated weeks |
| Up to 200 concurrent reviewers, submission burst and sustained load | T16 | Reproducible load harness, latency/resource report, data/formula/export reconciliation | PASS — 50/100/200 stages, synchronized burst, 15-minute soak, five-minute recovery, real browser and full data reconciliation; measured independently of T15 |

### Website language follow-up — 2026-12-13

Added the explicit Traditional Chinese/Taiwan wording requirement in section 1 and T11 acceptance/verification criteria. Localized existing account/form/header/theme text, button/field/dialog labels and accessible names; changed 反饋 to 回饋 and standardized 本週/身分/預設密碼. HTML now declares zh-Hant-TW and the MUI theme uses zhTW defaults. NCU remains an allowed English acronym in the sign-in heading; its year comes from the public GET /api/info/semester response, derived from date.semesterStartDay in application.yaml, with no fixed-year/current-year fallback. Proper names, A/B/C symbols, API identifiers and user-provided data keep their canonical values. This is a wording/locale follow-up only; the T11 functional redesign and T06 remain pending.

Verification: TypeScript-checked npm run build passed; npm run lint passed with zero errors and the existing AuthContext fast-refresh warning. Vite retains its existing bundle-size warning. Source review covered JSX text, labels, dialogs, errors, mobile views and theme menus; proper names and A/B/C symbols are intentional exceptions.


Semester-year follow-up: restored the NCU acronym and replaced the fixed 2025 heading with the configured semester start date's calendar year. GET /api/info/semester is public so it works before login. Configuration-binding/controller tests verify numeric years for both 2025 and 2031, independently of the current year. All 46 backend unit tests, the frontend production build and lint passed (existing warnings only). Private application.yaml was not edited.

### Operational error logging requirement — 2026-12-13

Added rule 17, implementation/verification responsibilities in T09/T10/T12, administrator instructions in T14 and packaged acceptance in T15. This is a plan-only update; logging code and private configuration are unchanged, and T06 remains unstarted.

## 7. Completion status

T01–T16 are complete. The implemented system and revised TA manual passed the recorded release-level acceptance walkthrough, regression checks, formula parity, packaged UI/API/export and failure/rollback/logging verification. The added 200-reviewer capacity requirement passed its separate measured bursts, sustained-load/recovery and correctness checks on the documented resources. The three authoritative requirement documents, private configuration and original Python reference remain unchanged.

No production deployment was performed. The local packaged artifacts and acceptance evidence are available for review; no further task is pending in this plan. T16 adds repeatable test tools and evidence, with no application code change. Capacity results are specific to the recorded hardware/workload and do not claim production WAN or smaller-host performance.

# Post-T16 release review

Reviewed 2026-12-17 (UTC+08:00), on `dev` at `c047fca`.

**Release decision.** Hold rollout to real reviewers until account activation and recovery use a safe credential process. Treat spreadsheet import of student comments as a rollout condition if TAs use a spreadsheet to review them. The recorded T15 release walkthrough and T16 capacity acceptance remain valid for their synthetic workload.

## Before rollout

### R01 · Blocker · Shared reviewer credentials on creation and reset

`StudentService.java:56–59` and `PasswordService.java:30–33` set the same documented initial password. `AuthController.java:46–49` issues a regular reviewer token after authentication. Students can vote without changing that password. BCrypt protects stored hashes and leaves the shared sign-in credential usable. This is consistent with T01's confirmed policy and still blocks rollout to real accounts. Password changes and TA resets also leave existing reviewer tokens valid until their one-hour expiry (`JwtUtil.java:13–23`, `JwtAuthFilter.java:15–25`).

Approve a secure activation and recovery flow, such as per-account single-use credentials with activation before voting. Include session revocation on recovery and test create, import, reset, and ordinary login. [CISA secure-by-design guidance](https://www.cisa.gov/sites/default/files/2023-10/SecureByDesign_508c.pdf#page=30).

### R02 · Conditional blocker · Student comments in spreadsheet imports

`ExportDataService.java:48–52` preserves student comments in the submissions CSV, and `CsvWriter.java:37–43` applies normal CSV quoting. Spreadsheet software can interpret imported user-controlled text as formulas. T15/T16 verified raw CSV fidelity using parsers. Before using spreadsheets for comment review, document and validate a text-only import for the TA's spreadsheet tool or supply a spreadsheet export with explicit text cells. Preserve the raw CSV contract for programmatic consumers. [OWASP CSV injection guidance](https://community.owasp.org/attacks/CSV_Injection).

### R03 · Pre-release dependency update · pgJDBC 42.6.0

`apps/SE-form-backend/pom.xml:44–48` pins pgJDBC 42.6.0. The driver maintainer lists security fixes after that version, including CVE-2026-134844 and CVE-2026-134845. Applicability depends on the deployed database permissions and connection configuration. Upgrade to a patched driver and rerun the PostgreSQL profile and packaged startup before deployment. [pgJDBC 42.7.15 release notes](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/).

## Functional inconsistencies

### R04 · Password-reset route exposes a legacy form

`App.tsx:23` and `docs/development.md:253–255` expose `/user/password/reset`. `ResetPassword.tsx:44–73` expects an emailed token and submits `newPassword`. `PasswordController.java:35–40` requires an authenticated TA and the `studentId` payload. The sign-in page's existing forgot-password dialog correctly directs reviewers to the TA. T15 checked SPA route delivery and the TA reset API. Replace the legacy page with the existing TA guidance or retire the route, and verify the direct URL in a browser.

### R05 · Draft restoration misses a same-second replacement

`CourseTime.java:34–35` truncates submission times to seconds. `voting.ts:7–17` checks that timestamp alone when deciding whether a draft is based on the current saved ballot. A synthetic call to `restoreDraft` with a changed saved comment and the same timestamp returned the older local draft. The backend row still holds the newer save until another PUT. Compare a server revision or the saved ballot content together with the timestamp, and keep the seconds-precision API/CSV format. Add this case to the draft tests.

### R06 · Out-of-order conclusion can roll back current reviewer eligibility

The conclusion endpoint accepts a positive week. `AttendanceService.java:61–70,92–96` counts absences through that supplied week and overwrites the single current `Reviewer.isQualified` value. If a reviewer has one unexcused absence through week 1 and a second in week 2, repeating week 1 conclusion after week 2 can set current qualification to true. The student ballot service reads that value directly. This follows from source inspection. The manual says to finish submissions before conclusion and excludes late appeals and post-override regrading, but does not plainly tell TAs to avoid replaying older conclusions after processing a later week. Document chronological operation and put the case in the workflow regression suite. Confirm the desired behavior for historical reruns before changing grading or qualification policy.

## Documentation and repeatability

### R07 · Current guides retain obsolete implementation status

`docs/attendance.md:102–107` still says legacy registration, grading and export callers await later tasks. `docs/database-schema.md:75–76` also refers to role checks and the four-presenter cap as future work. These are implemented. Update the guides to point to the current admin API and export documentation.

The PowerShell command in `t15-verification.md:147` also leaves the dotted Maven username and password arguments unquoted. The wrapper rejected the unquoted username property during this review. Quote each full `-D` argument as shown in `docs/database-schema.md:97`.

### R08 · T16's full verifier needs an external reference file and evidence format

`t16-verification.md:164–185` gives a machine-specific absolute path to an untracked Python reference. `t16-verify.py:21,51–54,255–258` requires that reference and machine-readable browser evidence. A fresh checkout alone cannot regenerate the full acceptance result. Document how an authorized contributor obtains the reference, verifies its recorded hash, and supplies the expected browser evidence fields. Preserve the recorded T16 result and original external reference.

## Verification

- Frontend: 11 tests passed. Lint and the TypeScript/Vite production build passed with one Fast Refresh warning and a bundle-size advisory.
- Backend: 131 unit tests and 176 integration tests passed against a disposable PostgreSQL 18 instance with Mockito loaded as a JVM agent. The first integration attempt exhausted its 20-connection limit. The full profile passed against a fresh database with a 100-connection limit, and the temporary server shut down.
- Retained acceptance evidence: all 76 T16 manifest entries matched their recorded size and SHA-256. The retained T15 image JAR matched the recorded T16 JAR hash. Its archive contains the compiled frontend, the public configuration example and pgJDBC 42.6.0. Git reports no changes since T15's tested source commit in application sources, build files or middleware.
- Docker API access was denied in this session. The packaged PostgreSQL 14 walkthrough and 200-reviewer load test rely on the retained T15/T16 evidence.
- The private `application.yaml` was left untouched. No production environment or real student account was used.

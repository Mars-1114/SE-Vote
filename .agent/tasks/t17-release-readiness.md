# T17 — Resolve post-T16 release findings

**Status** Implementation, Excel import and packaged soak verified. Full T16 acceptance remains pending browser evidence from the soak.

**Findings** [Post-T16 release review](post-t16-release-review.md)  
**Baseline** [T01–T16 implementation plan](grading-redesign-implementation-plan.md)

The confirmed workflow uses the shared initial password `000000`, a required first-login password change, and TA-assisted recovery after an ownership check by email. Late conclusion remains available. TAs review comments in Excel and the application still exports CSV.

The shared password leaves an account claimable before the intended student completes the first password change. The first-login restriction prevents ballot access with the shared password and the recovery process revokes prior sessions.

## Work and acceptance criteria

| Finding | Pending work | Acceptance criteria |
| --- | --- | --- |
| R01 · Reviewer activation and recovery | Retain the initial default and require reviewers to change it before voting. After verifying a request from the roster email, the TA sets an individual temporary password and provides it privately. | Both initial and reset sessions are limited to identity lookup and password change. Repeated use of the default as a replacement is rejected. Superseded credentials and prior reviewer sessions cease to authorize requests. Verify single creation, bulk import, activation, login and TA reset. |
| R02 · Spreadsheet comment review | Document text-only Excel import, with PowerShell as another way to read the same export. | Verify with synthetic comments that Excel displays the content as literal text. The existing raw CSV schema and round-trip content remain intact. |
| R03 · pgJDBC update | Select a patched driver, rebuild the package and verify the target PostgreSQL configuration. | The built artifact contains the selected driver. The full PostgreSQL integration profile and packaged startup with a synthetic configuration pass. |
| R04 · Legacy password-reset page | Align the direct reset URL, sign-in help and docs with the agreed R01 recovery flow. | A browser check from the direct URL and from sign-in reaches the documented recovery guidance or workflow. The TA reset API still enforces authorization and accepts its documented payload. |
| R05 · Same-second draft replacement | Use a revision or the saved ballot content to check whether the draft still matches the server save. | A stale draft yields to changed server content even when the timestamps match. Drafts based on the current save still restore. API and CSV timestamps retain second precision. |
| R06 · Historical conclusion | Allow older weeks to be concluded and use the latest graded reviewer week for live qualification. Keep the existing procedure for grade overrides. | A PostgreSQL regression covers an earlier conclusion requested after a later week disqualifies a reviewer. Earlier grades use the earlier attendance cutoff, current qualification accounts for later absences and later stored grades remain unchanged. |
| R07 · Current guides and PowerShell | Update attendance and database guides to describe shipped behavior. Correct the quoting in the T15 Maven command. | Guides link to current admin and export operations. The documented PowerShell invocation passes each dotted Maven property as one argument. |
| R08 · T16 reproduction | Document authorized access to the external reference, the hash check, and the browser evidence fields. Parameterize the documented reference path. | Another authorized contributor can identify the exact reference and supply the required browser evidence without a machine-specific path. The original reference and recorded T16 acceptance evidence are preserved. |

## Verification and handoff

- Use synthetic accounts, a separate runtime configuration and a disposable PostgreSQL database. Leave the private `application.yaml` untouched.
- Record results for each acceptance criterion. Run the relevant frontend and backend checks, the packaged smoke test and the affected T16 login and voting scenarios. Record the tested versions and any deployment-specific conditions.

### 2026-12-17 checkpoint

| Finding | Result |
| --- | --- |
| R01 | Awaiting the choice of activation and recovery workflow. Remains a rollout blocker. |
| R02 | Documented PowerShell text review. A synthetic comment resembling a formula retained its exact content, including a line break, comma and quote. The leading-zero reviewer ID survived import. Spreadsheet-specific verification depends on the TA workflow. |
| R03 | Updated to pgJDBC 42.7.15. Verified the dependency in the packaged app and exercised it against an isolated PostgreSQL 18 installation. Docker access was denied, so the deployment image and PostgreSQL 14 target still need verification. |
| R04 | Both the old reset URL and the sign-in help button opened the same localized TA contact dialog in the packaged app. Existing TA reset API tests passed. Integrate final activation guidance after R01. |
| R05 | Draft restoration now compares the saved ballot content and timestamp. The regression covers a changed comment or choice within the same second. Older drafts with a timestamp-only saved baseline are discarded because their saved content cannot be verified. |
| R06 | Documented chronological conclusion. Awaiting the policy decision for historical reruns before changing the grading workflow and adding the PostgreSQL regression. |
| R07 | Updated the live guides and quoted the Maven properties in the recorded PowerShell command. The quoted form worked during the PostgreSQL run. |
| R08 | Documented the supplied reference path, hash verification and browser evidence fields. Confirmed the PowerShell block parses. Retained T16 result and reference files were untouched. |

Frontend verification passed 12 tests, lint and the TypeScript/Vite production build. The backend passed 131 unit tests and 176 integration tests. The packaged app accepted 200 concurrent synthetic reviewer logins, 200 initial saves and 200 replacements, and returned exactly 200 latest submission rows. These were local bursts. The T16 soak was not repeated. The private configuration was untouched.

### Confirmed workflow results

- Updated the [account guide](../../docs/accounts.md), [TA manual](../../README.md) and roster examples. The packaged browser sent a new reviewer to password change on first login and redirected direct ballot navigation back to that page. PostgreSQL API tests covered forced password change, reset authorization, a new temporary password, session revocation and successful voting after re-login.
- Verified [the migration](../../apps/SE-form-backend/src/main/resources/db/t17-reviewer-credentials.sql) on a disposable T16 schema. It preserved an existing password hash and qualification, set the required change flag and assigned a credential version that survived reapplying the script. Fresh schemas include both columns.
- The historical-conclusion regression passed. Rerunning an older conclusion retained its historical result and preserved current disqualification after a later second absence. The later stored grades were unchanged.
- The final frontend passed 12 tests, lint and production build. The final backend passed 131 unit and 178 integration tests on PostgreSQL 18. The packaged TA Voting walkthrough generated and checked all five exports. A separate packaged run completed 200 forced password changes, 200 concurrent activated logins and 400 ballot saves, with 200 latest submission rows. The load harness now performs activation before timing regular sign-in on T17. The private configuration and retained T16 acceptance results were untouched.
- On 2026-12-18, the maintainer completed the Excel import test. The [TA import instructions](../../docs/exports.md#csv-semantics) document text-only import through Excel's Data > From Text/CSV and Google Sheets as an alternative.
- The maintainer's 2026-12-18 run recorded passing prepare, soak, recovery and finish phases for `se-vote:t17` using the PostgreSQL 14 environment. The soak completed 60,065 requests in 906.5 seconds at up to 200 in flight, with zero unexpected HTTP errors or failed assertions.
- The supplied `docs/revised_support.py` matches the recorded T16 SHA-256. The independent verifier passed 2,199 available-evidence checks, including all 35 CSV exports. The run has no `browser-evidence.json`, which is required for full T16 acceptance.

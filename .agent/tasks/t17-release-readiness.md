# T17 — Resolve post-T16 release findings

**Status** Pending  
**Findings** [Post-T16 release review](post-t16-release-review.md)  
**Baseline** [T01–T16 implementation plan](grading-redesign-implementation-plan.md)

Hold rollout to real reviewers until R01 is resolved. Complete the pgJDBC update and packaged verification before deployment. If TAs review submission comments in spreadsheets, validate their import or export workflow before they use it with student data.

## Work and acceptance criteria

| Finding | Pending work | Acceptance criteria |
| --- | --- | --- |
| R01 · Reviewer activation and recovery | Agree on per-account activation and TA-assisted recovery before changing the T01 credential policy. Include revocation of existing reviewer sessions on recovery. | New and reset reviewers have no shared usable sign-in credential. Voting requires completed activation. Superseded credentials and pre-recovery sessions cease to authorize requests. Verify single creation, bulk import, activation, login and TA reset. |
| R02 · Spreadsheet comment review | If spreadsheets are used, document a text-only import for the TA's actual tool or provide a spreadsheet export with explicit text cells. | Verify with synthetic comments that the supported spreadsheet workflow displays student content as inert text. The existing raw CSV schema and round-trip content remain intact. Record the verified tool and workflow, or record that spreadsheet review is outside the deployment workflow. |
| R03 · pgJDBC update | Select a patched driver, rebuild the package and verify the target PostgreSQL configuration. | The built artifact contains the selected driver. The full PostgreSQL integration profile and packaged startup with a synthetic configuration pass. |
| R04 · Legacy password-reset page | Align the direct reset URL, sign-in help and docs with the agreed R01 recovery flow. | A browser check from the direct URL and from sign-in reaches the documented recovery guidance or workflow. The TA reset API still enforces authorization and accepts its documented payload. |
| R05 · Same-second draft replacement | Use a revision or the saved ballot content to check whether the draft still matches the server save. | A stale draft yields to changed server content even when the timestamps match. Drafts based on the current save still restore. API and CSV timestamps retain second precision. |
| R06 · Historical conclusion | Confirm whether older weeks may be rerun and document the chronological workflow. Apply the agreed behavior without reopening grading or override policy. | A PostgreSQL regression covers an earlier conclusion requested after a later week disqualifies a reviewer. The later qualification remains effective, and the established handling of grades and overrides is preserved. |
| R07 · Current guides and PowerShell | Update attendance and database guides to describe shipped behavior. Correct the quoting in the T15 Maven command. | Guides link to current admin and export operations. The documented PowerShell invocation passes each dotted Maven property as one argument. |
| R08 · T16 reproduction | Document authorized access to the external reference, the hash check, and the browser evidence fields. Parameterize the documented reference path. | Another authorized contributor can identify the exact reference and supply the required browser evidence without a machine-specific path. The original reference and recorded T16 acceptance evidence are preserved. |

## Verification and handoff

- Use synthetic accounts, a separate runtime configuration and a disposable PostgreSQL database. Leave the private `application.yaml` untouched.
- Record results for each acceptance criterion. Run the relevant frontend and backend checks, the packaged smoke test and the affected T16 login and voting scenarios. Record the tested versions and any deployment-specific conditions.

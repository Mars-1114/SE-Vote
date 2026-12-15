# T11 verification — 2026-12-15

T11 is complete. T12 has not started. Application changes are limited to the React frontend; backend code, schema, authoritative grading/model specifications and private YAML are unchanged.

## Implementation

- Loads integer current week and authenticated weekly context. The server supplies mode, participating presenters, qualification and saved submission. Loading, context errors, no class and disqualification have separate views.
- Voting presents two accessible radio groups: one best and one different worst, with swap/clear controls. All other participating presenters are implicit B. Roll call has only instructions and optional comment, with explicit null choice IDs.
- Sends only bestPresenterId, worstPresenterId and comment through PUT /api/weeks/{week}/submission. Shows the returned submission and server UTC+8 timestamp; supports editing/replacing it.
- Drafts use reviewer/week/mode keys, validate restored content and selected IDs, and defer to a changed server submission timestamp. Mode changes and qualification denial remove obsolete drafts. Logout/account replacement clears new and legacy draft keys. Unavailable/malformed storage does not block the workflow.
- Rechecks context on window focus or explicit refresh. Cancels obsolete context loads and ignores results after editor unmount; never exposes context belonging to a previous authentication token. Network submission failures retain the draft; INVALID_BALLOT, REVIEWER_DISQUALIFIED and NO_CLASS discard the rejected draft and reload context with a visible reason.
- Retains theme and account navigation, localized Traditional Chinese labels and responsive layout. The fixed header no longer covers form controls on mobile. Removes old quotas, score arrays, client timestamps, global alerts from Axios, old presenter fetching and obsolete distribution/rejection wording.
- No numerical grade view was introduced: there is no client grade rounding or NULL-to-zero conversion. Backend display-grade contracts remain the source for any future grade display.

## Automated verification

From apps/react-app with Node 24.20.0:

- npm test: **11 passed** using built-in node:test, no added dependencies. Covers all supported presenter counts; missing/same/outside choices; compact payload; roll-call nulls; no-class/qualification guards; reviewer/week/mode namespaces; malformed/incomplete/stale drafts; changed server submission; UTF-16 comment boundaries; mode/qualification cleanup; logout cleanup; unavailable storage.
- npm run build: **passed**, TypeScript checking and production Vite build.
- npm run lint: **passed**, zero errors. Existing AuthContext fast-refresh export warning remains.
- Existing bundle-size advisory remains (approximately 538 kB minified). No dependency upgrades.
- Static scan found no live old presenter/form-processing request, quota UI, score-array payload or browser submission timestamp. Legacy storage names remain only for cleanup.
- git diff --check and private YAML SHA-256 comparisons passed.

## Real API browser walkthrough

Used the existing verified T10 packaged backend, classpath application-example.yaml with synthetic command-line settings, frontend VITE_API_BASE=http://localhost:18091, and fresh PostgreSQL 14 container se-vote-t11-db-1215 labelled se-vote.task=T11. No private configuration or user database was loaded. Semester start was 2026-12-14, making the current fixture week 1.

Created fictional daytime reviewer IDs 115502001–115502006 and separate in-service presenter IDs 115502101–115502104. Roster and schedule setup used real admin APIs. Controlled fixture SQL mutations simulated context changes while a ballot remained open; these are boundary tests, not proposed TA procedure changes.

| Check | Observed result |
| --- | --- |
| Zero scheduled presenters | Authoritative no-class message; no vote/comment submission |
| Two presenters | Missing choices blocked; same person disabled in opposite group; swap works |
| Voting draft | Selections, comment and final step restored after full reload |
| Real voting PUT | Success with best=115502102, worst=115502101, multiline Chinese comment and server +08:00 timestamp |
| Mobile 390×844 | Stacked choices and mobile summary drawer; controls clear fixed header after correction |
| Desktop 1280×900 | Desktop summary and side-by-side choice groups |
| Logout/reviewer isolation | Reviewer 6 starts with empty choices after reviewer 5 logout; header identity changes |
| Three and four presenters | Correct full option lists; implicit B shows remaining presenters |
| Stale presenter choice | Backend INVALID_BALLOT; warning retained; fresh context removes absent presenter and clears rejected choices |
| Qualification changed during voting | Backend REVIEWER_DISQUALIFIED; qualification denial replaces the ballot |
| Roll-call mode | No voting page/radio groups, optional comment, successful submission |
| Persisted payload check | Reviewer 6 row has SQL NULL best/worst IDs; reviewer 5 has compact best/worst IDs |
| Submission connection failure | No success; unsent comment preserved and retry remains possible |
| Context connection failure | Explicit connection error/retry, never no-class or stale form |
| Backend restarted / retry | Same draft restored; successful replacement saved; full page reload restores server submission |
| Slow context (paused test DB) | Explicit localized loading indicator, no stale form |
| All presenters absent | Authoritative no-class view hides prior submission controls |
| Account navigation | Password page opens and return to form restores server submission; no password changed |
| Final logout | Returns to sign-in; test browser tab closed; viewport override reset |

Only the owned test backend/frontend processes were stopped after command-line ownership checks. The labelled disposable database and its anonymous volume were removed. Browser verification used the real canonical APIs; the hardcoded remote proxy and obsolete mock server were not contacted. The backend suites were not rerun because backend source and packaged artifact did not change; T10 backend evidence remains recorded in the plan.

## Local verification setup

For subsequent frontend checks, run a dedicated backend with example configuration and an isolated fresh schema as documented by earlier tasks. Before npm run dev, set VITE_API_BASE to that backend's local origin (PowerShell: $env:VITE_API_BASE='http://localhost:18091'). Open http://localhost:5173. Do not omit this override while the legacy remote Vite proxy awaits T13 cleanup.

The revised TA manual remains T14. Exports remain T12; no export implementation was changed.

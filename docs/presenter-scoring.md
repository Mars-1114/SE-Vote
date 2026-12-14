# Presenter weighted averages and weekly adjustment (T08)

PresenterScoreCalculator implements the [presenter grading formula](grading/presenter-grading.md)
as a pure voting-mode calculation. PresenterScoreConfig exposes it as a Spring
bean using validated grading.scores and grading.presenter-target, defaulting to
A=100, B=85, C=70 and target=90. No private YAML changes are required.

## Input and output

calculate(participatingPresenters, finalBallots) takes the common ordered set of
2–4 participating presenter IDs and FinalBallot(reviewerId, choices, grade) rows.
The grade is the reviewer's final weekly grade, including a TA override where
applicable. No override flag or re-evaluation of reviewer support is needed.
Each reviewer may appear only once. IDs remain strings, including leading zeros.

Only grade exactly 100 contributes. Other finite grades and NULL are excluded
before reading their choices, so absent/disqualified/approved-leave rows can have
no ballot. A contributing reviewer must have two distinct choices from the common
participating set. The T05 VotingChoices helper reconstructs implicit B for every
other participating presenter.

This calculator is voting-only. A no-class/roll-call presenter set is invalid;
a grade-100 row with null/invalid choices also fails instead of entering a voting
average. Absent presenters must not be in the supplied participating set; choices
outside that set are rejected. No zero-contributor fallback grade is invented.
There must be at least one valid contributing ballot. The production assumption
of more than 50 participating reviewers is unchanged; the number of contributing
grade-100 ballots can be smaller.

The immutable WeeklyResult contains contributingReviewers, adjustment and the
presenters in supplied order. Each presenter item has presenterId, rawGrade and
grade. Raw scores and adjustment are internal calculation evidence, not new
database columns or public grade-response fields. All numeric values remain
unrounded doubles. The calculator has no database, clock or mutable weekly state.

## Calculation

For each presenter, count A/B/C using only the contributing ballots. The weighted
average is equivalent to sum(P_x * configured score_x); the implementation sums
the weighted vote counts then divides once by the contributor count. This avoids
introducing probability-division drift before the target comparison, without
rounding or adding a comparison tolerance.

After computing every raw grade from the original ballots:

    adjustment = max(0, target - max(raw grades))
    final grade = raw grade + adjustment

The same adjustment applies to every participating presenter. With default
settings, raw 88/85/82 becomes 90/87/84. A maximum equal to or above target gives
zero adjustment. Ties and pairwise gaps are preserved. The default mapping gives
a raw group mean of 85 for any complete 2–4 presenter ballot cohort; custom
mappings are computed directly without assuming B is the midpoint of A and C.

The new path never invokes the old per-presenter z-score filter. Every valid
grade-100 ballot contributes, including a rare opinion approved through override.
It also never starts from previously adjusted or display-rounded presenter grades.
When final reviewer grades change, call it again with the original ballots and
new final grades; the entire group and adjustment are recomputed from scratch.

## Remaining integration

T09 now selects the same-week participating presenters and joins original
submissions with final ReviewerGrade rows, then persists Result.grade as the final
unrounded PresenterGrade value. T09 separately handles presenter absence/leave,
roll-call grades, conclusion, leave correction and override orchestration.
Those direct grades must not enter this calculator's maximum or adjustment.

T08 does not add endpoints, grade writes, override handling or attendance changes.
T09's [service orchestration](weekly-grading.md) is implemented. Public APIs/exports will format grades to one decimal with
half-up rounding at their output boundary; this calculator performs no formatting.
Existing legacy grading callers remain behind their fail-fast persistence boundary
until their scheduled replacement and T13 cleanup.

## Verification

PresenterScoreCalculatorTest checks:

- Default 88/85/82 -> 90/87/84 with 60 contributing reviewers; 2/3/4 presenter
  cohorts, default raw mean, ties and unchanged pairwise gaps.
- Max below/equal/above target, including neighboring floating-point target
  values, full raw precision and fractional configuration values.
- Custom A/B/C mappings and target, including an asymmetric mapping whose B is
  not the midpoint of A and C.
- Exact grade-100 inclusion and exclusion of NULL, 0, 60, 75 and near-100 grades;
  invalid/absent/cross-week choices, no-class/roll-call input and no contributors.
- Override 60 -> 100 inclusion and fresh group recalculation from original ballots,
  preserving earlier output and never rerunning reviewer supports.
- A 61-reviewer fixture with one reversed grade-100 ballot whose absolute legacy
  z-score exceeds 2.5: the new weighted result retains that ballot and differs
  from the old filter's 100/70 result.
- Immutable output, input-order invariance, independent concurrent calls and
  invalid/duplicate reviewer input rejection.

PresenterScoreConfigTest checks defaults and configured map/target using isolated
contexts without a database or private YAML. The ordinary Maven suite runs these
alongside the T07 Python parity checks. The postgres-tests profile additionally
verifies the complete application wiring and existing account, ballot, attendance
and schema behavior with the new bean. Follow [database-schema.md](database-schema.md)
for disposable test database instructions.

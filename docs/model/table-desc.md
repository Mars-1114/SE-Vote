# Database Table Description

> version **1.0**, created by **嚴偉哲(@Mars-1114)**

## Student
Students enrolled for this course.

**[PRIMARY KEY]**
`studentId`

**[COLUMNS]**
- `studentId` - [*string*] - ID of the student.
- `name` - [*string*] - The name of the student.
- `classType` - [*boolean*] - `0`: In-service; `1`: Daytime
- `email` - [*string*] - The email of the student.

## Presenter
The presenters (In-service students) of this course.

**[PRIMARY KEY]**
`(presenterId, week)`

**[FOREIGN KEY]**
`presenterId` (references `studentId` from `Student`)

**[COLUMNS]**
- `presenterId` - [*string*] - ID of the presenter.
- `week` - [*integer*] - The week of the class.
- `presentOrder` - [*integer*] - The order of presentation for the week.

## Reviewer
The reviewer of this course.

**[PRIMARY KEY]**
`reviewerId`

**[FOREIGN KEY]**
`reviewerId` (references `studentId` from `Student`)

**[COLUMNS]**
- `reviewerId` - [*string*] - ID of the student.
- `passwordHashed` - [*string*] - The hashed password of the reviewer.
- `isQualified` - [*boolean*] - The current eligibility for a reviewer to vote.

## PresenterGrade
Gradings for the presenters.

**[PRIMARY KEY]**
`(presenterId, week)`

**[FOREIGN KEY]**
`(presenterId, week)` (references `(presenterId, week)` from `Presenter`)

**[COLUMNS]**
- `presenterId` - [*string*] - ID of the student.
- `week` - [*integer*] - The week the presenter needs to present.
- `grade` - [*double*][***nullable***] - The grade for the presenter of the week.

## ReviewerGrade
Gradings for the daytime students.

**[PRIMARY KEY]**
(`reviewerId`, `week`)

**[FOREIGN KEY]**
`reviewerId` (references `reviewerId` from `Reviewer`)

**[COLUMNS]**
- `reviewerId` - [*string*] - ID of the student.
- `week` - [*integer*] - The week of the event.
- `supportA` - [*double*][***nullable***] - The support score for the reviewer's A (best) vote.
    - 0~1
- `supportC` - [*double*][***nullable***] - The support score for the reviewer's C (worst) vote.
    - 0~1
- `grade` - [*double*][***nullable***] - The grade for the reviewer of the week.
    - 0~100

## FormSubmission
The submission record for a reviewer in a week.

**[PRIMARY KEY]**
(`reviewerId`, `week`)

**[FOREIGN KEY]**
`reviewerId` (references `reviewerId` from `Reviewer`)
(`bestPresenterId`, `week`) (references (`presenterId`, `week`) from `Presenter`)
(`worstPresenterId`, `week`) (references (`presenterId`, `week`) from `Presenter`)

**[COLUMNS]**
- `reviewerId` - [*string*] - The reviewer submitting this form.
- `week` - [*integer*] - The week of the record.
- `bestPresenterId` - [*string*][***nullable***] - The presenter the reviewer thinks performs the best.
    - Must be different from `worstPresenterId`.
    - Must be non-null in voting mode.
    - Must be null in roll-call mode.
- `worstPresenterId` - [*string*][***nullable***] - The presenter the reviewer thinks performs the worst.
    - Must be different from `bestPresenterId`.
    - Must be non-null in voting mode.
    - Must be null in roll-call mode.
- `comment` - [*string*] - The comment of the reviewer.
- `submissionDateTime` - [*timestamp*] - The time of the submission.
    - Timezone is UTC+8.

## Absence
Record the absence of the student.

**[PRIMARY KEY]**
(`studentId`, `week`)

**[FORIEGN KEY]**
`studentId` (references `studentId` from `Student`)

**[COLUMNS]**
- `studentId` - [*string*] - The absent student.
- `week` - [*integer*] - The week of the record.
- `leave` - [*boolean*] - Whether the leave is approved.

# Assumption
1. Zero participating presenter means no class; one means roll call; two to four means voting.
2. No late-appeal once the week is passed.

# Work Flow
## 1. Initialization
- **TA** imports students to `Student`.
- **System** inserts reviewers to `Reviewer`. Set `Reviewer.isQualified` to `1` and the default password for all reviewers to be `000000`.
- **TA** imports weekly presenters list, **system** inserts presenters to `Presenter`.

## 2. Before Class
- **TA** marks which presenters are absent. This inserts the presenter to `Absence` with `Absence.leave = 0`.

## 3. During Class
- **Reviewers** submit their form and **system** stores them in `FormSubmission`.
    - If the number of rows of `Presenter` not in `Absence` is `1` (filter by `Presenter.week`), set `FormSubmission.bestPresenterId` and `FormSubmission.worstPresenterId` to be `null`.

## 4. After Class
- **TA** concludes the class, **system** checks which reviewers are not present given `FormSubmission.week` and adds them to `Absence` with `Absence.leave = 0`. Count the reviewer’s unexcused absences where `Absence.leave = 0` and `Absence.week <= the week being graded`. If the count is two or more, set `Reviewer.isQualified = 0`.
    - If key already exists in `Absence`, do nothing.
- **System** inserts rows to `ReviewerGrade` based on the following order (Initialize `ReviewerGrade.supportA` and `ReviewerGrade.supportC` to be `null`):
    - If `Reviewer.isQualified` is `0`, set `ReviewerGrade.grade` to be `0`.
    - If `Absence.leave` is `1`, set `ReviewerGrade.grade` to be `null`.
    - If the reviewer with `Absence.leave = 0` in the current week appears in `Absence`, set `ReviewerGrade.grade` to be `75`.
    - If the number of rows of `Presenter` not in `Absence` is `1` (filter by `Presenter.week`), set `ReviewerGrade.grade` to be `100`.
    - Otherwise, use the support score formula documented in [`/docs/grading/reviewer-grading.md`](/docs/grading/reviewer-grading.md).
- **System** inserts rows to `PresenterGrade` based on the following order:
    - If `Absence.leave` is `1`, set `PresenterGrade.grade` to be `null`.
    - If the presenter appears in `Absence` and `Absence.leave = 0`, set `PresenterGrade.grade` to be `0`.
    - If the number of rows of `Presenter` not in `Absence` is `1` (filter by `Presenter.week`), set `PresenterGrade.grade` to be `100`.
    - Otherwise, use the voting score formula documented in [`/docs/grading/presenter-grading.md`](/docs/grading/presenter-grading.md). (Includes only reviewers with `ReviewerGrade.grade` being `100`)
- **TA** can also review reviewer's `FormSubmission.comment` and update `ReviewerGrade.grade` to be `100`. This should trigger an update to the `PresenterGrade` as well.

## 5. Leave Approval
- If an absent presenter's leave is approved, set `Absence.leave` to `1` and update `PresenterGrade.grade` to be `null`.
- If an absent reviewer's leave is approved, do in the following order:
    - Set `Absence.leave` to `1`.
    - Recount unexcused absences through that week. The reviewer is qualified if the count is less than two; otherwise, disqualified. Update `Reviewer.isQualified`.
    - Update `ReviewerGrade.grade` accordingly.
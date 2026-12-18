# Weekly CSV exports (T12)

The five admin-only exports create server-side files from the new persistence
model. They do not calculate grades, detect absences, change qualification or
modify stored values. The [agreed contracts](../.agent/tasks/grading-redesign-implementation-plan.md#37-csv-exports-delivery-and-exact-schemas)
define delivery and column semantics. The [grading workflow](weekly-grading.md)
still determines when a TA should conclude, approve leave or override a result.

## Endpoint and response

POST /api/weeks/{week}/exports/{kind}, with an admin bearer token and **no body**.
Week is a positive 32-bit decimal integer. Supported kinds:

| Kind | Exact ordered header | Configured root | Row ordering |
| --- | --- | --- | --- |
| reviewer-grades | week,reviewerId,supportA,supportC,grade | csv.output-path.grades | reviewerId |
| presenter-grades | week,presenterId,grade | csv.output-path.grades | presentOrder, then presenterId |
| submissions | week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime | csv.output-path.forms | reviewerId |
| votes | week,reviewerId,presenterId,score | csv.output-path.records | reviewerId, then presentOrder/presenterId |
| absences | week,studentId,leave | csv.output-path.forms | studentId |

The server returns 201 only after the complete CSV has been published:

```json
{
  "week": 14,
  "kind": "reviewer-grades",
  "fileName": "reviewer-grades_20261210T150000+0800_aeb70b69-902b-4d4c-a840-16518fc07f47.csv",
  "relativePath": "14/reviewer-grades_20261210T150000+0800_aeb70b69-902b-4d4c-a840-16518fc07f47.csv",
  "rowCount": 60,
  "encoding": "UTF-8",
  "generatedAt": "2026-12-10T15:00:00+08:00"
}
```

rowCount excludes the header. relativePath is relative to the configured category
root and uses forward slashes; it never exposes an absolute host path. For the
example configuration, when launched in apps/SE-form-backend, grade files are in
apps/backend-output/grades/{week}, submissions/absences in forms/{week}, and raw
votes in records/{week}. The backend process needs write access to these roots.
No configuration key was added and private application.yaml is not modified.

Each filename combines kind, a fixed UTC+8 timestamp and a random UUID. The same
timestamp produces distinct files. Files are never appended. A week with no
matching rows produces the exact header followed by CRLF and rowCount=0.

GET on the new export path is unsupported. The old GET /api/export/... and
score-records routes remain retired. No browser download endpoint or absolute
path/body parameter is provided.

## CSV semantics

Files are UTF-8 without BOM, with comma delimiters and CRLF record separators.
Apache Commons CSV quotes fields containing commas, quotes or line breaks,
doubles embedded quotes and preserves comment text, including embedded CR/LF.

Nullable supports, grades and presenter choices are empty unquoted fields.
An empty comment is textual emptiness, not an absent submission. IDs remain
textual, including leading zeros; import ID columns as text in spreadsheet tools.

Review student comments as text. From PowerShell, set `$submissionsCsv` to the
path returned by the submissions export and read it with:

```powershell
Import-Csv -LiteralPath $submissionsCsv -Encoding utf8 |
    Format-List reviewerId, comment, submissionDateTime
```

For Excel, open a blank workbook and select **Data > From Text/CSV**. Choose
the submissions CSV, set file origin to **65001: Unicode (UTF-8)** and delimiter
to **Comma**, and choose **Do not detect data types**. If that option is absent,
select **Transform Data**, remove the automatically added **Changed Type** step,
and explicitly set all columns to **Text** before **Close & Load**. Keep this
review copy as an Excel workbook if you need to save it. The system export
remains CSV.

In Google Sheets, use **File > Import > Upload** and select the submissions CSV.
Choose **Comma** as the separator, clear **Convert text to numbers, dates, and
formulas**, and select **Import data**. [Google Sheets CSV import walkthrough](https://help.loyverse.com/help/how-open-csv-file-google-sheets).

Try a synthetic submission first. Confirm that `=1+1` displays as literal text,
a leading-zero reviewer ID keeps its zeros, and a multiline comment with commas
and quotes stays in one cell. In Excel, use **Data > From Text/CSV** each time to
keep student comments as text. [Microsoft Power Query data types](https://support.microsoft.com/en-us/excel/add-or-change-data-types-power-query).

Non-null grades are formatted once from their original stored double using
BigDecimal.valueOf(value).setScale(1, HALF_UP). Every grade has exactly one
fractional digit: 88.25 becomes 88.3, 88.24 becomes 88.2, and 88.249 becomes 88.2.
0.0, 100.0 and an empty NULL field remain distinct. Exporting does not round
database values. Support fields use Double.toString for locale-independent
round-trip precision. Weeks are decimal integers and leave is lowercase
true/false. Submission timestamps use yyyy-MM-dd'T'HH:mm:ss+08:00.

```csv
week,reviewerId,supportA,supportC,grade
14,001,0.4,0.5,100.0
14,002,0.2,0.3,60.0
14,003,,,
14,004,,,0.0
14,005,,,75.0
```

Reviewer exports contain all persisted outcomes, including approved-leave NULL
rows. Presenter exports include scheduled absentees with 0.0 or approved-leave
NULL, and follow schedule order. Missing results are not fabricated.
Re-exporting after a valid override observes the recalculated presenter group
and updated reviewer grade while preserving supports.

Submissions include all stored same-week rows. Roll-call best/worst fields are
empty. Raw votes expand every valid stored voting ballot over the common
participating presenter set, selecting A for best, C for worst and B for the
remainder. They include support-flagged ballots and do **not** filter on reviewer
grade=100 or current qualification. Invalid/stale or null-choice ballots do not
expand. Roll call and no class produce header-only vote files. For analytical
eligibility filtering, join the reviewer-grade/absence exports.

Absences include both roles and both leave flags. Present students have no
absence row. No password, hash, email, student name or credential column is
exported. No semester average is calculated.

## Completion and failures

The data reader materializes a read-only REPEATABLE_READ snapshot and finishes
its transaction before writing a file. The writer closes a temporary file in
the destination directory, then atomically moves it to its final .csv name.
Write/publication failures remove the temporary file when possible; no partial
file is published under a complete CSV name. A filesystem without atomic-move
support returns an error rather than publishing a partial file.

Persistence, I/O or publication failure returns 500 EXPORT_FAILED through the
standard localized error envelope, with no file metadata. The persisted
[operational log](backend-logging.md) records operation=export, kind, week, actor,
EXPORT_FAILED and sanitized cause/stack/SQL state. It omits exception messages,
private paths, SQL values, credentials and comment text. Check the configured log
and filesystem permissions before retrying.

Unsupported kinds, invalid weeks and nonempty bodies return 400 INVALID_REQUEST;
unauthenticated requests return 401, and non-admin callers return 403.

## Verification

CsvWriterTest parses escaped output and checks bytes, UTC+8 filenames,
same-second uniqueness, empty headers and cleanup after mid-write failure.
ExportServiceTest checks failure mapping and absence of filesystem work after
a failed database read. ExportApiIT uses a fresh PostgreSQL schema, real CSV files,
real security and canonical workflow APIs to verify all five kinds, strict input,
sorting, precision, NULLs, raw A/B/C expansion for 2–4 presenters, participation
exclusion, roll call/no class, 61-reviewer conclude/override/re-export, and real
I/O/database failures with persisted sanitized logs.

Use the disposable-database verification procedure in [development.md](development.md).
Run the postgres-tests profile with the three test.database.* properties; the
integration test creates its own t12_exports schema and writes test files under
target/t12-exports-* and logs under target/t12-export-logs. Never point these
tests at a shared or production database. T13 now provides the
sevote.build-directory property and optional frontend packaging profile; private YAML
is unchanged. The revised [TA manual](../README.md) covers delivery and runnable examples.

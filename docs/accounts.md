# Account and roster APIs (T04)

These endpoints use the new Student and Reviewer repositories. Initialize the
[fresh schema](database-schema.md) before starting the backend. The [weekly context and submission APIs](weekly-ballots.md) are available in T05.
T06 supplies [attendance and qualification services](attendance.md), and T10
completes the [backend API](backend-api.md). T11 integrates the account/voting UI;
T12 supplies [CSV exports](exports.md), and T13 removes the legacy adapters. See the [TA manual](../README.md) for the supported operator sequence and runnable examples.

## Authentication and permissions

POST /api/auth/login accepts a JSON object:

    {"username":"115502001","password":"000000"}

A successful response is 200 with `{"token":"<JWT>","mustChangePassword":true}`
for a reviewer using an initial or temporary password. Other successful logins
return `mustChangePassword:false`. Include the token in the
Authorization header as Bearer <JWT> for authenticated requests. The configured
administrator uses the same login route and does not require a Student record.
Only daytime students (classType=true) with a Reviewer record can log in as users.
Disqualified reviewers can still log in, read their account and change passwords.
T05 rechecks current qualification on every ballot submission.
With `mustChangePassword:true`, the token permits only account identity and
password change on authenticated routes. After changing the password, sign in
again for a regular token.

GET /api/auth/me returns username, roles, studentId, name, classType and
isQualified and mustChangePassword. Reviewer roles are USER or
PASSWORD_CHANGE_REQUIRED according to password state. Admin roles contain ADMIN and USER.
Admin studentId/name/classType/isQualified are literal JSON null. Profiles and
account responses never contain passwords or hashes.

## Admin roster operations

All /api/students routes require an administrator token.

| Method and path | Request | Success |
| --- | --- | --- |
| POST /api/students | Full profile below | 201 profile |
| POST /api/students/import | Multipart field file, UTF-8 CSV | 201 counts |
| GET /api/students | None | 200 {"items":[profiles]}, sorted by studentId |
| GET /api/students/{studentId} | None | 200 profile |
| PATCH /api/students/{studentId} | name and/or email only | 200 profile |
| DELETE /api/students/{studentId} | None | 204, no body |

Example profile:

    {"studentId":"00123","name":"王小明","classType":true,"email":"student@example.edu"}

IDs must be JSON strings so leading zeros survive. classType must be an actual
JSON Boolean: true is daytime, false is in-service. Required strings are nonblank
and at most 255 characters. Unknown fields and explicit nulls are rejected.
PATCH preserves omitted fields; role, password and qualification cannot be edited
through the profile route.

Creating a daytime student also creates a qualified Reviewer with a separately
salted BCrypt hash of the existing default password 000000. In-service students
have no Reviewer row. Creation is insert-only: duplicate IDs return 409 without
changing the existing profile, password or qualification.

Deletion removes an unreferenced Reviewer and its Student atomically. Schedule,
submission, absence or grade references prevent deletion with 409 STUDENT_IN_USE;
no course records cascade. Disqualification never deletes accounts. The old
singular /api/student routes, including GET /api/student/eligibility, have no
handlers and cannot mutate data.

## Roster CSV

The exact header order is:

    studentId,name,classType,email
    00123,王小明,true,student@example.edu
    00456,陳同學,false,presenter@example.edu

Use UTF-8, optionally with a BOM. Standard CSV quoting supports commas and
newlines inside quoted fields. classType is exactly true or false; enum names,
numeric values and uppercase variants are rejected. Header-only CSV is a valid
empty import. There are no password, counter or qualification columns.

The entire file is parsed and validated before writes. Any malformed record,
duplicate ID within the file or existing student rejects the whole import.
Database failures during insertion also roll back every new Student and Reviewer.
A successful import returns, for example:

    {"studentsCreated":2,"reviewersCreated":1}

Row details use logical CSV record numbers, including the header as record 1;
a quoted multiline name still occupies one record. Error details identify the
record and field where available. An unreadable CSV/UTF-8 stream may have no
record detail.

## Password operations and errors

POST /api/password/change is reviewer-only and accepts:

    {"oldPassword":"000000","newPassword":"my-new-password"}

POST /api/password/reset is admin-only and accepts:

    {"studentId":"00123","temporaryPassword":"<TA-issued temporary password>"}

Both return 204 without a body. Change checks the old password. New passwords
retain the existing six-character minimum and respect BCrypt's 72-byte UTF-8
limit. The initial shared value is rejected as a replacement. Before a reset,
the TA verifies account ownership using the request from the address on the
roster and provides the temporary password privately. Reset requires another
password change before voting. Both operations revoke prior reviewer tokens and
preserve qualification and profile fields. The configured admin password is
managed separately.

Client errors use this envelope, with an empty details array when inapplicable:

    {"error":{"code":"DUPLICATE_STUDENT","message":"學號重複，名單未匯入。","details":[{"row":3,"field":"studentId","reason":"學號重複。"}]}}

Typical codes: 400 INVALID_REQUEST/INVALID_CSV, 401 UNAUTHENTICATED,
403 FORBIDDEN, 404 NOT_FOUND, and 409 DUPLICATE_STUDENT/STUDENT_IN_USE.
Unexpected account failures return a generic 500 INTERNAL_ERROR. No credential
values, hashes, secret configuration or stack traces are returned by these APIs.
T10 localizes messages/field reasons to Traditional Chinese/Taiwan wording and
records safe error context in [UTF-8 operational logs](backend-logging.md).

## Verification

The ordinary Maven test suite includes CSV parsing checks. The postgres-tests
profile also runs AccountApiIT with real HTTP handlers, JWT/security, services and
PostgreSQL, alongside PersistenceSchemaIT. Follow the disposable database command
in [database-schema.md](database-schema.md). Account tests use a separate
t04_accounts schema, synthetic credentials and only the public classpath example;
they never load private application.yaml. Each profile run requires a fresh target
database, including a fresh public schema and no existing t04_accounts schema.

# Backend operational logs (T10)

Backend errors are written synchronously to UTF-8 se-vote.log. Both the file and
console layout use fixed UTC+08:00 timestamps. Expected request rejections are
WARN events; unexpected failures are ERROR events. Ordinary grades (including
0/60/75) are not errors and do not generate failure events.

## Configuration and direct host access

The public application-example.yaml now includes:

```yaml
logging:
  file:
    path: ../backend-output/logs
  logback:
    rollingpolicy:
      max-history: 14
```

The directory is resolved from the backend working directory. Running from
apps/SE-form-backend therefore writes apps/backend-output/logs/se-vote.log,
which is ignored by Git. Rolling files use UTC+8 dates and retain the configured
number of days (default 14). The same defaults work when the private YAML does
not yet have these keys. T10 does not edit that private file.

To choose a directory without editing configuration, add a startup argument:

```powershell
java -jar <backend-jar> --spring.config.location=file:./application.yaml --logging.file.path=C:/SE-Vote-logs
```

Inspect/tail the active file from another terminal:

```powershell
Get-Content -LiteralPath C:/SE-Vote-logs/se-vote.log -Encoding utf8 -Tail 50 -Wait
```

Do not commit operational logs or private credentials. Set filesystem access for
the administrators who need to inspect them. New paths must be writable by the
backend process; a failed file appender should be corrected before relying on
operational logging.

## Container host access

Mount a host directory into the container, and set the same container path as the
log directory. For example, with a built image and separately prepared private
configuration:

```powershell
docker run --mount type=bind,source=C:/SE-Vote-logs,target=/var/log/se-vote --mount type=bind,source=C:/SE-Vote-config/application.yaml,target=/config/application.yaml,readonly -p 8080:8080 <image> --spring.config.location=file:/config/application.yaml --logging.file.path=/var/log/se-vote
```

Create the host directories/configuration first. The administrator then reads
C:/SE-Vote-logs/se-vote.log on the host; logs remain there after the container is
removed. Database connectivity, credentials and container bind address still need
the deployment settings described in development.md. The packaged Docker/image
acceptance and complete manual revision remain later increments.

## Safe event content

Application error events contain operation or route/method, actor when available,
week and record identifiers where applicable, result/status/code and diagnostic
cause information. Workflows report after their transaction boundary, including
commit failure. The request filter suppresses duplicate workflow error reporting.
Events do not depend on a database log table and survive transaction rollback.

Unexpected exceptions are represented by class/cause stack frames and a safe SQL
state when available. Exception messages are deliberately omitted because database
drivers may embed query values, passwords, hashes or comments. The file/console
SafeLogLayout also replaces arbitrary framework message payloads with framework
source and safe cause/stack metadata. It does not render framework exception
messages or SQL detail. This is deliberate: the full useful application context
is in WorkflowErrorReporter events, while framework messages cannot dump secrets.

No raw request bodies, comments, Authorization headers, passwords, hashes or JWT
keys are logged. Routes use Spring's matched template rather than raw URLs; query
strings are never logged, JWT-like identifiers are redacted, and invalid/control-
character identifiers are replaced. Requests rejected before route matching use
/api/<unmatched>. Authentication/CORS rejections are included without recording
the attempted password or token. Client error messages remain localized/sanitized.

## Verification and troubleshooting

WeeklyAdminApiIT reloads the same logback-spring.xml for its test context and writes
a configured temporary file sink. It verifies failed login and validation, then
injects real account/submission/grading database failures. Each rolls back without
partial writes. The persisted file includes UTC+8, readable Chinese actor context,
operation/week/error code and safe stack/SQL state. Sentinel passwords, hashes,
tokens, JWT keys, raw comments and token-bearing URLs must be absent, and the
grading failure has exactly one primary error event.

The packaged HTTP smoke test separately verifies startup with a configured log
directory and a real logged 401 rejection, without private YAML. Its results are
under target/t10-smoke-results.json and target/t10-smoke-logs during development.
On Windows, readers of an actively written file should allow shared read/write
access; Get-Content -Wait supports log tailing.

For an incident, find the timestamp/operation/week/code first, then use safe cause
class, SQL state and stack location to investigate. Do not enable raw body/SQL bind
or exception-message logging to obtain more detail; reproduce with synthetic data
in a disposable environment instead. Preserve the TA procedure in weekly-grading.md;
logging does not add submission deadlines or workflow lifecycle state.

## Export failures (T12)

Export failures record operation=export, the validated export kind, week, actor
and code=EXPORT_FAILED with sanitized cause classes, stack locations and SQL
states. Exception messages, filesystem paths and CSV/comment/credential values
are omitted. A failed snapshot creates no file; a failed write never publishes
a partial final CSV. ExportApiIT checks real I/O and PostgreSQL failures against
the configured UTF-8 log sink and verifies one primary export failure event.
See [exports.md](exports.md) for output roots, completion and retry behavior.

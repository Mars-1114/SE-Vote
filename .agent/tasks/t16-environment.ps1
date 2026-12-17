#requires -Version 7.5
[CmdletBinding()]
param([ValidateSet('Setup','Inspect','Cleanup')][string]$Phase='Inspect', [string]$Image='se-vote:t15')
$ErrorActionPreference='Stop'
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$runtime=Join-Path $repo 'apps/SE-form-backend/target/t16-runtime'
$label='se-vote.acceptance=t16'
function Invoke-TestDocker {
    & docker @args
    if ($LASTEXITCODE -ne 0) { throw "Docker operation failed: $($args[0])" }
}
if ($Phase -eq 'Setup') {
    if (Test-Path (Join-Path $runtime 'environment.json')) { throw 'Existing T16 evidence found; use a new evidence directory before another fresh run.' }
    $null=New-Item -ItemType Directory -Force (Join-Path $runtime 'config'),(Join-Path $runtime 'output')
    $private=Get-Item (Join-Path $repo 'apps/SE-form-backend/application.yaml') -ErrorAction Stop
    $privateHash=(Get-FileHash -LiteralPath $private.FullName).Hash
    # Current course week is 1; only this synthetic file is written/mounted.
    $localDay=[TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTimeOffset]::UtcNow,'Taipei Standard Time').Date
    $monday=$localDay.AddDays(-(([int]$localDay.DayOfWeek+6)%7)).ToString('yyyy-MM-dd')
    $config=@"
spring:
  datasource:
    url: jdbc:postgresql://se-vote-t16-db:5432/t16_stress
    username: t16
    password: t16-local-database-only
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false
server:
  address: 0.0.0.0
admin:
  username: t16-ta
  password: t16-local-admin-only
jwt:
  secretKey: t16-local-stress-signing-key-at-least-32-bytes
app:
  frontEnd:
    base-url: http://localhost:18096/
    taEmail: t16@example.invalid
date:
  semesterStartDay: "$monday"
grading:
  t: 0.25
  presenter-target: 90
  scores:
    A: 100.0
    B: 85.0
    C: 70.0
csv:
  output-path:
    grades: /output/grades
    forms: /output/forms
    records: /output/records
logging:
  file:
    path: /output/logs
"@
    [IO.File]::WriteAllText((Join-Path $runtime 'config/application.yaml'),$config)
    Invoke-TestDocker network create --label $label se-vote-t16-net
    Invoke-TestDocker run -d --name se-vote-t16-db --label $label --network se-vote-t16-net --cpus 2 --memory 1g -e POSTGRES_USER=t16 -e POSTGRES_PASSWORD=t16-local-database-only -e POSTGRES_DB=t16_stress postgres:14
    $ready=$false
    for ($i=0;$i -lt 40;$i++) {
        & docker exec se-vote-t16-db pg_isready -h 127.0.0.1 -U t16 -d t16_stress *> $null
        if ($LASTEXITCODE -eq 0) {$ready=$true;break}
        Start-Sleep -Milliseconds 500
    }
    if (-not $ready) { throw 'Disposable database did not start.' }
    Get-Content -Raw (Join-Path $repo 'apps/SE-form-backend/src/main/resources/db/schema-v1.sql') | & docker exec -i se-vote-t16-db psql -U t16 -d t16_stress -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) {throw 'Fresh schema initialization failed.'}
    Invoke-TestDocker run -d --name se-vote-t16-app --label $label --network se-vote-t16-net --cpus 8 --memory 2g -p 127.0.0.1:18096:8080 --mount "type=bind,source=$runtime/config,target=/config,readonly" --mount "type=bind,source=$runtime/output,target=/output" -e TZ=America/New_York -e 'JAVA_TOOL_OPTIONS=-Xms256m -Xmx1g -Xlog:gc*:file=/output/gc.log:time,uptime,level,tags:filecount=3,filesize=10M' $Image
    $envInfo=@{
        createdAt=[DateTimeOffset]::UtcNow.ToString('o');sourceCommit=(& git rev-parse HEAD)
        privateConfigurationSha256=$privateHash;node=(& node --version);powershell=$PSVersionTable.PSVersion.ToString()
        cpuModel=(Get-CimInstance Win32_Processor | Select-Object -First 1 -ExpandProperty Name)
        hostLogicalProcessors=[Environment]::ProcessorCount
        hostMemoryKB=(Get-CimInstance Win32_OperatingSystem | Select-Object -ExpandProperty TotalVisibleMemorySize)
        docker=(& docker info --format '{{json .}}' | ConvertFrom-Json | Select-Object ServerVersion,OperatingSystem,NCPU,MemTotal)
        image=(& docker image inspect $Image --format '{{.Id}}');imageTag=$Image
        applicationCpuLimit=8;applicationMemoryGiB=2;databaseCpuLimit=2;databaseMemoryGiB=1
        jvmHeap='256MiB initial / 1GiB maximum';hikariMaximumPoolSize=10;tomcatMaximumThreads=200
        baseUri='http://127.0.0.1:18096';network='Windows host load generator -> loopback Docker published port -> dedicated bridge -> PostgreSQL'
    }
    $envInfo | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $runtime 'environment.json')
    $ready=$false
    for ($i=0;$i -lt 60;$i++) {
        try {
            $current=Invoke-RestMethod 'http://127.0.0.1:18096/api/info/week/current' -NoProxy -TimeoutSec 2
            if ($current.week -eq 1) {$ready=$true;break}
        } catch { }
        Start-Sleep -Milliseconds 500
    }
    if (-not $ready) {throw 'Packaged application did not become ready in synthetic week 1.'}
} elseif ($Phase -eq 'Cleanup') {
    foreach ($name in @('se-vote-t16-app','se-vote-t16-db')) {
        $owner=& docker inspect $name --format '{{index .Config.Labels "se-vote.acceptance"}}'
        if ($LASTEXITCODE -ne 0 -or $owner -ne 't16') {throw "Ownership check failed for $name"}
        Invoke-TestDocker rm -f -v $name
    }
    $owner=& docker network inspect se-vote-t16-net --format '{{index .Labels "se-vote.acceptance"}}'
    if ($LASTEXITCODE -ne 0 -or $owner -ne 't16') {throw 'Network ownership check failed'}
    Invoke-TestDocker network rm se-vote-t16-net
    if ((Get-FileHash (Join-Path $repo 'apps/SE-form-backend/application.yaml')).Hash -ne (Get-Content (Join-Path $runtime 'environment.json') -Raw | ConvertFrom-Json).privateConfigurationSha256) {throw 'Private configuration checksum changed'}
    $sessions=Join-Path $runtime 'sessions.local.json'
    if (Test-Path -LiteralPath $sessions) {Remove-Item -LiteralPath $sessions}
} else {
    Invoke-TestDocker stats --no-stream se-vote-t16-app se-vote-t16-db
    Invoke-TestDocker exec se-vote-t16-db psql -U t16 -d t16_stress -c 'SELECT week,count(*) FROM form_submission GROUP BY week ORDER BY week;'
}

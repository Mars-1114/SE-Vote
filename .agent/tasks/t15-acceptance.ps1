#requires -Version 7.5
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('RollCallSetup','RollCallFinish','NoClassSetup','NoClassFinish','BalancedSetup','BalancedFinish','ConfiguredTarget','FailureSetup','FailureBallots','FailureCheck','Recovery','Permissions','EmptySchedule')][string]$Phase,
    [Parameter(Mandatory)][uri]$BaseUri,
    [Parameter(Mandatory)][pscredential]$AdminCredential,
    [Parameter(Mandatory)][string]$OutputRoot
)
$ErrorActionPreference='Stop'
if (-not $BaseUri.IsLoopback) { throw 'Release fixture accepts only the dedicated local test service.' }
. (Join-Path $PSScriptRoot '../../docs/examples/ta-api.ps1')
function Check([bool]$Value,[string]$Message) { if (-not $Value) { throw "Acceptance failed: $Message" } }
function Call([string]$Method,[string]$Path,[object]$Body,[int]$Status=200) {
    $parameters=@{Session=$ta;Method=$Method;Path=$Path;ExpectedStatus=$Status}
    if ($PSBoundParameters.ContainsKey('Body')) { $parameters.Body=$Body }
    Invoke-TaApi @parameters
}
function Login([int]$Number) {
    $id='115502{0:000}' -f $Number
    Open-TaSession -BaseUri $BaseUri -Credential ([pscredential]::new($id,(ConvertTo-SecureString '000000' -AsPlainText -Force)))
}
function Schedule([int]$Week,[int]$Count) {
    $batch=@(1..$Count | ForEach-Object { @{presenterId=('115552{0:000}' -f $_);presentOrder=$_} })
    $null=Call POST "/api/weeks/$Week/presenters/batch" @{presenters=$batch}
}
function Submit([int]$Number,[int]$Week,[string]$Best,[string]$Worst,[string]$Comment='') {
    $body=@{bestPresenterId=if ($Best) {$Best} else {$null};worstPresenterId=if ($Worst) {$Worst} else {$null};comment=$Comment}
    $null=Invoke-TaApi -Session (Login $Number) -Method PUT -Path "/api/weeks/$Week/submission" -Body $body
}
function Json($Value) { ConvertTo-Json -InputObject $Value -Depth 10 -Compress }
function Grades([int]$Week) { Call GET "/api/weeks/$Week/reviewer-grades" }
function Presenters([int]$Week) { Call GET "/api/weeks/$Week/presenter-grades" }
function Export-Week([int]$Week) {
    $reviewers=Grades $Week
    $presenters=Presenters $Week
    $expectedHeaders=@{
        'reviewer-grades'='week,reviewerId,supportA,supportC,grade'
        'presenter-grades'='week,presenterId,grade'
        'submissions'='week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime'
        'votes'='week,reviewerId,presenterId,score'
        'absences'='week,studentId,leave'
    }
    $results=@()
    foreach ($kind in @('reviewer-grades','presenter-grades','submissions','votes','absences')) {
        $meta=Call POST "/api/weeks/$Week/exports/$kind" -Status 201
        $category=switch ($kind) {'reviewer-grades' {'grades'} 'presenter-grades' {'grades'} 'votes' {'records'} default {'forms'}}
        $path=Join-Path (Join-Path $OutputRoot $category) $meta.relativePath
        $raw=[IO.File]::ReadAllText($path,[Text.UTF8Encoding]::new($false,$true))
        $crlf=[string]::Concat([char]13,[char]10)
        Check ($raw.StartsWith($expectedHeaders[$kind]+$crlf) -and $raw.EndsWith($crlf) -and -not $raw.StartsWith([char]0xFEFF)) "CSV syntax $kind"
        $rows=@($raw | ConvertFrom-Csv)
        Check ($rows.Count -eq $meta.rowCount -and $meta.generatedAt.EndsWith('+08:00')) "CSV metadata $kind"
        if ($kind -in @('reviewer-grades','presenter-grades')) {
            $stored=if ($kind -eq 'reviewer-grades') {@($reviewers.items)} else {@($presenters.items)}
            $id=if ($kind -eq 'reviewer-grades') {'reviewerId'} else {'presenterId'}
            Check ($rows.Count -eq $stored.Count) "grade row count $kind"
            foreach ($row in $rows) {
                $grade=$stored | Where-Object { $_.$id -eq $row.$id }
                $display=if ($null -eq $grade.gradeDisplay) {''} else {$grade.gradeDisplay}
                Check ($row.grade -ceq $display) "one-decimal/NULL $kind"
            }
        }
        $results+=$meta
    }
    return $results
}
$ta=Open-TaSession -BaseUri $BaseUri -Credential $AdminCredential
$week=(Invoke-TaApi -BaseUri $BaseUri -Method GET -Path '/api/info/week/current').week
$details=@{}
switch ($Phase) {
    'Permissions' {
        $anonymous=Invoke-TaApi -BaseUri $BaseUri -Method GET -Path '/api/students' -ExpectedStatus 401
        Check ($anonymous.error.code -eq 'UNAUTHENTICATED') 'anonymous data access denied'
        $r=Login 1
        $forbidden=Invoke-TaApi -Session $r -Method GET -Path '/api/students' -ExpectedStatus 403
        Check ($forbidden.error.code -eq 'FORBIDDEN') 'reviewer cannot use admin routes'
        $adminBallot=Call PUT '/api/weeks/6/submission' @{bestPresenterId='115552001';worstPresenterId='115552002';comment=''} -Status 403
        Check ($adminBallot.error.code -eq 'FORBIDDEN') 'admin is not a reviewer identity'
        $invalid=Invoke-TaApi -Session $r -Method PUT -Path '/api/weeks/6/submission' -Body @{bestPresenterId='115552001';worstPresenterId='115552001';comment=''} -ExpectedStatus 422
        Check ($invalid.error.code -eq 'INVALID_BALLOT') 'server enforces distinct choices'
        $readonly=Call PATCH '/api/students/115502001' @{isQualified=$true} -Status 400
        Check ($readonly.error.code -eq 'INVALID_REQUEST') 'qualification is not a profile edit'
        $null=Call POST '/api/students' @{studentId='115552005';name='第五位上限測試';classType=$false;email='p5@example.invalid'} -Status 201
        $limit=Call PUT '/api/weeks/6/presenters/115552005' @{presentOrder=5} -Status 409
        Check ($limit.error.code -eq 'PRESENTER_LIMIT_EXCEEDED' -and @((Call GET '/api/weeks/6/presenters').items).Count -eq 4) 'whole-week registration limit'
        $details=@{anonymous=401;reviewerAdminAccess=403;adminSubmission=403;duplicateChoice=422;readonlyProfile=400;fifthPresenter=409}
    }
    'EmptySchedule' {
        Check ($week -eq 7) 'calendar week 7'
        $c=Invoke-TaApi -Session (Login 1) -Method GET -Path '/api/weeks/7/context'
        Check ($c.mode -eq 'NO_CLASS' -and -not $c.canSubmit) 'zero scheduled presenters means no class'
        $summary=Call POST '/api/weeks/7/conclude'
        Check ($summary.reviewerGradeRowsWritten -eq 0 -and $summary.presenterGradeRowsWritten -eq 0 -and $summary.reviewerAbsencesCreated -eq 0) 'empty schedule creates no grades or absences'
        $details=@{reviewerRows=0;presenterRows=0;exports=@(Export-Week 7)}
    }
    'RollCallSetup' {
        Check ($week -eq 3) 'calendar week 3'
        Schedule 3 3
        foreach ($id in @('115552002','115552003')) { $null=Call PUT "/api/weeks/3/presenters/$id/absence" }
        $null=Call PUT '/api/weeks/3/absences/115552003/leave' @{leave=$true}
        $context=Invoke-TaApi -Session (Login 1) -Method GET -Path '/api/weeks/3/context'
        Check ($context.mode -eq 'ROLL_CALL' -and $context.presenters.Count -eq 1) 'roll-call context'
    }
    'RollCallFinish' {
        $oldToken=Login 62
        Check ((Invoke-TaApi -Session $oldToken -Method GET -Path '/api/auth/me').isQualified) 'first absence still qualified before this conclusion'
        foreach ($i in @(2..61)+@(63)) { Submit $i 3 '' '' }
        Check (@((Call GET '/api/weeks/3/submissions').items).Count -eq 62) 'browser plus API roll-call submissions'
        $summary=Call POST '/api/weeks/3/conclude'
        $grades=Grades 3
        $newSecond=$grades.items | Where-Object reviewerId -eq '115502062'
        Check ($newSecond.grade -eq 0) 'second absence immediately zero'
        $blocked=Invoke-TaApi -Session $oldToken -Method PUT -Path '/api/weeks/3/submission' -Body @{bestPresenterId=$null;worstPresenterId=$null;comment=''} -ExpectedStatus 403
        Check ($blocked.error.code -eq 'REVIEWER_DISQUALIFIED') 'old token cannot bypass new disqualification'
        $leave=Call PUT '/api/weeks/3/absences/115502062/leave' @{leave=$true}
        Check ($leave.reviewer.isQualified -and $leave.reviewer.unexcusedAbsencesThroughWeek -eq 1 -and $null -eq $leave.reviewerGrade.grade) 'same-week leave restores qualification and NULL'
        $presenters=Presenters 3
        Check ($presenters.items[0].grade -eq 100 -and $presenters.items[1].grade -eq 0 -and $null -eq $presenters.items[2].grade) 'roll-call presenter direct outcomes'
        Check (@((Grades 3).items | Where-Object {$null -ne $_.supportA -or $null -ne $_.supportC}).Count -eq 0) 'roll-call supports NULL'
        $details=@{secondAbsenceBeforeLeave=0;approvedLeaveGrade=$null;oldTokenStatus=403;exports=@(Export-Week 3)}
    }
    'NoClassSetup' {
        Check ($week -eq 4) 'calendar week 4'
        Schedule 4 3
        foreach ($id in @('115552001','115552002','115552003')) { $null=Call PUT "/api/weeks/4/presenters/$id/absence" }
        $null=Call PUT '/api/weeks/4/absences/115552002/leave' @{leave=$true}
        $context=Invoke-TaApi -Session (Login 1) -Method GET -Path '/api/weeks/4/context'
        Check ($context.mode -eq 'NO_CLASS' -and -not $context.canSubmit) 'no-class context'
    }
    'NoClassFinish' {
        $result=Call POST '/api/weeks/4/conclude'
        Check ($result.reviewerAbsencesCreated -eq 0 -and $result.reviewerGradeRowsWritten -eq 0) 'no class skips reviewers'
        Check (@((Grades 4).items).Count -eq 0) 'no reviewer result rows'
        Check (@((Call GET '/api/weeks/4/absences').items | Where-Object studentId -like '115502*').Count -eq 0) 'no reviewer absences'
        $p=Presenters 4
        Check ($p.items[0].grade -eq 0 -and $null -eq $p.items[1].grade -and $p.items[2].grade -eq 0) 'absent presenter 0/NULL/0'
        $details=@{reviewerRows=0;reviewerAbsences=0;exports=@(Export-Week 4)}
    }
    'BalancedSetup' {
        Check ($week -eq 5) 'calendar week 5'
        Schedule 5 3
    }
    'BalancedFinish' {
        $pairs=@(@('115552001','115552002'),@('115552002','115552003'),@('115552003','115552001'))
        foreach ($i in 2..63) { $pair=$pairs[($i-1)%3]; Submit $i 5 $pair[0] $pair[1] }
        Check (@((Call GET '/api/weeks/5/submissions').items).Count -eq 63) '63 balanced voting ballots'
        $null=Call POST '/api/weeks/5/conclude'
        $g=Grades 5
        Check (@($g.items | Where-Object grade -eq 100).Count -eq 63) 'all eligible balanced reviewers survive support threshold'
        $p=Presenters 5
        Check (@($p.items | Where-Object grade -eq 90).Count -eq 3) 'raw 85 plus common shift 5 equals 90'
        [IO.File]::WriteAllText((Join-Path $OutputRoot 'week5-reviewers-before-target.json'),(Json $g))
        $details=@{voters=63;rawGrades=@(85,85,85);commonShift=5;finalGrades=@($p.items.grade);exports=@(Export-Week 5)}
    }
    'ConfiguredTarget' {
        $before=Json (Grades 5)
        Check ($before -ceq [IO.File]::ReadAllText((Join-Path $OutputRoot 'week5-reviewers-before-target.json'))) 'no reviewer recomputation on restart'
        $null=Call POST '/api/weeks/5/presenter-grades/recalculate'
        $null=Call POST '/api/weeks/5/presenter-grades/recalculate'
        $p=Presenters 5
        Check (@($p.items | Where-Object grade -eq 92).Count -eq 3) 'configured target 92 recomputed from original raw 85, no accumulated shift'
        Check ((Json (Grades 5)) -ceq $before) 'reviewer grades/supports preserved'
        $details=@{target=92;commonShift=7;finalGrades=@($p.items.grade);exports=@(Export-Week 5)}
    }
    'FailureSetup' {
        Check ($week -eq 6) 'calendar week 6'
        Schedule 6 4
    }
    'FailureBallots' {
        foreach ($i in 2..63) { Submit $i 6 '115552001' '115552002' 'T15 workflow fixture comment' }
        Check (@((Call GET '/api/weeks/6/submissions').items).Count -eq 63) 'browser plus API voting ballots before failure'
    }
    'FailureCheck' {
        $logPath=Join-Path $OutputRoot 'logs/se-vote.log'
        $start=(Get-Content -LiteralPath $logPath -Raw -Encoding utf8).Length
        $failed=Call POST '/api/weeks/6/conclude' -Status 500
        Check ($failed.error.code -eq 'INTERNAL_ERROR') 'expected sanitized workflow failure'
        Check (@((Grades 6).items).Count -eq 0 -and @((Presenters 6).items).Count -eq 0) 'both grade groups rolled back'
        Check (@((Call GET '/api/weeks/6/absences').items).Count -eq 0) 'attendance writes rolled back too'
        $log=(Get-Content -LiteralPath $logPath -Raw -Encoding utf8).Substring($start)
        $lines=@($log -split '\r?\n' | Where-Object {$_ -match 'operation=conclude' -and $_ -match 'week=6' -and $_ -match 'code=INTERNAL_ERROR'})
        Check ($lines.Count -eq 1 -and $lines[0].Contains('sqlState=P0001') -and $lines[0].Contains('+08:00')) 'one persisted useful error after rollback'
        Check (-not $log.Contains('T15_SECRET_PASSWORD_TOKEN_HASH_COMMENT') -and -not $log.Contains('T15 workflow fixture comment') -and -not $log.Contains($AdminCredential.GetNetworkCredential().Password) -and -not $log.Contains($ta.Token)) 'secrets/comments/tokens absent from logs'
        $details=@{status=500;code=$failed.error.code;reviewerGradeRows=0;presenterGradeRows=0;absenceRows=0;primaryFailureEvents=$lines.Count;sqlState='P0001';hostReadableLog=$true}
    }
    'Recovery' {
        $summary=Call POST '/api/weeks/6/conclude'
        Check ($summary.reviewerGradeRowsWritten -eq 64 -and $summary.presenterGradeRowsWritten -eq 4) 'clean retry succeeds after test fault removed'
        $p=Presenters 6
        Check ($p.items[0].grade -eq 100 -and $p.items[1].grade -eq 70 -and $p.items[2].grade -eq 85 -and $p.items[3].grade -eq 85) 'expected recovered grades'
        Check ((Json (Grades 2)) -ceq [IO.File]::ReadAllText((Join-Path $OutputRoot 'week2-reviewers-baseline.json'))) 'earlier overridden reviewer results remain unchanged'
        Check ((Json (Presenters 2)) -ceq [IO.File]::ReadAllText((Join-Path $OutputRoot 'week2-presenters-baseline.json'))) 'earlier adjusted presenter results remain unchanged'
        $details=@{recoverySucceeded=$true;week2OverridePreserved=$true;exports=@(Export-Week 6)}
    }
}
[pscustomobject]@{phase=$Phase;passed=$true;week=$week;details=$details;requests=$script:TaApiTrace} |
    ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $OutputRoot "$Phase.json") -Encoding utf8
Write-Output "$Phase PASS"

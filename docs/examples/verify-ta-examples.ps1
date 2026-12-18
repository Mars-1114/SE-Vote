#requires -Version 7.5
[CmdletBinding()]
param(
    [Parameter(Mandatory)][uri]$BaseUri,
    [Parameter(Mandatory)][pscredential]$AdminCredential,
    [Parameter(Mandatory)][ValidateSet('Voting','RollCall','NoClass','EmptyWeek')][string]$Scenario,
    [Parameter(Mandatory)][string]$OutputRoot,
    [ValidateRange(2,2147483647)][int]$Week = 2,
    [switch]$AllowSyntheticData
)
$ErrorActionPreference = 'Stop'
$demoComment = '示範,含「引號」與"雙引號"' + [char]10 + '第二行回饋'
$crlf = [string]::Concat([char]13, [char]10)
if (-not $AllowSyntheticData -or -not $BaseUri.IsLoopback) {
    throw '本示範會建立虛構名單及課程資料；只可對獨立 localhost 測試服務明確指定 -AllowSyntheticData。'
}
. (Join-Path $PSScriptRoot 'ta-api.ps1')
function Assert-Example([bool]$Condition, [string]$Message) { if (-not $Condition) { throw "範例驗證失敗：$Message" } }
function Demo-Credential([string]$Id, [string]$Password = '000000') {
    [pscredential]::new($Id, (ConvertTo-SecureString $Password -AsPlainText -Force))
}
$ta = Open-TaSession -BaseUri $BaseUri -Credential $AdminCredential
$me = Invoke-TaApi -Session $ta -Method GET -Path '/api/auth/me'
Assert-Example ($me.roles -contains 'ADMIN') '必須是助教帳號'
$current = Invoke-TaApi -BaseUri $BaseUri -Method GET -Path '/api/info/week/current'
$semester = Invoke-TaApi -BaseUri $BaseUri -Method GET -Path '/api/info/semester'
$email = Invoke-TaApi -BaseUri $BaseUri -Method GET -Path '/api/info/email/ta'
Assert-Example ($current.week -eq $Week -and $current.week -isnot [string]) '測試服務週次必須與 Week 一致，且為整數'
Assert-Example ($semester.year -isnot [string] -and $email.email.Length -gt 0) '公開課程資訊'
$existing = Invoke-TaApi -Session $ta -Method GET -Path '/api/students'
Assert-Example (@($existing.items).Count -eq 0) '只接受空名單，遇到既有資料立即停止；不會重設或刪除既有課程'
[IO.Directory]::CreateDirectory($OutputRoot) | Out-Null
Write-Output "$Scenario / 帳號與名單範例"

# The temporary profile has no course records. Delete only this newly created fixture.
$temporary = Invoke-TaApi -Session $ta -Method POST -Path '/api/students' -ExpectedStatus 201 -Body @{
    studentId='00123'; name='示範同學'; classType=$true; email='temporary@example.invalid'
}
Assert-Example ($temporary.studentId -ceq '00123') '保留文字學號的前導零'
$null = Invoke-TaApi -Session $ta -Method GET -Path '/api/students/00123'
$patched = Invoke-TaApi -Session $ta -Method PATCH -Path '/api/students/00123' -Body @{ name='示範,同學'; email='updated@example.invalid' }
Assert-Example ($patched.classType -eq $true -and $patched.name -eq '示範,同學') '只修改指定的個人資料'
$reviewer = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential '00123')
$null = Invoke-TaApi -Session $reviewer -Method GET -Path '/api/auth/me'
$null = Invoke-TaApi -Session $reviewer -Method POST -Path '/api/password/change' -ExpectedStatus 204 -Body @{
    oldPassword='000000'; newPassword='t14-demo-password'
}
$null = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential '00123' 't14-demo-password')
$null = Invoke-TaApi -Session $ta -Method POST -Path '/api/password/reset' -ExpectedStatus 204 -Body @{
    studentId='00123'; temporaryPassword='t17-demo-temporary'
}
$reset = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential '00123' 't17-demo-temporary')
Assert-Example $reset.MustChangePassword '重設後須更改密碼'
$null = Invoke-TaApi -Session $ta -Method DELETE -Path '/api/students/00123' -ExpectedStatus 204
$badLogin = Invoke-TaApi -BaseUri $BaseUri -Method POST -Path '/api/auth/login' -ExpectedStatus 401 -Body @{
    username='missing-t14-reviewer'; password='t14-wrong-password'
}
Assert-Example ($badLogin.error.code -eq 'UNAUTHENTICATED') '登入失敗的標準錯誤格式'

$csv = Join-Path $PSScriptRoot 'demo-roster.csv'
$imported = Invoke-TaApi -Session $ta -Method POST -Path '/api/students/import' -FilePath $csv -ExpectedStatus 201
Assert-Example ($imported.studentsCreated -eq 68 -and $imported.reviewersCreated -eq 64) '匯入 64 位評分者及 4 位報告者'
$duplicate = Invoke-TaApi -Session $ta -Method POST -Path '/api/students/import' -FilePath $csv -ExpectedStatus 409
Assert-Example ($duplicate.error.code -eq 'DUPLICATE_STUDENT') '重複名單整份拒絕'
$roster = Invoke-TaApi -Session $ta -Method GET -Path '/api/students'
Assert-Example (@($roster.items).Count -eq 68) '重複匯入沒有部分寫入'
$null = Invoke-TaApi -Session $ta -Method GET -Path '/api/students/115502001'

$sessions = @{}
function Reviewer-Session([int]$Index) {
    $id = '115502{0:000}' -f $Index
    if (-not $sessions.ContainsKey($id)) {
        $initial = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential $id)
        $password = "t17-synthetic-reviewer-$id"
        $null = Invoke-TaApi -Session $initial -Method POST -Path '/api/password/change' -ExpectedStatus 204 -Body @{
            oldPassword='000000'; newPassword=$password
        }
        $sessions[$id] = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential $id $password)
    }
    return $sessions[$id]
}
$historyWeek = $Week - 1
if ($Scenario -in @('Voting','RollCall')) {
    # Synthetic setup replays a prior week's roll call in chronological API order.
    # 63/64 have one previous unexcused absence; no past leave is approved here.
    Write-Output "$Scenario / 準備虛構上週出缺席紀錄"
    $null = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$historyWeek/presenters/115552001" -Body @{presentOrder=1}
    foreach ($i in 1..62) {
        $null = Invoke-TaApi -Session (Reviewer-Session $i) -Method PUT -Path "/api/weeks/$historyWeek/submission" -Body @{
            bestPresenterId=$null; worstPresenterId=$null; comment=''
        }
    }
    $history = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$historyWeek/conclude"
    Assert-Example ($history.mode -eq 'ROLL_CALL' -and $history.reviewerAbsencesCreated -eq 2) '上週兩人第一次缺席'
    $historyGrades = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$historyWeek/reviewer-grades"
    Assert-Example (($historyGrades.items | Where-Object reviewerId -eq '115502063').grade -eq 75) '第一次未請假缺席為 75'
}

Write-Output "$Scenario / 本週報告名單與課前缺席"
$presenterCount = switch ($Scenario) { 'Voting' {4} 'RollCall' {3} 'NoClass' {3} 'EmptyWeek' {0} }
if ($presenterCount -gt 0) {
    $batch = @(1..$presenterCount | ForEach-Object { @{ presenterId=('115552{0:000}' -f $_); presentOrder=$_ } })
    $null = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$Week/presenters/batch" -Body @{ presenters=$batch }
    # Single registration is an upsert of the same schedule entry, not replacement of the week.
    $null = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/presenters/115552001" -Body @{ presentOrder=1 }
}
$scheduled = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/presenters"
Assert-Example (@($scheduled.items).Count -eq $presenterCount) '整週報告名單'
$absentIds = @(switch ($Scenario) {
    'Voting' { @('115552004') }
    'RollCall' { @('115552002','115552003') }
    'NoClass' { @('115552001','115552002','115552003') }
    'EmptyWeek' { @() }
})
foreach ($id in $absentIds) { $null = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/presenters/$id/absence" }
if ($absentIds.Count -gt 0) {
    $leaveId = $absentIds[-1]
    $approved = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/absences/$leaveId/leave" -Body @{ leave=$true }
    Assert-Example ($approved.absence.leave -eq $true -and $null -eq $approved.presenterGrade) '課前核准請假尚不建立成績'
    $again = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/presenters/$leaveId/absence"
    Assert-Example ($again.leave -eq $true) '重複標記缺席不撤銷已核准請假'
}
$context = Invoke-TaApi -Session (Reviewer-Session 1) -Method GET -Path "/api/weeks/$Week/context"
$mode = switch ($Scenario) { 'Voting' {'VOTING'} 'RollCall' {'ROLL_CALL'} default {'NO_CLASS'} }
Assert-Example ($context.mode -eq $mode) '有效報告人數決定模式'
Assert-Example ($context.canSubmit -eq ($mode -ne 'NO_CLASS')) '本週是否可送出'

if ($mode -ne 'NO_CLASS') {
    Write-Output "$Scenario / 模擬 61 位出席評分者提交"
    foreach ($i in 1..61) {
        $best = if ($mode -eq 'ROLL_CALL') { $null } elseif ($i -eq 61) { '115552002' } else { '115552001' }
        $worst = if ($mode -eq 'ROLL_CALL') { $null } elseif ($i -eq 61) { '115552001' } else { '115552002' }
        $comment = if ($i -eq 1) { $demoComment } elseif ($i -eq 61) { '請助教檢視的示範回饋' } else { '' }
        $null = Invoke-TaApi -Session (Reviewer-Session $i) -Method PUT -Path "/api/weeks/$Week/submission" -Body @{
            bestPresenterId=$best; worstPresenterId=$worst; comment=$comment
        }
    }
    # Safe replacement before conclusion; the server still owns timestamp and reviewer identity.
    $saved = Invoke-TaApi -Session (Reviewer-Session 1) -Method PUT -Path "/api/weeks/$Week/submission" -Body @{
        bestPresenterId=($context.presenters[0].presenterId | Where-Object { $mode -eq 'VOTING' })
        worstPresenterId=($context.presenters[1].presenterId | Where-Object { $mode -eq 'VOTING' })
        comment=$demoComment
    }
    Assert-Example ($saved.submissionDateTime.EndsWith('+08:00')) '伺服器 UTC+8 時間'
}
$submissions = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/submissions"
$expectedSubmissions = if ($mode -eq 'NO_CLASS') {0} else {61}
Assert-Example (@($submissions.items).Count -eq $expectedSubmissions) '同一評分者同週重送只保留一筆'

Write-Output "$Scenario / 結算前確認、結算與成績讀取"
$concluded = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$Week/conclude"
$repeated = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$Week/conclude"
Assert-Example ($concluded.mode -eq $mode -and $repeated.reviewerAbsencesCreated -eq 0) '覆寫前重複結算不重複新增缺席'
$absences = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/absences"
$reviewers = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/reviewer-grades"
$presenters = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/presenter-grades"
if ($mode -eq 'NO_CLASS') {
    Assert-Example (@($reviewers.items).Count -eq 0 -and $concluded.reviewerGradeRowsWritten -eq 0) '不上課不建立評分者成績'
    Assert-Example (@($absences.items | Where-Object studentId -like '115502*').Count -eq 0) '不上課不新增評分者缺席'
    if ($Scenario -eq 'NoClass') {
        Assert-Example ($presenters.items[0].grade -eq 0 -and $presenters.items[1].grade -eq 0 -and $null -eq $presenters.items[2].grade) '全員缺席報告者為 0/0/NULL'
    } else { Assert-Example (@($presenters.items).Count -eq 0) '無排定報告者即沒有報告者成績' }
} else {
    Assert-Example (($reviewers.items | Where-Object reviewerId -eq '115502062').grade -eq 75) '本週首次缺席直接 75'
    Assert-Example (($reviewers.items | Where-Object reviewerId -eq '115502063').grade -eq 0) '第二次缺席立即失格並直接 0'
    $leave = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/absences/115502063/leave" -Body @{ leave=$true }
    Assert-Example ($leave.reviewer.isQualified -eq $true -and $leave.reviewer.unexcusedAbsencesThroughWeek -eq 1 -and $null -eq $leave.reviewerGrade.grade) '當週真實缺席核准請假後恢復資格與 NULL 成績'
    $null = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/absences/115502063/leave" -Body @{ leave=$true }
    $beforeReset = Reviewer-Session 64
    $null = Invoke-TaApi -Session $ta -Method POST -Path '/api/password/reset' -Body @{
        studentId='115502064'; temporaryPassword='t17-demo-reviewer-64-temporary'
    } -ExpectedStatus 204
    $null = Invoke-TaApi -Session $beforeReset -Method GET -Path '/api/auth/me' -ExpectedStatus 401
    $afterReset = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential '115502064' 't17-demo-reviewer-64-temporary')
    $disqualified = Invoke-TaApi -Session $afterReset -Method GET -Path '/api/auth/me'
    Assert-Example ($disqualified.isQualified -eq $false) '重設密碼不恢復資格'
    $null = Invoke-TaApi -Session $afterReset -Method POST -Path '/api/password/change' -ExpectedStatus 204 -Body @{
        oldPassword='t17-demo-reviewer-64-temporary'; newPassword='t17-demo-reviewer-64-new'
    }
    $sessions['115502064'] = Open-TaSession -BaseUri $BaseUri -Credential (Demo-Credential '115502064' 't17-demo-reviewer-64-new')
    $blocked = Invoke-TaApi -Session (Reviewer-Session 64) -Method GET -Path "/api/weeks/$Week/context"
    Assert-Example ($blocked.canSubmit -eq $false) '失格者仍可查詢但不能投票或點名'
    if ($mode -eq 'VOTING') {
        Assert-Example (($reviewers.items | Where-Object reviewerId -eq '115502061').grade -eq 60) '示範反向票的支持度結果為 60'
        Write-Output "$Scenario / 檢視評論後覆寫；此後不得重跑完整結算"
        $beforeSupports = @($reviewers.items | Select-Object reviewerId,supportA,supportC) | ConvertTo-Json -Depth 5 -Compress
        $override = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/reviewer-grades/115502061/override" -Body @{grade=100}
        Assert-Example ($override.reviewerGrade.grade -eq 100 -and $override.presenterGradesRecalculated -eq 3) '只覆寫合格、出席、有有效投票的支持度 60，且重算整組報告者'
        $retry = Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$Week/reviewer-grades/115502061/override" -Body @{grade=100}
        Assert-Example ($retry.presenterGradesRecalculated -eq 0) '覆寫重試為 no-op'
    }
    $beforeRecalculation = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/reviewer-grades"
    $null = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$Week/presenter-grades/recalculate"
    $afterRecalculation = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/reviewer-grades"
    Assert-Example (($beforeRecalculation | ConvertTo-Json -Depth 8 -Compress) -ceq ($afterRecalculation | ConvertTo-Json -Depth 8 -Compress)) '只重算報告者不更動評分者結果'
    $reviewers = $afterRecalculation
    $presenters = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/presenter-grades"
    if ($mode -eq 'VOTING') {
        $afterSupports = @($reviewers.items | Select-Object reviewerId,supportA,supportC) | ConvertTo-Json -Depth 5 -Compress
        Assert-Example ($beforeSupports -ceq $afterSupports) '覆寫保留全部支持度'
        Assert-Example ($presenters.items[0].gradeDisplay -eq '99.5' -and $presenters.items[1].gradeDisplay -eq '70.5' -and $presenters.items[2].gradeDisplay -eq '85.0') '覆寫後完整報告組成績'
    } else {
        Assert-Example ($presenters.items[0].grade -eq 100 -and $presenters.items[1].grade -eq 0 -and $null -eq $presenters.items[2].grade) '點名出席報告者 100、未請假缺席 0、請假 NULL'
        Assert-Example (($reviewers.items | Where-Object reviewerId -eq '115502001').grade -eq 100) '點名出席評分者 100'
        Assert-Example (@($reviewers.items | Where-Object { $null -ne $_.supportA -or $null -ne $_.supportC }).Count -eq 0) '點名不產生支持度'
    }
}
$headers = @{
    'reviewer-grades'='week,reviewerId,supportA,supportC,grade'
    'presenter-grades'='week,presenterId,grade'
    'submissions'='week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime'
    'votes'='week,reviewerId,presenterId,score'
    'absences'='week,studentId,leave'
}
$exports = @()
Write-Output "$Scenario / 五種匯出與檔案比對"
foreach ($kind in @('reviewer-grades','presenter-grades','submissions','votes','absences')) {
    $meta = Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$Week/exports/$kind" -ExpectedStatus 201
    $category = switch ($kind) { 'reviewer-grades' {'grades'} 'presenter-grades' {'grades'} 'votes' {'records'} default {'forms'} }
    $path = Join-Path (Join-Path $OutputRoot $category) $meta.relativePath
    $raw = [IO.File]::ReadAllText($path, [Text.UTF8Encoding]::new($false,$true))
    Assert-Example ($raw.StartsWith($headers[$kind]+$crlf) -and $raw.EndsWith($crlf) -and -not $raw.StartsWith([char]0xFEFF)) "匯出 $kind 的編碼與表頭"
    $rows = @($raw | ConvertFrom-Csv)
    Assert-Example ($rows.Count -eq $meta.rowCount) "匯出 $kind 的筆數"
    if ($kind -eq 'reviewer-grades') {
        Assert-Example ($rows.Count -eq @($reviewers.items).Count) '每週評分者一人一筆'
        foreach ($row in $rows) {
            $stored = $reviewers.items | Where-Object reviewerId -eq $row.reviewerId
            $expected = if ($null -eq $stored.gradeDisplay) {''} else {$stored.gradeDisplay}
            Assert-Example ($row.grade -ceq $expected) '匯出成績與 API 顯示值一致'
            foreach ($support in @('supportA','supportC')) {
                if ($null -eq $stored.$support) { Assert-Example ($row.$support -eq '') '未計算支持度為空欄位' }
                else { Assert-Example ([double]::Parse($row.$support,[Globalization.CultureInfo]::InvariantCulture) -eq $stored.$support) '支持度匯出保留原值精度' }
            }
        }
    }
    if ($kind -eq 'presenter-grades') {
        Assert-Example ($rows.Count -eq @($presenters.items).Count) '含缺席報告者成績'
        foreach ($row in $rows) {
            $stored = $presenters.items | Where-Object presenterId -eq $row.presenterId
            $expected = if ($null -eq $stored.gradeDisplay) {''} else {$stored.gradeDisplay}
            Assert-Example ($row.grade -ceq $expected) '報告者匯出與最終成績一致'
        }
    }
    if ($kind -eq 'votes') {
        $expectedVotes = if ($mode -eq 'VOTING') {183} else {0}
        Assert-Example ($rows.Count -eq $expectedVotes) '原始票含所有有效投票，點名及不上課為零筆'
    }
    if ($kind -eq 'submissions') {
        Assert-Example ($rows.Count -eq $expectedSubmissions) '投票與點名原始提交筆數'
        if ($rows.Count -gt 0) {
            Assert-Example ($rows[0].comment -ceq $demoComment) '中文、逗號、雙引號、換行完整保留'
            Assert-Example ($rows[0].submissionDateTime.EndsWith('+08:00')) 'CSV UTC+8'
            if ($mode -eq 'ROLL_CALL') { Assert-Example ($rows[0].bestPresenterId -eq '' -and $rows[0].worstPresenterId -eq '') '點名選項為空欄位' }
        }
    }
    $exports += $meta
}
$afterExports = Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$Week/reviewer-grades"
Assert-Example (($afterExports | ConvertTo-Json -Depth 8 -Compress) -ceq ($reviewers | ConvertTo-Json -Depth 8 -Compress)) '匯出不更動成績或支持度'
$logPath = Join-Path $OutputRoot 'logs/se-vote.log'
$logText = Get-Content -LiteralPath $logPath -Raw -Encoding utf8
Assert-Example ($logText.Contains('code=UNAUTHENTICATED') -and $logText.Contains('route=/api/auth/login') -and $logText.Contains('+08:00')) '助教可從主機讀取失敗操作日誌'
Assert-Example (-not $logText.Contains('t14-wrong-password') -and -not $logText.Contains($AdminCredential.GetNetworkCredential().Password) -and -not $logText.Contains($demoComment)) '日誌不含密碼或原始留言'
$report = [pscustomobject]@{
    scenario=$Scenario; week=$Week; mode=$mode; passed=$true
    students=68; reviewerGradeRows=@($reviewers.items).Count; presenterGradeRows=@($presenters.items).Count
    requestCount=$script:TaApiTrace.Count; requests=$script:TaApiTrace; exports=$exports
}
$report | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $OutputRoot 'verified-examples.json') -Encoding utf8
Write-Output "$Scenario / 全部範例通過；請查閱 OutputRoot/verified-examples.json（不含權杖或密碼）。"

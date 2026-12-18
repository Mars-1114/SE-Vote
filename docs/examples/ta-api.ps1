#requires -Version 7.5
# Dot-source this file. It defines helpers only; it sends no request by itself.
Import-Module Microsoft.PowerShell.Utility
$script:TaWebSession = [Microsoft.PowerShell.Commands.WebRequestSession]::new()
$script:TaApiTrace = [Collections.Generic.List[object]]::new()

function Invoke-TaApi {
    [CmdletBinding()]
    param(
        [object]$Session,
        [uri]$BaseUri,
        [Parameter(Mandatory)][ValidateSet('GET','POST','PUT','PATCH','DELETE')][string]$Method,
        [Parameter(Mandatory)][string]$Path,
        [object]$Body,
        [string]$FilePath,
        [int]$ExpectedStatus = 200
    )
    if ($Session) { $BaseUri = $Session.BaseUri }
    if (-not $BaseUri -or -not $BaseUri.IsAbsoluteUri) { throw '請提供完整的 BaseUri 或登入 Session。' }
    if (-not $Path.StartsWith('/api/')) { throw 'Path 必須以 /api/ 開頭。' }
    $request = @{
        Uri = $BaseUri.AbsoluteUri.TrimEnd('/') + $Path
        Method = $Method
        WebSession = $script:TaWebSession
        SkipHttpErrorCheck = $true
        TimeoutSec = 30
        ErrorAction = 'Stop'
    }
    if ($BaseUri.IsLoopback) { $request.NoProxy = $true }
    if ($Session) { $request.Headers = @{ Authorization = 'Bearer ' + $Session.Token } }
    if ($FilePath) {
        if ($PSBoundParameters.ContainsKey('Body')) { throw '檔案與 JSON Body 請擇一提供。' }
        $request.Form = @{ file = Get-Item -LiteralPath $FilePath -ErrorAction Stop }
    } elseif ($PSBoundParameters.ContainsKey('Body')) {
        $request.ContentType = 'application/json; charset=utf-8'
        $request.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject $Body -Depth 10 -Compress))
    }
    try { $response = Invoke-WebRequest @request }
    catch { throw "連線失敗：$Method $Path。請檢查服務位址、連線及後端日誌。" }
    $script:TaApiTrace.Add([pscustomobject]@{ method=$Method; path=$Path; status=[int]$response.StatusCode })
    $data = if ([string]::IsNullOrWhiteSpace($response.Content)) { $null } else { $response.Content | ConvertFrom-Json -DateKind String }
    if ([int]$response.StatusCode -ne $ExpectedStatus) {
        $code = if ($data.error.code) { $data.error.code } else { 'UNEXPECTED_RESPONSE' }
        throw "HTTP $([int]$response.StatusCode) / $code：$Method $Path。預期狀態為 $ExpectedStatus；請檢查操作順序與日誌。"
    }
    return $data
}

function Open-TaSession {
    [CmdletBinding()]
    param([Parameter(Mandatory)][uri]$BaseUri, [Parameter(Mandatory)][pscredential]$Credential)
    $login = Invoke-TaApi -BaseUri $BaseUri -Method POST -Path '/api/auth/login' -Body @{
        username = $Credential.UserName
        password = $Credential.GetNetworkCredential().Password
    }
    # Store only the returned token; never write the credential/token into the request trace.
    return [pscustomobject]@{ BaseUri=$BaseUri; Token=$login.token; MustChangePassword=($login.mustChangePassword -eq $true) }
}

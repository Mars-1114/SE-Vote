$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$frontend = Join-Path $repo 'apps/react-app'
$backend = Join-Path $repo 'apps/SE-form-backend'
$previousApi = $env:VITE_API_BASE
try {
    Push-Location $frontend
    try {
        npm ci --no-audit --no-fund
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
        npm test
        if ($LASTEXITCODE -ne 0) { throw 'Frontend tests failed.' }
        npm run lint
        if ($LASTEXITCODE -ne 0) { throw 'Frontend lint failed.' }
        $env:VITE_API_BASE = '/'
        npm run build
        if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
    } finally { Pop-Location }
    Push-Location $backend
    try {
        $output = Join-Path $backend 'target/package'
        & ./mvnw.cmd --batch-mode --no-transfer-progress -Pfrontend "-Dsevote.build-directory=$output" clean package
        if ($LASTEXITCODE -ne 0) { throw 'Backend package failed.' }
        Write-Output "JAR: $output/SE_form_backend-0.0.1-SNAPSHOT.jar"
    } finally { Pop-Location }
} finally { $env:VITE_API_BASE = $previousApi }

param(
    [int]$BackendPort = 18084,
    [int]$FixturePort = 18004,
    [Parameter(Mandatory)][string]$EvidenceDirectory
)
$ErrorActionPreference = 'Stop'
if ($env:DB_NAME -notmatch '^dorm_repair_redesign_[a-z0-9_]+$' -or !$env:DB_PASSWORD) {
    throw 'Configure credentials for an isolated redesign database.'
}
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$evidence = [IO.Path]::GetFullPath($EvidenceDirectory)
New-Item -ItemType Directory -Path $evidence -Force | Out-Null
$base = "http://127.0.0.1:$BackendPort"
$env:AI_SERVICE_URL = "http://127.0.0.1:$FixturePort"
$env:APP_FILE_LOCAL_ROOT = Join-Path $evidence 'uploads'
$env:APP_DEMO = 'true'
$env:AI_REVIEW_CLAIM_TIMEOUT_MINUTES = '1'
$env:AI_REVIEW_POLL_MILLIS = '500'
$env:ACCEPTANCE_AI_FIXTURE_PORT = "$FixturePort"
$env:ACCEPTANCE_AI_RECOVERY_DELAY_MS = '20000'
$env:MYSQL_PWD = $env:DB_PASSWORD
$fixture = $null
$backend = $null

function Start-LoggedProcess($Executable, $Arguments, $Directory, $Label) {
    $params = @{
        FilePath = (Get-Command $Executable).Source; ArgumentList = $Arguments; WorkingDirectory = $Directory
        WindowStyle = 'Hidden'; PassThru = $true
        RedirectStandardOutput = (Join-Path $evidence "$Label.log")
        RedirectStandardError = (Join-Path $evidence "$Label.err.log")
    }
    Start-Process @params
}

function Start-Backend($Label) {
    $arguments = @('-jar', 'target/dorm-repair-server-1.0.0.jar', "--server.port=$BackendPort", '--server.address=127.0.0.1')
    Start-LoggedProcess 'java.exe' $arguments (Join-Path $repo 'app/server') $Label
}

function Wait-For([scriptblock]$Condition, [int]$TimeoutSeconds, [string]$Description) {
    $until = [DateTimeOffset]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([DateTimeOffset]::UtcNow -lt $until) {
        $result = & $Condition
        if ($result) { return $result }
        Start-Sleep -Milliseconds 300
    }
    throw "Timed out: $Description"
}

function Wait-Backend {
    Wait-For {
        if ($backend.HasExited) { throw 'Backend exited before readiness' }
        try {
            (Invoke-RestMethod "$base/actuator/health/readiness" -TimeoutSec 2).status -eq 'UP'
        } catch { $false }
    } 30 'backend readiness' | Out-Null
}

function Read-Task([string]$Order) {
    if ($Order -notmatch '^BX\d+$') { throw 'Unexpected fixture order number' }
    $dbHost = if ($env:DB_HOST) { $env:DB_HOST } else { '127.0.0.1' }
    $dbPort = if ($env:DB_PORT) { $env:DB_PORT } else { '3306' }
    $dbUser = if ($env:DB_USER) { $env:DB_USER } else { 'root' }
    $sql = "SELECT id,status,attempts,COALESCE(claim_token,'') FROM t_ai_review_task WHERE order_no='$Order' ORDER BY requested_at DESC LIMIT 1"
    $rows = & mysql "--host=$dbHost" "--port=$dbPort" "--user=$dbUser" --batch --skip-column-names $env:DB_NAME -e $sql
    if ($LASTEXITCODE) { throw 'Could not inspect AI lease' }
    if ($rows) {
        $parts = $rows -split '\t', 4
        [pscustomobject]@{ id = $parts[0]; status = $parts[1]; attempts = [int]$parts[2]; claim = $parts[3] }
    }
}

try {
    foreach ($port in $BackendPort, $FixturePort) {
        if (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {
            throw "Port $port already in use"
        }
    }
    $backend = Start-Backend 'before-restart'
    Wait-Backend
    $password = if ($env:ACCEPTANCE_STUDENT_PASSWORD) { $env:ACCEPTANCE_STUDENT_PASSWORD } else { 'dorm@2026' }
    $login = @{ account = 'S001'; password = $password } | ConvertTo-Json -Compress
    $student = Invoke-RestMethod "$base/api/v1/auth/login" -Method Post -ContentType application/json -Body $login
    $headers = @{ Authorization = 'Bearer ' + $student.data.token }
    $client = [System.Net.Http.HttpClient]::new()
    $multipart = [System.Net.Http.MultipartFormDataContent]::new()
    try {
        $client.DefaultRequestHeaders.Add('Authorization', $headers.Authorization)
        $image = [System.Net.Http.ByteArrayContent]::new([IO.File]::ReadAllBytes(
            (Join-Path $repo 'app/screens/vue/student-home.png')))
        $image.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::new('image/png')
        $multipart.Add($image, 'file', 'recovery.png')
        $multipart.Add([System.Net.Http.StringContent]::new('BEFORE'), 'purpose')
        $upload = $client.PostAsync("$base/api/v1/files", $multipart).GetAwaiter().GetResult()
        $uploadBody = $upload.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        if (!$upload.IsSuccessStatusCode) { throw $uploadBody }
        $photo = $uploadBody | ConvertFrom-Json
    } finally {
        $multipart.Dispose()
        $client.Dispose()
    }
    $body = @{ building = 'B7'; floor = 4; room = '402'; photoIdsBefore = @($photo.data.id)
        desc = "E06-FIXTURE 进程恢复验证 $([DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds())"
    } | ConvertTo-Json -Compress
    $order = (Invoke-RestMethod "$base/api/v1/orders" -Method Post -Headers $headers -ContentType application/json -Body $body).data
    if ($order.levelSource -ne 'FALLBACK') { throw 'Order must use fallback when the fixture is offline' }

    $fixture = Start-LoggedProcess 'node.exe' 'app/tests/acceptance/ai-fixture.mjs' $repo 'recovery-fixture'
    $running = Wait-For {
        $task = Read-Task $order.no
        if ($task.status -eq 'RUNNING' -and $task.attempts -ge 2 -and $task.claim) { $task }
    } 20 'AI retry to hold a real database lease'
    $originalPid = $backend.Id
    Stop-Process -Id $originalPid -Force
    $backend.WaitForExit()
    $backend = Start-Backend 'after-restart'
    Wait-Backend
    $done = Wait-For {
        $task = Read-Task $order.no
        if ($task.status -eq 'SUCCEEDED') { $task }
        if ($task.status -in 'FAILED','FALLBACK','SUPERSEDED') { throw "Recovery ended in $($task.status)" }
    } 100 'persisted AI task recovery'
    if ($done.id -ne $running.id -or $done.attempts -ne ($running.attempts + 1) -or $done.claim) {
        throw 'Recovered task did not preserve identity or release its lease'
    }
    $report = [ordered]@{ scenario = 'E06'; order = $order.no; fallback = $order.levelSource
        originalPid = $originalPid; restartedPid = $backend.Id; taskId = $done.id
        interruptedAttempt = $running.attempts; recoveredAttempt = $done.attempts; status = $done.status }
    $report | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidence 'redesign-recovery.json') -Encoding utf8
    $report | ConvertTo-Json -Compress
} finally {
    foreach ($process in $backend, $fixture) {
        if ($process -and !$process.HasExited) { Stop-Process -Id $process.Id -Force }
    }
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

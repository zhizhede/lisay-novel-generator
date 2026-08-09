#requires -Version 5.1
# Parser E2E smoke test
# Usage: powershell -ExecutionPolicy Bypass -File scripts\test-parser.ps1

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$BASE = 'http://localhost:8080'
$USER = 'user'
$PASS = '123456'

function Step($n, $msg) { Write-Host ('[STEP ' + $n + '] ' + $msg) -ForegroundColor Cyan }
function Ok($msg)       { Write-Host ('  [OK] '   + $msg) -ForegroundColor Green }
function Fail($msg)     { Write-Host ('  [FAIL] ' + $msg) -ForegroundColor Red; exit 1 }

# 1. java alive
Step 1 'java process'
$j = Get-Process -Name java -ErrorAction SilentlyContinue | Select-Object -First 1
if ($j) { Ok ('pid=' + $j.Id) } else { Fail 'java not running' }

# 2. /actuator/health
Step 2 'health'
$h = Invoke-WebRequest -Uri ($BASE + '/actuator/health') -UseBasicParsing -TimeoutSec 5
Ok ($h.StatusCode.ToString() + ' ' + $h.Content)

# 3. find TXT via .NET API (bypass Test-Path ANSI bug)
Step 3 'txt'
$txtDir = 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\docs\txt'
$txtFile = Get-ChildItem -LiteralPath $txtDir -Filter '*.txt' -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $txtFile) { Fail 'no .txt in ' + $txtDir }
Ok ('size=' + $txtFile.Length + ' path=' + $txtFile.Name)

# 4. login
Step 4 'login /api/auth/login'
$loginBody = @{ username = $USER; password = $PASS } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri ($BASE + '/api/auth/login') -ContentType 'application/json' -Body $loginBody
$token = $loginResp.data.token
if (-not $token) { Fail 'login failed: ' + ($loginResp | ConvertTo-Json -Depth 5) }
Ok ('userId=' + $loginResp.data.userId)
$global:TOKEN = $token

# 5. upload via curl.exe (PowerShell 5.1 -Form 不接受 FileInfo)
Step 5 'POST /api/client/parser/parse'
# 探测 projectId (project_id=1 有 GBK 乱码旧记录占位，先用 2~10 找到可用 project)
$foundProjectId = $null
$jobId = $null
foreach ($p in 2,3,4,5,6,7,8,9,10) {
  $uploadTmp = [System.IO.Path]::GetTempFileName()
  & curl.exe -sS -X POST ($BASE + '/api/client/parser/parse') `
    -H ('Authorization: Bearer ' + $token) `
    -F ('file=@' + $txtFile.FullName) `
    -F ('projectId=' + $p) `
    -o $uploadTmp --max-time 60 2>&1 | Out-Null
  $respRaw = Get-Content -Raw -Path $uploadTmp
  Remove-Item $uploadTmp -ErrorAction SilentlyContinue
  try {
    $r = $respRaw | ConvertFrom-Json
    if ($r.code -eq 0) {
      $jobId = $r.data
      $foundProjectId = $p
      break
    }
  } catch {}
}
if (-not $jobId) { Fail 'upload failed for all projectId 2-10' }
Ok ('jobId=' + $jobId + ' (projectId=' + $foundProjectId + ')')

# 6. SSE stream via HttpWebRequest (PS 5.1 friendly)
Step 6 'GET /api/client/parser/{id}/stream (SSE)'
$uri = ($BASE + '/api/client/parser/' + $jobId + '/stream?lastSequenceNo=0')
$sseLog = 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\sse-events.log'
Remove-Item $sseLog -ErrorAction SilentlyContinue
$sseDone = $false
$stageReached = ''
try {
  Add-Type -AssemblyName System.Net.Http -ErrorAction SilentlyContinue
  # Use HttpWebRequest for streaming
  $req = [System.Net.HttpWebRequest]::Create($uri)
  $req.Method = 'GET'
  $req.Accept = 'text/event-stream'
  $req.Headers.Add('Authorization', ('Bearer ' + $token))
  $req.Timeout = 300000  # 5 min
  $req.ReadWriteTimeout = 300000
  $resp = $req.GetResponse()
  $stream = $resp.GetResponseStream()
  $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::UTF8)
  $startTime = Get-Date
  while (-not $sseDone) {
    if (((Get-Date) - $startTime).TotalSeconds -gt 240) { Fail 'SSE timeout 240s' }
    $line = $reader.ReadLine()
    if ($null -eq $line) { Start-Sleep -Milliseconds 100; continue }
    if ($line.StartsWith('data:')) {
      $data = $line.Substring(5).Trim()
      if ($data) {
        Add-Content -Path $sseLog -Value ('[SSE] ' + $data)
        try {
          $obj = $data | ConvertFrom-Json -ErrorAction Stop
          if ($obj.payload.stage) {
            $stg = $obj.payload.stage
            if ($stg -ne $stageReached) {
              Ok ('stage -> ' + $stg)
              $stageReached = $stg
            }
            if ($stg -eq 'COMPLETED') { $sseDone = $true }
            if ($stg -eq 'FAILED')    { Fail ('parse FAILED: ' + ($obj.payload.errorMessage)) }
          }
        } catch {}
      }
    }
  }
  $reader.Close(); $resp.Close()
  Ok 'COMPLETED reached'
} catch {
  Fail ('SSE error: ' + $_.Exception.Message)
}

# 7. final detail
Step 7 'GET /api/client/parser/{id} (final)'
$detail = Invoke-RestMethod -Method Get -Uri ($BASE + '/api/client/parser/' + $jobId) -Headers $headers
$job = $detail.data.job
Ok ('stage=' + $job.stage + ', chapters=' + $job.totalChapters + ', chars=' + $job.totalCharacters)
if ($job.stage -ne 'COMPLETED') { Fail 'final stage not COMPLETED' }

$chapCount = ($detail.data.chapters | Measure-Object).Count
$charCount = ($detail.data.characters | Measure-Object).Count
Ok ('chapters list=' + $chapCount + ', characters list=' + $charCount)

# 8. summary
Step 8 'SUMMARY'
Write-Host ('jobId=' + $jobId + ' | stage=' + $job.stage + ' | chapters=' + $chapCount + ' | characters=' + $charCount + ' | size=' + $job.fileSize) -ForegroundColor Yellow
Write-Host ('SSE log: ' + $sseLog) -ForegroundColor DarkGray
Ok 'e2e done - ParseResult page would render correctly'

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$BASE = 'http://localhost:8080'
$loginBody = @{ username = 'user'; password = '123456' } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri ($BASE + '/api/auth/login') -ContentType 'application/json' -Body $loginBody
$token = $loginResp.data.token

$txtFile = Get-ChildItem -LiteralPath 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\docs\txt' -Filter '*.txt' | Select-Object -First 1
$tmp = [System.IO.Path]::GetTempFileName()
& curl.exe -sS -X POST ($BASE + '/api/client/parser/parse') `
  -H ('Authorization: Bearer ' + $token) `
  -F ('file=@' + $txtFile.FullName) `
  -F 'projectId=8' `
  -o $tmp --max-time 60 2>&1 | Out-Null
$respRaw = Get-Content -Raw $tmp
Remove-Item $tmp -ErrorAction SilentlyContinue
$r = $respRaw | ConvertFrom-Json
$jobId = $r.data
Write-Host ('uploaded jobId=' + $jobId)

# 立刻 jstack（任务大概率还在跑）
Start-Sleep -Milliseconds 200
$jstack = (Get-Command jstack.exe -ErrorAction SilentlyContinue).Source
if (-not $jstack) {
  $java = (Get-Command java.exe -ErrorAction SilentlyContinue).Source
  if ($java) { $jstack = (Split-Path $java -Parent) + '\jstack.exe' }
}
$backend = (Get-NetTCPConnection -LocalPort 8080 -State Listen | Select-Object -First 1).OwningProcess
$jtmp = [System.IO.Path]::GetTempFileName()
& $jstack $backend > $jtmp 2>&1
$lines = Get-Content $jtmp
Remove-Item $jtmp -ErrorAction SilentlyContinue

Write-Host '--- novel-parse 线程堆栈 ---'
$inside = $false
$cnt = 0
foreach ($line in $lines) {
  if ($line -match '^"novel-parse') {
    $inside = $true
    $cnt = 0
    Write-Host $line
    continue
  }
  if ($inside) {
    $cnt++
    if ($cnt -le 30) { Write-Host $line }
    if ($line -eq '') { $inside = $false }
  }
}

# 等 5 秒看 DB
Start-Sleep -Seconds 5
$detail = Invoke-RestMethod -Method Get -Uri ($BASE + '/api/client/parser/' + $jobId) -Headers @{ Authorization = ('Bearer ' + $token) }
Write-Host ('--- after 5s ---')
Write-Host ('stage=' + $detail.data.job.stage + ' status=' + $detail.data.job.status + ' err=' + $detail.data.job.errorMessage)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$BASE = 'http://localhost:8080'
# 登录拿 token
$loginBody = @{ username = 'user'; password = '123456' } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri ($BASE + '/api/auth/login') -ContentType 'application/json' -Body $loginBody
$token = $loginResp.data.token
$headers = @{ Authorization = ('Bearer ' + $token) }

Write-Host '--- /actuator ---'
try {
  $r = Invoke-WebRequest -Uri ($BASE + '/actuator') -UseBasicParsing -TimeoutSec 3
  Write-Host $r.Content
} catch { Write-Host ('err=' + $_.Exception.Message) }

Write-Host '--- /actuator/beans (filter) ---'
try {
  $r = Invoke-WebRequest -Uri ($BASE + '/actuator/beans') -UseBasicParsing -TimeoutSec 5
  $beans = ($r.Content | ConvertFrom-Json).contexts.application.beans.PSObject.Properties
  foreach ($bp in $beans) {
    $n = $bp.Name
    if ($n -match 'parse|novelParse|Orchestrator|ChapterSplit') {
      Write-Host ('BEAN: ' + $n)
    }
  }
} catch { Write-Host ('err=' + $_.Exception.Message) }

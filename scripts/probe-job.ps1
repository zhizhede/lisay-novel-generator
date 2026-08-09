#requires -Version 5.1
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$BASE = 'http://localhost:8080'

# 登录拿 token
$loginBody = @{ username = 'user'; password = '123456' } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri ($BASE + '/api/auth/login') -ContentType 'application/json' -Body $loginBody
$token = $loginResp.data.token
$headers = @{ Authorization = ('Bearer ' + $token) }

# 查最近 3 个 job
$list = Invoke-RestMethod -Method Get -Uri ($BASE + '/api/client/parser?page=1&size=5') -Headers $headers
Write-Host ('list.code=' + $list.code)
if ($list.data) {
  foreach ($j in $list.data) {
    Write-Host ('  id=' + $j.job.id + ' stage=' + $j.job.stage + ' status=' + $j.job.status + ' progress=' + $j.progress + ' project=' + $j.job.projectId + ' file=' + $j.job.fileName)
  }
} else {
  Write-Host ('list=' + ($list | ConvertTo-Json -Depth 4))
}

# 取最新一个 job 详细
$latestId = $list.data[0].job.id
Write-Host ('--- detail id=' + $latestId + ' ---')
$detail = Invoke-RestMethod -Method Get -Uri ($BASE + '/api/client/parser/' + $latestId) -Headers $headers
Write-Host ('detail=' + ($detail | ConvertTo-Json -Depth 4))

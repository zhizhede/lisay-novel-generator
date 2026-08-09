#requires -Version 5.1
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$BASE = 'http://localhost:8080'
$USER = 'user'
$PASS = '123456'

# 登录
$loginBody = @{ username = $USER; password = $PASS } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri ($BASE + '/api/auth/login') -ContentType 'application/json' -Body $loginBody
$token = $loginResp.data.token
Write-Host ('token-prefix=' + $token.Substring(0,20))

# 找 txt
$txtFile = Get-ChildItem -LiteralPath 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\docs\txt' -Filter '*.txt' | Select-Object -First 1
Write-Host ('txt=' + $txtFile.Name + ' size=' + $txtFile.Length)

# 试 projectId=2 看看是否成功
foreach ($p in 1,2,3,4,5) {
  Write-Host ('--- projectId=' + $p + ' ---')
  $tmp = [System.IO.Path]::GetTempFileName()
  & curl.exe -sS -X POST ($BASE + '/api/client/parser/parse') `
    -H ('Authorization: Bearer ' + $token) `
    -F ('file=@' + $txtFile.FullName) `
    -F ('projectId=' + $p) `
    -o $tmp --max-time 30 2>&1 | Out-Null
  Write-Host (Get-Content -Raw $tmp)
  Remove-Item $tmp -ErrorAction SilentlyContinue
}

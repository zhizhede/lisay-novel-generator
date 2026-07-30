# 重新登录拿新 token
$R = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"user","password":"123456"}'
$C = $R.data.token
[System.IO.File]::WriteAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/client.tok', $C, [System.Text.UTF8Encoding]::new($false))

$R2 = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}'
$A = $R2.data.token
[System.IO.File]::WriteAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', $A, [System.Text.UTF8Encoding]::new($false))

Write-Host "Tokens refreshed"

$hC = @{ Authorization = "Bearer $C"; 'Content-Type' = 'application/json; charset=utf-8' }
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }

Write-Host ""
Write-Host "=== 🐛 #1 验证 1: non-existent skill code (期望 code=4113) ==="
$body = @{ skillCode = "novel.nonexistent"; sessionId = "verify-bugfix-1"; userInput = "test" } | ConvertTo-Json -Compress
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hC -Body $body
    Write-Host "  code=$($r.code) msg=$($r.message)"
    if ($r.code -eq 4113) { Write-Host "  ✅ BUG #1 FIXED" -ForegroundColor Green }
    elseif ($r.code -eq 0) { Write-Host "  ❌ BUG #1 NOT FIXED (still code=0)" -ForegroundColor Red }
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 🐛 #1 验证 2: empty userInput (期望 code=2000) ==="
$body = @{ skillCode = "novel.outline"; sessionId = "verify-bugfix-2"; userInput = "" } | ConvertTo-Json -Compress
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hC -Body $body
    Write-Host "  code=$($r.code) msg=$($r.message)"
    if ($r.code -eq 2000) { Write-Host "  ✅ InputLengthGuard OK" -ForegroundColor Green }
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 🐛 #2 验证: optimistic lock conflict (期望 至少一个 3001) ==="
# 创建临时项目
$cr = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/projects' -Headers $hA -Body '{"code":"optlock-verify-002","title":"OPT测试","genre":"FANTASY","targetWordCount":1000,"targetChapterCount":1,"description":"opt"}'
$ID = $cr.data
Write-Host "  Created project id=$ID"
# 改 status 0 一次，2 一次触发乐观锁场景
$j1 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT测试","genre":"FANTASY","targetWordCount":1000,"targetChapterCount":1,"status":1,"description":"opt"}' } -ArgumentList $hA, $ID
$j2 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT测试","genre":"FANTASY","targetWordCount":1000,"targetChapterCount":1,"status":1,"description":"opt"}' } -ArgumentList $hA, $ID
$j3 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT测试","genre":"FANTASY","targetWordCount":1000,"targetChapterCount":1,"status":1,"description":"opt"}' } -ArgumentList $hA, $ID
Wait-Job $j1, $j2, $j3 | Out-Null
$codes = @()
foreach ($j in @($j1, $j2, $j3)) {
    $r = Receive-Job $j
    Remove-Job $j | Out-Null
    if ($r.code) { $codes += $r.code }
}
Write-Host "  Response codes: $($codes -join ', ')"
if ($codes -contains 3001) { Write-Host "  ✅ BUG #2 FIXED (3001 detected)" -ForegroundColor Green }
elseif ($codes -contains 3000) { Write-Host "  ⚠ 3000 returned" -ForegroundColor Yellow }
else { Write-Host "  All requests succeeded (no conflict)" -ForegroundColor Green }

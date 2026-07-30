# 重新登录拿 token
$R = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}'
$A = $R.data.token
[System.IO.File]::WriteAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', $A, [System.Text.UTF8Encoding]::new($false))
$ALen = $A.Length
Write-Host "admin.tok length: $ALen"

$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }

# 1. 创建临时项目
$cr = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/projects' -Headers $hA -Body '{"code":"optlock-verify-003","title":"OPT","genre":"FANTASY","targetWordCount":1000,"targetChapterCount":1,"description":"opt"}'
$ID = $cr.data
Write-Host "Created project id=$ID, cr.code=$($cr.code)"

# 2. SQL 改 version 触发乐观锁
$sqlResult = docker exec pg-vector psql -U postgres -d novel_generator -c "UPDATE novel_project SET version=999 WHERE id=$ID" 2>&1 | Out-String
Write-Host "SQL: $sqlResult"

# 3. 1) 简单 update 应 OK (service 拿到新 version=999)
$up1 = Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT1","genre":"FANTASY","targetWordCount":2000,"targetChapterCount":2,"status":1,"description":"x1"}'
Write-Host "  Step 1 (after SQL bump): code=$($up1.code) msg=$($up1.message)"

# 4. 2) 模拟乐观锁：service 读 version=N → 同时 SQL 改 version=N+1 → service UPDATE 应该触发冲突
# 实际很难触发，除非并发。让我用更简单的方式：传一个过时的 version。
# 实际上 P3 用了 MP 自动乐观锁（不传 version 也能用），但需要并发。
# 退而求其次：构造一个必定冲突的 SQL 序列
$curVersion = docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT version FROM novel_project WHERE id=$ID" 2>&1 | Out-String
Write-Host "  Current version: $curVersion"

# 模拟场景：service SELECT (version=N)，然后 SQL 改 N+1，然后 service UPDATE → conflict
# 用 Invoke-RestMethod + Start-Job 模式
$j1 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT-race-1","genre":"FANTASY","targetWordCount":2000,"targetChapterCount":2,"status":1,"description":"x1"}' } -ArgumentList $hA, $ID
Start-Sleep -Milliseconds 30
$j2 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT-race-2","genre":"FANTASY","targetWordCount":2000,"targetChapterCount":2,"status":1,"description":"x2"}' } -ArgumentList $hA, $ID
Start-Sleep -Milliseconds 30
$j3 = Start-Job -ScriptBlock { param($hA, $ID) Invoke-RestMethod -Method PUT -Uri "http://localhost:8080/api/admin/novel/projects/$ID" -Headers $hA -Body '{"title":"OPT-race-3","genre":"FANTASY","targetWordCount":2000,"targetChapterCount":2,"status":1,"description":"x3"}' } -ArgumentList $hA, $ID
Wait-Job $j1, $j2, $j3 | Out-Null
$codes = @()
foreach ($j in @($j1, $j2, $j3)) {
    $r = Receive-Job $j
    Remove-Job $j | Out-Null
    if ($r.code) { $codes += $r.code }
}
Write-Host "  Race codes: $($codes -join ', ')"

if ($codes -contains 3001) {
    Write-Host "  ✅ BUG #2 FIXED (3001 OPTIMISTIC_LOCK)" -ForegroundColor Green
} elseif ($codes -contains 3000) {
    Write-Host "  ❌ BUG #2 NOT FIXED (3000 still)" -ForegroundColor Red
} else {
    Write-Host "  ⚠ No conflict (all succeeded, may need more jobs)" -ForegroundColor Yellow
}

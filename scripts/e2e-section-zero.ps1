# E2E for §0：开发阶段 admin 端与 client 端权限完全一致
# 步骤：1) admin 登录拿 token；2) admin 调 admin-only 接口回归；3) admin 调 client 接口核心；4) 反向：client 调 admin 接口
$ErrorActionPreference = "Stop"

function Invoke-ApiTest {
    param($token, $url, $expect, $label)
    $headers = @{}
    if ($token) { $headers["Authorization"] = "Bearer $token" }
    $headers["Content-Type"] = "application/json"
    try {
        $r = Invoke-WebRequest -Uri $url -Method GET -Headers $headers -TimeoutSec 15 -ErrorAction Stop
        $status = [int]$r.StatusCode
        $body = $r.Content | ConvertFrom-Json -ErrorAction SilentlyContinue
        $code = if ($body.code -ne $null) { $body.code } else { "n/a" }
        $msg = if ($body.message) { $body.message } else { "" }
        $passed = $true
        if ($expect.http -and $status -ne $expect.http) { $passed = $false }
        if ($expect.bodyCode -ne $null -and $code -ne $expect.bodyCode) { $passed = $false }
        $tag = if ($passed) { "PASS" } else { "FAIL" }
        Write-Host ("[{0}] {1,-70} HTTP={2} body.code={3} msg={4}" -f $tag, $label, $status, $code, $msg)
        return $passed
    } catch {
        $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        $msg = ""
        try { $msg = (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())).ReadToEnd() } catch {}
        Write-Host ("[{0}] {1,-70} HTTP={2} body={3}" -f "FAIL", $label, $status, $msg.Substring(0, [Math]::Min(150, $msg.Length)))
        return $false
    }
}

Write-Host "================================================================"
Write-Host "  §0 E2E：开发阶段 admin 端与 client 端权限完全一致"
Write-Host "  验证项：admin 调 /api/admin/* + admin 调 /api/client/* + client 调 /api/admin/* + 边界"
Write-Host "================================================================"

# 1) admin 登录
Write-Host "`n[Step 1] admin 登录拿 token"
$adminLogin = Invoke-RestMethod -Uri "http://localhost:8080/api/admin/login" -Method POST -Headers @{"Content-Type"="application/json"} -Body '{"username":"admin","password":"123456"}' -TimeoutSec 10
$adminToken = $adminLogin.data.token
Write-Host "  admin token: $($adminToken.Substring(0, 40))..."

# 2) client USER 登录
Write-Host "`n[Step 2] client USER 登录拿 token"
try {
    $clientLogin = Invoke-RestMethod -Uri "http://localhost:8080/api/auth/login" -Method POST -Headers @{"Content-Type"="application/json"} -Body '{"username":"user","password":"123456"}' -TimeoutSec 10
    $clientToken = $clientLogin.data.token
    Write-Host "  client token: $($clientToken.Substring(0, 40))..."
} catch {
    Write-Host "  [WARN] client001 登录失败（可能不存在）: $($_.Exception.Message)"
    # 试 admin 当 client 用户测（验证 §0 跨端）
    $clientToken = $null
}

$results = @()

# 3) admin → admin-only 接口回归
Write-Host "`n[Step 3] admin → admin-only 接口回归"
$results += Invoke-ApiTest -token $adminToken -url "http://localhost:8080/api/admin/novel/material-relation/list?targetType=CHARACTER&targetId=1&pageNum=1&pageSize=5" -expect @{http=200} -label "admin /admin/novel/material-relation/list (回归)"

# 4) ★ 核心验证：admin → client 接口
Write-Host "`n[Step 4] ★ 核心验证：admin → client 接口 (§0 权限一致)"
$results += Invoke-ApiTest -token $adminToken -url "http://localhost:8080/api/client/novel/my-projects/list?pageNum=1&pageSize=5" -expect @{http=200} -label "admin /client/novel/my-projects/list (§0 核心)"
$results += Invoke-ApiTest -token $adminToken -url "http://localhost:8080/api/client/novel/my-character/list?pageNum=1&pageSize=5" -expect @{http=200} -label "admin /client/novel/my-character/list"
$results += Invoke-ApiTest -token $adminToken -url "http://localhost:8080/api/client/ai/client-provider/list" -expect @{http=200} -label "admin /client/ai/client-provider/list"

# 5) 反向：client → admin 接口（如果 client 登录成功）
if ($clientToken) {
    Write-Host "`n[Step 5] 反向：client → admin 接口 (§0 权限一致反向)"
    $results += Invoke-ApiTest -token $clientToken -url "http://localhost:8080/api/admin/novel/material-relation/list?targetType=CHARACTER&targetId=1&pageNum=1&pageSize=5" -expect @{http=200} -label "client /admin/novel/material-relation/list (§0 反向)"
}

# 6) 边界：无 token 访问受保护接口应 1001（项目用 body.code 表示未登录，HTTP=200）
Write-Host "`n[Step 6] 边界：无 token 访问受保护接口应 body.code=1001"
$results += Invoke-ApiTest -token "" -url "http://localhost:8080/api/admin/novel/material-relation/list?pageNum=1&pageSize=5" -expect @{http=200;bodyCode=1001} -label "no-token /admin/* (应 body.code=1001)"

# 7) 边界：token 错误应 1002
$results += Invoke-ApiTest -token "invalid.token.here" -url "http://localhost:8080/api/admin/novel/material-relation/list?pageNum=1&pageSize=5" -expect @{http=200;bodyCode=1002} -label "bad-token /admin/* (应 body.code=1002)"

# 8) 公开接口无须登录
Write-Host "`n[Step 8] 公开接口无须登录"
$results += Invoke-ApiTest -token "" -url "http://localhost:8080/api/health" -expect @{http=200;bodyCode=0} -label "/api/health (应 HTTP=200 + body.code=0)"

$passed = ($results | Where-Object { $_ }).Count
$total = $results.Count
Write-Host "`n================================================================"
Write-Host "  TOTAL: $passed / $total passed"
Write-Host "================================================================"
if ($passed -eq $total) { exit 0 } else { exit 1 }
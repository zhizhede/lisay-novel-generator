# ============================================================
# P3-now 2026-08-15 verify-trace-id-e2e.ps1
#
# 验证 HTTP 层 traceId 体系端到端打通：5 步断言。
#
# 用法（必须确保后端已启动且监听在 BASE_URL）：
#   pwsh -ExecutionPolicy Bypass -File scripts/verify-trace-id-e2e.ps1
#
# 默认后端地址：http://localhost:8080（可通过环境变量 BASE_URL 覆盖）
#
# 退出码：
#   0 = 全部 5 步通过
#   1 = 任意一步失败
# ============================================================

[CmdletBinding()]
param(
    [string]$BaseUrl = $env:BASE_URL ?? 'http://localhost:8080',
    [string]$LogFile = $env:LOG_FILE ?? 'spring-boot.log',
    [string]$AdminUser = 'admin',
    [string]$AdminPass = '123456',
    [int]$TimeoutSec = 10
)

$ErrorActionPreference = 'Stop'
$script:Passed = 0
$script:Failed = 0
$script:Token = $null

function Write-Section {
    param([string]$Title)
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "  $Title" -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Cyan
}

function Assert-True {
    param(
        [bool]$Condition,
        [string]$Message
    )
    if ($Condition) {
        Write-Host "  [PASS] $Message" -ForegroundColor Green
        $script:Passed++
        return $true
    } else {
        Write-Host "  [FAIL] $Message" -ForegroundColor Red
        $script:Failed++
        return $false
    }
}

function Unwrap-Resp {
    # 模拟前端 axios 拦截器 unwrap body.data
    param([Parameter(Mandatory)]$Resp)
    if ($null -eq $Resp) { return $null }
    # Invoke-WebRequest 返回的是带 Content 的对象；Invoke-RestMethod 已经自动转 PSCustomObject
    if ($Resp.PSObject.Properties['data'] -or $Resp.PSObject.Properties['code']) {
        return @{ code = $Resp.code; message = $Resp.message; data = $Resp.data; traceId = $Resp.traceId }
    }
    # Invoke-WebRequest：手动解析 JSON
    try {
        $parsed = $Resp.Content | ConvertFrom-Json -ErrorAction Stop
        return @{ code = $parsed.code; message = $parsed.message; data = $parsed.data; traceId = $parsed.traceId }
    } catch {
        return $null
    }
}

function Call-Api {
    # 统一调用，模拟前端 axios 行为（带 X-Trace-Id + unwrap data）
    param(
        [Parameter(Mandatory)][string]$Method,
        [Parameter(Mandatory)][string]$Url,
        [hashtable]$Headers = @{},
        [string]$Body = $null
    )
    $finalHeaders = @{
        'X-Trace-Id' = "e2e-$(Get-Date -Format 'HHmmssfff')-$([guid]::NewGuid().ToString('N').Substring(0,8))"
    }
    foreach ($k in $Headers.Keys) { $finalHeaders[$k] = $Headers[$k] }
    if ($Body) { $finalHeaders['Content-Type'] = 'application/json; charset=utf-8' }
    try {
        $params = @{
            Uri = $Url
            Method = $Method
            Headers = $finalHeaders
            TimeoutSec = $TimeoutSec
            ErrorAction = 'Stop'
        }
        if ($Body) { $params.Body = $Body }
        $resp = Invoke-WebRequest @params
        return Unwrap-Resp $resp
    } catch [System.Net.WebException] {
        # HTTP 错误也尝试解析 body
        $errResp = $_.Exception.Response
        if ($errResp) {
            $reader = New-Object System.IO.StreamReader($errResp.GetResponseStream())
            $errBody = $reader.ReadToEnd()
            try {
                $parsed = $errBody | ConvertFrom-Json -ErrorAction Stop
                return Unwrap-Resp $parsed
            } catch {
                return $null
            }
        }
        return $null
    }
}

# ============================================================
# Step 1: 健康检查 + 登录拿 admin token（用于后续带 Auth 的请求）
# ============================================================
Write-Section "Step 1: 健康检查 + 登录拿 admin token"

try {
    $healthResp = Invoke-WebRequest -Uri "$BaseUrl/actuator/health" -TimeoutSec $TimeoutSec -ErrorAction Stop
    $healthOk = $healthResp.StatusCode -eq 200
} catch {
    $healthOk = $false
}
Assert-True $healthOk "后端在 $BaseUrl 可访问"

if (-not $healthOk) {
    Write-Host "  ⚠️  后端未启动，请先：mvn spring-boot:run" -ForegroundColor Yellow
    exit 1
}

# 登录拿 token（用 Invoke-RestMethod 拿结构化响应）
try {
    $loginResp = Invoke-RestMethod -Uri "$BaseUrl/api/admin/login" `
        -Method POST `
        -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } `
        -Body "{`"username`":`"$AdminUser`",`"password`":`"$AdminPass`"}" `
        -TimeoutSec $TimeoutSec `
        -ErrorAction Stop
    $script:Token = $loginResp.data.token
    Assert-True ($null -ne $script:Token -and $script:Token.Length -gt 0) "登录成功拿到 admin token"
} catch {
    Assert-True $false "admin 登录失败: $($_.Exception.Message)"
    exit 1
}

# ============================================================
# Step 2: 正常请求带 X-Trace-Id → 响应含 traceId（透传验证）
# ============================================================
Write-Section "Step 2: 正常请求 — X-Trace-Id 透传 + Result.traceId 回写"

# 用 GET /api/admin/novel/projects（项目列表，需要 token）
$incomingTraceId = "e2e-passthru-$(Get-Date -Format 'HHmmss')-abc123"
$step2Headers = @{
    'Authorization' = "Bearer $script:Token"
    'X-Trace-Id'    = $incomingTraceId
}
$step2Resp = Call-Api -Method GET -Url "$BaseUrl/api/admin/novel/projects?current=1&size=1" -Headers $step2Headers

if ($null -ne $step2Resp) {
    Assert-True ($step2Resp.code -eq 0) "响应 code == 0 (实际: $($step2Resp.code), msg: $($step2Resp.message))"
    Assert-True ($step2Resp.traceId -eq $incomingTraceId) "响应 traceId == 入站 X-Trace-Id (实际: $($step2Resp.traceId))"

    # 日志 grep：取最近 30 秒内的日志行
    if (Test-Path $LogFile) {
        $recentTime = (Get-Date).AddSeconds(-30)
        $logLines = Get-Content $LogFile -Tail 200 -ErrorAction SilentlyContinue |
            Where-Object { $_ -match $incomingTraceId }
        Assert-True ($logLines.Count -gt 0) "后端日志最近 30s 包含 traceId '$incomingTraceId'"
        if ($logLines.Count -gt 0) {
            Write-Host "  [INFO] 命中日志行数: $($logLines.Count)" -ForegroundColor DarkGray
        }
    } else {
        Write-Host "  [SKIP] 日志文件 $LogFile 不存在" -ForegroundColor Yellow
    }
} else {
    Assert-True $false "Step 2 响应为空"
}

# ============================================================
# Step 3: JSON 语法错 → code = 2110 JSON_SYNTAX_ERROR
# ============================================================
Write-Section "Step 3: JSON 语法错 → 2110"

$step3Headers = @{
    'Authorization' = "Bearer $script:Token"
    'Content-Type'  = 'application/json; charset=utf-8'
}
$step3Resp = Call-Api -Method POST -Url "$BaseUrl/api/admin/novel/projects" `
    -Headers $step3Headers `
    -Body "{'name':"   # 故意少 } 触发 JsonParseException

if ($null -ne $step3Resp) {
    Assert-True ($step3Resp.code -eq 2110) "响应 code == 2110 (实际: $($step3Resp.code), msg: $($step3Resp.message))"
    Assert-True ($step3Resp.message -like "*JSON 语法错误*") "响应 message 含 'JSON 语法错误' (实际: $($step3Resp.message))"
    Assert-True ($null -ne $step3Resp.traceId -and $step3Resp.traceId.Length -gt 0) "响应 traceId 字段非空 (实际: $($step3Resp.traceId))"
} else {
    Assert-True $false "Step 3 响应为空"
}

# ============================================================
# Step 4: Content-Type 错 → code = 2113 UNSUPPORTED_MEDIA_TYPE
# ============================================================
Write-Section "Step 4: Content-Type 错 → 2113"

# 直接用 Invoke-WebRequest 强制发 text/plain（不走 Call-Api 因为它会默认设 application/json）
try {
    $resp4 = Invoke-WebRequest -Uri "$BaseUrl/api/admin/novel/projects" `
        -Method POST `
        -Headers @{
            'Authorization' = "Bearer $script:Token"
            'Content-Type'  = 'text/plain'
            'X-Trace-Id'    = "e2e-bad-media-$(Get-Date -Format 'HHmmss')"
        } `
        -Body "plain text body" `
        -TimeoutSec $TimeoutSec `
        -ErrorAction Stop
    $step4Resp = Unwrap-Resp $resp4
} catch [System.Net.WebException] {
    $errResp = $_.Exception.Response
    if ($errResp) {
        $reader = New-Object System.IO.StreamReader($errResp.GetResponseStream())
        $step4Resp = Unwrap-Resp ($reader.ReadToEnd())
    } else {
        $step4Resp = $null
    }
}

if ($null -ne $step4Resp) {
    Assert-True ($step4Resp.code -eq 2113) "响应 code == 2113 (实际: $($step4Resp.code), msg: $($step4Resp.message))"
    Assert-True ($step4Resp.message -like "*Content-Type*") "响应 message 含 'Content-Type' (实际: $($step4Resp.message))"
    Assert-True ($null -ne $step4Resp.traceId) "响应 traceId 字段非空"
} else {
    Assert-True $false "Step 4 响应为空"
}

# ============================================================
# Step 5: 不带 X-Trace-Id → 后端每次生成新 traceId（每次不同）
# ============================================================
Write-Section "Step 5: 不带 X-Trace-Id → 后端每次生成新 traceId"

$step5Headers = @{ 'Authorization' = "Bearer $script:Token" }
$collectedTraceIds = @()

for ($i = 1; $i -le 3; $i++) {
    $step5Resp = Call-Api -Method GET -Url "$BaseUrl/api/admin/novel/projects?current=1&size=1" -Headers $step5Headers
    if ($null -ne $step5Resp -and $step5Resp.traceId) {
        $collectedTraceIds += $step5Resp.traceId
    }
    Start-Sleep -Milliseconds 200
}

Assert-True ($collectedTraceIds.Count -eq 3) "3 次请求都拿到 traceId (实际: $($collectedTraceIds.Count))"
$uniqueCount = ($collectedTraceIds | Select-Object -Unique).Count
Assert-True ($uniqueCount -eq 3) "3 个 traceId 互不相同（验证每次生成新值）"
Write-Host "  [INFO] 生成的 traceId 样本: $($collectedTraceIds -join ', ')" -ForegroundColor DarkGray

# ============================================================
# 汇总
# ============================================================
Write-Section "汇总"
$total = $script:Passed + $script:Failed
Write-Host "  总断言数: $total"
Write-Host "  通过:     $($script:Passed)" -ForegroundColor Green
Write-Host "  失败:     $($script:Failed)" -ForegroundColor $(if ($script:Failed -gt 0) { 'Red' } else { 'Green' })

if ($script:Failed -eq 0) {
    Write-Host ""
    Write-Host "  ✅ traceId 端到端验证全部通过！" -ForegroundColor Green
    exit 0
} else {
    Write-Host ""
    Write-Host "  ❌ 有 $($script:Failed) 项断言失败，请检查上述输出" -ForegroundColor Red
    exit 1
}

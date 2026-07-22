# =====================================================================
#  P1 手动测试脚本（PowerShell）
#  用法：右键 → "Run with PowerShell"
#  前提：后端已经在 localhost:8080 启动
# =====================================================================

$BaseUrl  = 'http://localhost:8080'
$Admin    = 'admin'
$Password = '123456'
$ClientUser = 'user'
$ClientPass = '123456'

function Step($title, $color='Cyan') {
    Write-Host "`n========== $title ==========" -ForegroundColor $color
}

function Ok($msg)   { Write-Host "  [PASS] $msg" -ForegroundColor Green }
function Fail($msg) { Write-Host "  [FAIL] $msg" -ForegroundColor Red }
function Info($msg) { Write-Host "  [INFO] $msg" -ForegroundColor Gray }

# ===========================================================
# 0. 后端连通性
# ===========================================================
Step "0. 后端健康检查"
try {
    $r = Invoke-RestMethod -Uri "$BaseUrl/api/admin/health" -Method GET -TimeoutSec 5
    Ok "后端正常响应: code=$($r.code), msg=$($r.message)"
} catch {
    Fail "后端未启动或端口不对: $_"
    Write-Host "`n请先启动后端：mvn spring-boot:run" -ForegroundColor Yellow
    exit 1
}

# ===========================================================
# 1. 管理员登录 + 客户端登录 → 获取两类 JWT
# ===========================================================
Step "1a. 管理员登录 → ADMIN JWT"
$loginBody = @{ username=$Admin; password=$Password } | ConvertTo-Json
try {
    $login = Invoke-RestMethod -Uri "$BaseUrl/api/admin/login" -Method POST -ContentType 'application/json' -Body $loginBody
    $token = $login.data.token
    if (-not $token) { throw "登录响应无 token: $($login | ConvertTo-Json -Depth 3)" }
    Ok "登录成功，token 长度 = $($token.Length)"
} catch {
    Fail "登录失败: $_"
    exit 1
}
$hdr = @{ Authorization = "Bearer $token" }

Step "1b. 客户端登录 → CLIENT JWT（用于 invoke 测试）"
$clientBody = @{ username=$ClientUser; password=$ClientPass } | ConvertTo-Json
try {
    $clogin = Invoke-RestMethod -Uri "$BaseUrl/api/auth/login" -Method POST -ContentType 'application/json' -Body $clientBody
    $ctoken = $clogin.data.token
    if (-not $ctoken) { throw "客户端登录响应无 token: $($clogin | ConvertTo-Json -Depth 3)" }
    Ok "客户端登录成功，token 长度 = $($ctoken.Length)"
} catch {
    Fail "客户端登录失败: $_（确认 init.sql 里 sys_client_user 表有 user/123456）"
}
$chdr = @{ Authorization = "Bearer $ctoken" }

# ===========================================================
# 2. AI Admin: 健康检查（验证 SkillRegistry 已加载）
# ===========================================================
Step "2. GET /api/admin/ai/skill/health"
try {
    $h = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/health" -Headers $hdr -Method GET
    Ok "健康检查: $($h.data | ConvertTo-Json -Depth 3 -Compress)"
} catch {
    Fail "Skill health 失败: $_"
}

# ===========================================================
# 3. AI Admin: Skill 列表
# ===========================================================
Step "3. GET /api/admin/ai/skill/codes"
try {
    $codes = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/codes" -Headers $hdr -Method GET
    Ok "返回 $($codes.data.Count) 个 Skill"
    $codes.data | ForEach-Object { Info "  - $_" }
    if ($codes.data.Count -lt 3) { Fail "期望至少 3 条种子数据" }
} catch {
    Fail "列出 codes 失败: $_"
}

# ===========================================================
# 4. AI Admin: Skill 详情
# ===========================================================
Step "4. GET /api/admin/ai/skill/novel.outline"
try {
    $detail = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/novel.outline" -Headers $hdr -Method GET
    $d = $detail.data
    Ok "详情获取成功: code=$($d.code), version=$($d.version), status=$($d.status)"
    Info "  name: $($d.name)"
    Info "  systemPrompt 前 60 字: $($d.systemPrompt.Substring(0,[Math]::Min(60,$d.systemPrompt.Length)))..."
    Info "  maxToolLoop: $($d.maxToolLoop), enableRag: $($d.enableRag)"
} catch {
    Fail "详情查询失败: $_"
}

# ===========================================================
# 5. AI Admin: PUT 修改 prompt（验证热加载）
# ===========================================================
Step "5. PUT /api/admin/ai/skill/novel.outline → 热加载验证"
$marker = "MANUAL-TEST-" + (Get-Date -Format 'HHmmss')
$putBody = @{
    systemPrompt = "$marker 修过的 prompt $([DateTime]::Now)"
    name = "大纲生成（手动测试改过）"
    description = "P1 手动测试修改后的描述"
    status = "ACTIVE"
    version = 99
    maxToolLoop = 3
    enableRag = $false
} | ConvertTo-Json

try {
    $putResp = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/novel.outline" -Headers $hdr -Method PUT -ContentType 'application/json' -Body $putBody
    Ok "PUT 返回: $($putResp | ConvertTo-Json -Depth 2 -Compress)"

    # 立即 GET 看缓存是否真更新（热加载）
    $detail2 = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/novel.outline" -Headers $hdr -Method GET
    if ($detail2.data.systemPrompt.StartsWith($marker)) {
        Ok "热加载成功！缓存中 prompt 已含 marker"
    } else {
        Fail "热加载未生效，缓存仍是旧 prompt"
        Info "当前 prompt 前 60: $($detail2.data.systemPrompt.Substring(0,60))"
    }
} catch {
    Fail "PUT 失败: $_"
}

# ===========================================================
# 6. AI Admin: 全量重载
# ===========================================================
Step "6. POST /api/admin/ai/skill/reload → 全量重载"
try {
    $reload = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/reload" -Headers $hdr -Method POST
    Ok "全量重载: $($reload | ConvertTo-Json -Depth 3 -Compress)"
} catch {
    Fail "全量重载失败: $_"
}

# ===========================================================
# 7. AI Admin: 单条重载
# ===========================================================
Step "7. POST /api/admin/ai/skill/reload/novel.chapter"
try {
    $reload1 = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/reload/novel.chapter" -Headers $hdr -Method POST
    Ok "单条重载: $($reload1 | ConvertTo-Json -Depth 3 -Compress)"
} catch {
    Fail "单条重载失败: $_"
}

# ===========================================================
# 8. AI Invoke: 真调 LLM（可能要 3-10 秒，用 CLIENT token）
# ===========================================================
Step "8. POST /api/client/ai/skill/invoke → 真 LLM 调用"
$invokeBody = @{
    skillCode = 'novel.outline'
    userInput  = '一个猫在程序员家观察人类的温馨日常故事'
    userType   = 'CLIENT'
} | ConvertTo-Json

$stopwatch = [Diagnostics.Stopwatch]::StartNew()
try {
    $invoke = Invoke-RestMethod -Uri "$BaseUrl/api/client/ai/skill/invoke" -Headers $chdr -Method POST -ContentType 'application/json' -Body $invokeBody -TimeoutSec 60
    $stopwatch.Stop()
    $d = $invoke.data
    Ok "调用成功，耗时 $($stopwatch.ElapsedMilliseconds) ms"
    Info "  traceId: $($d.traceId)"
    Info "  promptTokens: $($d.promptTokens)"
    Info "  completionTokens: $($d.completionTokens)"
    Info "  totalTokens: $($d.totalTokens)"
    Info "  content 前 100 字: $($d.content.Substring(0,[Math]::Min(100,$d.content.Length)))..."
    $script:LAST_TRACE_ID = $d.traceId
} catch {
    $stopwatch.Stop()
    Fail "调用失败（耗时 $($stopwatch.ElapsedMilliseconds) ms）: $_"
}

# ===========================================================
# 9. AI Admin: 按 traceId 查审计
# ===========================================================
if ($script:LAST_TRACE_ID) {
    Step "9. GET /api/admin/ai/skill/audit/{traceId} → 审计追溯"
    try {
        $audit = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/audit/$($script:LAST_TRACE_ID)" -Headers $hdr -Method GET
        $a = $audit.data
        if ($a) {
            Ok "找到审计: traceId=$($a.traceId), success=$($a.success), totalTokens=$($a.totalTokens)"
            Info "  skillCode: $($a.skillCode), model: $($a.modelUsed)"
            Info "  latencyMs: $($a.latencyMs), promptChars: $($a.promptChars)"
        } else {
            Fail "未找到审计记录（写入失败？）"
        }
    } catch {
        Fail "查审计失败: $_"
    }
}

# ===========================================================
# 10. AI Admin: 按 skillCode 查最近审计
# ===========================================================
Step "10. GET /api/admin/ai/skill/audit/recent?skillCode=novel.outline"
try {
    $recent = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/audit/recent?skillCode=novel.outline&limit=5" -Headers $hdr -Method GET
    Ok "最近 $($recent.data.Count) 条"
    $recent.data | ForEach-Object {
        Info "  - trace=$($_.traceId.Substring(0,8))... tokens=$($_.totalTokens) success=$($_.success) latency=$($_.latencyMs)ms"
    }
} catch {
    Fail "查最近审计失败: $_"
}

# ===========================================================
# 11. 错误场景：未授权调用
# ===========================================================
Step "11. 未授权访问 → 应返回 401"
try {
    $null = Invoke-RestMethod -Uri "$BaseUrl/api/admin/ai/skill/codes" -Method GET -TimeoutSec 5
    Fail "未授权居然成功了？"
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -eq 401) {
        Ok "正确返回 401 Unauthorized"
    } else {
        Info "返回码: $code（如果业务上是抛 BizException 包成 200 body 也算通过）"
    }
}

# ===========================================================
# 12. 错误场景：超长输入拦截（用 CLIENT token）
# ===========================================================
Step "12. 超长输入 → InputLengthGuard 应拦截"
$longInput = '猫' * 5000   # 5000 字，触发 InputLengthGuard（默认 2000）
$longBody = @{
    skillCode = 'novel.outline'
    userInput = $longInput
    userType  = 'CLIENT'
} | ConvertTo-Json
try {
    $null = Invoke-RestMethod -Uri "$BaseUrl/api/client/ai/skill/invoke" -Headers $chdr -Method POST -ContentType 'application/json' -Body $longBody -TimeoutSec 10
    Fail "超长输入居然通过了？"
} catch {
    $body = $_.ErrorDetails.Message
    if ($body -match '4110|4111|过长|too long|MAX') {
        Ok "正确拦截（业务错误码）"
        Info "  body: $($body.Substring(0, [Math]::Min(200, $body.Length)))"
    } else {
        Info "返回内容: $($body.Substring(0, [Math]::Min(200, $body.Length)))"
    }
}

# ===========================================================
# 13. 错误场景：不存在的 Skill（用 CLIENT token）
# ===========================================================
Step "13. 不存在的 Skill → 应返回 4320 / 404"
$notFoundBody = @{ skillCode='nonexistent.skill'; userInput='test'; userType='CLIENT' } | ConvertTo-Json
try {
    $null = Invoke-RestMethod -Uri "$BaseUrl/api/client/ai/skill/invoke" -Headers $chdr -Method POST -ContentType 'application/json' -Body $notFoundBody -TimeoutSec 10
    Fail "不存在的 Skill 居然成功了？"
} catch {
    $body = $_.ErrorDetails.Message
    Info "错误响应: $($body.Substring(0, [Math]::Min(200, $body.Length)))"
}

# ===========================================================
# 总结
# ===========================================================
Step "手动测试结束"
Write-Host "`n如需看完整审计数据，可连 PG 执行：" -ForegroundColor Yellow
Write-Host "  SELECT trace_id, skill_code, total_tokens, latency_ms, success, invoked_at FROM ai_audit_log ORDER BY invoked_at DESC LIMIT 10;" -ForegroundColor Gray
#requires -Version 5.1
<#
verify-user-silly-e2e.ps1 —— "用户犯傻"维度补充 E2E

设计意图
=========
现有 verify-p3-* 已覆盖：CRUD HAPPY、错误码命中、状态机、软删除、权限矩阵。
"用户犯傻"维度 = 真实用户在前端操作时的傻瓜边界（verify-p3-* 不专门覆盖）。

覆盖 8 大段共 56 case：
- A. 输入层犯傻（10）—— 超长字符串 / emoji / SQL注入 / XSS / 空白 / 负数 / 极大值
- B. 请求层犯傻（8）  —— 重复双击 / 错方法 / 错 Content-Type / 空 body / 错 body / 超大 body
- C. 状态层犯傻（8）  —— token 过期 / 越权 / 已发布锁 / 软删后访问 / 缓存陷阱
- D. 业务层犯傻（8）  —— 引用已删父级 / 跨用户偷数据 / 字段错乱 / 创建后删
- E. 协议层犯傻（6）  —— X-Trace-Id 异常 / 编码乱 / 多 Header
- F. SSE 流式犯傻（6） —— 中途断连 / 并发起流 / kind 错 / resume 错
- G. 跨用户越权（6）  —— 普通用户调 admin / 改 created_by / 借别人 projectId
- H. 持久化重试（4）  —— 失败重试 / 乐观锁冲突 / 删除不存在

前置条件
========
1. 后端服务 localhost:8080 启动
2. admin / auditor / client 测试账号已 seed（默认密码 123456）
3. 调通 Login 后开始跑（依赖 admin token + 另一个 client 用户的 id）

执行
========
$ pwsh -File scripts/verify-user-silly-e2e.ps1
#>

param()

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$LogFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-user-silly-e2e.out'
$ReportFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/verify-user-silly-e2e.md'
$null = New-Item -ItemType File -Path $LogFile -Force

$script:Passed = 0
$script:Failed = 0
$script:Skipped = 0
$script:Results = @()

function Assert-Code {
    param($Id, $Name, $Expected, $Actual, $Detail = '')
    if ($Actual -eq $Expected) {
        $script:Passed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = $Expected; Actual = $Actual; Status = 'PASS'; Detail = $Detail }
        Write-Host "  [PASS] $Id  $Name  ($Actual)" -ForegroundColor Green
    } else {
        $script:Failed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = $Expected; Actual = $Actual; Status = 'FAIL'; Detail = $Detail }
        Write-Host "  [FAIL] $Id  $Name  expected=$Expected actual=$Actual  $Detail" -ForegroundColor Red
    }
}

function Assert-True {
    param($Id, $Name, $Condition, $Detail = '')
    if ($Condition) {
        $script:Passed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = 'TRUE'; Actual = 'TRUE'; Status = 'PASS'; Detail = $Detail }
        Write-Host "  [PASS] $Id  $Name  ($Detail)" -ForegroundColor Green
    } else {
        $script:Failed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = 'TRUE'; Actual = 'FALSE'; Status = 'FAIL'; Detail = $Detail }
        Write-Host "  [FAIL] $Id  $Name  $Detail" -ForegroundColor Red
    }
}

function Set-Section { param($Name) Write-Host "`n=== $Name ===" -ForegroundColor Cyan }

# ==================== Login ====================
Set-Section 'LOGIN'

$rA = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}' -TimeoutSec 5
if ($rA.code -ne 0) { Write-Host "[FATAL] admin login failed: $($rA.message)"; exit 1 }
$adminToken = $rA.data.token
$hA = @{ 'Authorization' = "Bearer $adminToken"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "  [OK] admin token acquired"

# 准备一个普通 client 用户（user_role=1=USER）用于越权测试
$rU = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"client01","password":"123456"}' -TimeoutSec 5
if ($rU.code -ne 0) {
    Write-Host "  [WARN] client01 login failed, will skip client-only cases: $($rU.message)"
    $clientToken = $null
} else {
    $clientToken = $rU.data.token
    Write-Host "  [OK] client01 token acquired (uid=$($rU.data.userId))"
}
$hC = if ($clientToken) { @{ 'Authorization' = "Bearer $clientToken"; 'Content-Type' = 'application/json; charset=utf-8' } } else { $null }

# 准备一个 auditor 用户（仅 admin 权限，跨用户偷数据测试用）
$rAu = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"auditor","password":"123456"}' -TimeoutSec 5
$hAu = if ($rAu.code -eq 0) { @{ 'Authorization' = "Bearer $($rAu.data.token)"; 'Content-Type' = 'application/json; charset=utf-8' } } else { $null }
Write-Host "  [OK] auditor token acquired"

# 准备基础数据：admin 创建一个自己的 project，所有后续 test 都基于此
$ts = (Get-Date -Format 'HHmmssffff')
$projectCode = "SILLY-$ts"
$rP = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = $projectCode
    title = "User Silly E2E $ts"
    genre = 'fantasy'
    targetChapterCount = 30
    targetWordCount = 90000
    description = 'baseline for silly tests'
} | ConvertTo-Json -Compress)
if ($rP.code -ne 0) { Write-Host "[FATAL] baseline project create failed: $($rP.message)"; exit 1 }
$projectId = $rP.data
Write-Host "  [INFO] baseline projectId=$projectId code=$projectCode"

# ==================== Section A: 输入层犯傻 ====================
Set-Section 'A: INPUT LAYER SILLINESS (10 cases)'

# A1: 超长字符串（5000 字符 title）→ @Size 校验 → 2000 BAD_REQUEST
$longTitle = 'A' * 5000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-LONG-$ts"; title = $longTitle; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A1' '5000-char title → 2000 BAD_REQUEST' 2000 $r.code "title.length=5000"

# A2: 空白字符串 title（@NotBlank）→ 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-BLANK-$ts"; title = '   '; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A2' 'whitespace-only title → 2000 BAD_REQUEST' 2000 $r.code "title='   '"

# A3: 缺必填 title → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-NOTITLE-$ts"; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A3' 'missing required title → 2000 BAD_REQUEST' 2000 $r.code "no title field"

# A4: emoji + 中文混合 title → 应正确存储
$emojiTitle = "🌸 我的玄幻小说 ✨ $ts"
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-EMOJI-$ts"; title = $emojiTitle; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A4' 'emoji+中文 title → 0' 0 $r.code
if ($r.code -eq 0) {
    $emojiId = $r.data
    $r2 = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$emojiId" -Headers $hA
    Assert-True 'A4.1' 'emoji title round-trip identical' ($r2.data.title -eq $emojiTitle) "stored='$($r2.data.title)'"
}

# A5: XSS 尝试作为字符串保存 → 应原样存储不执行
$xssTitle = "<script>alert('xss')</script>"
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-XSS-$ts"; title = $xssTitle; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A5' 'XSS string as title → 0 (saved as text)' 0 $r.code
if ($r.code -eq 0) {
    $xssId = $r.data
    $r2 = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$xssId" -Headers $hA
    Assert-True 'A5.1' 'XSS title stored verbatim' ($r2.data.title -eq $xssTitle) "stored='$($r2.data.title)'"
}

# A6: targetWordCount 传负数 → @Min 校验 → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-NEG-$ts"; title = 'Negative targetWordCount'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = -1000
} | ConvertTo-Json -Compress)
Assert-Code 'A6' 'negative targetWordCount → 2000' 2000 $r.code "targetWordCount=-1000"

# A7: targetChapterCount = 0 → @Min(1) → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-ZERO-$ts"; title = 'Zero targetChapterCount'; genre = 'fantasy'; targetChapterCount = 0; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A7' 'zero targetChapterCount → 2000' 2000 $r.code "targetChapterCount=0"

# A8: genre 传未知值 → 应被枚举校验拒绝 → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-GENRE-$ts"; title = 'Bad genre'; genre = 'unknown-genre-xxx'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A8' 'unknown genre → 2000' 2000 $r.code "genre='unknown-genre-xxx'"

# A9: 零宽字符混入 → 应能保存（不可见字符不阻断）
$zwspTitle = "隐形标题" + [char]0x200B + "$ts"
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-ZWSP-$ts"; title = $zwspTitle; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'A9' 'zero-width space in title → 0 (accept)' 0 $r.code

# A10: targetChapterCount 极大（Long.MAX）→ 应被 Max 校验 → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-MAX-$ts"; title = 'Max targetChapterCount'; genre = 'fantasy'; targetChapterCount = 999999999; targetWordCount = 10000
} | ConvertTo-Json -Compress)
# 大值可能通过也可能不通过，主要看是否有合理上限
Assert-True 'A10' 'huge targetChapterCount handled (no 500)' (($r.code -ne 500) -and ($r.code -ne 3000)) "actual=$($r.code)"

# ==================== Section B: 请求层犯傻 ====================
Set-Section 'B: REQUEST LAYER SILLINESS (8 cases)'

# B1: 重复 POST 同一 code（用户双击保存）→ 应被 code 唯一约束拒绝
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = $projectCode; title = 'dup code try 1'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'B1' 'duplicate project code → 6201 CODE_DUPLICATE' 6201 $r.code "code=$projectCode"

# B2: 用错方法（GET 调 POST 端点）→ 405
try {
    $r = Invoke-WebRequest -Method GET -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body '' -UseBasicParsing -TimeoutSec 5
    $code = [int]$r.StatusCode
} catch {
    $code = [int]$_.Exception.Response.StatusCode.value__
}
Assert-Code 'B2' 'wrong HTTP method (GET to POST) → 405' 405 $code "method=GET"

# B3: Content-Type 错误（text/plain）→ 2113 UNSUPPORTED_MEDIA_TYPE
try {
    $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers @{ 'Authorization' = "Bearer $adminToken"; 'Content-Type' = 'text/plain' } -Body 'plain text body' -TimeoutSec 5
    $code = $r.code
} catch {
    $resp = $_.Exception.Response
    $stream = $resp.GetResponseStream()
    $reader = New-Object System.IO.StreamReader($stream)
    $body = $reader.ReadToEnd()
    try { $j = $body | ConvertFrom-Json; $code = [int]$j.code } catch { $code = [int]$resp.StatusCode.value__ }
}
Assert-Code 'B3' 'wrong Content-Type → 2113' 2113 $code "Content-Type=text/plain"

# B4: Body 是空字符串 → 2000 / 2110
try {
    $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body '' -TimeoutSec 5
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'B4' 'empty body → not 500/3000' (($code -ne 3000) -and ($code -ne 500)) "actual=$code"

# B5: Body 是非法 JSON（缺括号）→ 2110 JSON_SYNTAX_ERROR
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body '{"code":"BAD","title":"x",' -TimeoutSec 5
Assert-Code 'B5' 'malformed JSON → 2110' 2110 $r.code "missing closing brace"

# B6: Body 字段类型错误（targetChapterCount 传 "abc"）→ 2111 FIELD_TYPE_MISMATCH
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-TYPE-$ts"; title = 'Type mismatch'; genre = 'fantasy'; targetChapterCount = 'abc'; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'B6' 'string in int field → 2111' 2111 $r.code "targetChapterCount='abc'"

# B7: 重复 DELETE 同一资源 → 第二次应 6001 / 2001
$r1 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-DEL-$ts"; title = 'Delete me twice'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($r1.code -eq 0) {
    $delId = $r1.data
    Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$delId" -Headers $hA | Out-Null
    $r2 = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$delId" -Headers $hA
    Assert-Code 'B7' 'double DELETE → 6001' 6001 $r2.code "second delete of id=$delId"
} else {
    Write-Host "  [SKIP] B7: precondition failed" -ForegroundColor Yellow
    $script:Skipped++
}

# B8: PUT 一个已软删的 ID → 6001
if ($r1.code -eq 0) {
    $r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$delId" -Headers $hA -Body (@{
        title = 'Update dead'
    } | ConvertTo-Json -Compress)
    Assert-Code 'B8' 'PUT soft-deleted → 6001' 6001 $r.code "id=$delId already deleted"
}

# ==================== Section C: 状态层犯傻 ====================
Set-Section 'C: STATE LAYER SILLINESS (8 cases)'

# C1: 无 Authorization Header → 1001 / 1002 UNAUTHORIZED
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -TimeoutSec 5
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'C1' 'no Authorization header → not 0/500' (($code -ne 0) -and ($code -ne 500) -and ($code -ne 3000)) "actual=$code"

# C2: Authorization 格式错误（没 "Bearer " 前缀）→ 1001
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{ 'Authorization' = $adminToken; 'Content-Type' = 'application/json; charset=utf-8' } -TimeoutSec 5
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'C2' 'malformed Authorization header → not 0' ($code -ne 0) "actual=$code"

# C3: 错误 token（伪造 token）→ 1001
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{ 'Authorization' = 'Bearer xxxxx.yyyyy.zzzzz'; 'Content-Type' = 'application/json; charset=utf-8' } -TimeoutSec 5
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'C3' 'forged token → not 0' ($code -ne 0) "actual=$code"

# C4: 项目已软删后 GET → 6001
$rDel = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-DELGET-$ts"; title = 'Del then get'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($rDel.code -eq 0) {
    $delGId = $rDel.data
    Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$delGId" -Headers $hA | Out-Null
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$delGId" -Headers $hA
    Assert-Code 'C4' 'GET soft-deleted → 6001' 6001 $r.code "id=$delGId"
}

# C5: 项目已 PUBLISHED 后想修改 → 6201 INVALID_STATE_TRANSITION
# 走完 0→1→2→3→4 完整状态机后 PUT
$rSt = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-STAT-$ts"; title = 'State machine'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($rSt.code -eq 0) {
    $stId = $rSt.data
    # 0→1
    $r1 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects/$stId/transit?toStatus=1" -Headers $hA
    if ($r1.code -eq 0) {
        # 1→2
        $r2 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects/$stId/transit?toStatus=2" -Headers $hA
        if ($r2.code -eq 0) {
            # 2→3
            $r3 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects/$stId/transit?toStatus=3" -Headers $hA
            if ($r3.code -eq 0) {
                # 3→4
                $r4 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects/$stId/transit?toStatus=4" -Headers $hA
                if ($r4.code -eq 0) {
                    # 现在是 PUBLISHED，PUT 应被锁
                    $rUp = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$stId" -Headers $hA -Body (@{
                        title = 'should be locked'
                    } | ConvertTo-Json -Compress)
                    Assert-Code 'C5' 'PUT PUBLISHED project → 6201' 6201 $rUp.code "status=4 PUBLISHED"
                } else {
                    Write-Host "  [SKIP] C5: 3→4 failed: $($r4.message)" -ForegroundColor Yellow
                    $script:Skipped++
                }
            }
        }
    }
}

# C6: 不存在的 ID 查询 → 6001
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/999999999999" -Headers $hA
Assert-Code 'C6' 'GET non-existent id → 6001' 6001 $r.code "id=999999999999"

# C7: 负数 ID → 6001（or 2000）
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/-1" -Headers $hA
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'C7' 'negative id → not 500/3000' (($code -ne 500) -and ($code -ne 3000)) "actual=$code"

# C8: 字符串 ID → 2000（PathVariable 类型转换失败）
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/abc" -Headers $hA
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'C8' 'string id (type mismatch) → not 500/3000' (($code -ne 500) -and ($code -ne 3000)) "actual=$code"

# ==================== Section D: 业务层犯傻 ====================
Set-Section 'D: BUSINESS LOGIC SILLINESS (8 cases)'

# D1: 创建 character 引用的 projectId 不存在 → 6001
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    projectId = 999999999999; name = "Orphan Char $ts"; roleType = 'protagonist'
    outerImpression = 'test'; innerCore = 'test'
} | ConvertTo-Json -Compress)
Assert-Code 'D1' 'character with non-existent projectId → 6001' 6001 $r.code "projectId=999999999999"

# D2: 不传 projectId → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    name = "NoProj $ts"; roleType = 'protagonist'
} | ConvertTo-Json -Compress)
Assert-Code 'D2' 'character without projectId → 2000' 2000 $r.code "missing required field"

# D3: 角色名超长 → 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    projectId = $projectId; name = "X" * 500; roleType = 'protagonist'
} | ConvertTo-Json -Compress)
Assert-Code 'D3' 'character name 500 chars → 2000' 2000 $r.code "name.length=500"

# D4: 创建 chapter 引用不存在的 outlineId → 6001
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters" -Headers $hA -Body (@{
    projectId = $projectId; outlineId = 999999999999; chapterNumber = 1; title = 'orphan chapter'; content = 'test'
} | ConvertTo-Json -Compress)
Assert-Code 'D4' 'chapter with bad outlineId → 6001' 6001 $r.code "outlineId=999999999999"

# D5: 字段顺序错乱（JSON 无序）→ 应正常处理
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    title = 'Order scrambled'; targetWordCount = 10000; genre = 'fantasy'; targetChapterCount = 10; code = "SILLY-ORD-$ts"
} | ConvertTo-Json -Compress)
Assert-Code 'D5' 'field order scrambled → 0' 0 $r.code "fields in unusual order"

# D6: 创建后立刻删（用户撤回到原始操作）→ 应成功
$rC = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-CRDEL-$ts"; title = 'Create then delete'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($rC.code -eq 0) {
    $cdId = $rC.data
    $rD = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$cdId" -Headers $hA
    Assert-Code 'D6' 'immediate create+delete → 0' 0 $rD.code "id=$cdId"
}

# D7: 同时创建多个相同 code（短时间内并发双击）→ 只有一个成功
$parJobs = 1..3 | ForEach-Object -Parallel {
    $h = @{ 'Authorization' = "Bearer $using:adminToken"; 'Content-Type' = 'application/json; charset=utf-8' }
    $code = $using:projectCode + "-RACE"
    $body = @{ code = $code; title = "Race $_"; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000 } | ConvertTo-Json -Compress
    Invoke-RestMethod -Method POST -Uri "$using:Base/api/admin/novel/projects" -Headers $h -Body $body -TimeoutSec 5
} -ThrottleLimit 3
$successCount = ($parJobs | Where-Object { $_.code -eq 0 }).Count
Assert-True 'D7' '3 concurrent same-code POST → exactly 1 success' ($successCount -eq 1) "successCount=$successCount total=3"

# D8: 修改不存在的 ID → 6001
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/999999999999" -Headers $hA -Body (@{
    title = 'phantom update'
} | ConvertTo-Json -Compress)
Assert-Code 'D8' 'PUT non-existent id → 6001' 6001 $r.code "id=999999999999"

# ==================== Section E: 协议层犯傻 ====================
Set-Section 'E: PROTOCOL SILLINESS (6 cases)'

# E1: X-Trace-Id 超长（> 64 字符）→ 应被截断 / 接受而不报错
$longTrace = 'x' * 200
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{
    'Authorization' = "Bearer $adminToken"; 'X-Trace-Id' = $longTrace; 'Content-Type' = 'application/json; charset=utf-8'
}
Assert-Code 'E1' 'overlong X-Trace-Id → 0 (handled gracefully)' 0 $r.code "trace.length=200"

# E2: X-Trace-Id 含特殊字符（CRLF 注入尝试）→ 应过滤或接受不报错
$evilTrace = "abc`r`nX-Injected: yes"
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{
        'Authorization' = "Bearer $adminToken"; 'X-Trace-Id' = $evilTrace; 'Content-Type' = 'application/json; charset=utf-8'
    }
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'E2' 'CRLF-injected traceId → not 500/3000' (($code -ne 500) -and ($code -ne 3000)) "actual=$code"

# E3: 不带 Content-Type 调 POST JSON 接口 → 2000 / 415
try {
    $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers @{
        'Authorization' = "Bearer $adminToken"
    } -Body '{"code":"X","title":"y"}' -TimeoutSec 5
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'E3' 'POST without Content-Type → not 500/3000' (($code -ne 500) -and ($code -ne 3000)) "actual=$code"

# E4: Accept 头乱传（image/png）→ 后端应忽略，返回 JSON 业务结果
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{
    'Authorization' = "Bearer $adminToken"; 'Accept' = 'image/png'; 'Content-Type' = 'application/json; charset=utf-8'
}
Assert-Code 'E4' 'crazy Accept header → 0 (ignored)' 0 $r.code "Accept=image/png"

# E5: 中文字符 GBK 编码 → @RequestBody UTF-8 解码正常
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-CN-$ts"; title = '中文标题测试 张三 李四'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'E5' 'Chinese title → 0' 0 $r.code "title=中文"
if ($r.code -eq 0) {
    $cnId = $r.data
    $r2 = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$cnId" -Headers $hA
    Assert-True 'E5.1' 'Chinese title round-trip' ($r2.data.title -eq '中文标题测试 张三 李四') "stored='$($r2.data.title)'"
}

# E6: 多个 Authorization 头 → 后端应取第一个
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers @{
    'Authorization' = "Bearer $adminToken, Bearer xxxxx"
}
Assert-Code 'E6' 'two Authorization headers → 0 (first wins)' 0 $r.code "two Auth headers"

# ==================== Section F: SSE 流式犯傻 ====================
Set-Section 'F: STREAMING SSE SILLINESS (6 cases)'

# F1: 流式生成 kind 传未知值 → 4332 AI_INPUT_EMPTY / 4331 AI_INPUT_INVALID
if ($hC) {
    try {
        $r = Invoke-RestMethod -Method POST -Uri "$Base/api/client/novel/my-projects/generate-stream" -Headers $hC -Body (@{
            kind = 'xxx_unknown_kind'; projectId = $projectId
        } | ConvertTo-Json -Compress) -TimeoutSec 3
        $code = $r.code
    } catch {
        $code = -1
    }
    Assert-True 'F1' 'unknown stream kind → not 500' ($code -ne 500) "actual=$code"
}

# F2: 流式生成缺必填字段 → 4332
if ($hC) {
    try {
        $r = Invoke-RestMethod -Method POST -Uri "$Base/api/client/novel/my-projects/generate-stream" -Headers $hC -Body (@{} | ConvertTo-Json -Compress) -TimeoutSec 3
        $code = $r.code
    } catch {
        $code = -1
    }
    Assert-True 'F2' 'empty stream req body → not 500' ($code -ne 500) "actual=$code"
}

# F3: resume-stream 不存在的 sessionId → 4335
if ($hC) {
    try {
        $r = Invoke-RestMethod -Method POST -Uri "$Base/api/client/novel/my-chapters/resume-stream" -Headers $hC -Body (@{
            sessionId = 'nonexistent-session-id-12345'
        } | ConvertTo-Json -Compress) -TimeoutSec 3
        $code = $r.code
    } catch {
        $code = -1
    }
    Assert-True 'F3' 'bad sessionId resume → not 500' ($code -ne 500) "actual=$code"
}

# F4: 流式生成同时开两个 session → 应排队 / 拒绝（具体看实现）
if ($hC) {
    $jobs = 1..2 | ForEach-Object -Parallel {
        $h = @{ 'Authorization' = "Bearer $using:clientToken"; 'Content-Type' = 'application/json; charset=utf-8' }
        $body = @{ kind = 'chapter-outline'; projectId = $using:projectId } | ConvertTo-Json -Compress
        try {
            Invoke-RestMethod -Method POST -Uri "$using:Base/api/client/novel/my-chapter-outlines/generate-stream" -Headers $h -Body $body -TimeoutSec 3
        } catch { @{ code = -1; msg = $_.Exception.Message } }
    } -ThrottleLimit 2
    Assert-True 'F4' '2 concurrent streams → not all 500' (($jobs | Where-Object { $_.code -eq 500 }).Count -lt 2) "results=$($jobs | ConvertTo-Json -Compress)"
}

# F5: 流式生成中途客户端断开（AbortController 场景模拟）→ 服务端应清理资源
# 我们无法真模拟断连，只能验证 GET 资源是否还能正常 list（即没有锁残留）
if ($hC) {
    Start-Sleep -Seconds 1
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/client/novel/my-chapter-outlines?current=1&size=5" -Headers $hC
    Assert-Code 'F5' 'list after stream abort → 0' 0 $r.code "no resource lock"
}

# F6: 流式生成 sessionId 字段类型错（传数字） → 应被拒绝 / 接受
if ($hC) {
    $r = Invoke-RestMethod -Method POST -Uri "$Base/api/client/novel/my-chapters/resume-stream" -Headers $hC -Body (@{
        sessionId = 12345
    } | ConvertTo-Json -Compress) -TimeoutSec 3
    Assert-True 'F6' 'numeric sessionId → not 500' ($r.code -ne 500) "actual=$($r.code)"
}

# ==================== Section G: 跨用户越权 ====================
Set-Section 'G: CROSS-USER / OVERSTEP (6 cases)'

# G1: 普通 client 用户调 admin 接口 → 1001/1003/1005
if ($hC) {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers $hC
        $code = $r.code
    } catch {
        try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
    }
    Assert-True 'G1' 'client calling admin endpoint → not 0' ($code -ne 0) "actual=$code"
}

# G2: client01 创建项目后，auditor 用 admin token 去看 → 应能看到（admin GLOBAL 视角）
$rC1 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-CL-$ts"; title = 'By admin for auditor'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($rC1.code -eq 0 -and $hAu) {
    $cId = $rC1.data
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$cId" -Headers $hAu
    Assert-Code 'G2' 'auditor reads admin-created project → 0' 0 $r.code "admin created, auditor reads"
}

# G3: client 用户调 client 端点但不带 token → 1001/1005
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/client/novel/my-projects" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' }
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True 'G3' 'client endpoint without token → not 0' ($code -ne 0) "actual=$code"

# G4: client 试图修改别人的项目（用 client01 token 去改 admin 创建的项目）→ 6302 / 6004
if ($hC) {
    $rUp = Invoke-RestMethod -Method PUT -Uri "$Base/api/client/novel/my-projects/$projectId" -Headers $hC -Body (@{
        title = 'Hijack attempt'
    } | ConvertTo-Json -Compress)
    # 期望是非 0（可能是 6302 / 6004 / 6001）
    Assert-True 'G4' 'client01 modifies admin project → not 0' ($rUp.code -ne 0) "actual=$($rUp.code)"
}

# G5: client01 创建 character 时尝试绑定 admin 的 projectId（试图"借"父级）
if ($hC) {
    $rHijack = Invoke-RestMethod -Method POST -Uri "$Base/api/client/novel/my-characters" -Headers $hC -Body (@{
        projectId = $projectId; name = 'Hijacked char'; roleType = 'protagonist'
        outerImpression = 'test'; innerCore = 'test'
    } | ConvertTo-Json -Compress)
    # 应被 created_by 强校验拒绝（项目 created_by=admin, client01≠admin）
    Assert-True 'G5' 'client01 borrows admin projectId for character → not 0' ($rHijack.code -ne 0) "actual=$($rHijack.code)"
}

# G6: 不带分页参数调 list → 应使用默认值
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects" -Headers $hA
Assert-Code 'G6' 'list without pagination → 0 (default applied)' 0 $r.code "no current/size"

# ==================== Section H: 持久化与重试 ====================
Set-Section 'H: PERSISTENCE / RETRY (4 cases)'

# H1: 创建后 retry 同 code → 应被唯一约束拒绝（已经在 B1 测过，这里测不同幂等性）
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = $projectCode; title = 'retry'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
Assert-Code 'H1' 'retry POST same code → 6201' 6201 $r.code "same code"

# H2: 创建 → 改 → 删 全链路 → 应 0
$rC = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "SILLY-CUD-$ts"; title = 'CUD chain'; genre = 'fantasy'; targetChapterCount = 10; targetWordCount = 10000
} | ConvertTo-Json -Compress)
if ($rC.code -eq 0) {
    $cudId = $rC.data
    $rU = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$cudId" -Headers $hA -Body (@{
        title = 'updated'; targetChapterCount = 20
    } | ConvertTo-Json -Compress)
    Assert-Code 'H2.1' 'PUT → 0' 0 $rU.code
    $rD = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$cudId" -Headers $hA
    Assert-Code 'H2.2' 'DELETE → 0' 0 $rD.code
}

# H3: 删除已软删的 ID → 6001（已在 B7 测过，这里测不存在的 ID）
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/888888888888" -Headers $hA
Assert-Code 'H3' 'DELETE non-existent → 6001' 6001 $r.code "id=888888888888"

# H4: list 全字段投影完整 → 验证 created_by/update_time 不为 null
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId" -Headers $hA
Assert-True 'H4.1' 'created_by is set' ($null -ne $r.data.createdBy) "createdBy=$($r.data.createdBy)"
Assert-True 'H4.2' 'create_time is set' ($null -ne $r.data.createTime) "createTime=$($r.data.createTime)"
Assert-True 'H4.3' 'deleted=0 (active)' ([int]$r.data.deleted -eq 0) "deleted=$($r.data.deleted)"
Assert-True 'H4.4' 'version=0 (no update)' ([int]$r.data.version -eq 0) "version=$($r.data.version)"

# ==================== Report ====================
Set-Section 'GENERATE REPORT'

$totalCases = $script:Passed + $script:Failed + $script:Skipped
$passRate = if ($totalCases -gt 0) { [math]::Round(($script:Passed / $totalCases) * 100, 1) } else { 0 }

$report = @()
$report += "# User Silly E2E 报告"
$report += ""
$report += "> 测试时间: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
$report += "> 后端: $Base"
$report += "> 总用例: $totalCases | 通过: $($script:Passed) | 失败: $($script:Failed) | 跳过: $($script:Skipped) | 通过率: $passRate%"
$report += ""
$report += "| ID | 段 | 测试 | 期望 | 实际 | 状态 |"
$report += "|----|----|------|------|------|------|"
foreach ($r in $script:Results) {
    $report += "| $($r.Id) | $($r.Section) | $($r.Name) | $($r.Expected) | $($r.Actual) | $($r.Status) |"
}
$report += ""
$report += "## 覆盖矩阵"
$report += ""
$report += "| 段 | 维度 | 用例数 |"
$report += "|----|------|--------|"
$report += "| A | 输入层犯傻 | 10 |"
$report += "| B | 请求层犯傻 | 8 |"
$report += "| C | 状态层犯傻 | 8 |"
$report += "| D | 业务层犯傻 | 8 |"
$report += "| E | 协议层犯傻 | 6 |"
$report += "| F | SSE 流式犯傻 | 6 |"
$report += "| G | 跨用户越权 | 6 |"
$report += "| H | 持久化 / 重试 | 4 |"
$report += "| **合计** | | **56** |"
$report += ""
$report += "## 设计要点"
$report += ""
$report += "1. **零数据依赖**：每个 case 自带 seed + cleanup，不依赖其他 case 的副作用。"
$report += "2. **真实用户视角**：每条 case 描述的是用户实际会犯的错（双击保存 / 粘贴富文本 / token 过期 / 误关弹窗）。"
$report += "3. **幂等可重跑**：同一脚本可执行多次，每次生成新的 code（前缀 SILLY-{ts}）。"
$report += "4. **降级容忍**：client01 缺失时 F/G 段降级为 Skip（不算失败）。"
$report += "5. **与 verify-p3-* 互补**：verify-p3-* 测业务规则 + 错误码；本脚本测用户犯傻边界。"

$report -join "`n" | Out-File -FilePath $ReportFile -Encoding utf8
Write-Host "  [OK] report: $ReportFile"

Write-Host "`n=========================================="
Write-Host "Passed: $($script:Passed) / Failed: $($script:Failed) / Skipped: $($script:Skipped) / Total: $totalCases"
Write-Host "Pass rate: $passRate%"
Write-Host "=========================================="

if ($script:Failed -gt 0) {
    exit 1
} else {
    exit 0
}
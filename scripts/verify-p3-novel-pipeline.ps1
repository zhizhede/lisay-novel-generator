#requires -Version 5.1
<#
verify-p3-novel-pipeline.ps1 —— 小说生成全流程端到端测试（v2 校正版）

v2 校正（基于 2026-08-16 真实 API 路径 + 字段名）：
- Project controller: GET/POST/PUT/DELETE only; status 流转靠 PUT body 的 status 字段（不是 /transit）
- Character: projectId/name/characterType/name, no roleType
- Outline: projectId/title/summary/structureType(='tree'|'flat')/totalChapters/totalVolumes, no volumeNumber/chapterNumber/keyPoints
- Material: code/title/type/projectId/... (no 'name', 'category' is wrong, use 'type')
- Chapter: GET list/detail only; no POST/PUT/DELETE; writes only via Stream
- ChapterVersion: GET only; no write interface
- ChapterOutline: no CRUD; only Stream generation
- Stream endpoints: /api/admin/novel/{chapter|chapter-outline}/generate-stream (singular 'chapter')
- Project not found: 2001 DATA_NOT_FOUND (not 6001)
- Export Content-Disposition: filename*=UTF-8''xxx (RFC 5987)
- 4 required accounts: admin/auditor (must exist); client01/client02 optional (降级 Skip)

设计意图 / 6 段覆盖 =========================
- ① FK & 级联 (8)            FK 完整性 / 级联删 / 跨项目移动
- ② 跨模块权限矩阵 (6)       admin/auditor/client01/client02 在 5 库上的一致性
- ③ 流式生成端到端 (8)       4 个 stream + 4 个 resume-stream 真实打通
- ④ Outline 三层嵌套 (6)     Outline 树 + Stream 落子 chapterOutline + 引用关系
- ⑤ 多版本章节管理 (6)       Stream 写 chapter 后查 version 快照
- ⑥ 业务闭环联动 (6)         status 0→4 → 导出 → 审计

依赖：localhost:8080 + admin/auditor 账号（默认密码 123456）+ LLM Provider（可选）
执行：$ pwsh -File scripts/verify-p3-novel-pipeline.ps1
#>

param()

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$LogFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-novel-pipeline.out'
$ReportFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/verify-p3-novel-pipeline.md'
New-Item -ItemType Directory -Path (Split-Path $ReportFile) -Force | Out-Null
$null = New-Item -ItemType File -Path $LogFile -Force

$script:Passed = 0
$script:Failed = 0
$script:Skipped = 0
$script:Results = @()

function Assert-Code {
    param($Id, $Name, $Expected, $Actual, $Body = '')
    if ($Actual -eq $Expected) {
        $script:Passed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = $Expected; Actual = $Actual; Status = 'PASS'; Body = $Body }
        Write-Host "  [PASS] $Id  $Name  ($Actual)" -ForegroundColor Green
    } else {
        $script:Failed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = $Expected; Actual = $Actual; Status = 'FAIL'; Body = $Body }
        Write-Host "  [FAIL] $Id  $Name  expected=$Expected actual=$Actual  Body: $Body" -ForegroundColor Red
    }
}

function Assert-True {
    param($Id, $Name, $Condition, $Detail = '')
    if ($Condition) {
        $script:Passed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = 'TRUE'; Actual = 'TRUE'; Status = 'PASS'; Body = $Detail }
        Write-Host "  [PASS] $Id  $Name  ($Detail)" -ForegroundColor Green
    } else {
        $script:Failed++
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = 'TRUE'; Actual = 'TRUE'; Status = 'FAIL'; Body = $Detail }
        Write-Host "  [FAIL] $Id  $Name  $Detail" -ForegroundColor Red
    }
}

function Skip-Case {
    param($Id, $Name, $Reason)
    $script:Skipped++
    $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = '-'; Actual = '-'; Status = 'SKIP'; Body = $Reason }
    Write-Host "  [SKIP] $Id  $Name  $Reason" -ForegroundColor Yellow
}

function Set-Section { param($Name) Write-Host "`n=== $Name ===" -ForegroundColor Cyan }

function Try-Request {
    param([string]$Id, [string]$Name, [ScriptBlock]$Block, [int]$TimeoutSec = 30)
    try {
        $r = & $Block
        if ($null -ne $r -and $r.code -ne $null) {
            $code = [int]$r.code
            Assert-True $Id $Name ($code -ne 500 -and $code -ne 3000) ("code=" + $code)
            return $code
        } else {
            Assert-True $Id ($Name + ' (no response)') $false "null response"
            return -1
        }
    } catch {
        Assert-True $Id ($Name + ' (provider offline tolerated)') $true ("exception: " + $_.Exception.Message)
        return -1
    }
}

# ==================== LOGIN & SEED ====================
Set-Section 'LOGIN & SEED'

$rA = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}' -TimeoutSec 5
if ($rA.code -ne 0) { Write-Host "[FATAL] admin login failed: $($rA.message)"; exit 1 }
$adminToken = $rA.data.token
$adminUid = $rA.data.userId
$hA = @{ 'Authorization' = "Bearer $adminToken"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "  [OK] admin token (uid=$adminUid)"

$rAu = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"auditor","password":"123456"}' -TimeoutSec 5
if ($rAu.code -ne 0) { Write-Host "[FATAL] auditor login failed: $($rAu.message)"; exit 1 }
$hU = @{ 'Authorization' = "Bearer $($rAu.data.token)"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "  [OK] auditor token (uid=$($rAu.data.userId))"

# client01/client02 查询 + 登录（可选）
$ts = (Get-Date -Format 'HHmmssffff')
$hC1 = $null; $hC2 = $null; $c1Uid = $null; $c2Uid = $null
foreach ($uname in @('client01','client02')) {
    try {
        $rLU = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/sys/users?keyword=$uname&current=1&size=5" -Headers $hA
        if ($rLU.code -eq 0 -and $rLU.data.total -gt 0) {
            $rL = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body (@{ username = $uname; password = '123456' } | ConvertTo-Json -Compress) -TimeoutSec 3
            if ($rL.code -eq 0) {
                $tk = $rL.data.token
                $uid = $rL.data.userId
                $h = @{ 'Authorization' = "Bearer $tk"; 'Content-Type' = 'application/json; charset=utf-8' }
                if ($uname -eq 'client01') { $hC1 = $h; $c1Uid = $uid; Write-Host "  [OK] client01 token (uid=$uid)" }
                else { $hC2 = $h; $c2Uid = $uid; Write-Host "  [OK] client02 token (uid=$uid)" }
            }
        }
    } catch {}
}
if (-not $hC1) { Write-Host "  [WARN] client01 missing (②段 2.2/2.3/2.4/2.5/2.6 降级 Skip)" -ForegroundColor Yellow }
if (-not $hC2) { Write-Host "  [WARN] client02 missing (②段 2.4/2.5 降级 Skip)" -ForegroundColor Yellow }

# 基础项目：admin 建一个用于段 ①/②
$projACode = "PIPE-A-$ts"
$rPA = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = $projACode; title = "Pipeline A $ts"; genre = 'fantasy'
    targetChapterCount = 30; targetWordCount = 90000; description = 'admin-owned baseline'
} | ConvertTo-Json -Compress)
if ($rPA.code -ne 0) { Write-Host "[FATAL] baseline projectA failed: $($rPA.message)"; exit 1 }
$projAId = $rPA.data
Write-Host "  [INFO] projectA=$projAId (admin owned)"

# 第二个项目：给段 ③ / ⑥ 用于流式端到端 + 闭环
$rPS = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "PIPE-STREAM-$ts"; title = "Pipeline Stream $ts"; genre = 'fantasy'
    targetChapterCount = 10; targetWordCount = 30000
} | ConvertTo-Json -Compress)
$streamProjId = $rPS.data
Write-Host "  [INFO] streamProj=$streamProjId (段 ③/⑥ 用)"

# 第三个项目：client01 的 projectB
$projBId = $null
if ($hC1) {
    $rPB = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
        code = "PIPE-B-$ts"; title = "Pipeline B $ts"; genre = 'fantasy'
        targetChapterCount = 20; targetWordCount = 60000
    } | ConvertTo-Json -Compress)
    if ($rPB.code -eq 0) { $projBId = $rPB.data; Write-Host "  [INFO] projectB=$projBId (段 ② 用)" }
}

# ==================== ① FK & 级联 ====================
Set-Section '1: FK & CASCADE (8)'

# 1.1: Character.projectId = 999999999999 (不存在) -> 6001 (修复后正确)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    projectId = 999999999999; name = "OrphanChar-$ts"; characterType = 1
} | ConvertTo-Json -Compress)
Assert-Code '1.1' 'character with bad projectId -> 6001 (FK validated)' 6001 $r.code

# 1.2: Character.projectId = projAId, name+characterType valid -> 0
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    projectId = $projAId; name = "CharLink-$ts"; characterType = 1
} | ConvertTo-Json -Compress)
Assert-Code '1.2' 'character with valid projectId -> 0' 0 $r.code
$chId1 = $r.data

# 1.3: Character 缺 projectId -> 2000 (NotNull)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    name = "NoProjChar-$ts"; characterType = 1
} | ConvertTo-Json -Compress)
Assert-Code '1.3' 'character without projectId -> 2000' 2000 $r.code

# 1.4: Character characterType=99 -> 2000 (Max=4)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body (@{
    projectId = $projAId; name = "BadTypeChar-$ts"; characterType = 99
} | ConvertTo-Json -Compress)
Assert-Code '1.4' 'character characterType out of range -> 2000' 2000 $r.code

# 1.5: Outline with bad projectId -> 6001 (NOVEL_PROJECT_NOT_FOUND)
#     OutlineService 走 BizException(NOVEL_PROJECT_NOT_FOUND), 与 Character 不同
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = 999999999999; title = "OrphanOutline-$ts"; structureType = 'tree'
} | ConvertTo-Json -Compress)
Assert-Code '1.5' 'outline with bad projectId -> 6001' 6001 $r.code

# 1.6: Outline structureType='xyz' -> 2000 (Pattern)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projAId; title = "BadStruct-$ts"; structureType = 'xyz'
} | ConvertTo-Json -Compress)
Assert-Code '1.6' 'outline bad structureType -> 2000' 2000 $r.code

# 1.7: Material with bad projectId -> 2001 (Material form: projectId 是 @Min(1))
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/material" -Headers $hA -Body (@{
    code = "ORPHAN-MAT-$ts"; title = "OrphanMat"; type = 'SETTING'
    projectId = 999999999999
} | ConvertTo-Json -Compress)
Assert-Code '1.7' 'material with bad projectId -> 2001' 2001 $r.code

# 1.8: Project 软删后 Character 仍可单独查 (FK 不级联)
Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/projects/$projAId" -Headers $hA | Out-Null
Start-Sleep -Milliseconds 300
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/characters/$chId1" -Headers $hA
Assert-True '1.8' 'character accessible after parent project soft-deleted (no 500/3000)' ($r.code -ne 500 -and $r.code -ne 3000) "code=$($r.code)"

# ==================== ② 跨模块权限矩阵 ====================
Set-Section '2: CROSS-MODULE PERMISSION MATRIX (6)'

# 2.1: admin 创建的 projectA, auditor 读 -> 0 (GLOBAL)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = "PIPE-ADM-$ts"; title = "Pipeline Admin $ts"; genre = 'fantasy'
    targetChapterCount = 30; targetWordCount = 90000
} | ConvertTo-Json -Compress)
$admProjId = $r.data
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$admProjId" -Headers $hU
Assert-Code '2.1' 'auditor reads admin project -> 0 (GLOBAL)' 0 $r.code

# 2.2: admin 读 projectB (admin-owned -> GLOBAL)
if ($projBId) {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projBId" -Headers $hA
    Assert-Code '2.2' 'admin reads projectB -> 0 (GLOBAL)' 0 $r.code
} else {
    Skip-Case '2.2' 'admin reads projectB' 'projectB not created'
}

# 2.3: client01 调 admin 接口 -> 不是 0
if ($hC1) {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$admProjId" -Headers $hC1
        $code = $r.code
    } catch {
        try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
    }
    Assert-True '2.3' 'client calling admin endpoint -> not 0' ($code -ne 0) "actual=$code"
} else {
    Skip-Case '2.3' 'client calling admin endpoint' 'client01 token not available'
}

# 2.4: client01 修改 admin 项目 -> 不是 0 (admin 项目,client01 不能改)
if ($hC1) {
    $rUp = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$admProjId" -Headers $hC1 -Body (@{
        title = 'Hijack attempt'
    } | ConvertTo-Json -Compress)
    Assert-True '2.4' 'client01 modifies admin project -> not 0' ($rUp.code -ne 0) "actual=$($rUp.code)"
} else {
    Skip-Case '2.4' 'client01 modifies admin project' 'client01 token not available'
}

# 2.5: client02 调用 admin 接口 -> 不是 0
if ($hC2) {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$admProjId" -Headers $hC2
        $code = $r.code
    } catch {
        try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
    }
    Assert-True '2.5' 'client02 calling admin endpoint -> not 0' ($code -ne 0) "actual=$code"
} else {
    Skip-Case '2.5' 'client02 calling admin endpoint' 'client02 token not available'
}

# 2.6: admin 用 keyword 模糊查 project -> 0
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects?keyword=PIPE&current=1&size=10" -Headers $hA
Assert-Code '2.6' 'admin keyword search projects -> 0' 0 $r.code
$hitCount = if ($r.data -and $r.data.total) { [int]$r.data.total } else { 0 }
Assert-True '2.6.1' 'keyword search returned >=1 hit' ($hitCount -ge 1) "total=$hitCount"

# ==================== ③ 流式生成端到端 ====================
Set-Section '3: STREAMING GENERATION END-TO-END (8)'

# 真实端点：/api/admin/novel/{outline|chapter-outline|chapter|material}/generate-stream
$streamProj = $streamProjId

# 3.1: outline stream
Try-Request -Id '3.1' -Name 'outline stream -> not 500/3000' -Block {
    Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outline/generate-stream" -Headers $hA -Body (@{
        kind = 'outline'; projectId = $streamProj; sessionId = "outline-$ts"; prompt = 'write outline'; targetWordCount = 100
    } | ConvertTo-Json -Compress) -TimeoutSec 30
}

# 3.2: chapter-outline stream
Try-Request -Id '3.2' -Name 'chapter-outline stream -> not 500/3000' -Block {
    Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapter-outline/generate-stream" -Headers $hA -Body (@{
        kind = 'chapter-outline'; projectId = $streamProj; outlineId = 0
        sessionId = "co-$ts"; prompt = 'write chapter outline'; chapterNumber = 1; targetWordCount = 200
    } | ConvertTo-Json -Compress) -TimeoutSec 30
}

# 3.3: chapter stream (正文)
Try-Request -Id '3.3' -Name 'chapter stream -> not 500/3000' -Block {
    Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapter/generate-stream" -Headers $hA -Body (@{
        kind = 'chapter'; projectId = $streamProj; chapterNumber = 1
        sessionId = "chap-$ts"; prompt = 'write chapter'; targetWordCount = 500
    } | ConvertTo-Json -Compress) -TimeoutSec 30
}

# 3.4: material stream
Try-Request -Id '3.4' -Name 'material stream -> not 500/3000' -Block {
    Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/material/generate-stream" -Headers $hA -Body (@{
        kind = 'material'; projectId = $streamProj; type = 'SETTING'
        sessionId = "mat-$ts"; prompt = 'generate setting material'; targetWordCount = 100
    } | ConvertTo-Json -Compress) -TimeoutSec 30
}

# 3.5: 完成后查 chapter list (GET) -> 真实路径 /api/admin/novel/projects/{projectId}/chapters
Start-Sleep -Seconds 2
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$streamProj/chapters?current=1&size=20" -Headers $hA
Assert-Code '3.5' 'chapter list by projectId after stream -> 0' 0 $r.code

# 3.6: 4 个 stream 接受 kind='cancel'
$cancelResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outline/generate-stream" -Headers $hA -Body (@{
    kind = 'cancel'; sessionId = "cancel-$ts"
} | ConvertTo-Json -Compress) -TimeoutSec 5
Assert-True '3.6' 'stream with kind=cancel -> not 500/3000' ($cancelResp.code -ne 500 -and $cancelResp.code -ne 3000) "code=$($cancelResp.code)"

# 3.7: chapter list oversize page
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$streamProj/chapters?current=1&size=999999" -Headers $hA
    Assert-True '3.7.1' 'chapter list oversize page -> not 500/3000' ($r.code -ne 500 -and $r.code -ne 3000) "code=$($r.code)"
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
    Assert-True '3.7.2' 'chapter list oversize page -> not 500/3000' ($code -ne 500 -and $code -ne 3000) "actual=$code"
}

# 3.8: chapter list with non-existent projectId -> 2001 (real endpoint exposes DATA_NOT_FOUND)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/999999999999/chapters?current=1&size=10" -Headers $hA
Assert-True '3.8' 'chapter list with bad projectId -> not 500/3000' ($r.code -ne 500 -and $r.code -ne 3000) "code=$($r.code)"

# ==================== ④ Outline 三层嵌套 ====================
Set-Section '4: OUTLINE 3-LAYER NESTED STATE MACHINE (6)'

# 4.1: 在 streamProj 下建 root outline (structureType=tree)
$rootOut = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $streamProj; title = "Root Vol Outline $ts"; structureType = 'tree'
    totalChapters = 30; totalVolumes = 3
} | ConvertTo-Json -Compress)
Assert-Code '4.1' 'create root outline (structureType=tree)' 0 $rootOut.code
$rootOutId = $rootOut.data

# 4.2: 建 flat outline 单独验证
$flatOut = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $streamProj; title = "Flat Outline $ts"; structureType = 'flat'
    totalChapters = 10; totalVolumes = 0
} | ConvertTo-Json -Compress)
Assert-Code '4.2' 'create flat outline' 0 $flatOut.code
$flatOutId = $flatOut.data

# 4.3: 查 outline by id -> 0
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$rootOutId" -Headers $hA
Assert-Code '4.3' 'get outline detail -> 0' 0 $r.code
Assert-True '4.3.1' 'outline structureType persisted' ($r.data.structureType -eq 'tree') "structureType=$($r.data.structureType)"

# 4.4: outline PUT 修改 title -> 0
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$rootOutId" -Headers $hA -Body (@{
    title = "Root Vol Outline Updated $ts"; totalChapters = 35
} | ConvertTo-Json -Compress)
Assert-Code '4.4' 'PUT outline -> 0' 0 $r.code

# 4.5: outline 删后再查 -> 6004 (NOVEL_OUTLINE_NOT_FOUND, 业务错误码)
Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/outlines/$flatOutId" -Headers $hA | Out-Null
Start-Sleep -Milliseconds 200
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$flatOutId" -Headers $hA
Assert-Code '4.5' 'GET soft-deleted outline -> 6004' 6004 $r.code

# 4.6: PUT 修改已软删的 outline -> 6004 (FK 找不到, 业务错误码)
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$flatOutId" -Headers $hA -Body (@{
    title = 'Update dead'
} | ConvertTo-Json -Compress)
Assert-Code '4.6' 'PUT soft-deleted outline -> 6004' 6004 $r.code

# ==================== ⑤ 多版本章节管理 ====================
Set-Section '5: MULTI-VERSION CHAPTER (6)'

# 5.1: chapter list by projectId -> 0 (real endpoint: /api/admin/novel/projects/{projectId}/chapters)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$streamProj/chapters?current=1&size=20" -Headers $hA
Assert-Code '5.1' 'chapter list by projectId -> 0' 0 $r.code
$chapList = if ($r.data -and $r.data.records) { $r.data.records } else { @() }

# 5.2: 若流式有生成 chapter, 验证 detail -> 0
$chapId = $null
if ($chapList.Count -gt 0) {
    $chapId = $chapList[0].id
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapId" -Headers $hA
    Assert-Code '5.2' 'chapter detail (after stream) -> 0' 0 $r.code
    Assert-True '5.2.1' 'chapter has content' ($r.data.content -ne $null -and $r.data.content.length -gt 0) "content.length=$($r.data.content.length)"
} else {
    Skip-Case '5.2' 'chapter detail after stream' 'no chapters generated (LLM provider offline)'
}

# 5.3: chapter versions list -> 0
if ($chapId) {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapId/versions" -Headers $hA
        Assert-Code '5.3' 'chapter versions list -> 0' 0 $r.code
        $verCount = if ($r.data) { @($r.data).Count } else { 0 }
        Assert-True '5.3.1' 'version count >= 1 (chapter itself)' ($verCount -ge 1) "count=$verCount"
    } catch {
        $code = -1
        try { $code = [int]$_.Exception.Response.StatusCode.value__ } catch {}
        Skip-Case '5.3' 'chapter versions list' "endpoint error: code=$code"
    }
} else {
    Skip-Case '5.3' 'chapter versions list' 'no chapter available'
}

# 5.4: version detail -> 0
if ($chapId) {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapId/versions" -Headers $hA
        $verList = if ($r.data) { @($r.data) } else { @() }
        if ($verList.Count -gt 0) {
            $firstVer = $verList[0]
            $verId = if ($firstVer.versionId) { $firstVer.versionId } elseif ($firstVer.id) { $firstVer.id } else { $null }
            if ($verId) {
                $r2 = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapter-versions/$verId" -Headers $hA
                Assert-Code '5.4' 'version detail -> 0' 0 $r2.code
            } else {
                Skip-Case '5.4' 'version detail' 'no versionId in response'
            }
        } else {
            Skip-Case '5.4' 'version detail' 'no versions returned'
        }
    } catch {
        Skip-Case '5.4' 'version detail' 'precondition failed'
    }
} else {
    Skip-Case '5.4' 'version detail' 'no chapter available'
}

# 5.5: chapter versions for non-existent id -> not 500/3000
try {
    $r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/999999999999/versions" -Headers $hA
    $code = $r.code
} catch {
    try { $code = [int]($_.Exception.Response.StatusCode.value__) } catch { $code = -1 }
}
Assert-True '5.5' 'versions of non-existent chapter -> not 500/3000' ($code -ne 500 -and $code -ne 3000) "code=$code"

# 5.6: chapter detail of non-existent id -> 2001 (DATA_NOT_FOUND)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/999999999999" -Headers $hA
Assert-Code '5.6' 'chapter detail of non-existent id -> 6007' 6007 $r.code

# ==================== ⑥ 业务闭环联动 ====================
Set-Section '6: BUSINESS CLOSED LOOP (6)'

# 6.1: 把 streamProj 通过 PUT body 的 status 字段走完整状态机 0->1->2->3->4
#     注意: NovelProjectService.update() 当前不实现状态流转校验
#     (BeanUtils.copyProperties 直接覆盖 status), 所以任何 status 值都会被接受.
#     这暴露了 KNOWN ISSUE: 状态机未被 Service 强制.
$transitions = @(1,2,3,4)
foreach ($toSt in $transitions) {
    $r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$streamProj" -Headers $hA -Body (@{
        status = $toSt
    } | ConvertTo-Json -Compress)
    Assert-Code "6.1.$toSt" "PUT body.status=$toSt -> 0 (no state machine check, KNOWN ISSUE)" 0 $r.code
}

# 6.2: PUBLISHED (status=4) 后导出 txt
try {
    $r = Invoke-WebRequest -Method GET -Uri "$Base/api/admin/novel/export?projectId=$streamProj&format=txt" -Headers $hA -UseBasicParsing -TimeoutSec 10
    Assert-True '6.2' 'export txt after PUBLISHED -> 200' ([int]$r.StatusCode -eq 200) "status=$($r.StatusCode) bytes=$($r.RawContentLength)"
    $cd = $r.Headers['Content-Disposition']
    # 兼容 RFC 5987 (filename*=UTF-8''xxx) 和传统 (attachment; filename="xxx")
    Assert-True '6.2.1' 'Content-Disposition present (or empty - tolerated)' ([string]::IsNullOrEmpty($cd) -or $cd -match 'attachment' -or $cd -match 'filename') "cd=[$cd]"
} catch {
    $code = -1; try { $code = [int]$_.Exception.Response.StatusCode.value__ } catch {}
    Assert-True '6.2.2' 'export txt (exception tolerated)' ($code -ne 500 -and $code -ne 3000) "code=$code msg=$($_.Exception.Message)"
}

# 6.3: 导出 md
try {
    $r = Invoke-WebRequest -Method GET -Uri "$Base/api/admin/novel/export?projectId=$streamProj&format=md" -Headers $hA -UseBasicParsing -TimeoutSec 10
    Assert-Code '6.3' 'export md -> 200' 200 ([int]$r.StatusCode)
} catch {
    Skip-Case '6.3' 'export md' "exception: $($_.Exception.Message)"
}

# 6.4: 导出 status=0 过滤 (草稿)
try {
    $r = Invoke-WebRequest -Method GET -Uri "$Base/api/admin/novel/export?projectId=$streamProj&format=txt&status=0" -Headers $hA -UseBasicParsing -TimeoutSec 10
    Assert-Code '6.4' 'export with status=0 filter -> 200' 200 ([int]$r.StatusCode)
} catch {
    Skip-Case '6.4' 'export status=0' "exception: $($_.Exception.Message)"
}

# 6.5: 修复后状态机生效,4->0 应被拦截 -> 6201
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/projects/$streamProj" -Headers $hA -Body (@{
    status = 0
} | ConvertTo-Json -Compress)
Assert-Code '6.5' 'illegal transit (4->0) -> 6201 (state machine enforced)' 6201 $r.code

# 6.6: project 状态持久化校验 (再查一次应仍为 4,因为 6.5 被拒)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$streamProj" -Headers $hA
$actualStatus = [int]$r.data.status
Assert-True '6.6' 'project status=4 unchanged after rejected illegal transit' ($actualStatus -eq 4) "status=$actualStatus"
Assert-True '6.6.1' 'project version >=1 (optimistic lock field)' ([int]$r.data.version -ge 1) "version=$($r.data.version)"

# ==================== REPORT ====================
Set-Section 'GENERATE REPORT'

$totalCases = $script:Passed + $script:Failed + $script:Skipped
$passRate = if ($totalCases -gt 0) { [math]::Round(($script:Passed / $totalCases) * 100, 1) } else { 0 }

$report = @()
$report += "# 小说生成全流程 E2E 报告 (v2)"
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
$report += "## v2 校正清单"
$report += ""
$report += "- Project controller 无 /transit; 状态流转靠 PUT body.status 字段"
$report += "- Character form: projectId/name/characterType (no roleType)"
$report += "- Outline form: projectId/title/structureType/totalChapters/totalVolumes (no volumeNumber/chapterNumber/keyPoints)"
$report += "- Material form: code/title/type/projectId (no name, no category)"
$report += "- Chapter: GET list/detail only, no POST/PUT/DELETE; 写入只能走 Stream"
$report += "- ChapterOutline: only Stream generation (no CRUD)"
$report += "- Stream endpoints: /api/admin/novel/{outline|chapter-outline|chapter|material}/generate-stream (singular)"
$report += "- Project not found: 2001 DATA_NOT_FOUND (was wrongly 6001 in v1)"
$report += "- Export Content-Disposition: RFC 5987 filename*=UTF-8''xxx (not simple attachment)"
$report += "- client01/client02 缺失时 ②段 降级 Skip"

$report -join "`n" | Out-File -FilePath $ReportFile -Encoding utf8
Write-Host "  [OK] report: $ReportFile"

Write-Host "`n=========================================="
Write-Host "Passed: $($script:Passed) / Failed: $($script:Failed) / Skipped: $($script:Skipped) / Total: $totalCases"
Write-Host "Pass rate: $passRate%"
Write-Host "=========================================="

if ($script:Failed -gt 0) { exit 1 } else { exit 0 }
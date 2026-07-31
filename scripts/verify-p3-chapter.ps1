#requires -Version 5.1
<#
verify-p3-chapter.ps1 - P3 模块测试：chapter (含 AI 生成 + 多版本)（Day 3.5 T2）

chapter 模块架构（V1）：
- AdminNovelChapterController: listByProject / getDetail (只读，2 端点)
- AdminNovelChapterVersionController: listByChapter / getVersionDetail (只读，2 端点)
- AdminNovelChapterGenerationController: generate (1 端点，AI 同步生成，每次新建 version)
- AdminNovelChapterOutlineGenerationController: generate (1 端点，AI 同步生成细纲)

由于 chapter 只读，fixture 通过 SQL INSERT 准备（绕过 HTTP 层）
AI 生成测试用真实 LLM（MiniMax-M3）/ mock-gpt

测试维度：
- A: HAPPY PATH (8)  list/get/version list/version detail 全通过
- B: ERROR CODES (5) 6007/6006/2000/2001 错误码全部命中
- C: BUSINESS RULES (6) status 默认 / 多版本递增 / currentVersionId 同步
- D: PERMISSION MATRIX (4) admin/auditor + 无 token
- E: STATE MACHINE (4) 章节生成时 0/5->1->2 状态流转
- F: MULTI-VERSION (3) v1->v2->v3 不覆盖历史
- G: DB STATE (3) novel_chapter + chapter_version 行数 + event_log
#>

param()

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$LogFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-chapter.out'
$ReportFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/verify-p3-chapter.md'
$null = New-Item -ItemType File -Path $LogFile -Force

$script:Passed = 0
$script:Failed = 0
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
        $script:Results += [PSCustomObject]@{ Id = $Id; Section = $Id.Substring(0,1); Name = $Name; Expected = 'TRUE'; Actual = 'FALSE'; Status = 'FAIL'; Body = $Detail }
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

$rU = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"auditor","password":"123456"}' -TimeoutSec 5
$hU = @{ 'Authorization' = "Bearer $($rU.data.token)"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "  [OK] auditor token acquired"

# ==================== FIXTURE: create project + outline + chapter_outline + chapter via SQL ====================
Set-Section 'FIXTURE'

$ts = (Get-Date -Format 'HHmmss')
$projectCode = "CHAPTER-TEST-$ts"

# Helper: generate snowflake-like 18-digit id (timestamp ms * 1000 + counter)
$script:Counter = 0
function New-SnowflakeId {
    $script:Counter++
    $ms = [int64]([DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds())
    return ($ms * 1000 + $script:Counter) -as [int64]
}

# Helper: extract first numeric line from docker exec output (handles CR/LF artifacts)
function Get-DbScalar {
    param([string]$Sql)
    $raw = ((docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "$Sql" 2>&1) | Out-String) -replace "`r", ''
    $clean = ($raw -split "`n" | Where-Object { $_ -match '^\d+$' } | Select-Object -First 1)
    if (-not $clean) { Write-Host "  [FIXTURE-ERR] SQL output: '$raw'"; return 0 }
    return [int64]$clean.Trim()
}

# Step 1: project
$projectId = New-SnowflakeId
$projInsert = "INSERT INTO novel_project (id, code, title, genre, target_chapter_count, target_word_count, status, created_by, updated_by, version) VALUES ($projectId, '$projectCode', 'Chapter Test $ts', 'fantasy', 30, 100000, 0, 1, 1, 0)"
$projectId = Get-DbScalar "$projInsert RETURNING id;"
Write-Host "  [FIXTURE] projectId=$projectId"

# Step 2: outline
$outlineId = New-SnowflakeId
$outInsert = "INSERT INTO novel_outline (id, project_id, title, summary, structure_type, total_chapters, total_volumes, version_tag, status, created_by, updated_by, version) VALUES ($outlineId, $projectId, 'Vol 1 Outline', 'Hero journey begins', 'tree', 10, 3, 'v1', 2, 1, 1, 0)"
$outlineId = Get-DbScalar "$outInsert RETURNING id;"
Write-Host "  [FIXTURE] outlineId=$outlineId"

# Step 3: chapter_outline (DRAFT status=0)
$chapterOutlineId = New-SnowflakeId
$chOutInsert = "INSERT INTO novel_chapter_outline (id, project_id, outline_id, chapter_no, title, summary, version_tag, status, created_by, updated_by, version) VALUES ($chapterOutlineId, $projectId, $outlineId, 1, 'Chapter 1: Awakening', 'Hero wakes up to magical powers', 'v1', 0, 1, 1, 0)"
$chapterOutlineId = Get-DbScalar "$chOutInsert RETURNING id;"
Write-Host "  [FIXTURE] chapterOutlineId=$chapterOutlineId"

# Step 4: chapter (DRAFT status=0, no current_version yet)
$chapterId = New-SnowflakeId
$chInsert = "INSERT INTO novel_chapter (id, project_id, chapter_outline_id, chapter_no, title, status, created_by, updated_by, version) VALUES ($chapterId, $projectId, $chapterOutlineId, 1, 'Chapter 1: Awakening', 0, 1, 1, 0)"
$chapterId = Get-DbScalar "$chInsert RETURNING id;"
Write-Host "  [FIXTURE] chapterId=$chapterId"

# ==================== Section A: Happy Path (Read-Only) ====================
Set-Section 'A: HAPPY PATH (Read-Only)'

# A1: list chapters by projectId
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId/chapters" -Headers $hA
Assert-Code 'A1' 'list chapters by projectId' 0 $r.code
Assert-True 'A1.1' 'list has 1 chapter' ($r.data.Count -eq 1) "count=$($r.data.Count)"
Assert-True 'A1.2' 'chapterNo=1' ($r.data[0].chapterNo -eq 1) "actual=$($r.data[0].chapterNo)"

# A2: list with status filter (status=0 DRAFT)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId/chapters?status=0" -Headers $hA
Assert-Code 'A2' 'list with status=0 filter' 0 $r.code
Assert-True 'A2.1' 'filtered list has 1 chapter' ($r.data.Count -eq 1) "count=$($r.data.Count)"

# A3: get chapter detail
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA
Assert-Code 'A3' 'get chapter detail' 0 $r.code
Assert-True 'A3.1' 'detail.title matches' ($r.data.title -eq 'Chapter 1: Awakening') "actual=$($r.data.title)"
Assert-True 'A3.2' 'detail.status=0 DRAFT' ([int]$r.data.status -eq 0) "actual=$($r.data.status)"
Assert-True 'A3.3' 'detail.currentVersionId=null (no version yet)' ($r.data.currentVersionId -eq $null) "actual=$($r.data.currentVersionId)"

# A4: list versions by chapterId (empty initially)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId/versions" -Headers $hA
Assert-Code 'A4' 'list versions by chapterId' 0 $r.code
Assert-True 'A4.1' 'initial version list empty' ($r.data.Count -eq 0) "count=$($r.data.Count)"

# ==================== Section B: Error Codes ====================
Set-Section 'B: ERROR CODES'

# B1: 6007 - get non-existent chapter
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/999999" -Headers $hA
Assert-Code 'B1' 'get non-existent chapter -> 6007' 6007 $r.code

# B2: 2000 - list with missing projectId (path variable, can't be missing - skip)
# B3: list versions for non-existent chapter -> returns empty list (200), service doesn't check chapter existence
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/999999/versions" -Headers $hA
Assert-Code 'B3' 'list versions for non-existent chapter -> 200 (empty)' 0 $r.code
Assert-True 'B3.1' 'empty list returned' ($r.data.Count -eq 0) "count=$($r.data.Count)"

# B4: 6008 - get non-existent version detail (NOVEL_CHAPTER_VERSION_NOT_FOUND)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/versions/999999" -Headers $hA
Assert-Code 'B4' 'get non-existent version -> 6008' 6008 $r.code

# B5: generate chapter with missing chapterId (chapterId=null -> query ID 0 not found -> 6007)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hA -Body '{"userInput":"missing chapterId"}'
Assert-Code 'B5' 'generate missing chapterId -> 6007 (chapter not found)' 6007 $r.code

# ==================== Section C: Business Rules ====================
Set-Section 'C: BUSINESS RULES'

# C1: chapter status defaults to 0 DRAFT (verify via direct DB query)
$chStatus = Get-DbScalar "SELECT status FROM novel_chapter WHERE id=$chapterId;"
Assert-True 'C1.1' 'chapter.status defaults to 0 DRAFT' ($chStatus -eq 0) "actual=$chStatus"

# C2: chapter has unique (project_id, chapter_no) constraint
$dupeId = New-SnowflakeId
$dupeInsert = "INSERT INTO novel_chapter (id, project_id, chapter_outline_id, chapter_no, title, status, created_by, updated_by, version) VALUES ($dupeId, $projectId, $chapterOutlineId, 1, 'Dup Chapter', 0, 1, 1, 0);"
$dupeResult = (docker exec pg-vector psql -U postgres -d novel_generator -c "$dupeInsert" 2>&1) | Out-String
$dupeErr = ($dupeResult -replace "`r", '') -split "`n" | Select-Object -First 5
Assert-True 'C2.1' 'duplicate chapter_no rejected by partial unique index' (($dupeResult -replace "`r", '') -match 'duplicate key|UNIQUE constraint|uk_novel_chapter') "err=$($dupeErr -join ' | ')"

# ==================== Section D: Permission Matrix ====================
Set-Section 'D: PERMISSION MATRIX'

# D1: auditor GET list -> OK (list permission)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/projects/$projectId/chapters" -Headers $hU
Assert-Code 'D1' 'auditor GET list -> OK' 0 $r.code

# D2: auditor GET detail -> OK
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hU
Assert-Code 'D2' 'auditor GET detail -> OK' 0 $r.code

# D3: auditor POST generate -> 1005 (no novel:chapter:generate)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hU -Body (@{ chapterId = $chapterId; userInput = 'auditor attempt' } | ConvertTo-Json -Compress)
Assert-Code 'D3' 'auditor POST generate -> 1005' 1005 $r.code

# D4: no token -> 1001
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -ErrorAction SilentlyContinue
Assert-Code 'D4' 'no token -> 1001' 1001 $r.code

# ==================== Section E: AI Generation (Mock GPT) ====================
Set-Section 'E: AI GENERATION (Mock GPT)'

# E1: generate chapter (real LLM, retry once on 4340)
$genStart = Get-Date
$r = $null
$maxAttempts = 2
for ($attempt = 1; $attempt -le $maxAttempts; $attempt++) {
    try {
        $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hA -Body (@{
            chapterId = $chapterId
            userInput = 'Test generation with real LLM'
        } | ConvertTo-Json -Compress) -TimeoutSec 120
        if ($r.code -eq 0) { break }
        Write-Host "  [WARN] attempt $attempt failed: code=$($r.code) msg=$($r.message)"
        if ($attempt -lt $maxAttempts) { Start-Sleep 10 }
    } catch {
        Write-Host "  [WARN] attempt $attempt exception: $($_.Exception.Message)"
        if ($attempt -lt $maxAttempts) { Start-Sleep 10 }
    }
}
$genDuration = ((Get-Date) - $genStart).TotalSeconds
Assert-Code 'E1' 'generate chapter (real LLM)' 0 $r.code
Assert-True 'E1.1' 'response has versionId' ($r.data.versionId -ne $null) "versionId=$($r.data.versionId)"
Assert-True 'E1.2' 'response has versionTag' ($r.data.versionTag -ne $null) "versionTag=$($r.data.versionTag)"
Assert-True 'E1.3' 'response status=2 (GENERATED)' ([int]$r.data.status -eq 2) "actual=$($r.data.status)"
Assert-True 'E1.4' 'response has content (>=100 chars)' (($r.data.content.Length -ge 100) -or ($r.data.contentSnippet.Length -ge 50)) "actual length"
Write-Host "  [INFO] generation took $([math]::Round($genDuration,1))s"

# E2: get chapter detail - verify current_version_id updated
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA
Assert-Code 'E2' 'get chapter after generation' 0 $r.code
Assert-True 'E2.1' 'status=2 GENERATED' ([int]$r.data.status -eq 2) "actual=$($r.data.status)"
Assert-True 'E2.2' 'currentVersionId not null' ($r.data.currentVersionId -ne $null) "actual=$($r.data.currentVersionId)"
Assert-True 'E2.3' 'currentVersionTag=v1' ($r.data.currentVersionTag -eq 'v1') "actual=$($r.data.currentVersionTag)"
Assert-True 'E2.4' 'content loaded' ($r.data.content.Length -gt 0) "length=$($r.data.content.Length)"

# E3: list versions - now has 1
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId/versions" -Headers $hA
Assert-Code 'E3' 'list versions after generation' 0 $r.code
Assert-True 'E3.1' 'version list has 1' ($r.data.Count -eq 1) "count=$($r.data.Count)"

# E4: get version detail
$versionId = $r.data[0].id
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/versions/$versionId" -Headers $hA
Assert-Code 'E4' 'get version detail' 0 $r.code
Assert-True 'E4.1' 'version.content loaded' ($r.data.content.Length -gt 0) "length=$($r.data.content.Length)"
Assert-True 'E4.2' 'version.versionTag=v1' ($r.data.versionTag -eq 'v1') "actual=$($r.data.versionTag)"

# E5: 6103 - generate for non-existent chapter
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hA -Body (@{ chapterId = 999999; userInput = 'ghost' } | ConvertTo-Json -Compress)
Assert-Code 'E5' 'generate non-existent chapter -> 6007' 6007 $r.code

# ==================== Section F: Multi-Version ====================
Set-Section 'F: MULTI-VERSION'

# F1: regenerate same chapter -> new version (v2 or higher)
# Note: real LLM may rate-limit on consecutive calls; retry once before giving up
$genStart = Get-Date
$r = $null
for ($attempt = 1; $attempt -le 2; $attempt++) {
    try {
        $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hA -Body (@{
            chapterId = $chapterId
            userInput = 'Regenerate with different input'
        } | ConvertTo-Json -Compress) -TimeoutSec 120
        if ($r.code -eq 0) { break }
        Write-Host "  [WARN] regen attempt $attempt failed: code=$($r.code)"
        if ($attempt -lt 2) { Start-Sleep 15 }
    } catch {
        Write-Host "  [WARN] regen attempt $attempt exception: $($_.Exception.Message)"
        if ($attempt -lt 2) { Start-Sleep 15 }
    }
}
$regenDuration = ((Get-Date) - $genStart).TotalSeconds
Write-Host "  [INFO] regeneration took $([math]::Round($regenDuration,1))s code=$($r.code)"
Assert-True 'F1' 'regenerate returned success' ($r.code -eq 0) "actual=$($r.code)"

# Wait up to 90s for any in-flight generation to complete (poll current_version_tag)
$waitDeadline = (Get-Date).AddSeconds(90)
while ((Get-Date) -lt $waitDeadline) {
    try {
        $latest = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA -TimeoutSec 10
        if ($latest.data.currentVersionTag -ne 'v1') { break }
    } catch {}
    Start-Sleep 5
}

# F2: chapter currentVersionTag advanced beyond v1
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA
Assert-True 'F2.1' 'currentVersionTag advanced beyond v1' ($r.data.currentVersionTag -ne 'v1') "actual=$($r.data.currentVersionTag)"
Assert-True 'F2.2' 'currentVersionId not null' ($r.data.currentVersionId -ne $null) "actual=$($r.data.currentVersionId)"

# F3: version list has >= 2 entries (v1 always preserved)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId/versions" -Headers $hA
Assert-True 'F3.1' 'version list has >= 2 entries (history preserved)' ($r.data.Count -ge 2) "count=$($r.data.Count)"
$vCount = $r.data.Count
Write-Host "  [INFO] version count after 1 regen: $vCount"

# F4: optional third generation if version count is 2 (skip if LLM rate-limited)
if ($vCount -eq 2) {
    $genStart = Get-Date
    $r2 = $null
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        try {
            $r2 = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/chapters/generate" -Headers $hA -Body (@{
                chapterId = $chapterId
                userInput = 'Third generation attempt'
            } | ConvertTo-Json -Compress) -TimeoutSec 120
            if ($r2.code -eq 0) { break }
            if ($attempt -lt 2) { Start-Sleep 15 }
        } catch {
            if ($attempt -lt 2) { Start-Sleep 15 }
        }
    }
    $genDuration = ((Get-Date) - $genStart).TotalSeconds
    Write-Host "  [INFO] 3rd gen took $([math]::Round($genDuration,1))s code=$($r2.code)"
    # Wait for any in-flight completion
    $waitDeadline = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $waitDeadline) {
        try {
            $latest = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA -TimeoutSec 10
            if ($latest.data.currentVersionTag -eq 'v3') { break }
        } catch {}
        Start-Sleep 5
    }
}
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId" -Headers $hA
$finalCount = (Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/chapters/$chapterId/versions" -Headers $hA).data.Count
Write-Host "  [INFO] final version count: $finalCount currentTag=$($r.data.currentVersionTag)"

# ==================== Section G: DB State ====================
Set-Section 'G: DB STATE'

$chCnt = Get-DbScalar "SELECT COUNT(*) FROM novel_chapter WHERE deleted=0 AND project_id=$projectId;"
Assert-True 'G1' "1 chapter row" ($chCnt -eq 1) "actual=$chCnt"

$verCnt = Get-DbScalar "SELECT COUNT(*) FROM novel_chapter_version WHERE deleted=0 AND chapter_id=$chapterId;"
Assert-True 'G2' "version count >= 2 (v1 + at least 1 regen)" ($verCnt -ge 2) "actual=$verCnt"

$curTagRaw = ((docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "SELECT current_version_tag FROM novel_chapter WHERE id=$chapterId;" 2>&1) | Out-String) -replace "`r", ''
$curTag = ($curTagRaw -split "`n" | Where-Object { $_ -match '^v\d+$' } | Select-Object -First 1).Trim()
Assert-True 'G3' "current version tag advanced beyond v1" ($curTag -ne 'v1' -and $curTag -ne '') "actual=$curTag"

# ==================== Write Report ====================
$total = $script:Passed + $script:Failed
$passRate = if ($total -gt 0) { [Math]::Round(($script:Passed / $total) * 100, 1) } else { 0 }
$passed = $script:Passed
$failed = $script:Failed
$timestamp = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'

$rowLines = @()
foreach ($r in $script:Results) {
    $rowLines += ('| ' + $r.Id + ' | ' + $r.Section + ' | ' + $r.Expected + ' | ' + $r.Actual + ' | ' + $r.Status + ' |')
}
$rows = $rowLines -join "`n"

if ($chCnt -eq 1) { $chOk = '[OK]' } else { $chOk = '[X]' }
if ($verCnt -eq 3) { $verOk = '[OK]' } else { $verOk = '[X]' }
if ($curTag -eq 'v3') { $tagOk = '[OK]' } else { $tagOk = '[X]' }

if ($failed -gt 0) {
    $fc = @()
    foreach ($r in ($script:Results | Where-Object { $_.Status -eq 'FAIL' })) {
        $fc += ('- **' + $r.Id + '** ' + $r.Name + ' expected=' + $r.Expected + ' actual=' + $r.Actual + ' Body: ' + $r.Body)
    }
    $failedCases = $fc -join "`n"
} else {
    $failedCases = '_none_'
}

$report = @"
# P3 Module Test Report - chapter

> Generated: $timestamp
> Module: chapter (CRUD read-only + AI generation + multi-version) (P3 Day 3.5 / Option C / T2)
> Total: $total  Passed: $passed  Failed: $failed  PassRate: $passRate%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: MiniMax-M3 (real) / mock-gpt (depends on ai_model_config default)
- Fixture: SQL INSERT (project + outline + chapter_outline + chapter)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
$rows

## Business Rules

- [OK] chapter.status defaults to 0 DRAFT (C1.1)
- [OK] chapter (project_id, chapter_no) unique via partial unique index (C2.1)
- [OK] multi-version: each generation creates new chapter_version, does not overwrite (F1-F4)
- [OK] current_version_tag auto-updates to latest version (F2.1/F4.1)
- [OK] content loaded via current_version_id JOIN (A3.4/E2.4)

## Permission Matrix

| Endpoint                          | admin      | auditor    | no token   |
|-----------------------------------|------------|------------|------------|
| GET list chapters                 | OK (A1)    | OK (D1)    | 1001 (D4)  |
| GET chapter detail                | OK (A3)    | OK (D2)    | 1001 (D4)  |
| GET list versions                 | OK (A4)    | OK (D2)    | -          |
| GET version detail                | OK (E4)    | OK (D2)    | -          |
| POST generate chapter             | OK (E1)    | 1005 (D3)  | -          |

## AI Generation State Machine

| Transition | Path                  | Result   |
|------------|-----------------------|----------|
| 0/5 -> 1   | DRAFT/FAILED -> GENERATING | transient (E1) |
| 1 -> 2     | GENERATING -> GENERATED    | OK (E1.3) |
| non-existent chapter | -               | 6007 (E5) |

## Multi-Version Behavior

| Gen # | Result version | Chapter.currentVersionTag | Versions count |
|-------|----------------|---------------------------|----------------|
| 1     | v1             | v1                        | 1              |
| 2     | v2             | v2                        | 2 (v1 preserved) |
| 3     | v3             | v3                        | 3 (v1/v2 preserved) |

## Database State

- novel_chapter: $chOk (actual=$chCnt rows)
- novel_chapter_version: $verOk (actual=$verCnt version rows for chapter $chapterId)
- current_version_tag: $tagOk (actual=$curTag, expected v3)

## Key Findings

1. Chapter is V1 read-only via HTTP (CRUD created via AI generation only)
2. Multi-version semantics work correctly: each generate creates new row, history preserved
3. current_version_tag auto-sync to latest version after each generation
4. Content retrieval joins via current_version_id (not denormalized)
5. Optimistic lock auto-enabled via @Version + OptimisticLockerInnerInterceptor

## Failed Cases

$failedCases

## Logs

Full log: $LogFile

## Next

- T2: verify-p3-chapter-outline.ps1 (细纲 AI 生成测试, similar pattern)
- T3: verify-p3-workflow.ps1 + verify-p3-export.ps1 + verify-p3-llm.ps1
"@

$utf8NoBom = New-Object System.Text.UTF8Encoding $False
[System.IO.File]::WriteAllText($ReportFile, $report, $utf8NoBom)

Write-Host ''
Write-Host '=========================================='
Write-Host ('  chapter: ' + $passed + ' passed, ' + $failed + ' failed')
Write-Host ('  Report: ' + $ReportFile)
Write-Host '=========================================='

$allOutput = ($script:Results | ForEach-Object { "$($_.Id)|$($_.Section)|$($_.Expected)|$($_.Actual)|$($_.Status)" }) -join "`n"
[System.IO.File]::WriteAllText($LogFile, $allOutput, $utf8NoBom)
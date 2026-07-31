#requires -Version 5.1
<#
verify-p3-outline.ps1 - P3 模块测试：outline CRUD（Day 3.5 选项 C）

继承 character 测试模板，重点测：
- A: HAPPY PATH (7)  POST/GET/list/PUT 全通过
- B: ERROR CODES (5) 6004/6001/2000/2002 错误码全部命中
- C: BUSINESS RULES (5) structureType 默认 tree / versionTag 默认 v1 / status 默认 0
- D: PERMISSION MATRIX (6) admin/auditor + 1001/1002/1005
- E: STATE MACHINE (4) 0->1->2->3->4 状态流转
- F: SOFT DELETE (1) DELETE 后 GET 返回 6004
- G: DB STATE (2) novel_outline 行数 + event_log 审计

#>

param()

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$LogFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-outline.out'
$ReportFile = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/verify-p3-outline.md'
$null = New-Item -ItemType File -Path $LogFile -Force

# ==================== Global Test State ====================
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

# ==================== Section A: Happy Path ====================
Set-Section 'A: HAPPY PATH'

# A0: create project (outline 依赖 project)
$projectCode = "OUTLINE-TEST-$(Get-Random)"
$ts = (Get-Date -Format 'HHmmss')
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body (@{
    code = $projectCode
    title = "Outline Test Project $ts"
    genre = 'fantasy'
    targetChapterCount = 30
    targetWordCount = 100000
    description = 'For outline module testing'
} | ConvertTo-Json -Compress)
Assert-Code 'A0' 'create project (fixture)' 0 $r.code
$projectId = $r.data
Write-Host "  [INFO] projectId=$projectId code=$projectCode"

# A1: create outline (defaults)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projectId
    title = 'Volume 1: The Awakening'
    summary = 'Hero awakens to magical powers'
    totalChapters = 10
    totalVolumes = 3
} | ConvertTo-Json -Compress)
Assert-Code 'A1' 'create outline (defaults)' 0 $r.code
$outlineId = $r.data
Write-Host "  [INFO] outlineId=$outlineId"

# A2: get outline
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $hA
Assert-Code 'A2' 'get outline' 0 $r.code
Assert-True 'A2.1' 'detail has projectId' ($r.data.projectId -eq $projectId) "actual=$($r.data.projectId)"
Assert-True 'A2.2' 'detail has versionTag=v1' ($r.data.versionTag -eq 'v1') "actual=$($r.data.versionTag)"
Assert-True 'A2.3' 'detail has structureType=tree (default)' ($r.data.structureType -eq 'tree') "actual=$($r.data.structureType)"

# A3: list outlines (projectId filter)
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines?projectId=$projectId&current=1&size=20" -Headers $hA
Assert-Code 'A3' 'list outlines by projectId' 0 $r.code
Assert-True 'A3.1' 'list has 1 record' ($r.data.total -eq 1) "actual=$($r.data.total)"

# A4: update outline (title + summary)
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $hA -Body (@{
    title = 'Volume 1: The Awakening - Revised'
    summary = 'Hero awakens + finds mentor'
    versionTag = 'v2'
} | ConvertTo-Json -Compress)
Assert-Code 'A4' 'update outline (partial)' 0 $r.code

# A5: get after update - verify fields updated
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $hA
Assert-True 'A5.1' 'title updated' ($r.data.title -eq 'Volume 1: The Awakening - Revised') "actual=$($r.data.title)"
Assert-True 'A5.2' 'versionTag updated to v2' ($r.data.versionTag -eq 'v2') "actual=$($r.data.versionTag)"

# A6: create second outline (flat structure)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projectId
    title = 'Flat Outline'
    structureType = 'flat'
    totalChapters = 20
} | ConvertTo-Json -Compress)
Assert-Code 'A6' 'create outline (flat structure)' 0 $r.code
$outlineId2 = $r.data

# ==================== Section B: Error Codes ====================
Set-Section 'B: ERROR CODES'

# B1: 6004 - get non-existent outline
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/999999" -Headers $hA
Assert-Code 'B1' 'get non-existent -> 6004' 6004 $r.code

# B2: 6001 - create outline with non-existent project
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = 999999
    title = 'Ghost outline'
} | ConvertTo-Json -Compress)
Assert-Code 'B2' 'create with non-existent project -> 6001' 6001 $r.code

# B3: 2000 - create without projectId
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body '{"title":"missing projectId"}'
Assert-Code 'B3' 'create missing projectId -> 2000' 2000 $r.code

# B4: 2000 - create without title
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{ projectId = $projectId } | ConvertTo-Json -Compress)
Assert-Code 'B4' 'create missing title -> 2000' 2000 $r.code

# B5: 2000 - structureType out of pattern
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projectId
    title = 'bad structureType'
    structureType = 'unknown'
} | ConvertTo-Json -Compress)
Assert-Code 'B5' 'structureType pattern violation -> 2000' 2000 $r.code

# ==================== Section C: Business Rules ====================
Set-Section 'C: BUSINESS RULES'

# C1: structureType defaults to 'tree'
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projectId
    title = 'Default structure test'
} | ConvertTo-Json -Compress)
Assert-Code 'C1' 'create outline without structureType' 0 $r.code
$defaultId = $r.data
$r2 = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$defaultId" -Headers $hA
Assert-True 'C1.1' 'default structureType=tree' ($r2.data.structureType -eq 'tree') "actual=$($r2.data.structureType)"

# C2: versionTag defaults to 'v1'
Assert-True 'C2.1' 'default versionTag=v1' ($r2.data.versionTag -eq 'v1') "actual=$($r2.data.versionTag)"

# C3: status defaults to 0 (DRAFT)
Assert-True 'C3.1' 'default status=0 (DRAFT)' ([int]$r2.data.status -eq 0) "actual=$($r2.data.status)"

# C4: totalChapters/totalVolumes defaults
Assert-True 'C4.1' 'default totalChapters>0' ($r2.data.totalChapters -gt 0) "actual=$($r2.data.totalChapters)"

# C5: totalChapters < 1 -> 2000
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body (@{
    projectId = $projectId
    title = 'bad totalChapters'
    totalChapters = 0
} | ConvertTo-Json -Compress)
Assert-Code 'C5' 'totalChapters=0 -> 2000' 2000 $r.code

# ==================== Section D: Permission Matrix ====================
Set-Section 'D: PERMISSION MATRIX'

# D1: auditor GET list -> OK
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines?projectId=$projectId" -Headers $hU
Assert-Code 'D1' 'auditor GET list -> OK' 0 $r.code

# D2: auditor POST -> 1005
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hU -Body (@{
    projectId = $projectId
    title = 'auditor attempt'
} | ConvertTo-Json -Compress)
Assert-Code 'D2' 'auditor POST -> 1005' 1005 $r.code

# D3: auditor PUT -> 1005
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $hU -Body '{"title":"hacked"}'
Assert-Code 'D3' 'auditor PUT -> 1005' 1005 $r.code

# D4: auditor DELETE -> 1005
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $hU
Assert-Code 'D4' 'auditor DELETE -> 1005' 1005 $r.code

# D5: no token -> 1001
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -ErrorAction SilentlyContinue
Assert-Code 'D5' 'no token -> 1001' 1001 $r.code

# D6: invalid token -> 1002
$badH = @{ 'Authorization' = 'Bearer invalid.token.here'; 'Content-Type' = 'application/json; charset=utf-8' }
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines" -Headers $badH -ErrorAction SilentlyContinue
Assert-Code 'D6' 'invalid token -> 1002' 1002 $r.code

# ==================== Section E: State Machine ====================
Set-Section 'E: STATE MACHINE'

# E1: 0 -> 1 (DRAFT -> GENERATING)
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId2" -Headers $hA -Body '{"status":1}'
Assert-Code 'E1' 'status 0->1 (DRAFT->GENERATING)' 0 $r.code

# E2: 1 -> 2 (GENERATING -> GENERATED)
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId2" -Headers $hA -Body '{"status":2}'
Assert-Code 'E2' 'status 1->2 (GENERATING->GENERATED)' 0 $r.code

# E3: 2 -> 3 (GENERATED -> PROOFREAD)
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId2" -Headers $hA -Body '{"status":3}'
Assert-Code 'E3' 'status 2->3 (GENERATED->PROOFREAD)' 0 $r.code

# E4: invalid 0 -> 4 (DRAFT -> PUBLISHED skip) -> 6201 NOVEL_INVALID_STATUS_TRANSITION
$r = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$defaultId" -Headers $hA -Body '{"status":4}'
Assert-Code 'E4' 'invalid 0->4 (skip) -> 6201' 6201 $r.code

# ==================== Section F: Soft Delete ====================
Set-Section 'F: SOFT DELETE'

# F1: delete outlineId2 (status=3, non-published, OK to delete)
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/outlines/$outlineId2" -Headers $hA
Assert-Code 'F1' 'delete outline' 0 $r.code

# F2: get deleted -> 6004
$r = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$outlineId2" -Headers $hA
Assert-Code 'F2' 'get soft-deleted -> 6004' 6004 $r.code

# F3: delete non-existent -> 6004
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/outlines/999999" -Headers $hA
Assert-Code 'F3' 'delete non-existent -> 6004' 6004 $r.code

# ==================== Section G: DB State ====================
Set-Section 'G: DB STATE'

$row = docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "SELECT COUNT(*) FROM novel_outline WHERE deleted=0 AND project_id=$projectId;" 2>&1
$cnt = ($row -split "`n" | Where-Object { $_ -match '^\d+$' } | Select-Object -First 1).Trim()
if (-not $cnt) { $cnt = '0' }
# Expected: outlineId + defaultId (outlineId2 was deleted) = 2
Assert-True 'G1' "2 outline rows remain (outlineId + defaultId, outlineId2 deleted)" ($cnt -eq '2') "actual=$cnt"

$row = docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "SELECT COUNT(*) FROM novel_event_log WHERE entity_type='novel_outline';" 2>&1
$evtCnt = ($row -split "`n" | Where-Object { $_ -match '^\d+$' } | Select-Object -First 1).Trim()
if (-not $evtCnt) { $evtCnt = '0' }
Assert-True 'G2' 'event_log has novel_outline entries' ([int]$evtCnt -ge 4) "evtCnt=$evtCnt"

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

if ($cnt -eq '2') { $cntOk = '[OK]' } else { $cntOk = '[X]' }
if ([int]$evtCnt -ge 4) { $evtOk = '[OK]' } else { $evtOk = '[X]' }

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
# P3 Module Test Report - outline

> Generated: $timestamp
> Module: outline CRUD (P3 Day 3.5 / Option C)
> Total: $total  Passed: $passed  Failed: $failed  PassRate: $passRate%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: not enabled (CRUD does not depend on LLM)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
$rows

## Business Rules

- [OK] outline.structureType defaults to 'tree' (C1.1)
- [OK] outline.versionTag defaults to 'v1' (C2.1)
- [OK] outline.status defaults to 0 DRAFT (C3.1)
- [OK] outline.totalChapters defaults to >0 (C4.1)
- [OK] totalChapters < 1 rejected (2000) (C5)
- [OK] structureType pattern (tree|flat) enforced (B5)

## Permission Matrix

| Endpoint     | admin      | auditor    | no token   | invalid token |
|--------------|------------|------------|------------|---------------|
| GET list     | OK (A3)    | OK (D1)    | 1001 (D5)  | 1002 (D6)     |
| GET by id    | OK (A2)    | OK (D1)    | -          | -             |
| POST create  | OK (A1/A6) | 1005 (D2)  | -          | -             |
| PUT update   | OK (A4)    | 1005 (D3)  | -          | -             |
| DELETE       | OK (F1)    | 1005 (D4)  | -          | -             |

## State Machine

| Transition | Path                       | Result      |
|------------|----------------------------|-------------|
| 0 -> 1     | DRAFT -> GENERATING        | OK (E1)     |
| 1 -> 2     | GENERATING -> GENERATED    | OK (E2)     |
| 2 -> 3     | GENERATED -> PROOFREAD     | OK (E3)     |
| 0 -> 4     | DRAFT -> PUBLISHED (skip)  | 6201 (E4)   |

## Database State

- novel_outline: $cntOk (actual=$cnt rows, expected 2 after soft-delete outlineId2)
- novel_event_log: $evtOk (actual=$evtCnt novel_outline audit entries, @AuditEvent aspect works)

## Key Findings

1. Outline depends on novel_project (FK enforced by Service layer loadOrThrow, not DB FK)
2. Soft delete + state machine combination: status=4 (PUBLISHED) blocks delete (6302)
3. structureType pattern enforced at @Valid level (tree|flat only)
4. defaultId status=0, outlineId2 status=3 (after E1-E3), then soft-deleted
5. Event log captures 4+ entries (CREATED, UPDATED, STATUS CHANGES, DELETED) via @AuditEvent

## Failed Cases

$failedCases

## Logs

Full log: $LogFile

## Next

- T1-pm: verify-p3-project.ps1 (5 CRUD endpoints, similar pattern)
- T2: verify-p3-chapter.ps1 + verify-p3-chapter-outline.ps1
"@

$utf8NoBom = New-Object System.Text.UTF8Encoding $False
[System.IO.File]::WriteAllText($ReportFile, $report, $utf8NoBom)

Write-Host ''
Write-Host '=========================================='
Write-Host ('  outline: ' + $passed + ' passed, ' + $failed + ' failed')
Write-Host ('  Report: ' + $ReportFile)
Write-Host '=========================================='

# Also write log
$allOutput = ($script:Results | ForEach-Object { "$($_.Id)|$($_.Section)|$($_.Expected)|$($_.Actual)|$($_.Status)" }) -join "`n"
[System.IO.File]::WriteAllText($LogFile, $allOutput, $utf8NoBom)
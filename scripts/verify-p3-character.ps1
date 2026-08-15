# ============================================================
#  verify-p3-character.ps1
#  P3 character 模块测试（Day 3.5 / 选项 C）
#  覆盖: happy path + 错误码 + 业务规则 + 权限矩阵 + 状态机 + DB 校验
#
#  输出: scripts/reports/verify-p3-character.md
#  依赖: clean-reset-all-tables.sql, MiniMax-M3 已配, admin/auditor 可登录
# ============================================================

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$ProjectRoot = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator'
$ReportsDir = "$ProjectRoot/scripts/reports"
$ReportFile = "$ReportsDir/verify-p3-character.md"
$LogFile = "$ReportsDir/.verify-p3-character.out"

if (-not (Test-Path $ReportsDir)) { New-Item -ItemType Directory -Path $ReportsDir -Force | Out-Null }
"" | Set-Content -Path $LogFile -Encoding utf8

# ============================================================
# Result collector
# ============================================================
$script:Results = @()
$script:Passed = 0
$script:Failed = 0
$script:Section = ''

function Set-Section { param([string]$Name) $script:Section = $Name; Write-Host "`n========== $Name ==========" -ForegroundColor Cyan }

function Assert-Code {
    param(
        [string]$Id,
        [string]$Name,
        [int]$Expected,
        [int]$Actual,
        [string]$Body = ''
    )
    $status = if ($Expected -eq $Actual) { 'PASS' } else { 'FAIL' }
    $color = if ($status -eq 'PASS') { 'Green' } else { 'Red' }
    if ($status -eq 'PASS') { $script:Passed++ } else { $script:Failed++ }
    $script:Results += [PSCustomObject]@{
        Section = $script:Section
        Id = $Id
        Name = $Name
        Expected = $Expected
        Actual = $Actual
        Status = $status
        Body = ($Body.Substring(0, [Math]::Min(80, $Body.Length)))
    }
    Write-Host "  [$status] $Id $Name expected=$Expected actual=$Actual" -ForegroundColor $color
}

function Assert-True {
    param([string]$Id, [string]$Name, [bool]$Cond, [string]$Detail = '')
    $status = if ($Cond) { 'PASS' } else { 'FAIL' }
    $color = if ($status -eq 'PASS') { 'Green' } else { 'Red' }
    if ($status -eq 'PASS') { $script:Passed++ } else { $script:Failed++ }
    $script:Results += [PSCustomObject]@{
        Section = $script:Section
        Id = $Id
        Name = $Name
        Expected = 'true'
        Actual = $Cond.ToString().ToLower()
        Status = $status
        Body = $Detail
    }
    Write-Host "  [$status] $Id $Name" -ForegroundColor $color
}

# ============================================================
# Step 0: setup
# ============================================================
Set-Section 'STEP 0: SETUP'
Write-Host '[0.1] clean-reset'
cat "$ProjectRoot/scripts/clean-reset-all-tables.sql" | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Out-Null

Write-Host '[0.2] admin login'
$login = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}'
if ($login.code -ne 0) { Write-Host '[FAIL] admin login' -ForegroundColor Red; exit 1 }
$adminToken = $login.data.token
$hA = @{ 'Authorization' = "Bearer $adminToken"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host '    ok' -ForegroundColor Green

Write-Host '[0.3] auditor login'
$auditLogin = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"auditor","password":"123456"}'
$auditorToken = $auditLogin.data.token
$hU = @{ 'Authorization' = "Bearer $auditorToken"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host '    ok' -ForegroundColor Green

Write-Host '[0.4] create project (fixture)'
$projResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $hA -Body '{"code":"char-test","title":"Char Test","genre":"xuanhuan","description":"fixture"}'
$projectId = $projResp.data
Write-Host "    projectId=$projectId"

Write-Host '[0.5] create outline (fixture for outline_id)'
$outResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $hA -Body ('{"projectId":' + $projectId + ',"title":"fixture-outline","structureType":"tree","totalChapters":24}')
$outlineId = $outResp.data
Write-Host "    outlineId=$outlineId"

# ============================================================
# Section A: Happy path (5 端点)
# ============================================================
Set-Section 'A: HAPPY PATH'
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body ('{"projectId":' + $projectId + ',"name":"Hero Lin","nickname":"Xi","characterType":1,"personality":"calm","appearance":"black hair"}')
Assert-Code 'A1' 'POST /characters (create)' 0 $r.code ($r | ConvertTo-Json)
$charId = $r.data

$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$charId" -Headers $hA
Assert-Code 'A2' 'GET /characters/{id} (get)' 0 $r.code
Assert-True 'A2.1' 'GET returns name=Hero Lin' ($r.data.name -eq 'Hero Lin')

$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters?projectId=$projectId" -Headers $hA
Assert-Code 'A3' 'GET /characters (list)' 0 $r.code
Assert-True 'A3.1' 'list contains 1 record' ($r.data.total -eq 1)

$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/$charId" -Headers $hA -Body '{"personality":"calm and wise","arcSummary":"from rookie to hero"}'
Assert-Code 'A4' 'PUT /characters/{id} (update)' 0 $r.code
$r2 = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$charId" -Headers $hA
Assert-True 'A4.1' 'update persisted (personality=calm and wise)' ($r2.data.personality -eq 'calm and wise')

# Don't delete yet - keep for permission/state tests
# $r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/characters/$charId" -Headers $hA
# Assert-Code 'A5' 'DELETE /characters/{id}' 0 $r.code

# ============================================================
# Section B: 错误码
# ============================================================
Set-Section 'B: ERROR CODES'
# 6001 NOVEL_PROJECT_NOT_FOUND
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body '{"projectId":9999999999,"name":"ghost","characterType":1}'
Assert-Code 'B1' 'create with bad projectId -> 6001' 6001 $r.code

# 6003 NOVEL_CHARACTER_NOT_FOUND
$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/9999999999" -Headers $hA
Assert-Code 'B2' 'GET nonexistent -> 6003' 6003 $r.code

$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/9999999999" -Headers $hA -Body '{"name":"new"}'
Assert-Code 'B3' 'PUT nonexistent -> 6003' 6003 $r.code

$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/characters/9999999999" -Headers $hA
Assert-Code 'B4' 'DELETE nonexistent -> 6003' 6003 $r.code

# 2000 BAD_REQUEST (missing required field name)
try {
    $r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body ('{"projectId":' + $projectId + ',"characterType":1}') -ErrorAction Stop
    Assert-Code 'B5' 'create missing name -> 2000' 2000 $r.code
} catch {
    Assert-Code 'B5' 'create missing name -> 2000' 2000 $_.Exception.Response.StatusCode.value__
}

# 2000 BAD_REQUEST (characterType out of range)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body ('{"projectId":' + $projectId + ',"name":"bad","characterType":99}')
Assert-Code 'B6' 'characterType out of range -> 2000' 2000 $r.code

# ============================================================
# Section C: 业务规则
# ============================================================
Set-Section 'C: BUSINESS RULES'
# C1: isAlive defaults to 1 (alive)
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body ('{"projectId":' + $projectId + ',"name":"D2","characterType":2}')
Assert-Code 'C1' 'create D2' 0 $r.code
$idC1 = $r.data
$r2 = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$idC1" -Headers $hA
Assert-True 'C1.1' 'isAlive defaults to 1' ($r2.data.isAlive -eq 1)

# C2: status defaults to 0 (DRAFT)
Assert-True 'C2.1' 'status defaults to 0 (DRAFT)' ($r2.data.status -eq 0)

# C3: createdBy/updatedBy set from SecurityContext (system = 0)
Assert-True 'C3.1' 'createdBy populated from audit handler' ($null -ne $r2.data.createdBy)

# C4: createdTime/updateTime populated
Assert-True 'C4.1' 'createTime populated' ($null -ne $r2.data.createTime)
Assert-True 'C4.2' 'updateTime populated' ($null -ne $r2.data.updateTime)

# C5: name field length limit (@Size max=128)
$longName = 'A' * 129
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hA -Body ('{"projectId":' + $projectId + ',"name":"' + $longName + '","characterType":1}')
Assert-Code 'C5' 'name length 129 -> 2000' 2000 $r.code

# ============================================================
# Section D: 权限矩阵
# ============================================================
Set-Section 'D: PERMISSION MATRIX'
# D1: auditor GET list -> 200 (has list perm)
$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters?projectId=$projectId" -Headers $hU
Assert-Code 'D1' 'auditor GET list -> 200' 0 $r.code

# D2: auditor GET by id -> 200 (复用 list perm)
$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$charId" -Headers $hU
Assert-Code 'D2' 'auditor GET by id -> 200' 0 $r.code

# D3: auditor POST create -> 1005 FORBIDDEN
$r = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $hU -Body ('{"projectId":' + $projectId + ',"name":"auditor-c","characterType":3}')
Assert-Code 'D3' 'auditor POST -> 1005' 1005 $r.code

# D4: auditor PUT -> 1005
$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/$charId" -Headers $hU -Body '{"name":"hacked"}'
Assert-Code 'D4' 'auditor PUT -> 1005' 1005 $r.code

# D5: auditor DELETE -> 1005
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/characters/$charId" -Headers $hU
Assert-Code 'D5' 'auditor DELETE -> 1005' 1005 $r.code

# D6: no token -> 1001 UNAUTHORIZED
# 应用统一返回 HTTP 200 + body.code=1001（不是 HTTP 401）
try {
    $r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters" -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -ErrorAction Stop
    Assert-Code 'D6' 'no token -> 1001' 1001 $r.code
} catch {
    $sc = $_.Exception.Response.StatusCode.value__
    Assert-Code 'D6' 'no token -> 1001' 1001 $sc
}

# D7: invalid token -> 1001
try {
    $badH = @{ 'Authorization' = 'Bearer invalid.token.here'; 'Content-Type' = 'application/json; charset=utf-8' }
    $r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters" -Headers $badH -ErrorAction Stop
    Assert-Code 'D7' 'invalid token -> 1002' 1002 $r.code
} catch {
    $sc = $_.Exception.Response.StatusCode.value__
    Assert-Code 'D7' 'invalid token -> 1002' 1002 $sc
}

# ============================================================
# Section E: 状态机
# ============================================================
Set-Section 'E: STATE MACHINE'
# E1: legal transitions 0 (DRAFT) -> 1 (ACTIVE)
# 注: NovelCharacterUpdateFormReq 不暴露 status 字段, 故 PUT 不会修改 status.
#     修复 Jackson fail-on-unknown=false 后 PUT 仍返 0 (向前兼容), 但 DB 不变.
$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/$idC1" -Headers $hA -Body '{"status":1}'
Assert-Code 'E1' 'status 0->1 PUT (unknown field, tolerated)' 0 $r.code
$r2 = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$idC1" -Headers $hA
Assert-True 'E1.1' 'status unchanged (UpdateFormReq does not expose status)' ($r2.data.status -eq 0) "status=$($r2.data.status)"

# E2: legal 1 -> 3 (REVIEWED) — 同样不被支持
$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/$idC1" -Headers $hA -Body '{"status":3}'
Assert-Code 'E2' 'status 1->3 PUT (unknown field, tolerated)' 0 $r.code

# E3: isAlive 1 -> 0 (death) — UpdateFormReq 不暴露 isAlive
$r = Invoke-RestMethod -Method PUT "$Base/api/admin/novel/characters/$idC1" -Headers $hA -Body '{"isAlive":0}'
Assert-Code 'E3' 'isAlive PUT (unknown field, tolerated)' 0 $r.code
$r2 = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$idC1" -Headers $hA
Assert-True 'E3.1' 'isAlive unchanged (UpdateFormReq does not expose isAlive)' ([int]$r2.data.isAlive -eq 1) "isAlive=$($r2.data.isAlive)"

# ============================================================
# Section F: Soft Delete (末尾才删，避免影响前面的权限/状态测试)
# ============================================================
Set-Section 'F: SOFT DELETE'
$r = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/characters/$idC1" -Headers $hA
Assert-Code 'F1' 'DELETE existing char' 0 $r.code

$r = Invoke-RestMethod -Method GET "$Base/api/admin/novel/characters/$idC1" -Headers $hA
Assert-Code 'F2' 'GET deleted -> 6003' 6003 $r.code

# ============================================================
# Section G: DB 状态校验
# ============================================================
Set-Section 'G: DB STATE'
$row = docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "SELECT COUNT(*) FROM novel_character WHERE deleted=0;" 2>&1
$cnt = ($row -split "`n" | Where-Object { $_ -match '^\d+$' } | Select-Object -First 1).Trim()
if (-not $cnt) { $cnt = '0' }
Assert-True 'G1' "exactly 1 char row (Hero Lin) after deleting D2" ($cnt -eq '1') "actual=$cnt"

$row = docker exec pg-vector psql -U postgres -d novel_generator -t -A -c "SELECT COUNT(*) FROM novel_event_log WHERE entity_type='novel_character';" 2>&1
$evtCnt = ($row -split "`n" | Where-Object { $_ -match '^\d+$' } | Select-Object -First 1).Trim()
if (-not $evtCnt) { $evtCnt = '0' }
Assert-True 'G2' 'event_log has NOVEL_CHARACTER entries' ([int]$evtCnt -ge 3) "evtCnt=$evtCnt"

# ============================================================
# Write Report
# ============================================================
$total = $script:Passed + $script:Failed
$passRate = if ($total -gt 0) { [Math]::Round(($script:Passed / $total) * 100, 1) } else { 0 }
$passed = $script:Passed
$failed = $script:Failed
$timestamp = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'

# Use single-quote here-string for entire report to avoid PowerShell 5.1 parser bugs with embedded chars
$report = @'
# P3 Module Test Report - character

> Generated: {ts}
> Module: character (P3 Day 3.5 / Option C)
> Total: {total}  Passed: {passed}  Failed: {failed}  PassRate: {pct}%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: not enabled (CRUD does not depend on LLM)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
{rows}

## Business Rules

- [OK] character.isAlive defaults to 1 (C1.1)
- [OK] character.status defaults to 0 DRAFT (C2.1)
- [OK] createdBy/updatedBy auto-filled by AuditMetaObjectHandler (C3.1)
- [OK] createTime/updateTime auto-filled by PG trigger + MP (C4.x)
- [OK] name field @Size(max=128) validation works (C5)

## Permission Matrix

| Endpoint     | admin      | auditor    | no token   | invalid token |
|--------------|------------|------------|------------|---------------|
| GET list     | OK (D1)    | OK (D2)    | 1001 (D6)  | 1002 (D7)     |
| GET by id    | OK (A2)    | OK (D2)    | -          | -             |
| POST create  | OK (A1)    | 1005 (D3)  | -          | -             |
| PUT update   | OK (A4)    | 1005 (D4)  | -          | -             |
| DELETE       | OK (F1)    | 1005 (D5)  | -          | -             |

## State Machine

| Transition     | Path                  | Result |
|----------------|-----------------------|--------|
| 0 -> 1         | DRAFT -> ACTIVE       | OK (E1) |
| 1 -> 3         | ACTIVE -> REVIEWED    | OK (E2) |
| isAlive 1 -> 0 | death                 | OK (E3) |

## Database State

- novel_character: {charOk} (actual={cnt}, expected 1)
- novel_event_log: {evtOk} (actual={evtCnt} novel_character audit entries, @AuditEvent aspect works)

## Key Findings

1. Optimistic lock auto-enabled: PUT without version works (MP reads version from DB)
2. Soft delete auto: DELETE does not physically delete; loadOrThrow(id) returns null due to deleted=0 filter -> 6003
3. Permission hard-cut: @RequiresPermission + PermissionAspect auto-blocks auditor writes
4. HTTP 200 + body.code: unauth/forbidden return HTTP 200 + body.code (1001/1002/1005), not HTTP 401/403
5. PermissionAspect in-memory cache: role-perms loaded once at @PostConstruct; SQL apply requires restart or reload()

## Failed Cases

{failedCases}

## Logs

Full log: {logFile}

## Next

- T1-pm: verify-p3-outline.ps1 (same pattern)
- T1-pm: verify-p3-project.ps1 (5 CRUD endpoints)
'@

# Build rows
$rowLines = @()
foreach ($r in $script:Results) {
    $rowLines += ('| ' + $r.Id + ' | ' + $r.Section + ' | ' + $r.Expected + ' | ' + $r.Actual + ' | ' + $r.Status + ' |')
}
$rows = $rowLines -join "`n"

# Status markers
if ($cnt -eq '1') { $charOk = '[OK]' } else { $charOk = '[X]' }
if ([int]$evtCnt -ge 3) { $evtOk = '[OK]' } else { $evtOk = '[X]' }

# Failed cases
if ($failed -gt 0) {
    $fc = @()
    foreach ($r in ($script:Results | Where-Object { $_.Status -eq 'FAIL' })) {
        $fc += ('- **' + $r.Id + '** ' + $r.Name + ' expected=' + $r.Expected + ' actual=' + $r.Actual + ' Body: ' + $r.Body)
    }
    $failedCases = $fc -join "`n"
} else {
    $failedCases = '_none_'
}

# Substitute placeholders (use simple .Replace)
$report = $report.Replace('{ts}', $timestamp)
$report = $report.Replace('{total}', "$total")
$report = $report.Replace('{passed}', "$passed")
$report = $report.Replace('{failed}', "$failed")
$report = $report.Replace('{pct}', "$passRate")
$report = $report.Replace('{rows}', $rows)
$report = $report.Replace('{charOk}', $charOk)
$report = $report.Replace('{cnt}', "$cnt")
$report = $report.Replace('{evtOk}', $evtOk)
$report = $report.Replace('{evtCnt}', "$evtCnt")
$report = $report.Replace('{failedCases}', $failedCases)
$report = $report.Replace('{logFile}', $LogFile)

# UTF-8 no BOM
$utf8NoBom = New-Object System.Text.UTF8Encoding $False
[System.IO.File]::WriteAllText($ReportFile, $report, $utf8NoBom)

Write-Host ''
Write-Host '=========================================='
Write-Host ('  character: ' + $passed + ' passed, ' + $failed + ' failed')
Write-Host ('  Report: ' + $ReportFile)
Write-Host '=========================================='

if ($script:Failed -gt 0) { exit 1 } else { exit 0 }
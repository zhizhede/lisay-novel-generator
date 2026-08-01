# verify-p3-export.ps1
# Day 3.5 模板（2026-08-02）— P3 成品导出 verify
# 修复：从 verify-export.ps1（2026-07-29，固定 projectId=2081796053283635201）修复为 P3 模板
# - 修复 fixture-driven：clean-reset → 创建最小 project + chapter → 修复多版本 → 导出验证
# - 修复 helper：Assert-Code / Assert-True / Assert-File
# - 修复路径：可配置 $ExportBaseDir（默认 ./out/exports/）
# Requires: Spring Boot running on :8080

[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$ExportBaseDir = 'out/exports',
    [switch]$SkipCleanReset = $false,
    [switch]$KeepReport = $false
)

$ErrorActionPreference = 'Stop'
$ModuleName = 'export'
$Script:ReportLines = @()
$Script:Pass = 0
$Script:Fail = 0
$Script:Skip = 0

# ------------------------------------------------------------
# helpers
# ------------------------------------------------------------
function Write-Section($title) {
    Write-Host ""
    Write-Host "=== $title ===" -ForegroundColor Cyan
    $Script:ReportLines += "## $title"
}

function Write-Case($name, $ok, $detail = '') {
    if ($ok) {
        Write-Host "  PASS $name $detail" -ForegroundColor Green
        $Script:Pass++; $Script:ReportLines += "- ✅ PASS $name $detail"
    } else {
        Write-Host "  FAIL $name $detail" -ForegroundColor Red
        $Script:Fail++; $Script:ReportLines += "- ❌ FAIL $name $detail"
    }
}

function Write-Skip($name, $reason) {
    Write-Host "  SKIP $name ($reason)" -ForegroundColor Yellow
    $Script:Skip++; $Script:ReportLines += "- ⚠️ SKIP $name — $reason"
}

function Assert-Code($resp, $expected, $name) {
    if ($null -eq $resp) { Write-Case $name $false "(null response)"; return $false }
    if ($resp.code -eq $expected) { Write-Case $name $true "code=$($resp.code)"; return $true }
    Write-Case $name $false "expected=$expected got=$($resp.code) msg=$($resp.message)"
    return $false
}

# Export endpoint returns raw text bytes (not Result<...> JSON) — use Invoke-WebRequest
function Call-Export($uri, $headers, $outFile) {
    try {
        $params = @{ Uri = $uri; Headers = $headers; TimeoutSec = 60; UseBasicParsing = $true; Method = 'GET' }
        Invoke-WebRequest @params -OutFile $outFile | Out-Null
        return $true
    } catch {
        Write-Warning "Call-Export threw: $_"
        return $false
    }
}

function Assert-True($cond, $name, $detail = '') {
    if ($cond) { Write-Case $name $true $detail; return $true }
    Write-Case $name $false $detail
    return $false
}

function Assert-File($path, $name, $minBytes = 1) {
    if (-not (Test-Path $path)) { Write-Case $name $false "missing: $path"; return $false }
    $size = (Get-Item $path).Length
    if ($size -lt $minBytes) { Write-Case $name $false "size=$size min=$minBytes ($path)"; return $false }
    Write-Case $name $true "path=$path size=$size"
    return $true
}

function Call-Api($method, $uri, $headers, $body = $null) {
    $params = @{ Method = $method; Uri = $uri; Headers = $headers; TimeoutSec = 120 }
    if ($body) { $params.Body = $body }
    try { return Invoke-RestMethod @params } catch { Write-Warning "Call-Api $method $uri threw: $_"; return $null }
}

function Get-Token($role) {
    $loginUri = if ($role -eq 'admin') { "$BaseUrl/api/admin/login" } else { "$BaseUrl/api/auth/login" }
    $body = if ($role -eq 'admin') { '{"username":"admin","password":"123456"}' } else { '{"username":"user","password":"123456"}' }
    $h = @{ 'Content-Type' = 'application/json; charset=utf-8' }
    $r = Call-Api POST $loginUri $h $body
    if (-not $r -or $r.code -ne 0) { throw "$role login failed: $($r.message)" }
    return $r.data.token
}

function Invoke-DbReset {
    Write-Host ">>> clean-reset-all-tables.sql ..."
    # always docker cp (volume mount not reliable)
    docker cp scripts/clean-reset-all-tables.sql pg-vector:/tmp/clean-reset-all-tables.sql 2>&1 | Out-Null
    docker exec pg-vector psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f /tmp/clean-reset-all-tables.sql 2>&1 | Out-Null
}

# ------------------------------------------------------------
# pre-flight
# ------------------------------------------------------------
Write-Host "=== [$ModuleName] verify-p3-$ModuleName ===" -ForegroundColor Cyan
$Script:ReportLines += "# verify-p3-$ModuleName report"
$Script:ReportLines += "- baseUrl: $BaseUrl"
$Script:ReportLines += "- exportBaseDir: $ExportBaseDir"
$Script:ReportLines += "- startTime: $(Get-Date -Format 'o')"

if (-not (Test-Path $ExportBaseDir)) { New-Item -ItemType Directory -Path $ExportBaseDir -Force | Out-Null }
if (-not $SkipCleanReset) { Invoke-DbReset }

$A = Get-Token 'admin'
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }

# ============================================================
# Section 1: fixture (project + chapter + version)
# ============================================================
Write-Section "Section 1: Fixture — project + chapter + version"
$projCode = "verify-export-$((Get-Date).ToString('HHmmss'))"
$projBody = '{"code":"' + $projCode + '","title":"verify-p3-export project","description":"export verify","genre":"fantasy","targetWordCount":50000}'
$projResp = Call-Api POST "$BaseUrl/api/admin/novel/projects" $hA $projBody
Assert-Code $projResp 0 'fixture.project'
$projId = if ($projResp -and $projResp.data) { $projResp.data } else { $null }
if (-not $projId) { throw "project fixture failed" }
Write-Host "  projectId=$projId"

# No REST endpoints for chapter/outline/chapter_outline → SQL fixtures (init-100-novel-tables.sql schema)
Write-Host "  inserting outline + chapter_outline + chapter + version via SQL fixture ..."

# Snowflake-style IDs (unique per fixture run) — MyBatis-Plus IdType.ASSIGN_ID style
$ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$outlineId = $ts * 1000 + 1
$chapterOutlineId = $ts * 1000 + 2
$chapterId = $ts * 1000 + 3
$versionId = $ts * 1000 + 4
Write-Host "  generated snowflake ids ts=$ts"

$fixtureSql = @"
DELETE FROM novel_chapter_version WHERE project_id=$projId;
DELETE FROM novel_chapter WHERE project_id=$projId;
DELETE FROM novel_outline WHERE project_id=$projId;
INSERT INTO novel_outline (id, project_id, title, status, version, deleted) VALUES ($outlineId, $projId, 'export-test-outline', 0, 0, 0);
INSERT INTO novel_chapter_outline (id, project_id, outline_id, chapter_no, title, status, version, deleted) VALUES ($chapterOutlineId, $projId, $outlineId, 1, 'export-test-chapter-outline', 0, 0, 0);
INSERT INTO novel_chapter_version (id, chapter_id, project_id, version_tag, content, word_count, model_code, status, version, deleted) VALUES ($versionId, $chapterId, $projId, 'v1', E'Para 1: export-test chapter opening.\n\nPara 2: special chars test !@#.\n\nPara 3: chapter 3 continues.', 56, 'mock-gpt', 4, 0, 0);
INSERT INTO novel_chapter (id, project_id, chapter_outline_id, chapter_no, title, current_version_id, current_version_tag, status, word_count, version, deleted) VALUES ($chapterId, $projId, $chapterOutlineId, 1, 'export-test-ch01', $versionId, 'v1', 4, 56, 0, 0);
"@
$fixtureSql | Out-File -FilePath 'scripts/.seed-export-fixture.sql' -Encoding UTF8
docker cp scripts/.seed-export-fixture.sql pg-vector:/tmp/seed-export-fixture.sql 2>&1 | Out-Null
$seedErr = (docker exec pg-vector psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f /tmp/seed-export-fixture.sql 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0) {
    Write-Host "  seed SQL error: $seedErr"
    throw "fixture SQL failed"
}
Write-Host "  outlineId=$outlineId chapterOutlineId=$chapterOutlineId chapterId=$chapterId versionId=$versionId"
Write-Case 'fixture.chapter' ([long]$chapterId -gt 0) "id=$chapterId"

$verCount = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM novel_chapter_version WHERE chapter_id=$chapterId AND deleted=0;").Trim()
Write-Case 'fixture.version_inserted' ($verCount -ge 1) "count=$verCount"

# ============================================================
# Section 2: list chapters
# ============================================================
Write-Section "Section 2: GET /api/admin/novel/projects/{id}/chapters"
$r = Call-Api GET "$BaseUrl/api/admin/novel/projects/$projId/chapters" $hA
Assert-Code $r 0 'list.chapters'
if ($r -and $r.data) {
    Write-Host "  chapters.Count=$($r.data.Count)"
    Assert-True ($r.data.Count -ge 1) 'list.count>=1' "count=$($r.data.Count)"
}

# ============================================================
# Section 3: export txt
# ============================================================
Write-Section "Section 3: GET /api/admin/novel/projects/{id}/export?format=txt"
# Export endpoint returns raw text bytes — write directly to local file
$txtOut = Join-Path $ExportBaseDir ("$projId.txt")
$ok = Call-Export "$BaseUrl/api/admin/novel/projects/$projId/export?format=txt" $hA $txtOut
Write-Case 'export.txt.downloaded' ($ok) 'downloaded'
Assert-File $txtOut 'export.txt.file' 50
if (Test-Path $txtOut) {
    $content = Get-Content -Raw -Path $txtOut
    Assert-True ($content.Length -gt 0) 'export.txt.nonempty' "len=$($content.Length)"
    Assert-True ($content -match 'export-test-ch01') 'export.txt.contains_chapter_title' 'contains chapter title'
}

# ============================================================
# Section 4: export md
# ============================================================
Write-Section "Section 4: GET /api/admin/novel/projects/{id}/export?format=md"
$mdOut = Join-Path $ExportBaseDir ("$projId.md")
$ok = Call-Export "$BaseUrl/api/admin/novel/projects/$projId/export?format=md" $hA $mdOut
Write-Case 'export.md.downloaded' ($ok) 'downloaded'
Assert-File $mdOut 'export.md.file' 50
if (Test-Path $mdOut) {
    $content = Get-Content -Raw -Path $mdOut
    Assert-True ($content -match '^#') 'export.md.has_heading' 'first-line starts with #'
    Assert-True ($content -match 'export-test-ch01') 'export.md.contains_chapter_title' 'contains chapter title'
}

# ============================================================
# Section 5: DB snapshot
# ============================================================
Write-Section "DB snapshot"
$chapterCount = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM novel_chapter WHERE deleted=0;").Trim()
$versionCount = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM novel_chapter_version WHERE deleted=0;").Trim()
$projectCount = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM novel_project WHERE deleted=0;").Trim()
Write-Host "  novel_project:           $projectCount"
Write-Host "  novel_chapter:           $chapterCount"
Write-Host "  novel_chapter_version:   $versionCount"

$Script:ReportLines += "## DB snapshot"
$Script:ReportLines += "- novel_project: $projectCount"
$Script:ReportLines += "- novel_chapter: $chapterCount"
$Script:ReportLines += "- novel_chapter_version: $versionCount"

# ============================================================
# Final report
# ============================================================
Write-Host ""
Write-Host "=== verify-p3-$ModuleName summary ===" -ForegroundColor Cyan
Write-Host "  PASS: $($Script:Pass)  FAIL: $($Script:Fail)  SKIP: $($Script:Skip)"
$Script:ReportLines += "## summary"
$Script:ReportLines += "- PASS=$($Script:Pass) FAIL=$($Script:Fail) SKIP=$($Script:Skip)"

if (-not $KeepReport) {
    $reportDir = 'scripts/reports'
    if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Path $reportDir | Out-Null }
    $ts = Get-Date -Format 'yyyyMMdd-HHmmss'
    $reportPath = "$reportDir/.verify-p3-$ModuleName-$ts.md"
    $Script:ReportLines | Out-File -FilePath $reportPath -Encoding UTF8
    Write-Host "  report: $reportPath"
}

if ($Script:Fail -gt 0) { exit 1 } else { exit 0 }
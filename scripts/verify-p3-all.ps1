# ============================================================
#  verify-p3-all.ps1
#  P3 全链路回归测试 - 总调度脚本（grilling 决策 1-B）
#
#  用法：
#    powershell -NoProfile -ExecutionPolicy Bypass -File scripts/verify-p3-all.ps1
#    powershell -NoProfile -ExecutionPolicy Bypass -File scripts/verify-p3-all.ps1 -Module project
#
#  输出：
#    scripts/reports/verify-p3-{module}.md    每个模块的报告
#    scripts/reports/verify-p3-summary.md    总览（最后生成）
#    scripts/reports/.verify-p3-{module}.out 每个模块的执行日志
#
#  流程：
#    0. 环境检查（DB + admin login）
#    1. clean-reset-all-tables.sql
#    2. 跑 9 个模块（每个模块脚本独立 verify + 写报告）
#    3. 汇总生成 summary.md
# ============================================================

param(
    [string]$Module = "all",  # all | project | worldview | character | outline | chapter-outline | chapter | workflow | export | llm
    [switch]$SkipReset = $false,
    [switch]$KeepReport = $false
)

$ErrorActionPreference = 'Continue'
$ProjectRoot = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator'
$ScriptsDir = "$ProjectRoot/scripts"
$ReportsDir = "$ScriptsDir/reports"
$SqlFile = "$ScriptsDir/clean-reset-all-tables.sql"
$LogFile = "$ScriptsDir/reports/.verify-p3-all.out"

# ============================================================
# 工具函数
# ============================================================
function Write-Banner {
    param([string]$Title)
    $line = '=' * 70
    Write-Host ""
    Write-Host $line -ForegroundColor Cyan
    Write-Host "  $Title" -ForegroundColor Cyan
    Write-Host $line -ForegroundColor Cyan
    Write-Host ""
}

function Test-DbReachable {
    $r = docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT 1" 2>&1
    return ($LASTEXITCODE -eq 0)
}

function Test-AdminLogin {
    try {
        $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/login' `
            -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } `
            -Body '{"username":"admin","password":"123456"}' -TimeoutSec 5
        return ($r.code -eq 0 -and $r.data.token)
    } catch {
        return $false
    }
}

function Invoke-ModuleTest {
    param([string]$ModuleName)
    Write-Banner "MODULE: $ModuleName"
    $moduleScript = "$ScriptsDir/verify-p3-$ModuleName.ps1"
    if (-not (Test-Path $moduleScript)) {
        Write-Host "[SKIP] $ModuleName - script not found: $moduleScript" -ForegroundColor Yellow
        return @{ Module = $ModuleName; Status = "skipped"; Duration = 0 }
    }
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    try {
        # 修真 P3 Day 4 #4：docker psql 的 NOTICE（clean-reset OK）被 PowerShell 当作 NativeCommandError
        # 但实际 $LASTEXITCODE = 0（脚本成功）。用 $ErrorActionPreference = 'Continue' 抑制。
        # 修真 P3 Day 4 #5：每个子脚本支持的 -Skip* 标志不同，按 module 传参
        $moduleSkipFlags = switch ($ModuleName) {
            'export'    { '-SkipCleanReset' }
            'workflow'  { '-SkipCleanReset' }
            'llm'       { '-SkipSeed' }
            default     { '' }
        }
        $savedPref = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
        & powershell -NoProfile -ExecutionPolicy Bypass -File $moduleScript $moduleSkipFlags 2>&1 | Out-File -FilePath "$ReportsDir/.verify-p3-$ModuleName.out" -Encoding utf8
        $ErrorActionPreference = $savedPref
        $sw.Stop()
        $exitCode = $LASTEXITCODE
        $status = if ($exitCode -eq 0) { "passed" } else { "failed" }
        Write-Host "[$status] $ModuleName in $($sw.ElapsedMilliseconds)ms" -ForegroundColor $(if ($status -eq "passed") { "Green" } else { "Red" })
        return @{ Module = $ModuleName; Status = $status; Duration = $sw.ElapsedMilliseconds; ExitCode = $exitCode }
    } catch {
        $sw.Stop()
        Write-Host "[error] $ModuleName - $($_.Exception.Message)" -ForegroundColor Red
        return @{ Module = $ModuleName; Status = "error"; Duration = $sw.ElapsedMilliseconds; Error = $_.Exception.Message }
    }
}

# ============================================================
# 初始化
# ============================================================
if (-not (Test-Path $ReportsDir)) { New-Item -ItemType Directory -Path $ReportsDir -Force | Out-Null }

"" | Set-Content -Path $LogFile -Encoding utf8
$global:Results = @()

Write-Banner "P3 FULL-STACK REGRESSION TEST (grilling decision 1-B)"
Write-Host "Module: $Module"
Write-Host "Start: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
Write-Host ""

# ============================================================
# Step 0: 环境检查
# ============================================================
Write-Banner "STEP 0: ENVIRONMENT CHECK"
if (-not (Test-DbReachable)) {
    Write-Host "[FAIL] DB not reachable (pg-vector)" -ForegroundColor Red
    exit 1
}
Write-Host "[OK] DB reachable"
if (-not (Test-AdminLogin)) {
    Write-Host "[FAIL] admin login failed - check if app is running" -ForegroundColor Red
    exit 1
}
Write-Host "[OK] admin login OK"

# ============================================================
# Step 1: clean-reset
# ============================================================
if (-not $SkipReset) {
    Write-Banner "STEP 1: CLEAN-RESET (grilling decision 4-A)"
    cat $SqlFile | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Out-File -Append -FilePath $LogFile -Encoding utf8
    Write-Host "[OK] clean-reset done"
} else {
    Write-Host "[SKIP] clean-reset (SkipReset flag set)"
}

# ============================================================
# Step 2+: 跑模块
# ============================================================
$Modules = @()
if ($Module -eq "all") {
    $Modules = @("project", "worldview", "character", "material", "outline", "chapter-outline", "chapter", "workflow", "export", "llm")
} else {
    $Modules = @($Module)
}

foreach ($m in $Modules) {
    $result = Invoke-ModuleTest -ModuleName $m
    $global:Results += $result
}

# ============================================================
# Final: 汇总
# ============================================================
Write-Banner "SUMMARY"
$passed = ($global:Results | Where-Object { $_.Status -eq "passed" }).Count
$failed = ($global:Results | Where-Object { $_.Status -eq "failed" }).Count
$errored = ($global:Results | Where-Object { $_.Status -eq "error" }).Count
$skipped = ($global:Results | Where-Object { $_.Status -eq "skipped" }).Count
Write-Host "Total: $($global:Results.Count)"
Write-Host "  Passed:  $passed" -ForegroundColor Green
Write-Host "  Failed:  $failed" -ForegroundColor $(if ($failed -gt 0) { "Red" } else { "Gray" })
Write-Host "  Error:   $errored" -ForegroundColor $(if ($errored -gt 0) { "Red" } else { "Gray" })
Write-Host "  Skipped: $skipped" -ForegroundColor Yellow
Write-Host ""
Write-Host "Reports: $ReportsDir"

# ============================================================
# Final: 修复 summary report（修复 2026-08-02）
# ============================================================
$summaryLines = @()
$summaryLines += "# verify-p3-all summary report"
$summaryLines += "- startTime: $(Get-Date -Format 'o')"
$summaryLines += "- moduleRequested: $Module"
$summaryLines += ""
$summaryLines += "## results"
$summaryLines += "| Module | Status | Duration(ms) | ExitCode | Error |"
$summaryLines += "|---|---|---|---|---|"
foreach ($r in $global:Results) {
    $err = if ($r.Error) { $r.Error } else { '' }
    $summaryLines += "| $($r.Module) | $($r.Status) | $($r.Duration) | $($r.ExitCode) | $err |"
}
$summaryLines += ""
$summaryLines += "## totals"
$summaryLines += "- total: $($global:Results.Count)"
$summaryLines += "- passed: $passed"
$summaryLines += "- failed: $failed"
$summaryLines += "- error: $error"
$summaryLines += "- skipped: $skipped"
$summaryLines += ""
$summaryLines += "## per-module reports"
$summaryLines += "- scripts/reports/.verify-p3-{module}.out (执行日志)"
$summaryLines += "- scripts/reports/.verify-p3-{module}-{timestamp}.md (用例报告)"
$summaryLines += ""
$summaryPath = "$ReportsDir/verify-p3-summary.md"
$summaryLines | Out-File -FilePath $summaryPath -Encoding utf8
Write-Host "Summary: $summaryPath" -ForegroundColor Cyan

if ($failed -gt 0 -or $errored -gt 0) {
    exit 1
}
exit 0
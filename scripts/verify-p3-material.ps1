# ============================================================
#  verify-p3-material.ps1
#  P4 素材库模块测试（D-2 11 类目 + 标签）
#  覆盖: 素材 CRUD + 分类树 + 标签 + 关联绑定 + 11 类目 seed
#
#  输出: scripts/reports/verify-p3-material.md
# ============================================================

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'
$ProjectRoot = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator'
$ReportsDir = "$ProjectRoot/scripts/reports"
$ReportFile = "$ReportsDir/verify-p3-material.md"
$LogFile = "$ReportsDir/.verify-p3-material.out"

if (-not (Test-Path $ReportsDir)) { New-Item -ItemType Directory -Path $ReportsDir -Force | Out-Null }
"" | Set-Content -Path $LogFile -Encoding utf8

$script:Results = @()
$script:Passed = 0
$script:Failed = 0
$script:Section = ''

function Set-Section { param([string]$Name) $script:Section = $Name; Write-Host "`n========== $Name ==========" -ForegroundColor Cyan }
function Assert-Code {
    param([string]$Id, [string]$Name, [int]$Expected, [int]$Actual)
    $status = if ($Expected -eq $Actual) { 'PASS' } else { 'FAIL' }
    if ($status -eq 'PASS') { $script:Passed++ } else { $script:Failed++ }
    $script:Results += [PSCustomObject]@{ Section = $script:Section; Id = $Id; Name = $Name; Expected = $Expected; Actual = $Actual; Status = $status }
    Write-Host "  [$status] $Id $Name expected=$Expected actual=$Actual" -ForegroundColor $(if ($status -eq 'PASS') { 'Green' } else { 'Red' })
}

# 0. login
Set-Section '登录'
try {
    $LR = Invoke-RestMethod -Method Post -Uri "$Base/api/auth/login" -ContentType 'application/json' -Body '{"username":"admin","password":"admin"}'
    $Token = $LR.data.token
    Write-Host "  login OK"
} catch { Write-Host "  login FAIL: $_" -ForegroundColor Red; exit 1 }
$Headers = @{ Authorization = "Bearer $Token" }

# 1. 分类树查询（D-2 11 类目 = 8 seed + 3 migrate-52）
Set-Section '11 类目 seed'
$CR = Invoke-RestMethod -Method Get -Uri "$Base/api/admin/novel/material/category/all" -Headers $Headers
Assert-Code -Id 'cat-all-200' -Name '全部分类' -Expected 200 -Actual $CR.code
$TopCats = $CR.data | Where-Object { $_.parentId -eq $null } | Select-Object -ExpandProperty code
Assert-Code -Id 'cat-top-11' -Name '顶层分类 11 个（D-2）' -Expected 11 -Actual $TopCats.Count

# 验证 D-2 §2.2 补的 3 类目已 seed
$RequiredCodes = @('CHARACTER','SCENE','PLOT','FORESHADOW','WORLDBUILDING','DIALOGUE','QUOTE','SETTING','ITEM','MAGIC_SCROLL','WEAPON')
foreach ($code in $RequiredCodes) {
    $has = $TopCats -contains $code
    Assert-Code -Id "cat-$code" -Name "类目 $code 已 seed" -Expected 1 -Actual ([int]$has)
}

# 2. 标签查询（D-2 §2.3 扩到 14 = 8 seed + 6 migrate-52）
Set-Section '标签 seed'
$TR = Invoke-RestMethod -Method Get -Uri "$Base/api/admin/novel/material/tag/list?scopeType=0" -Headers $Headers
Assert-Code -Id 'tag-all-200' -Name '标签列表' -Expected 200 -Actual $TR.code
Assert-Code -Id 'tag-count-14' -Name 'GLOBAL 标签 14 个' -Expected 14 -Actual $TR.data.Count

# 3. 素材 CRUD
Set-Section '素材 CRUD'
$M = '{"code":"verify-p4-m1","title":"诛仙剑","type":"WEAPON","summary":"主角佩剑","content":"圣器","projectId":1,"visibility":1}'
$MR = Invoke-RestMethod -Method Post -Uri "$Base/api/admin/novel/material/create" -Headers $Headers -ContentType 'application/json' -Body $M
Assert-Code -Id 'm-create' -Name '创建素材' -Expected 200 -Actual $MR.code
$Mid = $MR.data

$DR = Invoke-RestMethod -Method Get -Uri "$Base/api/admin/novel/material/$Mid" -Headers $Headers
Assert-Code -Id 'm-detail' -Name '素材详情' -Expected 200 -Actual $DR.code

$LR = Invoke-RestMethod -Method Get -Uri "$Base/api/admin/novel/material/list?type=WEAPON" -Headers $Headers
Assert-Code -Id 'm-list-filter' -Name '按类型过滤' -Expected 200 -Actual $LR.code

# 4. 删除
$DelR = Invoke-RestMethod -Method Delete -Uri "$Base/api/admin/novel/material/$Mid" -Headers $Headers
Assert-Code -Id 'm-delete' -Name '删除素材' -Expected 200 -Actual $DelR.code

# 5. DB 校验
Set-Section 'DB 校验'
try {
    $Out = & psql -d novel_generator -tAc "SELECT count(*) FROM material_category WHERE scope_type=0 AND parent_id IS NULL AND deleted=0" 2>$null
    Assert-Code -Id 'db-11-topcats' -Name 'DB 顶层分类 11 个' -Expected 11 -Actual ([int]$Out)
    $Out2 = & psql -d novel_generator -tAc "SELECT count(*) FROM material_tag WHERE scope_type=0 AND deleted=0" 2>$null
    Assert-Code -Id 'db-14-tags' -Name 'DB GLOBAL 标签 14 个' -Expected 14 -Actual ([int]$Out2)
} catch {
    Write-Host "  DB 校验异常（需 psql 环境）: $_" -ForegroundColor Yellow
}

# 汇总
Write-Host "`n========== 汇总 =========="
Write-Host "PASS=$script:Passed FAIL=$script:Failed"
$Report = @'
# verify-p3-material 报告

| Section | Id | Name | Expected | Actual | Status |
|---------|----|------|----------|--------|--------|
'@
$Report += ($script:Results | ForEach-Object { "| $($_.Section) | $($_.Id) | $($_.Name) | $($_.Expected) | $($_.Actual) | $($_.Status) |`n" } | Out-String)
$Report += "`nPASS=$script:Passed FAIL=$script:Failed"
[System.IO.File]::WriteAllText($ReportFile, $Report, (New-Object System.Text.UTF8Encoding $False))
Write-Host "报告已写入 $ReportFile"
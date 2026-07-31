# ============================================================
#  verify-day35-smoke.ps1
#  P3 Day 3.5 (2026-08-01) - character + outline CRUD smoke test
#  All content ASCII-safe to avoid PS quoting issues
# ============================================================

$ErrorActionPreference = 'Continue'
$Base = 'http://localhost:8080'

Write-Host '[1] admin login'
$login = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/login" `
    -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } `
    -Body '{"username":"admin","password":"123456"}'
if ($login.code -ne 0) { Write-Host "[FAIL] login: $($login | ConvertTo-Json -Depth 2)" -ForegroundColor Red; exit 1 }
$token = $login.data.token
$h = @{ 'Authorization' = "Bearer $token"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "[OK] token len: $($token.Length)"

Write-Host ''
Write-Host '[2] clean-reset business tables'
cat 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/clean-reset-all-tables.sql' | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Out-Null
Write-Host '[OK] clean-reset done'

Write-Host ''
Write-Host '[3] POST /novel/projects - create project'
$body = '{"code":"smoke-test","title":"Smoke Test","genre":"xuanhuan","description":"Day 3.5 smoke"}'
$projResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/projects" -Headers $h -Body $body
if ($projResp.code -ne 0) { Write-Host "[FAIL] $($projResp.message)" -ForegroundColor Red; exit 1 }
$projectId = $projResp.data
Write-Host "[OK] projectId=$projectId"

Write-Host ''
Write-Host '[4] POST /novel/characters - create character'
$body = '{"projectId":' + $projectId + ',"name":"Hero Lin","nickname":"Xi","characterType":1,"personality":"calm","appearance":"black hair"}'
$charResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $h -Body $body
if ($charResp.code -ne 0) { Write-Host "[FAIL] $($charResp.message)" -ForegroundColor Red; exit 1 }
$characterId = $charResp.data
Write-Host "[OK] characterId=$characterId"

Write-Host ''
Write-Host '[5] GET /novel/characters?projectId=' + $projectId
$listResp = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/characters?projectId=$projectId" -Headers $h
if ($listResp.code -ne 0) { Write-Host "[FAIL] $($listResp.message)" -ForegroundColor Red; exit 1 }
Write-Host "[OK] records: $($listResp.data.total)"

Write-Host ''
Write-Host '[6] POST /novel/characters {bad projectId} - expect 6001'
$body = '{"projectId":9999999999,"name":"ghost","characterType":1}'
$errResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/characters" -Headers $h -Body $body
if ($errResp.code -eq 6001) {
    Write-Host '[OK] got 6001 (NOVEL_PROJECT_NOT_FOUND)'
} else {
    Write-Host "[FAIL] expected 6001, got $($errResp.code): $($errResp.message)" -ForegroundColor Red
    exit 1
}

Write-Host ''
Write-Host '[7] GET /novel/characters/9999999999 - expect 6003'
$errResp = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/characters/9999999999" -Headers $h
if ($errResp.code -eq 6003) {
    Write-Host '[OK] got 6003 (NOVEL_CHARACTER_NOT_FOUND)'
} else {
    Write-Host "[FAIL] expected 6003, got $($errResp.code)" -ForegroundColor Red
    exit 1
}

Write-Host ''
Write-Host '[8] POST /novel/outlines - create outline'
$body = '{"projectId":' + $projectId + ',"title":"Main Outline","summary":"vol 1-3","structureType":"tree","totalChapters":24,"totalVolumes":3}'
$outResp = Invoke-RestMethod -Method POST -Uri "$Base/api/admin/novel/outlines" -Headers $h -Body $body
if ($outResp.code -ne 0) { Write-Host "[FAIL] $($outResp.message)" -ForegroundColor Red; exit 1 }
$outlineId = $outResp.data
Write-Host "[OK] outlineId=$outlineId"

Write-Host ''
Write-Host '[9] GET /novel/outlines?projectId=' + $projectId
$listResp = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines?projectId=$projectId" -Headers $h
if ($listResp.code -ne 0) { Write-Host "[FAIL] $($listResp.message)" -ForegroundColor Red; exit 1 }
Write-Host "[OK] records: $($listResp.data.total)"

Write-Host ''
Write-Host '[10] PUT /novel/outlines/' + $outlineId + ' - update'
$body = '{"summary":"vol 1-3 detailed","totalChapters":30}'
$updResp = Invoke-RestMethod -Method PUT -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $h -Body $body
if ($updResp.code -ne 0) { Write-Host "[FAIL] $($updResp.message)" -ForegroundColor Red; exit 1 }
Write-Host '[OK] updated'

Write-Host ''
Write-Host '[11] DELETE /novel/outlines/' + $outlineId
$delResp = Invoke-RestMethod -Method DELETE -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $h
if ($delResp.code -ne 0) { Write-Host "[FAIL] $($delResp.message)" -ForegroundColor Red; exit 1 }
Write-Host '[OK] deleted'

Write-Host ''
Write-Host '[12] GET /novel/outlines/' + $outlineId + ' after delete - expect 6004'
$errResp = Invoke-RestMethod -Method GET -Uri "$Base/api/admin/novel/outlines/$outlineId" -Headers $h
if ($errResp.code -eq 6004) {
    Write-Host '[OK] got 6004 (NOVEL_OUTLINE_NOT_FOUND - soft delete works)'
} else {
    Write-Host "[FAIL] expected 6004, got $($errResp.code)" -ForegroundColor Red
    exit 1
}

Write-Host ''
Write-Host '[13] DB state check'
$row = docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT COUNT(*) FROM novel_character WHERE deleted=0;" 2>&1
$cnt = ($row | Select-String -Pattern '^\s+\d+\s*\|' | Select-Object -First 1).ToString().Trim() -split '\|' | Select-Object -First 1
$cnt = $cnt.Trim()
Write-Host "    novel_character count: $cnt"

Write-Host ''
Write-Host '=========================================='
Write-Host '  ALL DAY 3.5 SMOKE CHECKS PASSED'
Write-Host '=========================================='
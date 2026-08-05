# verify-p3-worldview.ps1
$ErrorActionPreference = 'Continue'
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$ReportDir = Join-Path $ScriptDir 'reports'
$ReportPath = Join-Path $ReportDir 'verify-p3-worldview.md'
if (-not (Test-Path $ReportDir)) { New-Item -ItemType Directory -Path $ReportDir -Force | Out-Null }
$DbName = 'novel_generator'
$DbUser = 'postgres'
$Container = 'pg-vector'
function Run-Psql([string]$Sql) {
    $tmpf = [System.IO.Path]::GetTempFileName()
    $outf = "$tmpf.out"
    $errf = "$tmpf.err"
    [System.IO.File]::WriteAllText($tmpf, $Sql, [System.Text.UTF8Encoding]::new($false))
    $args = @('exec','-i',$Container,'psql','-U',$DbUser,'-d',$DbName,'-f', $tmpf, '-tA')
    $proc = Start-Process -FilePath 'docker' -ArgumentList $args -NoNewWindow -PassThru -Wait -RedirectStandardOutput $outf -RedirectStandardError $errf
    $out = (Get-Content $outf -Raw -Encoding utf8).Trim()
    $err = (Get-Content $errf -Raw -Encoding utf8).Trim()
    Remove-Item $tmpf, $outf, $errf -ErrorAction SilentlyContinue
    return @{ Out = $out; Err = $err; Code = $proc.ExitCode }
}

$results = New-Object System.Collections.Generic.List[object]
function Add-Result([string]$Name, [bool]$Pass, [string]$Detail) {
    $results.Add([pscustomobject]@{ Name = $Name; Pass = $Pass; Detail = $Detail }) | Out-Null
    $tag = if ($Pass) { '[PASS]' } else { '[FAIL]' }
    Write-Host ("$tag $Name :: $Detail")
}

Write-Host '=== verify-p3-worldview start ==='
$tables = @('novel_worldbuilding','novel_world_time','novel_world_location','novel_world_rules','novel_world_organizations','novel_world_power_system','novel_world_races','novel_world_artifacts')

Write-Host '[Step 1] Table existence'
foreach ($t in $tables) {
    $r = Run-Psql "SELECT to_regclass('public.$t');"
    $pass = ($r.Out -match '^[^0].+') -and $r.Code -eq 0
    Add-Result ("table_exists_$t") $pass ("regclass=" + $r.Out)
}

Write-Host '[Step 2] BaseAuditEntity 6 cols + version'
$baseCols = @('create_time','update_time','deleted','created_by','updated_by','version')
foreach ($t in $tables) {
    $colSql = "SELECT string_agg(column_name, ',' ORDER BY column_name) FROM information_schema.columns WHERE table_schema='public' AND table_name='$t';"
    $r = Run-Psql $colSql
    $present = @()
    foreach ($c in $baseCols) { if ($r.Out -match ("(?<=,|^)$c(?=,|$)")) { $present += $c } }
    $missing = $baseCols | Where-Object { $_ -notin $present }
    $pass = ($missing.Count -eq 0)
    Add-Result ("base_cols_$t") $pass ("present=$($present -join ','); missing=$($missing -join ',')")
}

Write-Host '[Step 3] partial unique index'
$r = Run-Psql "SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='uk_novel_worldbuilding_project_version';"
$pass = $r.Out -match 'WHERE (deleted = 0)'
Add-Result 'partial_unique_worldbuilding' $pass ($r.Out.Substring(0, [Math]::Min(150, $r.Out.Length)))

Write-Host '[Step 4] GIN indexes'
$ginExpect = @('idx_novel_world_power_tier_gin','idx_novel_world_races_traits_gin','idx_novel_world_time_key_events_gin')
foreach ($name in $ginExpect) {
    $r = Run-Psql "SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='$name';"
    $pass = $r.Out -match 'USING gin'
    Add-Result ("gin_$name") $pass ($r.Out.Substring(0, [Math]::Min(120, $r.Out.Length)))
}

Write-Host '[Step 5] Triggers'
$trgSql = "SELECT event_object_table || chr(124) || trigger_name || chr(124) || event_manipulation FROM information_schema.triggers WHERE event_object_schema='public' AND event_object_table LIKE 'novel_world%' ORDER BY event_object_table, trigger_name;"
$r = Run-Psql $trgSql
$lines = ($r.Out -split "`n") | Where-Object { $_.Trim().Length -gt 0 }
$trgCount = $lines.Count
Add-Result 'worldview_triggers_count' ($trgCount -ge 16) ("found=$trgCount triggers")
foreach ($t in $tables) {
    $tCount = ($lines | Where-Object { $_ -match ("^$t" + [regex]::Escape('|')) }).Count
    Add-Result ("trigger_$t") ($tCount -ge 2) ("update/delete triggers=$tCount")
}

Write-Host '[Step 6] CRUD'
Run-Psql "DELETE FROM novel_world_time WHERE id IN (2083000000000000201, 2083000000000000299);" | Out-Null
Run-Psql "DELETE FROM novel_worldbuilding WHERE id IN (2083000000000000200, 2083000000000000299);" | Out-Null

$insWb = "INSERT INTO novel_worldbuilding (id, project_id, summary, version_tag, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000200, 1, 'verify-p3-worldview test world', 'verify-v1', 1, NOW(), NOW(), 1, 1, 0, 0) ON CONFLICT (id) DO UPDATE SET summary = EXCLUDED.summary, update_time = NOW();"
$r = Run-Psql $insWb
Add-Result 'insert_worldbuilding' ($r.Code -eq 0) ("err=$($r.Err.Substring(0, [Math]::Min(120, $r.Err.Length)))")

$insTime = 'INSERT INTO novel_world_time (id, project_id, worldbuilding_id, era_name, start_year, end_year, key_events, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000201, 1, 2083000000000000200, ''AncientEra'', ''1000BC'', ''500BC'', ''{"key":"value"}''::jsonb, 1, NOW(), NOW(), 1, 1, 0, 0) ON CONFLICT (id) DO UPDATE SET era_name = EXCLUDED.era_name;'
$r = Run-Psql $insTime
Add-Result 'insert_world_time' ($r.Code -eq 0) ("err=$($r.Err.Substring(0, [Math]::Min(120, $r.Err.Length)))")

$r = Run-Psql "SELECT COUNT(*) FROM novel_world_time WHERE id = 2083000000000000201 AND deleted = 0;"
$pass = ($r.Out.Trim() -eq '1')
Add-Result 'select_world_time' $pass ("count=$($r.Out.Trim())")

$oldT = Run-Psql "SELECT extract(epoch FROM update_time)::bigint FROM novel_world_time WHERE id=2083000000000000201;"
Start-Sleep -Seconds 1
Run-Psql "UPDATE novel_world_time SET status = 2 WHERE id = 2083000000000000201;" | Out-Null
$newT = Run-Psql "SELECT extract(epoch FROM update_time)::bigint FROM novel_world_time WHERE id=2083000000000000201;"
$pass = ([int64]$newT.Out.Trim() -gt [int64]$oldT.Out.Trim())
Add-Result 'update_trigger_works' $pass ("old=$($oldT.Out.Trim()) new=$($newT.Out.Trim())")

Run-Psql "UPDATE novel_world_time SET deleted = 1 WHERE id = 2083000000000000201;" | Out-Null
$r = Run-Psql "SELECT COUNT(*) FROM novel_world_time WHERE id = 2083000000000000201 AND deleted = 0;"
$pass = ($r.Out.Trim() -eq '0')
Add-Result 'soft_delete_filter' $pass ("count(deleted=0)=$($r.Out.Trim())")

Write-Host '[Step 7] uk_worldbuilding blocks duplicate'
$dupSql = "INSERT INTO novel_worldbuilding (id, project_id, summary, version_tag, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000299, 1, 'duplicate', 'verify-v1', 1, NOW(), NOW(), 1, 1, 0, 0);"
$r = Run-Psql $dupSql
$pass = ($r.Err -match 'duplicate key|unique constraint')
Add-Result 'uk_blocks_duplicate' $pass ("err=$($r.Err.Substring(0, [Math]::Min(120, $r.Err.Length)))")

Run-Psql "DELETE FROM novel_world_time WHERE id IN (2083000000000000201, 2083000000000000299);" | Out-Null
Run-Psql "DELETE FROM novel_worldbuilding WHERE id IN (2083000000000000200, 2083000000000000299);" | Out-Null

$passN = ($results | Where-Object { $_.Pass }).Count
$failN = ($results | Where-Object { -not $_.Pass }).Count
$total = $results.Count

$md = New-Object System.Collections.Generic.List[string]
$md.Add('# verify-p3-worldview Report') | Out-Null
$md.Add('') | Out-Null
$md.Add("- Run time: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')") | Out-Null
$md.Add("- Total: $total | PASS: $passN | FAIL: $failN") | Out-Null
$md.Add('') | Out-Null
$md.Add('| # | Step | Result | Detail |') | Out-Null
$md.Add('|---|------|--------|--------|') | Out-Null
$i = 0
foreach ($r in $results) {
    $i++
    $tag = if ($r.Pass) { 'PASS' } else { 'FAIL' }
    $det = $r.Detail -replace '\|', '|' -replace "`n", ' '
    $md.Add("| $i | $($r.Name) | $tag | $det |") | Out-Null
}
$md.Add('') | Out-Null
$md.Add('## Summary') | Out-Null
$md.Add('') | Out-Null
if ($failN -eq 0) { $md.Add('All checks passed.') | Out-Null } else { $md.Add("**$failN checks failed.**") | Out-Null }
[System.IO.File]::WriteAllLines($ReportPath, $md, [System.Text.UTF8Encoding]::new($false))

Write-Host "=== verify-p3-worldview done ==="
Write-Host ("PASS=$passN FAIL=$failN TOTAL=$total")
Write-Host ("Report: $ReportPath")
exit $failN

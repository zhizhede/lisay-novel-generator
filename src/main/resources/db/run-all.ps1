<#
.SYNOPSIS
    Reset public schema and run all 12 SQL scripts via docker exec psql.

.DESCRIPTION
    Bypasses Windows psql.exe gap by using psql inside the running PG container.
    Pre-condition: docker container named pg-vector (pgvector/pgvector:pg16)
                   running with port 5432->5432.

    Usage:
        .\run-all.ps1                  default: fail-fast
        .\run-all.ps1 -ContinueOnError all 16, print summary at end

    Steps:
        1. DROP SCHEMA public CASCADE + CREATE SCHEMA public (clean reset)
        2. init-10/20/30/40/60/70/71/82/83/80/81/90/95 (12 init scripts) in order
        3. seed-10/20 (2 seed scripts) in order
        4. migrate-10 (1 migrate script)

    Log: db/run-all-YYYYMMDD-HHMMSS.log
#>

[CmdletBinding()]
param([switch]$ContinueOnError)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$PSDefaultParameterValues[('O'+'ut-File:Encoding')] = 'utf8'
$ErrorActionPreference = 'Continue'

$DB_DIR     = Split-Path -Parent $MyInvocation.MyCommand.Path
$TS         = Get-Date -Format 'yyyyMMdd-HHMMss'
$LOG        = Join-Path $DB_DIR ('run-all-' + $TS + '.log')
$CONTAINER  = 'pg-vector'
$DB_NAME    = if ($env:DB_NAME) { $env:DB_NAME } else { 'novel_generator' }
$DB_USER    = if ($env:DB_USER) { $env:DB_USER } else { 'postgres' }

# 12 scripts in dependency order (K3 layout: init/, seed/, migrate/ subdirs)
$FILES = @(
    'init/init-10-extensions.sql',
    'init/init-20-sys-tables.sql',
    'init/init-30-sys-dict.sql',
    'init/init-40-sys-bindings.sql',
    'init/init-60-ai-meta-tables.sql',
    'init/init-70-ai-config-tables.sql',
    'init/init-71-ai-user-scope.sql',
    'init/init-82-add-permission-description.sql',
    'init/init-83-add-ai-model-remark.sql',
    'init/init-80-ai-permissions.sql',
    'init/init-81-client-ai-config-permissions.sql',
    'init/init-90-ai-skill-seed.sql',
    'init/init-95-ai-triggers.sql',
    'init/init-100-novel-tables.sql',
    'init/init-105-novel-triggers.sql',
    'init/init-110-novel-permissions.sql',
    'init/init-130-novel-crud-permissions.sql',
    'init/init-140-client-generation-permissions.sql',
    'init/init-145-my-chapter-outline-crud-permissions.sql',
    'init/init-355-parser-permissions.sql',
    'seed/seed-10-provider.sql',
    'seed/seed-20-model.sql',
    'migrate/migrate-10-soft-delete.sql',
    'migrate/migrate-30-add-version-column.sql',
    'migrate/migrate-61-mirror-client-permissions-to-admin.sql'
)
$sep = '=' * 70
[System.IO.File]::WriteAllText($LOG, $sep + "`n" + 'Run-All DB Init (docker exec psql)' + "`n")
[System.IO.File]::AppendAllText($LOG, ('Started:    {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) + "`n")
[System.IO.File]::AppendAllText($LOG, ('Container:  {0}' -f $CONTAINER) + "`n")
[System.IO.File]::AppendAllText($LOG, ('DB:         {0}@{1}/{2}' -f $DB_USER, $CONTAINER, $DB_NAME) + "`n")
[System.IO.File]::AppendAllText($LOG, ('Continue:   {0}' -f $ContinueOnError) + "`n")
[System.IO.File]::AppendAllText($LOG, ('Files:      {0}' -f $FILES.Count) + "`n" + $sep + "`n")

# Step 0: clean reset public schema
[System.IO.File]::AppendAllText($LOG, 'STEP 0: DROP SCHEMA public CASCADE + CREATE SCHEMA public' + "`n")
$reset = & docker exec $CONTAINER psql -U $DB_USER -d $DB_NAME -v ON_ERROR_STOP=1 -c 'DROP SCHEMA public CASCADE; CREATE SCHEMA public;' 2>&1
[System.IO.File]::AppendAllText($LOG, ($reset -join "`n") + "`n")
if ($LASTEXITCODE -ne 0) {
    [System.IO.File]::AppendAllText($LOG, ('[FATAL] reset failed exit={0}' -f $LASTEXITCODE) + "`n")
    Write-Host '[FATAL] DB reset failed. See log.' -ForegroundColor Red
    exit 1
}

function Invoke-DockerSqlFile {
    param([string]$File)
    $title = ('-' * 70) + "`n>>> " + (Get-Date -Format 'HH:mm:ss') + ' ' + $File + "`n" + ('-' * 70) + "`n"
    [System.IO.File]::AppendAllText($LOG, $title)
    Write-Host $title -ForegroundColor Cyan

    if (-not [System.IO.File]::Exists((Join-Path $DB_DIR $File))) {
        [System.IO.File]::AppendAllText($LOG, '[SKIP] file not found' + "`n")
        Write-Host '[SKIP] file not found' -ForegroundColor Red
        return @{ Ok = $false; Reason = 'NOT_FOUND' }
    }

    $tmp = Join-Path $DB_DIR ('_tmp_' + (Get-Date -Format 'HHmmssfff') + '.sql')
    $start = Get-Date
    Copy-Item -Path (Join-Path $DB_DIR $File) -Destination $tmp -Force

    $copyOut = & docker cp $tmp ('{0}:/tmp/x.sql' -f $CONTAINER) 2>&1
    if ($LASTEXITCODE -ne 0) {
        [System.IO.File]::AppendAllText($LOG, ('docker cp failed: ' + ($copyOut -join ' ')) + "`n")
        Remove-Item $tmp -Force -ErrorAction SilentlyContinue
        return @{ Ok = $false; Reason = 'DOCKER_CP_FAIL' }
    }

    $out = & docker exec $CONTAINER psql -U $DB_USER -d $DB_NAME -v ON_ERROR_STOP=1 -e -f /tmp/x.sql 2>&1
    $ec = $LASTEXITCODE
    $elapsed = (Get-Date) - $start
    $estr = $elapsed.ToString('hh\:mm\:ss\.fff')

    [System.IO.File]::AppendAllText($LOG, ($out -join "`n") + "`n")
    [System.IO.File]::AppendAllText($LOG, ('[{0}] exit={1} elapsed={2}' -f (Get-Date -Format 'HH:mm:ss'), $ec, $estr) + "`n")

    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    & docker exec $CONTAINER rm -f /tmp/x.sql 2>&1 | Out-Null

    if ($ec -eq 0) {
        Write-Host ('[OK] ' + $File + ' (' + $estr + ')') -ForegroundColor Green
        [System.IO.File]::AppendAllText($LOG, '[OK]' + "`n")
        return @{ Ok = $true; Elapsed = $estr }
    } else {
        Write-Host ('[FAIL] ' + $File + ' exit=' + $ec + ' (' + $estr + ')') -ForegroundColor Red
        [System.IO.File]::AppendAllText($LOG, ('[FAIL] exit={0}' -f $ec) + "`n")
        return @{ Ok = $false; Reason = ('exit=' + $ec); Elapsed = $estr }
    }
}

$Succeeded = @()
$Failed = @()

foreach ($File in $FILES) {
    $R = Invoke-DockerSqlFile -File $File
    if ($R.Ok) {
        $Succeeded += [pscustomobject]@{ File = $File; Elapsed = $R.Elapsed }
    } else {
        $Failed += [pscustomobject]@{ File = $File; Reason = $R.Reason }
        if (-not $ContinueOnError) {
            Write-Host ''
            Write-Host ('[ABORT] stuck at ' + $File + ' fail-fast. Log: ' + $LOG) -ForegroundColor Red
            exit 1
        }
    }
}

[System.IO.File]::AppendAllText($LOG, $sep + "`n")
[System.IO.File]::AppendAllText($LOG, ('Finished: {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) + "`n`n")
[System.IO.File]::AppendAllText($LOG, ('Succeeded ({0}):' -f $Succeeded.Count) + "`n")
foreach ($s in $Succeeded) { [System.IO.File]::AppendAllText($LOG, ('  [OK] {0} ({1})' -f $s.File, $s.Elapsed) + "`n") }
if ($Failed.Count -gt 0) {
    [System.IO.File]::AppendAllText($LOG, "`n('Failed ({0}):' -f $Failed.Count) + `"`n")
    foreach ($f in $Failed) { [System.IO.File]::AppendAllText($LOG, ('  [FAIL] {0} ({1})' -f $f.File, $f.Reason) + "`n") }
}
[System.IO.File]::AppendAllText($LOG, $sep + "`n`n")

if ($Failed.Count -eq 0) {
    Write-Host ('[ALL OK] ' + $FILES.Count + '/' + $FILES.Count) -ForegroundColor Green
    Write-Host ('Log: ' + $LOG) -ForegroundColor Yellow
    exit 0
} else {
    $names = ($Failed | ForEach-Object { $_.File } | Sort-Object) -join ', '
    Write-Host ('[FAILED] ' + $Failed.Count + ': ' + $names) -ForegroundColor Red
    Write-Host ('Log: ' + $LOG) -ForegroundColor Yellow
    exit 1
}
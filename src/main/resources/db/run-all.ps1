<#
.SYNOPSIS
    Reset public schema and run all 4 SQL init scripts via docker exec psql.

.DESCRIPTION
    Bypasses Windows psql.exe gap by using psql inside the running PG container.
    Pre-condition: docker container named 'pg-vector' (pgvector/pgvector:pg16)
                   running with port 5432->5432.

    Usage:
        .\run-all.ps1                  default: fail-fast
        .\run-all.ps1 -ContinueOnError all 4, print summary at end

    Steps:
        1. DROP SCHEMA public CASCADE + CREATE SCHEMA public (clean reset)
        2. init-1  -> init-2 -> seed-1 -> migrate-1 in order

    Log: db/run-all-YYYYMMDD-HHMMSS.log

    NOTE: requires requires_approval=true in execute_command wrapper since it
    drops and recreates the public schema in the database.
#>

[CmdletBinding()]
param([switch]$ContinueOnError)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$PSDefaultParameterValues['Out-File:Encoding'] = 'utf8'
$ErrorActionPreference = 'Continue'

$DB_DIR     = Split-Path -Parent $MyInvocation.MyCommand.Path
$TS         = Get-Date -Format 'yyyyMMdd-HHMMss'
$LOG        = Join-Path $DB_DIR ('run-all-' + $TS + '.log')
$CONTAINER  = 'pg-vector'
$DB_NAME    = if ($env:DB_NAME) { $env:DB_NAME } else { 'novel_generator' }
$DB_USER    = if ($env:DB_USER) { $env:DB_USER } else { 'postgres' }

$FILES = @(
    'init-1-system.sql',
    'init-2-ai.sql',
    'seed-1-ai-default.sql',
    'migrate-1-unify-soft-delete.sql'
)

$sep = '=' * 70
$sep | Out-File -FilePath $LOG
'Run-All DB Init (docker exec psql)' | Out-File -FilePath $LOG -Append
('Started:    {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) | Out-File -FilePath $LOG -Append
('Container:  {0}' -f $CONTAINER) | Out-File -FilePath $LOG -Append
('DB:         {0}@{1}/{2}' -f $DB_USER, $CONTAINER, $DB_NAME) | Out-File -FilePath $LOG -Append
('Continue:   {0}' -f $ContinueOnError) | Out-File -FilePath $LOG -Append
('Files:      {0}' -f $FILES.Count) | Out-File -FilePath $LOG -Append
$sep | Out-File -FilePath $LOG -Append

# Step 0: clean reset public schema
'STEP 0: DROP SCHEMA public CASCADE + CREATE SCHEMA public' | Out-File -FilePath $LOG -Append
$reset = & docker exec $CONTAINER psql -U $DB_USER -d $DB_NAME -v ON_ERROR_STOP=1 -c 'DROP SCHEMA public CASCADE; CREATE SCHEMA public;' 2>&1
$reset | Out-File -FilePath $LOG -Append
if ($LASTEXITCODE -ne 0) {
    ('[FATAL] reset failed exit={0}' -f $LASTEXITCODE) | Out-File -FilePath $LOG -Append
    Write-Host '[FATAL] DB reset failed. See log.' -ForegroundColor Red
    exit 1
}

function Invoke-DockerSqlFile {
    param([string]$File)
    $title = ('-' * 70) + "`n>>> " + (Get-Date -Format 'HH:mm:ss') + ' ' + $File + "`n" + ('-' * 70)
    $title | Out-File -FilePath $LOG -Append
    Write-Host $title -ForegroundColor Cyan

    if (-not [System.IO.File]::Exists((Join-Path $DB_DIR $File))) {
        '[SKIP] file not found' | Out-File -FilePath $LOG -Append
        Write-Host '[SKIP] file not found' -ForegroundColor Red
        return @{ Ok = $false; Reason = 'NOT_FOUND' }
    }

    $tmp = Join-Path $DB_DIR ('_tmp_' + (Get-Date -Format 'HHmmssfff') + '.sql')
    $start = Get-Date
    Copy-Item -Path (Join-Path $DB_DIR $File) -Destination $tmp -Force

    $copyOut = & docker cp $tmp ('{0}:/tmp/x.sql' -f $CONTAINER) 2>&1
    if ($LASTEXITCODE -ne 0) {
        ('docker cp failed: ' + ($copyOut -join ' ')) | Out-File -FilePath $LOG -Append
        Remove-Item $tmp -Force -ErrorAction SilentlyContinue
        return @{ Ok = $false; Reason = 'DOCKER_CP_FAIL' }
    }

    $out = & docker exec $CONTAINER psql -U $DB_USER -d $DB_NAME -v ON_ERROR_STOP=1 -e -f /tmp/x.sql 2>&1
    $ec = $LASTEXITCODE
    $elapsed = (Get-Date) - $start
    $estr = $elapsed.ToString('hh\:mm\:ss\.fff')

    $out | Out-File -FilePath $LOG -Append
    ('[{0}] exit={1} elapsed={2}' -f (Get-Date -Format 'HH:mm:ss'), $ec, $estr) | Out-File -FilePath $LOG -Append

    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    & docker exec $CONTAINER rm -f /tmp/x.sql 2>&1 | Out-Null

    if ($ec -eq 0) {
        Write-Host ('[OK] ' + $File + ' (' + $estr + ')') -ForegroundColor Green
        '[OK]' | Out-File -FilePath $LOG -Append
        return @{ Ok = $true; Elapsed = $estr }
    } else {
        Write-Host ('[FAIL] ' + $File + ' exit=' + $ec + ' (' + $estr + ')') -ForegroundColor Red
        ('[FAIL] exit={0}' -f $ec) | Out-File -FilePath $LOG -Append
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

$sep | Out-File -FilePath $LOG -Append
('Finished: {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) | Out-File -FilePath $LOG -Append
''
('Succeeded ({0}):' -f $Succeeded.Count) | Out-File -FilePath $LOG -Append
foreach ($s in $Succeeded) { ('  [OK] {0} ({1})' -f $s.File, $s.Elapsed) | Out-File -FilePath $LOG -Append }
if ($Failed.Count -gt 0) {
    ''
    ('Failed ({0}):' -f $Failed.Count) | Out-File -FilePath $LOG -Append
    foreach ($f in $Failed) { ('  [FAIL] {0} ({1})' -f $f.File, $f.Reason) | Out-File -FilePath $LOG -Append }
}
$sep | Out-File -FilePath $LOG -Append
''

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

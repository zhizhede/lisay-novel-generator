<#
.SYNOPSIS
    Verify db/{init,seed,migrate}/INDEX.md is consistent with filesystem .sql files.

.DESCRIPTION
    M2 design: filename-driven check (zero intrusion into SQL files).
    Compares:
      ls db/init/*.sql    vs  filenames in INDEX.md (regex `|`init-*.sql`|`)
      ls db/seed/*.sql    vs  filenames in INDEX.md
      ls db/migrate/*.sql vs  filenames in INDEX.md

    Usage:
        .\db-index-check.ps1        default: check only
        .\db-index-check.ps1 --fix  auto-append missing files to INDEX.md
                                    under <!-- AUTO:NOT_REVIEWED --> marker
                                    description column blank for human review
#>

[CmdletBinding()]
param([switch]$Fix)

$DB_DIR  = Split-Path -Parent $MyInvocation.MyCommand.Path
$NR_MARK = "<!-- AUTO:NOT_REVIEWED -->"

foreach ($sub in 'init', 'seed', 'migrate') {
    $subDir  = Join-Path $DB_DIR $sub
    $idxPath = Join-Path $subDir 'INDEX.md'
    if (-not (Test-Path $subDir)) { continue }

    $actual = @()
    Get-ChildItem -Path $subDir -Filter '*.sql' | ForEach-Object { $actual += $_.Name }
    $actual = $actual | Sort-Object

    $expected = @()
    if (Test-Path $idxPath) {
        $content = [System.IO.File]::ReadAllText($idxPath)
        $rx = New-Object regex('\| *([a-z0-9_-]+\.sql) *\|')
        $rx.Matches($content) | ForEach-Object {
            $expected += $_.Groups[1].Value
        }
        $expected = $expected | Sort-Object -Unique
        $expected = @($expected | Where-Object { $_.StartsWith($sub + '-') })
    }

    $missing = @($actual | Where-Object { $expected -notcontains $_ })
    $extra   = @($expected | Where-Object { $actual -notcontains $_ })

    if ($missing.Count -eq 0 -and $extra.Count -eq 0) {
        Write-Host ('[OK] db/' + $sub + ' INDEX.md matches filesystem') -ForegroundColor Green
        continue
    }

    Write-Host ('[MISMATCH] db/' + $sub) -ForegroundColor Yellow
    if ($missing.Count -gt 0) {
        Write-Host '  Missing in INDEX.md:' -ForegroundColor Yellow
        foreach ($m in $missing) { Write-Host ('    + ' + $m) }
    }
    if ($extra.Count -gt 0) {
        Write-Host '  Extra in INDEX.md (no file):' -ForegroundColor Yellow
        foreach ($e in $extra) { Write-Host ('    - ' + $e) }
    }

    if ($Fix -and $missing.Count -gt 0) {
        $appendLines = @()
        $appendLines += ''
        $appendLines += $NR_MARK
        foreach ($m in $missing) {
            $appendLines += ('| -- | `' + $m + '` | TODO: add description | TODO: add NOTICE |')
        }
        [System.IO.File]::AppendAllText($idxPath, ($appendLines -join "`n"))
        Write-Host ('  [FIX] appended ' + $missing.Count + ' row(s) under ' + $NR_MARK + ' marker') -ForegroundColor Cyan
    } elseif ($missing.Count -gt 0) {
        Write-Host '  Run --fix to auto-append missing files to INDEX.md' -ForegroundColor Cyan
    }
}

Write-Host ''
Write-Host 'Done.' -ForegroundColor Green

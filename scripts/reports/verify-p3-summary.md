# verify-p3-all summary report
- startTime: 2026-08-02T05:17:06.0290229+08:00
- moduleRequested: all

## results
| Module | Status | Duration(ms) | ExitCode | Error |
|---|---|---|---|---|
| project | passed | 1579 | 0 |  |
| worldview | skipped | 0 |  |  |
| character | passed | 1963 | 0 |  |
| outline | passed | 1458 | 0 |  |
| chapter-outline | skipped | 0 |  |  |
| chapter | passed | 344255 | 0 |  |
| workflow | failed | 585 | 1 |  |
| export | passed | 2040 | 0 |  |
| llm | failed | 68943 | 1 |  |

## totals
- total: 9
- passed: 5
- failed: 2
- error:       + FullyQualifiedErrorId : workflow definitions not visible     + CategoryInfo          : OperationStopped: (workflow definitions not visible:String) [], RuntimeException +     ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ +     throw "workflow definitions not visible" At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-workflow.ps1:127 char:5 workflow definitions not visible       + FullyQualifiedErrorId : IOException     + CategoryInfo          : NotSpecified: (:) [], MethodInvocationException + ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + [System.IO.File]::WriteAllText($LogFile, $allOutput, $utf8NoBom) At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-chapter.ps1:467 char:1 novel-generator\novel-generator\scripts\reports\.verify-p3-chapter.out' because it is being used by another process." Exception calling "WriteAllText" with "3" argument(s): "The process cannot access the file 'e:\Program\JavaGuide\Codes\       + FullyQualifiedErrorId : NewItemIOError,Microsoft.PowerShell.Commands.NewItemCommand     + CategoryInfo          : WriteError: (E:\Program\Java...-p3-chapter.out:String) [New-Item], IOException +         ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + $null = New-Item -ItemType File -Path $LogFile -Force At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-chapter.ps1:30 char:9 ts\.verify-p3-chapter.out' because it is being used by another process. New-Item : The process cannot access the file 'E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\repor       + FullyQualifiedErrorId : IOException     + CategoryInfo          : NotSpecified: (:) [], MethodInvocationException + ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + [System.IO.File]::WriteAllText($LogFile, $allOutput, $utf8NoBom) At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-outline.ps1:385 char:1 novel-generator\novel-generator\scripts\reports\.verify-p3-outline.out' because it is being used by another process." Exception calling "WriteAllText" with "3" argument(s): "The process cannot access the file 'e:\Program\JavaGuide\Codes\       + FullyQualifiedErrorId : NewItemIOError,Microsoft.PowerShell.Commands.NewItemCommand     + CategoryInfo          : WriteError: (E:\Program\Java...-p3-outline.out:String) [New-Item], IOException +         ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + $null = New-Item -ItemType File -Path $LogFile -Force At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-outline.ps1:22 char:9 ts\.verify-p3-outline.out' because it is being used by another process. New-Item : The process cannot access the file 'E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\repor       + FullyQualifiedErrorId : System.IO.IOException,Microsoft.PowerShell.Commands.SetContentCommand     + CategoryInfo          : NotSpecified: (:) [Set-Content], IOException +      ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + "" | Set-Content -Path $LogFile -Encoding utf8 At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-character.ps1:18 char:6 ports\.verify-p3-character.out' because it is being used by another process. Set-Content : The process cannot access the file 'E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\re       + FullyQualifiedErrorId : IOException     + CategoryInfo          : NotSpecified: (:) [], MethodInvocationException + ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + [System.IO.File]::WriteAllText($LogFile, $allOutput, $utf8NoBom) At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-project.ps1:399 char:1 novel-generator\novel-generator\scripts\reports\.verify-p3-project.out' because it is being used by another process." Exception calling "WriteAllText" with "3" argument(s): "The process cannot access the file 'e:\Program\JavaGuide\Codes\       + FullyQualifiedErrorId : NewItemIOError,Microsoft.PowerShell.Commands.NewItemCommand     + CategoryInfo          : WriteError: (E:\Program\Java...-p3-project.out:String) [New-Item], IOException +         ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ + $null = New-Item -ItemType File -Path $LogFile -Force At E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\verify-p3-project.ps1:21 char:9 ts\.verify-p3-project.out' because it is being used by another process. New-Item : The process cannot access the file 'E:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\repor
- skipped: 2

## per-module reports
- scripts/reports/.verify-p3-{module}.out (鎵ц鏃ュ織)
- scripts/reports/.verify-p3-{module}-{timestamp}.md (鐢ㄤ緥鎶ュ憡)


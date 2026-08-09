$ConsoleEncoding = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = $ConsoleEncoding

$dir = 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\docs\txt'
Write-Host ('--- Test-Path direct ---')
$probe1 = ($dir + '\克苏鲁的呼唤[lunarora.com].txt')
Write-Host ('probe=' + $probe1 + ' exists=' + (Test-Path $probe1))

Write-Host ('--- Get-ChildItem glob ---')
Get-ChildItem $dir -Filter '*.txt' | ForEach-Object {
  Write-Host ('item=' + $_.FullName + ' exists=' + (Test-Path $_.FullName))
}

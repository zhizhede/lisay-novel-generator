[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$jstack = (Get-Command jstack.exe -ErrorAction SilentlyContinue).Source
if (-not $jstack) {
  $java = (Get-Command java.exe -ErrorAction SilentlyContinue).Source
  if ($java) { $jstack = (Split-Path $java -Parent) + '\jstack.exe' }
}
if (-not $jstack) { Write-Host 'jstack not found'; exit 1 }

$procs = Get-Process -Name java -ErrorAction SilentlyContinue
$backend = $null
foreach ($p in $procs) {
  $tcp = Get-NetTCPConnection -OwningProcess $p.Id -LocalPort 8080 -ErrorAction SilentlyContinue
  if ($tcp) { $backend = $p; break }
}
if (-not $backend) { Write-Host 'backend not found'; exit 1 }
Write-Host ('backend pid=' + $backend.Id)

$tmp = [System.IO.Path]::GetTempFileName()
& $jstack $backend.Id > $tmp 2>&1
$lines = Get-Content $tmp
Remove-Item $tmp -ErrorAction SilentlyContinue

# 输出 novel-parse 线程 + 紧邻 20 行堆栈
Write-Host '--- novel-parse 线程堆栈 ---'
$inside = $false
$cnt = 0
foreach ($line in $lines) {
  if ($line -match '^"novel-parse') {
    $inside = $true
    $cnt = 0
    Write-Host $line
    continue
  }
  if ($inside) {
    $cnt++
    if ($cnt -le 25) { Write-Host $line }
    if ($line -eq '') { $inside = $false }
  }
}

# 找包含 ParseStage/NovelParse 的堆栈行
Write-Host '--- ParseStage/NovelParse 堆栈片段 ---'
foreach ($line in $lines) {
  if ($line -match 'ParseStage|NovelParse|ChapSplit|AbstractParse|updateJobStage') {
    Write-Host $line
  }
}

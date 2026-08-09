[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$procs = Get-Process -Name java -ErrorAction SilentlyContinue
foreach ($p in $procs) {
  Write-Host ('----- pid=' + $p.Id + ' start=' + $p.StartTime + ' -----')
  $cmd = (Get-CimInstance Win32_Process -Filter ('ProcessId=' + $p.Id)).CommandLine
  if ($cmd.Length -gt 500) { Write-Host ($cmd.Substring(0,500) + '...') } else { Write-Host $cmd }
}

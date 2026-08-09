[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$java = Get-Process -Name java -ErrorAction SilentlyContinue | Select-Object -First 1
if ($java) {
  $cmd = (Get-CimInstance Win32_Process -Filter ('ProcessId=' + $java.Id)).CommandLine
  Write-Host ('pid=' + $java.Id + ' start=' + $java.StartTime)
  Write-Host ('cmd=' + $cmd)
} else {
  Write-Host 'no java'
}

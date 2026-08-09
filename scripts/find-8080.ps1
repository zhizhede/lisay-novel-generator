[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$conn = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($conn) {
  foreach ($c in $conn) {
    Write-Host ('pid=' + $c.OwningProcess + ' local=' + $c.LocalAddress + ':' + $c.LocalPort)
    $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
    if ($proc) {
      Write-Host ('name=' + $proc.ProcessName + ' cmd=' + $proc.MainWindowTitle)
    }
  }
} else {
  Write-Host 'no listener on 8080'
}

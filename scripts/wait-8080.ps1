for ($i=1; $i -le 30; $i++) {
  $ok = (Test-NetConnection -ComputerName localhost -Port 8080 -WarningAction SilentlyContinue -InformationLevel Quiet)
  if ($ok) { Write-Host ('READY at ' + $i + 's'); exit 0 }
  Start-Sleep -Seconds 2
}
Write-Host 'TIMEOUT'
exit 1

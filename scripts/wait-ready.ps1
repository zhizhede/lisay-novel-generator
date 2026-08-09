for ($i=1; $i -le 60; $i++) {
  try {
    $r = Invoke-WebRequest -Uri 'http://localhost:8080/actuator/health' -UseBasicParsing -TimeoutSec 2 -ErrorAction Stop
    if ($r.StatusCode -eq 200 -and $r.Content -match 'UP') {
      Write-Host ('READY at ' + ($i*3) + 's')
      exit 0
    }
  } catch {}
  Start-Sleep -Seconds 3
}
Write-Host 'TIMEOUT'
exit 1

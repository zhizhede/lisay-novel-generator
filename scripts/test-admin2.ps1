$A = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }

Write-Host "=== /api/admin/roles?userType=ADMIN ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/roles?userType=ADMIN' -Headers $hA; Write-Host "code=$($r.code) total=$($r.data.total) records=$($r.data.records.Count)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== /api/admin/roles/permissions?userType=ADMIN ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/roles/permissions?userType=ADMIN' -Headers $hA; Write-Host "code=$($r.code) count=$($r.data.Count)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== /api/admin/users?userType=ADMIN ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users?userType=ADMIN' -Headers $hA; Write-Host "code=$($r.code) total=$($r.data.total)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== /api/admin/users?userType=CLIENT ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users?userType=CLIENT' -Headers $hA; Write-Host "code=$($r.code) total=$($r.data.total)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== /api/admin/users/ADMIN/2 (find admin user 2) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users/ADMIN/2' -Headers $hA; Write-Host "code=$($r.code) data=$($r.data | ConvertTo-Json -Compress)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== /api/admin/users/CLIENT/2 (find vip) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users/CLIENT/2' -Headers $hA; Write-Host "code=$($r.code) username=$($r.data.username)" } catch { Write-Host "err: $_" }

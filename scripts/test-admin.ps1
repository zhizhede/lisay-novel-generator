$A = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$C = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/client.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
$hC = @{ Authorization = "Bearer $C" }

Write-Host "=== Client /api/client/me (profile) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/client/me' -Headers $hC; Write-Host "code=$($r.code) data=$($r.data | ConvertTo-Json -Compress)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Client /api/client/novels (client user projects) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/client/novels' -Headers $hC; Write-Host "code=$($r.code) total=$($r.data.total)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Admin /api/admin/roles (list) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/roles' -Headers $hA; Write-Host "code=$($r.code) total=$($r.data.total)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Admin /api/admin/roles/permissions ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/roles/permissions' -Headers $hA; Write-Host "code=$($r.code) count=$($r.data.Count)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Admin /api/admin/users (list) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users' -Headers $hA; Write-Host "code=$($r.code) total=$($r.data.total)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Admin /api/admin/users/ADMIN/1 (admin self) ==="
try { $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/users/ADMIN/1' -Headers $hA; Write-Host "code=$($r.code) username=$($r.data.username)" } catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== DB: sys_admin_user ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, username, user_type, status, version FROM sys_admin_user WHERE deleted=0 ORDER BY id"
Write-Host "=== DB: sys_client_user ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, username, status, version FROM sys_client_user WHERE deleted=0 ORDER BY id"
Write-Host "=== DB: sys_role ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, code, name, scope, version FROM sys_role WHERE deleted=0 ORDER BY id"

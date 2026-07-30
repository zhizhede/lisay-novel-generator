# 重新登录 admin（用 /api/admin/login 白名单端点）
$R = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/login' -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } -Body '{"username":"admin","password":"123456"}'
$A = $R.data.token
[System.IO.File]::WriteAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', $A, [System.Text.UTF8Encoding]::new($false))
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "admin.tok length: $($A.Length)"

Write-Host ""
Write-Host "=== 1) GET /api/admin/material/category - 列出预置分类 ==="
try {
    $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/material/category' -Headers $hA
    Write-Host "  code=$($r.code) count=$($r.data.Count)"
    if ($r.data.Count -gt 0) {
        Write-Host "  First 3: $(($r.data | Select-Object -First 3 | ForEach-Object { "$($_.code)/$($_.name)" }) -join ', ')"
    }
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 2) GET /api/admin/material/category/by-parent - 根分类 ==="
try {
    $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/material/category/by-parent' -Headers $hA
    Write-Host "  code=$($r.code) count=$($r.data.Count)"
    Write-Host "  Codes: $(($r.data | ForEach-Object { $_.code }) -join ', ')"
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 3) GET by-parent?parentId=2001005 - 子分类（世界观下） ==="
try {
    $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/material/category/by-parent?parentId=2001005' -Headers $hA
    Write-Host "  code=$($r.code) count=$($r.data.Count)"
    Write-Host "  Codes: $(($r.data | ForEach-Object { $_.code }) -join ', ')"
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 4) POST 创建分类 ==="
try {
    $body = @{ code = "test_category_001"; name = "测试分类"; sortOrder = 99; description = "auto test" } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/material/category' -Headers $hA -Body $body
    Write-Host "  code=$($r.code) id=$($r.data.id) name=$($r.data.name) version=$($r.data.version)"
    Write-Host "  createTime=$($r.data.createTime) updateTime=$($r.data.updateTime)"
    $ID = $r.data.id
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 5) DB 验证 6 字段自动填充 ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, code, name, deleted, version, created_by, update_time FROM material_category WHERE code='test_category_001'" 2>&1 | Select-Object -First 5

Write-Host ""
Write-Host "=== 6) GET /api/admin/material/category/$ID ==="
try {
    $r = Invoke-RestMethod -Method GET -Uri "http://localhost:8080/api/admin/material/category/$ID" -Headers $hA
    Write-Host "  code=$($r.code) name=$($r.data.name)"
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 7) Duplicate code (期望 4125 或 3006) ==="
try {
    $body = @{ code = "test_category_001"; name = "重名" } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/material/category' -Headers $hA -Body $body
    Write-Host "  code=$($r.code) msg=$($r.message)"
} catch { Write-Host "  err: $_" }

Write-Host ""
Write-Host "=== 8) GET 不存在 id (期望 2001) ==="
try {
    $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/admin/material/category/999999999' -Headers $hA
    Write-Host "  code=$($r.code) msg=$($r.message)"
} catch { Write-Host "  err: $_" }

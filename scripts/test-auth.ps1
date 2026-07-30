$h2 = @{ 'Content-Type' = 'application/json; charset=utf-8' }

Write-Host "=== Login as nobody (expect 1003 auth fail) ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers $h2 -Body '{"username":"nobody","password":"123456"}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Login wrong password (expect 1003) ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers $h2 -Body '{"username":"admin","password":"wrong"}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Duplicate provider code (valid URL) ==="
$A = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$h = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/ai/provider' -Headers $h -Body '{"providerCode":"mock-openai-server","baseUrl":"https://test.com","apiKey":"y","defaultModel":"z","timeoutMillis":1000,"status":1}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Duplicate private model code (user, same as global mock-gpt, but different scope) ==="
$C = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/client.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$hc = @{ Authorization = "Bearer $C"; 'Content-Type' = 'application/json; charset=utf-8' }
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/model' -Headers $hc -Body '{"providerCode":"user-test-provider","modelCode":"mock-gpt","modelName":"private-mock-gpt","modelType":"CHAT","status":1}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

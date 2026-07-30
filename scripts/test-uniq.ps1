$A = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$h = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
$h2 = @{ Authorization = "Bearer $A" }

Write-Host "=== DB: ai_model_config unique indexes ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT indexname, indexdef FROM pg_indexes WHERE tablename='ai_model_config' AND indexdef LIKE '%UNIQUE%'"

Write-Host ""
Write-Host "=== DB: ai_provider_config unique indexes ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT indexname, indexdef FROM pg_indexes WHERE tablename='ai_provider_config' AND indexdef LIKE '%UNIQUE%'"

Write-Host ""
Write-Host "=== Duplicate model code (expect 3001 or 3006) ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/ai/model' -Headers $h -Body '{"providerCode":"mock-openai-server","modelCode":"mock-gpt","modelName":"dup","modelType":"CHAT","status":1}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Duplicate provider code ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/ai/provider' -Headers $h -Body '{"providerCode":"mock-openai-server","baseUrl":"x","apiKey":"y","defaultModel":"z","timeoutMillis":1000,"status":1}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Cross-user chat session access (test1 vs user session 2082834326637076481) ==="
$T1 = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/test1.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
try {
    $r = Invoke-RestMethod -Method GET -Uri 'http://localhost:8080/api/client/ai/chat/message/2082834326637076481' -Headers @{Authorization="Bearer $T1"}
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Login as test2 (non-existent user, expect 1003) ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers $h2 -Body '{"username":"nobody","password":"123456"}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Login wrong password ==="
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/auth/login' -Headers $h2 -Body '{"username":"admin","password":"wrong"}'
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

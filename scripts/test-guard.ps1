$A = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/admin.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$C = [System.IO.File]::ReadAllText('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/client.tok', [System.Text.UTF8Encoding]::new($false)).Trim()
$hc = @{ Authorization = "Bearer $C"; 'Content-Type' = 'application/json; charset=utf-8' }

Write-Host "=== Skill invoke with userInput 4000 chars (boundary) ==="
$input4000 = "x" * 4000
try {
    $body = @{ skillCode = "novel.outline"; sessionId = "guard-test-1"; userInput = $input4000 } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hc -Body $body
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Skill invoke with userInput 4001 chars (over limit) ==="
$input4001 = "x" * 4001
try {
    $body = @{ skillCode = "novel.outline"; sessionId = "guard-test-2"; userInput = $input4001 } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hc -Body $body
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Skill invoke with userInput 8000 chars (well over limit) ==="
$input8000 = "x" * 8000
try {
    $body = @{ skillCode = "novel.outline"; sessionId = "guard-test-3"; userInput = $input8000 } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hc -Body $body
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Skill invoke with non-existent skill code ==="
try {
    $body = @{ skillCode = "novel.nonexistent"; sessionId = "guard-test-4"; userInput = "hello" } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hc -Body $body
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== Skill invoke with empty userInput ==="
try {
    $body = @{ skillCode = "novel.outline"; sessionId = "guard-test-5"; userInput = "" } | ConvertTo-Json -Compress
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/client/ai/skill/invoke' -Headers $hc -Body $body
    Write-Host "code=$($r.code) msg=$($r.message)"
} catch { Write-Host "err: $_" }

Write-Host ""
Write-Host "=== DB: audit_log for guard-test sessions ==="
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT trace_id, skill_code, user_input_chars, response_chars, prompt_tokens_est, success, error_code, created_by, invoked_at FROM ai_audit_log WHERE session_id LIKE 'guard-test-%' ORDER BY id"

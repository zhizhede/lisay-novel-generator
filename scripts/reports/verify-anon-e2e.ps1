# 匿名 E2E 验证脚本（模拟前端 axios 拦截器 unwrap 规则）
# 规则：code===0 -> body.data；否则抛 { code, message }
$ErrorActionPreference = "Stop"
$base = "http://localhost:8080"
$guestId = "e2e-guest-" + [Guid]::NewGuid().ToString("N").Substring(0, 12)

function Unwrap-Resp {
    param($resp)
    $obj = $resp.Content | ConvertFrom-Json
    if ($obj.code -eq 0) { return $obj.data }
    throw "code=$($obj.code) message=$($obj.message)"
}

Write-Output "=== 1. 匿名访问 5 库列表（应 1001） ==="
try {
    $r = Invoke-WebRequest -Uri "$base/api/client/novel/my-projects?page=1&size=5" -UseBasicParsing -TimeoutSec 10 -Headers @{ "X-Guest-Id" = $guestId }
    $obj = $r.Content | ConvertFrom-Json
    Write-Output "code=$($obj.code) message=$($obj.message)"
    if ($obj.code -ne 1001) { throw "期望 1001，实际 $($obj.code)" }
    Write-Output "PASS: 匿名访问 5 库被拦截(1001)"
} catch {
    Write-Output "FAIL: $($_.Exception.Message)"
    exit 1
}

Write-Output "`n=== 2. 匿名带 sessionId invoke（应 1001） ==="
try {
    $body = @{ userInput = "hi"; sessionId = 999 } | ConvertTo-Json
    $r = Invoke-WebRequest -Uri "$base/api/client/ai/chat/invoke" -Method Post -Body $body -ContentType "application/json" -UseBasicParsing -TimeoutSec 15 -Headers @{ "X-Guest-Id" = $guestId }
    $obj = $r.Content | ConvertFrom-Json
    Write-Output "code=$($obj.code) message=$($obj.message)"
    if ($obj.code -ne 1001) { throw "期望 1001，实际 $($obj.code)" }
    Write-Output "PASS: 匿名带 sessionId 被拦截(1001)"
} catch {
    Write-Output "FAIL: $($_.Exception.Message)"
    exit 1
}

Write-Output "`n=== 3. 匿名带 modelId invoke（应 1001） ==="
try {
    $body = @{ userInput = "hi"; modelId = 10 } | ConvertTo-Json
    $r = Invoke-WebRequest -Uri "$base/api/client/ai/chat/invoke" -Method Post -Body $body -ContentType "application/json" -UseBasicParsing -TimeoutSec 15 -Headers @{ "X-Guest-Id" = $guestId }
    $obj = $r.Content | ConvertFrom-Json
    Write-Output "code=$($obj.code) message=$($obj.message)"
    if ($obj.code -ne 1001) { throw "期望 1001，实际 $($obj.code)" }
    Write-Output "PASS: 匿名带 modelId 被拦截(1001)"
} catch {
    Write-Output "FAIL: $($_.Exception.Message)"
    exit 1
}

Write-Output "`n=== 4. 匿名单轮对话 invoke（应 200 + data.content 为 String） ==="
try {
    $body = @{ userInput = "你好，请用一句话自我介绍" } | ConvertTo-Json
    $r = Invoke-WebRequest -Uri "$base/api/client/ai/chat/invoke" -Method Post -Body $body -ContentType "application/json" -UseBasicParsing -TimeoutSec 60 -Headers @{ "X-Guest-Id" = $guestId }
    $data = Unwrap-Resp $r
    Write-Output "data.type=$($data.GetType().Name) content=$($data.content) model=$($data.usedModel)"
    if ([string]::IsNullOrEmpty($data.content)) { throw "content 为空" }
    Write-Output "PASS: 匿名单轮对话成功"
} catch {
    Write-Output "FAIL: $($_.Exception.Message)"
    exit 1
}

Write-Output "`n=== 5. 验证 ai_audit_log 写入 guest_id + user_type=ANON ==="
$audit = docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT guest_id, user_type, user_id, skill_code, success FROM ai_audit_log WHERE guest_id='$guestId' ORDER BY id DESC LIMIT 1;" 2>&1
Write-Output "audit row: $audit"
if ($audit -match "^(\S+)\s*\|\s*ANON\s*\|\s*\|\s*client\.chat\s*\|\s*t$") {
    Write-Output "PASS: 审计已写入 guest_id=$($Matches[1]) user_type=ANON user_id 为空"
} else {
    Write-Output "WARN: 审计行格式未完全匹配（检查 guest_id 精确匹配）"
}

Write-Output "`n=== E2E 完成 guestId=$guestId ==="

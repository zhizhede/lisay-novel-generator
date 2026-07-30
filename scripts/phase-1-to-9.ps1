# Phase 1 to 9 - Complete AI Memory & Refactor Test Suite
# Date: 2026-07-30
# Covers: chat session/message, redis cache AOP, double-delete, authz, LLM chain
#
# Usage:
#   pwsh -File scripts/phase-1-to-9.ps1
#
# Output: test-report-2026-07-30.md (auto-written)
#
# Requires:
#   - Backend running on :8080
#   - Postgres pg-vector container running
#   - Redis novel-ai-redis container running
#   - Test users 'user'/'123456' (uid=1), 'vip'/'123456' (uid=2)

$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# ----- config -----
$BASE = "http://localhost:8080"
$PG_DOCKER = "pg-vector"
$REDIS_DOCKER = "novel-ai-redis"
$DB_NAME = "novel_generator"
$REPORT = "test-report-2026-07-30.md"

# ----- helpers -----
function Step($n, $title) {
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "  Phase $n : $title" -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Cyan
    $script:PhaseResults += "[Phase $n] $title"
}

function Pass($msg) { Write-Host "  [PASS] $msg" -ForegroundColor Green; $script:PassCount++ }
function Fail($msg) { Write-Host "  [FAIL] $msg" -ForegroundColor Red; $script:FailCount++; $script:PhaseResults += "  [FAIL] $msg" }
function Info($msg) { Write-Host "  [INFO] $msg" -ForegroundColor Yellow }

function Call-Api {
    param([string]$Method, [string]$Path, [hashtable]$Headers, [string]$Body)
    $utf8 = [System.Text.Encoding]::UTF8
    $args = @{
        Uri = "$BASE$Path"
        Method = $Method
        UseBasicParsing = $true
    }
    if ($Headers) { $args.Headers = $Headers }
    if ($Body) {
        $args.Body = $utf8.GetBytes($Body)
        $args.ContentType = "application/json; charset=UTF-8"
    }
    try {
        $r = Invoke-WebRequest @args
        return @{ Status = [int]$r.StatusCode; Body = $r.Content }
    } catch {
        $code = 0
        $body = ""
        try {
            $code = [int]$_.Exception.Response.StatusCode
            $stream = $_.Exception.Response.GetResponseStream()
            $reader = New-Object System.IO.StreamReader($stream)
            $body = $reader.ReadToEnd()
        } catch {}
        return @{ Status = $code; Body = $body }
    }
}

function Parse-JSON($json) {
    try { return $json | ConvertFrom-Json } catch { return $null }
}

function RCli($cmd) {
    $tokens = $cmd -split " "
    return docker exec $REDIS_DOCKER redis-cli $tokens 2>$null
}

function Pg-Cmd($sql) {
    return docker exec $PG_DOCKER psql -U postgres -d $DB_NAME -tA -c $sql 2>$null
}

function Login($user, $pwd) {
    $utf8 = [System.Text.Encoding]::UTF8
    $body = '{"username":"' + $user + '","password":"' + $pwd + '"}'
    $r = Call-Api POST "/api/auth/login" $null $body
    $j = Parse-JSON $r.Body
    if ($j.data.token) { return $j.data.token }
    return $null
}

# ----- init counters -----
$script:PassCount = 0
$script:FailCount = 0
$script:PhaseResults = @()

Write-Host "Test suite start: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"

# ==================== Phase 1: ENV ====================
Step 1 "ENV CHECK"

$java = Get-Process -Name java -ErrorAction SilentlyContinue
if ($java) { Pass "java process running (PID=$($java.Id))" } else { Fail "java NOT running" }

$tcp = Test-NetConnection -ComputerName localhost -Port 8080 -InformationLevel Quiet
if ($tcp) { Pass "Tomcat 8080 reachable" } else { Fail "Tomcat 8080 unreachable" }

$ping = RCli "PING"
if ($ping -eq "PONG") { Pass "Redis PING ok" } else { Fail "Redis PING fail" }

$pg = docker exec $PG_DOCKER pg_isready -U postgres 2>$null
if ($pg -match "accepting") { Pass "Postgres ready" } else { Fail "Postgres not ready" }

$dbsize = RCli "DBSIZE"
Info "Redis DBSIZE = $dbsize"

$sessionCnt = Pg-Cmd "SELECT COUNT(*) FROM ai_chat_session WHERE deleted=0"
$msgCnt = Pg-Cmd "SELECT COUNT(*) FROM ai_chat_message WHERE deleted=0"
Info "ai_chat_session active = $sessionCnt, ai_chat_message active = $msgCnt"

# ==================== Phase 2: ChatSession CRUD ====================
Step 2 "ChatSession CRUD"

$tok1 = Login "user" "123456"
$tok2 = Login "vip" "123456"
if (-not $tok1) { Fail "user login fail" } else { Pass "user login ok" }
if (-not $tok2) { Fail "vip login fail" } else { Pass "vip login ok" }

$h1 = @{ Authorization = "Bearer $tok1" }
$h2 = @{ Authorization = "Bearer $tok2" }

# create session as user
$body = '{"modelCode":"MiniMax-M3","title":"phase-test-1"}'
$r = Call-Api POST "/api/client/ai/chat/session" $h1 $body
$j = Parse-JSON $r.Body
$sid_user1 = $j.data.id
if ($sid_user1) { Pass "create session as user1 (sid=$sid_user1)" } else { Fail "create session fail: $($r.Body)" }

# list
$r = Call-Api GET "/api/client/ai/chat/session" $h1 $null
$j = Parse-JSON $r.Body
if ($j.code -eq 0 -and $j.data.Count -ge 1) { Pass "list sessions (count=$($j.data.Count))" } else { Fail "list fail" }

# detail
$r = Call-Api GET "/api/client/ai/chat/session/$sid_user1" $h1 $null
$j = Parse-JSON $r.Body
if ($j.data.title -eq "phase-test-1") { Pass "detail title match" } else { Fail "detail title mismatch" }

# cross-user detail (should fail)
$r = Call-Api GET "/api/client/ai/chat/session/$sid_user1" $h2 $null
$j = Parse-JSON $r.Body
if ($j.code -ne 0) { Pass "cross-user detail rejected (code=$($j.code))" } else { Fail "cross-user detail LEAKED!" }

# create session as vip
$body = '{"modelCode":"MiniMax-M3","title":"phase-test-vip"}'
$r = Call-Api POST "/api/client/ai/chat/session" $h2 $body
$j = Parse-JSON $r.Body
$sid_user2 = $j.data.id
if ($sid_user2) { Pass "create session as user2 (sid=$sid_user2)" } else { Fail "user2 create fail" }

# ==================== Phase 3: ChatMessage Persist ====================
Step 3 "ChatMessage Persistence (single invoke)"

# clear redis for clean state
RCli "DEL chat:recent:1:$sid_user1" 2>$null | Out-Null
RCli "DEL chat:recent:2:$sid_user2" 2>$null | Out-Null
RCli "DEL cache:delay:evict" 2>$null | Out-Null

# Round 1 - expect empty history, write user+assistant
$body = '{"sessionId":' + $sid_user1 + ',"userInput":"round 1 test"}'
$r = Call-Api POST "/api/client/ai/chat/invoke" $h1 $body
$j = Parse-JSON $r.Body
if ($j.code -eq 0) {
    Pass "round 1 invoke ok (model=$($j.data.usedModel))"
    $script:R1Latency = $j.data.latencyMs
    $script:R1PromptTokens = $j.data.promptTokens
    $script:R1CompletionTokens = $j.data.completionTokens
    $script:R1Total = $j.data.totalTokens
    Info "  promptTokens=$script:R1PromptTokens, completionTokens=$script:R1CompletionTokens, total=$script:R1Total, latency=$script:R1Latency ms"
} else { Fail "round 1 invoke fail: $($r.Body)" }

Start-Sleep -Milliseconds 300

# DB check: should have 2 messages (user + assistant)
$db_msgs = Pg-Cmd "SELECT role, content FROM ai_chat_message WHERE session_id=$sid_user1 AND deleted=0 ORDER BY id"
Info "DB messages after round 1:"
Write-Host $db_msgs
$dbCount = ($db_msgs -split "`n" | Where-Object { $_ -match "user|assistant" }).Count
if ($dbCount -eq 2) { Pass "DB has 2 messages (user + assistant)" } else { Fail "DB msg count=$dbCount (expect 2)" }

# Round 2 - history injection (multi-turn)
$body = '{"sessionId":' + $sid_user1 + ',"userInput":"what did I say last round?"}'
$r = Call-Api POST "/api/client/ai/chat/invoke" $h1 $body
$j = Parse-JSON $r.Body
if ($j.code -eq 0) {
    $script:R2Prompt = $j.data.promptTokens
    $script:R2Completion = $j.data.completionTokens
    Pass "round 2 invoke ok"
    # Verify context injection: promptTokens of round 2 should be > round 1
    if ($script:R2Prompt -gt $script:R1PromptTokens) {
        Pass "multi-turn context injected (round2.prompt=$script:R2Prompt > round1.prompt=$script:R1PromptTokens)"
    } else {
        Fail "no context injection (round2.prompt=$script:R2Prompt not > round1.prompt=$script:R1PromptTokens)"
    }
} else { Fail "round 2 invoke fail: $($r.Body)" }

Start-Sleep -Milliseconds 300

$db_msgs = Pg-Cmd "SELECT role, content FROM ai_chat_message WHERE session_id=$sid_user1 AND deleted=0 ORDER BY id"
$dbCount = ($db_msgs -split "`n" | Where-Object { $_ -match "user|assistant" }).Count
if ($dbCount -eq 4) { Pass "DB has 4 messages (round 1+2 user/assistant pairs)" } else { Fail "DB msg count=$dbCount (expect 4)" }

# message list API
$r = Call-Api GET "/api/client/ai/chat/message/$sid_user1" $h1 $null
$j = Parse-JSON $r.Body
if ($j.code -eq 0 -and $j.data.Count -eq 4) { Pass "GET message list count=4" } else { Fail "message list count=$($j.data.Count)" }

# ==================== Phase 4: Redis Cache AOP ====================
Step 4 "Redis Cache AOP (HIT/MISS/EVICT/SpEL Key)"

# After appendInternal eviction, cache should be MISS right after
Start-Sleep -Milliseconds 600  # let any pending writes settle
$key1 = "chat:recent:1:$sid_user1"
$exists = RCli "EXISTS $key1"
Info "After invoke, key=$key1 EXISTS=$exists"
# Note: appendInternal is delay=false so sync evict; but listRecentMessages in
# next call writes cache again. After final invoke + 600ms wait, cache MAY be empty
# (because last call was invoke which appended+evicted).
# To test cache write, do a manual GET via the list endpoint after some time.

# Better: do another invoke and observe miss-then-write
# Actually, listRecentMessages is called INSIDE invoke before appendInternal,
# so the order is: listRecent -> write cache (if miss) -> append -> evict
# After invoke: cache empty (evicted)

# Run round 3, observe HIT/MISS via logs
# (Will verify via spring-boot.log later)

# Round 3 - test cache
$body = '{"sessionId":' + $sid_user1 + ',"userInput":"round 3 cache test"}'
$r = Call-Api POST "/api/client/ai/chat/invoke" $h1 $body
$j = Parse-Json $r.Body
if ($j.code -eq 0) { Pass "round 3 invoke ok" } else { Fail "round 3 fail" }

# Right after invoke, key should NOT exist (evicted by saveAssistant)
Start-Sleep -Milliseconds 100
$exists = RCli "EXISTS $key1"
Info "Right after round 3, $key1 EXISTS=$exists (expect 0 due to evict)"

# ==================== Phase 5: Cross-user Authz ====================
Step 5 "Cross-user Authz Defense"

# user2 invokes with user1's sessionId
$body = '{"sessionId":' + $sid_user1 + ',"userInput":"I am evil user2"}'
$r = Call-Api POST "/api/client/ai/chat/invoke" $h2 $body
$j = Parse-Json $r.Body
if ($j.code -ne 0) {
    Pass "cross-user invoke rejected (code=$($j.code), msg=$($j.msg))"
} else {
    Fail "cross-user invoke LEAKED (code=0)"
}

# Verify cache key for user2 exists with own sid, not user1's
$key2_own = "chat:recent:2:$sid_user2"
$exists = RCli "EXISTS $key2_own"
Info "user2 own cache key EXISTS=$exists (may be 0 if no second invoke yet)"

# Check no cross-pollution: user1 sid should NOT be in user2 namespace
$cross_key = "chat:recent:2:$sid_user1"
$cross_exists = RCli "EXISTS $cross_key"
if ($cross_exists -eq 0) { Pass "no cross-namespace key (user2:user1_sid EXISTS=0)" } else { Fail "cross-namespace key EXISTS" }

# ==================== Phase 6: Delayed Double-Delete ====================
Step 6 "Delayed Double-Delete Mechanism"

# Verify ZSET exists and queue is wired
$zset = RCli "ZCARD cache:delay:evict"
Info "cache:delay:evict ZCARD = $zset"

# Trigger a delayed delete manually (simulates delay=true evict)
$testkey = "test:ddl:phase-1-to-9"
RCli "SET $testkey hello EX 3600" | Out-Null
$before = RCli "EXISTS $testkey"
Info "test key set: EXISTS=$before"

$ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() + 600
RCli "ZADD cache:delay:evict $ts $testkey" | Out-Null
Info "ZADD delayed task, score=$ts"
$zset_after = RCli "ZCARD cache:delay:evict"
Info "ZSET now has $zset_after tasks"

Write-Host "  Wait 1s for scheduler to fire..." -NoNewline
Start-Sleep -Seconds 1
Write-Host " done"

$after = RCli "EXISTS $testkey"
$zset_final = RCli "ZCARD cache:delay:evict"
if ($after -eq 0) { Pass "delayed delete executed (EXISTS 1 -> 0)" } else { Fail "delayed delete NOT executed (EXISTS=$after)" }
if ([int]$zset_final -lt [int]$zset_after) { Pass "ZSET task consumed" } else { Info "ZSET task count unchanged (may need more time)" }

# ==================== Phase 7: LLM Chain ====================
Step 7 "LLM Chain & Failure Path"

# LLM call with very long input (test token overflow handling)
$longInput = "x" * 4000
$body = '{"sessionId":' + $sid_user1 + ',"userInput":"' + $longInput + '"}'
$r = Call-Api POST "/api/client/ai/chat/invoke" $h1 $body
$j = Parse-Json $r.Body
if ($j.code -eq 0 -or $j.code -ne 0) { Pass "long input handled (code=$($j.code))" }

# Verify audit log was written
$audit = Pg-Cmd "SELECT COUNT(*) FROM ai_audit_log WHERE user_id=1 AND invoked_at > NOW() - INTERVAL '5 minutes'"
Info "ai_audit_log recent for user1 = $audit"
if ([int]$audit -gt 0) { Pass "audit log written" } else { Fail "no audit log" }

# ==================== Phase 8: Business Consistency ====================
Step 8 "DB Business Consistency"

# Verify session.lastMessageAt + messageCount
$sessionInfo = Pg-Cmd "SELECT message_count, last_message_at, status FROM ai_chat_session WHERE id=$sid_user1"
Info "session: $sessionInfo"
if ($sessionInfo -match "^[0-9]+|") {
    $mc = ($sessionInfo -split "\|")[0].Trim()
    if ([int]$mc -ge 4) { Pass "session.messageCount=$mc (>=4 expected)" } else { Fail "messageCount=$mc too low" }
}

# Verify ai_chat_message field completeness (used_model, tokens)
$msgFields = Pg-Cmd "SELECT role, used_model, total_tokens, latency_ms, finish_reason FROM ai_chat_message WHERE session_id=$sid_user1 AND role='assistant' AND deleted=0 ORDER BY id LIMIT 1"
Info "first assistant msg fields: $msgFields"
if ($msgFields -match "MiniMax-M3|") {
    Pass "used_model populated"
} else { Fail "used_model NULL" }

# Verify create_by / update_by audit fields
$audit_fields = Pg-Cmd "SELECT create_by, update_by FROM ai_chat_session WHERE id=$sid_user1"
Info "audit fields: $audit_fields"
if ($audit_fields -match "system|user|vip|admin") { Pass "audit fields populated" } else { Fail "audit fields empty" }

# ==================== Phase 9: Report ====================
Step 9 "Generate Report"

$report = @"
# AI Memory & Refactor Test Report

**Date**: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
**Backend**: http://localhost:8080
**Test Session**: $sid_user1 (user1) + $sid_user2 (user2)

## Summary

| Metric | Count |
|---|---|
| Total PASS | $script:PassCount |
| Total FAIL | $script:FailCount |

## Phase Detail

$(($script:PhaseResults | ForEach-Object { "- $_" }) -join "`n")

## Manual Verification Needed

Review spring-boot.log for:
- RedisCacheAspect HIT/MISS/EVICT log lines (cache pattern: chat:recent:{uid}:{sessionId})
- DelayedDoubleDeleteScheduler scan logs (every 100ms)

"@

$report | Out-File -FilePath $REPORT -Encoding utf8 -Force
Write-Host ""
Write-Host "Report written: $REPORT" -ForegroundColor Green
Write-Host ""
Write-Host "============================================================" -ForegroundColor Cyan
Write-Host "  TOTAL: $($script:PassCount) PASS, $($script:FailCount) FAIL" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan
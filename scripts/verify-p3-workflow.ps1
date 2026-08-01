# verify-p3-workflow.ps1
# Day 3.5 模板（2026-08-02）— 从 verify-workflow.ps1（2026-07-31）修复为 P3 统一格式
# - 修复 clean-reset-all-tables.sql 前置 + workflow seed（init-300 + init-310）幂等
# - 修复 SQL fixture 流程：清表 → 重灌 workflow_definition + workflow_node_def
# - 修复 helper 函数：Assert-Code / Assert-True / Call-Api / Get-Token
# - 修复 report 输出：scripts/reports/.verify-p3-workflow-{timestamp}.md
# Requires: Spring Boot running on :8080; clean-reset-all-tables.sql + init-300 + init-310 applied

[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [switch]$SkipCleanReset = $false,
    [switch]$KeepReport = $false
)

$ErrorActionPreference = 'Stop'
$ModuleName = 'workflow'
$Script:ReportLines = @()
$Script:Pass = 0
$Script:Fail = 0
$Script:Skip = 0

# ------------------------------------------------------------
# helpers
# ------------------------------------------------------------
function Write-Section($title) {
    Write-Host ""
    Write-Host "=== $title ===" -ForegroundColor Cyan
    $Script:ReportLines += "## $title"
}

function Write-Case($name, $ok, $detail = '') {
    if ($ok) {
        Write-Host "  PASS $name $detail" -ForegroundColor Green
        $Script:Pass++
        $Script:ReportLines += "- ✅ PASS $name $detail"
    } else {
        Write-Host "  FAIL $name $detail" -ForegroundColor Red
        $Script:Fail++
        $Script:ReportLines += "- ❌ FAIL $name $detail"
    }
}

function Write-Skip($name, $reason) {
    Write-Host "  SKIP $name ($reason)" -ForegroundColor Yellow
    $Script:Skip++
    $Script:ReportLines += "- ⚠️ SKIP $name — $reason"
}

function Assert-Code($resp, $expected, $name) {
    if ($null -eq $resp) { Write-Case $name $false "(null response)"; return $false }
    if ($resp.code -eq $expected) { Write-Case $name $true "code=$($resp.code)"; return $true }
    Write-Case $name $false "expected=$expected got=$($resp.code) msg=$($resp.message)"
    return $false
}

function Assert-True($cond, $name, $detail = '') {
    if ($cond) { Write-Case $name $true $detail; return $true }
    Write-Case $name $false $detail
    return $false
}

function Call-Api($method, $uri, $headers, $body = $null) {
    $params = @{ Method = $method; Uri = $uri; Headers = $headers }
    if ($body) { $params.Body = $body }
    try {
        return Invoke-RestMethod @params
    } catch {
        Write-Warning "Call-Api $method $uri threw: $_"
        return $null
    }
}

function Get-Token($role) {
    $loginUri = if ($role -eq 'admin') { "$BaseUrl/api/admin/login" } else { "$BaseUrl/api/auth/login" }
    $body = if ($role -eq 'admin') {
        '{"username":"admin","password":"123456"}'
    } else {
        '{"username":"user","password":"123456"}'
    }
    $h = @{ 'Content-Type' = 'application/json; charset=utf-8' }
    $r = Call-Api POST $loginUri $h $body
    if (-not $r -or $r.code -ne 0) { throw "$role login failed: $($r.message)" }
    return $r.data.token
}

function Invoke-DbReset {
    Write-Host ">>> clean-reset-all-tables.sql ..."
    docker cp scripts/clean-reset-all-tables.sql pg-vector:/tmp/clean-reset-all-tables.sql 2>&1 | Out-Null
    docker exec pg-vector psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f /tmp/clean-reset-all-tables.sql 2>&1 | Out-Null
    Write-Host ">>> init-310-workflow-seed.sql ..."
    docker cp src/main/resources/db/init/init-310-workflow-seed.sql pg-vector:/tmp/init-310.sql 2>&1 | Out-Null
    docker exec pg-vector psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f /tmp/init-310.sql 2>&1 | Out-Null
}

# ------------------------------------------------------------
# pre-flight
# ------------------------------------------------------------
Write-Host "=== [$ModuleName] verify-p3-$ModuleName ===" -ForegroundColor Cyan
$Script:ReportLines += "# verify-p3-$ModuleName report"
$Script:ReportLines += "- baseUrl: $BaseUrl"
$Script:ReportLines += "- startTime: $(Get-Date -Format 'o')"

if (-not $SkipCleanReset) {
    Invoke-DbReset
} else {
    Write-Host "(SkipCleanReset) — assuming DB already seeded"
}

# tokens
$A = Get-Token 'admin'
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "admin token len=$($A.Length) OK"

# ============================================================
# Section 1: workflow definitions visible
# ============================================================
Write-Section "Section 1: GET /api/admin/workflow/definition"
$r = Call-Api GET "$BaseUrl/api/admin/workflow/definition" $hA
Assert-Code $r 0 'def.list'
if ($r -and $r.data) {
    Assert-True ($r.data.Count -ge 1) 'def.count>=1' "count=$($r.data.Count)"
    $defCode = $r.data[0].code
    $defId   = $r.data[0].id
    Write-Host "  using definition: code=$defCode id=$defId"
} else {
    throw "workflow definitions not visible"
}

# ============================================================
# Section 2: POST /workflow/start
# ============================================================
Write-Section "Section 2: POST /api/admin/workflow/start"
$startBody = @"
{"definitionCode":"$defCode","name":"verify-p3-workflow test","context":"{\"topic\":\"magic school\"}"}
"@
$r = Call-Api POST "$BaseUrl/api/admin/workflow/start" $hA $startBody
Assert-Code $r 0 'start.create'
$inst = $r.data
$instId = $inst.id
Assert-True ($inst.nodes.Count -ge 1) 'start.has_nodes' "node_count=$($inst.nodes.Count)"

# first node should be AWAITING_REVIEW (status=2)
$firstNode = $inst.nodes | Sort-Object seq | Select-Object -First 1
$nodeId = $firstNode.id
Assert-True ($firstNode.status -in @(2, 1)) 'start.first_node_status' "status=$($firstNode.status) (1=GENERATING/2=AWAITING_REVIEW)"

# ============================================================
# Section 3: GET workflow instance + chat history
# ============================================================
Write-Section "Section 3: GET /workflow/instance/$instId + chat history"
$I = (Call-Api GET "$BaseUrl/api/admin/workflow/instance/$instId" $hA).data
Assert-True ($I.id -eq $instId) 'inst.id_match' "id=$($I.id)"
Write-Host "  instance.chats.Count=$($I.chats.Count)"
$I.chats | Select-Object role, @{N='len';E={$_.content.Length}} | Format-Table -AutoSize | Out-String | Write-Host
Assert-True ($I.chats.Count -ge 1) 'inst.chats_has_ai_response' "chats=$($I.chats.Count)"

# ============================================================
# Section 4: POST chat (add user message)
# ============================================================
Write-Section "Section 4: POST /workflow/node/$nodeId/chat"
$chatBody = '{"content":"please rewrite outline in suspense style"}'
$r = Call-Api POST "$BaseUrl/api/admin/workflow/node/$nodeId/chat" $hA $chatBody
Assert-Code $r 0 'chat.send'
if ($r -and $r.data) {
    Assert-True ($r.data.chats.Count -gt $I.chats.Count) 'chat.count_incremented' "before=$($I.chats.Count) after=$($r.data.chats.Count)"
}

# ============================================================
# Section 5: review APPROVED
# ============================================================
Write-Section "Section 5: POST /workflow/node/$nodeId/review (decision=0 APPROVED)"
$reviewBody = '{"decision":0,"comment":"outline approved, proceed"}'
$r = Call-Api POST "$BaseUrl/api/admin/workflow/node/$nodeId/review" $hA $reviewBody
Assert-Code $r 0 'review.approved'
if ($r -and $r.data) {
    $reviewedNode = $r.data.nodes | Where-Object { $_.id -eq $nodeId } | Select-Object -First 1
    if ($reviewedNode) {
        Assert-True ($reviewedNode.status -eq 3) 'review.node_approved' "status=$($reviewedNode.status) (3=APPROVED)"
        Assert-True ($reviewedNode.latestReview.decision -eq 0) 'review.decision_saved' "decision=$($reviewedNode.latestReview.decision)"
    } else {
        Write-Skip 'review.node_lookup' 'node not in response.nodes'
    }
}

# ============================================================
# Section 6: REJECTED on next node
# ============================================================
Write-Section "Section 6: REJECTED test on detail/outline-2 node"
$I = (Call-Api GET "$BaseUrl/api/admin/workflow/instance/$instId" $hA).data
$nextNode = $I.nodes | Where-Object { $_.id -ne $nodeId -and $_.status -in @(1,2) } | Select-Object -First 1
if ($nextNode) {
    if ($nextNode.status -eq 1) {
        Write-Host "  nextNode status=GENERATING, triggering chat first ..."
        $cb = '{"content":"please refine into scenes"}'
        $tmp = Call-Api POST "$BaseUrl/api/admin/workflow/node/$($nextNode.id)/chat" $hA $cb
        if ($tmp -and $tmp.data) {
            $nextNode = $tmp.data.nodes | Where-Object { $_.id -eq $nextNode.id } | Select-Object -First 1
        }
    }
    if ($nextNode.status -eq 2) {
        $rb = '{"decision":1,"comment":"too coarse, more scenes needed"}'
        $r = Call-Api POST "$BaseUrl/api/admin/workflow/node/$($nextNode.id)/review" $hA $rb
        Assert-Code $r 0 'reject.decision'
        if ($r -and $r.data) {
            $n = $r.data.nodes | Where-Object { $_.id -eq $nextNode.id } | Select-Object -First 1
            Assert-True ($n.latestReview.decision -eq 1) 'reject.decision_saved' "decision=$($n.latestReview.decision)"
        }
    } else {
        Write-Skip 'reject.requires_status_2' "current_status=$($nextNode.status)"
    }
} else {
    Write-Skip 'reject.no_next_node' 'workflow already complete or single-node def'
}

# ============================================================
# Section 7: invalid state review + non-existent node
# ============================================================
Write-Section "Section 7: Error path tests"
$rb2 = '{"decision":0,"comment":"re-review"}'
$r = Call-Api POST "$BaseUrl/api/admin/workflow/node/$nodeId/review" $hA $rb2
if ($r -and $r.code -eq 6421) {
    Write-Case 'err.invalid_state_review' $true "code=6421 WORKFLOW_NODE_INVALID_STATE_FOR_REVIEW"
} elseif ($r -and $r.code -eq 0) {
    Write-Case 'err.invalid_state_review' $false "approved node re-review allowed (state machine gap) code=0"
} else {
    Write-Case 'err.invalid_state_review' $false "got code=$($r.code) msg=$($r.message)"
}

$rb3 = '{"decision":0,"comment":"ghost node"}'
$r = Call-Api POST "$BaseUrl/api/admin/workflow/node/9999999999999999/review" $hA $rb3
Assert-Code $r 6420 'err.not_found'

# ============================================================
# DB snapshot
# ============================================================
Write-Section "DB snapshot"
$dbReview = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_review WHERE deleted=0;").Trim()
$dbChat   = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_chat_message WHERE deleted=0;").Trim()
$dbInst   = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_instance WHERE deleted=0;").Trim()
$dbNode   = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_instance WHERE deleted=0;").Trim()
Write-Host "  workflow_instance:           $dbInst"
Write-Host "  workflow_node_instance:      $dbNode"
Write-Host "  workflow_node_review:        $dbReview"
Write-Host "  workflow_node_chat_message:  $dbChat"

$Script:ReportLines += "## DB snapshot"
$Script:ReportLines += "- workflow_instance: $dbInst"
$Script:ReportLines += "- workflow_node_instance: $dbNode"
$Script:ReportLines += "- workflow_node_review: $dbReview"
$Script:ReportLines += "- workflow_node_chat_message: $dbChat"

# ============================================================
# Final report
# ============================================================
Write-Host ""
Write-Host "=== verify-p3-$ModuleName summary ===" -ForegroundColor Cyan
Write-Host "  PASS: $($Script:Pass)  FAIL: $($Script:Fail)  SKIP: $($Script:Skip)"
$Script:ReportLines += "## summary"
$Script:ReportLines += "- PASS=$($Script:Pass) FAIL=$($Script:Fail) SKIP=$($Script:Skip)"

if (-not $KeepReport) {
    $reportDir = 'scripts/reports'
    if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Path $reportDir | Out-Null }
    $ts = Get-Date -Format 'yyyyMMdd-HHmmss'
    $reportPath = "$reportDir/.verify-p3-$ModuleName-$ts.md"
    $Script:ReportLines | Out-File -FilePath $reportPath -Encoding UTF8
    Write-Host "  report: $reportPath"
}

if ($Script:Fail -gt 0) { exit 1 } else { exit 0 }
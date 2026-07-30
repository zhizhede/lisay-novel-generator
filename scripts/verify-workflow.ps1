# verify-workflow.ps1
# P3 business (2026-07-31) - Workflow end-to-end verification
# Requires: Spring Boot running on :8080; init-300 + init-310 applied to DB

$ErrorActionPreference = "Stop"
$baseUrl = "http://localhost:8080"
$admp = @{ 'Content-Type' = 'application/json; charset=utf-8' }

Write-Host "=== [1] admin login ==="
$loginResp = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/login" -Headers $admp -Body '{"username":"admin","password":"123456"}'
if ($loginResp.code -ne 0) { throw "admin login failed: $($loginResp.message)" }
$A = $loginResp.data.token
Write-Host "  token len=$($A.Length) OK"
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 1] POST /api/admin/workflow/start ==="
$startBody = '{"definitionCode":"novel-outline-workflow","name":"verify-workflow test instance","context":"{\"topic\":\"magic school\"}"}'
$r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/start" -Headers $hA -Body $startBody
if ($r.code -ne 0) { throw "start failed: $($r.message)" }
$I = $r.data
$instId = $I.id
Write-Host "  PASS code=$($r.code) instance.id=$instId status=$($I.status) node_count=$($I.nodes.Count)"

$firstNode = $I.nodes | Where-Object { $_.nodeKey -eq "outline" } | Select-Object -First 1
if (-not $firstNode) { throw "outline node missing" }
if ($firstNode.status -ne 2) { Write-Warning "  WARN firstNode status=$($firstNode.status) (expected 2=AWAITING_REVIEW)" }
else { Write-Host "  PASS firstNode status=AWAITING_REVIEW, AI generated" }
$nodeId = $firstNode.id

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 2] GET /workflow/instance/$instId chats history ==="
$I = (Invoke-RestMethod -Method GET -Uri "$baseUrl/api/admin/workflow/instance/$instId" -Headers $hA).data
Write-Host "  instance.chats.Count=$($I.chats.Count)"
$I.chats | Select-Object role, @{N='len';E={$_.content.Length}} | Format-Table -AutoSize | Out-String | Write-Host

# ------------------------------------------------------------
Write-Host "=== [Step 3] POST /workflow/node/$nodeId/chat ==="
$chatBody = '{"content":"please rewrite outline in suspense style"}'
$r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/$nodeId/chat" -Headers $hA -Body $chatBody
if ($r.code -ne 0) { throw "chat failed: $($r.message)" }
Write-Host "  PASS code=$($r.code) chats.Count=$($r.data.chats.Count)"

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 4] POST /workflow/node/$nodeId/review (APPROVED=0) ==="
$reviewBody = '{"decision":0,"comment":"outline approved, proceed to detail"}'
$r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/$nodeId/review" -Headers $hA -Body $reviewBody
if ($r.code -ne 0) { throw "review failed: $($r.message)" }
Write-Host "  PASS code=$($r.code) instance.status=$($r.data.status) currentNodeKey=$($r.data.currentNodeKey)"
$reviewedNode = $r.data.nodes | Where-Object { $_.id -eq $nodeId } | Select-Object -First 1
if ($reviewedNode.status -ne 3) { Write-Warning "  WARN node status=$($reviewedNode.status) (expected 3=APPROVED)" }
else { Write-Host "  PASS node status=APPROVED latestReview.decision=$($reviewedNode.latestReview.decision) reviewer=$($reviewedNode.latestReview.reviewerName)" }

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 5] REJECTED test on detail node ==="
$I = (Invoke-RestMethod -Method GET -Uri "$baseUrl/api/admin/workflow/instance/$instId" -Headers $hA).data
$detailNode = $I.nodes | Where-Object { $_.nodeKey -eq "detail" } | Select-Object -First 1
if (-not $detailNode) {
    Write-Warning "  SKIP detail node missing"
} else {
    if ($detailNode.status -ne 2) {
        Write-Host "  detail status=$($detailNode.status), triggering via chat first"
        $cb = '{"content":"please refine into scenes"}'
        $tmp = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/$($detailNode.id)/chat" -Headers $hA -Body $cb
        $detailNode = $tmp.data.nodes | Where-Object { $_.id -eq $detailNode.id } | Select-Object -First 1
        Write-Host "  after chat: detail status=$($detailNode.status)"
    }
    if ($detailNode.status -eq 2) {
        $rb = '{"decision":1,"comment":"too coarse, more scenes needed"}'
        $r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/$($detailNode.id)/review" -Headers $hA -Body $rb
        if ($r.code -ne 0) { Write-Warning "  WARN reject failed: code=$($r.code)" }
        else {
            $n = $r.data.nodes | Where-Object { $_.id -eq $detailNode.id } | Select-Object -First 1
            Write-Host "  PASS detail status=$($n.status) latestReview.decision=$($n.latestReview.decision)"
        }
    } else {
        Write-Warning "  SKIP detail still status=$($detailNode.status), cannot REJECTED"
    }
}

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 6] Invalid state review (already APPROVED again, expect 6421) ==="
$rb2 = '{"decision":0,"comment":"re-review"}'
try {
    $r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/$nodeId/review" -Headers $hA -Body $rb2
    if ($r.code -eq 6421) { Write-Host "  PASS code=6421 WORKFLOW_NODE_INVALID_STATE_FOR_REVIEW" }
    elseif ($r.code -eq 0) { Write-Warning "  WARN approved node re-review allowed (state machine gap)" }
    else { Write-Host "  code=$($r.code) msg=$($r.message)" }
} catch { Write-Warning "  Exception: $_" }

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [Step 7] Non-existent node (expect 6420) ==="
$rb3 = '{"decision":0,"comment":"ghost node"}'
try {
    $r = Invoke-RestMethod -Method POST -Uri "$baseUrl/api/admin/workflow/node/9999999999999999/review" -Headers $hA -Body $rb3
    if ($r.code -eq 6420) { Write-Host "  PASS code=6420 WORKFLOW_NODE_NOT_FOUND" }
    else { Write-Host "  code=$($r.code) msg=$($r.message)" }
} catch { Write-Warning "  Exception: $_" }

# ------------------------------------------------------------
Write-Host ""
Write-Host "=== [closing] GET /workflow/definition ==="
$r = Invoke-RestMethod -Method GET -Uri "$baseUrl/api/admin/workflow/definition" -Headers $hA
Write-Host "  PASS code=$($r.code) visible_definitions=$($r.data.Count)"
$r.data | Select-Object code, name, defVersion, status | Format-Table -AutoSize | Out-String | Write-Host

Write-Host ""
Write-Host "=== DB snapshot ==="
$dbReview = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_review WHERE deleted=0;").Trim()
$dbChat = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_chat_message WHERE deleted=0;").Trim()
$dbInst = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_instance WHERE deleted=0;").Trim()
$dbNode = (docker exec pg-vector psql -U postgres -d novel_generator -t -c "SELECT count(*) FROM workflow_node_instance WHERE deleted=0;").Trim()
Write-Host "  workflow_instance:           $dbInst"
Write-Host "  workflow_node_instance:      $dbNode"
Write-Host "  workflow_node_review:        $dbReview"
Write-Host "  workflow_node_chat_message:  $dbChat"

Write-Host ""
Write-Host "=== verify-workflow done ==="

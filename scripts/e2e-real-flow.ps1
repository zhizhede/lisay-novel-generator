# Simulate frontend nextStep() exactly, including the bug we want to find
$base = "http://localhost:8080"
$tok = (Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -Body (@{username="test1"; password="123456"} | ConvertTo-Json -Compress) -ContentType 'application/json').data.token
$H = @{ Authorization = "Bearer $tok" }

# Step 1: project list
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-projects?current=1&size=100" -Method Get -Headers $H -UseBasicParsing
$plist = ($r.Content | ConvertFrom-Json).data
$PROJ = [int64]$plist.records[0].id
Write-Host "[1] projects: count=$($plist.records.Count), first projectId=$PROJ"

# Step 2: outline list
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-outlines?current=1&size=100" -Method Get -Headers $H -UseBasicParsing
$olist = ($r.Content | ConvertFrom-Json).data
Write-Host "[2] outlines: total=$($olist.total)"
$EXISTING_OUTLINE = $null
if ($olist.records.Count -gt 0) {
    $EXISTING_OUTLINE = [int64]($olist.records[0].id)
    Write-Host "    pick existing outlineId=$EXISTING_OUTLINE"
}

# Step 3: simulate ensureOutline - if no existing, auto-build
if (-not $EXISTING_OUTLINE) {
    $body = '{"projectId":' + $PROJ + ',"title":"auto","summary":""}'
    $r = Invoke-WebRequest -Uri "$base/api/client/novel/my-outlines" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
    $EXISTING_OUTLINE = [int64](($r.Content | ConvertFrom-Json).data)
    Write-Host "    auto-built outlineId=$EXISTING_OUTLINE"
}

# Step 4: chapter-outline list (what frontend loadChapterOutlines does)
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapter-outlines?current=1&size=100" -Method Get -Headers $H -UseBasicParsing
$colist = ($r.Content | ConvertFrom-Json).data
Write-Host "[3] chapter-outlines: total=$($colist.total)"
$EXISTING_CO = $null
$coUnderProj = @($colist.records | Where-Object { [int64]$_.projectId -eq $PROJ })
if ($coUnderProj.Count -gt 0) {
    $EXISTING_CO = [int64]$coUnderProj[0].id
    Write-Host "    pick existing coId=$EXISTING_CO (under projectId=$PROJ)"
}

# Step 5: simulate nextChapterNoOf
Write-Host ""
Write-Host "[4] simulate nextChapterNoOf:" -ForegroundColor Yellow
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters?current=1&size=1000" -Method Get -Headers $H -UseBasicParsing
$cpage = ($r.Content | ConvertFrom-Json).data
$underP = @($cpage.records | Where-Object { [int64]$_.projectId -eq $PROJ })
$maxN = 0
foreach ($c in $underP) { $n = [int]$c.chapterNo; if ($n -gt $maxN) { $maxN = $n } }
Write-Host "    chapters under projectId=$PROJ : count=$($underP.Count) maxChapterNo=$maxN"
Write-Host "    nextChapterNoOf returns: $($maxN + 1)"

# Step 6: chapter-outline chapterNo also matters
Write-Host ""
Write-Host "[5] simulate nextChapterNoOfForOutline:"
$maxCO = 0
foreach ($co in $coUnderProj) { $n = [int]$co.chapterNo; if ($n -gt $maxCO) { $maxCO = $n } }
Write-Host "    chapter-outlines under projectId=$PROJ : count=$($coUnderProj.Count) maxChapterNo=$maxCO"
Write-Host "    ensureChapterOutline would use chapterNo=$($maxCO + 1)"

Write-Host ""
Write-Host "[6] FRONTEND BUG: ensureChapterOutline currently reuses nextChapterNoOf which counts CHAPTERS, not outlines"
Write-Host "    If user has 5 chapters but 0 outlines, ensureChapterOutline creates chapterNo=6 outline"
Write-Host "    This works but is semantically wrong - chapterNo is outline's own counter"
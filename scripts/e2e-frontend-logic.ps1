# Simulate frontend nextChapterNoOf logic
$base = "http://localhost:8080"
$tok = (Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -Body (@{username="test1"; password="123456"} | ConvertTo-Json -Compress) -ContentType 'application/json').data.token
$H = @{ Authorization = "Bearer $tok" }

Write-Host "[simulate frontend nextChapterNoOf]" -ForegroundColor Yellow
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters?current=1&size=1000" -Method Get -Headers $H -UseBasicParsing
$page = ($r.Content | ConvertFrom-Json).data
Write-Host "  list size: $($page.size)  total: $($page.total)"
Write-Host "  records count: $($page.records.Count)"
$pid = "2085987667427332098"
$under = @($page.records | Where-Object { $_.projectId -eq $pid })
$maxNo = $under | ForEach-Object { [int]$_.chapterNo } | Measure-Object -Maximum
Write-Host "  filtered under projectId=$pid : count=$($under.Count) maxChapterNo=$($maxNo.Maximum)"
Write-Host "  nextChapterNoOf would return: $($maxNo.Maximum + 1)"

Write-Host ""
Write-Host "[Risk1] size=1000 truncation" -ForegroundColor Yellow
$countAll = $page.total
$countGot = $page.records.Count
if ($countAll -gt $countGot) {
    Write-Host "  RISK: total=$countAll got=$countGot, maxChapterNo may be wrong"
} else {
    Write-Host "  OK: all got"
}

Write-Host ""
Write-Host "[Risk2] check list endpoint supports projectId" -ForegroundColor Yellow
$r2 = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters?current=1&size=1000&projectId=$pid" -Method Get -Headers $H -UseBasicParsing
$page2 = ($r2.Content | ConvertFrom-Json).data
Write-Host "  with projectId param: total=$($page2.total) records=$($page2.records.Count)"

Write-Host ""
Write-Host "[Risk3] check if chapter list returns OTHER project chapters" -ForegroundColor Yellow
$otherProj = $page2.records | Where-Object { $_.projectId -ne $pid }
Write-Host "  other-project records: $($otherProj.Count) - SHOULD BE 0 (otherwise data leak)"
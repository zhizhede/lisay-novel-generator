# Deep validation: all branches the frontend actually walks
$ErrorActionPreference = 'Stop'
$base = "http://localhost:8080"

function Login([string]$u, [string]$p) {
    $r = Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -Body (@{username=$u; password=$p} | ConvertTo-Json -Compress) -ContentType 'application/json'
    if ($r.code -ne 0) { throw "login fail: $r" }
    return $r.data.token
}
function Hdr([string]$tok) { @{ Authorization = "Bearer $tok" } }
function Call([string]$M, [string]$P, [hashtable]$H, [string]$B = "") {
    if ($B) { $resp = Invoke-WebRequest -Uri "$base$P" -Method $M -Body $B -ContentType 'application/json' -Headers $H -UseBasicParsing -ErrorAction SilentlyContinue }
    else { $resp = Invoke-WebRequest -Uri "$base$P" -Method $M -Headers $H -UseBasicParsing -ErrorAction SilentlyContinue }
    return @{ code = [int]$resp.StatusCode; body = $resp.Content }
}
function TryX([string]$L, [scriptblock]$A) {
    Write-Host "[$L]" -ForegroundColor Yellow -NoNewline
    try { $r = & $A; Write-Host " OK" -ForegroundColor Green; return $r }
    catch { Write-Host " FAIL: $($_.Exception.Message)" -ForegroundColor Red; return $null }
}

$tok = Login "test1" "123456"
$H = Hdr $tok

$r = Call GET "/api/client/novel/my-projects?current=1&size=10" $H
$plist = ($r.body | ConvertFrom-Json).data
$proj = $plist.records[0].id
Write-Host "proj=$proj"
$PROJ_ID = [int64]$proj

# A1 auto-build outline
$OUTLINE_ID_A = TryX "A1 auto-build outline" {
    $body = '{"projectId":' + $PROJ_ID + ',"title":"auto-' + (Get-Random) + '","summary":""}'
    $x = Call POST "/api/client/novel/my-outlines" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# B1 auto-build chapter-outline
$CO_ID_B = TryX "B1 auto-build chapter-outline" {
    $body = '{"projectId":' + $PROJ_ID + ',"outlineId":' + $OUTLINE_ID_A + ',"chapterNo":1,"title":"co-auto-' + (Get-Random) + '","summary":""}'
    $x = Call POST "/api/client/novel/my-chapter-outlines" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# C1 chapter 1
$CHAP_C1 = TryX "C1 chapter 1" {
    $body = '{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID_B + ',"chapterNo":1,"title":"c1","content":"x"}'
    $x = Call POST "/api/client/novel/my-chapters" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# D1 list chapters - check nextChapterNoOf logic
Write-Host "D1 list chapters (for nextChapterNoOf)" -ForegroundColor Yellow
$r = Call GET "/api/client/novel/my-chapters?current=1&size=100" $H
$chapList = ($r.body | ConvertFrom-Json).data
Write-Host "  total=$($chapList.total)"

# D2 chapter 2
$CHAP_C2 = TryX "D2 chapter 2" {
    $body = '{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID_B + ',"chapterNo":2,"title":"c2","content":""}'
    $x = Call POST "/api/client/novel/my-chapters" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# E2 chapter-outline no summary
$CO_ID_E = TryX "E2 chapter-outline no summary" {
    $body = '{"projectId":' + $PROJ_ID + ',"outlineId":' + $OUTLINE_ID_A + ',"chapterNo":99,"title":"e2"}'
    $x = Call POST "/api/client/novel/my-chapter-outlines" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# F1 get detail
if ($CO_ID_E) {
    TryX "F1 get chapter-outline detail" {
        $r = Call GET "/api/client/novel/my-chapter-outlines/$CO_ID_E" $H
        if ($r.code -ne 200) { throw "HTTP $($r.code): $($r.body)" }
        $r.body
    }
}

# G1 list outlines
TryX "G1 list outlines by project" {
    $r = Call GET "/api/client/novel/my-outlines?current=1&size=10&projectId=$PROJ_ID" $H
    if ($r.code -ne 200) { throw "HTTP $($r.code): $($r.body)" }
    $r.body
}

# H1 material
$MAT_H = TryX "H1 create material" {
    $body = '{"projectId":' + $PROJ_ID + ',"code":"mat-' + (Get-Random) + '","title":"mat","type":"SETTING","content":"x"}'
    $x = Call POST "/api/client/novel/my-materials" $H $body
    if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
    [int64]($x.body | ConvertFrom-Json).data
}

# I1 update chapter
if ($CHAP_C1) {
    TryX "I1 update chapter" {
        $body = '{"title":"updated","content":"new content"}'
        $x = Call PUT "/api/client/novel/my-chapters/$CHAP_C1" $H $body
        if ($x.code -ne 200) { throw "HTTP $($x.code): $($x.body)" }
        $x.body
    }
}

Write-Host ""
Write-Host "====== OK: outline=$OUTLINE_ID_A co=$CO_ID_B chap1=$CHAP_C1 chap2=$CHAP_C2 coE=$CO_ID_E mat=$MAT_H ======" -ForegroundColor Cyan
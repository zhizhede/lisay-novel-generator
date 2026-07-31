# End-to-end verification: chapter + outline generation (P3 Day 3)
# Note: keep strings ASCII-safe to avoid encoding issues

$ErrorActionPreference = 'Continue'

# === 0: cleanup test data from prior runs ===
Write-Host "[0] cleanup prior test data"
cat 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/.cleanup-gen-test-data.sql' | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Select-Object -First 3

$loginBody = '{"username":"admin","password":"123456"}'
$login = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/login' `
    -Headers @{ 'Content-Type' = 'application/json; charset=utf-8' } `
    -Body $loginBody
$A = $login.data.token
Write-Host "[1] admin login OK token.len=$($A.Length)"

# === A: chapter generation ===
$chapterId = 9000000000000000003
Write-Host ""
Write-Host "[A] chapter generation test chapterId=$chapterId"

$reqBody = (@{ chapterId = $chapterId; userInput = "begin more tense" } | ConvertTo-Json)
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/chapters/generate' `
        -Headers @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' } `
        -Body $reqBody -TimeoutSec 120
    Write-Host "    code=$($r.code) message=$($r.message)"
    Write-Host "    versionId=$($r.data.versionId) versionTag=$($r.data.versionTag) wordCount=$($r.data.wordCount) status=$($r.data.status)"
    Write-Host "    contentLen=$($r.data.content.Length) modelCode=$($r.data.modelCode) costMillis=$($r.data.costMillis)"
} catch {
    $e = $_.Exception
    Write-Host "    HTTP ERROR: $($e.Message)"
    if ($e.Response) {
        $sr = New-Object System.IO.StreamReader($e.Response.GetResponseStream())
        $body = $sr.ReadToEnd()
        Write-Host "    body: $body"
    }
}

# === B: not-found chapter ===
Write-Host ""
Write-Host "[B] not-found chapter -> 6007"
$reqBody = (@{ chapterId = 9999999999 } | ConvertTo-Json)
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/chapters/generate' `
        -Headers @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' } `
        -Body $reqBody -TimeoutSec 30
    Write-Host "    code=$($r.code) message=$($r.message)"
} catch {
    $e = $_.Exception
    if ($e.Response) {
        $sr = New-Object System.IO.StreamReader($e.Response.GetResponseStream())
        $body = $sr.ReadToEnd()
        Write-Host "    body: $body"
    }
}

# === C: DB validation ===
Write-Host ""
Write-Host "[C] DB validation:"
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, chapter_no, status, current_version_id, current_version_tag, word_count FROM novel_chapter WHERE id = $chapterId;" 2>&1 | Select-Object -First 5
docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, chapter_id, version_tag, model_code, word_count, status FROM novel_chapter_version WHERE chapter_id = $chapterId ORDER BY id;" 2>&1 | Select-Object -First 8

# === D: outline generation ===
Write-Host ""
Write-Host "[D] outline generation test"
# Use a unique outline_id each run to avoid PK conflict
$randOutlineId = Get-Random -Minimum 7000000000000000001 -Maximum 7999999999999999999
$outlineRes = docker exec pg-vector psql -U postgres -d novel_generator -c "INSERT INTO novel_chapter_outline (id, project_id, outline_id, chapter_no, title, status, created_by, updated_by) VALUES ($randOutlineId, 2081796053283635201, 7000000000000000001, 1, 'test-outline', 0, 0, 0) RETURNING id;" 2>&1
Write-Host "    seed: $outlineRes"

# Extract new ID from output (PG psql -c format: "id | ..." or "   id   ----+---  NNNNN  (1 row)")
$coId = ($outlineRes -split "`n" | Select-String -Pattern '^\s+\d{10,}\s*$' | Select-Object -First 1)
if ($coId) {
    $coId = $coId.ToString().Trim()
}
Write-Host "    chapterOutlineId=$coId"

if ($coId -match '^\d+$') {
    Write-Host "[D.1] trigger outline generation"
    $reqBody = (@{ chapterOutlineId = [long]$coId; userInput = "thriller style" } | ConvertTo-Json)
    try {
        $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/chapter-outlines/generate' `
            -Headers @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' } `
            -Body $reqBody -TimeoutSec 120
        Write-Host "    code=$($r.code) versionTag=$($r.data.versionTag) status=$($r.data.status) summary=$($r.data.summary)"
        Write-Host "    keyScenes=$($r.data.keyScenes) costMillis=$($r.data.costMillis)"
    } catch {
        $e = $_.Exception
        Write-Host "    HTTP ERROR: $($e.Message)"
        if ($e.Response) {
            $sr = New-Object System.IO.StreamReader($e.Response.GetResponseStream())
            $body = $sr.ReadToEnd()
            Write-Host "    body: $body"
        }
    }
} else {
    Write-Host "    [SKIP] could not extract ID"
}

# === E: re-generation multi-version ===
Write-Host ""
Write-Host "[E] regenerate ch3 - multi-version check"
$reqBody = (@{ chapterId = $chapterId; userInput = "second generation" } | ConvertTo-Json)
try {
    $r = Invoke-RestMethod -Method POST -Uri 'http://localhost:8080/api/admin/novel/chapters/generate' `
        -Headers @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' } `
        -Body $reqBody -TimeoutSec 120
    Write-Host "    code=$($r.code) versionTag=$($r.data.versionTag) wordCount=$($r.data.wordCount)"
} catch {
    $e = $_.Exception
    Write-Host "    HTTP ERROR: $($e.Message)"
    if ($e.Response) {
        $sr = New-Object System.IO.StreamReader($e.Response.GetResponseStream())
        $body = $sr.ReadToEnd()
        Write-Host "    body: $body"
    }
}

docker exec pg-vector psql -U postgres -d novel_generator -c "SELECT id, version_tag, model_code, word_count FROM novel_chapter_version WHERE chapter_id = $chapterId ORDER BY id;" 2>&1 | Select-Object -First 8

Write-Host ""
Write-Host "[DONE] end-to-end verification complete"
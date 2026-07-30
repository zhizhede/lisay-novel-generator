# verify-export.ps1 - end-to-end test for chapter CRUD + txt/md export
# Project: 2081796053283635201; Chapters: 1+2 published (status=4), 3 draft (status=0)

$base = 'http://localhost:8080'
$projectId = 2081796053283635201
$ch1 = 9000000000000000001
$ch2 = 9000000000000000002
$ch3 = 9000000000000000003
$ver1 = 9000000000000000101
$ver2 = 9000000000000000102
$ver3 = 9000000000000000103

$hC = @{ 'Content-Type' = 'application/json; charset=utf-8' }
$R = Invoke-RestMethod -Method POST -Uri "$base/api/admin/login" -Headers $hC -Body '{"username":"admin","password":"123456"}'
$A = $R.data.token
$hA = @{ Authorization = "Bearer $A"; 'Content-Type' = 'application/json; charset=utf-8' }
Write-Host "token len: $($A.Length)"

function Test-Api($step, $desc, $scriptBlock) {
    Write-Host ""
    Write-Host "=== $step : $desc ==="
    try {
        & $scriptBlock
    } catch {
        Write-Host "EXC: $_"
    }
}

Test-Api '1' 'GET /api/admin/novel/projects/{id}/chapters (list all)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/projects/$projectId/chapters" -Headers $hA
    Write-Host "code=$($r.code) msg=$($r.message) count=$($r.data.Count)"
    $r.data | Select-Object id, chapterNo, title, status, currentVersionTag, wordCount | Format-Table -AutoSize
}

Test-Api '2' 'GET /api/admin/novel/projects/{id}/chapters?status=4 (filter published)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/projects/$projectId/chapters?status=4" -Headers $hA
    Write-Host "code=$($r.code) published_count=$($r.data.Count)"
    $r.data | Select-Object id, chapterNo, status | Format-Table -AutoSize
}

Test-Api '3' 'GET /api/admin/novel/chapters/{id} (detail with content)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/chapters/$ch1" -Headers $hA
    Write-Host "code=$($r.code) title=$($r.data.title) contentLen=$($r.data.content.Length)"
    Write-Host "content preview: $($r.data.content.Substring(0, [Math]::Min(30, $r.data.content.Length)))..."
}

Test-Api '4' 'GET /api/admin/novel/chapters/{ch3}/versions (chapter 3 versions)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/chapters/$ch3/versions" -Headers $hA
    Write-Host "code=$($r.code) versions_count=$($r.data.Count)"
    $r.data | Select-Object id, chapterId, versionTag, wordCount, modelCode | Format-Table -AutoSize
}

Test-Api '5' 'GET /api/admin/novel/versions/{ver2} (version detail with content)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/versions/$ver2" -Headers $hA
    Write-Host "code=$($r.code) chapterId=$($r.data.chapterId) contentLen=$($r.data.content.Length)"
    Write-Host "modelCode=$($r.data.modelCode) wordCount=$($r.data.wordCount)"
}

Test-Api '6' 'GET /api/admin/novel/projects/{id}/export?format=txt (download txt)' {
    $r = Invoke-WebRequest -Method GET -Uri "$base/api/admin/novel/projects/$projectId/export?format=txt" -Headers $hA -OutFile 'scripts/.export.txt' -PassThru
    Write-Host "status=$($r.StatusCode) contentType=$($r.Headers['Content-Type']) disp=$($r.Headers['Content-Disposition'])"
    $len = (Get-Item 'scripts/.export.txt').Length
    Write-Host "file size: $len bytes"
    Get-Content 'scripts/.export.txt' -Encoding utf8 -Head 10
}

Test-Api '7' 'GET .../export?format=md (download markdown)' {
    $r = Invoke-WebRequest -Method GET -Uri "$base/api/admin/novel/projects/$projectId/export?format=md" -Headers $hA -OutFile 'scripts/.export.md' -PassThru
    Write-Host "status=$($r.StatusCode) contentType=$($r.Headers['Content-Type']) disp=$($r.Headers['Content-Disposition'])"
    $len = (Get-Item 'scripts/.export.md').Length
    Write-Host "file size: $len bytes"
    Get-Content 'scripts/.export.md' -Encoding utf8 -Head 8
}

Test-Api '8' 'export with status=2 (no chapter match) -> 6702' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/projects/$projectId/export?format=txt&status=2" -Headers $hA
    Write-Host "code=$($r.code) msg=$($r.message)"
}

Test-Api '9' 'export with format=pdf (invalid format) -> 6701' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/projects/$projectId/export?format=pdf" -Headers $hA
    Write-Host "code=$($r.code) msg=$($r.message)"
}

Test-Api '10' 'GET /api/admin/novel/chapters/9999 (not found -> 6007)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/chapters/9999" -Headers $hA
    Write-Host "code=$($r.code) msg=$($r.message)"
}

Test-Api '11' 'GET /api/admin/novel/versions/9999 (not found -> 6008)' {
    $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/versions/9999" -Headers $hA
    Write-Host "code=$($r.code) msg=$($r.message)"
}

Test-Api '12' 'export project 999999 (not found -> 6001)' {
    try {
        $r = Invoke-RestMethod -Method GET -Uri "$base/api/admin/novel/projects/999999/export?format=txt" -Headers $hA
        Write-Host "code=$($r.code) msg=$($r.message)"
    } catch {
        Write-Host "EXC: $($_.Exception.Response.StatusCode)"
        $s = (New-Object System.IO.StreamReader $_.Exception.Response.GetResponseStream()).ReadToEnd()
        Write-Host "BODY: $s"
    }
}

Write-Host ""
Write-Host "=== DB snapshot ==="
docker exec pg-vector psql -U postgres -d novel_generator -c 'SELECT id, chapter_no, status, current_version_id FROM novel_chapter WHERE project_id = 2081796053283635201 ORDER BY chapter_no;' 2>&1 | Out-Null
& docker exec pg-vector psql -U postgres -d novel_generator -c 'SELECT id, chapter_no, status, current_version_id FROM novel_chapter WHERE project_id = 2081796053283635201 ORDER BY chapter_no;'
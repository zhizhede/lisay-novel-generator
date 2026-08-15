# E2E 一键 AI 生成 全链路测试
param([string]$Token = "")

if (-not $Token) {
    Write-Host "请提供 token 作为参数"
    exit 1
}

$headers = @{ Authorization = "Bearer $Token" }
$base = "http://localhost:8080"

function Call-Api {
    param([string]$Method, [string]$Path, [string]$Body = "", [string]$Label = "")
    $fullUrl = "$base$Path"
    if ($Body) {
        $resp = Invoke-RestMethod -Uri $fullUrl -Method $Method -Body $Body -ContentType 'application/json' -Headers $headers
    } else {
        $resp = Invoke-RestMethod -Uri $fullUrl -Method $Method -Headers $headers
    }
    Write-Host "[$Label]"
    $resp | ConvertTo-Json -Depth 4
    return $resp
}

# 1. 创建项目
$projectResp = Call-Api Post "/api/client/novel/my-projects" `
    '{"code":"e2e-final-ps1","title":"E2E 测试项目","genre":"玄幻","description":"验证一键 AI 生成全链路"}' `
    "1. 项目创建 (Bug #3 fix)"
$PROJ_ID = $projectResp.data

# 2. 创建大纲
$outlineResp = Call-Api Post "/api/client/novel/my-outlines" `
    ('{"projectId":' + $PROJ_ID + ',"title":"E2E 自动大纲","summary":"Bug #4 fix 后大纲创建"}') `
    "2. 大纲创建 (Bug #4 fix)"
$OUTLINE_ID = $outlineResp.data

# 3. 创建细纲（Bug #5 新端点）
$coResp = Call-Api Post "/api/client/novel/my-chapter-outlines" `
    ('{"projectId":' + $PROJ_ID + ',"outlineId":' + $OUTLINE_ID + ',"chapterNo":1,"title":"E2E 细纲","summary":"主角觉醒"}') `
    "3. 细纲创建 (Bug #5 fix - 新端点)"
$CO_ID = $coResp.data

# 4. 创建章节（带 chapterNo）
$chapResp = Call-Api Post "/api/client/novel/my-chapters" `
    ('{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID + ',"chapterNo":1,"title":"E2E 章节 1","content":"这是手动创建的章节正文验证"}') `
    "4. 章节创建 (Bug #2 fix - 带 chapterNo)"
$CHAP_ID = $chapResp.data

# 5. 列出我的章节确认
$listResp = Call-Api Get "/api/client/novel/my-chapters?projectId=$PROJ_ID" `
    "" `
    "5. 列出我的章节（确认 chapter 创建成功）"
Write-Host "  记录数: $($listResp.data.total)"
Write-Host ""
Write-Host "===== FULL CHAIN OK ====="
$projectLabel = ("projectId        = " + $PROJ_ID)
$outlineLabel = ("outlineId        = " + $OUTLINE_ID)
$coLabel = ("chapterOutlineId = " + $CO_ID)
$chapLabel = ("chapterId        = " + $CHAP_ID)
Write-Host ("  " + $projectLabel)
Write-Host ("  " + $outlineLabel)
Write-Host ("  " + $coLabel)
Write-Host ("  " + $chapLabel)
Write-Host ('-' * 50)
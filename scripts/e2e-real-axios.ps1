# E2E 真实模拟前端 axios 拦截器 (unwrap body.data)
# 模拟 request.ts:124 的逻辑: if code === 0 return body.data
$ErrorActionPreference = 'Stop'
$base = "http://localhost:8080"

function Login([string]$u, [string]$p) {
    $r = Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -Body (@{username=$u; password=$p} | ConvertTo-Json -Compress) -ContentType 'application/json'
    if ($r.code -ne 0) { throw "登录失败: $r" }
    return $r.data.token
}

function Unwrap-Resp([string]$respJson, [string]$label) {
    $obj = $respJson | ConvertFrom-Json
    Write-Host "[$label] code=$($obj.code) msg=$($obj.message)" -ForegroundColor $(if ($obj.code -eq 0) { "Green" } else { "Red" })
    if ($obj.code -eq 0) {
        Write-Host "  unwrapped-data-type: $($obj.data.GetType().Name)"
        return $obj.data
    } else {
        Write-Host "  raw: $respJson"
        throw "后端拒绝: $label"
    }
}

function Call-Unwrapped([string]$Method, [string]$Path, [hashtable]$Headers, [string]$Body = "", [string]$Label = "") {
    if ($Body) {
        $resp = Invoke-WebRequest -Uri "$base$Path" -Method $Method -Body $Body -ContentType 'application/json' -Headers $Headers -UseBasicParsing
    } else {
        $resp = Invoke-WebRequest -Uri "$base$Path" -Method $Method -Headers $Headers -UseBasicParsing
    }
    $json = $resp.Content
    return Unwrap-Resp $json $Label
}

Write-Host "====== 真实模拟前端 axios 拦截器 E2E ======" -ForegroundColor Cyan

# 1. 登录
$tok = Login "test1" "123456"
$hdr = @{ Authorization = "Bearer $tok" }
Write-Host "登录成功 tok长度: $($tok.Length)"

# 2. 列项目 (用户有 1 个已选的项目)
$projList = Call-Unwrapped GET "/api/client/novel/my-projects?current=1&size=10" $hdr "" "list-projects"
Write-Host "  项目数: $($projList.records.Count)"
$proj = $projList.records[0].id
Write-Host "  选 projectId=$proj" -ForegroundColor Yellow

# 3. 创建大纲 (Bug #4 修复验证)
$projId = [int64]$proj
$outlineData = Call-Unwrapped POST "/api/client/novel/my-outlines" $hdr `
    ('{"projectId":' + $projId + ',"title":"E2E真实测试大纲-' + (Get-Random) + '","summary":"测试"}') `
    "create-outline"
Write-Host "  unwrap 后 type: $($outlineData.GetType().Name)" -ForegroundColor Yellow
$outlineId = [int64]$outlineData
Write-Host "  outlineId=$outlineId"

# 4. 创建细纲 (Bug #5 修复验证)
$coData = Call-Unwrapped POST "/api/client/novel/my-chapter-outlines" $hdr `
    ('{"projectId":' + $projId + ',"outlineId":' + $outlineId + ',"chapterNo":1,"title":"E2E真实测试细纲","summary":"主角觉醒"}') `
    "create-chapter-outline"
$coId = [int64]$coData
Write-Host "  chapterOutlineId=$coId"

# 5. 创建章节 (Bug #2 修复验证)
$chapData = Call-Unwrapped POST "/api/client/novel/my-chapters" $hdr `
    ('{"projectId":' + $projId + ',"chapterOutlineId":' + $coId + ',"chapterNo":1,"title":"E2E真实测试章节","content":"正文"}') `
    "create-chapter"
$chapId = [int64]$chapData
Write-Host "  chapterId=$chapId"

Write-Host ""
Write-Host "====== 全链路通过 ======" -ForegroundColor Green
Write-Host "  projectId=$projId"
Write-Host "  outlineId=$outlineId"
Write-Host "  chapterOutlineId=$coId"
Write-Host "  chapterId=$chapId"
# E2E: 模拟 frontend nextStep() 的实际调用顺序
# 测试目标: 一个全新用户，模拟"留空细纲 + 留空大纲 + 选 chapter 类型"，看会撞哪些约束
$ErrorActionPreference = 'Stop'
$base = "http://localhost:8080"

$rand = Get-Random -Minimum 100000 -Maximum 999999
$u = "testflow$rand"
Write-Host "====== Flow simulation: $u ======"

# 1. 注册+登录
$r = Invoke-RestMethod -Uri "$base/api/auth/register" -Method Post -Body (@{username=$u; password="Test1234"; confirmPassword="Test1234"} | ConvertTo-Json -Compress) -ContentType 'application/json'
Write-Host "register: code=$($r.code) msg=$($r.message)"
$tok = (Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -Body (@{username=$u; password="Test1234"} | ConvertTo-Json -Compress) -ContentType 'application/json').data.token
$H = @{ Authorization = "Bearer $tok" }

# 2. 创项目 (前端 ensureProject 路径)
$projCode = "flow-$rand"
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-projects" -Method Post -Body ('{"code":"' + $projCode + '","title":"flow test","genre":"玄幻","description":""}') -ContentType 'application/json' -Headers $H -UseBasicParsing
$projResp = $r.Content | ConvertFrom-Json
$PROJ_ID = [int64]$projResp.data
Write-Host "[1] ensureProject -> projectId=$PROJ_ID"

# 3. 创大纲 (前端 ensureOutline 路径)
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-outlines" -Method Post -Body ('{"projectId":' + $PROJ_ID + ',"title":"flow outline","summary":""}') -ContentType 'application/json' -Headers $H -UseBasicParsing
$outResp = $r.Content | ConvertFrom-Json
$OUTLINE_ID = [int64]$outResp.data
Write-Host "[2] ensureOutline -> outlineId=$OUTLINE_ID"

# 4. 创细纲 (前端 ensureChapterOutline - 走 createMyChapterOutline 路径)
#    关键：chapterNo 必须算 max+1，避免撞唯一约束
$body = '{"projectId":' + $PROJ_ID + ',"outlineId":' + $OUTLINE_ID + ',"chapterNo":1,"title":"flow co 1","summary":""}'
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapter-outlines" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
$coResp = $r.Content | ConvertFrom-Json
if ($coResp.code -ne 0) { Write-Host "[3] ensureChapterOutline FAIL: $($coResp.message)" -ForegroundColor Red; return }
$CO_ID = [int64]$coResp.data
Write-Host "[3] ensureChapterOutline -> coId=$CO_ID"

# 5. 创章节 1
$body = '{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID + ',"chapterNo":1,"title":"flow c1","content":""}'
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
$cResp = $r.Content | ConvertFrom-Json
if ($cResp.code -ne 0) { Write-Host "[4] create chapter 1 FAIL: $($cResp.message)" -ForegroundColor Red }
$CHAP_ID = [int64]$cResp.data
Write-Host "[4] create chapter 1 -> chapId=$CHAP_ID"

# 6. 创章节 2 (chapterNo=2)
$body = '{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID + ',"chapterNo":2,"title":"flow c2","content":""}'
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
$cResp2 = $r.Content | ConvertFrom-Json
if ($cResp2.code -ne 0) { Write-Host "[5] create chapter 2 FAIL: $($cResp2.message)" -ForegroundColor Red }
$CHAP_ID2 = [int64]$cResp2.data
Write-Host "[5] create chapter 2 -> chapId=$CHAP_ID2"

# 7. 模拟"再点一次开始生成"——又一遍 ensureProject/Outline/ChapterOutline，但新建另一条细纲
# 关键！前端能不能正确创建第 2 条细纲 (chapterNo=2)
$body = '{"projectId":' + $PROJ_ID + ',"outlineId":' + $OUTLINE_ID + ',"chapterNo":2,"title":"flow co 2","summary":""}'
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapter-outlines" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
$coResp2 = $r.Content | ConvertFrom-Json
if ($coResp2.code -ne 0) { Write-Host "[6] create co 2 FAIL: $($coResp2.message)" -ForegroundColor Red }
$CO_ID2 = [int64]$coResp2.data
Write-Host "[6] create co 2 -> coId=$CO_ID2"

# 8. 再创第 3 章
$body = '{"projectId":' + $PROJ_ID + ',"chapterOutlineId":' + $CO_ID2 + ',"chapterNo":3,"title":"flow c3","content":""}'
$r = Invoke-WebRequest -Uri "$base/api/client/novel/my-chapters" -Method Post -Body $body -ContentType 'application/json' -Headers $H -UseBasicParsing
$cResp3 = $r.Content | ConvertFrom-Json
if ($cResp3.code -ne 0) { Write-Host "[7] create c3 FAIL: $($cResp3.message)" -ForegroundColor Red }
$CHAP_ID3 = [int64]$cResp3.data
Write-Host "[7] create c3 -> chapId=$CHAP_ID3"

Write-Host ""
Write-Host "====== Flow result: $u ======" -ForegroundColor Cyan
Write-Host "  projectId=$PROJ_ID"
Write-Host "  outlineId=$OUTLINE_ID"
Write-Host "  coId1=$CO_ID (chapterNo=1)"
Write-Host "  coId2=$CO_ID2 (chapterNo=2)"
Write-Host "  chap1=$CHAP_ID (chapterNo=1)"
Write-Host "  chap2=$CHAP_ID2 (chapterNo=2)"
Write-Host "  chap3=$CHAP_ID3 (chapterNo=3)"
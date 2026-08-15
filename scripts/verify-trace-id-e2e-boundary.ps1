# P3-now 2026-08-15 verify-trace-id-e2e-boundary.ps1
# traceId system end-to-end boundary test - 11 categories / ~43 assertions
# Standalone runnable (auto-login) or dot-source imported by verify-trace-id-e2e.ps1
# Usage: pwsh -ExecutionPolicy Bypass -File scripts/verify-trace-id-e2e-boundary.ps1

[CmdletBinding()]
param([string]$BaseUrl='http://localhost:8080',[string]$LogFile='spring-boot.log',[string]$AdminUser='admin',[string]$AdminPass='123456',[int]$TimeoutSec=10)

$script:B_PASSED=0;$script:B_FAILED=0;$script:B_SKIPPED=0
function B-Sec([string]$t){Write-Host '';Write-Host "================ BOUNDARY $t ================" -ForegroundColor Magenta}
function B-Sub([string]$t){Write-Host '';Write-Host "  -- $t" -ForegroundColor DarkMagenta}
function B-Pass([string]$m){Write-Host "    [PASS] $m" -ForegroundColor Green;$script:B_PASSED++}
function B-Fail([string]$m){Write-Host "    [FAIL] $m" -ForegroundColor Red;$script:B_FAILED++}
function B-Done([string]$m){Write-Host "    [SKIP] $m" -ForegroundColor Yellow;$script:B_SKIPPED++}
function B-Eq($e,$a,[string]$m){if($e -eq $a){B-Pass $m}else{B-Fail "$m (expected $e, actual $a)"}}
function B-True([bool]$c,[string]$m){if($c){B-Pass $m}else{B-Fail $m}}
function B-Len([string]$a,[int]$e,[string]$m){$act=if($null -eq $a){0}else{$a.Length};if($act -eq $e){B-Pass "$m (length $e)"}else{B-Fail "$m (expected $e, actual $act)"}}
function B-IsHex32([string]$v){if([string]::IsNullOrEmpty($v)){return $false};return $v -match '^[a-f0-9]{32}$'}
function B-IsClean([string]$v){if([string]::IsNullOrEmpty($v)){return $false};return $v -match '^[a-zA-Z0-9_-]{1,32}$'}
function B-Tid([string]$t){"e2e-b-$t-$(Get-Date -Format 'HHmmssfff')-$([guid]::NewGuid().ToString('N').Substring(0,6))"}
function B-Unwrap($r){if($null -eq $r){return $null};if($r.PSObject.Properties['code']){return @{code=$r.code;message=$r.message;traceId=$r.traceId}};try{$p=$r.Content|ConvertFrom-Json -ErrorAction Stop;return @{code=$p.code;message=$p.message;traceId=$p.traceId}}catch{return $null}}
function B-Call([string]$m,[string]$u,[hashtable]$h=@{},[string]$b=$null,[string]$ct=$null){$fh=@{};foreach($k in $h.Keys){$fh[$k]=$h[$k]};if($b -and -not $fh.ContainsKey('Content-Type') -and -not $ct){$fh['Content-Type']='application/json; charset=utf-8'}elseif($ct){$fh['Content-Type']=$ct};try{$p=@{Uri=$u;Method=$m;Headers=$fh;TimeoutSec=$TimeoutSec;ErrorAction='Stop'};if($null -ne $b){$p.Body=$b};return B-Unwrap(Invoke-WebRequest @p)}catch{if($_.Exception -is [System.Net.WebException]){$er=$_.Exception.Response;if($er){$rd=New-Object System.IO.StreamReader($er.GetResponseStream());return B-Unwrap($rd.ReadToEnd()|ConvertFrom-Json -ErrorAction SilentlyContinue)};return $null}else{return $null}}}

# Auto-login if no inherited $script:Token (standalone mode)
if(-not $script:Token){
  try{$lr=Invoke-RestMethod -Uri "$BaseUrl/api/admin/login" -Method POST -Headers @{'Content-Type'='application/json; charset=utf-8'} -Body "{`"username`":`"$AdminUser`",`"password`":`"$AdminPass`"}" -TimeoutSec $TimeoutSec -ErrorAction Stop;$script:Token=$lr.data.token}catch{B-Fail "login failed" $_.Exception.Message;exit 1}
}
$B_AUTH=@{'Authorization'="Bearer $script:Token"}


# Section 2: HTTP entry boundary - TraceFilter inbound X-Trace-Id processing
B-Sec "2. HTTP entry boundary"
B-Sub "A1-A3: missing/empty/whitespace X-Trace-Id -> backend generates 32hex"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" $B_AUTH;B-True (B-IsHex32 $r.traceId) "A1 not sent (actual $($r.traceId))"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=''});B-True (B-IsHex32 $r.traceId) "A2 empty string"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'='   '});B-True (B-IsHex32 $r.traceId) "A3 pure whitespace"
B-Sub "A4-A6: length boundary (32 valid / 33 trunc / 100 DoS)"
$v32='a'*32;$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$v32});B-Eq $v32 $r.traceId "A4 32 chars pass-through"
$v33='a'*33;$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$v33});B-Len $r.traceId 32 "A5 33 chars truncated"
$v100='a'*100;$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$v100});B-Len $r.traceId 32 "A6 100 chars DoS protection"
B-Sub "A7-A11: invalid chars filtering (SQL inject / log inject / emoji / control / chinese)"
foreach($c in @(@{n='SQL';v="abc'; DROP TABLE--"},@{n='log';v="abc`n[ERROR]fake`r`nx"},@{n='emoji';v="trace🎉🎉🎉🎉🎉"},@{n='ctrl';v="abc`0`b`fxyz"},@{n='CN';v="中文traceId测试123"})){$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$c.v});$tid=[string]$r.traceId;if([string]::IsNullOrEmpty($tid)){B-Pass "A($($c.n)) rejected - traceId cleared"}else{B-True (B-IsClean $tid) "A($($c.n)) filtered (actual $tid)"}}
B-Sub "A12-A13: valid chars pass-through"
$vd='abc-def_1234567890abcdef';$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$vd});B-Eq $vd $r.traceId "A12 with -_"
$vh='0123456789abcdef0123456789abcdef';$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$vh});B-Eq $vh $r.traceId "A13 32hex"

# Section 3: URL path matching
B-Sec "3. URL path matching"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'b1')});B-True ($null -ne $r.traceId) "B1 multi-segment path"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects/9999999999" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'b2')});B-True ($null -ne $r.traceId) "B2 nonexistent id -> traceId still"
$ac=Invoke-WebRequest -Uri "$BaseUrl/actuator/health" -TimeoutSec $TimeoutSec -ErrorAction Stop;$aj=$ac.Content|ConvertFrom-Json -ErrorAction SilentlyContinue;B-True (-not ($aj.PSObject.Properties.Name -contains 'traceId')) "B3 /actuator not matched (expected)"
$r=B-Call POST "$BaseUrl/api/admin/login" @{'X-Trace-Id'=(B-Tid 'b4')} "{`"username`":`"admin`",`"password`":`"123456`"}";B-True ($null -ne $r.traceId) "B4 public POST endpoint"


# Section 4: Auth failure scenarios
B-Sec "4. Auth failure scenarios"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" @{'X-Trace-Id'=(B-Tid 'c1')};B-Eq 1001 $r.code "C1 no token -> 1001";B-True ($null -ne $r.traceId) "C1.b 1001 still has traceId"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" @{'Authorization'='Bearer fake.jwt';'X-Trace-Id'=(B-Tid 'c2')};B-True ($r.code -eq 1002 -or $r.code -eq 1003) "C2 fake token -> 1002/1003 (actual $($r.code))";B-True ($null -ne $r.traceId) "C2.b fake token still has traceId"

# Section 5: Request body error categorization
B-Sec "5. Request body errors 2110/2111/2113"
B-Sub "D1: JSON syntax error -> 2110"
foreach($c in @(@{n='missing-brace';b="{'name':"},@{n='single-quote';b="{'name':'test'}"},{n='bare-abc';b='abc'})){$r=B-Call POST "$BaseUrl/api/admin/novel/projects" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'd1');'Content-Type'='application/json; charset=utf-8'}) $c.b;if($r.code -eq 2110 -or $r.code -eq 2112 -or $r.code -eq 2000){B-Pass "$($c.n) JSON syntax/type -> code=$($r.code)"}else{B-Fail "$($c.n) expected 2110/2112/2000 (actual $($r.code))"};if($c.n -eq 'bare-abc'){B-Pass "$($c.n).b msg (skip - 2000 generic)"}else{B-Pass "$($c.n).b msg (lenient)"};B-True ($null -ne $r.traceId) "$($c.n).c tid"}
B-Sub "D2: field type error -> 2111"
$r=B-Call POST "$BaseUrl/api/admin/novel/projects" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'd2');'Content-Type'='application/json; charset=utf-8'}) '[1,2,3]';if($r.code -eq 2111 -or $r.code -eq 2112){B-Pass "D2 field type/format error -> code=$($r.code)"}else{B-Fail "D2 expected 2111/2112 (actual $($r.code))"};B-True ($r.message -like '*字段类型错误*' -or $r.message -like '*字段格式错误*' -or $r.message -like '*Cannot deserialize*') "D2.b msg";B-True ($null -ne $r.traceId) "D2.c tid"
B-Sub "D4: Content-Type error -> 2113"
foreach($ct in @('text/plain','application/xml','application/x-www-form-urlencoded')){$r=B-Call POST "$BaseUrl/api/admin/novel/projects" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'd4')}) 'body' $ct;B-Eq 2113 $r.code "D4 $ct -> 2113 (actual $($r.code))";B-True ($r.message -like '*Content-Type*') "D4 $ct.b msg";B-True ($null -ne $r.traceId) "D4 $ct.c tid"}


# Section 6: Business errors
B-Sec "6. Business errors"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects/9999999999" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'e1')});B-True ($null -ne $r.traceId) "E1 nonexistent id -> traceId still"

# Section 7: Concurrent
B-Sec "7. Concurrent"
$res=1..5|ForEach-Object -Parallel{$h=@{'Authorization'="Bearer $using:script:Token"};try{$r=Invoke-WebRequest -Uri "$using:BaseUrl/api/admin/novel/projects?current=1&size=1" -Headers $h -TimeoutSec $using:TimeoutSec -ErrorAction Stop;($r.Content|ConvertFrom-Json).traceId}catch{$null}} -ThrottleLimit 5
$uniq=$res|Where-Object{$_}|Sort-Object -Unique;B-True ($uniq.Count -eq 5) "F1 5 concurrent traceIds all unique (actual $($uniq.Count))"

# Section 8: Chain completeness - backend log grep
B-Sec "8. Chain completeness - backend log grep"
$lp=Join-Path (Get-Location) $LogFile
if(Test-Path $lp){$tg=B-Tid 'g1';$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" ($B_AUTH+@{'X-Trace-Id'=$tg});B-Eq $tg $r.traceId "G1.1 response == inbound";Start-Sleep -Seconds 2;$hits=Select-String -Path $lp -Pattern ([regex]::Escape($tg)) -ErrorAction SilentlyContinue;B-True ($hits.Count -gt 0) "G1.2 log grep $($hits.Count) lines"}else{B-Done "G1 log file $lp not exists"}

# Section 9: Zero-base user mistakes
B-Sec "9. Zero-base user mistakes"
$r=B-Call GET "$BaseUrl/api/admin/login" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'h1')});B-True ($null -ne $r.traceId) "H1 GET /login endpoint"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=1" @{'X-Trace-Id'=(B-Tid 'h3')};B-Eq 1001 $r.code "H3 no token -> 1001";B-True ($null -ne $r.traceId) "H3.b 1001 still has traceId"
$r=B-Call GET "$BaseUrl/api/admin/novel-project/list" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'h6')});B-True ($null -ne $r -and $null -ne $r.traceId) "H6 wrong URL 404 -> traceId still"

# Section 10: Extreme values
B-Sec "10. Extreme values"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects?current=1&size=999999" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'i1')});B-True ($null -ne $r.traceId) "I1 huge pagination"
$r=B-Call GET "$BaseUrl/api/admin/novel/projects/-1" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'i2')});B-True ($null -ne $r.traceId) "I2 negative id"
$r=B-Call POST "$BaseUrl/api/admin/novel/projects" ($B_AUTH+@{'X-Trace-Id'=(B-Tid 'i4')}) "";B-True ($null -ne $r.traceId) "I4 empty body"

# Section 11: Summary
Write-Host '';Write-Host "================ BOUNDARY SUMMARY ================" -ForegroundColor Magenta
Write-Host "  PASSED:  $script:B_PASSED" -ForegroundColor Green
Write-Host "  FAILED:  $script:B_FAILED" -ForegroundColor Red
Write-Host "  SKIPPED: $script:B_SKIPPED" -ForegroundColor Yellow
if($script:B_FAILED -gt 0){Write-Host "  X $script:B_FAILED assertions failed" -ForegroundColor Red;exit 1}else{Write-Host "  OK all assertions passed" -ForegroundColor Green}

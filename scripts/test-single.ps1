# =====================================================================
#  test-single.ps1 —— 跑单个 JUnit 测试类
#  用途：改了某个类后快速验证
#  用法：
#    .\scripts\test-single.ps1 -TestClass com.zzdzz.ai.skill.registry.SkillRegistryTest
#    .\scripts\test-single.ps1 -TestClass com.zzdzz.ai.skill.registry.SkillRegistryTest#method1
#    .\scripts\test-single.ps1 -TestClass SkillRegistryTest   （自动按类名匹配）
#  备注：mvn -Dtest 支持通配符 com.zzdzz.ai.skill.*
# =====================================================================
param(
    [Parameter(Mandatory = $true)]
    [string]$TestClass
)

$ErrorActionPreference = 'SilentlyContinue'  # 关键：Stop 会被 mvn.cmd 的 stderr 触发中断
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

function Step($title, $color = 'Cyan') {
    Write-Host ''
    Write-Host ('========== {0} ==========' -f $title) -ForegroundColor $color
}

# 简写补全：用户输入 SkillRegistryTest（无 .）时，按类名模糊匹配
$arg = $TestClass
if (-not $TestClass.Contains('.')) {
    $arg = '*' + $TestClass + '*'
    Step ('简写模式：按 -Dtest={0} 模糊匹配' -f $arg) 'Yellow'
}

Step ('run test: {0}' -f $arg)
$sw = [Diagnostics.Stopwatch]::StartNew()

# 日志文件路径：把 . 换成 _，避免 Windows 路径非法
$logName = ('test-{0}.log' -f ($arg -replace '[\.\*\?]', '_'))
$mvnArg = ('-Dtest={0}' -f $arg)   # 用单引号字面量 + -f 格式化，彻底避免 inline 双引号
& mvn test -B $mvnArg 2>&1 | Tee-Object -FilePath $logName
$code = $LASTEXITCODE
$sw.Stop()

Step ('end  code={0}  elapsed={1}ms  log={2}' -f $code, $sw.ElapsedMilliseconds, $logName)
if ($code -ne 0) {
    Write-Host ('[FAIL] {0} FAILED' -f $arg) -ForegroundColor Red
    exit $code
}
Write-Host ('[PASS] {0} OK' -f $arg) -ForegroundColor Green
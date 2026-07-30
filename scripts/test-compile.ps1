# =====================================================================
#  test-compile.ps1 —— 最快的语法/依赖错误检查
#  用途：只跑 mvn test-compile（含 test 源码），不执行任何用例
#  耗时：~15-30 秒（CI 友好）
#  用法：IDE 终端跑 .\scripts\test-compile.ps1
# =====================================================================
$ErrorActionPreference = 'SilentlyContinue'  # 关键：Stop 会被 mvn.cmd 的 stderr 触发中断

# 自动定位项目根（脚本所在目录的父目录 = novel-generator/）
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

# 关键设计：所有字符串字面量用 ASCII 单引号 '...' 包裹，避免 IDE/PS 5.1 中文引号污染
function Step($title, $color = 'Cyan') {
    Write-Host ''
    Write-Host ('========== {0} ==========' -f $title) -ForegroundColor $color
}

Step 'test-compile start'
$sw = [Diagnostics.Stopwatch]::StartNew()
& mvn test-compile -B -q 2>&1 | Tee-Object -FilePath 'compile-test.log'
$code = $LASTEXITCODE
$sw.Stop()

Step ('end  code={0}  elapsed={1}ms' -f $code, $sw.ElapsedMilliseconds)
if ($code -ne 0) {
    Write-Host '[FAIL] test-compile FAILED, full log: compile-test.log' -ForegroundColor Red
    exit $code
}
Write-Host '[PASS] test-compile OK' -ForegroundColor Green
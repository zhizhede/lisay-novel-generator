# =====================================================================
#  test-ai.ps1 —— 跑 ai 模块所有测试（最近改动集中）
#  覆盖：
#    - com.zzdzz.ai.*                       （17 个测试类）
#  用法：.\scripts\test-ai.ps1
#  备注：跳过 LlmConnectivitySmokeTest（要真 API key，本地无 key 时会挂）
#        跑全部用例就 .\scripts\test-single.ps1 -TestClass com.zzdzz.ai.*
# =====================================================================
$ErrorActionPreference = 'SilentlyContinue'  # 关键：Stop 会被 mvn.cmd 的 stderr 触发中断
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

function Step($title, $color = 'Cyan') {
    Write-Host ''
    Write-Host ('========== {0} ==========' -f $title) -ForegroundColor $color
}

# ai 模块测试集（不含 LlmConnectivitySmokeTest，需独立跑）
$Tests = @(
    'com.zzdzz.ai.AiFoundationP0AcceptanceTest'
    'com.zzdzz.ai.AiFoundationP1AcceptanceTest'
    'com.zzdzz.ai.controller.SkillInvokeControllerTest'
    'com.zzdzz.ai.security.InputLengthGuardTest'
    'com.zzdzz.ai.integration.AuditLogIntegrationTest'
    'com.zzdzz.ai.integration.HotReloadE2ETest'
    'com.zzdzz.ai.integration.InitSqlExecutionTest'
    'com.zzdzz.ai.integration.MdcTraceIdIntegrationTest'
    'com.zzdzz.ai.integration.SkillAdminApiIntegrationTest'
    'com.zzdzz.ai.integration.SkillEngineIntegrationTest'
    'com.zzdzz.ai.integration.SkillEngineTimeoutTest'
    'com.zzdzz.ai.integration.SkillInvokeE2ETest'
    'com.zzdzz.ai.service.AuditLogServiceTest'
    'com.zzdzz.ai.llm.router.AiYamlPropertiesBindingTest'
    'com.zzdzz.ai.llm.router.ModelRouterTest'
    'com.zzdzz.ai.skill.context.TemplateRendererTest'
    'com.zzdzz.ai.skill.context.TokenEstimatorTest'
    'com.zzdzz.ai.skill.registry.SkillRegistryTest'
    'com.zzdzz.ai.skill.engine.SkillContextTest'
    'com.zzdzz.ai.skill.engine.SkillEngineTest'
    'com.zzdzz.ai.skill.engine.SkillExecutionExceptionTest'
)
$pattern = $Tests -join ','

Step ('run ai tests  count={0}' -f $Tests.Count)
$sw = [Diagnostics.Stopwatch]::StartNew()
$mvnArg = ('-Dtest={0}' -f $pattern)   # 用单引号字面量 + -f 格式化，彻底避免 inline 双引号
& mvn test -B $mvnArg 2>&1 | Tee-Object -FilePath 'test-ai.log'
$code = $LASTEXITCODE
$sw.Stop()

Step ('end  code={0}  elapsed={1}ms  log=test-ai.log' -f $code, $sw.ElapsedMilliseconds)
if ($code -ne 0) {
    Write-Host '[FAIL] ai tests FAILED' -ForegroundColor Red
    exit $code
}
Write-Host '[PASS] ai tests OK' -ForegroundColor Green
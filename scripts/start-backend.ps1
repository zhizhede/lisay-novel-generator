$ErrorActionPreference = 'Continue'
Set-Location 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator'

# 启动日志
$logPath = 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\spring-boot.log'

# 后台启动
Start-Process -FilePath 'D:\Program\Maven\apache-maven-3.6.3\bin\mvn.cmd' `
  -ArgumentList 'spring-boot:run' `
  -WorkingDirectory 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator' `
  -RedirectStandardOutput $logPath `
  -RedirectStandardError ($logPath + '.err') `
  -WindowStyle Hidden

Write-Host ('started, log=' + $logPath)

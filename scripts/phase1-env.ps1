$ErrorActionPreference = 'Continue'
Write-Host '[Service]'
Get-Process -Name java -ErrorAction SilentlyContinue | Format-Table Id, ProcessName -AutoSize
Write-Host '[Tomcat 8080]'
Test-NetConnection -ComputerName localhost -Port 8080 -InformationLevel Quiet
Write-Host '[Redis PING]'
docker exec novel-ai-redis redis-cli PING
Write-Host '[Postgres]'
docker exec pg-vector pg_isready -U postgres
Write-Host '[Redis DBSIZE]'
docker exec novel-ai-redis redis-cli DBSIZE
Write-Host '[Redis keys by pattern]'
$cnt1 = (docker exec novel-ai-redis redis-cli --scan --pattern 'chat:recent:*' | Measure-Object).Count
$cnt2 = (docker exec novel-ai-redis redis-cli --scan --pattern 'cache:delay:*' | Measure-Object).Count
$cnt3 = (docker exec novel-ai-redis redis-cli --scan --pattern 'refresh:*' | Measure-Object).Count
Write-Host "  chat:recent:* = $cnt1"
Write-Host "  cache:delay:*  = $cnt2"
Write-Host "  refresh:*      = $cnt3"
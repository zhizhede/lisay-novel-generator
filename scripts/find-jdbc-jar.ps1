$jar = $null
$candidates = @(
  'D:\Program\Maven\maven_repo\org\postgresql\postgresql\42.7.4\postgresql-42.7.4.jar',
  'D:\Program\Maven\maven_repo\org\postgresql\postgresql\*\postgresql-*.jar',
  'D:\Program\Maven\repository\org\postgresql\postgresql\*\postgresql-*.jar',
  'C:\Users\ZZDZZ\.m2\repository\org\postgresql\postgresql\*\postgresql-*.jar',
  'D:\maven_repo\org\postgresql\postgresql\*\postgresql-*.jar'
)
foreach ($p in $candidates) {
  $found = Get-Item $p -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($found) {
    $jar = $found.FullName
    break
  }
}
if (-not $jar) {
  # 全 D 盘搜
  $jar = Get-ChildItem -Path 'D:\' -Filter 'postgresql-*.jar' -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $jar) {
  Write-Host 'JAR_NOT_FOUND' -ForegroundColor Red
  exit 1
}
Write-Host ('JAR=' + $jar)

# 跑 jshell
$jshell = (Get-Command jshell.exe -ErrorAction SilentlyContinue).Source
if (-not $jshell) {
  # 找 java 路径
  $java = (Get-Command java.exe -ErrorAction SilentlyContinue).Source
  if ($java) {
    $jshell = (Split-Path $java -Parent) + '\jshell.exe'
  }
}
if (-not (Test-Path $jshell)) {
  Write-Host 'JSHELL_NOT_FOUND' -ForegroundColor Red
  exit 1
}
Write-Host ('JSHELL=' + $jshell)

& $jshell --class-path $jar --startup 'e:\Program\JavaGuide\Codes\novel-generator\novel-generator\scripts\reset-parse-jobs.jssh' --execution local

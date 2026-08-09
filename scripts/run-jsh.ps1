[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$jar = Get-ChildItem 'D:\Program\Maven\maven_repo\org\postgresql\postgresql\42.7.4\' -Filter '*.jar' -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
if (-not $jar) {
  $jar = Get-ChildItem 'D:\Program\Maven\maven_repo\org\postgresql\postgresql\' -Filter '*.jar' -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $jar) {
  Write-Host 'JAR_NOT_FOUND' -ForegroundColor Red
  exit 1
}
Write-Host ('JAR=' + $jar)
& 'D:\Program\Java\jdk-17\bin\jshell.exe' --class-path $jar $args[0]

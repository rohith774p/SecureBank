$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
New-Item -ItemType Directory -Force build/classes, build/test-classes, dist | Out-Null
$sources = @(Get-ChildItem src/main/java -Recurse -Filter '*.java' | ForEach-Object { $_.FullName })
& javac --release 17 -encoding UTF-8 -d build/classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Main compilation failed.' }
$tests = @(Get-ChildItem src/test/java -Recurse -Filter '*.java' | ForEach-Object { $_.FullName })
& javac --release 17 -encoding UTF-8 -cp build/classes -d build/test-classes @tests
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
& java -cp "build/classes;build/test-classes" securebank.SelfTest
if ($LASTEXITCODE -ne 0) { throw 'Tests failed.' }
Copy-Item -Path src/main/resources/* -Destination build/classes -Recurse -Force
& jar --create --file dist/securebank-web.jar --main-class securebank.web.WebMain -C build/classes .
if ($LASTEXITCODE -ne 0) { throw 'Packaging failed.' }
Write-Host 'Built dist/securebank-web.jar'

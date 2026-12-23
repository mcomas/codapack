[CmdletBinding()]
param([string]$RHome = $env:R_HOME, [string]$Iscc = $env:CODAPACK_ISCC)
$ErrorActionPreference = 'Stop'

# Keep repeated builds/tests in the same shell independent of staged runtimes.
$previousEnvironment = @{}
foreach ($name in @('JAVA_HOME','R_HOME','R_LIBS','R_LIBS_SITE','R_LIBS_USER','PATH')) {
    $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
try {
if (!$IsWindows) { throw 'Build this package on Windows x64.' }
$project = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
Set-Location $project
if (!$env:JAVA_HOME -or !(Test-Path "$env:JAVA_HOME/bin/javac.exe")) { throw 'Set JAVA_HOME to a Windows x64 JDK 25.' }
if (!$RHome) { $RHome = (& Rscript --vanilla -e 'cat(R.home())').Trim() }
$RHome = (Resolve-Path $RHome).Path
if (!$Iscc) { $Iscc = Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6/ISCC.exe' }
if (!(Test-Path $Iscc)) { throw 'Set CODAPACK_ISCC or install Inno Setup 6.' }
[xml]$pom = Get-Content pom.xml -Raw
$version = $pom.project.version
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid project version.' }
$stage = Join-Path $project 'target/windows-package/CoDaPack'
$dist = Join-Path $project 'target/windows-dist'
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Force "$stage/target", "$stage/Rlibraries", $dist | Out-Null

& mvn.cmd -B package
if ($LASTEXITCODE -ne 0) { throw 'Maven build/tests failed.' }
Copy-Item "$env:JAVA_HOME" "$stage/jdk" -Recurse
Copy-Item $RHome "$stage/R" -Recurse
foreach ($name in @('Rscripts','Help')) { Copy-Item $name (Join-Path $stage $name) -Recurse }
foreach ($name in @('codapack_structure.yaml','license.txt','install_packages.R')) { Copy-Item $name $stage }
Copy-Item "target/CoDaPack-$version-jar-with-dependencies.jar" "$stage/target/"
Copy-Item 'src/main/resources/icon.ico' "$stage/CoDaPack.ico"

# Install only against the bundled R installation and package directory.
$env:JAVA_HOME = "$stage/jdk"
$env:R_HOME = "$stage/R"
$env:R_LIBS = ''
$env:R_LIBS_SITE = ''
$env:R_LIBS_USER = "$stage/Rlibraries"
$env:PATH = "$stage/jdk/bin;$stage/R/bin/x64;$stage/R/bin;$env:PATH"
$rscript = Join-Path $stage 'R/bin/Rscript.exe'
& $rscript --vanilla tools/windows/install-runtime-packages.R "$stage/Rlibraries"
if ($LASTEXITCODE -ne 0) { throw 'Unable to install/load bundled R packages.' }
if (!(Get-ChildItem "$stage/Rlibraries/rJava/jri" -Recurse -Filter jri.dll)) {
    & ./tools/windows/build-rjava.ps1 -Stage $stage
}
if (!(Get-ChildItem "$stage/Rlibraries/rJava/jri" -Recurse -Filter jri.dll)) { throw 'rJava has no JRI DLL.' }

$configuration = (Get-Content 'codapack_launch4j.xml' -Raw).Replace('@VERSION@',$version)
$configuration = $configuration.Replace('@OUTPUT@',[System.Security.SecurityElement]::Escape("$stage/CoDaPack.exe"))
$configuration = $configuration.Replace('@ICON@',[System.Security.SecurityElement]::Escape("$stage/CoDaPack.ico"))
$configuration | Set-Content 'target/windows-launch4j.xml' -Encoding utf8
& mvn.cmd -B -Pwindows-launcher -DskipTests 'com.akathist.maven.plugins.launch4j:launch4j-maven-plugin:2.7.0:launch4j'
if ($LASTEXITCODE -ne 0 -or !(Test-Path "$stage/CoDaPack.exe")) { throw 'Launch4j failed.' }
& $Iscc "/DAppVersion=$version" "/DPackageDir=$stage" "/DOutputPath=$dist" codapack_installer.iss
if ($LASTEXITCODE -ne 0) { throw 'Inno Setup failed.' }

# Application-only inputs can be signed on the maintainer's Linux machine.
$inputRoot = Join-Path $project 'target/windows-update-input'
if (Test-Path $inputRoot) { Remove-Item $inputRoot -Recurse -Force }
New-Item -ItemType Directory -Force "$inputRoot/target", "$inputRoot/tools" | Out-Null
Copy-Item "target/CoDaPack-$version-jar-with-dependencies.jar" "$inputRoot/target/"
foreach ($name in @('Rscripts','Help')) { Copy-Item $name $inputRoot -Recurse }
foreach ($name in @('codapack_structure.yaml','install_packages.R','update-requirements.json','update-release-notes.txt','pom.xml')) { Copy-Item $name $inputRoot }
Copy-Item 'tools/server-README.md' "$inputRoot/tools/"
Copy-Item "$stage/runtime-versions.txt" $dist
Compress-Archive -Path "$inputRoot/*" -DestinationPath "$dist/CoDaPack-$version-windows-x64-update-input.zip" -Force
Get-ChildItem $dist -File | Where-Object Extension -in '.exe','.zip' | ForEach-Object {
    "$((Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())  $($_.Name)"
} | Set-Content "$dist/SHA256SUMS.txt" -Encoding ascii
Write-Host "Windows outputs: $dist"

} finally {
    foreach ($name in $previousEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process')
    }
}

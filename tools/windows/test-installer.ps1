[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'

# Keep repeated builds/tests in the same shell independent of staged runtimes.
$previousEnvironment = @{}
foreach ($name in @('JAVA_HOME','R_HOME','R_LIBS','R_LIBS_SITE','R_LIBS_USER','PATH','LOCALAPPDATA','CDP_WORKING_DIR','CDP_RESOURCES','CDP_R_SCRIPTS')) {
    $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
try {
$project = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
Set-Location $project
[xml]$pom = Get-Content pom.xml -Raw
$version = $pom.project.version
$evidence = Join-Path $project 'target/windows-test'
New-Item -ItemType Directory -Force $evidence | Out-Null
$testRoot = Join-Path ([IO.Path]::GetTempPath()) "codapack-test-$([guid]::NewGuid().ToString('N'))"
$installed = Join-Path $testRoot 'Installed application with spaces'
New-Item -ItemType Directory -Force $testRoot | Out-Null
$installer = Join-Path $project "target/windows-dist/CoDaPack-$version-windows-x64-setup.exe"
$process = Start-Process $installer -ArgumentList @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART','/SP-',"/DIR=`"$installed`"", "/LOG=`"$evidence/install.log`"") -PassThru -Wait
if ($process.ExitCode -ne 0) { throw "Installer failed: $($process.ExitCode)" }
if (!(Test-Path "$installed/CoDaPack.exe")) { throw 'Installed launcher missing.' }
$env:JAVA_HOME = "$installed/jdk"
$env:R_HOME = "$installed/R"
$env:R_LIBS = "$installed/Rlibraries"
$env:R_LIBS_USER = "$installed/Rlibraries"
$env:R_LIBS_SITE = ''
$env:LOCALAPPDATA = "$testRoot/profile"
$env:CDP_WORKING_DIR = "$testRoot/profile/CoDaPack"
$env:CDP_RESOURCES = $installed
$env:CDP_R_SCRIPTS = "$installed/Rscripts"
New-Item -ItemType Directory -Force $env:CDP_WORKING_DIR | Out-Null
$env:PATH = "$installed/jdk/bin;$installed/R/bin/x64;$installed/R/bin;$installed/Rlibraries/rJava/jri/x64;$installed/Rlibraries/rJava/jri;$env:PATH"
& "$installed/R/bin/Rscript.exe" --vanilla tools/tests/test_lasso_multinomial.R "$installed/Rscripts" 2>&1 | Tee-Object "$evidence/lasso-multinomial.log"
if ($LASTEXITCODE -ne 0) { throw 'Installed multinomial penalized regression tests failed.' }
$native = "$installed/Rlibraries/rJava/jri/x64;$installed/Rlibraries/rJava/jri"
$java = "$installed/jdk/bin/java.exe"
& $java --enable-native-access=ALL-UNNAMED '-Dprism.order=sw' "-Djava.library.path=$native" -cp "$project/target/test-classes;$installed/target/CoDaPack-$version-jar-with-dependencies.jar" coda.gui.PackageDatasetsGuiSmoke $installed $evidence 2>&1 | Tee-Object "$evidence/r-integration.log"
if ($LASTEXITCODE -ne 0) { throw 'Installed R/JRI and dataset GUI checks failed.' }

# Exercise the real .exe and bootstrap, including the per-user update store.
$ready = "$testRoot/ready.txt"
$oldJavaOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = "-Dcodapack.update.expected=$version -Dcodapack.update.ready=$ready -Dprism.order=sw"
    Start-Process "$installed/CoDaPack.exe" -WorkingDirectory $installed | Out-Null
    $deadline = (Get-Date).AddSeconds(60)
    while (!(Test-Path $ready) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 500 }
    if (!(Test-Path $ready)) { throw 'The installed launcher did not start CoDaPack with R.' }
    if ((Get-Content $ready -Raw).Trim() -ne $version) { throw 'Wrong installed application version.' }
    "PASS: installed launcher, JavaFX, menus, R/JRI and version $version; installation path contains spaces." | Tee-Object "$evidence/launcher.log"
} finally {
    $env:JAVA_TOOL_OPTIONS = $oldJavaOptions
    Get-Process java,javaw -ErrorAction SilentlyContinue | Where-Object { $_.Path -and $_.Path.StartsWith("$installed\jdk\", [StringComparison]::OrdinalIgnoreCase) } | Stop-Process -Force
}

} finally {
    foreach ($name in $previousEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process')
    }
}

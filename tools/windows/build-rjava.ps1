[CmdletBinding()]
param([Parameter(Mandatory)][string]$Stage)
$ErrorActionPreference = 'Stop'
# CRAN rJava 1.0-18 omits JRI on Windows. Apply the upstream fix to that exact source:
# https://github.com/s-u/rJava/pull/356 (head 17174b2e3196127a9e5bb4a8242ef73e8f140d0f).
$project = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$work = Join-Path $project 'target/windows-rjava'
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force $work | Out-Null
$archive = Join-Path $work 'rJava_1.0-18.tar.gz'
try {
    Invoke-WebRequest 'https://cloud.r-project.org/src/contrib/rJava_1.0-18.tar.gz' -OutFile $archive
} catch {
    Invoke-WebRequest 'https://cloud.r-project.org/src/contrib/Archive/rJava/rJava_1.0-18.tar.gz' -OutFile $archive
}
$expected = 'a4db39f39cdb05dbfa667ea6e4db9fd3402f395d9ec1a50a18d0397927f1f552'
if ((Get-FileHash $archive -Algorithm SHA256).Hash -ine $expected) { throw 'rJava source checksum mismatch.' }
& "$env:SystemRoot/System32/tar.exe" -xzf $archive -C $work
if ($LASTEXITCODE -ne 0) { throw 'Cannot extract rJava source.' }
Push-Location $project
try {
    & git -c core.autocrlf=false apply --directory=target/windows-rjava/rJava tools/windows/rjava-jri.patch
    if ($LASTEXITCODE -ne 0) { throw 'Cannot apply the pinned upstream JRI patch.' }
    $rscript = Join-Path $Stage 'R/bin/Rscript.exe'
    # GNU make needs paths without spaces. R exposes Windows short path names.
    $javaHome = (& $rscript --vanilla -e 'cat(shortPathName(Sys.getenv("JAVA_HOME")))').Trim()
    $rHome = (& $rscript --vanilla -e 'cat(shortPathName(Sys.getenv("R_HOME")))').Trim()
    $env:JAVA_HOME = $javaHome.Replace('\','/')
    $env:R_HOME = $rHome.Replace('\','/')
    & "$Stage/R/bin/R.exe" CMD INSTALL --no-multiarch "--library=$Stage/Rlibraries" "$work/rJava"
    if ($LASTEXITCODE -ne 0) { throw 'Building rJava/JRI from the patched source failed; install the matching Rtools.' }
    'JRI: rJava 1.0-18 source + upstream PR #356 (17174b2e3196127a9e5bb4a8242ef73e8f140d0f)' | Add-Content "$Stage/runtime-versions.txt"
} finally { Pop-Location }

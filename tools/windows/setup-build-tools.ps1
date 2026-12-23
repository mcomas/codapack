[CmdletBinding()]
param([string]$ToolsRoot = (Join-Path ([System.IO.Path]::GetTempPath()) 'codapack-build-tools'))
$ErrorActionPreference = 'Stop'
if (!$ToolsRoot) { throw 'Supply -ToolsRoot outside GitHub Actions.' }
New-Item -ItemType Directory -Force $ToolsRoot | Out-Null

# Fixed tool versions, verified against their published digests.
$mavenVersion = '3.9.12'
$mavenZip = Join-Path $ToolsRoot 'maven.zip'
$mavenUrl = "https://archive.apache.org/dist/maven/maven-3/$mavenVersion/binaries/apache-maven-$mavenVersion-bin.zip"
Invoke-WebRequest $mavenUrl -OutFile $mavenZip
Invoke-WebRequest "$mavenUrl.sha512" -OutFile "$mavenZip.sha512"
$expected = ((Get-Content "$mavenZip.sha512" -Raw).Trim() -split '\s+')[0]
if ((Get-FileHash $mavenZip -Algorithm SHA512).Hash -ine $expected) { throw 'Maven checksum mismatch.' }
Expand-Archive $mavenZip -DestinationPath $ToolsRoot -Force
$mavenBin = Join-Path $ToolsRoot "apache-maven-$mavenVersion/bin"
$env:PATH = "$mavenBin;$env:PATH"

$innoInstaller = Join-Path $ToolsRoot 'innosetup.exe'
Invoke-WebRequest 'https://github.com/jrsoftware/issrc/releases/download/is-6_7_4/innosetup-6.7.4.exe' -OutFile $innoInstaller
$innoHash = 'a549929319f9120716677c685535ca4671e4b937b5fdc87e2585f32d8eb30e8c'
if ((Get-FileHash $innoInstaller -Algorithm SHA256).Hash -ine $innoHash) { throw 'Inno Setup checksum mismatch.' }
$innoDir = Join-Path $ToolsRoot 'Inno Setup'
$process = Start-Process $innoInstaller -ArgumentList @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART','/SP-',"/DIR=`"$innoDir`"") -PassThru -Wait
if ($process.ExitCode -ne 0) { throw "Inno Setup installation failed: $($process.ExitCode)" }
$env:CODAPACK_ISCC = Join-Path $innoDir 'ISCC.exe'
if (!(Test-Path $env:CODAPACK_ISCC)) { throw 'ISCC.exe not found.' }
if ($env:GITHUB_PATH) { $mavenBin | Out-File $env:GITHUB_PATH -Append -Encoding utf8 }
if ($env:GITHUB_ENV) { "CODAPACK_ISCC=$env:CODAPACK_ISCC" | Out-File $env:GITHUB_ENV -Append -Encoding utf8 }

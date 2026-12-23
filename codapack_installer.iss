; Built by tools/windows/build-installer.ps1 with explicit source/version/output paths.
#ifndef AppVersion
  #error AppVersion must be supplied by the build script
#endif
#ifndef PackageDir
  #error PackageDir must be supplied by the build script
#endif
#ifndef OutputPath
  #error OutputPath must be supplied by the build script
#endif

[Setup]
AppId={{C1C9D163-40EA-40F2-81C2-877DA22B1570}
AppName=CoDaPack
AppVersion={#AppVersion}
AppPublisher=Universitat de Girona
AppPublisherURL=https://imae.udg.edu/codapack/
AppSupportURL=https://github.com/mcomas/codapack/issues
AppUpdatesURL=https://imae.udg.edu/codapack/
DefaultDirName={autopf}\CoDaPack
DefaultGroupName=CoDaPack
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=commandline
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
LicenseFile={#PackageDir}\license.txt
SetupIconFile={#PackageDir}\CoDaPack.ico
OutputDir={#OutputPath}
OutputBaseFilename=CoDaPack-{#AppVersion}-windows-x64-setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
ChangesAssociations=yes
UninstallDisplayIcon={app}\CoDaPack.exe

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; Flags: unchecked
Name: "fileassoc"; Description: "Associate .cdp workspaces with CoDaPack"; Flags: unchecked

[Files]
Source: "{#PackageDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\CoDaPack"; Filename: "{app}\CoDaPack.exe"; WorkingDir: "{app}"
Name: "{autodesktop}\CoDaPack"; Filename: "{app}\CoDaPack.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\CoDaPack.exe"; Description: "Launch CoDaPack"; WorkingDir: "{app}"; Flags: nowait postinstall skipifsilent

[Registry]
Root: HKA; Subkey: "Software\Classes\.cdp"; ValueType: string; ValueName: ""; ValueData: "CoDaPack.Workspace"; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\CoDaPack.Workspace"; ValueType: string; ValueName: ""; ValueData: "CoDaPack workspace"; Tasks: fileassoc; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\CoDaPack.Workspace\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: "{app}\CoDaPack.exe,0"; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\CoDaPack.Workspace\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\CoDaPack.exe"" ""%1"""; Tasks: fileassoc

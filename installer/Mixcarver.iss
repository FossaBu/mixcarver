; Inno Setup script for Mixcarver. Built by build-installer.bat.
#define AppName "Mixcarver"
#define AppVersion "1.1.2"
#define AppExeName "Mixcarver"
#define Dist "..\dist"

[Setup]
AppId={{A10AA967-4DB3-458A-9659-AB3D4469C14E}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=Mixcarver
DefaultDirName={autopf}\Mixcarver
DefaultGroupName=Mixcarver
DisableProgramGroupPage=yes
; Per-user install by default (no admin prompt); user can choose "all users" instead.
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
OutputDir=..\release
OutputBaseFilename=Mixcarver-Setup-{#AppVersion}
LicenseFile=agreement.txt
SetupIconFile=..\build\icons\Mixcarver.ico
UninstallDisplayIcon={app}\Mixcarver.ico
UninstallDisplayName={#AppName}
WizardStyle=modern
WizardImageFile=..\build\icons\wizard-large.bmp
WizardSmallImageFile=..\build\icons\wizard-small.bmp
Compression=lzma2/ultra64
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#Dist}\Mixcarver.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\build\icons\Mixcarver.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\README.md"; DestDir: "{app}"; DestName: "README.txt"; Flags: ignoreversion
Source: "..\LICENSE"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "..\THIRD_PARTY_NOTICES.md"; DestDir: "{app}"; DestName: "THIRD_PARTY_NOTICES.txt"; Flags: ignoreversion
Source: "{#Dist}\runtime\*"; DestDir: "{app}\runtime"; Flags: ignoreversion recursesubdirs createallsubdirs; \
  Excludes: "\lib\ct.sym,\lib\*.lib,\include\*,\lib\src.zip,\jmods\*"

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\Mixcarver.jar"""; \
  WorkingDir: "{app}"; IconFilename: "{app}\Mixcarver.ico"; Comment: "Cut mixes into tracks and split songs into stems"
Name: "{group}\Uninstall {#AppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\Mixcarver.jar"""; \
  WorkingDir: "{app}"; IconFilename: "{app}\Mixcarver.ico"; Tasks: desktopicon

[Run]
; Started through Explorer so the app does not inherit Setup's restrictions (redirection guard) or admin rights.
Filename: "{win}\explorer.exe"; Parameters: """{group}\{#AppName}.lnk"""; \
  Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall skipifsilent

[Registry]
; Remove the app's saved settings (Java Preferences) on uninstall.
Root: HKCU; Subkey: "Software\JavaSoft\Prefs\mixcarver"; Flags: uninsdeletekey dontcreatekey

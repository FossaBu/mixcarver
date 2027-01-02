; Inno Setup script for Mixcarver. Built by build-installer.bat.
#define AppName "Mixcarver"
#define AppVersion "2.7.0"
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
ChangesAssociations=yes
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
Source: "..\build\icons\look-light.bmp"; Flags: dontcopy
Source: "..\build\icons\look-dark.bmp"; Flags: dontcopy
Source: "{#Dist}\Mixcarver.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\build\icons\Mixcarver.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\README.md"; DestDir: "{app}"; DestName: "README.txt"; Flags: ignoreversion
Source: "..\LICENSE"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "..\THIRD_PARTY_NOTICES.md"; DestDir: "{app}"; DestName: "THIRD_PARTY_NOTICES.txt"; Flags: ignoreversion
Source: "{#Dist}\runtime\*"; DestDir: "{app}\runtime"; Flags: ignoreversion recursesubdirs createallsubdirs; \
  Excludes: "\lib\ct.sym,\lib\*.lib,\include\*,\lib\src.zip,\jmods\*"

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\Mixcarver.jar"""; \
  WorkingDir: "{app}"; IconFilename: "{app}\Mixcarver.ico"; Comment: "Save playlists, cut mixes into tracks and split songs into stems"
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
; Plugins open with a double-click. The app shows what one may do and asks before it is added.
Root: HKA; Subkey: "Software\Classes\.mixplug"; ValueType: string; ValueData: "Mixcarver.Plugin"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\Mixcarver.Plugin"; ValueType: string; ValueData: "Mixcarver plugin"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\Mixcarver.Plugin\DefaultIcon"; ValueType: string; ValueData: "{app}\Mixcarver.ico"
Root: HKA; Subkey: "Software\Classes\Mixcarver.Plugin\shell\open\command"; ValueType: string; ValueData: """{app}\runtime\bin\javaw.exe"" -jar ""{app}\Mixcarver.jar"" ""%1"""

[Code]
const
  Settings = 'Software\JavaSoft\Prefs\mixcarver';

var
  LookPage: TWizardPage;
  Light, Dark: TNewRadioButton;

procedure PickLight(Sender: TObject);
begin
  Light.Checked := True;
end;

procedure PickDark(Sender: TObject);
begin
  Dark.Checked := True;
end;

{ A picture of the app, with the choice under it. Clicking either one chooses it. }
function Look(const Name, Title: String; Left, Width: Integer; Pick: TNotifyEvent): TNewRadioButton;
var
  Pic: TBitmapImage;
begin
  ExtractTemporaryFile(Name);
  Pic := TBitmapImage.Create(LookPage);
  Pic.Parent := LookPage.Surface;
  Pic.Left := Left;
  Pic.Top := ScaleY(8);
  Pic.Width := Width;
  Pic.Height := Width * 398 div 640;
  Pic.Stretch := True;
  Pic.Bitmap.LoadFromFile(ExpandConstant('{tmp}\' + Name));
  Pic.OnClick := Pick;
  Pic.Cursor := crHand;
  Result := TNewRadioButton.Create(LookPage);
  Result.Parent := LookPage.Surface;
  Result.Left := Left;
  Result.Top := Pic.Top + Pic.Height + ScaleY(8);
  Result.Width := Width;
  Result.Height := ScaleY(20);
  Result.Caption := Title;
end;

procedure InitializeWizard;
var
  Before: String;
  Gap, Width: Integer;
begin
  LookPage := CreateCustomPage(wpSelectTasks, 'Choose a theme', 'You can change it at any time with the button at the top right of the app.');
  Gap := ScaleX(14);
  Width := (LookPage.SurfaceWidth - Gap) div 2;
  Light := Look('look-light.bmp', 'Light', 0, Width, @PickLight);
  Dark := Look('look-dark.bmp', 'Dark', Width + Gap, Width, @PickDark);
  { Dark, unless this is an update of an app that is set to light. }
  if RegQueryStringValue(HKEY_CURRENT_USER, Settings, 'dark', Before) and (Before = 'false') then
    Light.Checked := True
  else
    Dark.Checked := True;
end;

function UpdateReadyMemo(Space, NewLine, MemoUserInfoInfo, MemoDirInfo, MemoTypeInfo, MemoComponentsInfo, MemoGroupInfo, MemoTasksInfo: String): String;
begin
  Result := MemoDirInfo;
  if MemoTasksInfo <> '' then
    Result := Result + NewLine + NewLine + MemoTasksInfo;
  Result := Result + NewLine + NewLine + 'Theme:' + NewLine + Space;
  if Dark.Checked then
    Result := Result + 'Dark'
  else
    Result := Result + 'Light';
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if (CurStep = ssPostInstall) and not WizardSilent then
  begin
    if Dark.Checked then
      RegWriteStringValue(HKEY_CURRENT_USER, Settings, 'dark', 'true')
    else
      RegWriteStringValue(HKEY_CURRENT_USER, Settings, 'dark', 'false');
  end;
end;

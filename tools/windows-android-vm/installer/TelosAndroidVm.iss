#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif

[Setup]
AppId={{8E92D640-9C64-4837-9B7A-9E88A6B5C102}
AppName=Telos Android VM
AppVersion={#AppVersion}
AppPublisher=Telos Launcher
AppPublisherURL=https://github.com/koukomin/Telos-Launcher
DefaultDirName={autopf}\Telos Android VM
DefaultGroupName=Telos Android VM
SetupIconFile=..\dist-stage\telos.ico
UninstallDisplayIcon={app}\telos.ico
OutputDir=..\release-out
OutputBaseFilename=telos-android-vm-windows-x64-{#AppVersion}-setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog

[Tasks]
Name: "desktopicon"; Description: "Create a &Desktop shortcut with the Telos icon"; GroupDescription: "Shortcuts:"
Name: "startmenuicon"; Description: "Create a &Start Menu shortcut with the Telos icon"; GroupDescription: "Shortcuts:"

[Files]
Source: "..\dist-stage\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs; Excludes: "portable.flag"

[Icons]
Name: "{group}\Telos Android"; Filename: "{app}\TelosAndroidVm.exe"; IconFilename: "{app}\telos.ico"; Tasks: startmenuicon
Name: "{group}\Uninstall Telos Android"; Filename: "{uninstallexe}"; Tasks: startmenuicon
Name: "{autodesktop}\Telos Android"; Filename: "{app}\TelosAndroidVm.exe"; IconFilename: "{app}\telos.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\TelosAndroidVm.exe"; Description: "Launch Telos Android VM now"; Flags: nowait postinstall skipifsilent

[Code]
var
  DiskPage: TInputOptionWizardPage;
  SelectedDiskGb: Integer;

procedure InitializeWizard;
begin
  DiskPage := CreateInputOptionPage(
    wpSelectTasks,
    'Encrypted Android Storage Size',
    'Choose the maximum growable size for your AES-256 encrypted Android filesystem.',
    'Only the data actually stored inside Android takes space on your drive. You can grow or safely compact it anytime inside the app.',
    True,
    False
  );
  DiskPage.Add('16 GB (Compact)');
  DiskPage.Add('32 GB (Light)');
  DiskPage.Add('64 GB (Default - Recommended)');
  DiskPage.Add('128 GB (Power User)');
  DiskPage.Add('256 GB (Maximum)');
  DiskPage.SelectedValueIndex := 2; { Default: 64 GB }
end;

function GetSelectedDiskGb(): Integer;
begin
  case DiskPage.SelectedValueIndex of
    0: Result := 16;
    1: Result := 32;
    2: Result := 64;
    3: Result := 128;
    4: Result := 256;
  else
    Result := 64;
  end;
end;

procedure WriteInitialConfig();
var
  DataDir: String;
  CfgPath: String;
  Json: String;
  DesktopFlag: String;
  StartMenuFlag: String;
begin
  SelectedDiskGb := GetSelectedDiskGb();
  DataDir := ExpandConstant('{localappdata}\TelosAndroidVm');
  ForceDirectories(DataDir);
  CfgPath := DataDir + '\config.json';

  if not FileExists(CfgPath) then
  begin
    if WizardIsTaskSelected('desktopicon') then DesktopFlag := 'true' else DesktopFlag := 'false';
    if WizardIsTaskSelected('startmenuicon') then StartMenuFlag := 'true' else StartMenuFlag := 'false';

    Json := '{' + #13#10 +
      '  "setupCompleted": false,' + #13#10 +
      '  "installMode": "installed",' + #13#10 +
      '  "diskSizeGb": ' + IntToStr(SelectedDiskGb) + ',' + #13#10 +
      '  "ramMb": 4096,' + #13#10 +
      '  "cpuCores": 4,' + #13#10 +
      '  "adbPort": 5557,' + #13#10 +
      '  "autoUpdateTelos": true,' + #13#10 +
      '  "autoUpdateAndroid": true,' + #13#10 +
      '  "androidChannel": "stable",' + #13#10 +
      '  "vaultEncrypted": true,' + #13#10 +
      '  "createDesktopShortcut": ' + DesktopFlag + ',' + #13#10 +
      '  "createStartMenuShortcut": ' + StartMenuFlag + #13#10 +
      '}';
    SaveStringToFile(CfgPath, Json, False);
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then
  begin
    WriteInitialConfig();
  end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  DataDir: String;
begin
  if CurUninstallStep = usUninstall then
  begin
    DataDir := ExpandConstant('{localappdata}\TelosAndroidVm');
    if DirExists(DataDir) then
    begin
      if MsgBox('Do you want to DELETE your encrypted Android storage vault (android-data.qcow2) and settings?' + #13#10 + #13#10 +
                'Click NO to keep your encrypted data safely for future reinstalls.', mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES then
      begin
        DelTree(DataDir, True, True, True);
      end;
    end;
  end;
end;

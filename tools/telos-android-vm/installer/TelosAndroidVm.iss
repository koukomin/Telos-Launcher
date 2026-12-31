#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
#ifndef Arch
  #define Arch "x64"
#endif

#if Arch == "arm64"
  #define InnoArch "arm64"
#else
  #define InnoArch "x64compatible"
#endif

[Setup]
AppId={{7A41D92E-3B1C-45A8-8E11-2D6F0C1B9F44}
AppName=Telos Android VM ({#Arch})
AppVersion={#AppVersion}
AppPublisher=Telos Launcher
AppPublisherURL=https://github.com/koukomin/Telos-Launcher
DefaultDirName={autopf}\Telos Android VM
DefaultGroupName=Telos Android VM
SetupIconFile=..\dist-stage\telos.ico
UninstallDisplayIcon={app}\telos.ico
OutputDir=..\release-out
OutputBaseFilename=telos-android-vm-win-{#Arch}-{#AppVersion}-setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed={#InnoArch}
ArchitecturesInstallIn64BitMode={#InnoArch}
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
Filename: "{app}\TelosAndroidVm.exe"; WorkingDir: "{app}"; Description: "Launch Telos Android VM now"; Flags: nowait postinstall skipifsilent runasoriginaluser

[Code]
var
  DiskPage: TInputOptionWizardPage;

procedure InitializeWizard;
begin
  DiskPage := CreateInputOptionPage(
    wpSelectTasks,
    'Encrypted Android Storage Size',
    'Choose the maximum growable size for your AES-256 encrypted Android filesystem.',
    'Only data stored inside Android occupies disk space. You can grow or safely compact it anytime inside the app.',
    True,
    False
  );
  DiskPage.Add('16 GB (Compact)');
  DiskPage.Add('32 GB (Light)');
  DiskPage.Add('64 GB (Default - Recommended)');
  DiskPage.Add('128 GB (Power User)');
  DiskPage.Add('256 GB (Maximum)');
  DiskPage.SelectedValueIndex := 2;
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

procedure CurStepChanged(CurStep: TSetupStep);
var
  DataDir, CfgPath, Json, DeskFlag, MenuFlag: String;
begin
  if CurStep = ssPostInstall then
  begin
    DataDir := ExpandConstant('{localappdata}\TelosAndroidVm');
    ForceDirectories(DataDir);
    CfgPath := DataDir + '\config.json';
    if not FileExists(CfgPath) then
    begin
      if WizardIsTaskSelected('desktopicon') then DeskFlag := 'true' else DeskFlag := 'false';
      if WizardIsTaskSelected('startmenuicon') then MenuFlag := 'true' else MenuFlag := 'false';
      Json := '{' + #13#10 +
        '  "setupCompleted": false,' + #13#10 +
        '  "installMode": "installed",' + #13#10 +
        '  "diskSizeGb": ' + IntToStr(GetSelectedDiskGb()) + ',' + #13#10 +
        '  "ramMb": 4096,' + #13#10 +
        '  "cpuCores": 4,' + #13#10 +
        '  "adbPort": 5557,' + #13#10 +
        '  "autoUpdateTelos": true,' + #13#10 +
        '  "autoUpdateAndroid": true,' + #13#10 +
        '  "androidChannel": "stable",' + #13#10 +
        '  "vaultEncrypted": true,' + #13#10 +
        '  "createDesktopShortcut": ' + DeskFlag + ',' + #13#10 +
        '  "createAppMenuShortcut": ' + MenuFlag + #13#10 +
        '}';
      SaveStringToFile(CfgPath, Json, False);
    end;
  end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  DataDir, AppLinksDir: String;
begin
  if CurUninstallStep = usUninstall then
  begin
    DataDir := ExpandConstant('{localappdata}\TelosAndroidVm');
    AppLinksDir := ExpandConstant('{userprograms}\Telos Android Apps');
    if MsgBox('Do you want to delete ALL Telos Android VM data?' + #13#10 + #13#10 +
              'This will permanently remove:' + #13#10 +
              '• Encrypted Android vault (android-data.qcow2) & VM instances' + #13#10 +
              '• Downloaded Android/Telos images, app icons & settings' + #13#10 +
              '• Telos Android App shortcuts in Start Menu' + #13#10 +
              '• .apk & telos:// OS file/protocol handlers' + #13#10 + #13#10 +
              'Click YES to wipe everything, or NO to keep your data safely.',
              mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES then
    begin
      if DirExists(DataDir) then
        DelTree(DataDir, True, True, True);
      if DirExists(AppLinksDir) then
        DelTree(AppLinksDir, True, True, True);
      RegDeleteKeyIncludingSubkeys(HKCU, 'Software\Classes\.apk');
      RegDeleteKeyIncludingSubkeys(HKCU, 'Software\Classes\TelosAndroidVm.APK');
      RegDeleteKeyIncludingSubkeys(HKCU, 'Software\Classes\telos');
    end;
  end;
end;

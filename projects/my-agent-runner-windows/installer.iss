#define ProjectDir SourcePath
#ifndef AppVersion
#define AppVersion "0.0.0"
#endif
#ifdef IsolatedTest
#define AppIdGuid "{{F410AC34-FE5D-475E-84DC-26C6881BFB23}"
#else
#define AppIdGuid "{{A98B4B0E-F26A-4CE5-B2A8-E8AD39EABE56}"
#endif
#define AppUserModelId "com.zihao.my-agent-runner"
#ifdef DesktopBundle
#define ProductName "My Agent Desktop"
#define FileStem "MyAgentDesktop"
#else
#define ProductName "My Agent Runner"
#define FileStem "MyAgentRunner"
#endif
#ifdef SlimInstaller
#define SetupSuffix "-slim"
#define SetupDescription ProductName + " slim installer"
#else
#define SetupSuffix ""
#define SetupDescription ProductName + " offline installer"
#endif
#ifdef IsolatedTest
#define SetupSuffix SetupSuffix + "-isolated-test"
#endif
#ifdef IsolatedTest
; The isolated packaging test installs to and uninstalls from a temporary
; directory, so it must not repoint or delete the real notification identity.
#define NotificationIdentityArgs " -SkipNotificationIdentity"
#else
#define NotificationIdentityArgs ""
#endif
#ifndef UninstallDataDir
#define UninstallDataDir "{localappdata}\\Programs\\.my-agent-runner-setup"
#endif
#ifdef IsolatedTest
#define StartMenuShortcutBase UninstallDataDir + "\\My Agent Runner"
#else
#define StartMenuShortcutBase "{autoprograms}\\My Agent Runner"
#endif

[Setup]
AppId={#AppIdGuid}
AppName={#ProductName}
AppVersion={#AppVersion}
AppVerName={#ProductName} {#AppVersion}
VersionInfoVersion={#AppVersion}
VersionInfoDescription={#SetupDescription}
#ifdef IsolatedTest
DefaultDirName={localappdata}\My Agent Runner Isolated Test\app
UsePreviousAppDir=no
#else
DefaultDirName={localappdata}\Programs\My Agent Runner
#endif
DefaultGroupName=My Agent Runner
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=commandline
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#ProjectDir}\dist
OutputBaseFilename={#FileStem}-Setup-{#AppVersion}-windows-x64{#SetupSuffix}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
DisableWelcomePage=no
DisableDirPage=no
DisableProgramGroupPage=yes
UsePreviousTasks=no
UninstallDisplayName={#ProductName}{#SetupSuffix}
UninstallDisplayIcon={app}\my-agent-runner.exe
Uninstallable=yes
UninstallFilesDir={#UninstallDataDir}
CloseApplications=no
RestartApplications=no
SetupLogging=yes
#ifdef DesktopBundle
#ifndef IsolatedTest
ChangesAssociations=yes

[Registry]
Root: HKA; Subkey: "Software\Classes\.mabackup"; ValueType: string; ValueData: "MyAgent.DesktopBackup"; Flags: createvalueifdoesntexist uninsdeletekeyifempty
Root: HKA; Subkey: "Software\Classes\.mabackup\OpenWithProgids"; ValueType: string; ValueName: "MyAgent.DesktopBackup"; ValueData: ""; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\MyAgent.DesktopBackup"; ValueType: string; ValueData: "My Agent backup"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\MyAgent.DesktopBackup\shell\open\command"; ValueType: string; ValueData: """{app}\my-agent-runner.exe"" --import ""%1"""
#endif
#endif

[Files]
#ifdef DesktopBundle
Source: "{#DesktopPackage}\*"; DestDir: "{tmp}\runner-package"; Flags: dontcopy recursesubdirs createallsubdirs
#else
Source: "{#ProjectDir}\dist\My Agent Runner\*"; DestDir: "{tmp}\runner-package"; Flags: dontcopy recursesubdirs createallsubdirs
#endif
#ifndef SlimInstaller
Source: "{#ProjectDir}\.runtime\offline\MicrosoftEdgeWebView2RuntimeInstallerX64.exe"; Flags: dontcopy
#else
#ifdef DesktopBundle
Source: "{#ProjectDir}\.runtime\offline\MicrosoftEdgeWebview2Setup.exe"; Flags: dontcopy
#endif
#endif
Source: "{#ProjectDir}\install-client.ps1"; Flags: dontcopy
Source: "{#ProjectDir}\notification-identity.ps1"; Flags: dontcopy
Source: "{#ProjectDir}\assert-not-running.ps1"; Flags: dontcopy
Source: "{#ProjectDir}\assert-not-running.ps1"; DestDir: "{#UninstallDataDir}"; Flags: ignoreversion
Source: "{#ProjectDir}\uninstall-client.ps1"; DestDir: "{#UninstallDataDir}"; Flags: ignoreversion
Source: "{#ProjectDir}\notification-identity.ps1"; DestDir: "{#UninstallDataDir}"; Flags: ignoreversion

[Tasks]
Name: "startmenuicon"; Description: "Create a Start Menu shortcut"; GroupDescription: "Additional shortcuts:"

[Icons]
Name: "{#StartMenuShortcutBase}"; Filename: "{app}\my-agent-runner.exe"; WorkingDir: "{app}"; IconFilename: "{app}\my-agent-runner.exe"; AppUserModelID: "{#AppUserModelId}"; Tasks: startmenuicon

[InstallDelete]
Type: files; Name: "{#StartMenuShortcutBase}.lnk"; Check: RemoveStartMenuShortcut

[UninstallDelete]
; Deliberately no data deletion: credentials, ledgers, logs, settings and the
; WebView2 profile belong to the user and survive both upgrades and uninstalls.

[UninstallRun]
Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{#UninstallDataDir}\uninstall-client.ps1"" -InstallDirectory ""{app}""{#NotificationIdentityArgs}"; Flags: waituntilterminated runhidden; RunOnceId: "RemoveRunnerPrograms"

[CustomMessages]

[Code]
procedure DeinitializeSetup;
var I: Integer;
  LogPath, CopyPath: String;
begin
  { Retain the native log in TEMP if the source directory is not writable.
    An explicitly requested log should stay at the caller's chosen path. }
  for I := 1 to ParamCount do
    if CompareText(Copy(ParamStr(I), 1, 5), '/LOG=') = 0 then
      Exit;
  LogPath := ExpandConstant('{log}');
  if LogPath = '' then
    Exit;
  CopyPath := AddBackslash(ExpandConstant('{src}')) + 'MyAgentRunner-Setup-' +
    GetDateTimeString('yyyymmdd-hhnnss-zzz', '-', ':') + '.log';
  if not FileCopy(LogPath, CopyPath, True) then
    Log('Could not save an additional installation log next to Setup.exe: ' + CopyPath);
end;

function RemoveStartMenuShortcut: Boolean;
begin
  Result := not WizardIsTaskSelected('startmenuicon');
end;

function WebView2Installed: Boolean;
var Version: String;
begin
  Result := (RegQueryStringValue(HKLM32,
    'SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}',
    'pv', Version) and (Version <> '') and (Version <> '0.0.0.0')) or
    (RegQueryStringValue(HKCU,
    'SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}',
    'pv', Version) and (Version <> '') and (Version <> '0.0.0.0'));
end;

function NeedWebView2: Boolean;
begin
  Result := not WebView2Installed;
end;

function DirectoryHasEntries(Path: String): Boolean;
var FindRec: TFindRec;
begin
  Result := False;
  if FindFirst(AddBackslash(Path) + '*', FindRec) then
  begin
    try
      repeat
        if (FindRec.Name <> '.') and (FindRec.Name <> '..') then
        begin
          Result := True;
          Exit;
        end;
      until not FindNext(FindRec);
    finally
      FindClose(FindRec);
    end;
  end;
end;

function InstalledExe: String;
begin
  Result := ExpandConstant('{app}\my-agent-runner.exe');
end;

function RunnerRunning(ForUninstall: Boolean): Boolean;
var Code: Integer;
  Params, ScriptPath: String;
begin
  if ForUninstall then
    ScriptPath := ExpandConstant('{#UninstallDataDir}\assert-not-running.ps1')
  else
  begin
    ExtractTemporaryFile('assert-not-running.ps1');
    ScriptPath := ExpandConstant('{tmp}\assert-not-running.ps1');
  end;
  Params := '-NoProfile -ExecutionPolicy Bypass -File "' +
    ScriptPath + '" -InstallDirectory "' +
    ExpandConstant('{app}') + '"';
  { Any non-zero result, including a denied/failed process query, refuses the
    replacement. The client replacement script performs the same check again. }
  Result := not Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    Params, '', SW_HIDE, ewWaitUntilTerminated, Code) or (Code <> 0);
end;

function AssertRunnerStopped(ForUninstall: Boolean): Boolean;
begin
  Result := True;
  if RunnerRunning(ForUninstall) then
  begin
    if not WizardSilent then
      MsgBox('My Agent Runner is running. Quit it from the tray, then run this installer again. Your data has not been changed.', mbError, MB_OK);
    Result := False;
  end;
end;

function InstallClientParameters: String;
begin
  Result := '-NoProfile -ExecutionPolicy Bypass -File "' +
    ExpandConstant('{tmp}\install-client.ps1') + '" -PackageDirectory "' +
    ExpandConstant('{tmp}\runner-package') + '" -InstallDirectory "' +
    ExpandConstant('{app}') + '"';
#ifdef IsolatedTest
  Result := Result + '{#NotificationIdentityArgs}';
  if ExpandConstant('{param:RUNNER_TEST_FAIL_BEFORE_PROMOTION|0}') = '1' then
    Result := Result + ' -TestFailBeforePromotion';
#endif
end;

function RunAndCheck(FileName, Parameters, WorkingDirectory, StepName: String): String;
var Code: Integer;
begin
  Result := '';
  if not Exec(FileName, Parameters, WorkingDirectory, SW_HIDE,
    ewWaitUntilTerminated, Code) then
    Result := StepName + ' could not start: ' + SysErrorMessage(Code)
  else if Code <> 0 then
    Result := Format('%s failed (exit code %d). No user data was changed.', [StepName, Code]);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Result := '';
  if DirExists(ExpandConstant('{app}')) and
     not FileExists(InstalledExe) and
     DirectoryHasEntries(ExpandConstant('{app}')) then
    Result := 'The selected folder already contains files but is not a My Agent Runner installation. Choose an empty folder. If Setup.exe is in that folder, move Setup.exe elsewhere and run it again.'
  else if not AssertRunnerStopped(False) then
    Result := 'Quit My Agent Runner from the tray before upgrading.';
#ifdef SlimInstaller
#ifdef DesktopBundle
  if (Result = '') and NeedWebView2 then
  begin
    WizardForm.StatusLabel.Caption := 'Downloading Microsoft Edge WebView2 Runtime...';
    ExtractTemporaryFile('MicrosoftEdgeWebview2Setup.exe');
    Result := RunAndCheck(ExpandConstant('{tmp}\MicrosoftEdgeWebview2Setup.exe'),
      '/silent /install', ExpandConstant('{tmp}'), 'WebView2 installation');
    if (Result = '') and NeedWebView2 then
      Result := 'WebView2 is unavailable. Check your connection or use the offline installer.';
  end;
#else
  if (Result = '') and not WebView2Installed then
    Result := 'Microsoft Edge WebView2 Runtime is required. Install WebView2, then run this slim installer again.';
#endif
#endif

  if Result = '' then
  begin
    try
      ExtractTemporaryFiles('{tmp}\runner-package\*');
      ExtractTemporaryFile('install-client.ps1');
      ExtractTemporaryFile('notification-identity.ps1');
#ifndef SlimInstaller
      if NeedWebView2 then
      begin
        WizardForm.StatusLabel.Caption := 'Installing the bundled Microsoft Edge WebView2 Runtime...';
        ExtractTemporaryFile('MicrosoftEdgeWebView2RuntimeInstallerX64.exe');
        Result := RunAndCheck(
          ExpandConstant('{tmp}\MicrosoftEdgeWebView2RuntimeInstallerX64.exe'),
          '/silent /install', ExpandConstant('{tmp}'),
          'Microsoft Edge WebView2 Runtime installation');
      end;
#endif
      if Result = '' then
      begin
        WizardForm.StatusLabel.Caption := 'Installing My Agent Runner while preserving user data...';
        Result := RunAndCheck(
          ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
          InstallClientParameters, '', 'My Agent Runner installation');
      end;
    except
      Result := 'My Agent Runner installation could not be prepared: ' +
        GetExceptionMessage;
    end;
  end;
end;

function InitializeUninstall: Boolean;
begin
  Result := AssertRunnerStopped(True);
end;

param([ValidateSet('Environment','Shortcut','Desktop','Quit')]$Action, $Target)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
switch ($Action) {
  'Environment' {
    $name = 'Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}'
    $versions = foreach ($path in "HKLM:\SOFTWARE\WOW6432Node\$name", "HKCU:\SOFTWARE\$name") {
      if (Test-Path $path) { (Get-ItemProperty $path).pv }
    }
    $key = 'HKCU:\Software\Classes\AppUserModelId\com.zihao.my-agent-runner'
    $identity = if (Test-Path $key) { Get-ItemProperty $key | Select-Object DisplayName,ShowInSettings,IconUri }
    $win = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion'
    @{webview=@($versions); identity=$identity; windows="$($win.CurrentBuild).$($win.UBR)";
      powershell=$PSVersionTable.PSVersion.ToString(); clr=[Environment]::Version.ToString();
      occupied=(Test-Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{F410AC34-FE5D-475E-84DC-26C6881BFB23}_is1')
    } | ConvertTo-Json -Compress
  }
  'Shortcut' {
    $folder = (New-Object -ComObject Shell.Application).NameSpace((Split-Path $Target))
    $item = $folder.ParseName((Split-Path $Target -Leaf))
    @{target=(New-Object -ComObject WScript.Shell).CreateShortcut($Target).TargetPath;
      id=$item.ExtendedProperty('System.AppUserModel.ID')} | ConvertTo-Json -Compress
  }
  'Desktop' {
    $app = Get-Process -Id $Target
    $children = Get-CimInstance Win32_Process -Filter "ParentProcessId=$Target"
    @{window=($app.MainWindowHandle -ne 0); children=@($children | ForEach-Object ExecutablePath)} | ConvertTo-Json -Compress
  }
  'Quit' {
    Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class Tray {
  [DllImport("user32", CharSet=CharSet.Unicode)] public static extern IntPtr FindWindowEx(IntPtr parent, IntPtr after, string cls, string title);
  [DllImport("user32")] public static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
  [DllImport("user32")] public static extern bool PostMessage(IntPtr hwnd, uint msg, IntPtr wp, IntPtr lp);
}
'@
    $h = [IntPtr]::Zero
    while (($h = [Tray]::FindWindowEx([IntPtr]::Zero,$h,'MyAgentRunnerTray','My Agent Desktop')) -ne [IntPtr]::Zero) {
      [uint32]$owner = 0
      [void][Tray]::GetWindowThreadProcessId($h,[ref]$owner)
      if ($owner -eq [uint32]$Target -and [Tray]::PostMessage($h,273,[IntPtr]1002,[IntPtr]::Zero)) { exit 0 }
    }
    throw 'Tray not found'
  }
}

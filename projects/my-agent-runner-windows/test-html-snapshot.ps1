param(
  [string]$PackageDirectory = "$PSScriptRoot\dist\My Agent Runner"
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$package = (Resolve-Path -LiteralPath $PackageDirectory).Path
$library = Join-Path $package 'desktop_shell.dll'
if (!(Test-Path -LiteralPath $library -PathType Leaf)) {
  throw "Missing packaged desktop shell: $library"
}
if ([Threading.Thread]::CurrentThread.GetApartmentState() -ne 'STA') {
  throw 'Run the HTML snapshot test from an STA PowerShell process.'
}

$root = Join-Path ([IO.Path]::GetTempPath()) ('runner-html-snapshot-' + [guid]::NewGuid())
$oldLocalAppData = $env:LOCALAPPDATA
New-Item -ItemType Directory -Force $root, "$root\local" | Out-Null
$env:LOCALAPPDATA = "$root\local"

Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;

public static class RunnerDesktopShellSnapshot {
  [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
  [return: MarshalAs(UnmanagedType.Bool)]
  public static extern bool SetDllDirectory(string path);

  [DllImport("desktop_shell.dll", CallingConvention = CallingConvention.Cdecl)]
  public static extern IntPtr desktop_render_html_snapshot(
    [MarshalAs(UnmanagedType.LPUTF8Str)] string htmlPath,
    [MarshalAs(UnmanagedType.LPUTF8Str)] string pngPath,
    int width,
    int height,
    double scale,
    int extraDelayMs);
}
'@

try {
  if (![RunnerDesktopShellSnapshot]::SetDllDirectory($package)) {
    throw "Could not add the package DLL directory: $([Runtime.InteropServices.Marshal]::GetLastWin32Error())"
  }

  $missing = [RunnerDesktopShellSnapshot]::desktop_render_html_snapshot(
    "$root\missing.html", "$root\missing.png", 320, 180, 1.5, 0)
  if ($missing -eq [IntPtr]::Zero) { throw 'A missing HTML input was accepted.' }
  $missingMessage = [Runtime.InteropServices.Marshal]::PtrToStringAnsi($missing)
  if ($missingMessage -ne 'HTML file does not exist') {
    throw "Unexpected missing-input error: $missingMessage"
  }

  $html = Join-Path $root 'poster.html'
  $png = Join-Path $root 'poster.png'
  Set-Content -LiteralPath $html -Encoding UTF8 -Value @'
<!doctype html><html><head><meta charset="utf-8"><style>
html,body{margin:0;width:100%;height:100%;overflow:hidden}
body{background:linear-gradient(135deg,#102a43,#e85d75);color:white;
font-family:"Microsoft YaHei",sans-serif;display:flex;align-items:center;
justify-content:center;font-size:42px;font-weight:700}
</style></head><body>Windows 快照</body></html>
'@
  $errorPointer = [RunnerDesktopShellSnapshot]::desktop_render_html_snapshot(
    $html, $png, 320, 180, 1.5, 0)
  if ($errorPointer -ne [IntPtr]::Zero) {
    $message = [Runtime.InteropServices.Marshal]::PtrToStringAnsi($errorPointer)
    throw "HTML snapshot failed: $message"
  }
  if (!(Test-Path -LiteralPath $png -PathType Leaf)) { throw 'HTML snapshot did not create a PNG.' }

  Add-Type -AssemblyName System.Drawing
  $image = [Drawing.Image]::FromFile($png)
  try {
    if ($image.Width -ne 480 -or $image.Height -ne 270) {
      throw "Unexpected PNG dimensions: $($image.Width)x$($image.Height)"
    }
  } finally {
    $image.Dispose()
  }
  if ((Get-Item -LiteralPath $png).Length -lt 2000) { throw 'HTML snapshot output is unexpectedly small.' }
  Write-Host 'PASS: Windows WebView2 HTML snapshot validates input and renders the requested PNG dimensions'
} finally {
  [void][RunnerDesktopShellSnapshot]::SetDllDirectory($null)
  $env:LOCALAPPDATA = $oldLocalAppData
  Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}

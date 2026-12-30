$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$path = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('PATH_BASE64'))
$targets = @($path)
if ([IO.Path]::GetExtension($path) -in '.lnk','.url') {
    $shortcut = (New-Object -ComObject WScript.Shell).CreateShortcut($path)
    $iconPath = [Environment]::ExpandEnvironmentVariables(([string]$shortcut.IconLocation -replace ',\s*-?\d+$','').Trim('"'))
    $targets = @($iconPath, $shortcut.TargetPath)
}
foreach ($file in $targets) {
    if (!$file -or $file.StartsWith('\\') -or ![IO.File]::Exists($file)) { continue }
    try {
        $icon = [Drawing.Icon]::ExtractAssociatedIcon($file)
        if (!$icon) { continue }
        $stream = New-Object IO.MemoryStream
        $icon.ToBitmap().Save($stream, [Drawing.Imaging.ImageFormat]::Png)
        $stream.WriteTo([Console]::OpenStandardOutput())
        exit 0
    } catch { continue }
}
exit 2

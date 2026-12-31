#Requires -Version 7.4
param([switch]$Initialize, [string]$Directory, [string]$Tag, [string]$Android, [string]$Windows)
$ErrorActionPreference='Stop'
$root = Split-Path $PSScriptRoot
$public = Join-Path $root 'android/app/src/main/res/raw/update_key.der'
$folder = Join-Path $env:LOCALAPPDATA 'PhonePCBridgePublisher'
$private = Join-Path $folder 'release-key.dpapi'
$key = [Security.Cryptography.ECDsa]::Create([Security.Cryptography.ECCurve+NamedCurves]::nistP256)
try {
    if ($Initialize) {
        if ((Test-Path $private) -or (Test-Path $public)) { throw 'Signing key already exists' }
        [IO.Directory]::CreateDirectory($folder) | Out-Null
        $protected = [Security.Cryptography.ProtectedData]::Protect($key.ExportPkcs8PrivateKey(),$null,'CurrentUser')
        [IO.File]::WriteAllBytes($private,$protected)
        [IO.File]::WriteAllBytes($public,$key.ExportSubjectPublicKeyInfo())
        return
    }
    $bytes = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($private),$null,'CurrentUser')
    $count=0
    $key.ImportPkcs8PrivateKey($bytes,[ref]$count)
    if ([Convert]::ToBase64String($key.ExportSubjectPublicKeyInfo()) -cne [Convert]::ToBase64String([IO.File]::ReadAllBytes($public))) {throw 'Incorrect signing key'}
    foreach ($v in $Tag,$Android,$Windows) {
        if ($v -notmatch '^[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}$') {throw 'Expected major.minor.patch'}
    }
    $manifest = @{tag=$Tag}
    foreach ($ext in 'apk','exe') {
        $asset=Join-Path $Directory "phone-pc-bridge.$ext"
        $version=if ($ext -eq 'apk') {$Android} else {$Windows}
        $manifest[$ext]=@{version=$version;sha256=(Get-FileHash -LiteralPath $asset).Hash.ToLowerInvariant()}
    }
    $data=[Text.Encoding]::UTF8.GetBytes(($manifest | ConvertTo-Json -Compress))
    $sig=$key.SignData($data,[Security.Cryptography.HashAlgorithmName]::SHA256,[Security.Cryptography.DSASignatureFormat]::Rfc3279DerSequence)
    @{payload=[Convert]::ToBase64String($data);signature=[Convert]::ToBase64String($sig)} | ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM (Join-Path $Directory 'updates.json')
} finally { $key.Dispose() }

# Exercise the embedded setup with in-memory rules only, without admin rights.
$ErrorActionPreference = 'Stop'
$source = Get-Content (Join-Path $PSScriptRoot '../src/firewall.ps1') -Raw
$setup = [scriptblock]::Create($source.Split([string[]]@('if (!$elevate)'),[System.StringSplitOptions]::None)[0])
. $setup
$exe = [Diagnostics.Process]::GetCurrentProcess().MainModule.FileName
$leaf = [IO.Path]::GetFileName($exe)
$fake = [pscustomobject]@{CurrentProfileTypes=2;Rules=[Collections.Generic.List[object]]::new()}
function New-Object([string]$ComObject) {
    if ($ComObject -eq 'HNetCfg.FwPolicy2') {return $fake}
    if ($ComObject -ne 'HNetCfg.FWRule') {throw 'Unexpected object'}
    [pscustomobject]@{Name='';Description='';Direction=1;Action=0;Profiles=2;LocalPorts='*';RemotePorts='*'
      ApplicationName=$exe;Protocol=6;RemoteAddresses='*';LocalAddresses='*';EdgeTraversal=$false
      Enabled=$true;InterfaceTypes='All';ServiceName=$null}
}
function Assert-Check([int]$expected, [bool]$apply=$false) {
    $actual = & $configure $PID 8765 8766 $apply
    if ($actual -ne $expected) {throw "Expected $expected, got $actual"}
}
Assert-Check 4
if ($fake.Rules.Count) {throw 'Read-only check changed rules'}
Assert-Check 0 $true
Assert-Check 0
Assert-Check 0 $true
if ($fake.Rules.Count -ne 2) {throw 'Duplicate rules'}
foreach ($r in $fake.Rules) {
    if ($r.RemoteAddresses -ne 'LocalSubnet' -or $r.Profiles -ne 2 -or $r.ApplicationName -ne $exe -or
        $r.Action -ne 1 -or $r.EdgeTraversal -or $r.Direction -ne 1) {throw 'Wrong scope'}
}
if ($fake.Rules[0].Protocol -ne 6 -or $fake.Rules[0].LocalPorts -ne '8765' -or
    $fake.Rules[1].Protocol -ne 17 -or $fake.Rules[1].LocalPorts -ne '8766') {throw 'Wrong ports'}
$fake.Rules.Clear()
foreach ($proto in 6,17) {
    $r = New-Object -ComObject HNetCfg.FWRule
    $r.Name=$leaf
    $r.Description=$leaf
    $r.Protocol=$proto
    $fake.Rules.Add($r)
}
Assert-Check 5
$fake.Rules[1].Name='Administrator'
Assert-Check 3 $true
if ($fake.Rules[0].Action -ne 0) {throw 'Changed rules before validation'}
$fake.Rules[1].Name=$leaf
Assert-Check 0 $true
Assert-Check 0
if ($fake.Rules.Count -ne 2) {throw 'Expected repair in place'}
$fake.CurrentProfileTypes = 4
Assert-Check 2 $true
'Firewall scenarios passed'

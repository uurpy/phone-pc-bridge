# Embedded in the executable. Only the numeric process ID and ports come from Rust.
$ErrorActionPreference = 'Stop'
$configure = {
    param([int]$bridgeId, [int]$tcp, [int]$udp, [bool]$apply)
    $ErrorActionPreference = 'Stop'
    $exe = [Diagnostics.Process]::GetProcessById($bridgeId).MainModule.FileName
    if (!$exe -or $tcp -lt 1 -or $udp -lt 1) { return 1 }
    $policy = New-Object -ComObject HNetCfg.FwPolicy2
    if (!($policy.CurrentProfileTypes -band 2)) { return 2 }
    $rules = @($policy.Rules | Where-Object {
        $_.Enabled -and $_.Direction -eq 1 -and ($_.Profiles -band 2) -and $_.ApplicationName -eq $exe
    })
    $pending = @()
    foreach ($proto in 6,17) {
        $port = if ($proto -eq 6) { [string]$tcp } else { [string]$udp }
        $allowed = $false
        $blocked = @()
        foreach ($r in $rules) {
            if ($r.Protocol -notin $proto,256) { continue }
            if ($r.Action -eq 0) {
                # Only repair the standard private-profile pair created by Windows.
                $leaf = [IO.Path]::GetFileName($exe)
                if ($r.Name -ne $leaf -or $r.Description -ne $leaf -or $r.Profiles -ne 2 -or
                    $r.Protocol -ne $proto -or $r.LocalPorts -ne '*' -or $r.RemotePorts -ne '*' -or
                    $r.LocalAddresses -ne '*' -or $r.RemoteAddresses -ne '*' -or
                    $r.InterfaceTypes -ne 'All' -or $r.ServiceName) { return 3 }
                $blocked += $r
            } elseif (($r.Protocol -eq 256 -or $r.LocalPorts -in '*',$port) -and
                      $r.RemoteAddresses -in '*','LocalSubnet' -and !$r.ServiceName) {
                $allowed = $true
            }
        }
        if ($blocked.Count -gt 1) { return 3 }
        if ($blocked.Count -or !$allowed) {
            $pending += @{Protocol=$proto; Port=$port; Block=$blocked[0]}
        }
    }
    if (!$pending.Count) { return 0 }
    if (!$apply) {
        foreach ($item in $pending) { if ($item.Block) { return 5 } }
        return 4
    }
    foreach ($item in $pending) {
        $rule = $item.Block
        if (!$rule) {
            $rule = New-Object -ComObject HNetCfg.FWRule
            $rule.Name = 'Phone PC Bridge ' + $item.Protocol + ' ' + $item.Port + ' ' + [guid]::NewGuid()
            $rule.ApplicationName = $exe
            $rule.Direction = 1
            $rule.Profiles = 2
            $rule.Protocol = $item.Protocol
        }
        $rule.LocalPorts = $item.Port
        $rule.RemoteAddresses = 'LocalSubnet'
        $rule.EdgeTraversal = $false
        $rule.Action = 1
        if (!$item.Block) {
            $rule.Enabled = $true
            $policy.Rules.Add($rule)
        }
    }
    return 0
}
if (!$elevate) { exit (& $configure $bridgeId $tcp $udp $false) }
# No executable paths, config text or user-supplied strings are inserted into the command.
$code = 'exit (& {' + $configure.ToString() + '} ' + $bridgeId + ' ' + $tcp + ' ' + $udp + ' $true)'
$argsLine = '-NoProfile -NonInteractive -Command ' + [char]34 + $code + [char]34
try {
    $helper = Start-Process -FilePath ($PSHOME + '\powershell.exe') -ArgumentList $argsLine -Verb RunAs -WindowStyle Hidden -Wait -PassThru
    exit $helper.ExitCode
} catch { exit 6 }

#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess=$true, ConfirmImpact='High')]
param(
    [Parameter(Mandatory=$true)]
    [ValidateSet('Register','Unregister','Status')]
    [string]$Action,
    [Parameter(Mandatory=$true)]
    [ValidateSet('x86','x64')]
    [string]$Architecture,
    [string]$DllPath
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT') { throw 'Windows only.' }
if ($Architecture -eq 'x64' -and -not [Environment]::Is64BitOperatingSystem) {
    throw 'x64 registration requires 64-bit Windows.'
}
$view = if ($Architecture -eq 'x86') { [Microsoft.Win32.RegistryView]::Registry32 } else { [Microsoft.Win32.RegistryView]::Registry64 }
$parentPath = 'SOFTWARE\PassThruSupport.04.04'
$keyName = 'CamaroDiag - Virtual PassThru Laboratory'
$fullKey = "$parentPath\$keyName"
$marker = 'CamaroDiag.CDPT1.VirtualLab.v1'
$displayName = "CamaroDiag Virtual PassThru (LAB ONLY, $Architecture)"
function Get-DllMachine([string]$Path) {
    $stream = [IO.File]::Open($Path,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::Read)
    try {
        $reader = [IO.BinaryReader]::new($stream)
        if ($stream.Length -lt 256 -or $reader.ReadUInt16() -ne 0x5A4D) { throw 'Not a PE file.' }
        $stream.Position = 0x3C
        $offset = $reader.ReadUInt32()
        if ($offset -gt ($stream.Length - 24)) { throw 'Invalid PE offset.' }
        $stream.Position = $offset
        if ($reader.ReadUInt32() -ne 0x4550) { throw 'Invalid PE signature.' }
        $machine = $reader.ReadUInt16()
        $stream.Position = $offset + 22
        if (($reader.ReadUInt16() -band 0x2000) -eq 0) { throw 'PE is not a DLL.' }
        return $machine
    } finally { $stream.Dispose() }
}
function Get-TrustedDll([string]$Path) {
    if ([string]::IsNullOrWhiteSpace($Path)) { throw '-DllPath is required for Register.' }
    $item = Get-Item -LiteralPath $Path
    if ($item.PSIsContainer -or $item.Name -cne 'CamaroDiagVirtualPassThru.dll') {
        throw 'Expected CamaroDiagVirtualPassThru.dll.'
    }
    $full = $item.FullName
    # Register only a deliberately staged copy under an administrator-managed
    # Program Files directory; never a download, UNC share or build tree.
    $roots = @($env:ProgramFiles, [Environment]::GetEnvironmentVariable('ProgramFiles(x86)'), [Environment]::GetEnvironmentVariable('ProgramW6432'))
    $allowed = $false
    foreach ($root in $roots) {
        if (-not [string]::IsNullOrWhiteSpace($root)) {
            $prefix = [IO.Path]::GetFullPath($root).TrimEnd('\') + '\'
            if ($full.StartsWith($prefix,[StringComparison]::OrdinalIgnoreCase)) { $allowed = $true }
        }
    }
    if (-not $allowed) { throw 'Stage the reviewed DLL under an administrator-controlled Program Files directory first.' }
    $current = $item
    while ($null -ne $current) {
        if (($current.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) { throw 'Reparse points are not accepted.' }
        if ($current -is [IO.FileInfo]) { $current = $current.Directory } else { $current = $current.Parent }
    }
    $expected = if ($Architecture -eq 'x86') { 0x014C } else { 0x8664 }
    if ((Get-DllMachine $full) -ne $expected) { throw 'DLL architecture does not match registry view.' }
    return $full
}
function Test-OwnedKey([Microsoft.Win32.RegistryKey]$Key) {
    if ($Key.SubKeyCount -ne 0 -or $Key.GetValue('CamaroDiagOwner') -cne $marker) { return $false }
    $expectedNames = @('CamaroDiagOwner','Name','Vendor','FunctionLibrary','ConfigApplication','ISO15765')
    $names = @($Key.GetValueNames())
    if ($names.Count -ne $expectedNames.Count -or @($names | Where-Object { $_ -cnotin $expectedNames }).Count -ne 0) { return $false }
    foreach ($name in $expectedNames) {
        $kind = if ($name -eq 'ISO15765') { [Microsoft.Win32.RegistryValueKind]::DWord } else { [Microsoft.Win32.RegistryValueKind]::String }
        if ($Key.GetValueKind($name) -ne $kind) { return $false }
    }
    return ($Key.GetValue('Name') -ceq $displayName -and
        $Key.GetValue('Vendor') -ceq 'CamaroDiag (virtual laboratory)' -and
        $Key.GetValue('ConfigApplication') -ceq '' -and
        $Key.GetValue('ISO15765') -eq 1 -and
        -not [string]::IsNullOrWhiteSpace($Key.GetValue('FunctionLibrary')))
}
if ($Action -ne 'Register' -and $DllPath) { throw '-DllPath applies only to Register.' }
$dll = if ($Action -eq 'Register') { Get-TrustedDll $DllPath } else { $null }
$base = [Microsoft.Win32.RegistryKey]::OpenBaseKey([Microsoft.Win32.RegistryHive]::LocalMachine,$view)
try {
    $existing = $base.OpenSubKey($fullKey,$false)
    $present = $null -ne $existing
    $owned = $false
    $existingPath = $null
    if ($present) {
        try {
            $owned = Test-OwnedKey $existing
            $existingPath = $existing.GetValue('FunctionLibrary')
        } finally { $existing.Dispose() }
    }
    if ($Action -eq 'Status') {
        [pscustomobject]@{ Architecture=$Architecture; RegistryView=$view.ToString(); Key="HKLM\$fullKey"; Present=$present; Owned=$owned; FunctionLibrary=$existingPath }
        return
    }
    if ($present -and -not $owned) { throw 'Conflicting or modified key: refusing to change it.' }
    if ($Action -eq 'Register' -and $present) {
        if ($existingPath -ne $dll) { throw 'Existing owned registration points elsewhere. Unregister explicitly first.' }
        Write-Output "Already registered: $Architecture $dll"
        return
    }
    if ($Action -eq 'Unregister' -and -not $present) {
        Write-Output "No virtual registration: $Architecture"
        return
    }
    if (-not $PSCmdlet.ShouldProcess("HKLM\$fullKey ($view)",$Action)) { return }
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = [Security.Principal.WindowsPrincipal]::new($identity)
    if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) { throw 'Run this explicit registry operation from an elevated PowerShell.' }
    # Serialize both registration and removal; never alter a foreign leaf.
    $mutex = [Threading.Mutex]::new($false,"Global\CamaroDiagVirtualPassThru-$Architecture")
    $locked = $false
    try {
        try { $locked = $mutex.WaitOne(5000) }
        catch [Threading.AbandonedMutexException] { $locked = $true }
        if (-not $locked) { throw 'Another registration operation is in progress.' }
        if ($Action -eq 'Unregister') {
            $parent = $base.OpenSubKey($parentPath,$true)
            if ($null -eq $parent) { throw 'Registry changed; retry Status.' }
            try {
                $check = $parent.OpenSubKey($keyName,$false)
                if ($null -eq $check) { throw 'Registry changed; retry Status.' }
                try {
                    if (-not (Test-OwnedKey $check) -or $check.GetValue('FunctionLibrary') -ne $existingPath) {
                        throw 'Ownership or path changed; refusing deletion.'
                    }
                } finally { $check.Dispose() }
                $parent.DeleteSubKey($keyName,$true)
            } finally { $parent.Dispose() }
            Write-Output "Unregistered $Architecture. DLL and other devices untouched."
            return
        }
        $parent = $base.CreateSubKey($parentPath)
        try {
            $conflict = $parent.OpenSubKey($keyName,$false)
            if ($null -ne $conflict) { $conflict.Dispose(); throw 'Registry changed; refusing overwrite.' }
            $key = $parent.CreateSubKey($keyName)
            try {
                $key.SetValue('CamaroDiagOwner',$marker,[Microsoft.Win32.RegistryValueKind]::String)
                $key.SetValue('Name',$displayName,[Microsoft.Win32.RegistryValueKind]::String)
                $key.SetValue('Vendor','CamaroDiag (virtual laboratory)',[Microsoft.Win32.RegistryValueKind]::String)
                $key.SetValue('FunctionLibrary',$dll,[Microsoft.Win32.RegistryValueKind]::String)
                $key.SetValue('ConfigApplication','',[Microsoft.Win32.RegistryValueKind]::String)
                $key.SetValue('ISO15765',1,[Microsoft.Win32.RegistryValueKind]::DWord)
                $key.Flush()
            } catch {
                $key.Dispose()
                # Only this newly created leaf is eligible for rollback.
                $parent.DeleteSubKey($keyName,$false)
                throw
            } finally { $key.Dispose() }
        } finally { $parent.Dispose() }
    } finally {
        if ($locked) { $mutex.ReleaseMutex() }
        $mutex.Dispose()
    }
    Write-Output "Registered $displayName. Explicit process opt-in and CDPT/1 endpoint are still required."
} finally { $base.Dispose() }

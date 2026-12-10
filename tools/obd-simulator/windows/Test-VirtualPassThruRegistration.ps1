#Requires -Version 5.1
# Read-only registration preflight. Does not enroll a DLL or alter any key.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)]
    [ValidateSet('x86','x64')]
    [string]$Architecture,
    [Parameter(Mandatory=$true)]
    [string]$DllPath
)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$register=Join-Path $PSScriptRoot 'Register-VirtualPassThru.ps1'
function Get-Snapshot {
    $result=& $register -Action Status -Architecture $Architecture
    return ($result | ConvertTo-Json -Compress)
}
$before=Get-Snapshot
$status=$before | ConvertFrom-Json
if ($status.Present -and -not $status.Owned) { throw 'Conflicting registry key. Preflight stops without changing it.' }
& $register -Action Register -Architecture $Architecture -DllPath $DllPath -WhatIf
if ((Get-Snapshot) -cne $before) { throw 'Register dry-run changed registry state.' }
& $register -Action Unregister -Architecture $Architecture -WhatIf
if ((Get-Snapshot) -cne $before) { throw 'Unregister dry-run changed registry state.' }
if ([Environment]::Is64BitOperatingSystem) {
    $other=if ($Architecture -eq 'x86') { 'x64' } else { 'x86' }
    $wrongBefore=(& $register -Action Status -Architecture $other | ConvertTo-Json -Compress)
    $refused=$false
    try { & $register -Action Register -Architecture $other -DllPath $DllPath -WhatIf }
    catch {
        if ($_.Exception.Message -like '*architecture does not match registry view*') { $refused=$true }
        else { throw }
    }
    if (-not $refused) { throw 'DLL architecture mismatch not rejected.' }
    $wrongAfter=(& $register -Action Status -Architecture $other | ConvertTo-Json -Compress)
    if ($wrongBefore -cne $wrongAfter) { throw 'Architecture mismatch changed the other registry view.' }
}
Write-Output 'PASS: read-only preflight; actual registration and software discovery remain untested.'

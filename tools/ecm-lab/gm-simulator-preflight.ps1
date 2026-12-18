# Read-only check for the external simulator. No installation, registry
# changes, driver loading or CAN connections. Run in isolated Windows VM.
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw 'Windows VM required'
}
$results = foreach ($view in @([Microsoft.Win32.RegistryView]::Registry32,
                              [Microsoft.Win32.RegistryView]::Registry64)) {
    $base = [Microsoft.Win32.RegistryKey]::OpenBaseKey(
        [Microsoft.Win32.RegistryHive]::LocalMachine, $view)
    try {
        $key = $base.OpenSubKey('SOFTWARE\PassThruSupport.04.04\GmEcuSim', $false)
        if ($null -eq $key) {
            [pscustomobject]@{ View=$view.ToString(); Registered=$false; DllExists=$false }
            continue
        }
        try {
            $dll = $key.GetValue('FunctionLibrary')
            $exists = ($dll -is [string]) -and
                      [IO.Path]::IsPathRooted($dll) -and
                      (Test-Path -LiteralPath $dll -PathType Leaf)
            [pscustomobject]@{ View=$view.ToString(); Registered=$true; DllExists=[bool]$exists }
        } finally { $key.Dispose() }
    } finally { $base.Dispose() }
}
$results | Format-Table -AutoSize
if (@($results | Where-Object { -not $_.Registered -or -not $_.DllExists }).Count -ne 0) {
    Write-Warning 'External simulator not fully registered. Follow upstream instructions in isolated VM.'
    exit 2
}
Write-Output 'Registry preflight only; no DLL or simulated session validated.'

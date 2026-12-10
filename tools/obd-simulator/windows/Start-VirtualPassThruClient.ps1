#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess=$true)]
param(
    [Parameter(Mandatory=$true)]
    [string]$Application,
    [Parameter(Mandatory=$true)]
    [string]$BenchHost,
    [ValidateRange(1,65535)]
    [int]$Port=35000,
    [string[]]$ApplicationArguments=@(),
    [Parameter(Mandatory=$true)]
    [switch]$ConfirmLab
)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
if ($env:OS -ne 'Windows_NT') { throw 'Windows only.' }
if (-not $ConfirmLab) { throw 'Confirm that the target is an isolated synthetic bench.' }
if ($BenchHost -notmatch '^(0|[1-9][0-9]{0,2})(\.(0|[1-9][0-9]{0,2})){3}$') {
    throw 'An explicit canonical IPv4 address is required.'
}
$address=$null
if (-not [Net.IPAddress]::TryParse($BenchHost,[ref]$address) -or $address.AddressFamily -ne [Net.Sockets.AddressFamily]::InterNetwork) {
    throw 'Invalid IPv4 address.'
}
$b=$address.GetAddressBytes()
if (-not ($b[0] -eq 127 -or $b[0] -eq 10 -or
    ($b[0] -eq 172 -and $b[1] -ge 16 -and $b[1] -le 31) -or
    ($b[0] -eq 192 -and $b[1] -eq 168))) {
    throw 'Only loopback or RFC1918 addresses are accepted.'
}
$exe=Get-Item -LiteralPath $Application
if ($exe.PSIsContainer -or $exe.Extension -ine '.exe' -or ($exe.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'Select an explicit local executable.'
}
if ($exe.FullName.StartsWith('\\')) { throw 'Network executables are not accepted.' }
if (-not $PSCmdlet.ShouldProcess($exe.FullName,"Start with virtual lab opt-in at $BenchHost port $Port")) { return }
$identity=[Security.Principal.WindowsIdentity]::GetCurrent()
$principal=[Security.Principal.WindowsPrincipal]::new($identity)
if ($principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Launch the diagnostic application from a non-elevated PowerShell.'
}
$settings=@{
    CAMARODIAG_VIRTUAL_PT='1'
    CAMARODIAG_VIRTUAL_HOST=$BenchHost
    CAMARODIAG_VIRTUAL_PORT=$Port.ToString([Globalization.CultureInfo]::InvariantCulture)
}
$previous=@{}
foreach ($key in $settings.Keys) { $previous[$key]=[Environment]::GetEnvironmentVariable($key,'Process') }
try {
    foreach ($key in $settings.Keys) { [Environment]::SetEnvironmentVariable($key,$settings[$key],'Process') }
    Write-Host 'Virtual lab enabled for this child process only. Choose CamaroDiag Virtual PassThru (LAB ONLY).'
    & $exe.FullName @ApplicationArguments
} finally {
    foreach ($key in $settings.Keys) { [Environment]::SetEnvironmentVariable($key,$previous[$key],'Process') }
}

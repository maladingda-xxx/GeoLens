[CmdletBinding()]
param([switch]$PrepareOnly)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
function Invoke-GeoCommand {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}
try {
    $pythonPath = 'build\gateway-env\Scripts\python.exe'
    if (-not (Test-Path -LiteralPath $pythonPath)) {
        Invoke-GeoCommand python @('-m','venv','build\gateway-env')
    }
    Invoke-GeoCommand $pythonPath @('-m','pip','install','--disable-pip-version-check','-q','-r','gateway\requirements.txt')
    Invoke-GeoCommand $pythonPath @('gateway\local_tls.py')
    Invoke-GeoCommand '.\gradlew.bat' @('-PgeoLensUsb=true',':app:assembleDebug','--console=plain')
    $dest = 'build\usb\GeoLens-usb.apk'
    New-Item -Path 'build\usb' -ItemType Directory -Force | Out-Null
    Copy-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk' -Destination $dest
    Write-Host "USB debug build ready: $dest"
    if ($PrepareOnly) { return }

    $sdkLine = Get-Content -LiteralPath local.properties | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    $sdkDir = if ($sdkLine) { $sdkLine.Substring(8).Replace('\:',':').Replace('\\','\') } else { $env:ANDROID_HOME }
    $adbPath = Join-Path $sdkDir 'platform-tools\adb.exe'
    $devices = @(& $adbPath devices | Where-Object { $_ -match '^\S+\s+device$' })
    if ($devices.Count -ne 1 -or $devices[0] -match '^emulator-') {
        throw 'Connect one physical phone, enable USB debugging and approve this PC on the phone.'
    }
    $serial = ($devices[0] -split '\s+')[0]
    Invoke-GeoCommand $adbPath @('-s',$serial,'install','-r',$dest)
    Invoke-GeoCommand $adbPath @('-s',$serial,'reverse','--no-rebind','tcp:8443','tcp:8443')
    try {
        Invoke-GeoCommand $pythonPath @('gateway\serve.py')
    } finally {
        & $adbPath -s $serial reverse --remove tcp:8443
    }
} finally {
    Pop-Location
}

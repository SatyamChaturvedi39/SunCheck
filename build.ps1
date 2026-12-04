[CmdletBinding()]
param(
    [string]$PythonExe,
    [string]$JavaHome,
    [string]$AndroidSdk,
    [switch]$SkipTraining,
    [switch]$Connected
)

$ErrorActionPreference = 'Stop'
$originalJava = $env:JAVA_HOME
$originalSdk = $env:ANDROID_HOME
Push-Location -LiteralPath $PSScriptRoot

function Invoke-Checked {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Executable $($Arguments -join ' ') exited with $LASTEXITCODE." }
}

try {
    $venv = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
    if (-not $SkipTraining) {
        if (-not (Test-Path -LiteralPath $venv)) {
            if ($PythonExe) { Invoke-Checked $PythonExe @('-m', 'venv', '.venv') }
            elseif (Get-Command py -ErrorAction SilentlyContinue) { Invoke-Checked 'py' @('-3.12', '-m', 'venv', '.venv') }
            else {
                $localPython = Join-Path $env:LOCALAPPDATA 'Programs\Python\Python312\python.exe'
                if (-not (Test-Path -LiteralPath $localPython)) { throw 'Install Python 3.12 or pass -PythonExe with its path.' }
                Invoke-Checked $localPython @('-m', 'venv', '.venv')
            }
        }
        Invoke-Checked $venv @('-m', 'pip', '--disable-pip-version-check', 'install', '-r', 'ml\requirements-lock.txt')
        Invoke-Checked $venv @('-m', 'pip', 'check')
        foreach ($step in @('fetch_data', 'prepare_data', 'train', 'export_models', 'evaluate', 'generate_demo_assets')) {
            Invoke-Checked $venv @("ml\$step.py")
        }
        New-Item -ItemType Directory -Path .cache -Force | Out-Null
        $testTemp = Join-Path $PSScriptRoot ('.cache\pytest-' + [guid]::NewGuid().ToString('N'))
        Invoke-Checked $venv @('-m', 'pytest', 'ml\tests', '-q', '--basetemp', $testTemp)
    }

    if (-not $JavaHome) {
        $studioJdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
        $cachedJdk = Get-ChildItem -LiteralPath "$env:USERPROFILE\.gradle\jdks" -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like '*-17-*' -and (Test-Path -LiteralPath (Join-Path $_.FullName 'bin\java.exe')) } |
            Select-Object -First 1 -ExpandProperty FullName
        if ($cachedJdk) { $JavaHome = $cachedJdk }
        elseif (Test-Path -LiteralPath (Join-Path $studioJdk 'bin\java.exe')) { $JavaHome = $studioJdk }
        else { $JavaHome = $env:JAVA_HOME }
    }
    if (-not $JavaHome -or -not (Test-Path -LiteralPath (Join-Path $JavaHome 'bin\java.exe'))) {
        throw 'Set JAVA_HOME or pass -JavaHome for a JDK compatible with Gradle 8.14.3 (JDK 17 verified).'
    }
    if (-not $AndroidSdk) { $AndroidSdk = $env:ANDROID_HOME }
    if (-not $AndroidSdk) { $AndroidSdk = $env:ANDROID_SDK_ROOT }
    if (-not $AndroidSdk) { $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (-not (Test-Path -LiteralPath (Join-Path $AndroidSdk 'platforms\android-35\android.jar'))) {
        throw 'Install Android SDK Platform 35 or pass -AndroidSdk with its path.'
    }

    $env:JAVA_HOME = $JavaHome
    $env:ANDROID_HOME = $AndroidSdk
    $tasks = @('-p', 'android', ':app:testDebugUnitTest', ':app:assembleDebug', '--console=plain')
    if ($Connected) { $tasks += ':app:connectedDebugAndroidTest' }
    Invoke-Checked '.\android\gradlew.bat' $tasks

    New-Item -ItemType Directory -Path dist -Force | Out-Null
    $apk = 'dist\SunCheck-Edge-debug.apk'
    Copy-Item -LiteralPath 'android\app\build\outputs\apk\debug\app-debug.apk' -Destination $apk -Force
    $hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  SunCheck-Edge-debug.apk" | Set-Content -LiteralPath 'dist\SHA256SUMS.txt' -Encoding ASCII
    Write-Host "Built $((Resolve-Path -LiteralPath $apk).Path)"
    Write-Host "SHA-256 $hash"
} finally {
    $env:JAVA_HOME = $originalJava
    $env:ANDROID_HOME = $originalSdk
    Pop-Location
}

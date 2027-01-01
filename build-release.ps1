param(
    [switch]$Install,
    [string]$DeviceId = "192.168.0.62:42677"
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$javaHome = Join-Path $env:USERPROFILE ".jdks\silentcore-17"
$signingDirectory = Join-Path $env:LOCALAPPDATA "ForceMuteSigning"
$buildDirectory = Join-Path $env:LOCALAPPDATA "ForceMuteReleaseBuild"
$releaseDirectory = Join-Path $env:LOCALAPPDATA "ForceMuteReleases"
$keystorePath = Join-Path $signingDirectory "forcemute-release.p12"
$passwordPath = Join-Path $signingDirectory "password.dpapi"
$androidBuildTools = Join-Path $env:LOCALAPPDATA "Android\Sdk\build-tools\36.0.0"
$apksigner = Join-Path $androidBuildTools "apksigner.bat"

if (-not (Test-Path -LiteralPath $keystorePath)) { throw "Release keystore not found." }
if (-not (Test-Path -LiteralPath $passwordPath)) { throw "DPAPI-protected keystore password not found." }
if (-not (Test-Path -LiteralPath $javaHome)) { throw "JDK 17 not found." }

$gradleFile = Get-Content (Join-Path $projectRoot "app\build.gradle.kts") -Raw
if ($gradleFile -notmatch 'versionName\s*=\s*"([^"]+)"') { throw "Could not read app version." }
$version = $Matches[1]
$unsignedApk = Join-Path $buildDirectory "app\build\outputs\apk\release\app-release-unsigned.apk"
New-Item -ItemType Directory -Force -Path $releaseDirectory | Out-Null
$releaseApk = Join-Path $releaseDirectory "ForceMute-$version.apk"
$initScript = Join-Path $env:TEMP "forcemute-release-build.init.gradle"
$initContent = @'
allprojects {
    buildDir = new File(System.getenv("FM_BUILD_DIRECTORY"), "${project.name}/build")
}
'@

$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"
$encryptedPassword = (Get-Content -LiteralPath $passwordPath -Raw -Encoding ascii).Trim()
$securePassword = ConvertTo-SecureString $encryptedPassword
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)

try {
    $env:FM_RELEASE_PASS = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
    $env:FM_BUILD_DIRECTORY = $buildDirectory
    Set-Content -LiteralPath $initScript -Value $initContent -Encoding ascii
    Push-Location $projectRoot
    try {
        & .\gradlew.bat --no-daemon --init-script $initScript assembleRelease
        if ($LASTEXITCODE -ne 0) { throw "Release build failed." }
    } finally {
        Pop-Location
    }

    & $apksigner sign --ks $keystorePath --ks-key-alias forcemute --ks-pass env:FM_RELEASE_PASS --key-pass env:FM_RELEASE_PASS --out $releaseApk $unsignedApk
    if ($LASTEXITCODE -ne 0) { throw "APK signing failed." }

    & $apksigner verify $releaseApk
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed." }

    if ($Install) {
        & (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe") -s $DeviceId install -r $releaseApk
        if ($LASTEXITCODE -ne 0) { throw "APK installation failed." }
    }

    Write-Output "Release APK ready: $releaseApk"
} finally {
    Remove-Item Env:FM_RELEASE_PASS -ErrorAction SilentlyContinue
    Remove-Item Env:FM_BUILD_DIRECTORY -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $initScript -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
    $securePassword.Dispose()
    $encryptedPassword = $null
}

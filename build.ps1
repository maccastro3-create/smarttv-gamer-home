<#
.SYNOPSIS
    Compiles, signs, and optionally installs SmartTV Gamer Home APK via ADB.
.PARAMETER SdkPath
    Path to Android SDK (containing platforms/android-33 and build-tools/33.0.2).
.PARAMETER TvIp
    Optional Android TV IP (e.g. 192.168.0.17) to install directly via ADB.
#>
param(
    [string]$SdkPath = "$env:ANDROID_HOME",
    [string]$TvIp = ""
)

$ErrorActionPreference = "Stop"
$proj = $PSScriptRoot
$build = Join-Path $proj "build"

if (-not $SdkPath -or -not (Test-Path $SdkPath)) {
    $fallback = Join-Path (Split-Path $proj -Parent) "android-sdk"
    if (Test-Path $fallback) { $SdkPath = $fallback }
    else { throw "Set -SdkPath or ANDROID_HOME pointing to your Android SDK." }
}

$bt = Join-Path $SdkPath "build-tools\33.0.2"
$androidJar = Join-Path $SdkPath "platforms\android-33\android.jar"

if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force -Path "$build\gen","$build\classes","$build\dex" | Out-Null

Write-Host "[1/6] Compiling resources (aapt2)..."
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] Linking resources..."
& "$bt\aapt2.exe" link -o "$build\unsigned.apk" -I $androidJar --manifest "$proj\AndroidManifest.xml" --java "$build\gen" "$build\res.zip" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] Compiling Java sources..."
& javac -source 8 -target 8 -encoding UTF-8 -classpath $androidJar -d "$build\classes" "$build\gen\com\custom\tclhome\R.java" "$proj\src\com\custom\tclhome\MainActivity.java"
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/6] Converting bytecode to DEX (d8)..."
$classFiles = Get-ChildItem -Path "$build\classes" -Filter "*.class" -Recurse | ForEach-Object { $_.FullName }
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --lib $androidJar --min-api 23 --output "$build\dex" @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Push-Location "$build\dex"
& jar -uf "$build\unsigned.apk" classes.dex
Pop-Location
if ($LASTEXITCODE -ne 0) { throw "jar pack failed" }

Write-Host "[5/6] Aligning APK (zipalign)..."
& "$bt\zipalign.exe" -f -p 4 "$build\unsigned.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/6] Signing APK (apksigner)..."
$ks = Join-Path $proj "debug-release.keystore"
if (-not (Test-Path $ks)) {
    & keytool -genkeypair -keystore $ks -storepass smarttv123 -alias smarttv -keypass smarttv123 -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=SmartTVGamerHome,O=OpenSource,C=BR"
}
$outApk = Join-Path $build "SmartTVGamerHome.apk"
& java -jar "$bt\lib\apksigner.jar" sign --ks $ks --ks-pass pass:smarttv123 --key-pass pass:smarttv123 --out $outApk "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "Build succeeded: $outApk ($([math]::Round((Get-Item $outApk).Length / 1KB, 1)) KB)"

if ($TvIp) {
    Write-Host "Installing on Android TV ($TvIp:5555)..."
    adb connect "${TvIp}:5555"
    adb -s "${TvIp}:5555" install -r $outApk
    adb -s "${TvIp}:5555" shell pm grant com.custom.tclhome android.permission.READ_TV_LISTINGS
    adb -s "${TvIp}:5555" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
}

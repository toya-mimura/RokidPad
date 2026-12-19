# RokidPad をビルドして、ケーブルでつないだグラスにインストール＆起動する
# 使い方: powershell -ExecutionPolicy Bypass -File tools\build-install.ps1
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
$env:JAVA_HOME = 'C:\Android\jdk17'
$env:ANDROID_HOME = 'C:\Android\Sdk'
$env:Path = "C:\Android\jdk17\bin;" + [Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')

if (-not (Test-Path 'ime\src\main\assets\skk.txt')) {
    Write-Host '辞書がないので作ります…'
    & powershell -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'convert-skk.ps1')
}

cmd /c "C:\Android\gradle-8.7\bin\gradle.bat assembleDebug --console=plain"
if ($LASTEXITCODE -ne 0) { Write-Host 'ビルド失敗'; exit 1 }

# Wi-Fi補助アプリを先に入れる（RokidPadがその権限を使うため）
adb install -r wifihelper\build\outputs\apk\debug\wifihelper-debug.apk
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb install -r ember\build\outputs\apk\debug\ember-debug.apk
adb shell pm grant com.toyamimura.rokidpad android.permission.BLUETOOTH_SCAN
adb shell pm grant com.toyamimura.rokidpad android.permission.BLUETOOTH_CONNECT
adb shell input keyevent KEYCODE_WAKEUP
adb shell am start -n com.toyamimura.rokidpad/.MainActivity

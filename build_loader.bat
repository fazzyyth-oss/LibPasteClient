@echo off
setlocal EnableExtensions
chcp 65001 >nul
cd /d "%~dp0"

set "SDK=D:\proggrams\andriod"
set "BT=%SDK%\build-tools\36.0.0"
set "PLATFORM=%SDK%\platforms\android-37.0\android.jar"
set "JBR=D:\proggramsandroinstudio\jbr\bin"

if not exist "%PLATFORM%" (
  echo ERROR: android.jar not found at %PLATFORM%
  exit /b 1
)
if not exist "%BT%\aapt.exe" (
  echo ERROR: aapt.exe not found in %BT%
  exit /b 1
)
if not exist "..\_agent.js" (
  echo ERROR: ..\_agent.js not found. Compile LibPaste.ts first.
  exit /b 1
)
if not exist "vendor\frida-inject" (
  echo ERROR: vendor\frida-inject not found.
  exit /b 1
)
if not exist "fazzybypass.js" (
  echo ERROR: fazzybypass.js not found.
  exit /b 1
)
if not exist "update_config.properties" (
  echo ERROR: update_config.properties not found.
  exit /b 1
)

echo [1/8] Cleaning build folders...
if exist build\classes rmdir /s /q build\classes
if exist build\stage rmdir /s /q build\stage
mkdir build\classes
mkdir build\stage\assets
mkdir build\stage\dex

echo [2/8] Copying assets and res...
if not exist "java_bridge.js" (
  echo ERROR: java_bridge.js not found.
  exit /b 1
)
copy /y "..\_agent.js" "build\stage\assets\libpaste_agent.js" >nul
powershell -NoProfile -ExecutionPolicy Bypass -File "wrap_bridge.ps1" -Bridge "java_bridge.js" -Script "fazzybypass.js" -Out "build\stage\assets\fazzybypass.js"
if errorlevel 1 (
  echo wrap fazzybypass failed.
  exit /b 1
)
copy /y "vendor\frida-inject" "build\stage\assets\frida-inject.bin" >nul
copy /y "update_config.properties" "build\stage\assets\update_config.properties" >nul
xcopy /e /i /q /y "res" "build\stage\res" >nul

echo [3/8] Compiling Java...
"%JBR%\javac.exe" -source 8 -target 8 -encoding UTF-8 -classpath "%PLATFORM%" -d "build\classes" ^
  "src\com\fazzy\libpaste\MainActivity.java" ^
  "src\com\fazzy\libpaste\UpdateChecker.java" ^
  "src\com\fazzy\libpaste\UpdateConfig.java" ^
  "src\com\fazzy\libpaste\UpdateInfo.java" ^
  "src\com\fazzy\libpaste\Version.java"
if errorlevel 1 (
  echo Java compile failed.
  exit /b 1
)

echo [4/8] Dexing...
if exist "build\classes.jar" del /q "build\classes.jar"
"%JBR%\jar.exe" cf "build\classes.jar" -C "build\classes" .
if errorlevel 1 (
  echo Jar failed.
  exit /b 1
)
call "%BT%\d8.bat" --release --lib "%PLATFORM%" --output "build\stage\dex" "build\classes.jar"
if errorlevel 1 (
  echo Dex failed.
  exit /b 1
)

echo [5/8] Packaging base APK...
"%BT%\aapt.exe" package -f -M "AndroidManifest.xml" -S "build\stage\res" -A "build\stage\assets" -I "%PLATFORM%" -F "build\stage\base.apk"
if errorlevel 1 (
  echo aapt package failed.
  exit /b 1
)

echo [6/8] Adding classes.dex...
pushd "build\stage\dex"
"%BT%\aapt.exe" add "..\base.apk" "classes.dex"
if errorlevel 1 (
  popd
  echo aapt add dex failed.
  exit /b 1
)
popd

echo [7/8] Aligning...
"%BT%\zipalign.exe" -f 4 "build\stage\base.apk" "build\stage\aligned.apk"
if errorlevel 1 (
  echo zipalign failed.
  exit /b 1
)

echo [8/8] Signing...
if not exist "libpaste.keystore" (
  "%JBR%\keytool.exe" -genkeypair -keystore "libpaste.keystore" -alias libpaste -keyalg RSA -keysize 2048 -validity 10000 -storepass libpaste123 -keypass libpaste123 -dname "CN=LibPaste" >nul 2>&1
  if errorlevel 1 (
    echo keytool failed.
    exit /b 1
  )
)
call "%BT%\apksigner.bat" sign --ks "libpaste.keystore" --ks-key-alias libpaste --ks-pass pass:libpaste123 --key-pass pass:libpaste123 --v1-signing-enabled true --v2-signing-enabled true --out "..\LibPasteLoader.apk" "build\stage\aligned.apk"
if errorlevel 1 (
  echo apksigner failed.
  exit /b 1
)

echo BUILD_OK: ..\LibPasteLoader.apk
endlocal

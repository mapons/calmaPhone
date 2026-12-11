@echo off
chcp 65001 >nul
title Calma Launcher - Instalador y Device Owner

echo ======================================================
echo        Calma Launcher - Instalador y Device Owner       
echo ======================================================
echo.

REM 1. Comprobar que ADB existe
where adb >nul 2>nul
if %errorlevel% neq 0 (
    echo [ERROR] ADB no está instalado o no se encuentra en el PATH.
    echo Por favor, instala Android SDK Platform-Tools.
    pause
    exit /b 1
)

REM 2. Comprobar conexión con el dispositivo
echo [1/5] Comprobando conexión ADB con el teléfono...
adb get-state >nul 2>nul
if %errorlevel% neq 0 (
    echo [ERROR] No se ha detectado ningún dispositivo conectado con Depuración USB activa.
    echo Asegúrate de:
    echo   1. Conectar el móvil por USB al PC.
    echo   2. Activar "Depuración USB" en Opciones de desarrollador.
    echo   3. Aceptar la huella digital en la pantalla del móvil.
    pause
    exit /b 1
)
echo [OK] Dispositivo Android detectado.
echo.

REM 3. Compilar APK si no existe
set APK_PATH=app\build\outputs\apk\deviceOwner\debug\app-deviceOwner-debug.apk
if not exist "%APK_PATH%" (
    echo [2/5] Compilando APK deviceOwner debug con Gradle...
    call gradlew.bat assembleDeviceOwnerDebug
) else (
    echo [2/5] APK encontrado: %APK_PATH%
)
echo.

REM 4. Instalar APK
echo [3/5] Instalando Calma Launcher APK con permisos (-g)...
adb install -r -g "%APK_PATH%"
echo [OK] APK instalado.
echo.

REM 5. Otorgar permisos por ADB
echo [4/5] Otorgando permisos de sistema (DND, Teléfono, Contactos, SMS)...
adb shell pm grant org.calmaphone.app android.permission.ACCESS_NOTIFICATION_POLICY >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.CALL_PHONE >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.READ_CONTACTS >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.WRITE_CONTACTS >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.READ_SMS >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.SEND_SMS >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.RECEIVE_SMS >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.CAMERA >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.RECORD_AUDIO >nul 2>nul
adb shell pm grant org.calmaphone.app android.permission.SYSTEM_ALERT_WINDOW >nul 2>nul
echo.

REM 6. Activar Device Owner
echo [5/5] Activando modo Device Owner (Control Total)...
adb shell dpm set-device-owner org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver
echo.
echo ------------------------------------------------------
echo Nota Xiaomi/MIUI: Si indica que ya existen cuentas:
echo   1. Ajustes del teléfono -^> Cuentas -^> Quitar cuentas Google/Mi.
echo   2. Opciones de Desarrollador -^> Activar "Depuración USB (Ajustes de seguridad)".
echo   3. Vuelve a ejecutar este archivo .bat.
echo ------------------------------------------------------
echo.

REM 7. Iniciar la aplicación
echo Iniciando Calma Launcher...
adb shell am start -n org.calmaphone.app/.MainActivity
echo.
echo ¡Proceso finalizado con éxito!
pause

# Plan de Automatización de Pruebas End-to-End (E2E)
## Calma Launcher — Compose UI Test + UI Automator

Este documento define la arquitectura, flujos de prueba, configuración del entorno y estrategia de ejecución para la suite de pruebas End-to-End (E2E) sobre el emulador Android, como fase de validación final previa a la publicación.

---

## 1. Objetivos y Alcance

1. **Validación Integral de Caja Negra:** Verificar que la interfaz de usuario de Jetpack Compose, los servicios de fondo, los receptores de broadcast y la persistencia en DataStore operan coordinadamente sin regresiones.
2. **Ejecución Automatizada y Repetible:** Ejecutar toda la batería de pruebas en un emulador Android local o en integración continua (CI) sin requerir interacción humana manual.
3. **Control Fuera de la App (Sistema Operativo):** Utilizar **UI Automator** para validar comportamientos del sistema Android que escapan a Compose, tales como:
   - Pulsación del botón Home del sistema (`device.pressHome()`).
   - Verificación del retorno al launcher y activación de `onHomeResumed`.
   - Diálogos del sistema operativo y permisos en tiempo de ejecución.

---

## 2. Pila Tecnológica de Automatización

| Componente | Librería / Herramienta | Función |
| :--- | :--- | :--- |
| **Compose UI Test** | `androidx.compose.ui:ui-test-junit4` | Inspección de nodos semánticos de Compose, clicks, scroll, aserciones de visibilidad y estado. |
| **UI Automator** | `androidx.test.uiautomator:uiautomator:2.3.0` | Control del dispositivo Android a nivel de sistema operativo (pulsar Home, abrir notificaciones, simular llamadas). |
| **AndroidX Test Runner** | `androidx.test:runner` y `androidx.test.ext:junit` | Orquestador de ejecución en instrumentación Android. |
| **Motor de Aserciones** | `com.google.truth:truth:1.4.2` | Aserciones legibles y expresivas. |
| **Aceleración KVM** | `/dev/kvm` nativo en Linux | Ejecución del AVD `test_device` (`x86_64`) a velocidad de hardware nativa. |

---

## 3. Matriz de Baterías de Prueba E2E

### Batería 1: Pantalla de Inicio Racional y Telemetría (`HomeScreenE2ETest`)
- **E2E-01.1: Renderizado de Componentes Principales**
  - Verificar visibilidad de `HomeStatusBar`: icono Wi-Fi, 4 barras de cobertura celular, porcentaje numérico y canvas proporcional de batería.
  - Verificar `HomeClockHeader`: reloj central de 54.sp y fecha formateada en español.
- **E2E-02.2: Cuadrícula de Acciones Squircle**
  - Pulsar botón "Teléfono" $\rightarrow$ Verificar apertura de marcador telefónico o pantalla de contactos.
  - Pulsar botón "Mensajes" $\rightarrow$ Verificar apertura del módulo SMS.
  - Pulsar botón "Apps" $\rightarrow$ Verificar apertura del cajón de aplicaciones.
  - Pulsar botón "Cámara" $\rightarrow$ Verificar apertura de interfaz de cámara.
  - Pulsar botón "WhatsApp" $\rightarrow$ Verificar navegación hacia Calma WA.
- **E2E-03.3: Actualización Reactiva de Telemetría**
  - Simular desconexión de red vía ADB (`adb shell svc wifi disable`) $\rightarrow$ Verificar actualización reactiva del icono Wi-Fi en la barra de estado.

---

### Batería 2: Seguridad, Teclado 3D y Ajustes de Administración (`AdminSecurityE2ETest`)
- **E2E-02.1: Barrera de Pulsación Prolongada (`longPressGate`)**
  - Toque breve (< 1.5s) en el icono de batería/ajustes $\rightarrow$ Verificar que NO se abre la pantalla de PIN y se muestra toast orientativo.
  - Pulsación prolongada (>= 2s) $\rightarrow$ Verificar navegación exitosa a `AdminPinScreen`.
- **E2E-02.2: Resistencia contra Fuerza Bruta (Rate Limiting)**
  - Introducir PIN erróneo ("0000") 5 veces consecutivas.
  - Verificar activación del bloqueo temporal: indicador visual de candado rojo, temporizador de 30 segundos y bloqueo de interacción en teclado 3D.
- **E2E-02.3: Desbloqueo y Persistencia de Ajustes**
  - Introducir PIN correcto o Master PIN (`847291`).
  - Verificar apertura de `AdminSettingsScreen`.
  - Navegar a sección "Sonido", ajustar nivel de volumen del timbre $\rightarrow$ Verificar persistencia en DataStore.
  - Navegar a sección "Pantalla", conmutar tema oscuro/claro $\rightarrow$ Verificar cambio global de color.

---

### Batería 3: Calma WA — Audio y Colgado de Llamadas (`CalmaWaE2ETest`)
- **E2E-03.1: Grabación y Envío de Notas de Voz**
  - Navegar a Calma WA y seleccionar un contacto.
  - Mantener pulsado el botón de grabación de nota de voz durante 3 segundos.
  - Verificar generación del archivo en caché (`calma_wa_audios/calma_audio_*.ogg` o `.m4a`).
  - Verificar emisión del `Intent.ACTION_SEND` con `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION` y tipo `audio/*`.
- **E2E-03.2: Detección y Colgado de Llamadas en Curso**
  - Simular publicación de notificación de llamada activa de WhatsApp vía `CalmaWaNotificationService`.
  - Verificar que aparece en la parte superior del feed de la pantalla de inicio la tarjeta roja: *"Llamada de WhatsApp en curso — Toca para finalizar"*.
  - Pulsar la tarjeta $\rightarrow$ Verificar ejecución del `PendingIntent` de colgado y desaparición de la tarjeta.
- **E2E-03.3: Auto-Colgado al Volver a la Pantalla de Inicio**
  - Iniciar llamada desde Calma WA y simular retorno a la app tras 3 segundos mediante `device.pressHome()`.
  - Verificar que `MainActivity.onResume()` dispara `CallAutoHangupManager.onHomeResumed()` y cuelga automáticamente la llamada.

---

### Batería 4: Comportamiento Kiosk y Ciclo de Vida del Sistema (`KioskLifecycleE2ETest`)
- **E2E-04.1: Retorno Forzado al Launcher**
  - Abrir una aplicación externa o el cajón de aplicaciones.
  - Presionar el botón Home del sistema (`device.pressHome()`).
  - Verificar que la pantalla activa vuelve inmediatamente a `HomeScreen` sin pantalla negra ni delays.
- **E2E-04.2: Enmascaramiento y Prevención de Fugas**
  - Verificar que tras reiniciar el proceso de la app, el tema visual de alto contraste y el estado de bloqueo de volumen (`VolumeLockManager`) se restablecen automáticamente.

---

## 4. Script de Preparación y Ejecución

Para ejecutar los tests de forma 100% automatizada, se define el siguiente flujo en línea de comandos:

```bash
#!/usr/bin/env bash
set -e

echo "[1/4] Arrancando emulador Android en modo headless..."
$ANDROID_HOME/emulator/emulator -avd test_device -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect &
EMULATOR_PID=$!

echo "[2/4] Esperando a que el sistema arranque por completo..."
adb wait-for-device
while [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" != "1" ]; do
    sleep 2
done

echo "[3/4] Pre-otorgando permisos del sistema al launcher..."
adb shell pm grant org.calmaphone.app android.permission.CALL_PHONE || true
adb shell pm grant org.calmaphone.app android.permission.READ_CALL_LOG || true
adb shell pm grant org.calmaphone.app android.permission.RECORD_AUDIO || true
adb shell pm grant org.calmaphone.app android.permission.CAMERA || true
adb shell cmd notification allow_listener org.calmaphone.app/.features.calmawa.service.CalmaWaNotificationService || true

echo "[4/4] Ejecutando suite de tests instrumentados E2E con Gradle..."
./gradlew connectedDebugAndroidTest

echo "Tests completados. Deteniendo emulador..."
kill $EMULATOR_PID
```

---

## 5. Reportes y Capturas de Fallos

- Los reportes de ejecución se generarán automáticamente en formato HTML interactivo en:
  `app/build/reports/androidTests/connected/index.html`
- Ante cualquier fallo de aserción semántica, un `TestWatcher` guardará automáticamente una captura PNG en `/sdcard/Pictures/e2e_failures/` y la extraerá a la máquina anfitriona para diagnóstico visual inmediato.

// CalmaPhone Static Installation & Provisioning Hub (Zero-build ES Module)
// Supports all 3 official installation modes:
//  Mode 1: Standard (NO Device Owner) — direct APK download OR WebUSB assisted install (keeps Google accounts)
//  Mode 2: Device Owner — Android Enterprise QR OOBE (100% client-side) OR WebUSB full provisioning
//  Mode 3: Upgrade Standard -> Device Owner over WebUSB (preserves PIN, contacts & settings via matching signature)

const PACKAGE_NAME = "org.calmaphone.app";
const ADMIN_RECEIVER = "org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver";
const GLOBAL_LISTENER = "org.calmaphone.app/org.calmaphone.app.core.notifications.GlobalNotificationListenerService";
const CALMAWA_LISTENER = "org.calmaphone.app/org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService";
const DEFAULT_OTA_URL = "https://mapons.github.io/calmaPhone/updates/latest.manifest";
const DPM_RETRY_MAX_ATTEMPTS = 8;
const DPM_RETRY_DELAY_MS = 5000;
const DPM_WARMUP_ERRORS = /already some accounts|was already an admin for user \d+/i;

// Mode 1 (standard / play flavor): zero READ_CALL_LOG, zero SMS, zero INTERNET
const STANDARD_RUNTIME_PERMS = [
  "android.permission.CALL_PHONE",
  "android.permission.READ_CONTACTS",
  "android.permission.WRITE_CONTACTS",
  "android.permission.ANSWER_PHONE_CALLS",
  "android.permission.READ_PHONE_STATE",
  "android.permission.CAMERA",
  "android.permission.RECORD_AUDIO"
];

// Mode 2 & 3 (deviceOwner flavor): full kiosk permissions including call log & anti-smishing SMS
const DO_RUNTIME_PERMS = [
  ...STANDARD_RUNTIME_PERMS,
  "android.permission.READ_CALL_LOG",
  "android.permission.READ_SMS",
  "android.permission.RECEIVE_SMS"
];

let versionCatalog = null;
let adb = null;
let usbDevice = null;
let lastDiag = null;
let lastQrJson = "";
let activeTab = "standard";

const $ = (id) => document.getElementById(id);
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function appendLog(msg) {
  const el = $("usb-log");
  const ts = new Date().toLocaleTimeString();
  el.textContent += `\n[${ts}] ${msg}`;
  el.scrollTop = el.scrollHeight;
}

function setProgress(pct) {
  $("usb-progress").style.width = `${Math.max(0, Math.min(100, pct))}%`;
}

function showBlocker(html) {
  $("usb-success").style.display = "none";
  $("usb-blockers").innerHTML = html;
  $("usb-blockers").style.display = "block";
}

function showSuccess(html) {
  $("usb-blockers").style.display = "none";
  $("usb-success").innerHTML = html;
  $("usb-success").style.display = "block";
}

function isPlaceholder(val) {
  return !val || String(val).startsWith("REPLACE_");
}

// --- Tabs & Deep Links (#standard, #qr, #do-usb, #upgrade) ---
const TAB_IDS = ["standard", "qr", "do-usb", "upgrade"];

function selectTab(which) {
  activeTab = TAB_IDS.includes(which) ? which : "standard";
  for (const id of TAB_IDS) {
    const selected = id === activeTab;
    $(`tab-${id}`).setAttribute("aria-selected", String(selected));
    $(`panel-${id}`).hidden = !selected;
  }
  $("usb-console-card").hidden = activeTab === "qr";
  if (history.replaceState) {
    history.replaceState(null, "", `#${activeTab}`);
  }
}

for (const id of TAB_IDS) {
  $(`tab-${id}`).addEventListener("click", () => selectTab(id));
}

const initialHash = location.hash.replace(/^#/, "");
if (initialHash === "usb") {
  selectTab("do-usb");
} else if (TAB_IDS.includes(initialHash)) {
  selectTab(initialHash);
} else {
  selectTab("standard");
}

try {
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
  if (tz) $("qr-tz").value = tz;
} catch (_) {}

// --- Load ../updates/version.json (fallback: ../updates/provisioning.json) ---
async function loadReleaseCatalog() {
  try {
    let resp = await fetch("../updates/version.json", { cache: "no-store" });
    if (resp.ok) {
      versionCatalog = await resp.json();
    } else {
      resp = await fetch("../updates/provisioning.json", { cache: "no-store" });
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const prov = await resp.json();
      versionCatalog = {
        versionName: prov.versionName,
        versionCode: prov.versionCode,
        packageName: prov.packageName,
        adminReceiver: prov.adminReceiver,
        editions: { deviceOwner: prov }
      };
    }

    const verName = versionCatalog.versionName || "—";
    const verCode = versionCatalog.versionCode || "—";
    $("release-version-pill").textContent = `v${verName} (code ${verCode})`;

    const std = versionCatalog.editions?.standard || null;
    const dOwn = versionCatalog.editions?.deviceOwner || null;

    const stdReady = std && !isPlaceholder(std.apkSha256Hex);
    const doReady = dOwn && !isPlaceholder(dOwn.apkSha256Hex) && !isPlaceholder(dOwn.packageChecksum);

    if (stdReady) {
      $("btn-download-standard").href = std.apkUrl;
      $("btn-download-standard").setAttribute("download", std.apkFile || "");
      const mb = std.sizeBytes ? ` (${(std.sizeBytes / (1024 * 1024)).toFixed(1)} MB)` : "";
      $("btn-download-standard").textContent = `Descargar APK Estándar v${verName}${mb}`;
      $("std-sha-info").textContent = `Archivo: ${std.apkFile} · SHA-256: ${std.apkSha256Hex}`;
    } else {
      $("btn-download-standard").addEventListener("click", (e) => {
        e.preventDefault();
        alert("Aún no se ha publicado un APK firmado en updates/. Ejecuta ./tools/release/build_and_publish_release.sh o el workflow Release de GitHub.");
      });
    }

    if (dOwn) {
      $("qr-apk-url").value = dOwn.apkUrl || "";
      if (!isPlaceholder(dOwn.packageChecksum)) $("qr-pkg-checksum").value = dOwn.packageChecksum;
      if (!isPlaceholder(dOwn.signatureChecksum)) $("qr-sig-checksum").value = dOwn.signatureChecksum;

      if (doReady) {
        $("btn-download-do").href = dOwn.apkUrl;
        $("btn-download-do").setAttribute("download", dOwn.apkFile || "");
        $("do-sha-info").textContent = `Archivo: ${dOwn.apkFile} · SHA-256: ${dOwn.apkSha256Hex}`;
      } else {
        $("btn-download-do").addEventListener("click", (e) => {
          e.preventDefault();
          alert("Aún no se ha publicado el APK deviceOwner firmado en updates/.");
        });
      }
    }

    if (doReady && stdReady) {
      $("release-banner").className = "callout ok";
      $("release-status").innerHTML = `Release oficial firmada lista: <strong>Estándar</strong> y <strong>Device Owner</strong> verificables con SHA-256.`;
      $("qr-checksum-warning").style.display = "none";
    } else {
      $("release-banner").className = "callout warn";
      $("release-status").innerHTML = `Plantilla de desarrollo cargada. Ejecuta <code>./tools/release/build_and_publish_release.sh</code> (o selecciona un APK local abajo).`;
      $("qr-checksum-warning").style.display = "block";
    }
  } catch (err) {
    $("release-banner").className = "callout warn";
    $("release-status").textContent = `No se pudo leer updates/version.json (${err.message}). Puedes usar APKs locales o introducir URLs manualmente.`;
  }
}

// --- Tab 2A: Client-side Android Enterprise QR Generator ---
function buildEnterpriseQrPayload() {
  const apkUrl = $("qr-apk-url").value.trim();
  const pkgChecksum = $("qr-pkg-checksum").value.trim();
  const sigChecksum = $("qr-sig-checksum").value.trim();
  const ssid = $("qr-wifi-ssid").value.trim();
  const pass = $("qr-wifi-pass").value;
  const sec = $("qr-wifi-sec").value;
  const locale = $("qr-locale").value;
  const tz = $("qr-tz").value.trim() || "Europe/Madrid";
  const frp = $("qr-frp").value.trim();

  if (!apkUrl || !apkUrl.startsWith("https://")) {
    throw new Error("Introduce una URL HTTPS válida para el APK Device Owner.");
  }

  const payload = {
    "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME": ADMIN_RECEIVER,
    "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": apkUrl,
    "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": true,
    "android.app.extra.PROVISIONING_SKIP_ENCRYPTION": false,
    "android.app.extra.PROVISIONING_LOCALE": locale,
    "android.app.extra.PROVISIONING_TIME_ZONE": tz
  };

  if (sigChecksum) payload["android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM"] = sigChecksum;
  if (pkgChecksum) payload["android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_CHECKSUM"] = pkgChecksum;

  if (ssid) {
    payload["android.app.extra.PROVISIONING_WIFI_SSID"] = ssid;
    payload["android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"] = sec;
    if (sec !== "NONE" && pass) {
      payload["android.app.extra.PROVISIONING_WIFI_PASSWORD"] = pass;
    }
  }

  const adminExtras = { ota_manifest_url: DEFAULT_OTA_URL };
  if (frp) adminExtras.fleet_frp_account = frp;
  payload["android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE"] = adminExtras;
  return payload;
}

async function generateQr() {
  try {
    const payload = buildEnterpriseQrPayload();
    lastQrJson = JSON.stringify(payload);
    const { default: QRCode } = await import("https://esm.sh/qrcode@1.5.4");
    const canvas = $("qr-canvas");
    await QRCode.toCanvas(canvas, lastQrJson, {
      width: 340,
      margin: 2,
      errorCorrectionLevel: "M",
      color: { dark: "#112D44", light: "#FFFFFF" }
    });
    $("qr-hint").textContent = `QR generado localmente (${lastQrJson.length} bytes). Escanea desde la pantalla de bienvenida de Android.`;
    $("btn-download-qr").disabled = false;
  } catch (err) {
    $("qr-hint").textContent = `Error: ${err.message}`;
  }
}

$("btn-generate-qr").addEventListener("click", generateQr);
$("btn-copy-json").addEventListener("click", async () => {
  try {
    const json = JSON.stringify(buildEnterpriseQrPayload(), null, 2);
    await navigator.clipboard.writeText(json);
    $("qr-hint").textContent = "JSON de aprovisionamiento copiado al portapapeles.";
  } catch (err) {
    $("qr-hint").textContent = `No se pudo copiar: ${err.message}`;
  }
});
$("btn-download-qr").addEventListener("click", () => {
  const a = document.createElement("a");
  a.download = "calmaphone-provisioning-qr.png";
  a.href = $("qr-canvas").toDataURL("image/png");
  a.click();
});

// --- WebUSB ADB Engine (shared across Mode 1B, Mode 2B, and Mode 3) ---
if (!("usb" in navigator)) {
  $("webusb-unsupported").style.display = "block";
  $("btn-std-connect").disabled = true;
  $("btn-do-connect").disabled = true;
  $("btn-upg-connect").disabled = true;
}

async function shell(cmd) {
  if (!adb) throw new Error("ADB no conectado");
  const output = await adb.subprocess.noneProtocol.spawnWaitText(cmd);
  return (output || "").trim();
}

function parseAccountsFromDumpsys(raw) {
  const matches = [...raw.matchAll(/Account\s*\{name=([^,}]+),\s*type=([^}]+)\}/g)];
  return matches.map((m) => ({ name: m[1].trim(), type: m[2].trim() }));
}

function parseUsersFromPmList(raw) {
  const users = [];
  for (const line of raw.split(/\r?\n/)) {
    const m = line.match(/UserInfo\{(\d+):([^:}]+):/);
    if (m) users.push({ id: Number(m[1]), name: m[2].trim() });
  }
  return users;
}

function explainUsbError(err) {
  const name = err?.name || "";
  const msg = err?.message || String(err);
  if (/DeviceBusyError|NetworkError/i.test(name) || /claimInterface|already in use|busy/i.test(msg)) {
    return "Otro programa está usando el puerto ADB del teléfono (p. ej. Android Studio o el servidor adb local). Ejecuta «adb kill-server» en tu terminal, cierra herramientas ADB y vuelve a intentarlo.";
  }
  if (/SecurityError/i.test(name) || /Access denied/i.test(msg)) {
    return "El navegador no pudo abrir el dispositivo USB (Access denied). En Linux comprueba reglas udev (51-android.rules); en Windows verifica el controlador WinUSB; y acepta el aviso de depuración USB en el móvil.";
  }
  return msg;
}

function setConnectedButtons(connected) {
  $("btn-usb-diagnose").disabled = !connected;
  $("btn-usb-disconnect").disabled = !connected;
  $("btn-std-install").disabled = !connected;
  $("btn-do-activate").disabled = !connected;
  $("btn-upg-activate").disabled = !connected;
}

async function runDiagnostics() {
  appendLog("Inspeccionando el teléfono conectado…");
  setProgress(15);

  const model = (await shell("getprop ro.product.model")) || "Desconocido";
  const manufacturer = (await shell("getprop ro.product.manufacturer")) || "";
  const sdkInt = parseInt(await shell("getprop ro.build.version.sdk"), 10) || 0;
  const pmPath = await shell(`pm path ${PACKAGE_NAME}`);
  const dpmDump = await shell("dumpsys device_policy");
  const accountsDump = await shell("dumpsys account");
  const usersDump = await shell("pm list users");

  const isInstalled = pmPath.includes("package:");
  const isDoActive = /Device Owner:[\s\S]{0,240}org\.calmaphone\.app/i.test(dpmDump);
  const accounts = parseAccountsFromDumpsys(accountsDump);
  const extraUsers = parseUsersFromPmList(usersDump).filter((u) => u.id !== 0);

  lastDiag = { model, manufacturer, sdkInt, isInstalled, isDoActive, accounts, extraUsers };

  $("d-model").textContent = `${manufacturer} ${model}`.trim();
  $("d-sdk").textContent = sdkInt > 0 ? `API ${sdkInt}` : "Desconocido";
  $("d-pkg").textContent = isInstalled ? "Instalada ✓" : "No instalada";
  $("d-do").textContent = isDoActive ? "ACTIVO ✓" : "Inactivo";
  $("d-accounts").textContent = `${accounts.length} cuentas · ${extraUsers.length} usuarios extra`;

  if (activeTab === "standard") {
    showSuccess(
      `<strong>Teléfono listo para Modo 1 (sin Device Owner):</strong> tus ${accounts.length} cuenta(s) NO se tocarán. Pulsa <em>«2. Instalar sin Device Owner»</em> para instalar y conceder permisos.`
    );
    appendLog("Diagnóstico Modo 1 listo: se conservarán todas las cuentas del usuario.");
  } else if (isDoActive) {
    showSuccess(
      "<strong>Device Owner ya está activo en este teléfono.</strong> Puedes volver a ejecutar el paso 2 para actualizar al último APK <code>deviceOwner</code> o reaplicar permisos/roles."
    );
    appendLog("Estado: CalmaPhone ya es Device Owner.");
  } else if (accounts.length > 0 || extraUsers.length > 0) {
    const items = [];
    if (accounts.length > 0) {
      items.push(
        `<strong>Cuentas detectadas (${accounts.length}):</strong> ` +
          accounts.map((a) => `<code>${a.name}</code> (${a.type})`).join(", ")
      );
    }
    if (extraUsers.length > 0) {
      items.push(
        `<strong>Usuarios secundarios / Dual Apps (${extraUsers.length}):</strong> ` +
          extraUsers.map((u) => `ID ${u.id}: ${u.name}`).join(", ")
      );
    }
    const upgradeNote = isInstalled
      ? "<br><em>Tu instalación actual de CalmaPhone NO se borrará al retirar las cuentas; al activar Device Owner conservarás tus ajustes.</em>"
      : "";
    showBlocker(
      "<strong>Android bloquea activar Device Owner hasta retirar temporalmente:</strong><br>" +
        items.join("<br>") +
        "<br>Retíralas en <em>Ajustes → Cuentas / Usuarios</em> y pulsa <strong>Re-comprobar estado</strong>." +
        upgradeNote
    );
    appendLog(`Bloqueos Device Owner: ${accounts.length} cuenta(s), ${extraUsers.length} usuario(s) extra.`);
  } else {
    const note = isInstalled
      ? "CalmaPhone ya está instalada y hay 0 cuentas bloqueantes: listo para migrar a Device Owner conservando tus ajustes."
      : "0 cuentas bloqueantes y 0 usuarios secundarios: listo para instalar y activar Device Owner.";
    showSuccess(`<strong>Teléfono listo:</strong> ${note}`);
    appendLog(`Diagnóstico limpio: ${note}`);
  }

  setConnectedButtons(true);
  setProgress(30);
}

async function connectUsb() {
  try {
    $("usb-log").textContent = "";
    appendLog("Cargando librerías WebUSB ADB (@yume-chan/adb)…");
    setProgress(5);

    const [
      { Adb, AdbDaemonTransport },
      { AdbDaemonWebUsbDeviceManager },
      { default: AdbWebCredentialStore }
    ] = await Promise.all([
      import("https://esm.sh/@yume-chan/adb@2.1.0"),
      import("https://esm.sh/@yume-chan/adb-daemon-webusb@2.1.0"),
      import("https://esm.sh/@yume-chan/adb-credential-web@2.1.0")
    ]);

    const manager = AdbDaemonWebUsbDeviceManager.BROWSER;
    if (!manager) throw new Error("WebUSB no disponible en este navegador.");

    appendLog("Selecciona el teléfono en la ventana emergente de Chrome/Edge…");
    usbDevice = await manager.requestDevice();
    if (!usbDevice) {
      appendLog("Selección cancelada por el usuario.");
      return;
    }

    appendLog(`Conectando con ${usbDevice.name || usbDevice.serial}… Acepta «¿Permitir depuración USB?» en la pantalla del móvil.`);
    const connection = await usbDevice.connect();
    const credentialStore = new AdbWebCredentialStore("CalmaPhone Provisioner");
    const transport = await AdbDaemonTransport.authenticate({
      serial: usbDevice.serial,
      connection,
      credentialStore
    });
    adb = new Adb(transport);
    appendLog("Conexión ADB autenticada correctamente.");
    await runDiagnostics();
  } catch (err) {
    const friendly = explainUsbError(err);
    appendLog(`ERROR de conexión USB: ${friendly}`);
    showBlocker(`<strong>Error de conexión USB:</strong> ${friendly}`);
    setProgress(0);
  }
}

async function sha256Hex(arrayBuffer) {
  const digest = await crypto.subtle.digest("SHA-256", arrayBuffer);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function pushAndInstallEdition(editionKey, fileInputId) {
  const localFile = $(fileInputId)?.files?.[0] || null;
  let apkBytes;

  if (localFile) {
    appendLog(`Leyendo APK local (${editionKey}): ${localFile.name} (${(localFile.size / (1024 * 1024)).toFixed(2)} MB)…`);
    apkBytes = new Uint8Array(await localFile.arrayBuffer());
  } else {
    const edition = versionCatalog?.editions?.[editionKey];
    if (versionCatalog?.packageName && versionCatalog.packageName !== PACKAGE_NAME) {
      throw new Error(`El catálogo indica un paquete inesperado (${versionCatalog.packageName}).`);
    }
    if (!edition || !edition.apkUrl || isPlaceholder(edition.apkSha256Hex)) {
      throw new Error(
        `No hay APK firmado publicado para "${editionKey}" en updates/version.json. ` +
          "Ejecuta ./tools/release/build_and_publish_release.sh o selecciona un archivo .apk local."
      );
    }
    appendLog(`Descargando APK ${editionKey} desde ${edition.apkUrl}…`);
    const resp = await fetch(edition.apkUrl, { cache: "no-store" });
    if (!resp.ok) throw new Error(`Error descargando APK (HTTP ${resp.status})`);
    const buf = await resp.arrayBuffer();

    const actualSha = await sha256Hex(buf);
    if (actualSha.toLowerCase() !== edition.apkSha256Hex.toLowerCase()) {
      throw new Error(`SHA-256 no coincide: esperado ${edition.apkSha256Hex.slice(0, 12)}…, recibido ${actualSha.slice(0, 12)}…`);
    }
    appendLog(`Integridad SHA-256 verificada (${actualSha.slice(0, 16)}…).`);
    apkBytes = new Uint8Array(buf);
  }

  const remotePath = `/data/local/tmp/calmaphone-${editionKey}.apk`;
  appendLog(`Enviando APK al teléfono (${remotePath})…`);
  const sync = await adb.sync();
  try {
    const chunkSize = 64 * 1024;
    const stream = new ReadableStream({
      start(controller) {
        for (let offset = 0; offset < apkBytes.length; offset += chunkSize) {
          controller.enqueue(apkBytes.subarray(offset, offset + chunkSize));
        }
        controller.close();
      }
    });
    await sync.write({ filename: remotePath, file: stream });
  } finally {
    await sync.dispose();
  }

  appendLog("Instalando con pm install -r -g (conserva datos y concede permisos)…");
  const installOut = await shell(`pm install -r -g ${remotePath}`);
  await shell(`rm -f ${remotePath}`).catch(() => {});
  appendLog(`Resultado instalación: ${installOut}`);
  if (!/Success/i.test(installOut)) {
    if (/INSTALL_FAILED_UPDATE_INCOMPATIBLE/i.test(installOut)) {
      throw new Error(
        "El móvil tiene instalada una copia de CalmaPhone firmada con otra clave (p. ej. una compilación debug). Desinstálala primero antes de instalar el APK firmado."
      );
    }
    throw new Error(`La instalación del APK falló: ${installOut}`);
  }
}

async function grantCommonPermissionsAndRoles(perms, includeDeviceOwnerExtras) {
  const sdkInt = lastDiag?.sdkInt || parseInt(await shell("getprop ro.build.version.sdk"), 10) || 0;
  appendLog("Concediendo permisos de tiempo de ejecución…");
  for (const perm of perms) {
    await shell(`pm grant ${PACKAGE_NAME} ${perm}`).catch(() => {});
  }
  if (sdkInt >= 33) {
    await shell(`pm grant ${PACKAGE_NAME} android.permission.POST_NOTIFICATIONS`).catch(() => {});
  }

  appendLog("Configurando AppOps, lectores de notificaciones y roles del sistema…");
  const ops = includeDeviceOwnerExtras
    ? ["SYSTEM_ALERT_WINDOW", "ACCESS_NOTIFICATIONS", "WRITE_SMS"]
    : ["SYSTEM_ALERT_WINDOW", "ACCESS_NOTIFICATIONS"];
  for (const op of ops) {
    await shell(`appops set ${PACKAGE_NAME} ${op} allow`).catch(() => {});
  }
  if (sdkInt >= 26) {
    await shell(`cmd notification allow_listener ${GLOBAL_LISTENER}`).catch(() => {});
    await shell(`cmd notification allow_listener ${CALMAWA_LISTENER}`).catch(() => {});
  }
  if (sdkInt >= 29) {
    for (const role of ["android.app.role.HOME", "android.app.role.DIALER", "android.app.role.CALL_SCREENING"]) {
      await shell(`cmd role add-role-holder ${role} ${PACKAGE_NAME}`).catch(() => {});
    }
  }
  if (includeDeviceOwnerExtras) {
    await shell("settings put secure volume_hush_gesture 0").catch(() => {});
    await shell(`dumpsys deviceidle whitelist +${PACKAGE_NAME}`).catch(() => {});
  }
}

// --- Mode 1B: Install Standard (NO Device Owner) over WebUSB ---
async function installStandardOverUsb() {
  if (!adb) return;
  setConnectedButtons(false);
  try {
    setProgress(45);
    await pushAndInstallEdition("standard", "std-local-apk");
    setProgress(75);
    await grantCommonPermissionsAndRoles(STANDARD_RUNTIME_PERMS, false);
    setProgress(95);
    appendLog("Iniciando CalmaPhone (Modo Estándar)…");
    await shell(`am start -n ${PACKAGE_NAME}/.MainActivity`).catch(() => {});
    setProgress(100);
    $("d-pkg").textContent = "Instalada ✓";
    showSuccess(
      "<strong>¡CalmaPhone instalado en Modo Estándar (sin Device Owner)!</strong><br>" +
        "Permisos y roles básicos configurados sin borrar cuentas ni datos. Ya puedes desconectar el cable USB. Si más adelante quieres blindar el teléfono, usa la pestaña <strong>3. Convertir normal → Device Owner</strong>."
    );
  } catch (err) {
    appendLog(`ERROR Modo 1B: ${err.message}`);
    showBlocker(`<strong>Error:</strong> ${err.message}`);
  } finally {
    setConnectedButtons(true);
  }
}

// --- Mode 2B & Mode 3: Install/Upgrade & Activate Device Owner over WebUSB ---
async function activateDeviceOwner(isUpgradeMode) {
  if (!adb) return;
  setConnectedButtons(false);
  try {
    const shouldInstallApk = isUpgradeMode ? $("upgrade-install-apk").checked : true;
    const fileInputId = isUpgradeMode ? "upgrade-local-apk" : "do-local-apk";

    if (shouldInstallApk) {
      setProgress(40);
      await pushAndInstallEdition("deviceOwner", fileInputId);
    }

    setProgress(65);
    await grantCommonPermissionsAndRoles(DO_RUNTIME_PERMS, true);

    setProgress(85);
    appendLog(`Activando Device Owner (${ADMIN_RECEIVER})…`);
    let dpmOut = "";
    let verified = false;
    for (let attempt = 1; attempt <= DPM_RETRY_MAX_ATTEMPTS; attempt++) {
      dpmOut = await shell(`dpm set-device-owner ${ADMIN_RECEIVER}`);
      appendLog(`Salida dpm (intento ${attempt}): ${dpmOut || "(sin salida)"}`);
      const verifyDump = await shell("dumpsys device_policy");
      verified = /Device Owner:[\s\S]{0,240}org\.calmaphone\.app/i.test(verifyDump);
      if (verified) break;
      const accNow = parseAccountsFromDumpsys(await shell("dumpsys account"));
      if (attempt < DPM_RETRY_MAX_ATTEMPTS && accNow.length === 0 && DPM_WARMUP_ERRORS.test(dpmOut)) {
        appendLog(`Android aún está iniciando tras el restablecimiento (0 cuentas reales). Reintentando en ${DPM_RETRY_DELAY_MS / 1000} s…`);
        await sleep(DPM_RETRY_DELAY_MS);
        continue;
      }
      break;
    }

    if (verified) {
      appendLog("ÉXITO: CalmaPhone verificado como Device Owner. Iniciando aplicación…");
      await shell(`am start -n ${PACKAGE_NAME}/.MainActivity`).catch(() => {});
      setProgress(100);
      $("d-pkg").textContent = "Instalada ✓";
      $("d-do").textContent = "ACTIVO ✓";
      const title = isUpgradeMode
        ? "¡Migración completada! Tu instalación ahora es Device Owner conservando tus ajustes."
        : "¡CalmaPhone activado como Device Owner con éxito!";
      showSuccess(
        `<strong>${title}</strong><br>` +
          "Ya puedes desconectar el cable USB. Si necesitas volver a añadir tu cuenta de Google o WhatsApp, abre <em>Ajustes → Seguridad → Modo Mantenimiento</em> (desbloquea cuentas durante 5 minutos)."
      );
    } else {
      setProgress(80);
      showBlocker(
        `<strong>No se pudo activar Device Owner:</strong> <code>${dpmOut || "Error desconocido"}</code><br>` +
          "Comprueba que no quede ninguna cuenta ni usuario secundario activo y vuelve a pulsar «Re-comprobar estado»."
      );
    }
  } catch (err) {
    appendLog(`ERROR durante activación Device Owner: ${err.message}`);
    showBlocker(`<strong>Error:</strong> ${err.message}`);
  } finally {
    setConnectedButtons(true);
  }
}

async function disconnectUsb() {
  try {
    if (adb) await adb.close();
  } catch (_) {}
  adb = null;
  usbDevice = null;
  setConnectedButtons(false);
  setProgress(0);
  appendLog("Desconectado.");
}

$("btn-std-connect").addEventListener("click", connectUsb);
$("btn-do-connect").addEventListener("click", connectUsb);
$("btn-upg-connect").addEventListener("click", connectUsb);
$("btn-std-install").addEventListener("click", installStandardOverUsb);
$("btn-do-activate").addEventListener("click", () => activateDeviceOwner(false));
$("btn-upg-activate").addEventListener("click", () => activateDeviceOwner(true));
$("btn-usb-diagnose").addEventListener("click", runDiagnostics);
$("btn-usb-disconnect").addEventListener("click", disconnectUsb);

loadReleaseCatalog().then(() => {
  if ($("qr-apk-url").value.startsWith("https://")) {
    generateQr();
  }
});

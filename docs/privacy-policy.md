# Privacy Policy — CalmaPhone

> Published at `https://mapons.github.io/calmaPhone/privacy-policy.html` · Source: `https://github.com/mapons/calmaPhone`

## English

**Application:** CalmaPhone (`org.calmaphone.app`, GNU GPL-3.0)  
**Last updated:** 2026-12-11

### 1. Summary
- **Standard edition (`play`):** collects, transmits, and shares **zero personal data**. It does not request the `INTERNET` permission, does not request `READ_CALL_LOG`, and includes no advertising, analytics, or telemetry SDKs. Everything stays strictly on the device.
- **Device Owner edition (`deviceOwner`):** provisioned voluntarily via Android Enterprise QR or WebUSB ADB. Connects over HTTPS only to verify ECDSA-signed OTA manifests when an update feed is configured.
- **Web provisioning hub (`/provision/`):** runs 100% client-side in the browser; Wi-Fi credentials and USB ADB sessions never leave your computer.

### 2. On-device permissions
- **Contacts & Phone:** displayed locally in Calma Phone / Calma WA, used for full-screen calling, optional unknown-caller filtering, and private on-device call history (`LocalCallHistoryStore` on the `play` build).
- **Camera & Photos:** captures and displays photos exclusively from local device storage.
- **Notification access:** processed in memory only to filter non-whitelisted notifications and show Calma WA unread summaries.
- **My Details (Calma ID):** optional emergency info stored strictly in local preferences.

---

## Español

**Aplicación:** CalmaPhone (`org.calmaphone.app`, licencia GNU GPL-3.0)  
**Última actualización:** 2026-12-11

### 1. Resumen
- **Edición estándar (`play`):** no recoge, no transmite ni comparte ningún dato personal. No solicita el permiso `INTERNET` ni `READ_CALL_LOG`, y no incluye publicidad, analítica ni telemetría. Todo permanece en el dispositivo.
- **Edición Device Owner (`deviceOwner`):** instalada voluntariamente por QR o cable USB. Solo consulta por HTTPS manifiestos OTA firmados con ECDSA si se configura un canal de actualizaciones.
- **Asistente web (`/provision/`):** se ejecuta 100 % en local en el navegador; las claves Wi-Fi y las sesiones WebUSB nunca salen de tu ordenador.

### 2. Permisos usados exclusivamente en el dispositivo
- **Contactos y Teléfono:** lectura local para mostrar contactos con letra grande, atender llamadas en pantalla completa, filtrar desconocidos (opcional) y mantener un historial local privado.
- **Cámara y Fotos:** almacenamiento exclusivamente local en el dispositivo.
- **Acceso a notificaciones:** procesado en memoria para silenciar distracciones y mostrar avisos en Calma WA.
- **Mis datos (Calma ID):** datos opcionales guardados solo en preferencias locales del móvil.

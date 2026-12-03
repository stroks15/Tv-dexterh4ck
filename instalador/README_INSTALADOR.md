# Instalador — App 1 (cliente TV / Fire TV / Android Box)

App Android nativa en Kotlin + Jetpack Compose for TV que instala y
mantiene actualizadas todas las APK del repositorio central:

- Repo: https://github.com/stroks15/Apk-instalacion (rama `main`, público)
- Fuente de verdad: https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/manifest.json
- Identidad de cada app: su **packageName** (nunca el nombre del archivo).
- Regla: `versionCode` del manifest > instalado = **UPDATE**;
  packageName no instalado = **APP NUEVA**.

> Estado del repo verificado: actualmente solo tiene `README.md`,
> `.gitattributes` y la carpeta `SUBIR_ARCHIVOS_AQUI` (vacía). Todavía no
> existen `apks/` ni `manifest.json`: la app los leerá en cuanto el
> Panel Admin (App 2) publique el primer `manifest.json`. Sin manifest,
> la pantalla muestra «No hay apps en el repositorio todavía» y el
> monitoreo sigue reintentando.

## Qué hace

1. **Primer uso:** descarga e instala automáticamente TODAS las APK del
   manifest, con progreso global y por app (`FirstRunScreen`).
2. **Monitoreo continuo:** `MonitorService` (foreground, `START_STICKY`)
   consulta el manifest cada **45 s** (configurable 30–60 s en DataStore)
   con `ETag` / `If-None-Match`: un HTTP 304 no descarga nada y no gasta
   cuota de la API de GitHub. Fallback a
   `api.github.com/repos/stroks15/Apk-instalacion/contents/manifest.json`
   solo si `raw.githubusercontent.com` falla.
3. **Persistencia:** arranque al encender (`BootReceiver`:
   `BOOT_COMPLETED` + `MY_PACKAGE_REPLACED` + `QUICKBOOT_POWERON`),
   `WorkManager` periódico de 15 min (`MonitorWorker`) y alarma de
   respaldo con `AlarmManager` (`BootReceiver.scheduleAlarm`). Botón en
   la pantalla principal para pedir la exclusión de optimización de
   batería (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
4. **Notificación instantánea:** al detectar app nueva o actualización,
   notificación de alta prioridad con acción **Instalar/Actualizar** que
   abre `MainActivity` con el `packageName` y lo instala.
5. **Instalación:** `PackageInstaller` (`MODE_FULL_INSTALL`, permiso
   `REQUEST_INSTALL_PACKAGES`, confirmación del usuario vía
   `STATUS_PENDING_USER_ACTION`). Instalación silenciosa opcional solo
   si hay root (`su` + `pm install -r <apk>`, `SilentInstaller.kt`); sin
   root no rompe nada y usa el flujo estándar.
6. **Integridad:** `Downloader` descarga con OkHttp streaming, progreso
   por bytes, reanudación con header `Range` y verifica **SHA-256**
   contra el manifest **antes** de instalar; si no coincide, borra el
   archivo.
7. **Pantalla principal:** lista con icono (Coil), nombre, versión
   instalada vs. disponible, badge `NUEVA` / `ACTUALIZACIÓN` y botón
   `Instalar` / `Actualizar` / `Abrir`, con barra de progreso por app.
8. **Sin internet:** estado de error con reintento y backoff exponencial
   (1 s, 2 s, 4 s, 8 s); si hay manifest en caché, se muestra igual.

## Estructura

```text
instalador/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── README_INSTALADOR.md
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/stroks/instalador/
        │   ├── MainActivity.kt
        │   ├── InstallPermissionActivity.kt
        │   ├── InstaladorApp.kt
        │   ├── model/Manifest.kt            # AppEntry, ManifestFile, AppStatus
        │   ├── data/
        │   │   ├── GitHubRawApi.kt          # Retrofit + ETag (304)
        │   │   ├── ManifestRepository.kt    # polling, caché, comparación
        │   │   ├── InstalledAppsChecker.kt  # PackageManager
        │   │   ├── Downloader.kt            # OkHttp + Range + SHA-256
        │   │   ├── HashUtils.kt
        │   │   └── SettingsStore.kt         # DataStore: etag, firstRun…
        │   ├── install/
        │   │   ├── Installer.kt             # PackageInstaller
        │   │   ├── InstallReceiver.kt       # resultado / confirmación
        │   │   └── SilentInstaller.kt       # root opcional (pm install)
        │   ├── service/
        │   │   ├── MonitorService.kt        # foreground, polling 45 s
        │   │   ├── MonitorWorker.kt         # WorkManager 15 min
        │   │   ├── BootReceiver.kt          # BOOT + AlarmManager
        │   │   ├── NotificationHelper.kt    # canales + avisos
        │   │   └── BatteryOptimizationHelper.kt
        │   ├── di/ServiceLocator.kt
        │   └── ui/
        │       ├── Theme.kt                 # oscuro, foco amarillo 4dp
        │       ├── InstaladorViewModel.kt
        │       ├── HomeScreen.kt
        │       └── FirstRunScreen.kt
        └── res/
            ├── values/{strings,colors,themes}.xml
            ├── drawable/{ic_launcher,ic_banner,ic_notification}.xml
            └── xml/file_paths.xml
```

## Requisitos

- Android Studio Hedgehog o superior (AGP 8.5.2, Kotlin 1.9.24).
- JDK 17.
- `minSdk 21` (Fire OS / Android 5+), `targetSdk 34`, `compileSdk 34`.
- `applicationId com.stroks.instalador`, `versionCode 1`, `versionName 1.0.0`.

## Compilar

```bash
cd instalador
./gradlew assembleDebug
# APK en: app/build/outputs/apk/debug/app-debug.apk
```

Si `gradlew` no existe en este directorio (solo se incluye
`gradle/wrapper/gradle-wrapper.properties`), genera el wrapper desde
Android Studio o con un Gradle instalado:

```bash
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
```

Para release firmada:

```bash
./gradlew assembleRelease
```

## Instalar en Fire TV / Android TV / Box

```bash
# 1. Conecta el dispositivo por ADB (misma red Wi-Fi)
adb connect <IP_DEL_DISPOSITIVO>:5555

# 2. Instala
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Abre la app (también aparece en el launcher leanback)
adb shell am start -n com.stroks.instalador/.MainActivity

# 4. Ver logs del monitoreo
adb logcat -s MonitorService InstaladorViewModel
```

En el primer arranque:

1. Concede **notificaciones** (Android 13+).
2. Concede **«Instalar apps desconocidas»** para Instalador
   (la app abre la pantalla de permiso; en Fire TV:
   Ajustes → Mi Fire TV → Opciones de desarrollador →
   Instalar apps desconocidas → Instalador → Permitir).
3. La app descarga e instala todas las APK del manifest.
4. Opcional: en la pantalla principal pulsa
   **«Batería: no optimizar»** para que el sistema no mate el servicio.

## Estructura inicial del repo central (la crea el Panel Admin)

```text
Apk-instalacion/
├── apks/
│   └── <packageName>-<versionName>.apk
├── manifest.json
└── SUBIR_ARCHIVOS_AQUI/
```

Ejemplo de `manifest.json`:

```json
{
  "version": 1,
  "updatedAt": "2026-11-29T21:00:00Z",
  "apps": [
    {
      "packageName": "com.ejemplo.app",
      "appName": "App Ejemplo",
      "versionCode": 3,
      "versionName": "1.2.0",
      "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/com.ejemplo.app-1.2.0.apk",
      "iconUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/com.ejemplo.app-icon.png",
      "sha256": "<sha256 del apk>",
      "updatedAt": "2026-11-29T21:00:00Z",
      "fileName": "com.ejemplo.app-1.2.0.apk"
    }
  ]
}
```

## Notas

- El polling de 45 s usa ETag: mientras el manifest no cambie, cada
  consulta es un `304` ligero contra `raw.githubusercontent.com`, que no
  consume cuota de la API de GitHub. El webhook de GitHub es opcional y
  el polling queda siempre como respaldo.
- Si una APK nueva está firmada con una llave distinta a la instalada,
  Android rechazará la actualización (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`);
  ese aviso lo muestra el Panel Admin al subir, no el cliente.
- Diseño: fondo oscuro `#0B0B0F`, textos de 20–28 sp, foco visible con
  borde amarillo `#FFC107` de 4 dp y escala 1.05, navegable solo con
  D-pad/control remoto (sin touch).

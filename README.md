# Apk-instalacion — Instalador + Panel Admin

Dos apps Android nativas en Kotlin que trabajan en conjunto, usando el
repositorio de GitHub **`stroks15/Apk-instalacion`** como almacén central
de APKs y canal de comunicación. No hay servidor propio: **GitHub es el backend**.

- **App 1 — Instalador** (`instalador/`): cliente para Android TV, Fire TV /
  Firestick y Android Box. Descarga e instala todas las APK del repo,
  vigila actualizaciones y apps nuevas, y avisa al instante.
- **App 2 — Panel Admin** (`admin/`): para el administrador, en teléfono o
  tablet. Sube APK al repo, detecta si es app nueva o actualización,
  extrae icono y metadatos, y mantiene actualizado el manifest.
- **Contrato compartido** (`shared/ManifestModel.md` + `repo-template/`):
  el archivo `manifest.json` del repo es la fuente de verdad entre ambas.

> Idioma: español. Este documento es la documentación maestra. El código de
> cada app vive en `instalador/` y `admin/` (cada uno con su propio README).

## Índice

1. [Arquitectura](#1-arquitectura)
2. [El manifest: fuente de verdad](#2-el-manifest-fuente-de-verdad)
3. [Flujo: primer uso del Instalador](#3-flujo-primer-uso-del-instalador)
4. [Flujo: monitoreo, polling y notificaciones](#4-flujo-monitoreo-polling-y-notificaciones)
5. [Flujo: subir una APK desde el Admin](#5-flujo-subir-una-apk-desde-el-admin)
6. [Regla de actualización y firmas](#6-regla-de-actualización-y-firmas)
7. [Límites de la API de GitHub y ETag](#7-límites-de-la-api-de-github-y-etag)
8. [Instalación: PackageInstaller, root y ADB](#8-instalación-packageinstaller-root-y-adb)
9. [Requisitos y compilación](#9-requisitos-y-compilación)
10. [Instalar en Fire TV / Android TV](#10-instalar-en-fire-tv--android-tv)
11. [Configurar el Panel Admin (token de GitHub)](#11-configurar-el-panel-admin-token-de-github)
12. [Cómo subir la primera APK](#12-cómo-subir-la-primera-apk)
13. [Estructura de carpetas](#13-estructura-de-carpetas)
14. [Seguridad](#14-seguridad)
15. [Troubleshooting](#15-troubleshooting)
16. [Checklist de puesta en marcha](#16-checklist-de-puesta-en-marcha)

---

## 1. Arquitectura

```text
                  ┌─────────────────────────────┐
                  │  GitHub                     │
                  │  stroks15/Apk-instalacion   │
                  │                             │
                  │  manifest.json  ◄── fuente  │
                  │  apks/*.apk        de verdad│
                  │  icons/*.png                │
                  └──────▲───────────────▲──────┘
                         │               │
            lee (polling │               │ escribe (GitHub API)
            30-60 s,    │               │ en cada subida
            ETag / 304)  │               │
                         │               │
   ┌─────────────────────┴──┐   ┌────────┴──────────────────┐
   │  APP 1 · INSTALADOR    │   │  APP 2 · PANEL ADMIN      │
   │  Android TV / Fire TV  │   │  Teléfono / tablet        │
   │  Android Box           │   │                           │
   │                        │   │  · Login GitHub (PAT)     │
   │  · 1er uso: instala    │   │  · Lista apps del repo    │
   │    TODAS las APK       │   │  · Sube APK (progreso)    │
   │  · Foreground Service  │   │  · Detecta packageName,   │
   │    + WorkManager       │   │    versión e icono        │
   │  · Notificación        │   │  · Nueva vs actualización │
   │    Instalar/Actualizar │   │  · Elimina apps, historial│
   │  · Verifica SHA-256    │   │  · Alerta si cambia firma │
   │  · PackageInstaller    │   │                           │
   └────────────────────────┘   └───────────────────────────┘
```

Principios:

- **Una sola fuente de verdad**: `manifest.json` en la raíz del repo.
  El Admin lo actualiza en cada subida/eliminación; el Instalador solo lo lee.
- **Identidad por `packageName`, nunca por nombre de archivo.** Una
  actualización puede cambiar de nombre de archivo, de nombre visible y de
  versión: sigue siendo la misma app si el `packageName` coincide.
- **Sin servidor**: todo pasa por `raw.githubusercontent.com` (lectura) y la
  API REST de GitHub (escritura desde el Admin).
- **Polling como base, webhook como opcional**: el Instalador consulta el
  manifest cada 30-60 s. Un webhook de GitHub puede avisar más rápido, pero
  el polling sigue siendo el respaldo (ver §4).

## 2. El manifest: fuente de verdad

Contrato completo en [`shared/ManifestModel.md`](shared/ManifestModel.md)
y explicación campo por campo en
[`repo-template/manifest.README.md`](repo-template/manifest.README.md).

```json
{
  "version": 1,
  "updatedAt": "2026-11-29T21:00:00Z",
  "repo": "stroks15/Apk-instalacion",
  "apps": [
    {
      "packageName": "com.ejemplo.tv1",
      "appName": "TV Ejemplo 1",
      "versionCode": 3,
      "versionName": "1.2.0",
      "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/tv-ejemplo-1-v1.2.0.apk",
      "iconUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/icons/com.ejemplo.tv1.png",
      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
      "updatedAt": "2026-11-29T21:00:00Z"
    }
  ]
}
```

| Campo | Descripción |
|---|---|
| `version` | Versión del **esquema** del manifest (hoy `1`). |
| `updatedAt` | Última modificación del manifest (ISO 8601 UTC). |
| `repo` | `stroks15/Apk-instalacion` (informativo). |
| `apps[].packageName` | **Identificador único.** Nunca el nombre del archivo. |
| `apps[].appName` | Nombre visible. Puede cambiar entre versiones. |
| `apps[].versionCode` | Entero creciente. **Único criterio de actualización.** |
| `apps[].versionName` | Versión legible (`1.2.0`). Solo se muestra. |
| `apps[].apkUrl` | URL directa del APK en `raw.githubusercontent.com/.../apks/`. |
| `apps[].iconUrl` | URL del icono PNG en `.../icons/<packageName>.png`. |
| `apps[].sha256` | SHA-256 del APK (64 hex). Se verifica antes de instalar. |
| `apps[].updatedAt` | Última subida/actualización de esa app. |

El `manifest.json` de ejemplo en `repo-template/` trae 2 apps
(`com.ejemplo.tv1`, `com.ejemplo.tv2`) con SHA-256 **placeholder**
(64 ceros / 64 unos): no son hashes reales, porque esos APK de ejemplo no
existen. El Admin calcula el SHA-256 real de cada APK al subirlo.

## 3. Flujo: primer uso del Instalador

1. El usuario abre el Instalador por primera vez en la TV / Fire TV / Box.
2. La app pide el permiso **"Instalar apps desconocidas"**
   (`REQUEST_INSTALL_PACKAGES`) y la exclusión de optimización de batería.
3. Descarga `manifest.json` desde
   `https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/manifest.json`.
4. Muestra la lista de **todas** las apps del manifest con icono, nombre y
   barra de avance por app, y las descarga e instala una a una (en orden).
5. Verifica el SHA-256 de cada APK descargado **antes** de instalarlo; si no
   coincide, descarta el archivo, lo marca como error y sigue con la siguiente.
6. Al terminar, guarda qué `packageName` + `versionCode` hay instalados y
   arranca el monitoreo continuo en segundo plano (Foreground Service).

Si no hay internet en el primer uso, la app lo indica, reintenta con
backoff (esperas crecientes) y no marca el primer uso como completado hasta
instalar al menos lo disponible.

## 4. Flujo: monitoreo, polling y notificaciones

- Un **Foreground Service** con notificación persistente vigila el repo
  **siempre**: `START_STICKY` (reinicio automático si el sistema lo mata),
  arranque al encender el equipo (`BOOT_COMPLETED`), `WorkManager` /
  `AlarmManager` como respaldo, y solicitud de exclusión de optimización
  de batería para que el sistema no lo detenga.
- Cada **30-60 segundos** descarga el manifest y lo compara con el estado
  guardado (qué apps y `versionCode` hay instalados/registrados).
- **ETag / `If-None-Match`**: cada consulta envía el ETag de la respuesta
  anterior. Si nada cambió, GitHub responde `304 Not Modified` sin contar
  como descarga completa y sin gastar cuota (ver §7).
- Al detectar un cambio, notificación **instantánea**:
  - App nueva → "Nueva app disponible: *<nombre>*" con acción **Instalar**.
  - Actualización → "Actualización disponible: *<nombre> vX.Y.Z*" con acción
    **Actualizar**.
  - La acción descarga el APK, verifica su SHA-256 y lanza el instalador.
- La pantalla principal muestra siempre, por app: icono, nombre, versión
  instalada vs. disponible, y botón **Instalar / Actualizar / Abrir**
  (según el estado).
- **Webhook (opcional)**: se puede configurar un webhook de GitHub
  (`push` → endpoint propio) para avisar más rápido que el polling. Es solo
  un acelerador: si el webhook falla o no existe, el polling cada 30-60 s
  sigue detectando los cambios. No es obligatorio para que el sistema funcione.

## 5. Flujo: subir una APK desde el Admin

1. El admin elige un archivo APK en el teléfono/tablet.
2. La app lee del APK **sin instalarlo**: `packageName`, `versionCode`,
   `versionName`, nombre visible e icono.
3. Si el `packageName` ya existe en el manifest, propone automáticamente
   **"Actualizar *<app existente>*"**. Si no existe, lo trata como app nueva.
4. Pregunta siempre: **"¿Es actualización de una app existente o app nueva?"**
   - *Actualización*: se elige la app existente y se **reemplaza** su entrada
     en el manifest, aunque el APK tenga otro nombre de archivo, otro nombre
     visible o distinta versión. El archivo viejo de `apks/` se puede
     conservar como historial o eliminarse (el Admin lo indica).
   - *Nueva*: se crea una entrada nueva y el Instalador la ofrecerá para instalar.
5. Subida con barra de progreso: APK a `apks/`, icono PNG a `icons/`,
   y actualización atómica de `manifest.json` (nuevo `versionCode`, nuevo
   SHA-256, `updatedAt`).
6. El Admin también puede **eliminar** apps del repo (quita la entrada del
   manifest y los archivos) y **ver el historial de versiones** (a partir del
   historial de commits del repo / archivos conservados en `apks/`).

## 6. Regla de actualización y firmas

Regla única, aplicada por el Instalador por cada entrada del manifest:

| Situación | Condición | Resultado |
|---|---|---|
| APP NUEVA | `packageName` no instalado ni registrado | Notificación + botón **Instalar** |
| UPDATE | Instalado y `versionCode` manifest **>** instalado | Notificación + botón **Actualizar** |
| Sin cambio | `versionCode` manifest **==** instalado | Nada |
| Manifest más viejo | `versionCode` manifest **<** instalado | Nada (nunca degradar) |

**Firmas — importante:**

- Android solo permite actualizar una app si el APK nuevo está firmado con
  la **misma llave** que el instalado. Si cambia la llave, la actualización
  falla con error de firma y la única salida es desinstalar y volver a instalar
  (perdiendo datos).
- Por eso el Admin **advierte** al subir una APK si su firma es distinta a
  la de la versión registrada de esa misma app, y pide confirmación explícita
  antes de publicar la actualización.
- Recomendación: firmar **todas** las versiones de cada app con la misma
  keystore y guardar esa keystore fuera del repo, con copia de seguridad.

## 7. Límites de la API de GitHub y ETag

El polling cada 30-60 s solo es sostenible gracias al uso de ETag:

| Modo | Límite | Qué significa aquí |
|---|---|---|
| Sin autenticación | **60 peticiones/hora** por IP | Se agota en ~30-60 min de polling. No usar sin token. |
| Con token (PAT) | **5.000 peticiones/hora** | Margen de sobra para el polling del Instalador y las subidas del Admin. |

Cómo se evita gastar la cuota:

- El Instalador envía `If-None-Match: <ETag>` en cada consulta al manifest.
  Si nada cambió, GitHub responde **`304 Not Modified`** (sin cuerpo) y esa
  respuesta **no consume cuota de la misma forma** que una descarga completa;
  además `raw.githubusercontent.com` no cuenta contra el límite de la API
  REST igual que `api.github.com`.
- El Instalador descarga el manifest desde `raw.githubusercontent.com`
  (contenido), no desde `api.github.com`, siempre que puede.
- El Admin usa la API REST (`api.github.com`) solo cuando sube, actualiza o
  elimina: operaciones puntuales, no polling.
- Si aun así llega un `403 rate limit exceeded`, la app espera el tiempo
  indicado por GitHub (`Retry-After` / `X-RateLimit-Reset`), lo muestra y
  reintenta después; nunca entra en un bucle de reintentos inmediato.

## 8. Instalación: PackageInstaller, root y ADB

- **Estándar (todos los dispositivos)**: `PackageInstaller` con el permiso
  `REQUEST_INSTALL_PACKAGES`. El sistema muestra el diálogo de confirmación
  de instalación (en TV se acepta con el control remoto). Es el camino
  recomendado.
- **Silenciosa (opcional)**: si el equipo tiene **root** o está conectado por
  **ADB** con permisos, el Instalador puede ofrecer instalación silenciosa
  (sin diálogo), vía `pm install` / API de root. Es opcional y va desactivada
  por defecto: solo se activa si el usuario lo elige y el equipo lo permite.
  En Fire TV sin root, la instalación silenciosa **no** es posible: se usa
  siempre el diálogo del sistema.

## 9. Requisitos y compilación

### Requisitos

- **Android Studio Hedgehog (2023.1.1) o superior**
- **JDK 17** (el que incluye Android Studio; `File > Settings > Build >
  Gradle > Gradle JDK > 17`)
- Android SDK: API 34 (compileSdk) con `minSdk 21` (Android 5.0 / Fire OS 5+)
- Kotlin + Jetpack Compose (Compose for TV en el Instalador)
- Conexión a internet la primera vez (descarga de dependencias Gradle)

### Compilar ambas apps

```bash
# Desde la raíz de cada app (instalador/ o admin/)
./gradlew assembleDebug

# El APK queda en:
#   instalador/app/build/outputs/apk/debug/app-debug.apk
#   admin/app/build/outputs/apk/debug/app-debug.apk

# Release (requiere keystore configurada, ver README de cada app):
./gradlew assembleRelease
```

En Windows usa `gradlew.bat` en lugar de `./gradlew`.

> Primera compilación: Gradle descarga dependencias; tarda varios minutos.
> Si falla por red o por JDK, revisa §15.

## 10. Instalar en Fire TV / Android TV

```bash
# 1. Activa ADB en la TV: Ajustes > Mi Fire TV > Opciones de desarrollador
#    > Depuración ADB (y "Instalar apps desconocidas" para el Instalador).
# 2. Conecta el PC a la misma Wi-Fi y averigua la IP de la TV
#    (Ajustes > Mi Fire TV > Acerca de > Red).
adb connect <IP-DE-LA-TV>:5555
adb install instalador/app/build/outputs/apk/debug/app-debug.apk
```

Después:

1. Abre el Instalador en la TV, acepta **"Instalar apps desconocidas"**.
2. Acepta la exclusión de **optimización de batería** cuando la pida
   (si no aparece, Ajustes > Aplicaciones > Instalador > Batería >
   Sin restricciones / No optimizar).
3. En el primer uso dejará instaladas todas las APK del manifest.
4. En Fire TV, la app aparece en **Aplicaciones** (y en el launcher Leanback
   si el dispositivo lo muestra); en Android TV aparece en la fila de apps.

## 11. Configurar el Panel Admin (token de GitHub)

El Admin escribe en el repo con la **API de GitHub**, así que necesita un
Personal Access Token (PAT) con permiso de escritura. Hay dos vías en la app:
**OAuth Device Flow** o **PAT manual** (la app guarda el que uses cifrado).

### Crear el PAT (manual, recomendado para empezar)

1. En GitHub: foto de perfil → **Settings → Developer settings →
   Personal access tokens → Tokens (classic)** → **Generate new token**.
2. Marca el scope **`repo`** (acceso completo a repositorios: leer, subir,
   actualizar y eliminar archivos). Es el único scope necesario.
3. Ponle fecha de caducidad (recomendado: 90 días o 1 año) y cópialo
   **en ese momento**: GitHub no lo vuelve a mostrar.
4. En el Panel Admin: pega el token en el login. La app lo guarda en
   **`EncryptedSharedPreferences`** (cifrado) y nunca lo muestra completo
   ni lo sube al repo.
5. Cuando caduque, genera uno nuevo y sustitúyelo en la app
   (Ajustes → Cambiar token).

> Si el repo es privado, el Instalador también necesitaría token para leerlo;
> por eso se recomienda que el repo sea **público** (las APK se descargan por
> `raw.githubusercontent.com` sin autenticación). Si debe ser privado, el
> Instalador debe configurarse con un token de solo lectura.

## 12. Cómo subir la primera APK

1. Sube la estructura inicial al repo real (ver
   [`repo-template/README_REPO.md`](repo-template/README_REPO.md)).
2. Compila e instala el **Panel Admin** en el teléfono/tablet.
3. Inicia sesión con el PAT (§11).
4. Pulsa **Subir APK**, elige el archivo APK.
5. La app leerá `packageName`, versión e icono. Confirma **"App nueva"**.
6. Espera a que termine la subida (APK + icono + `manifest.json`).
7. Comprueba en GitHub que `manifest.json` ya tiene la app con su SHA-256 real.
8. En la TV, abre el **Instalador**: la app nueva debe aparecer con el botón
   **Instalar** (o instalarse sola si es el primer uso).

## 13. Estructura de carpetas

```text
apk-instalacion/
├── README.md                     # ← este documento (maestro)
├── repo-template/                # Plantilla para el repo GitHub real
│   ├── manifest.json             # Ejemplo con 2 apps (SHA placeholder)
│   ├── manifest.README.md       # Cada campo del manifest explicado
│   ├── README_REPO.md            # README para copiar al repo real
│   ├── .gitattributes            # *.apk binary (LFS opcional)
│   ├── apks/.gitkeep             # Aquí van los APK
│   └── icons/.gitkeep            # Aquí van los iconos PNG
├── shared/
│   └── ManifestModel.md          # Contrato del manifest (UPDATE/NUEVA/…)
├── scripts/
│   └── verify_structure.sh       # Comprueba que existan los archivos clave
├── instalador/                   # App 1 — Instalador (TV / Fire TV / Box)
│   └── README.md                 # (creado por el agente del Instalador)
└── admin/                        # App 2 — Panel Admin (teléfono/tablet)
    └── README.md                 # (creado por el agente del Admin)
```

Estructura dentro del repo GitHub real (`stroks15/Apk-instalacion`):

```text
Apk-instalacion/
├── README.md
├── manifest.json
├── .gitattributes
├── apks/
└── icons/
```

## 14. Seguridad

- **El token de GitHub se guarda cifrado** (`EncryptedSharedPreferences`)
  en el Panel Admin. Nunca se escribe en un archivo del repo, en logs ni
  en capturas de pantalla.
- **Nunca subas al repo**: tokens, contraseñas, keystores (`.jks`,
  `.keystore`), ni claves privadas de firma.
- El repo se recomienda **público** solo para las APK que quieras distribuir
  libremente. Si una APK es privada, no la subas a un repo público.
- El Instalador verifica el **SHA-256** de cada APK antes de instalarla:
  si el archivo descargado no coincide con el manifest, se rechaza.
- Las apps instaladas por el Instalador pasan por el `PackageInstaller` del
  sistema (con su diálogo de confirmación), salvo instalación silenciosa
  explícita en equipos root/ADB.

## 15. Troubleshooting

| Problema | Causa probable | Qué hacer |
|---|---|---|
| El Instalador no detecta cambios | Sin internet, o manifest en caché | Comprueba conexión; espera un ciclo de polling (30-60 s); revisa que `manifest.json` esté en la raíz del repo, rama `main`. |
| `304 Not Modified` constante | **No es un error**: significa "sin cambios" | Nada. Es el comportamiento esperado con ETag; el polling sigue activo. |
| `403 rate limit exceeded` | Cuota de GitHub agotada | Espera al tiempo de `X-RateLimit-Reset`; no reintentes en bucle; revisa que el Instalador use ETag y `raw.githubusercontent.com`. |
| SHA-256 no coincide | APK corrupto en descarga o manifest desactualizado | El Instalador descarta el archivo y reintenta la descarga; si persiste, vuelve a subir la APK desde el Admin (regenera el hash). |
| "Firma distinta" / actualización rechazada | APK firmada con otra llave | No se puede actualizar encima: desinstala la app en la TV e instálala de nuevo, o republica firmada con la llave original. El Admin avisa antes de subir. |
| La app no se instala en Fire TV | Falta "Instalar apps desconocidas" | Ajustes > Mi Fire TV > Opciones de desarrollador > Instalar apps desconocidas → permitir para el Instalador. |
| El servicio se cierra / no avisa | Optimización de batería o el sistema lo mata | Excluir al Instalador de optimización de batería; comprobar que el Foreground Service y `BOOT_COMPLETED` están activos; reiniciar el equipo. |
| `adb connect` no conecta | TV y PC en redes distintas, o ADB desactivado | Misma Wi-Fi; activa Depuración ADB; acepta el diálogo "Permitir depuración USB" en la TV. |
| `./gradlew` falla: JDK | JDK distinto de 17 | En Android Studio: Gradle JDK = 17. En terminal: `JAVA_HOME` apuntando a JDK 17. |
| `./gradlew` falla: red | Sin internet o proxy | Reintenta; la primera compilación descarga dependencias de Gradle. |
| El Admin no puede subir (401/403) | Token inválido, caducado o sin scope `repo` | Genera un PAT nuevo con scope `repo` (§11) y sustitúyelo en Ajustes → Cambiar token. |
| Icono no aparece | Falta el PNG en `icons/` o URL mal escrita | Revisa que exista `icons/<packageName>.png` y que `iconUrl` apunte a `raw.githubusercontent.com/.../main/icons/...`. |
| APK no aparece en el Instalador | No está en `manifest.json` | Subir un APK a `apks/` no basta: debe estar registrado en el manifest (lo hace el Admin al subir). |

## 16. Checklist de puesta en marcha

- [ ] 1. Copiar `repo-template/` a la raíz del repo `stroks15/Apk-instalacion` y hacer push a `main`.
- [ ] 2. Compilar el Instalador (`./gradlew assembleDebug` en `instalador/`).
- [ ] 3. Compilar el Admin (`./gradlew assembleDebug` en `admin/`).
- [ ] 4. Crear el PAT de GitHub con scope `repo` (§11).
- [ ] 5. Instalar el Admin en el teléfono/tablet e iniciar sesión con el PAT.
- [ ] 6. Subir la primera APK real desde el Admin (app nueva) y comprobar el `manifest.json` en GitHub.
- [ ] 7. Instalar el Instalador en la TV / Fire TV por ADB (§10).
- [ ] 8. Aceptar "Instalar apps desconocidas" y excluir de optimización de batería.
- [ ] 9. Primer uso: comprobar que instala todas las APK del manifest con progreso por app.
- [ ] 10. Subir una actualización desde el Admin y comprobar que la TV notifica "Actualizar" en menos de ~1 minuto.
- [ ] 11. Reiniciar la TV y comprobar que el servicio sigue vigilando (notificación persistente).
- [ ] 12. Ejecutar `scripts/verify_structure.sh` para comprobar que no falta ningún archivo clave del proyecto.

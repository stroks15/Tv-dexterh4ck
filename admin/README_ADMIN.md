# Panel Admin — App 2 (Android, Kotlin + Jetpack Compose)

App para teléfono/tablet que gestiona el almacén central de APKs en
**https://github.com/stroks15/Apk-instalacion** (rama `main`).
Sube APKs, actualiza `manifest.json` y elimina apps. La App 1
("Instalador", en TV/Fire TV) lee ese `manifest.json` y detecta
apps nuevas y actualizaciones por `packageName`.

## Qué hace

- **Login con GitHub** de dos formas:
  1. **Personal Access Token** (recomendado): se valida con `GET /user` y se
     guarda **cifrado** con `EncryptedSharedPreferences` (MasterKey AES256_GCM).
  2. **OAuth Device Flow**: pide un código en `github.com/device`.
     Requiere crear una OAuth App y poner su Client ID en
     `AuthManager.DEVICE_FLOW_CLIENT_ID`. Sin él, usa el PAT.
- **Lista de apps** del repo con icono (Coil, desde `iconUrl`), nombre,
  versión (`versionName`/`versionCode`) y fecha `updatedAt`.
- **Subir APK**: lee `packageName`, `versionCode`, `versionName`, nombre e
  icono con `PackageManager.getPackageArchiveInfo`, calcula SHA-256 del
  archivo y de la firma. Si el `packageName` ya existe en el manifest,
  propone automáticamente **"Actualizar [app]"**; si no, **app nueva**.
  Al subir pregunta explícitamente "¿actualización o app nueva?" y, si es
  actualización, permite elegir la app existente. La entrada se reemplaza
  por `packageName` aunque cambien el nombre del archivo, el nombre
  visible o la versión.
- **Firma**: si la APK nueva está firmada con una llave distinta a la
  registrada, muestra
  "⚠ Firma distinta: Android NO permitirá actualizar, los usuarios tendrán
  que desinstalar primero" y exige confirmación explícita.
- **Eliminar apps**: borra APK + icono del repo y actualiza el manifest
  (con confirmación).
- **Historial**: commits de `manifest.json` (últimos 20, vía GitHub API)
  + subidas locales guardadas en DataStore.
- Límite de GitHub: un archivo por la API de contents no puede superar
  **100 MB**. Si la APK pesa más, la app avisa y sugiere subirla como
  Release y actualizar el manifest manualmente.
- Reintentos con backoff (1 s, 2 s, 4 s) si no hay internet.

## Estructura del repo en GitHub

```
Apk-instalacion/
├── manifest.json          # fuente de verdad (lo lee la App 1)
├── apks/
│   └── <packageName>-v<versionCode>.apk
└── icons/
    └── <packageName>.png
```

Ejemplo de `manifest.json` (ver `../manifest.example.json` si existe en
la raíz del proyecto):

```json
{
  "version": 1,
  "updatedAt": "2026-11-29T21:00:00Z",
  "apps": [
    {
      "packageName": "com.ejemplo.app",
      "appName": "Mi App",
      "versionCode": 12,
      "versionName": "1.2.0",
      "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/com.ejemplo.app-v12.apk",
      "iconUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/icons/com.ejemplo.app.png",
      "sha256": "<sha256 hex del apk>",
      "updatedAt": "2026-11-29T21:00:00Z",
      "fileName": "com.ejemplo.app-v12.apk",
      "signatureSha256": "<sha256 hex de la firma>"
    }
  ]
}
```

## Cómo crear el Personal Access Token

1. En GitHub: foto de perfil → **Settings** → **Developer settings** →
   **Personal access tokens** → **Tokens (classic)** → **Generate new token (classic)**.
2. Marca el scope **`repo`** (da acceso de lectura/escritura a repositorios,
   incluido `contents:write`).
3. Copia el token (solo se muestra una vez) y pégalo en la pantalla de login
   de la app. Queda guardado cifrado en el dispositivo; nunca en texto plano.
4. Alternativa fine-grained: **Fine-grained tokens** → repositorio
   `stroks15/Apk-instalacion` → permisos **Contents: Read and write**.

Si el token no tiene `repo`, la app mostrará 403 y en la lista verás el
aviso "Tu token no tiene permiso de escritura".

## Compilar e instalar

Requisitos: Android Studio Hedgehog o superior, JDK 17, Android SDK 34.

```bash
cd admin
./gradlew assembleDebug
# APK en: app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/debug/app-debug.apk
```

Si no existe el wrapper, genera uno con Android Studio
(`File → New → New Project` no es necesario: basta con abrir la carpeta
`admin/` y dejar que Gradle sincronice) o:

```bash
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
```

## Configuración

- `applicationId`: `com.stroks.admin`, `minSdk 24`, `targetSdk 34`,
  `versionCode 1`, `versionName 1.0.0`.
- Repo fijo: `stroks15/Apk-instalacion`, rama `main`
  (constantes en `api/GitHubApi.kt`).
- Device Flow: pon el Client ID de tu OAuth App en
  `AuthManager.DEVICE_FLOW_CLIENT_ID`.

## Archivos principales

| Archivo | Qué hace |
|---|---|
| `api/GitHubApi.kt` | Retrofit: contents (GET/PUT/DELETE), `GET /user`, `GET /repos/...`, commits; errores 401/403/404/422 con mensajes claros |
| `auth/AuthManager.kt` | Token cifrado (EncryptedSharedPreferences), login PAT + Device Flow, logout |
| `parser/ApkParser.kt` | Lee APK (PackageManager + fallback AXML mínimo), SHA-256, firma, `detectUpdateOrNew()` |
| `repository/GitHubRepository.kt` | Flujo de subida (APK → icono → manifest), progreso, reintentos, eliminar, historial de commits |
| `util/SignatureChecker.kt` | Compara firmas y genera la advertencia |
| `data/HistoryStore.kt` | Historial local de versiones (DataStore) |
| `viewmodel/AdminViewModel.kt` | Lista, eliminar, historial, permisos |
| `viewmodel/UploadViewModel.kt` | Estado de subida, detección update/nueva, firma |
| `ui/*.kt` | Login, lista, subida, historial (Material3 oscuro) |
| `MainActivity.kt` | Navegación, selector SAF de APK, permisos |

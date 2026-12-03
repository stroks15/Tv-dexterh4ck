# manifest.json — Fuente de verdad del repo

> Este archivo es el **contrato** entre la app **Instalador** (cliente, TV/Fire TV/Box)
> y la app **Panel Admin** (teléfono/tablet). GitHub es solo el almacén:
> el Instalador **lee** este archivo y el Admin **lo actualiza** en cada subida.
> Nunca se edita a mano en producción: lo genera el Admin. Este ejemplo sirve
> para arrancar el repo y para probar el Instalador sin el Admin.

Archivo de ejemplo: `manifest.json` (en la raíz del repo `stroks15/Apk-instalacion`).

JSON no admite comentarios, por eso las explicaciones están aquí y no dentro del JSON.

## Estructura general

```json
{
  "version": 1,
  "updatedAt": "2026-11-29T21:00:00Z",
  "repo": "stroks15/Apk-instalacion",
  "apps": [ /* una entrada por app */ ]
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `version` | entero | Sí | Versión del **esquema** del manifest (no de una app). Hoy es `1`. Si en el futuro se añaden campos obligatorios, se sube a `2`. Las apps deben ignorar campos que no conozcan. |
| `updatedAt` | string ISO 8601 UTC | Sí | Fecha/hora de la **última modificación** del manifest. Formato `YYYY-MM-DDTHH:MM:SSZ`. El Admin la actualiza en cada subida/eliminación. |
| `repo` | string | Sí | Repositorio en formato `usuario/repo`. Solo informativo / para depuración. |
| `apps` | array | Sí | Lista de apps disponibles. Puede estar vacía (`[]`) si aún no hay ninguna. El orden es el orden en que el Instalador las muestra. |

## Campos de cada app

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `packageName` | string | Sí | **Identificador único de la app. Nunca el nombre del archivo.** Es el `applicationId` de Android (ej. `com.ejemplo.tv1`). Dos entradas no pueden repetirlo. Toda la lógica de actualización se basa en él. |
| `appName` | string | Sí | Nombre visible para el usuario (ej. `TV Ejemplo 1`). Puede cambiar entre versiones sin que sea otra app. |
| `versionCode` | entero | Sí | `versionCode` del APK (entero creciente). Es el único criterio de "hay actualización": si `versionCode` del manifest > `versionCode` instalado, hay UPDATE. |
| `versionName` | string | Sí | Versión legible (ej. `1.2.0`). Solo se muestra; nunca decide si hay actualización. |
| `apkUrl` | string (URL https) | Sí | URL directa de descarga del APK. En este proyecto: `https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/<archivo>.apk`. Debe ser descargable sin autenticación (repo público) o con el token si el repo es privado. |
| `iconUrl` | string (URL https) | No* | URL del icono PNG (recomendado 512×512). `https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/icons/<packageName>.png`. *Opcional en el esquema, pero el Admin siempre lo genera extrayendo el icono del APK. Si falta, el Instalador muestra un icono genérico. |
| `sha256` | string, 64 caracteres hex | Sí | SHA-256 del archivo APK, en minúsculas. El Instalador lo verifica **antes** de instalar y rechaza el archivo si no coincide. |
| `updatedAt` | string ISO 8601 UTC | Sí | Fecha/hora en que esta app se subió o actualizó por última vez. |

## El campo `sha256`: placeholder en este ejemplo

En `manifest.json` de ejemplo los valores son placeholders:

- `com.ejemplo.tv1` → `0000…0000` (64 ceros)
- `com.ejemplo.tv2` → `1111…1111` (64 unos)

**No son hashes reales.** Están así a propósito: este manifest es solo un ejemplo
y todavía no existen esos APK. El hash real lo calcula el **Panel Admin**
automáticamente al subir cada APK, con el SHA-256 del archivo subido.

Para calcular un SHA-256 a mano (verificación o depuración):

```bash
# Linux / macOS
sha256sum apks/mi-app-v1.0.0.apk
# Windows (PowerShell)
Get-FileHash apks\mi-app-v1.0.0.apk -Algorithm SHA256
```

El resultado debe tener exactamente 64 caracteres hexadecimales (`0-9`, `a-f`).

## Regla de actualización (la única que importa)

El Instalador compara, por cada entrada del manifest, contra lo instalado
en el dispositivo — siempre por `packageName`:

| Situación | Condición | Acción del Instalador |
|---|---|---|
| **APP NUEVA** | `packageName` no está instalado y no estaba registrado antes | Mostrarla como nueva + notificación instantánea con acción **Instalar**. |
| **UPDATE** | `packageName` instalado y `versionCode` del manifest **>** `versionCode` instalado | Notificación instantánea con acción **Actualizar**. |
| **Sin cambio** | `packageName` instalado y `versionCode` del manifest **==** instalado | No hacer nada. |
| **Manifest más viejo** | `versionCode` del manifest **<** instalado | No hacer nada (nunca "degradar"). Avisar solo en logs. |

El nombre del archivo APK, el `appName` o el `versionName` **nunca** deciden
nada: una actualización puede llegar con otro nombre de archivo, otro nombre
visible y otra versión, y seguirá siendo la misma app si el `packageName` coincide.

## Ejemplo mínimo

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

## Reglas para quien edite el manifest

1. **No editar a mano en producción.** Lo actualiza el Panel Admin en cada subida/eliminación, con una única operación atómica (subir APK + icono + manifest).
2. **Un `packageName`, una entrada.** Si se sube una actualización, se **reemplaza** la entrada existente (mismo `packageName`), no se añade otra.
3. **El `versionCode` solo sube.** Si el APK nuevo trae un `versionCode` menor o igual al registrado, el Admin debe advertir y pedir confirmación.
4. **SHA-256 siempre del archivo real subido.** Si cambia el APK, cambia el hash.
5. **URLs `raw.githubusercontent.com`, rama `main`.** Si el repo cambia de rama por defecto, hay que actualizar todas las `apkUrl`/`iconUrl`.
6. **No incluir secretos.** En este archivo nunca van tokens, contraseñas ni claves de firma.

Ver también: `shared/ManifestModel.md` (contrato completo con casos UPDATE/NUEVA/sin cambio).

# Contrato del manifest — `manifest.json`

Documento de contrato entre la **App 1 · Instalador** (lee) y la
**App 2 · Panel Admin** (escribe). La fuente de verdad es el archivo
`manifest.json` en la raíz del repo `stroks15/Apk-instalacion`.
GitHub es solo el almacén: no hay servidor propio.

Versión del esquema: **1** (`"version": 1` en el manifest).

Ver también: `repo-template/manifest.json` (ejemplo real con 2 apps) y
`repo-template/manifest.README.md` (cada campo explicado).

## 1. Estructura

```json
{
  "version": 1,
  "updatedAt": "2026-11-29T21:00:00Z",
  "repo": "stroks15/Apk-instalacion",
  "apps": []
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `version` | entero | Sí | Versión del **esquema** del manifest. Hoy `1`. Las apps deben ignorar campos desconocidos para ser compatibles hacia adelante. |
| `updatedAt` | string ISO 8601 UTC (`YYYY-MM-DDTHH:MM:SSZ`) | Sí | Última modificación del manifest. El Admin la actualiza en cada subida/eliminación. |
| `repo` | string | Sí | `usuario/repo`. Solo informativo. |
| `apps` | array de objetos App | Sí | Una entrada por app. Puede estar vacío. Sin duplicados de `packageName`. |

## 2. Campos de cada app

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `packageName` | string | Sí | **Identificador único de la app.** Es el `applicationId` de Android. Nunca el nombre del archivo APK. |
| `appName` | string | Sí | Nombre visible. Puede cambiar entre versiones sin que sea otra app. |
| `versionCode` | entero | Sí | `versionCode` del APK. **Único criterio de actualización**: mayor = más nuevo. |
| `versionName` | string | Sí | Versión legible (`1.2.0`). Solo se muestra; nunca decide nada. |
| `apkUrl` | string, URL https | Sí | Descarga directa del APK. Formato: `https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/<archivo>.apk`. |
| `iconUrl` | string, URL https | No* | Icono PNG (recomendado 512×512). Formato: `https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/icons/<packageName>.png`. *Opcional en el esquema; el Admin siempre lo genera. Sin él, el Instalador muestra un icono genérico. |
| `sha256` | string, 64 hex `[0-9a-f]` minúsculas | Sí | SHA-256 del APK. El Instalador lo verifica antes de instalar y rechaza el archivo si no coincide. |
| `updatedAt` | string ISO 8601 UTC | Sí | Última subida/actualización de esa app. |

### Reglas

1. **Un `packageName`, una entrada.** Actualizar = reemplazar la entrada
   existente, no añadir otra.
2. **El `versionCode` solo sube.** Si el APK nuevo trae un `versionCode`
   menor o igual al registrado, el Admin advierte y pide confirmación.
3. **SHA-256 del archivo real subido.** Si cambia el APK, cambia el hash.
4. **Sin secretos** en el manifest: nunca tokens ni claves.
5. El nombre del archivo, el `appName` y el `versionName` **nunca** identifican
   ni ordenan nada.

## 3. Regla de decisión (Instalador)

Por cada entrada del manifest, comparada con lo instalado en el dispositivo:

| # | Condición | Resultado |
|---|---|---|
| 1 | `packageName` **no** instalado y **no** registrado antes | **APP NUEVA** → notificación + botón **Instalar** |
| 2 | Instalado y `versionCode` manifest **>** instalado | **UPDATE** → notificación + botón **Actualizar** |
| 3 | Instalado y `versionCode` manifest **==** instalado | Sin cambio → nada |
| 4 | Instalado y `versionCode` manifest **<** instalado | Sin cambio → nada (nunca degradar; solo log) |

## 4. Ejemplos

### 4.1 Manifest mínimo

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

> El `sha256` de este ejemplo es un placeholder (64 ceros). El hash real lo
> calcula el Admin al subir el APK. Ver `repo-template/manifest.README.md`.

### 4.2 UPDATE — la misma app, versión más nueva

Estado en la TV: `com.ejemplo.tv1` instalada con `versionCode = 2`.

Manifest (antes):

```json
{ "packageName": "com.ejemplo.tv1", "versionCode": 2, "versionName": "1.1.0",
  "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/tv-ejemplo-1-v1.1.0.apk",
  "sha256": "aaaa…", "updatedAt": "2026-11-20T18:30:00Z" }
```

Manifest (después de subir la actualización desde el Admin):

```json
{ "packageName": "com.ejemplo.tv1", "versionCode": 3, "versionName": "1.2.0",
  "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/tv-ejemplo-1-v1.2.0.apk",
  "sha256": "bbbb…", "updatedAt": "2026-11-29T21:00:00Z" }
```

Decisión: `3 > 2` → **UPDATE**. El Instalador notifica "Actualización
disponible: TV Ejemplo 1 v1.2.0" con acción **Actualizar**.

Fíjate en que el archivo cambió de nombre (`v1.1.0` → `v1.2.0`), el
`versionName` cambió y el SHA cambió: nada de eso importa para decidir;
solo importan `packageName` (igual) y `versionCode` (mayor).

### 4.3 APP NUEVA — un packageName que no estaba

Estado en la TV: instaladas `com.ejemplo.tv1` (`versionCode 3`) y nada más.

El Admin sube un APK con `packageName = com.ejemplo.tv2`. El manifest pasa
de 1 a 2 entradas:

```json
{ "packageName": "com.ejemplo.tv2", "appName": "TV Ejemplo 2",
  "versionCode": 1, "versionName": "1.0.0",
  "apkUrl": "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/tv-ejemplo-2-v1.0.0.apk",
  "sha256": "cccc…", "updatedAt": "2026-11-29T21:00:00Z" }
```

Decisión: `com.ejemplo.tv2` no está instalado → **APP NUEVA**. El Instalador
notifica "Nueva app disponible: TV Ejemplo 2" con acción **Instalar**.
En el primer uso, además, se instalaría automáticamente junto con las demás.

### 4.4 Sin cambio — mismo versionCode

Estado en la TV: `com.ejemplo.tv1` instalada con `versionCode = 3`.
Manifest: `com.ejemplo.tv1` con `versionCode = 3`.

Decisión: `3 == 3` → **sin cambio**. No hay notificación ni botón de
actualizar; la pantalla principal muestra "Instalada · v1.2.0" y el botón
**Abrir**.

### 4.5 Caso límite — manifest más viejo que lo instalado

Estado en la TV: `com.ejemplo.tv1` con `versionCode = 5` (p. ej. instalada
a mano desde otra fuente). Manifest: `versionCode = 3`.

Decisión: `3 < 5` → **sin cambio**. El Instalador **nunca** degrada una app.
Lo registra en logs para depuración, sin molestar al usuario.

## 5. Quién hace qué

| Operación | Instalador | Panel Admin |
|---|---|---|
| Leer `manifest.json` | Sí (polling 30-60 s, ETag) | Sí (para listar apps) |
| Escribir `manifest.json` | No | Sí, en cada subida/eliminación |
| Subir APK a `apks/` | No | Sí |
| Subir icono a `icons/` | No | Sí |
| Calcular SHA-256 | Verifica el descargado | Calcula el del archivo subido |
| Decidir NUEVA / UPDATE / sin cambio | Sí, por `packageName` + `versionCode` | Propone al subir (por `packageName`) |
| Advertir cambio de firma | No | Sí, antes de publicar |

## 6. Cambios de esquema

Si en el futuro hace falta un campo obligatorio nuevo, se sube
`"version"` del manifest a `2` y se documenta aquí. Las apps deben:

- Ignorar campos que no conozcan.
- Tratar los campos de este contrato como obligatorios (salvo `iconUrl`).
- No romperse si `apps` está vacío.

# README del repo — stroks15/Apk-instalacion

Este repositorio es el **almacén central de APKs y el canal de comunicación**
entre dos apps Android:

- **Instalador** (Android TV / Fire TV / Android Box): lee `manifest.json`,
  descarga e instala las APK de `apks/` y vigila cambios.
- **Panel Admin** (teléfono/tablet): sube APK, extrae su icono a `icons/`
  y actualiza `manifest.json`.

No hay servidor propio: **GitHub es el backend**.

## Qué subir al repo real

Copia el contenido de `repo-template/` (de `~/workspace/apk-instalacion/`)
a la **raíz** del repositorio `stroks15/Apk-instalacion`:

| En `repo-template/` | En el repo real (raíz) | Qué es |
|---|---|---|
| `manifest.json` | `manifest.json` | Fuente de verdad: lista de apps, versiones, URLs y SHA-256. Empieza con el ejemplo de 2 apps; el Admin lo reescribe en cada subida. |
| `apks/` | `apks/` | Los archivos APK. Al principio vacía (solo `.gitkeep`); se llena desde el Panel Admin. |
| `icons/` | `icons/` | Iconos PNG por app (`<packageName>.png`). Los genera el Admin al subir cada APK. |
| `.gitattributes` | `.gitattributes` | Marca `*.apk` como binario (LFS opcional, ver el propio archivo). |
| `manifest.README.md` | (opcional) | Documentación de cada campo del manifest. Útil dejarla en el repo. |
| `README_REPO.md` | `README.md` | Este archivo (renombrado a `README.md` al copiarlo). |

No copies la carpeta `repo-template/` en sí: copia **su contenido**.

```bash
# Desde la raíz de este proyecto (~/workspace/apk-instalacion/)
cp repo-template/manifest.json repo-template/.gitattributes /ruta/a/Apk-instalacion/
cp -r repo-template/apks repo-template/icons /ruta/a/Apk-instalacion/
cp repo-template/manifest.README.md repo-template/README_REPO.md /ruta/a/Apk-instalacion/
mv /ruta/a/Apk-instalacion/README_REPO.md /ruta/a/Apk-instalacion/README.md

cd /ruta/a/Apk-instalacion
git add manifest.json .gitattributes apks icons manifest.README.md README.md
git commit -m "Estructura inicial: manifest, apks/ e icons/"
git push origin main
```

> Si el repo real ya existe y tiene otra rama por defecto que no sea `main`,
> actualiza las `apkUrl`/`iconUrl` del `manifest.json` a esa rama.

## Estructura final en el repo real

```text
Apk-instalacion/
├── README.md            # este archivo
├── manifest.README.md   # campos del manifest explicados
├── manifest.json        # fuente de verdad (lo actualiza el Admin)
├── .gitattributes       # *.apk binary
├── apks/
│   ├── .gitkeep
│   ├── tv-ejemplo-1-v1.2.0.apk
│   └── tv-ejemplo-2-v1.0.0.apk
└── icons/
    ├── .gitkeep
    ├── com.ejemplo.tv1.png
    └── com.ejemplo.tv2.png
```

## Flujo normal (una vez en marcha)

1. El admin abre el **Panel Admin**, elige un APK y confirma si es app nueva
   o actualización de una existente.
2. El Admin sube el APK a `apks/`, el icono a `icons/` y actualiza
   `manifest.json` (nuevo `versionCode`, nuevo SHA-256, `updatedAt`).
3. El **Instalador** detecta el cambio en el manifest (polling cada 30-60 s),
   avisa con una notificación y ofrece **Instalar / Actualizar**.
4. Antes de instalar, el Instalador verifica el SHA-256 del APK descargado
   contra el del manifest.

## Qué NO subir nunca a este repo

- Tokens de GitHub (PAT), contraseñas ni claves de firma / keystores (`.jks`, `.keystore`).
- APK sin registrar en `manifest.json` (el Instalador no las verá).
- Dos entradas en `manifest.json` con el mismo `packageName`.

## Documentación completa

La documentación maestra (arquitectura, compilación, puesta en marcha,
troubleshooting) está en `README.md` de `~/workspace/apk-instalacion/`,
y el contrato del manifest en `shared/ManifestModel.md`.

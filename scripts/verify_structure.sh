#!/usr/bin/env bash
# verify_structure.sh — Comprueba que existen los archivos clave del proyecto
# Apk-instalacion (Instalador + Panel Admin + repo-template + docs compartidas).
#
# Uso:
#   ./scripts/verify_structure.sh
#   bash scripts/verify_structure.sh
#
# Salida: una línea OK / FALTA por archivo, y un resumen final.
# Código de salida: 0 si todo existe, 1 si falta algo.
#
# Se ejecuta desde cualquier directorio: resuelve la raíz del proyecto
# como el padre de scripts/.

set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

OK=0
MISSING=0

check() {
  # $1 = ruta relativa a la raíz del proyecto
  if [ -e "$ROOT/$1" ]; then
    echo "OK     $1"
    OK=$((OK + 1))
  else
    echo "FALTA  $1"
    MISSING=$((MISSING + 1))
  fi
}

check_file() {
  # Como check(), pero exige que sea un archivo regular no vacío.
  if [ -s "$ROOT/$1" ]; then
    echo "OK     $1"
    OK=$((OK + 1))
  elif [ -e "$ROOT/$1" ]; then
    echo "FALTA  $1 (existe pero está vacío)"
    MISSING=$((MISSING + 1))
  else
    echo "FALTA  $1"
    MISSING=$((MISSING + 1))
  fi
}

echo "Verificando estructura en: $ROOT"
echo "----------------------------------------"

echo "--- Documentación maestra ---"
check_file "README.md"

echo "--- Contrato compartido ---"
check_file "shared/ManifestModel.md"

echo "--- Plantilla del repo GitHub (repo-template/) ---"
check_file "repo-template/manifest.json"
check_file "repo-template/manifest.README.md"
check_file "repo-template/README_REPO.md"
check_file "repo-template/.gitattributes"
check_file "repo-template/apks/.gitkeep"
check_file "repo-template/icons/.gitkeep"

echo "--- App 1 · Instalador (instalador/) ---"
check "instalador"
check_file "instalador/README_INSTALADOR.md"
check_file "instalador/settings.gradle.kts"
check_file "instalador/build.gradle.kts"
check_file "instalador/app/build.gradle.kts"
check_file "instalador/app/src/main/AndroidManifest.xml"
# gradlew es opcional: lo genera Android Studio / `gradle wrapper` al abrir el proyecto.
# No se inventa un wrapper a mano.
if [ -e "$ROOT/instalador/gradlew" ]; then echo "OK     instalador/gradlew"; OK=$((OK + 1)); else echo "OPCIONAL instalador/gradlew (lo genera Android Studio)"; fi

echo "--- App 2 · Panel Admin (admin/) ---"
check "admin"
check_file "admin/README_ADMIN.md"
check_file "admin/settings.gradle.kts"
check_file "admin/build.gradle.kts"
check_file "admin/app/build.gradle.kts"
check_file "admin/app/src/main/AndroidManifest.xml"
if [ -e "$ROOT/admin/gradlew" ]; then echo "OK     admin/gradlew"; OK=$((OK + 1)); else echo "OPCIONAL admin/gradlew (lo genera Android Studio)"; fi

echo "----------------------------------------"
echo "OK: $OK  ·  FALTA: $MISSING"

if [ "$MISSING" -gt 0 ]; then
  echo "Resultado: INCOMPLETO — faltan $MISSING archivo(s)."
  echo "Si instalador/ o admin/ aún los está creando otro agente, vuelve a ejecutar este script después."
  exit 1
fi

echo "Resultado: COMPLETO — todos los archivos clave existen."
exit 0

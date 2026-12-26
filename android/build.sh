#!/usr/bin/env bash
# Compile l'APK signé dans android/build/MaSante-X.Y.Z.apk.
# Il faut android/ma-sante.jks et la variable KEYSTORE_PASSWORD.
set -euo pipefail
cd "$(dirname "$0")"
: "${KEYSTORE_PASSWORD:?Mot de passe de la clé manquant}"
# Empreinte de la clé : avec une autre, Android refuserait la mise à jour.
CERT=61b441c0a728eb816902ceedac034c19e7bdbb60ee694bc252e987db31dd45e9
VERSION=$(python3 -c "import json;print(json.load(open('../custom_components/ma_sante/manifest.json'))['version'])")
gradle --no-daemon :app:assembleRelease
mkdir -p build
APK="build/MaSante-$VERSION.apk"
cp app/build/outputs/apk/release/app-release.apk "$APK"
SIGNED=$("$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs "$APK")
grep -q "$CERT" <<<"$SIGNED" || { echo "Ce n'est pas la bonne clé de signature." >&2; exit 1; }
echo "APK signé : $APK"

# Appli Android Ma Santé

Chaque tag `vX.Y.Z` publie une release avec l'APK signé `MaSante-X.Y.Z.apk`.

## Secrets GitHub

*Settings, Secrets and variables, Actions* :

- `ANDROID_KEYSTORE_BASE64` : la clé `ma-sante.jks` encodée en base64
- `ANDROID_KEYSTORE_PASSWORD` : son mot de passe

Sans eux, la release est publiée sans APK. La clé ne doit jamais être ajoutée au dépôt : si elle est perdue, il faut désinstaller l'appli pour installer une nouvelle version.

## Nouvelle version

1. Changer `version` dans `custom_components/ma_sante/manifest.json` et `VERSION` dans `const.py`.
2. Ajouter une section `## X.Y.Z` dans `CHANGELOG.md`.
3. Créer la release ou le tag `vX.Y.Z`.

## Compiler à la main

Mettre `ma-sante.jks` dans ce dossier, puis `KEYSTORE_PASSWORD=… ANDROID_HOME=… ./build.sh`.

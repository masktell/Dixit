#!/bin/bash
# Publie l'APK de la version inscrite dans android/app/build.gradle.kts, une fois le code envoyé sur main.
# Le lien du README mène toujours au dernier APK. À lancer depuis Git Bash : tools/publish.sh "Notes de version"
set -euo pipefail
cd "$(dirname "$0")/.."
repo=masktell/Dixit
version=v$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' android/app/build.gradle.kts)
[ -z "$(git status --porcelain)" ] || { echo "Des changements ne sont pas enregistrés." >&2; exit 1; }
git fetch -q origin
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "Le code n'est pas celui de main sur GitHub." >&2; exit 1; }
if gh release view "$version" -R "$repo" >/dev/null 2>&1; then
  echo "$version est déjà publiée : augmenter versionCode et versionName." >&2; exit 1
fi

git submodule update --init
(cd android && ./gradlew :core:test :app:testDebugUnitTest :app:assembleRelease --console=plain -q)

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp android/app/build/outputs/apk/release/app-release.apk "$work/dixit.apk"
unzip -q "$work/dixit.apk" -d "$work/content"
# Ni dossier personnel, ni adresse, ni clé dans ce qui est publié.
user=$(basename "$HOME")
{ printf '%s\n' "Users/$user" "Users\\$user"; git config user.email; } > "$work/forbidden"
if grep -raqiF -f "$work/forbidden" "$work/content" docs || grep -raqE 'sk_[0-9a-f]{40,}' "$work/content" docs; then
  echo "PUBLICATION BLOQUÉE : une donnée personnelle est dans les fichiers." >&2; exit 1
fi
gh release create "$version" "$work/dixit.apk" -R "$repo" --target "$(git rev-parse HEAD)" \
  --title "Version ${version#v}" --notes "${1:-Nouvelle version.}"

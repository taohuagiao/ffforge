#!/usr/bin/env bash
set -euo pipefail

variant="$1"
target="$2"
bundle_dir="${3:-src-tauri/target/release/bundle}"
version=$(node -p "require('./src-tauri/tauri.conf.json').version")
prefix="FFForge-${version}-${variant}-${target}"

mkdir -p artifacts
while IFS= read -r -d '' f; do
  case "$f" in
    *.deb) ext=".deb" ;;
    *.rpm) ext=".rpm" ;;
    *.AppImage) ext=".AppImage" ;;
    *.AppImage.tar.gz) ext=".AppImage.tar.gz" ;;
    *.msi) ext=".msi" ;;
    *.exe) ext="-setup.exe" ;;
    *.dmg) ext=".dmg" ;;
    *.app.tar.gz) ext=".app.tar.gz" ;;
    *.sig)
      base="${f%.sig}"
      case "$base" in
        *.deb) ext=".deb.sig" ;;
        *.rpm) ext=".rpm.sig" ;;
        *.AppImage) ext=".AppImage.sig" ;;
        *.AppImage.tar.gz) ext=".AppImage.tar.gz.sig" ;;
        *.msi) ext=".msi.sig" ;;
        *.exe) ext="-setup.exe.sig" ;;
        *.app.tar.gz) ext=".app.tar.gz.sig" ;;
        *) continue ;;
      esac ;;
    *) continue ;;
  esac
  cp "$f" "artifacts/${prefix}${ext}"
done < <(
  find "$bundle_dir" -type f -name 'FFForge*' \
    \( -name '*.deb' -o -name '*.rpm' -o -name '*.AppImage' \
       -o -name '*.AppImage.tar.gz' -o -name '*.msi' -o -name '*.exe' \
       -o -name '*.dmg' -o -name '*.app.tar.gz' -o -name '*.sig' \) \
    -print0
)
ls -lh artifacts

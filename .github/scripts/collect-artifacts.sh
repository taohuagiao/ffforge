#!/usr/bin/env bash
set -euo pipefail

variant="$1"
target="$2"
version=$(node -p "require('./src-tauri/tauri.conf.json').version")
prefix="FFForge-${version}-${variant}-${target}"

mkdir -p artifacts
while IFS= read -r -d '' f; do
  case "$f" in
    *.deb) ext=".deb" ;;
    *.rpm) ext=".rpm" ;;
    *.AppImage) ext=".AppImage" ;;
    *.msi) ext=".msi" ;;
    *.exe) ext="-setup.exe" ;;
    *.dmg) ext=".dmg" ;;
    *) continue ;;
  esac
  cp "$f" "artifacts/${prefix}${ext}"
done < <(
  find src-tauri/target/release/bundle -type f \
    \( -name '*.deb' -o -name '*.rpm' -o -name '*.AppImage' \
       -o -name '*.msi' -o -name '*.exe' -o -name '*.dmg' \) -print0
)
ls -lh artifacts

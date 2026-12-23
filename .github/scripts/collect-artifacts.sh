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
    *.msi) ext=".msi" ;;
    *.exe) ext="-setup.exe" ;;
    *.dmg) ext=".dmg" ;;
    *) continue ;;
  esac
  cp "$f" "artifacts/${prefix}${ext}"
done < <(
  find "$bundle_dir" -type f -name 'FFForge*' \
    \( -name '*.deb' -o -name '*.rpm' -o -name '*.AppImage' \
       -o -name '*.msi' -o -name '*.exe' -o -name '*.dmg' \) -print0
)
ls -lh artifacts

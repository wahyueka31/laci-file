#!/usr/bin/env bash
# Fetch binary assets that are not stored as text in this repository:
# - Carlito fonts (SIL OFL 1.1) from the google/fonts repository
# - Launcher icon PNGs, regenerated locally by make_icon.py (needs Pillow)
set -euo pipefail
cd "$(dirname "$0")"

mkdir -p assets/fonts
BASE="https://raw.githubusercontent.com/google/fonts/main/ofl/carlito"
for f in Carlito-Regular.ttf Carlito-Bold.ttf Carlito-Italic.ttf Carlito-BoldItalic.ttf; do
    if [ ! -s "assets/fonts/$f" ]; then
        echo "Downloading $f"
        curl -L --fail -o "assets/fonts/$f" "$BASE/$f"
    fi
done
if [ ! -s assets/fonts/Carlito-OFL.txt ]; then
    curl -L --fail -o assets/fonts/Carlito-OFL.txt "$BASE/OFL.txt"
fi

python3 make_icon.py
echo "Assets ready."

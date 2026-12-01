#!/bin/sh
# Genera docs/og-image.png (1200×630) a partir de scripts/og-image.html con
# Chrome sin ventana. Es la imagen que muestran WhatsApp, Facebook y LinkedIn
# al compartir el enlace de la web.
set -eu
cd "$(dirname "$0")/.."
CHROME="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
OUT="docs/og-image.png"
"$CHROME" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
  --window-size=1200,630 --screenshot="$PWD/$OUT" "file://$PWD/scripts/og-image.html" >/dev/null 2>&1
# WhatsApp no muestra imágenes de más de ~300 KB: se reduce la paleta si hace falta.
python3 -I - "$OUT" <<'PY'
import os, sys
from PIL import Image
path = sys.argv[1]
img = Image.open(path).convert("RGB")
assert img.size == (1200, 630), img.size
img.save(path, optimize=True)
if os.path.getsize(path) > 280_000:
    img.quantize(colors=256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG).save(path, optimize=True)
print(f"{path}: {img.size[0]}x{img.size[1]}, {os.path.getsize(path) // 1024} KB")
PY

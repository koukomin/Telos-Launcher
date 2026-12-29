#!/usr/bin/env python3
"""Generate telos.ico (Windows), telos.png (Linux/UI), and telos.icns (macOS) from assets/icons/Telos.png."""
import sys
from pathlib import Path
from PIL import Image


def main() -> int:
    if len(sys.argv) != 3:
        print("Usage: make_icons.py <input.png> <output_dir>", file=sys.stderr)
        return 1

    src = Path(sys.argv[1])
    out_dir = Path(sys.argv[2])
    if not src.exists():
        print(f"Error: source icon not found: {src}", file=sys.stderr)
        return 2

    out_dir.mkdir(parents=True, exist_ok=True)
    img = Image.open(src).convert("RGBA")

    # 1. Windows multi-res ICO
    ico_path = out_dir / "telos.ico"
    img.save(ico_path, format="ICO", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    # 2. Linux / Avalonia 256px PNG
    png_path = out_dir / "telos.png"
    img.resize((256, 256), Image.Resampling.LANCZOS).save(png_path, format="PNG")

    # 3. macOS ICNS (best-effort; Pillow supports writing ICNS on all OSes)
    icns_path = out_dir / "telos.icns"
    try:
        img.resize((512, 512), Image.Resampling.LANCZOS).save(icns_path, format="ICNS")
    except Exception as exc:
        print(f"Warning: could not generate ICNS ({exc}); skipping.")

    print(f"Generated icons in {out_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

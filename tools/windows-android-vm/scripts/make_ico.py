#!/usr/bin/env python3
"""Convert assets/icons/Telos.png into a multi-resolution Windows telos.ico."""
import sys
from pathlib import Path
from PIL import Image


def main() -> int:
    if len(sys.argv) != 3:
        print("Usage: make_ico.py <input.png> <output.ico>", file=sys.stderr)
        return 1

    src = Path(sys.argv[1])
    dst = Path(sys.argv[2])
    if not src.exists():
        print(f"Error: source icon not found: {src}", file=sys.stderr)
        return 2

    img = Image.open(src).convert("RGBA")
    dst.parent.mkdir(parents=True, exist_ok=True)
    sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    img.save(dst, format="ICO", sizes=sizes)
    print(f"Generated {dst} ({dst.stat().st_size} bytes) from {src}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

#!/usr/bin/env python3
"""Hitung karakter judul/deskripsi listing terhadap batas Play Store.

Membaca store/listing-id.md dan store/listing-en.md, mengambil teks di
bawah heading Judul/Title, Deskripsi singkat/Short description, dan
Deskripsi lengkap/Full description sampai heading berikutnya.
Keluar nonzero bila ada yang melewati batas.
"""
import re
import sys
from pathlib import Path

LIMITS = {"title": 30, "short": 80, "full": 4000}
HEADINGS = {
    "title": ("Judul", "Title"),
    "short": ("Deskripsi singkat", "Short description"),
    "full": ("Deskripsi lengkap", "Full description"),
}


def sections(text: str) -> dict[str, str]:
    parts = re.split(r"^## ", text, flags=re.MULTILINE)[1:]
    out = {}
    for part in parts:
        heading, _, body = part.partition("\n")
        for key, names in HEADINGS.items():
            if any(heading.startswith(n) for n in names):
                out[key] = body.strip()
    return out


def main() -> int:
    store = Path(__file__).resolve().parent
    failed = False
    for name in ("listing-id.md", "listing-en.md"):
        found = sections((store / name).read_text(encoding="utf-8"))
        for key, limit in LIMITS.items():
            text = found.get(key, "")
            count = len(text)
            status = "OK" if 0 < count <= limit else "LEWAT BATAS"
            if status != "OK":
                failed = True
            print(f"{name} {key}: {count}/{limit} {status}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())

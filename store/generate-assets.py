#!/usr/bin/env python3
"""Generate aset grafis Play Store Shuuchuu secara programatis.

Desain: cap hanko lingkaran Torii Vermilion (#E34224) berisi kanji
集中 krem di atas latar Sumi (#12100E) — token persis design system
aplikasi. Font Latin memakai Plus Jakarta Sans yang dibundel repo;
kanji memakai Noto Serif CJK JP Bold dari sistem (index 0 TTC).
Jalankan: python3 store/generate-assets.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "store" / "assets"
PJS_BOLD = ROOT / "app/src/main/res/font/plus_jakarta_sans_bold.ttf"
PJS_MEDIUM = ROOT / "app/src/main/res/font/plus_jakarta_sans_medium.ttf"
CJK_SERIF_BOLD = "/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc"

SUMI = (0x12, 0x10, 0x0E)
VERMILION = (0xE3, 0x42, 0x24)
CREAM = (0xFA, 0xF7, 0xF2)
KIN = (0xE8, 0xB2, 0x4C)
TAKE = (0x6B, 0xC4, 0x96)
AI = (0x8E, 0xB0, 0xCC)
MUTED = (0xC9, 0xBE, 0xB2)

SS = 4  # supersampling untuk tepi halus


def kanji_font(size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(CJK_SERIF_BOLD, size, index=0)


def draw_hanko(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float) -> None:
    """Lingkaran vermilion + kanji 集中 vertikal krem di tengah."""
    draw.ellipse([cx - r, cy - r, cx + r, cy + r], fill=VERMILION)
    # Cincin tipis krem di dalam tepi cap, khas hanko.
    inset = r * 0.055
    draw.ellipse(
        [cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset],
        outline=CREAM,
        width=max(2, int(r * 0.02)),
    )
    size = int(r * 0.78)
    font = kanji_font(size)
    # Dua kanji bertumpuk vertikal, dipusatkan dari bbox nyata glyph.
    chars = "集中"
    boxes = [draw.textbbox((0, 0), ch, font=font) for ch in chars]
    heights = [b[3] - b[1] for b in boxes]
    gap = r * 0.06
    total_h = sum(heights) + gap
    y = cy - total_h / 2
    for ch, box, h in zip(chars, boxes, heights):
        w = box[2] - box[0]
        draw.text((cx - w / 2 - box[0], y - box[1]), ch, font=font, fill=CREAM)
        y += h + gap


def make_icon() -> None:
    size = 512 * SS
    img = Image.new("RGB", (size, size), SUMI)
    draw = ImageDraw.Draw(img)
    draw_hanko(draw, size / 2, size / 2, size * 0.40)
    img = img.resize((512, 512), Image.LANCZOS)
    img.save(OUT / "icon-512.png")


def make_feature_graphic() -> None:
    w, h = 1024 * SS, 500 * SS
    img = Image.new("RGB", (w, h), SUMI)
    draw = ImageDraw.Draw(img)

    # Hanko di kiri.
    draw_hanko(draw, 250 * SS, 250 * SS, 175 * SS)

    # Teks kanan.
    x = 480 * SS
    title_font = ImageFont.truetype(str(PJS_BOLD), 92 * SS)
    draw.text((x, 118 * SS), "Shuuchuu", font=title_font, fill=CREAM)
    sub_font = ImageFont.truetype(str(PJS_MEDIUM), 28 * SS)
    draw.text(
        (x + 4 * SS, 228 * SS),
        "Fokus · Jeda Offline · Hadiah · Transisi",
        font=sub_font,
        fill=MUTED,
    )

    # Diagram siklus 4 titik berwarna fase, dihubungkan garis.
    phases = [("Belajar", VERMILION), ("No HP", TAKE), ("Hadiah", KIN), ("Transisi", AI)]
    cy = 345 * SS
    xs = [x + 26 * SS + i * 128 * SS for i in range(4)]
    draw.line([xs[0], cy, xs[-1], cy], fill=(0x4A, 0x42, 0x3A), width=3 * SS)
    label_font = ImageFont.truetype(str(PJS_MEDIUM), 24 * SS)
    for px, (label, color) in zip(xs, phases):
        r = 17 * SS
        draw.ellipse([px - r, cy - r, px + r, cy + r], fill=color)
        box = draw.textbbox((0, 0), label, font=label_font)
        draw.text(
            (px - (box[2] - box[0]) / 2 - box[0], cy + 30 * SS),
            label,
            font=label_font,
            fill=MUTED,
        )

    img = img.resize((1024, 500), Image.LANCZOS)
    img.save(OUT / "feature-graphic-1024x500.png")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    make_icon()
    make_feature_graphic()
    print("OK:", OUT / "icon-512.png", OUT / "feature-graphic-1024x500.png")

#!/usr/bin/env python3
"""Generate Laci File launcher icons (folder motif) at all densities."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent
ACCENT = (37, 99, 235, 255)
FOLDER = (247, 198, 92, 255)
FOLDER_DARK = (242, 179, 61, 255)


def draw_folder(d, size, inset):
    w = h = size
    x0, x1 = inset, w - inset
    tab_y0, tab_y1 = h * 0.30, h * 0.42
    body_y0, body_y1 = h * 0.38, h * 0.76
    r = size * 0.05
    # tab
    d.rounded_rectangle([x0, tab_y0, x0 + (x1 - x0) * 0.48, tab_y1 + r],
                        radius=r, fill=FOLDER_DARK)
    # body
    d.rounded_rectangle([x0, body_y0, x1, body_y1], radius=r * 1.4, fill=FOLDER)
    # drawer line + handle (laci = drawer)
    mid = (body_y0 + body_y1) / 2
    d.line([x0 + size * 0.06, mid, x1 - size * 0.06, mid],
           fill=FOLDER_DARK, width=max(2, int(size * 0.018)))
    hw = size * 0.16
    d.rounded_rectangle([w / 2 - hw / 2, mid + size * 0.055,
                         w / 2 + hw / 2, mid + size * 0.095],
                        radius=size * 0.02, fill=(255, 255, 255, 255))


def main():
    # full icon (accent background + folder)
    base = Image.new("RGBA", (512, 512), ACCENT)
    draw_folder(ImageDraw.Draw(base), 512, 84)
    # adaptive foreground (transparent, folder inside safe zone)
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    draw_folder(ImageDraw.Draw(fg), 432, 78)

    for folder, size in (("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                         ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                         ("mipmap-xxxhdpi", 192)):
        p = ROOT / "res" / folder
        p.mkdir(parents=True, exist_ok=True)
        base.resize((size, size), Image.LANCZOS).save(p / "ic_launcher.png")
        fg_size = int(size * 432 / 192)
        fg.resize((fg_size, fg_size), Image.LANCZOS).save(p / "ic_launcher_foreground.png")
    print("icons written")


if __name__ == "__main__":
    main()

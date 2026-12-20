"""Stamp an 'SVE' badge onto Nuvio brand images (in place). Usage: brand_sve.py <mode> <files...>
mode: wordmark | banner | icon"""
import sys
from PIL import Image, ImageDraw, ImageFont

import os
FONT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "Inter-ExtraBold.otf")
GRAD = ((124, 58, 237), (236, 72, 153))  # violet -> pink, fits Nuvio's purple


def pill(text, height):
    font = ImageFont.truetype(FONT, int(height * 0.62))
    l, t, r, b = font.getbbox(text)
    w = int((r - l) + height * 0.9)
    s = 4  # supersample for smooth edges
    W, H = w * s, height * s
    grad = Image.new("RGBA", (W, H))
    gd = ImageDraw.Draw(grad)
    for x in range(W):
        f = x / max(1, W - 1)
        c = tuple(int(GRAD[0][i] + (GRAD[1][i] - GRAD[0][i]) * f) for i in range(3))
        gd.line([(x, 0), (x, H)], fill=c + (255,))
    mask = Image.new("L", (W, H), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, H - 1], radius=H // 2, fill=255)
    badge = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    badge.paste(grad, (0, 0), mask)
    bf = ImageFont.truetype(FONT, int(height * 0.62) * s)
    bl, bt, br, bb = bf.getbbox(text)
    ImageDraw.Draw(badge).text(((W - (br - bl)) / 2 - bl, (H - (bb - bt)) / 2 - bt), text, font=bf, fill="white")
    return badge.resize((w, height), Image.LANCZOS)


def stamp(path, mode):
    im = Image.open(path)
    orig_mode = im.mode
    im = im.convert("RGBA")
    W, H = im.size
    if mode == "wordmark":
        # badge to the right of the wordmark, top-aligned like a superscript tag
        h = int(H * 0.34)
        b = pill("SVE", h)
        canvas = Image.new("RGBA", (W + b.width + int(h * 0.35), H), (0, 0, 0, 0))
        canvas.paste(im, (0, 0))
        canvas.alpha_composite(b, (W + int(h * 0.25), int(H * 0.08)))
        im = canvas
    elif mode == "banner":
        h = int(H * 0.16)
        b = pill("SVE", h)
        im.alpha_composite(b, (W - b.width - int(H * 0.06), H - h - int(H * 0.06)))
    elif mode == "icon":
        h = int(H * 0.21)
        b = pill("SVE", h)
        im.alpha_composite(b, ((W - b.width) // 2, H - h - int(H * 0.04)))
    if path.lower().endswith((".jpg", ".jpeg")) or orig_mode == "RGB":
        im = im.convert("RGB")
    im.save(path)


if __name__ == "__main__":
    mode = sys.argv[1]
    for p in sys.argv[2:]:
        stamp(p, mode)
        print("stamped", p)

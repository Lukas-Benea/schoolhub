#!/usr/bin/env python3
"""Erzeugt die App-Icons (PNG) für die PWA – ohne Zusatzbibliotheken.

Motiv: ein Kästchen aus dem Heftraster (3 × 3), unten rechts ein ausgefülltes Feld.
  python3 scripts/generate-icons.py
"""
import os
import struct
import zlib

OUT = os.path.join(os.path.dirname(__file__), "..", "frontend", "public", "icons")
BLUE = (47, 69, 224)
SS = 4  # Supersampling für weiche Kanten


def png(path, w, h, pixels):
    raw = b"".join(b"\x00" + bytes(pixels[y * w * 4:(y + 1) * w * 4]) for y in range(h))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n")
        f.write(chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)))
        f.write(chunk(b"IDAT", zlib.compress(raw, 9)))
        f.write(chunk(b"IEND", b""))


def sample(u, v, mode):
    """Farbe (r, g, b, a) an Position u, v ∈ [0, 1]."""
    # Hintergrund
    if mode == "badge":
        bg = (0, 0, 0, 0)
    elif mode == "maskable":
        bg = BLUE + (255,)
    else:  # abgerundetes Quadrat
        r = 0.22
        dx = max(r - u, 0, u - (1 - r))
        dy = max(r - v, 0, v - (1 - r))
        bg = BLUE + (255,) if dx * dx + dy * dy <= r * r else (0, 0, 0, 0)

    # Raster im sicheren Bereich (für maskable kleiner)
    lo, hi = (0.27, 0.73) if mode == "maskable" else (0.2, 0.8)
    if mode == "badge":
        lo, hi = 0.12, 0.88
    step = (hi - lo) / 3
    lw = 0.035 if mode != "badge" else 0.06
    white_alpha = 255 if mode == "badge" else 110

    # ausgefülltes Feld unten rechts
    inset = lw * 0.6
    if lo + 2 * step + inset <= u <= hi - inset and lo + 2 * step + inset <= v <= hi - inset:
        return (255, 255, 255, 255)
    if lo - lw / 2 <= u <= hi + lw / 2 and lo - lw / 2 <= v <= hi + lw / 2:
        for k in range(4):
            line = lo + k * step
            if abs(u - line) <= lw / 2 or abs(v - line) <= lw / 2:
                if mode == "badge":
                    return (255, 255, 255, white_alpha)
                a = white_alpha / 255
                return (round(bg[0] * (1 - a) + 255 * a), round(bg[1] * (1 - a) + 255 * a),
                        round(bg[2] * (1 - a) + 255 * a), bg[3])
    return bg


def render(size, mode):
    px = []
    for y in range(size):
        for x in range(size):
            acc = [0, 0, 0, 0]
            for sy in range(SS):
                for sx in range(SS):
                    c = sample((x + (sx + 0.5) / SS) / size, (y + (sy + 0.5) / SS) / size, mode)
                    a = c[3]
                    acc[0] += c[0] * a
                    acc[1] += c[1] * a
                    acc[2] += c[2] * a
                    acc[3] += a
            n = SS * SS
            alpha = acc[3] / n
            if acc[3] == 0:
                px += [0, 0, 0, 0]
            else:
                px += [round(acc[0] / acc[3]), round(acc[1] / acc[3]), round(acc[2] / acc[3]), round(alpha)]
    return px


def main():
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT):
        if f.endswith(".png"):
            os.remove(os.path.join(OUT, f))
    for s in (72, 96, 128, 144, 152, 192, 384, 512):
        png(os.path.join(OUT, f"icon-{s}x{s}.png"), s, s, render(s, "any"))
    png(os.path.join(OUT, "maskable-512x512.png"), 512, 512, render(512, "maskable"))
    png(os.path.join(OUT, "maskable-192x192.png"), 192, 192, render(192, "maskable"))
    png(os.path.join(OUT, "apple-touch-icon.png"), 180, 180, render(180, "maskable"))
    png(os.path.join(OUT, "badge-96x96.png"), 96, 96, render(96, "badge"))
    print("Icons erzeugt in", os.path.abspath(OUT))


if __name__ == "__main__":
    main()

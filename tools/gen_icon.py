#!/usr/bin/env python3
"""Generate launcher icons: orange rounded square with white bitcoin B."""
import zlib, struct, os

S = 192  # master size

def make_canvas():
    return [[(0, 0, 0, 0) for _ in range(S)] for _ in range(S)]

def px(canvas, x, y, color):
    if 0 <= x < S and 0 <= y < S:
        canvas[y][x] = color

def fill_rect(canvas, x0, y0, x1, y1, color):
    for y in range(int(y0), int(y1)):
        for x in range(int(x0), int(x1)):
            px(canvas, x, y, color)

def fill_disc(canvas, cx, cy, r, color, xmin=None):
    r2 = r * r
    for y in range(int(cy - r), int(cy + r) + 1):
        for x in range(int(cx - r), int(cx + r) + 1):
            if xmin is not None and x < xmin:
                continue
            if (x - cx) ** 2 + (y - cy) ** 2 <= r2:
                px(canvas, x, y, color)

def fill_round_rect(canvas, x0, y0, x1, y1, r, color):
    for y in range(int(y0), int(y1)):
        for x in range(int(x0), int(x1)):
            dx = 0
            if x < x0 + r:
                dx = x0 + r - x
            elif x >= x1 - r:
                dx = x - (x1 - r - 1)
            dy = 0
            if y < y0 + r:
                dy = y0 + r - y
            elif y >= y1 - r:
                dy = y - (y1 - r - 1)
            if dx * dx + dy * dy <= r * r:
                px(canvas, x, y, color)

ORANGE = (247, 147, 26, 255)
WHITE = (255, 255, 255, 255)

def build():
    c = make_canvas()
    fill_round_rect(c, 0, 0, S, S, 42, ORANGE)
    # stem
    fill_rect(c, 62, 56, 82, 136, WHITE)
    # upper bowl (D shape)
    fill_rect(c, 78, 56, 106, 96, WHITE)
    fill_disc(c, 106, 76, 20, WHITE, xmin=106)
    # lower bowl
    fill_rect(c, 78, 96, 106, 136, WHITE)
    fill_disc(c, 106, 116, 20, WHITE, xmin=106)
    # counters (holes) punched back to orange
    fill_rect(c, 90, 68, 106, 84, ORANGE)
    fill_disc(c, 106, 76, 9, ORANGE, xmin=106)
    fill_rect(c, 90, 108, 106, 124, ORANGE)
    fill_disc(c, 106, 116, 9, ORANGE, xmin=106)
    # ticks top
    fill_rect(c, 70, 42, 82, 60, WHITE)
    fill_rect(c, 96, 42, 108, 60, WHITE)
    # ticks bottom
    fill_rect(c, 70, 132, 82, 150, WHITE)
    fill_rect(c, 96, 132, 108, 150, WHITE)
    return c

def downscale(c, factor):
    if factor == 1:
        return c
    n = S // factor
    out = []
    for y in range(n):
        row = []
        for x in range(n):
            row.append(c[y * factor][x * factor])
        out.append(row)
    return out

def write_png(path, grid):
    h = len(grid)
    w = len(grid[0])
    raw = b''
    for row in grid:
        raw += b'\x00'
        for (r, g, b, a) in row:
            raw += bytes((r, g, b, a))
    def chunk(tag, data):
        return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)
    png = b'\x89PNG\r\n\x1a\n'
    png += chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
    png += chunk(b'IDAT', zlib.compress(raw, 9))
    png += chunk(b'IEND', b'')
    with open(path, 'wb') as f:
        f.write(png)

if __name__ == '__main__':
    master = build()
    densities = {'mdpi': 1, 'hdpi': 2, 'xhdpi': 3, 'xxhdpi': 4, 'xxxhdpi': 6}
    # master is 192 -> mdpi 48 (factor 4), hdpi 72 (not integer factor) ... use per-density render
    sizes = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
    for name, size in sizes.items():
        d = os.path.join('/workspace/btcsim/app/res', 'mipmap-' + name)
        os.makedirs(d, exist_ok=True)
        if size == S:
            grid = master
        else:
            f = S // size
            grid = downscale(master, f)
            # if not exact factor, nearest neighbour sample
            if len(grid) != size:
                grid = [[master[min(S - 1, int(y * S / size))][min(S - 1, int(x * S / size))]
                         for x in range(size)] for y in range(size)]
        write_png(os.path.join(d, 'ic_launcher.png'), grid)
        print('wrote', d, size)
    write_png('/workspace/btcsim/icon_preview.png', master)
    print('preview written')

import random, math, sys
random.seed(7)
W, H = 1440, 340
out = []
def a(s): out.append(s)

a(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" preserveAspectRatio="xMidYMax slice" role="img">')
a('''<style>
.sky0{stop-color:#e9f4ec;stop-opacity:0}.sky1{stop-color:#dcefe3}
.sun{fill:#fdf3cf}
.far{fill:#cfe4d7}.mid{fill:#b2d3bf}.win{fill:#fff6c8;opacity:0}
.leafA{fill:#8cc7a2}.leafB{fill:#5aa97a}.leafC{fill:#38905e}.leafD{fill:#23774a}
.ground{fill:#1f6b43}.pole{stroke:#9cc8ae;stroke-width:2.5;stroke-linecap:round}.blade{fill:#9cc8ae}.haze{fill:#eef6f1;opacity:.55}
@media (prefers-color-scheme: dark){
.sky0{stop-color:#000}.sky1{stop-color:#07150e}
.sun{fill:#e9e6d6;opacity:.85}
.far{fill:#16231c}.mid{fill:#1c2e24}.win{opacity:.6;fill:#f2d77e}
.leafA{fill:#1d4231}.leafB{fill:#17402b}.leafC{fill:#113524}.leafD{fill:#0c2a1b}
.ground{fill:#0a2016}.pole{stroke:#33483d}.blade{fill:#33483d}.haze{fill:#000;opacity:.35}
}
</style>''')
a('<defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" class="sky0"/><stop offset="1" class="sky1"/></linearGradient></defs>')
a(f'<rect width="{W}" height="{H}" fill="url(#g)"/>')
# 太阳/月亮

def buildings(cls, y0, hmin, hmax, wmin, wmax, windows):
    x = -10
    rects = []; wins = []
    while x < W:
        w = random.randint(wmin, wmax); h = random.randint(hmin, hmax)
        rects.append(f'<rect x="{x}" y="{y0-h}" width="{w}" height="{h+60}" rx="2"/>')
        if windows:
            for wy in range(y0 - h + 10, y0 - 10, 14):
                for wx in range(x + 6, x + w - 8, 10):
                    if random.random() < .22: wins.append(f'<rect x="{wx}" y="{wy}" width="4" height="6"/>')
        x += w + random.randint(2, 10)
    a(f'<g class="{cls}">' + ''.join(rects) + '</g>')
    if wins: a('<g class="win">' + ''.join(wins) + '</g>')

buildings('far', 250, 60, 150, 28, 60, False)
a(f'<rect class="haze" x="0" y="0" width="{W}" height="{H}"/>')
buildings('mid', 268, 40, 110, 34, 70, True)

# 两栋“绿植高楼”：楼身 + 每层阳台细密的绿植
for bx, bw, bh in [(318, 46, 196), (1010, 40, 170)]:
    top = 270 - bh
    a(f'<rect class="mid" x="{bx}" y="{top}" width="{bw}" height="{bh+60}" rx="3"/>')
    b1 = []; b2 = []
    for i, fy in enumerate(range(top + 8, 262, 11)):
        off = 0 if i % 2 else 5
        for cx in range(bx + off - 2, bx + bw + 3, 10):
            (b1 if random.random() < .55 else b2).append(f'<circle cx="{cx + random.uniform(-1.5,1.5):.1f}" cy="{fy + random.uniform(-1,1):.1f}" r="{random.uniform(3.2,4.6):.1f}"/>')
    a('<g class="leafB">' + ''.join(b1) + '</g><g class="leafC">' + ''.join(b2) + '</g>')
    a(f'<g class="leafC"><ellipse cx="{bx+bw/2}" cy="{top-3}" rx="{bw/2+4}" ry="7"/></g>')

# 风机
def turbine(x, base, h, ang):
    a(f'<line class="pole" x1="{x}" y1="{base}" x2="{x}" y2="{base-h}"/>')
    bl = []
    for k in range(3):
        t = math.radians(ang + k * 120)
        L = h * .42
        ex, ey = x + L * math.cos(t), base - h + L * math.sin(t)
        nx, ny = -math.sin(t) * 3, math.cos(t) * 3
        bl.append(f'<path d="M{x:.1f},{base-h:.1f} L{x+nx:.1f},{base-h+ny:.1f} L{ex:.1f},{ey:.1f} Z"/>')
    a('<g class="blade">' + ''.join(bl) + f'<circle cx="{x}" cy="{base-h}" r="3.5"/></g>')
turbine(640, 262, 120, -80); turbine(700, 262, 92, -20); turbine(1250, 262, 104, -55)

# 森林：三层树冠
def canopy(cls, base, rmin, rmax, step, jitter):
    c = []
    x = -20
    while x < W + 30:
        r = random.randint(rmin, rmax)
        c.append(f'<circle cx="{x}" cy="{base - r*.6 + random.randint(-jitter, jitter):.0f}" r="{r}"/>')
        if random.random() < .35:  # 尖顶树
            hh = r * 2.4
            c.append(f'<path d="M{x+r*.9:.0f},{base-hh:.0f} L{x+r*1.6:.0f},{base} L{x+r*.2:.0f},{base} Z"/>')
        x += step + random.randint(0, step // 2)
    a(f'<g class="{cls}">' + ''.join(c) + f'<rect x="0" y="{base-4}" width="{W}" height="{H}"/></g>')

canopy('leafA', 282, 16, 30, 26, 6)
canopy('leafC', 304, 14, 26, 24, 5)
canopy('leafD', 324, 12, 22, 22, 4)
a(f'<rect class="ground" x="0" y="{H-12}" width="{W}" height="12"/>')
a('</svg>')
open(sys.argv[1], 'w').write('\n'.join(out))

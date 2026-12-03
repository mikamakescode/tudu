"""Draw the vines, roses and plants for the Witchy look as SVG files.

Run from the frontend folder:  python3 scripts/vines.py
Writes src/assets/witchy/{bottom,left,right}.svg. Change SEED for a different growth.
"""

import math
import random
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / 'src' / 'assets' / 'witchy'

DEFS = """<defs>
  <linearGradient id="leaf" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#5f7d4f"/><stop offset="1" stop-color="#1f3324"/>
  </linearGradient>
  <linearGradient id="leaf2" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#4d6b55"/><stop offset="1" stop-color="#18291f"/>
  </linearGradient>
  <radialGradient id="rose" cx="45%" cy="40%" r="65%">
    <stop offset="0" stop-color="#d0405f"/><stop offset="0.55" stop-color="#8e1d3b"/><stop offset="1" stop-color="#4a0b22"/>
  </radialGradient>
  <radialGradient id="rose2" cx="45%" cy="40%" r="65%">
    <stop offset="0" stop-color="#b65ac9"/><stop offset="0.6" stop-color="#6c2a86"/><stop offset="1" stop-color="#34114a"/>
  </radialGradient>
  <filter id="soft" x="-20%" y="-20%" width="140%" height="140%">
    <feDropShadow dx="0" dy="2" stdDeviation="2.2" flood-color="#0b0412" flood-opacity="0.7"/>
  </filter>
</defs>"""


def smooth(points):
    """Catmull-Rom spline through points, as an SVG path."""
    d = f'M{points[0][0]:.1f},{points[0][1]:.1f}'
    for i in range(len(points) - 1):
        p0 = points[max(i - 1, 0)]
        p1, p2 = points[i], points[i + 1]
        p3 = points[min(i + 2, len(points) - 1)]
        c1 = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
        d += f' C{c1[0]:.1f},{c1[1]:.1f} {c2[0]:.1f},{c2[1]:.1f} {p2[0]:.1f},{p2[1]:.1f}'
    return d


def sample(points, step):
    """Points every `step` units along the polyline, with the direction there."""
    out, carry = [], 0.0
    for (x1, y1), (x2, y2) in zip(points, points[1:]):
        seg = math.hypot(x2 - x1, y2 - y1)
        ang = math.atan2(y2 - y1, x2 - x1)
        t = carry
        while t < seg:
            out.append((x1 + (x2 - x1) * t / seg, y1 + (y2 - y1) * t / seg, ang))
            t += step
        carry = t - seg
    return out


def leaf(x, y, ang, size, rnd):
    deg = math.degrees(ang)
    fill = rnd.choice(['url(#leaf)', 'url(#leaf2)'])
    w = size * 0.42
    return (
        f'<g transform="translate({x:.1f},{y:.1f}) rotate({deg:.1f})">'
        f'<path d="M0,0 C{size*0.3:.1f},{-w:.1f} {size*0.75:.1f},{-w:.1f} {size:.1f},0 '
        f'C{size*0.75:.1f},{w:.1f} {size*0.3:.1f},{w:.1f} 0,0Z" fill="{fill}"/>'
        f'<path d="M0,0 L{size*0.9:.1f},0" stroke="#7d9a68" stroke-opacity="0.45" stroke-width="0.8" fill="none"/>'
        '</g>'
    )


def rose(x, y, r, rnd, purple=False):
    g = 'url(#rose2)' if purple else 'url(#rose)'
    edge = '#3a0819' if not purple else '#22092f'
    parts = [f'<g transform="translate({x:.1f},{y:.1f}) rotate({rnd.uniform(0, 360):.0f})" filter="url(#soft)">']
    # Outer and middle petals, then a tight swirl in the middle.
    for layer, (scale, off) in enumerate(((1.0, 0), (0.72, 36), (0.48, 12))):
        for i in range(5):
            a = i * 72 + off
            parts.append(
                f'<ellipse cx="0" cy="{-r*0.55*scale:.1f}" rx="{r*0.62*scale:.1f}" ry="{r*0.55*scale:.1f}" '
                f'transform="rotate({a})" fill="{g}" stroke="{edge}" stroke-width="{0.9 - layer*0.2:.1f}"/>'
            )
    # Inner swirl.
    for k, s in enumerate((0.72, 0.5, 0.3)):
        a = k * 40
        parts.append(
            f'<path d="M{-r*s:.1f},0 A{r*s:.1f},{r*s:.1f} 0 1,1 {r*s*0.6:.1f},{r*s*0.8:.1f}" '
            f'transform="rotate({a})" fill="none" stroke="{edge}" stroke-width="{1.2 - k*0.25:.2f}" stroke-opacity="0.8"/>'
        )
    parts.append(f'<circle r="{r*0.18:.1f}" fill="{edge}" fill-opacity="0.7"/>')
    parts.append('</g>')
    return ''.join(parts)


def bud(x, y, ang, size, rnd):
    deg = math.degrees(ang)
    return (
        f'<g transform="translate({x:.1f},{y:.1f}) rotate({deg:.1f})">'
        f'<path d="M0,0 L{size*0.7:.1f},0" stroke="#2c4630" stroke-width="1.6"/>'
        f'<ellipse cx="{size:.1f}" cy="0" rx="{size*0.38:.1f}" ry="{size*0.26:.1f}" fill="url(#rose)"/>'
        f'<path d="M{size*0.62:.1f},0 Q{size*0.85:.1f},{-size*0.35:.1f} {size*1.05:.1f},{-size*0.2:.1f} '
        f'M{size*0.62:.1f},0 Q{size*0.85:.1f},{size*0.35:.1f} {size*1.05:.1f},{size*0.2:.1f}" '
        f'stroke="#3f5f3e" stroke-width="1.4" fill="none"/>'
        '</g>'
    )


def tendril(x, y, ang, size, rnd):
    pts = []
    turns = rnd.uniform(1.2, 2)
    side = rnd.choice((-1, 1))
    for i in range(30):
        t = i / 29
        r = size * (1 - t * 0.85)
        a = ang + side * t * turns * 2 * math.pi
        pts.append((x + math.cos(ang) * size * t * 1.4 + math.cos(a) * r * 0.4 * t,
                    y + math.sin(ang) * size * t * 1.4 + math.sin(a) * r * 0.4 * t))
    return f'<path d="{smooth(pts)}" stroke="#4d6b45" stroke-width="1" fill="none" stroke-opacity="0.8"/>'


def thorn(x, y, ang, rnd):
    a = ang + rnd.choice((-1, 1)) * math.pi / 2
    tip = (x + math.cos(a) * 5, y + math.sin(a) * 5)
    b1 = (x + math.cos(ang) * 2.5, y + math.sin(ang) * 2.5)
    b2 = (x - math.cos(ang) * 2.5, y - math.sin(ang) * 2.5)
    return f'<path d="M{b1[0]:.1f},{b1[1]:.1f} L{tip[0]:.1f},{tip[1]:.1f} L{b2[0]:.1f},{b2[1]:.1f}Z" fill="#20331f"/>'


def flower(x, y, r, color):
    parts = [f'<g transform="translate({x:.1f},{y:.1f})">']
    for i in range(5):
        parts.append(f'<ellipse cx="0" cy="{-r*0.6:.1f}" rx="{r*0.38:.1f}" ry="{r*0.6:.1f}" transform="rotate({i*72})" fill="{color}"/>')
    parts.append(f'<circle r="{r*0.25:.1f}" fill="#e8c86a"/></g>')
    return ''.join(parts)


def vine(points, rnd, width, roses, density=1.0, purple_share=0.25):
    """A thorny stem through points, dressed with leaves, tendrils, buds and roses."""
    back, front, blooms = [], [], []
    d = smooth(points)
    back.append(f'<path d="{d}" stroke="#14210f" stroke-width="{width+2:.1f}" fill="none" stroke-linecap="round" opacity="0.6"/>')
    back.append(f'<path d="{d}" stroke="#2e4a2c" stroke-width="{width:.1f}" fill="none" stroke-linecap="round"/>')
    back.append(f'<path d="{d}" stroke="#6b8a55" stroke-width="{width*0.25:.1f}" fill="none" stroke-linecap="round" opacity="0.4"/>')
    for i, (x, y, ang) in enumerate(sample(points, 22 / density)):
        side = 1 if i % 2 else -1
        if rnd.random() < 0.8:
            front.append(leaf(x, y, ang + side * rnd.uniform(0.6, 1.2), rnd.uniform(20, 34), rnd))
        if rnd.random() < 0.8:
            front.append(leaf(x, y, ang - side * rnd.uniform(0.5, 1.1), rnd.uniform(16, 28), rnd))
        if rnd.random() < 0.18:
            front.append(tendril(x, y, ang - side * 1.0, rnd.uniform(14, 24), rnd))
        if rnd.random() < 0.35:
            back.append(thorn(x, y, ang, rnd))
        if rnd.random() < 0.08:
            front.append(bud(x, y, ang + side * 0.9, rnd.uniform(10, 15), rnd))
        if rnd.random() < 0.05:
            front.append(flower(x + rnd.uniform(-8, 8), y + rnd.uniform(-8, 8), rnd.uniform(4, 6), '#9c7bd4'))
    for (x, y), r in roses:
        blooms.append(rose(x, y, r, rnd, purple=rnd.random() < purple_share))
        for k in range(3):
            a = rnd.uniform(0, 2 * math.pi)
            blooms.insert(0, leaf(x, y, a, r * 1.5, rnd))
    return back, front, blooms


def wobble(points, amount, rnd):
    return [(x + rnd.uniform(-amount, amount), y + rnd.uniform(-amount, amount)) for x, y in points]


def write(name, w, h, layers, aspect):
    body = ''.join(''.join(layer) for layer in layers)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" preserveAspectRatio="{aspect}">'
        f'{DEFS}{body}</svg>'
    )
    (OUT / name).write_text(svg)
    print(name, len(svg) // 1024, 'KB')


def bottom(rnd):
    W, H = 2600, 230
    back, front, blooms = [], [], []
    # Grasses, ferns and stalks rising from the ground.
    grass = []
    for i in range(240):
        x = rnd.uniform(0, W)
        hgt = rnd.uniform(25, 90)
        lean = rnd.uniform(-25, 25)
        c = rnd.choice(['#22361f', '#2c4429', '#1a2a18', '#344f30'])
        grass.append(f'<path d="M{x-2.5:.1f},{H} Q{x+lean*0.3:.1f},{H-hgt*0.6:.1f} {x+lean:.1f},{H-hgt:.1f} Q{x+lean*0.3+1:.1f},{H-hgt*0.6:.1f} {x+2.5:.1f},{H}Z" fill="{c}"/>')
    # Tall stems with small night flowers.
    for i in range(26):
        x = rnd.uniform(40, W - 40)
        hgt = rnd.uniform(90, 175)
        lean = rnd.uniform(-30, 30)
        pts = [(x, H), (x + lean * 0.3, H - hgt * 0.5), (x + lean, H - hgt)]
        grass.append(f'<path d="{smooth(pts)}" stroke="#2c4429" stroke-width="1.6" fill="none"/>')
        for s in sample(pts, 26)[1:]:
            grass.append(leaf(s[0], s[1], s[2] + rnd.choice((-1, 1)) * 1.0, rnd.uniform(9, 14), rnd))
        color = rnd.choice(['#9c7bd4', '#c39be6', '#7c5bb0', '#d8c8f0'])
        for k in range(rnd.randint(2, 4)):
            grass.append(flower(x + lean + rnd.uniform(-7, 7), H - hgt + rnd.uniform(-6, 12), rnd.uniform(3.5, 6), color))
    # The main rose vine wandering along the bottom.
    pts = [(x, H - 48 + 26 * math.sin(x / 170) + 10 * math.sin(x / 53)) for x in range(-40, W + 60, 60)]
    roses = [((x, H - 48 + 26 * math.sin(x / 170) + 10 * math.sin(x / 53)), rnd.uniform(22, 30))
             for x in range(100, W, rnd.randint(190, 230))]
    b, f, bl = vine(wobble(pts, 3, rnd), rnd, 7, roses)
    # A thinner second vine.
    pts2 = [(x, H - 30 + 18 * math.sin(x / 120 + 2)) for x in range(-40, W + 60, 50)]
    b2, f2, bl2 = vine(wobble(pts2, 3, rnd), rnd, 4, [((x, H - 30 + 18 * math.sin(x / 120 + 2)), rnd.uniform(16, 22)) for x in range(220, W, 410)], density=0.9)
    write('bottom.svg', W, H, [b2, b, grass, f2, f, bl2, bl], 'xMidYMax slice')


def side(rnd, name, mirror):
    W, H = 170, 1200
    pts = []
    for i, y in enumerate(range(H + 40, 120, -60)):
        reach = (y - 120) / H  # thinner and closer to the edge as it climbs
        pts.append((22 + 32 * reach + 16 * math.sin(y / 95), y))
    roses = []
    for y in range(H - 120, 300, -170):
        x = 22 + 32 * ((y - 120) / H) + 16 * math.sin(y / 95)
        roses.append(((x + rnd.uniform(4, 18), y), rnd.uniform(20, 30)))
    b, f, bl = vine(wobble(pts, 3, rnd), rnd, 6.5, roses)
    # A second, thinner stem twisting around the first.
    pts3 = [(x + 14 * math.sin(y / 40), y) for x, y in pts if y > 260]
    b3, f3, bl3 = vine(wobble(pts3, 2, rnd), rnd, 3, [], density=0.8)
    b, f = b3 + b, f3 + f
    # A side shoot that curls away from the edge.
    start = H - 420
    shoot = [(30 + 20 * math.sin(start / 95), start), (70, start - 70), (95, start - 150), (82, start - 200)]
    b2, f2, bl2 = vine(shoot, rnd, 3.5, [((82, start - 205), 18)], density=0.9, purple_share=1)
    layers = [b2, b, f2, f, bl2, bl]
    if mirror:
        layers = [[f'<g transform="translate({W},0) scale(-1,1)">'] + sum(layers, []) + ['</g>']]
    write(name, W, H, layers, 'xMinYMax meet' if not mirror else 'xMaxYMax meet')


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    bottom(random.Random(7))
    side(random.Random(11), 'left.svg', mirror=False)
    side(random.Random(23), 'right.svg', mirror=True)


def stars(rnd):
    """A tile of faint stars for the night sky behind the page."""
    W = 420
    dots = []
    for i in range(70):
        x, y = rnd.uniform(0, W), rnd.uniform(0, W)
        r = rnd.choice((0.5, 0.6, 0.7, 0.9, 1.2))
        o = rnd.uniform(0.25, 0.8)
        dots.append(f'<circle cx="{x:.0f}" cy="{y:.0f}" r="{r}" fill="#efe2ff" opacity="{o:.2f}"/>')
    for i in range(3):
        x, y = rnd.uniform(20, W - 20), rnd.uniform(20, W - 20)
        dots.append(f'<path d="M{x},{y-5} L{x+1},{y-1} L{x+5},{y} L{x+1},{y+1} L{x},{y+5} L{x-1},{y+1} L{x-5},{y} L{x-1},{y-1}Z" fill="#f5ecff" opacity="0.7"/>')
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{W}">{"".join(dots)}</svg>'
    (OUT / 'stars.svg').write_text(svg)


stars(random.Random(3))

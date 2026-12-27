"""Draws the Hello Music logo and every picture that is made from it.

The logo is an M of two glass arches over blue, violet, pink and orange waves,
laid out on a 1024 x 1024 square. The chosen artwork is `logo.png`; this script
draws the same picture in layers, so that Android can cut its own icon shape
and the TV banner can carry the waves out to the sides.

    pip install numpy scipy pillow
    python branding/make_logo.py            # writes into the project
    python branding/make_logo.py --check    # only compares with logo.png

The icons of the extension and the desktop app are scaled from `logo.png` by
`web/extension/scripts/gen-icons.mjs` and `web/scripts/gen-desktop-icons.mjs`.
"""

import sys
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

ROOT = Path(__file__).resolve().parent.parent
BRANDING = ROOT / "branding"
SIZE = 1024

# The waves: rings around one point, from the outside in.
CENTRE = (120.0, 960.0)
RINGS = (
    (1050, 4000, "#FFB35A", "#FF7A3D"),
    (742, 1020, "#FF5C9C", "#F2307E"),
    (436, 712, "#8E55FF", "#5F28E6"),
    (-900, 406, "#35B8FF", "#1263F2"),
)

# The M: two arches that share the middle leg. Each is a tube of glass.
ARCHES = (387.0, 637.0)
SPRING = 430.0
RADIUS = 125.0
FOOT = 730.0
TUBE = 80.0

LIGHT = np.deg2rad(215)
FILL = LIGHT - np.pi


def rgb(h):
    return np.array([int(h[i : i + 2], 16) / 255 for i in (1, 3, 5)], np.float32)


def clamp(a):
    return np.clip(a, 0, 1)


def smooth(lo, hi, x):
    t = clamp((x - lo) / (hi - lo))
    return t * t * (3 - 2 * t)


class Scene:
    """A window onto the logo: `box` is left, top, right, bottom in logo units."""

    def __init__(self, box, scale):
        self.scale = scale
        left, top, right, bottom = box
        self.shape = (round((bottom - top) * scale), round((right - left) * scale))
        self.row, self.col = np.mgrid[0 : self.shape[0], 0 : self.shape[1]].astype(np.float32)
        self.x = (self.col + 0.5) / scale + left
        self.y = (self.row + 0.5) / scale + top
        self.t = self.y / SIZE

    def blur(self, a, sigma):
        s = sigma * self.scale
        if a.ndim == 3:
            return np.stack([self.blur(a[..., c], sigma) for c in range(3)], -1)
        if s < 8:
            return gaussian_filter(a, s)
        # Wide blurs lose nothing at a quarter of the size and take a fraction of the time.
        k = 4 if s < 40 else 8
        h, w = self.shape
        pad = np.pad(a, ((0, -h % k), (0, -w % k)), mode="edge")
        small = pad.reshape(pad.shape[0] // k, k, pad.shape[1] // k, k).mean((1, 3))
        small = gaussian_filter(small, s / k).astype(np.float32)
        big = Image.fromarray(small).resize((pad.shape[1], pad.shape[0]), Image.BICUBIC)
        return np.asarray(big)[:h, :w]

    def shift(self, a, dx, dy):
        s = self.scale
        return map_coordinates(a, [self.row - dy * s, self.col - dx * s], order=1, mode="nearest")

    def fade(self, top, bottom):
        a, b = rgb(top), rgb(bottom)
        return a + (b - a) * clamp(self.t)[..., None]

    def waves(self):
        s = self.scale
        img = np.ones(self.shape + (3,), np.float32)
        r = np.hypot(self.x - CENTRE[0], self.y - CENTRE[1])
        for inner, outer, top, bottom in RINGS:
            d = np.maximum(inner - r, r - outer)
            a = clamp(0.5 - d * s)
            shadow = self.blur(self.shift(a, 0, 9), 12) * 0.25 * (1 - a)
            img = img * (1 - shadow[..., None] * (1 - rgb("#4A4488")))
            colour = self.fade(top, bottom)
            gy, gx = np.gradient(d, 1 / s)
            facing = -(gx * 0.45 + gy * 0.89)
            rim = clamp(1 + d / 22) ** 2
            colour = colour + (1 - colour) * (rim * clamp(facing) * 0.5)[..., None]
            colour = colour * (1 - (rim * clamp(-facing) * 0.2)[..., None])
            img = img * (1 - a[..., None]) + clamp(colour) * a[..., None]
        return img

    def arch(self, cx):
        """Distance to the middle of the tube, its outward direction, and its coverage."""
        x, y = self.x, self.y
        q = np.hypot(x - cx, y - SPRING) + 1e-6
        up = y < SPRING
        side = np.sign(q - RADIUS) + (q == RADIUS)
        dx = x - np.where(x < cx, cx - RADIUS, cx + RADIUS)
        dy = np.maximum(y - FOOT, 0)
        leg = np.hypot(dx, dy) + 1e-6
        dist = np.where(up, np.abs(q - RADIUS), leg)
        nx = np.where(up, side * (x - cx) / q, dx / leg)
        ny = np.where(up, side * (y - SPRING) / q, dy / leg)
        return dist, nx, ny, clamp(0.5 - (dist - TUBE) * self.scale)

    def strip(self, normal, middle, width, angle, start):
        """A window reflected in the glass: a crisp strip that follows the tube."""
        nx, ny, _, t = normal
        along = (nx * np.cos(angle) + ny * np.sin(angle)) / (np.hypot(nx, ny) + 1e-6)
        f = np.sqrt(clamp((along - start) / (1 - start)))
        return smooth(-0.035, 0.035, width * f - np.abs(t - middle)) * smooth(0.02, 0.25, f)

    def glass(self, img):
        """Lays both arches over `img`; also returns how much of each pixel is the M."""
        s = self.scale
        arches = [self.arch(cx) for cx in ARCHES]
        front = arches[1][3]
        cover = np.zeros(self.shape, np.float32)
        for k, (dist, gx, gy, a) in enumerate(arches):
            shadow = self.blur(self.shift(a, 8, 24), 20) * 0.46 * (1 - a)
            img = img * (1 - shadow[..., None] * (1 - rgb("#1A1050")))
            img = img * (1 - (self.blur(a, 5) * 0.25 * (1 - a))[..., None])

            t = np.clip((dist - (TUBE - 58)) / 58, 0, 0.9995) ** 1.1
            nx, ny, nz = gx * t, gy * t, np.sqrt(1 - t * t)
            normal = (nx, ny, nz, t)
            soft = self.blur(img, 1.5)
            seen = np.empty_like(img)
            for c in range(3):  # each colour bends by its own amount
                e = 1 / (1.5 + 0.07 * (c - 1))
                bend = e * nz - np.sqrt(1 - e * e * (1 - nz * nz))
                down = e - bend * nz
                seen[..., c] = map_coordinates(
                    soft[..., c],
                    [self.row + bend * ny / down * 150 * s, self.col + bend * nx / down * 150 * s],
                    order=1,
                    mode="nearest",
                )
            seen = seen + (1 - seen) * (0.46 - 0.10 * self.t)[..., None]
            seen = seen * (1 - (smooth(0.78, 0.97, t) * 0.16)[..., None])
            shine = (
                self.strip(normal, 0.70, 0.12, LIGHT, -0.05) * 0.95
                + self.strip(normal, 0.78, 0.06, FILL, 0.0) * 0.85
                + smooth(0.93, 1, t) * 0.75
            )
            shine = shine * (1 - front * 0.9) if k == 0 else shine
            seen = seen + (1 - seen) * clamp(shine)[..., None]
            img = img * (1 - a[..., None]) + clamp(seen) * a[..., None]
            cover = np.maximum(cover, a)
        return img, cover

    def tile(self, img):
        """Cuts the rounded square and gives it its thin edge of light."""
        half = SIZE / 2
        q = (np.abs((self.x - half) / half) ** 5 + np.abs((self.y - half) / half) ** 5) ** 0.2
        d = (q - 1) * half
        gy, gx = np.gradient(d)
        up = -(gx * 0.4 + gy * 0.91) / (np.hypot(gx, gy) + 1e-6)
        edge = np.exp(-(((d + 3) / 2.6) ** 2)) * (0.18 + 0.55 * clamp(up))
        edge = edge + clamp(1 + d / 18) ** 2 * clamp(up) * 0.18
        img = img + (1 - img) * clamp(edge)[..., None]
        img = img * (1 - (clamp(1 + d / 20) ** 2 * clamp(-up) * 0.14)[..., None])
        return np.dstack([clamp(img), clamp(0.5 - d * self.scale)])


def lift(under, over, cover):
    """The picture that turns `under` into `over` when it is laid on top, as clear as it can be."""
    darker = (1 - over / np.maximum(under, 1e-3)).max(-1)
    lighter = ((over - under) / np.maximum(1 - under, 1e-3)).max(-1)
    a = np.maximum(clamp(np.maximum(darker, lighter)), cover)
    colour = (over - under * (1 - a[..., None])) / np.maximum(a, 1e-4)[..., None]
    a = np.where(a < 1 / 512, 0, a)
    return np.dstack([clamp(colour), a])


def scaled(img, width, height=None):
    """Shrinks a float picture; colour is weighted by alpha so clear pixels never bleed in."""
    size = (width, height or width)
    has_alpha = img.shape[2] == 4
    alpha = img[..., 3] if has_alpha else None
    planes = [img[..., c] * alpha if has_alpha else img[..., c] for c in range(3)]
    out = [np.asarray(Image.fromarray(p.astype(np.float32)).resize(size, Image.LANCZOS)) for p in planes]
    if not has_alpha:
        return picture(np.dstack(out))
    a = np.asarray(Image.fromarray(alpha.astype(np.float32)).resize(size, Image.LANCZOS))
    colour = np.dstack(out) / np.maximum(a, 1e-4)[..., None]
    return picture(np.dstack([colour, a]))


def picture(img):
    data = (clamp(img) * 255).round().astype(np.uint8)
    if data.shape[2] == 4:
        data[data[..., 3] == 0] = 0
    return Image.fromarray(data)


DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

# Android shows the middle 72 of an adaptive icon's 108 dp, so the logo's square is laid on those 72.
ADAPTIVE = (-256, -256, 1280, 1280)
WIDE = (-(SIZE * 16 / 9 - SIZE) / 2, 0, SIZE + (SIZE * 16 / 9 - SIZE) / 2, SIZE)


def mark_path():
    """The M as one flat shape, for the places that only take a single colour."""
    (a, b), out, hole = ARCHES, RADIUS + TUBE, RADIUS - TUBE
    dip = SPRING - (out**2 - ((b - a) / 2) ** 2) ** 0.5
    n = lambda v: f"{v:.2f}".rstrip("0").rstrip(".")
    arc = lambda r, sweep, x, y: f"A{n(r)},{n(r)} 0 0 {sweep} {n(x)},{n(y)}"
    foot = lambda x: arc(TUBE, 1, x, FOOT)
    return " ".join([
        f"M{n(a - out)},{n(SPRING)}",
        arc(out, 1, (a + b) / 2, dip),
        arc(out, 1, b + out, SPRING),
        f"V{n(FOOT)}", foot(b + hole), f"V{n(SPRING)}", arc(hole, 0, b - hole, SPRING),
        f"V{n(FOOT)}", foot(a + hole), f"V{n(SPRING)}", arc(hole, 0, a - hole, SPRING),
        f"V{n(FOOT)}", foot(a - out), "Z",
    ])


def vector(name, size, view, body, note):
    text = (
        f'<!-- {note} Drawn by branding/make_logo.py. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{size}dp"\n    android:height="{size}dp"\n'
        f'    android:viewportWidth="{view}"\n    android:viewportHeight="{view}">\n{body}</vector>\n'
    )
    save(name, text.encode())


def placed_mark(scale, x, y):
    return (
        f'    <group\n        android:scaleX="{scale:.5f}"\n        android:scaleY="{scale:.5f}"\n'
        f'        android:translateX="{x:.3f}"\n        android:translateY="{y:.3f}">\n'
        f'        <path\n            android:fillColor="#FFFFFFFF"\n            android:pathData="{mark_path()}" />\n'
        "    </group>\n"
    )


def save(name, what):
    path = ROOT / name
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(what, bytes):
        path.write_bytes(what)
    elif path.suffix == ".webp":
        what.save(path, "WEBP", lossless=True, quality=100, method=6)
    else:
        what.save(path, "PNG", optimize=True)
    print(name, "" if isinstance(what, bytes) else f"{what.width}x{what.height}")


def main():
    logo = np.asarray(Image.open(BRANDING / "logo.png").convert("RGBA")).astype(np.float32) / 255
    scene = Scene((0, 0, SIZE, SIZE), 1.5)
    square, _ = scene.glass(scene.waves())
    drawn = scaled(scene.tile(square), SIZE)
    inside = logo[..., 3] == 1
    off = np.abs(np.asarray(drawn).astype(np.float32) / 255 - logo)[..., :3][inside] * 255
    print(f"against logo.png: {off.mean():.2f} of 255 on average, {np.percentile(off, 99):.0f} for 99 of 100 pixels")
    if off.mean() > 0.5:
        sys.exit("The drawing no longer matches branding/logo.png.")
    if "--check" in sys.argv:
        return

    save("branding/logo-square.png", scaled(square, SIZE))
    app, tv, shared = "app/src/main/res", "tv/src/main/res", "sharedUi/src/commonMain/composeResources"

    # Launcher and store
    scene = Scene(ADAPTIVE, 1.5)
    waves = scene.waves()
    whole, cover = scene.glass(waves)
    glass = lift(waves, whole, cover)
    for density, k in DENSITIES.items():
        save(f"{app}/mipmap-{density}/ic_launcher_background.webp", scaled(waves, round(108 * k)))
        save(f"{app}/mipmap-{density}/ic_launcher_foreground.webp", scaled(glass, round(108 * k)))
        save(f"{app}/mipmap-{density}/ic_launcher.webp", scaled(logo, round(48 * k)))
        save(f"{app}/mipmap-{density}/ic_launcher_round.webp", scaled(round_icon(square), round(48 * k)))
    save("app/src/main/ic_launcher-playstore.png", scaled(square, 512))

    # One colour: themed icons, and the status bar, where the M is 22 of the 24 dp wide
    unit = 72 / SIZE
    vector(f"{app}/drawable/ic_launcher_monochrome.xml", 108, 108, placed_mark(unit, 18, 18),
           "The M of the logo in one colour, for themed icons, at the size it has in the full icon.")
    unit = 22 / 660
    vector(f"{app}/drawable/ic_notification_logo.xml", 24, 24, placed_mark(unit, 12 - 512 * unit, 12 - 517.5 * unit),
           "Status-bar mark. The system keeps only alpha, so this is the M of the logo as one flat shape.")
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="182 187.5 660 660"><path d="{mark_path()}"/></svg>\n'
    save("branding/logo-mark.svg", svg.encode())

    # Inside the apps. Two sizes, so that neither is ever shrunk by much.
    for density, k in DENSITIES.items():
        small = scaled(logo, round(28 * k))
        save(f"{app}/drawable-{density}/ic_logo_small.webp", small)
        save(f"{shared}/drawable-{density}/ic_logo_small.webp", small)
        save(f"{shared}/drawable-{density}/ic_logo.webp", scaled(logo, round(72 * k)))

    # TV: the banner is the logo with the waves carried out to 16:9
    scene = Scene(WIDE, 1.5)
    banner, _ = scene.glass(scene.waves())
    for density, k in (("", 1), ("-mdpi", 1), ("-hdpi", 1.5), ("-xhdpi", 2)):
        save(f"{tv}/drawable{density}/tv_banner.png", scaled(banner, round(320 * k), round(180 * k)))
    for density in ("hdpi", "xhdpi", "xxxhdpi"):
        save(f"{tv}/drawable-{density}/ic_tv_logo.webp", scaled(logo, round(120 * DENSITIES[density])))

    # Website. Phones round the corners of a home-screen icon themselves, so that one is the full square
    for size in (16, 32, 192):
        save(f"web/app/public/favicon-{size}.png", scaled(logo, size))
    save("web/app/public/apple-touch-icon.png", scaled(square, 180))
    save("web/app/src/assets/logo.png", scaled(logo, 192))


def round_icon(square):
    y, x = np.mgrid[0 : square.shape[0], 0 : square.shape[1]]
    half = square.shape[0] / 2
    return np.dstack([square, clamp(half - np.hypot(x + 0.5 - half, y + 0.5 - half) + 0.5).astype(np.float32)])


if __name__ == "__main__":
    main()

"""Software preview of the packed structure, using only original procedural materials.

Usage: python tools/preview_observatory.py
Dependencies: Python 3.10+, numpy, Pillow, scipy, nbtlib. No game textures required.
"""

from __future__ import annotations

import argparse
import math
from pathlib import Path

import nbtlib
import numpy as np
from PIL import Image, ImageFilter
from scipy.ndimage import gaussian_filter

ROOT = Path(__file__).resolve().parents[1]
NBT = ROOT / "example/data/afterglow/structure/meridian_observatory.nbt"
OUT = ROOT / "preview/observatory.png"
COLORS = {
    "smooth_quartz": "f4ecd9", "quartz_pillar": "eae6d9",
    "waxed_oxidized_cut_copper": "4da590", "waxed_weathered_cut_copper": "77b396",
    "waxed_cut_copper": "d48251", "waxed_oxidized_chiseled_copper": "3c897d",
    "waxed_chiseled_copper": "e3783d", "yellow_concrete": "f8bd3c", "gold_block": "ffe666",
    "dark_prismarine": "24525b", "polished_blackstone": "383546", "polished_basalt": "595665",
    "tuff_bricks": "5e6e6a", "chiseled_tuff_bricks": "6d827a",
    "deepslate_tiles": "3d4854", "polished_deepslate": "4e5461",
    "ladder": "ba8351", "chain": "545668", "lantern": "ffaf34", "end_rod": "fffded",
    "sea_lantern": "c3ffff", "ochre_froglight": "ffdb84",
    "mineral": "45656e", "lichen": "4d9989", "chalk": "aaa387",
}
LAMPS = {"lantern", "sea_lantern", "ochre_froglight", "end_rod"}
THIN = {"chain", "ladder", "end_rod", "lantern"}
SUN = np.array([-0.86, 0.68, 0.58])
SUN /= np.linalg.norm(SUN)
I = np.eye(3)


def make_tile(name, top, rng):
    """16 × 16 plaquettes. Light edges, fluting and seams read from a distance."""
    z, x = np.indices((16, 16))
    c = np.array(list(bytes.fromhex(COLORS[name])), float)
    level = 1 + rng.normal(0, .036, (16, 16))
    if name in {"mineral", "lichen", "chalk"}:
        level += np.repeat(np.repeat(rng.normal(0, .095, (8, 8)), 2, axis=0), 2, axis=1)
    elif name in LAMPS:
        level += .2 - .35 * (np.maximum(abs(x-7.5), abs(z-7.5)) >= 7)
    elif name == "quartz_pillar" and not top:
        level += (x % 4 == 0)*.08 - (x % 4 == 3)*.20
    elif "chiseled" in name:
        ring = np.maximum(abs(x-7.5), abs(z-7.5))
        level -= ((ring == 5.5) | (ring == 2.5))*.39
        level += (ring == 3.5)*.18
    else:
        n = 8 if "cut_copper" in name or "prismarine" in name else 16
        h = 8 if name in ("tuff_bricks", "deepslate_tiles") else n
        u = (x+8*(z//h)) % n if h != n else x % n
        v = z % h
        level += ((u == 0) | (v == 0))*.09 - ((u == n-1) | (v == h-1))*.23
        if "copper" in name:
            level += rng.choice([.12, 0, -.11], (16, 16), p=[.11, .78, .11])
    return (level[..., None]*c).astype(np.float32)


def shapes(block, props):
    """Return local cuboids for non-cubic blocks as well as the full blocks."""
    if block.endswith("_slab"):
        yield (0, 0, 0), (1, .5, 1)
    elif block.endswith("_stairs"):
        yield (0, 0, 0), (1, .5, 1)
        a, b = [0, .5, 0], [1, 1, 1]
        face = props["facing"]
        i = 0 if face in ("west", "east") else 2
        (a if face in ("east", "south") else b)[i] = .5
        yield a, b
    elif block == "ladder":
        z = 0 if props["facing"] == "south" else .89
        for x in (.12, .77):
            yield (x, 0, z), (x+.11, 1, z+.11)
        for h in (.12, .62):
            yield (.1, h, z), (.9, h+.1, z+.11)
    elif block == "chain" or block == "end_rod":
        a, b = [.42]*3, [.58]*3
        i = "xyz".index(props.get("axis", "y"))
        a[i], b[i] = 0, 1
        yield a, b
    elif block == "lantern":
        yield (.26, .1, .26), (.74, .72, .74)
        yield (.39, .72, .39), (.61, 1, .61)
    else:
        yield (0, 0, 0), (1, 1, 1)


def scenery():
    nbt = nbtlib.load(NBT)
    cx, _, cz = (int(x)//2 for x in nbt["size"])
    palette = [(str(p["Name"]).split(":")[1], dict(p.get("Properties", {})))
               for p in nbt["palette"]]
    world = {}
    for entry in nbt["blocks"]:
        x, y, z = map(int, entry["pos"])
        name, props = palette[int(entry["state"])]
        if name != "air":
            world[x-cx, y, z-cz] = name, props

    # The pedestal terrain is for context only. Never modify or mask the template.
    for x in range(-42, 43):
        for z in range(-55, 36):
            if (x, 0, z) in world:
                continue
            r = math.hypot(x, z)
            noise = math.sin(.41*x + .24*z) + .55*math.cos(.75*z) + .39*math.sin(.95*x - .22*z)
            h = -8
            if r < 22+1.8*noise or (r < 21 and (abs(x)<3 or abs(z)<3)):
                h = 1 + int(noise) if r > 17 and noise > 0 else 0
            else:
                for cx, cz, width, height in [(-24, -25, 11, 10), (22, -31, 11, 8),
                                               (-39, -5, 12, 5), (31, -12, 4, 4),
                                               (-15,-37,4,7), (7, -45, 9, 10)]:
                    k = math.hypot(x-cx, z-cz)
                    if k < width + noise:
                        h = max(h, int(height*(1-k/width)+noise))
            if h < -1:
                continue
            if abs(x) <= 4 or abs(z) <= 4:
                h = 0
            name = "lichen" if noise > 0 else "mineral"
            if abs(x) <= 2 or (abs(z) <= 2 and abs(x)<20):
                name = "chalk" if noise < 1 else "mineral"
            for y in range(-2, h):
                world[x, y, z] = (name if y == h-1 else "mineral"), {}
    return world


def faces(world):
    occupied = set()
    density = np.zeros((92, 56, 112), np.float32)
    light = np.zeros((*density.shape, 3), np.float32)
    bias = np.array((45, 9, 58))
    for pos, (block, _) in world.items():
        if block in LAMPS:
            light[tuple(pos+bias)] = [0.23, 0.9, 1.2] if block == "sea_lantern" else [1.2, .6, .16]
        if not block.endswith(("_slab", "_stairs")) and block not in THIN:
            occupied.add(pos)
            density[tuple(pos+bias)] = 1
    occlusion = .60*gaussian_filter(density, .93) + .40*gaussian_filter(density, 2.9)
    light = gaussian_filter(light, (1.45, 1.45, 1.45, 0))*6
    rng = np.random.default_rng(9103)
    tiles = {(name, top): make_tile(name, top, rng) for name in COLORS for top in (True, False)}
    for pos, (block, props) in world.items():
        name = block.removesuffix("_stairs").removesuffix("_slab")
        # The low-frequency variation keeps the paving legible without noisy edges.
        variation = rng.uniform(.97, 1.035) if name in ("smooth_quartz", "quartz_pillar") else rng.uniform(.92, 1.06)
        for a, b in shapes(block, props):
            low, high = np.array(pos) + a, np.array(pos) + b
            for axis, (vx, vy) in enumerate(((2, 1), (0, 2), (0, 1))):
                for sign in (-1, 1):
                    if axis == 1 and sign == -1 and pos[1] <= 0:
                        continue
                    normal = sign*I[axis]
                    boundary = b[axis] == 1 if sign == 1 else a[axis] == 0
                    other = tuple(pos+normal.astype(int))
                    if boundary and other in occupied:
                        continue
                    origin = low.copy()
                    if sign == 1:
                        origin[axis] = high[axis]
                    origin[vy] = high[vy]
                    dx = I[vx]*(high[vx]-low[vx])
                    dy = -I[vy]*(high[vy]-low[vy])
                    corners = np.array([origin, origin+dx, origin+dx+dy, origin+dy])
                    corners[:, [0, 2]] -= .5
                    probe = tuple(other+bias)
                    ao = max(.44, 1.-.99*occlusion[probe])
                    ambient = np.array([.62, .75, .92])*ao*(.83+.16*normal[1])
                    if name == "mineral" or name == "lichen":
                        ambient *= .79
                    diffuse = max(0, normal@SUN)
                    sun = np.array([.69, .56, .39])*diffuse
                    glow = name in LAMPS
                    if glow:
                        ambient, sun = np.ones(3), np.zeros(3)
                    else:
                        ambient += light[probe]
                    yield corners, tiles[name, axis == 1], ambient*variation, sun*variation, glow


def unit(v):
    return v/np.linalg.norm(v)


def view_matrix(direction):
    right = unit(np.cross(direction, I[1]))
    return np.array([right, np.cross(right, direction), direction])


def quads(points, camera, matrix, scale, w, h, ortho=False):
    """Project and clip a batch, then rasterize each face in perspective."""
    view = (points-camera) @ matrix.T
    distance = view[..., 2]
    uv = view[..., :2]*[scale, -scale]
    if not ortho:
        uv /= distance[..., None]
    uv += [w/2, h/2]
    lo = np.maximum(0, np.floor(uv.min(axis=1)).astype(int))
    hi = np.minimum((w, h), np.ceil(uv.max(axis=1)).astype(int))
    # Opaque nearest-depth sampling also handles thin and overlapping cuboids.
    front = np.all(hi > lo, axis=1) & np.all(distance > 0, axis=1)
    for i in np.where(front)[0]:
        (x0, y0), (x1, y1) = lo[i], hi[i]
        a, b, _, d = uv[i]
        ex, ey = b-a, d-a
        det = ex[0]*ey[1]-ex[1]*ey[0]
        if abs(det) < 1e-6:
            continue
        x = np.arange(x0, x1, dtype=np.float32)+.5-a[0]
        y = np.arange(y0, y1, dtype=np.float32)[:, None]+.5-a[1]
        u = (x*ey[1]-y*ey[0])/det
        v = (y*ex[0]-x*ex[1])/det
        da, db, _, dd = distance[i]
        if ortho:
            z = da+u*(db-da)+v*(dd-da)
        else:
            denom = ((1-u-v)/da + u/db + v/dd)
            z = 1/np.maximum(denom, .001)
            u, v = u*(z/db), v*(z/dd)
        sy, sx = np.where((u >= -1e-6) & (u <= 1.000001) & (v >= -1e-6) & (v <= 1.000001))
        if len(sx):
            yield i, sy+y0, sx+x0, z[sy, sx], u[sy, sx], v[sy, sx]


def sky(w, h, horizon, rng):
    x = np.arange(w, dtype=np.float32)/w
    y = np.arange(h, dtype=np.float32)[:, None]/h
    # Stylized mountains and a low sun behind the foreground, never part of the NBT.
    strip = np.interp((y/max(.03, horizon)).ravel(), [0,.59,1,1.45], [0,.52,.9,1])
    base = np.array([26, 46, 79])*(1-strip[:, None]) + np.array([156, 201, 211])*strip[:, None]
    haze = np.exp(-((x-.08)**2 + ((y-horizon)*1.65)**2)/.083)
    rgb = base[:, None, :] + haze[..., None]*[132, 41, -7]
    for _ in range(int(.1*w)):
        i, j = int(rng.uniform(0, max(0, horizon)*h)), int(rng.uniform(0, w))
        if i < h:
            rgb[i, j] += rng.uniform(20, 100)
    # A fading planetary crescent grazes the skyline.
    u = (x-.174)*w/h
    v = y-.226
    radial = np.sqrt(u*u+v*v)
    radius = .148
    nz = np.sqrt(np.maximum(0,radius**2-radial**2))/radius
    illumination = np.clip(.045 + (.17*u-.88*v)/radius-.29*nz,0,1)
    streaks = .06*np.sin(v*276-u*78+np.cos(u*44+v*23))
    body = (illumination+streaks)[...,None]*[143,116,92]+[104,89,105]
    rgb = np.where((radial<radius)[...,None],.58*body+.42*rgb,rgb)
    rgb += np.exp(-abs(radial-radius)*120)[...,None]*[80,67,43]
    # Eroded silhouettes are deliberately separate from the block-built scene.
    for i, color in enumerate(((118,154,174),(81,123,147),(60,101,124),(39,78,95))):
        ridge = np.ones(w)*(horizon+.028*i+.007)
        for n, a in [(8,.037),(23,.019),(49,.009),(160,.006),(410,.004)]:
            ridge += np.interp(x, np.linspace(0,1,n), rng.uniform(-a,a,n))
        ridge = ridge[None, :]
        tone = color + np.minimum(.09,np.maximum(0,y-ridge))[..., None]*np.array([218,252,235])
        tone += haze[..., None]*[64, 23, 3]
        rgb = np.where((y>ridge)[..., None], tone, rgb)
    sea_level = horizon+.133
    water = np.clip((y-sea_level)/.78,0,1)
    ocean = np.array([75,131,148])*(1-water[...,None])+np.array([20,86,90])*water[...,None]
    ripple = rng.normal(size=(h, max(w//23+1,1))).repeat(23,axis=1)[:,:w]
    glow = np.exp(-((x-.12)**2)/.02) * np.clip(1-(y-sea_level)*1.5,0,1)
    ocean = ocean + glow[...,None]*[107,56,27] + ripple[...,None]*[3,4,5]
    glitter = (ripple>1.23)*np.exp(-((x-.16)**2)/.003)*np.maximum(0.,1.-(y-sea_level)*1.75)
    ocean += glitter[...,None]*[117,100,61]
    return np.where((y>=sea_level)[..., None], ocean, rgb).astype(np.float32)


def render(w, h):
    rng = np.random.default_rng(18381)
    eye = np.array([12., 34., 43.])
    aim = np.array([0., 13.7, -1.])
    matrix = view_matrix(unit(aim-eye))
    focal = h*.5/math.tan(math.radians(30.))
    horizon = .5 + focal/h*matrix[2, 1]/matrix[1, 1] + .07
    # The gradient backdrop doesn't require as many samples as block edges.
    factor = min(1., 1500/w)
    sky_frame = sky(round(w*factor), round(h*factor), horizon, rng)
    frame = np.asarray(Image.fromarray(np.uint8(np.clip(sky_frame,0,255))).resize(
        (w,h), Image.Resampling.BICUBIC),dtype=np.float32)
    zbuffer = np.full((h, w), np.inf)
    glow = np.zeros_like(frame)
    polys = list(faces(scenery()))
    points = np.array([p[0] for p in polys])
    light_view = view_matrix(-SUN)
    source = aim + SUN*100
    shadow_width = 1536
    shadow_scale = shadow_width/82
    shadow = np.full((shadow_width, shadow_width), np.inf)
    for _, y, x, d, _, _ in quads(points, source, light_view, shadow_scale, shadow_width, shadow_width, True):
        shadow[y, x] = np.minimum(d, shadow[y, x])
    projected = (points-source)@light_view.T
    projected[..., :2] *= [shadow_scale, -shadow_scale]
    projected[..., :2] += shadow_width/2

    for i, y, x, depth, u, v in quads(points, eye, matrix, focal, w, h):
        visible = depth < zbuffer[y, x]-.0001
        if not visible.any():
            continue
        y, x, depth, u, v = (a[visible] for a in (y, x, depth, u, v))
        zbuffer[y, x] = depth
        _, tile, ambient, sun, emissive = polys[i]
        color = tile[np.minimum(15,(v*16).astype(int)), np.minimum(15,(u*16).astype(int))]
        light = ambient
        if np.any(sun):
            a, b, _, d = projected[i]
            pos = a+(b-a)*u[:, None]+(d-a)*v[:, None]
            sx, sy = np.clip(pos[:, :2].astype(int), 0, shadow_width-1).T
            direct = np.where(pos[:, 2] <= shadow[sy, sx]+.09, 1., .04)
            light = ambient+sun*direct[:, None]
        mist = np.clip((depth-57)/61, 0, .88)**1.5
        fragment = color*light
        frame[y,x] = fragment*(1-mist[:,None])+[94,141,158]*mist[:,None]
        glow[y,x] = fragment if emissive else 0
    # Shallow water brightens along the irregular shore.
    edge = Image.fromarray(np.uint8(np.isfinite(zbuffer))*255)
    shore = np.asarray(edge.filter(ImageFilter.GaussianBlur(h*.017)))/255.
    y = np.linspace(0,1,h,dtype=np.float32)[:,None]
    surf = np.isinf(zbuffer)*shore*np.clip((y-.46)/.12,0,1)
    frame += surf[...,None]*np.array([26,76,58],dtype=np.float32)
    # Add a soft halo only to lit blocks, preserving crisp dark edges elsewhere.
    bright = Image.fromarray(np.uint8(np.clip(glow, 0, 255)))
    for radius, strength in ((.003,.13),(.013,.31),(.032,.14)):
        frame += np.asarray(bright.filter(ImageFilter.GaussianBlur(h*radius)))*strength
    x = np.linspace(-1,1,w,dtype=np.float32)
    y = np.linspace(-1,1,h,dtype=np.float32)[:,None]
    frame *= (1.-.095*(x*x+y*y))[..., None]
    return Image.fromarray(np.uint8(np.clip((frame-80)*1.048+80,0,255)))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--width", type=int, default=1800)
    parser.add_argument("--samples", type=int, default=2, help="supersampling on each axis")
    args = parser.parse_args()
    width, height = args.width, args.width*2//3
    result = render(width*args.samples, height*args.samples)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    result.resize((width,height), Image.Resampling.LANCZOS).save(OUT)
    print(OUT)

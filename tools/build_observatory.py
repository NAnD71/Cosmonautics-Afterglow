"""Build or verify the 1.21.1 meridian observatory. Only Python's standard library is needed."""

import argparse
import gzip
import math
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "example/data/afterglow/structure/meridian_observatory.nbt"
SIZE = (37, 36, 37)
CENTER = 18
ALTAR = "waxed_chiseled_copper"
IVORY = "smooth_quartz"
TEAL = "waxed_oxidized_cut_copper"
PALE = "waxed_weathered_cut_copper"
COPPER = "waxed_cut_copper"
INK = "polished_blackstone"
GOLD = "yellow_concrete"
LIGHT = "sea_lantern"
WARM = "ochre_froglight"
SIDES = (-1, 1)


def build():
    # Keep (0,0) at the centre in plan. Missing positions preserve natural terrain.
    cells = {}

    def put(x, y, z, block, **properties):
        assert -CENTER <= x <= CENTER and -CENTER <= z <= CENTER and 0 <= y < SIZE[1]
        cells[x, y, z] = (block, tuple(sorted(properties.items())))

    def slab(x, y, z, kind=TEAL):
        put(x, y, z, kind + "_slab", type="bottom", waterlogged="false")

    def paint_floor(x, z, r):
        a, b = sorted((abs(x), abs(z)))
        axis = a == 0
        diagonal = a == b
        if r <= 1:
            return WARM if axis else INK
        if r <= 2.3:
            return COPPER
        if r <= 3.35:
            return LIGHT if axis else TEAL
        if r < 7.5:
            # Four long points and four short points on a dark enamel dial.
            if axis or (a == 1 and b <= 4):
                return IVORY
            if diagonal and b <= 4:
                return PALE
            if a + 1 == b == 5:
                return TEAL
            return "dark_prismarine"
        if r <= 8.55:
            # Pulse radius in the sample boss definition. Eight illuminated ticks.
            return WARM if axis or diagonal else GOLD
        if r <= 9.5:
            return INK
        if a <= 3:
            if a == 3:
                return TEAL
            if axis:
                return LIGHT if b in (11, 14) else COPPER
            return IVORY
        if r <= 11.55:
            return "polished_deepslate" if diagonal else "deepslate_tiles"
        if r <= 12.5:
            return LIGHT if a in (5, 8) else PALE
        if r <= 14.4:
            return "tuff_bricks" if a % 3 else "chiseled_tuff_bricks"
        return TEAL

    for x in range(-CENTER, CENTER + 1):
        for z in range(-CENTER, CENTER + 1):
            r = math.hypot(x, z)
            if r > 15.6:
                continue
            # Use single_pool_element (not legacy_single) to clear hillside intrusions.
            for y in range(4, SIZE[1]):
                put(x, y, z, "air")
            put(x, 0, z, "polished_basalt", axis="y")
            put(x, 1, z, "tuff_bricks")
            put(x, 2, z, INK)
            put(x, 3, z, paint_floor(x, z, r))
            if r > 14.55 and min(abs(x), abs(z)) > 3:
                slab(x, 4, z)
    put(0, 4, 0, ALTAR)

    # Four processional stairs. Each one has a three-block-wide clear centre.
    def rotate(x, z, quarter):
        for _ in range(quarter):
            x, z = -z, x
        return x, z

    for turn, facing in enumerate(("north", "east", "south", "west")):
        for a in range(-4, 5):
            for b in range(16, 19):
                x, z = rotate(a, b, turn)
                step = 19 - b
                for y in range(step):
                    put(x, y, z, "tuff_bricks")
                for y in range(step + 1, 11):
                    put(x, y, z, "air")
                if abs(a) <= 3:
                    stair = {0: COPPER, 3: TEAL}.get(abs(a), IVORY)
                    put(x, step, z, stair + "_stairs", facing=facing,
                        half="bottom", shape="straight", waterlogged="false")
                else:
                    put(x, step, z, INK)
                    put(x, step + 1, z, TEAL)
                    slab(x, step + 2, z, COPPER)
        for sign in SIDES:
            x, z = rotate(4 * sign, 16, turn)
            put(x, 4, z, "waxed_oxidized_chiseled_copper")
            put(x, 5, z, WARM, axis="y")
            slab(x, 6, z)
            # A pair of capped lights outside each approach.
            x, z = rotate(6 * sign, 13, turn)
            put(x, 4, z, INK)
            put(x, 5, z, "quartz_pillar", axis="y")
            put(x, 6, z, LIGHT)
            slab(x, 7, z)

    # An inclined annular walkway. Keep the sky open above the fighting floor.
    def rim_y(z):
        return 15 - round(z / 3)

    for x in range(-16, 17):
        for z in range(-16, 17):
            r = math.hypot(x, z)
            if not 13 <= r <= 15.45:
                continue
            h = rim_y(z)
            inlay = min(abs(x), abs(z)) in (0, 5, 10)
            put(x, h - 1, z, LIGHT if inlay else TEAL)
            put(x, h, z, IVORY if inlay else GOLD if r > 14.5 else COPPER)
            if r > 14.5:
                slab(x, h + 1, z)
            if inlay and r >= 14 and r < 15 and min(abs(x), abs(z)) == 5:
                put(x, h - 2, z, "chain", axis="y", waterlogged="false")
                put(x, h - 3, z, "lantern", hanging="true", waterlogged="false")

    # A full vertical meridian rises behind the arena. Its inner edge frames
    # the suspended four-point star even when viewed from the southern approach.
    for x in range(-11, 12):
        for dy in range(-11, 12):
            y = 23 + dy
            r = math.hypot(x, dy)
            if 8.4 <= r < 11.5:
                put(x, y, -11, TEAL if r > 10.65 else COPPER)
                if r <= 10.7:
                    cardinal = x == 0 or dy == 0
                    diagonal = abs(x) == abs(dy)
                    face = WARM if cardinal or diagonal else GOLD
                    put(x, y, -10, face if r >= 9.35 else IVORY)
            if (x == 0 and abs(dy) <= 8) or (dy == 0 and abs(x) <= 9):
                put(x, y, -10, "chain", axis="y" if x == 0 else "x", waterlogged="false")
            if abs(x) + abs(dy) <= 2 or (x == 0 and abs(dy) <= 5) or (dy == 0 and abs(x) <= 4):
                core = LIGHT if abs(x) + abs(dy) <= 1 else WARM
                put(x, y, -10, core)
                put(x, y, -9, "gold_block" if r == 0 else GOLD)
    put(0, 34, -10, LIGHT)
    put(0, 35, -10, "end_rod", facing="up")

    # Four fluted piers ground the hoops. The inward ladders are added last,
    # including their backing blocks, so no ring can bisect a ladder shaft.
    for sx in SIDES:
        for sz in SIDES:
            x, z = 10 * sx, 10 * sz
            h = rim_y(z)
            for y in range(4, h + 1):
                collar = y in (4, 5, 7, h - 2, h)
                for dx in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        u, v = x + dx, z + dz
                        corner = abs(dx) + abs(dz) == 2
                        if corner and not collar and y != h - 1:
                            continue
                        if y in (4, h - 2):
                            put(u, y, v, INK)
                        elif y in (5, h):
                            put(u, y, v, COPPER if corner else TEAL)
                        elif y in (7, h - 1):
                            put(u, y, v, WARM if not corner else PALE)
                        elif dx == dz == 0:
                            put(u, y, v, TEAL)
                        else:
                            put(u, y, v, "quartz_pillar", axis="y")
            put(x, h + 1, z, "waxed_oxidized_chiseled_copper")
            put(x, h + 2, z, LIGHT)
            slab(x, h + 3, z, COPPER)
            for y in range(4, h + 1):
                put(x, y, z - 2 * sz, "ladder",
                    facing="north" if sz > 0 else "south", waterlogged="false")
            for y in range(h + 1, h + 4):
                for dz in (1, 2):
                    put(x, y, z - dz * sz, "air")
    return cells


def verify(cells):
    assert [p for p, state in cells.items() if state[0] == ALTAR] == [(0, 4, 0)]
    for x in range(-12, 13):
        for z in range(-12, 13):
            if math.hypot(x, z) > 12:
                continue
            assert cells[x, 3, z][0] != "air"
            for y in range(4, 8):
                if (x, y, z) != (0, 4, 0):
                    assert cells[x, y, z][0] == "air", (x, y, z)
    assert all(cells[0, y, 0][0] == "air" for y in range(5, SIZE[1]))
    for sign in SIDES:
        for i in range(16, 19):
            for x, z in [(0, sign * i), (sign * i, 0)]:
                assert cells[x, 19 - i, z][0].endswith("_stairs")
                assert all(cells[x, y, z][0] == "air" for y in range(20 - i, 23 - i))
        for x in (-10, 10):
            for y in range(4, 16 - round(10 * sign / 3)):
                assert cells[x, y, 8 * sign][0] == "ladder"
                assert cells[x, y, 9 * sign][0] != "air"
    remaining = {p for p, state in cells.items() if state[0] != "air"}
    stack = [(0, 4, 0)]
    while stack:
        x, y, z = stack.pop()
        if (x, y, z) not in remaining:
            continue
        remaining.remove((x, y, z))
        for delta in (-1, 1):
            stack.extend([(x+delta, y, z), (x, y+delta, z), (x, y, z+delta)])
    assert not remaining, f"{len(remaining)} blocks are detached from the platform"


# This structure uses only NBT compound, list, string and signed-int tags.
# Minecraft's structure keys and block identifiers here are all ASCII.
def string(s):
    data = s.encode("ascii")
    return struct.pack(">H", len(data)) + data


def tag(value):
    if isinstance(value, str):
        return 8, string(value)
    if isinstance(value, int):
        return 3, struct.pack(">i", value)
    if isinstance(value, dict):
        payload = bytearray()
        for key, child in value.items():
            kind, data = tag(child)
            payload += bytes([kind]) + string(key) + data
        return 10, bytes(payload) + b"\x00"
    if isinstance(value, (list, tuple)):
        payload = bytearray()
        kind = None
        for child in value:
            child_kind, data = tag(child)
            if kind is not None and kind != child_kind:
                raise ValueError("heterogeneous NBT list")
            kind = child_kind
            payload += data
        return 9, struct.pack(">Bi", kind or 10, len(value)) + payload
    raise TypeError(type(value))


def encode(cells):
    states = sorted(set(cells.values()))
    palette = []
    for name, props in states:
        state = {"Name": "minecraft:" + name}
        if props:
            state["Properties"] = dict(props)
        palette.append(state)
    indices = {state: i for i, state in enumerate(states)}
    blocks = [{"pos": (x + CENTER, y, z + CENTER), "state": indices[cells[x, y, z]]}
              for x, y, z in sorted(cells, key=lambda p: (p[1], p[2], p[0]))]
    _, content = tag({"DataVersion": 3955, "size": SIZE, "palette": palette,
                      "blocks": blocks, "entities": []})
    return b"\x0a\x00\x00" + content


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="compare the existing NBT without writing")
    args = parser.parse_args()
    cells = build()
    verify(cells)
    raw = encode(cells)
    if args.check:
        if gzip.decompress(OUTPUT.read_bytes()) != raw:
            raise SystemExit("Observatory NBT does not match the generator")
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_bytes(gzip.compress(raw, compresslevel=9, mtime=0))
    solids = sum(name != "air" for name, _ in cells.values())
    print(f"{OUTPUT.name}: {SIZE}, {solids} non-air blocks, altar (18, 4, 18)")


if __name__ == "__main__":
    main()

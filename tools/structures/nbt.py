#!/usr/bin/env python3
"""Minimal NBT reader/writer for vanilla structure files (.nbt), the format structure blocks, GameTest templates and
Create schematics (Schematic and Quill) all use.

  python -I tools/structures/nbt.py show FILE.nbt            # size, palette, a text map per layer
  (build and empty write a gzipped file with DataVersion 3955, the NeoForge 1.21.1 value)
  python -I tools/structures/nbt.py empty OUT.nbt X Y Z      # an all-air template of that size
  python -I tools/structures/nbt.py build LAYOUT.json OUT.nbt  # from a text layout (layout format: .claude/skills/structures/SKILL.md)

As a library: read(path) -> (name, value), write(path, name, value), and structure helpers. Values are Python types
tagged where it matters: Byte, Short, Int, Long, Float, Double, IntArray, LongArray, List(type, items); dicts are
compounds, str is a string, bytes is a byte array.
"""
import gzip
import io
import json
import os
import struct
import sys

sys.dont_write_bytecode = True
DATA_VERSION_1_21_1 = 3955


class Byte(int): pass
class Short(int): pass
class Int(int): pass
class Long(int): pass
class Float(float): pass
class Double(float): pass
class IntArray(list): pass
class LongArray(list): pass


class List(list):
    def __init__(self, tag, items=()):
        super().__init__(items)
        self.tag = tag


TAGS = {1: Byte, 2: Short, 3: Int, 4: Long, 5: Float, 6: Double, 7: bytes, 8: str, 9: List, 10: dict, 11: IntArray, 12: LongArray}


def _read(f, t):
    if t == 1: return Byte(struct.unpack('>b', f.read(1))[0])
    if t == 2: return Short(struct.unpack('>h', f.read(2))[0])
    if t == 3: return Int(struct.unpack('>i', f.read(4))[0])
    if t == 4: return Long(struct.unpack('>q', f.read(8))[0])
    if t == 5: return Float(struct.unpack('>f', f.read(4))[0])
    if t == 6: return Double(struct.unpack('>d', f.read(8))[0])
    if t == 7:
        n = struct.unpack('>i', f.read(4))[0]
        return f.read(n)
    if t == 8:
        n = struct.unpack('>H', f.read(2))[0]
        return f.read(n).decode('utf-8')
    if t == 9:
        et = f.read(1)[0]
        n = struct.unpack('>i', f.read(4))[0]
        return List(et, [_read(f, et) for _ in range(n)])
    if t == 10:
        out = {}
        while True:
            ct = f.read(1)[0]
            if ct == 0:
                return out
            name = _read(f, 8)
            out[name] = _read(f, ct)
    if t == 11:
        n = struct.unpack('>i', f.read(4))[0]
        return IntArray(struct.unpack(f'>{n}i', f.read(4 * n)))
    if t == 12:
        n = struct.unpack('>i', f.read(4))[0]
        return LongArray(struct.unpack(f'>{n}q', f.read(8 * n)))
    raise ValueError(f'unknown tag {t}')


def _type(v):
    for t, cls in TAGS.items():
        if cls in (bytes, str, dict):
            continue
        if type(v) is cls:
            return t
    if isinstance(v, bytes): return 7
    if isinstance(v, str): return 8
    if isinstance(v, dict): return 10
    if isinstance(v, bool): return 1
    if isinstance(v, int): return 3
    if isinstance(v, float): return 6
    if isinstance(v, list): return 9
    raise TypeError(f'cannot store {type(v)}')


def _write(f, t, v):
    if t == 1: f.write(struct.pack('>b', int(v)))
    elif t == 2: f.write(struct.pack('>h', v))
    elif t == 3: f.write(struct.pack('>i', v))
    elif t == 4: f.write(struct.pack('>q', v))
    elif t == 5: f.write(struct.pack('>f', v))
    elif t == 6: f.write(struct.pack('>d', v))
    elif t == 7: f.write(struct.pack('>i', len(v))); f.write(v)
    elif t == 8:
        b = v.encode('utf-8'); f.write(struct.pack('>H', len(b))); f.write(b)
    elif t == 9:
        et = v.tag if isinstance(v, List) else (_type(v[0]) if v else 0)
        f.write(bytes([et])); f.write(struct.pack('>i', len(v)))
        for item in v:
            _write(f, et, item)
    elif t == 10:
        for k, item in v.items():
            ct = _type(item)
            f.write(bytes([ct])); _write(f, 8, k); _write(f, ct, item)
        f.write(b'\x00')
    elif t == 11: f.write(struct.pack('>i', len(v))); f.write(struct.pack(f'>{len(v)}i', *v))
    elif t == 12: f.write(struct.pack('>i', len(v))); f.write(struct.pack(f'>{len(v)}q', *v))


def read(path):
    raw = open(path, 'rb').read()
    if raw[:2] == b'\x1f\x8b':
        raw = gzip.decompress(raw)
    f = io.BytesIO(raw)
    t = f.read(1)[0]
    name = _read(f, 8)
    return name, _read(f, t)


def write(path, value, name=''):
    d = os.path.dirname(os.path.abspath(path))
    os.makedirs(d, exist_ok=True)
    buf = io.BytesIO()
    buf.write(b'\x0a'); _write(buf, 8, name); _write(buf, 10, value)
    with open(path, 'wb') as out:
        out.write(gzip.compress(buf.getvalue()))


# ---------------------------------------------------------------- structures
def state_tag(state):
    """'minecraft:stone' or 'minecraft:oak_log[axis=x]' -> palette entry."""
    name, _, props = state.partition('[')
    tag = {'Name': name}
    if props:
        tag['Properties'] = dict(p.split('=', 1) for p in props.rstrip(']').split(','))
    return tag


def structure(size, blocks):
    """blocks: {(x, y, z): 'state string'}; positions outside are air (GameTest clears the box first)."""
    palette, index, out = [], {}, []
    for pos, state in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
        if state not in index:
            index[state] = len(palette)
            palette.append(state_tag(state))
        out.append({'pos': List(3, [Int(c) for c in pos]), 'state': Int(index[state])})
    return {'DataVersion': Int(DATA_VERSION_1_21_1), 'size': List(3, [Int(c) for c in size]),
            'palette': List(10, palette), 'blocks': List(10, out), 'entities': List(10, [])}


def from_layout(layout):
    """{"size": [x, y, z], "key": {"S": "state"}, "layers": [["row z0 (x along the string)", ...], ...] bottom first}."""
    size = layout['size']
    blocks = {}
    for y, layer in enumerate(layout['layers']):
        for z, row in enumerate(layer):
            for x, ch in enumerate(row):
                if ch not in ' .':
                    blocks[(x, y, z)] = layout['key'][ch]
    return structure(size, blocks)


def show(path):
    _, v = read(path)
    size = [int(c) for c in v['size']]
    palette = v['palette'] if 'palette' in v else v['palettes'][0]
    names = [p['Name'] + ('[' + ','.join(f'{k}={x}' for k, x in p['Properties'].items()) + ']' if 'Properties' in p else '')
             for p in palette]
    print(f'size {size}, {len(v["blocks"])} blocks, {len(v.get("entities", []))} entities')
    sym = {}
    for i, n in enumerate(names):
        if n != 'minecraft:air':
            sym[i] = chr(ord('A') + len(sym)) if len(sym) < 26 else chr(ord('a') + len(sym) - 26)
            print(f'  {sym[i]} = {n}')
    grid = {}
    for b in v['blocks']:
        grid[tuple(int(c) for c in b['pos'])] = sym.get(int(b['state']), '.')
    for y in range(size[1]):
        print(f'layer y={y}')
        for z in range(size[2]):
            print('  ' + ''.join(grid.get((x, y, z), '.') for x in range(size[0])))


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else ''
    if cmd == 'show':
        show(sys.argv[2])
    elif cmd == 'empty':
        write(sys.argv[2], structure([int(c) for c in sys.argv[3:6]], {}))
    elif cmd == 'build':
        write(sys.argv[3], from_layout(json.load(open(sys.argv[2]))))
    else:
        raise SystemExit(__doc__)


if __name__ == '__main__':
    main()

"""Minimal PNG read/write (8-bit, non-interlaced), standard library only. Pixels are flat lists of (r, g, b, a)."""
import os
import struct
import zlib


def write_png(path, wid, hei, px):
    raw = b''.join(b'\x00' + b''.join(struct.pack('BBBB', *px[y * wid + x]) for x in range(wid)) for y in range(hei))
    def chunk(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', wid, hei, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def read_png(data):
    """PNG bytes -> (width, height, [(r, g, b, a), ...])."""
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    pos = 8; idat = b''; pal = trns = b''
    while pos < len(data):
        n, = struct.unpack('>I', data[pos:pos + 4]); t = data[pos + 4:pos + 8]; d = data[pos + 8:pos + 8 + n]; pos += 12 + n
        if t == b'IHDR': wid, hei, bd, ct, _, _, il = struct.unpack('>IIBBBBB', d)
        elif t == b'PLTE': pal = d
        elif t == b'tRNS': trns = d
        elif t == b'IDAT': idat += d
    ch = {6: 4, 2: 3, 0: 1, 4: 2, 3: 1}[ct]; assert bd == 8 and il == 0
    raw = zlib.decompress(idat); stride = wid * ch; rows = []; prev = bytearray(stride); p = 0
    for y in range(hei):
        f = raw[p]; line = bytearray(raw[p + 1:p + 1 + stride]); p += 1 + stride
        for i in range(stride):
            a = line[i - ch] if i >= ch else 0; b = prev[i]; c = prev[i - ch] if i >= ch else 0
            if f == 1: line[i] = (line[i] + a) & 255
            elif f == 2: line[i] = (line[i] + b) & 255
            elif f == 3: line[i] = (line[i] + (a + b) // 2) & 255
            elif f == 4:
                pa = abs(b - c); pb = abs(a - c); pc = abs(a + b - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else (b if pb <= pc else c))) & 255
        rows.append(line); prev = line
    px = []
    for line in rows:
        for x in range(wid):
            if ct == 6: px.append(tuple(line[x * 4:x * 4 + 4]))
            elif ct == 2: px.append(tuple(line[x * 3:x * 3 + 3]) + (255,))
            elif ct == 3:
                i = line[x]; px.append(tuple(pal[i * 3:i * 3 + 3]) + ((trns[i] if i < len(trns) else 255),))
            elif ct == 0: px.append((line[x],) * 3 + (255,))
            else: px.append((line[x * 2],) * 3 + (line[x * 2 + 1],))
    return wid, hei, px

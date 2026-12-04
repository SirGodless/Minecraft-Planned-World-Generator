#!/usr/bin/env python3
"""Test client for the plan map packets of the Planned World Generator mod (no real Minecraft client needed).

Speaks the vanilla protocol (like tools/vanilla-probe) and announces the mod channels the way the Fabric API does, so
the server treats it as a client with the mod. Then it asks for the plan, the features and the terrain tiles, writes the
stitched tiles as PNG and can request a teleport.

Needs the player to be an operator (the map needs permission level 2): run `op <name>` on the server console first.
Usage: map_probe.py NAME OUT.png [LEVEL] [teleport X Z]     (LEVEL: zoom level of the tiles, default 5)
Layer views: LAYER=temperature MODE=0|1 (0 plan, 1 actual) asks for layer tiles instead of terrain tiles and writes them colored;
AROUND="x,z" (with LAYER) asks for the values around a position and prints them.
Environment: REGION="x0,z0,x1,z1" (blocks) asks only for the tiles that touch that area (needed for fine levels).
Packet IDs apply to Minecraft 26.3 (see vanilla_probe.py; custom_payload serverbound in play is 22).
"""
import os
import socket
import struct
import sys
import time
import uuid

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "vanilla-probe"))
import vanilla_probe as vp  # noqa: E402

P_S_CUSTOM_PAYLOAD = 22
C_S_CUSTOM_PAYLOAD = 2
CHANNELS = ["plannedworld:map_info", "plannedworld:feature_block", "plannedworld:tile_data", "plannedworld:layer_tile_data", "plannedworld:around_data"]
TILE = 128
# Colors of PlanRaster.Surface (same order as the enum)
SURFACE_RGB = [0x1b1b1f, 0x2a4f9c, 0x3566c4, 0x2fa6c4, 0xa9c9e8, 0x4a80e8, 0xbfd9f0, 0xe3d6a1, 0xe9e7d3, 0x8db75c, 0x4f8a3a,
               0x35632b, 0x5b7d4c, 0x5a8a63, 0xb6d1c1, 0xeef3f3, 0xe0c878, 0xb7b261, 0x2f9a2f, 0x7b8b72, 0xdce6ec, 0x8c8c8c,
               0xf4f8fb, 0xb38b5b]


def varint(n):
    return vp.varint(n & 0xFFFFFFFF)


def read_varint(data, pos):
    result = 0
    shift = 0
    while True:
        b = data[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not b & 0x80:
            return result, pos
        shift += 7


def signed(v):
    return v - (1 << 32) if v >= (1 << 31) else v


def read_utf(data, pos):
    n, pos = read_varint(data, pos)
    return data[pos:pos + n].decode("utf-8"), pos + n


def read_bytes(data, pos):
    n, pos = read_varint(data, pos)
    return data[pos:pos + n], pos + n


def payload(channel, data=b""):
    return vp.mc_string(channel) + data


def decode_features(block):
    """Same format as MapFeatures.encode (Java DataOutputStream). Returns a list of dicts."""
    pos = 0

    def u8():
        nonlocal pos
        pos += 1
        return block[pos - 1]

    def i32():
        nonlocal pos
        pos += 4
        return struct.unpack(">i", block[pos - 4:pos])[0]

    def f32():
        nonlocal pos
        pos += 4
        return struct.unpack(">f", block[pos - 4:pos])[0]

    def utf():
        nonlocal pos
        n = struct.unpack(">H", block[pos:pos + 2])[0]
        pos += 2 + n
        return block[pos - n:pos].decode("utf-8")

    out = []
    for _ in range(i32()):
        f = {"id": utf(), "type": utf(), "parent": utf(), "status": ["ACTIVE", "WARNING", "NOT_GENERATED"][u8()]}
        flags = u8()
        f["created"] = bool(flags & 1)
        f["generated"] = bool(flags & 2)
        f["weight"] = f32()
        f["bounds"] = (f32(), f32(), f32(), f32())
        f["kind"] = ["POINT", "LINE", "POLYGON"][u8()]
        f["shape"] = [f32() for _ in range(i32())]
        if u8():
            f["plot"] = (f32(), f32(), f32(), utf())
        f["messages"] = [utf() for _ in range(u8())]
        out.append(f)
    assert pos == len(block), "bytes left"
    return out


RAMPS = {
    "heat": ([0, 0.25, 0.5, 0.75, 1], [0x2c2cc8, 0x2cc8c8, 0x4cc84c, 0xe8e82c, 0xd62020]),
    "moisture": ([0, 0.35, 0.65, 1], [0xb8862f, 0xc8c060, 0x4caf50, 0x1f5fbf]),
    "terrain": ([0, 0.29, 0.31, 0.33, 0.5, 0.7, 0.85, 1], [0x0b1d51, 0x2d63b8, 0x8fc7e8, 0x7cb87a, 0xc8c070, 0x8b6a45, 0x9a9a9a, 0xffffff]),
    "viridis": ([0, 0.25, 0.5, 0.75, 1], [0x440154, 0x3b528b, 0x21918c, 0x5ec962, 0xfde725]),
    "signed": ([0, 0.5, 1], [0x2166ac, 0xf7f7f7, 0xb2182b]),
}
LAYER_RAMP = {"height": "terrain", "temperature": "heat", "moisture": "moisture", "terrain_target": "terrain", "detail": "signed"}
CATEGORICAL = {"surface", "biome", "biome_rule"}


def ramp_rgb(name, t):
    stops, cols = RAMPS[name]
    t = max(0.0, min(1.0, t))
    for i in range(1, len(stops)):
        if t <= stops[i]:
            f = (t - stops[i - 1]) / (stops[i] - stops[i - 1])
            a, b = cols[i - 1], cols[i]
            return tuple(round(((a >> sh) & 0xFF) * (1 - f) + ((b >> sh) & 0xFF) * f) for sh in (16, 8, 0))
    return tuple((cols[-1] >> sh) & 0xFF for sh in (16, 8, 0))


def read_floats(body, p):
    n, p = read_varint(body, p)
    return list(struct.unpack(">%df" % n, body[p:p + 4 * n])), p + 4 * n


def main():
    name = sys.argv[1]
    out_png = sys.argv[2]
    level = int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3].lstrip("-").isdigit() else 5
    tp = None
    if "teleport" in sys.argv:
        i = sys.argv.index("teleport")
        tp = (int(sys.argv[i + 1]), int(sys.argv[i + 2]))
    host, port = "127.0.0.1", 25565
    protocol, _ = vp.server_protocol(host, port)
    c = vp.Conn(host, port)
    vp.handshake(c, protocol, host, port, 2)
    c.send(vp.L_S_HELLO, vp.mc_string(name) + uuid.uuid4().bytes)
    state = "login"
    info = None
    blocks = {}
    tiles = {}
    layer_tiles = {}
    around = {}
    layer = os.environ.get("LAYER")
    layer_mode = int(os.environ.get("MODE", "1"))
    wanted = set()
    asked = False
    teleported = False
    end = time.time() + 120
    while time.time() < end:
        try:
            pid, data = c.recv()
        except socket.timeout:
            continue
        except Exception as e:
            print("closed:", e)
            break
        if state == "login":
            if pid == vp.L_C_COMPRESSION:
                c.threshold, _ = vp.read_varint(data, 0)
            elif pid == vp.L_C_FINISHED:
                c.send(vp.L_S_ACK)
                state = "config"
            continue
        if state == "config":
            if pid == vp.C_C_CUSTOM_PAYLOAD:
                ident, p = read_utf(data, 0)
                print("config payload from server:", ident, data[p:p + 40].hex())
                if ident == "c:version":
                    c.send(C_S_CUSTOM_PAYLOAD, payload("c:version", varint(1) + varint(1)))
                elif ident == "c:register":
                    ver, p2 = read_varint(data, p)
                    proto, p2 = read_utf(data, p2)
                    chans = CHANNELS if proto == "play" else []
                    body = varint(ver) + vp.mc_string(proto) + varint(len(chans)) + b"".join(vp.mc_string(x) for x in chans)
                    c.send(C_S_CUSTOM_PAYLOAD, payload("c:register", body))
            elif pid == vp.C_C_KNOWN_PACKS:
                c.send(vp.C_S_KNOWN_PACKS, vp.varint(0))
            elif pid == vp.C_C_KEEPALIVE:
                c.send(vp.C_S_KEEPALIVE, data[:8])
            elif pid == vp.C_C_PING:
                c.send(vp.C_S_PONG, data[:4])
            elif pid == vp.C_C_FINISH:
                c.send(vp.C_S_FINISH)
                state = "play"
                print("in play", flush=True)
            continue
        # play
        if pid == vp.P_C_DISCONNECT:
            print("disconnect", data[:200])
            break
        elif pid == vp.P_C_KEEPALIVE:
            c.send(vp.P_S_KEEPALIVE, data[:8])
        elif pid == vp.P_C_PING:
            c.send(vp.P_S_PONG, data[:4])
        elif pid == vp.P_C_CHUNK_BATCH_FINISHED:
            c.send(vp.P_S_CHUNK_BATCH_RECEIVED, struct.pack(">f", 20.0))
            if not asked:
                asked = True
                time.sleep(0.5)
                c.send(P_S_CUSTOM_PAYLOAD, payload("plannedworld:map_request", vp.mc_string(os.environ.get("KNOWN_CHECKSUM", ""))))
        elif pid == vp.P_C_POSITION:
            tid, pos = vp.read_varint(data, 0)
            x, y, z = struct.unpack(">ddd", data[pos:pos + 24])
            yr, xr = struct.unpack(">ff", data[pos + 48:pos + 56])
            print("position packet: x %.1f y %.1f z %.1f" % (x, y, z), flush=True)
            c.send(vp.P_S_TELEPORT, vp.varint(tid) + struct.pack(">dddff", x, y, z, yr, xr))
        else:
            # custom payloads of the mod: recognize by the channel name at the start
            for ch in CHANNELS:
                prefix = vp.mc_string(ch)
                if data.startswith(prefix):
                    body = data[len(prefix):]
                    if ch.endswith("map_info"):
                        status, p = read_varint(body, 0)
                        # varlong world size
                        ws = 0
                        sh = 0
                        while True:
                            b = body[p]
                            p += 1
                            ws |= (b & 0x7F) << sh
                            if not b & 0x80:
                                break
                            sh += 7
                        sea, p = read_varint(body, p)
                        chk, p = read_utf(body, p)
                        nb, p = read_varint(body, p)
                        info = {"status": ["OK", "UNCHANGED", "DENIED", "NO_PLAN", "NO_RESOLUTION"][status], "world": ws, "sea": signed(sea), "checksum": chk, "blocks": nb}
                        print("map_info:", info, flush=True)
                        if info["status"] != "OK":
                            print("no features follow, stopping")
                            return 0 if info["status"] == "UNCHANGED" else 3
                    elif ch.endswith("layer_tile_data"):
                        layer_id, p = read_utf(body, 0)
                        mode, p = read_varint(body, p)
                        lv, p = read_varint(body, p)
                        tx, p = read_varint(body, p)
                        tz, p = read_varint(body, p)
                        raw, p = read_bytes(body, p)
                        layer_tiles[(signed(lv), signed(tx), signed(tz))] = raw
                    elif ch.endswith("around_data"):
                        layer_id, p = read_utf(body, 0)
                        ax, az = struct.unpack(">ii", body[p:p + 8])
                        p += 8
                        n, p = read_varint(body, p)
                        spacing = struct.unpack(">f", body[p:p + 4])[0]
                        p += 4
                        plan, p = read_floats(body, p)
                        actual, p = read_floats(body, p)
                        cnt, p = read_varint(body, p)
                        ids = []
                        for _ in range(cnt):
                            sid, p = read_utf(body, p)
                            ids.append(sid)
                        cplan, p = read_floats(body, p)
                        cact, p = read_floats(body, p)
                        around["data"] = (layer_id, ax, az, n, spacing, plan, actual, ids, cplan, cact)
                        print("around_data received", flush=True)
                    elif ch.endswith("feature_block"):
                        chk, p = read_utf(body, 0)
                        idx, p = read_varint(body, p)
                        raw, p = read_bytes(body, p)
                        blocks[idx] = raw
                        print("feature_block %d: %d bytes" % (idx, len(raw)), flush=True)
                    else:
                        lv, p = read_varint(body, 0)
                        tx, p = read_varint(body, p)
                        tz, p = read_varint(body, p)
                        surf, p = read_bytes(body, p)
                        shade, p = read_bytes(body, p)
                        tiles[(signed(lv), signed(tx), signed(tz))] = (surf, shade)
                    break
        # after the plan is complete, request the tiles
        if info and info["status"] == "OK" and len(blocks) == info["blocks"] and not wanted:
            step = TILE << level
            half = info["world"] // 2
            lo = -(-half // step) * -1 if half % step else -half // step
            lo = (-half) // step
            hi = (half - 1) // step
            tx_lo, tx_hi, tz_lo, tz_hi = lo, hi, lo, hi
            region = os.environ.get("REGION")
            if region:
                # REGION="x0,z0,x1,z1" in blocks: only the tiles that touch it (the server answers 48 requests at a time)
                x0, z0, x1, z1 = [int(v) for v in region.split(",")]
                tx_lo, tx_hi, tz_lo, tz_hi = x0 // step, x1 // step, z0 // step, z1 // step
            for tz in range(tz_lo, tz_hi + 1):
                for tx in range(tx_lo, tx_hi + 1):
                    wanted.add((level, tx, tz))
                    if layer:
                        c.send(P_S_CUSTOM_PAYLOAD, payload("plannedworld:layer_tile_request", vp.mc_string(layer) + varint(layer_mode) + varint(level) + varint(tx) + varint(tz)))
                    else:
                        c.send(P_S_CUSTOM_PAYLOAD, payload("plannedworld:tile_request", varint(level) + varint(tx) + varint(tz)))
            print("requested %d tiles" % len(wanted), flush=True)
            if layer and os.environ.get("AROUND"):
                ax, az = [int(v) for v in os.environ["AROUND"].split(",")]
                c.send(P_S_CUSTOM_PAYLOAD, payload("plannedworld:around_request", vp.mc_string(layer) + struct.pack(">ii", ax, az) + varint(128)))
        got = set(layer_tiles) if layer else set(tiles)
        if wanted and wanted <= got and (not os.environ.get("AROUND") or around) and not teleported:
            teleported = True
            if tp:
                c.send(P_S_CUSTOM_PAYLOAD, payload("plannedworld:teleport_request", struct.pack(">ii", tp[0], tp[1])))
                print("teleport requested", tp, flush=True)
                end = min(end, time.time() + 6)
            else:
                break
    # results
    feats = []
    for i in sorted(blocks):
        feats += decode_features(blocks[i])
    print("features:", len(feats))
    by_status = {}
    for f in feats:
        by_status[f["status"]] = by_status.get(f["status"], 0) + 1
    print("by status:", by_status)
    for f in feats[:5]:
        print(" ", f["id"], f["type"], f["status"], "bounds", [round(v) for v in f["bounds"]], f["kind"], len(f["shape"]) // 2, "points")
    if around:
        lid, ax, az, n, spacing, plan, actual, ids, cplan, cact = around["data"]
        print("around %s at (%d, %d): %dx%d points, spacing %.1f" % (lid, ax, az, n, n, spacing))
        for label, vals in (("plan", plan), ("actual", actual)):
            good = [v for v in vals if v == v]
            print("  %s: min %.3f max %.3f center %.3f" % (label, min(good), max(good), vals[(n // 2) * n + n // 2]))
        for i, lid2 in enumerate(ids):
            print("  at center %-16s plan %10.3f actual %10.3f" % (lid2, cplan[i], cact[i]))
    if layer_tiles:
        from PIL import Image
        lo = min(k[1] for k in layer_tiles)
        hi = max(k[1] for k in layer_tiles)
        zlo = min(k[2] for k in layer_tiles)
        zhi = max(k[2] for k in layer_tiles)
        img = Image.new("RGB", ((hi - lo + 1) * TILE, (zhi - zlo + 1) * TILE))
        ramp = LAYER_RAMP.get(layer, "viridis")
        values = []
        for (lv, tx, tz), raw in layer_tiles.items():
            q = struct.unpack(">%dH" % (TILE * TILE), raw)
            px = []
            for v in q:
                if v == 0xFFFF:
                    px.append((27, 27, 31))
                elif layer in CATEGORICAL:
                    px.append(((v * 67) % 256, (v * 131 + 50) % 256, (v * 29 + 100) % 256))
                else:
                    px.append(ramp_rgb(ramp, v / 65534.0))
                    values.append(v)
            tile = Image.new("RGB", (TILE, TILE))
            tile.putdata(px)
            img.paste(tile, ((tx - lo) * TILE, (tz - zlo) * TILE))
        img.save(out_png)
        print("wrote", out_png, img.size, "from", len(layer_tiles), "layer tiles", ("; quantized min %d max %d" % (min(values), max(values))) if values else "")
    if tiles:
        from PIL import Image
        lo = min(k[1] for k in tiles)
        hi = max(k[1] for k in tiles)
        zlo = min(k[2] for k in tiles)
        zhi = max(k[2] for k in tiles)
        img = Image.new("RGB", ((hi - lo + 1) * TILE, (zhi - zlo + 1) * TILE))
        for (lv, tx, tz), (surf, shade) in tiles.items():
            px = []
            for i in range(TILE * TILE):
                base = SURFACE_RGB[min(surf[i], len(SURFACE_RGB) - 1)]
                s = shade[i] - 256 if shade[i] > 127 else shade[i]
                f = 1 + s / 256.0
                px.append(tuple(max(0, min(255, round(((base >> sh) & 0xFF) * f))) for sh in (16, 8, 0)))
            tile = Image.new("RGB", (TILE, TILE))
            tile.putdata(px)
            img.paste(tile, ((tx - lo) * TILE, (tz - zlo) * TILE))
        img.save(out_png)
        print("wrote", out_png, img.size, "from", len(tiles), "tiles")
    return 0


if __name__ == "__main__":
    sys.exit(main())

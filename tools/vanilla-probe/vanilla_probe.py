#!/usr/bin/env python3
"""Minimaler Client, der nur das Vanilla-Protokoll spricht (kein Fabric, keine eigenen Kanaele).

Prueft, ob ein Server einen solchen Client durch Handshake, Login und Konfiguration bis ins Spiel (PLAY) laesst
und ob er dort Chunks schickt. Spike 8 der Planned-World-Generator-Mod.

Kein vollstaendiger Client: Chunks werden gezaehlt, nicht gelesen. Ein echter Client kann an Dingen scheitern,
die dieser Test nicht pruefen kann (zum Beispiel Rendering oder das Lesen von Chunk-Daten).

Die Paket-IDs gelten fuer Minecraft 26.3 und stammen aus der Reihenfolge in den Protokolldefinitionen
(ConfigurationProtocols, GameProtocols). Aufruf: vanilla_probe.py HOST PORT
"""
import json
import socket
import struct
import sys
import time
import uuid
import zlib

# Login-Zustand
L_C_DISCONNECT, L_C_HELLO, L_C_FINISHED, L_C_COMPRESSION = 0, 1, 2, 3
L_S_HELLO, L_S_ACK = 0, 3
# Konfiguration
C_C_CUSTOM_PAYLOAD, C_C_DISCONNECT, C_C_FINISH, C_C_KEEPALIVE, C_C_PING, C_C_REGISTRY, C_C_TAGS, C_C_KNOWN_PACKS = 1, 2, 3, 4, 5, 7, 14, 15
C_S_FINISH, C_S_KEEPALIVE, C_S_PONG, C_S_KNOWN_PACKS = 3, 4, 5, 7
# Play
P_C_CHUNK_BATCH_FINISHED, P_C_DISCONNECT, P_C_KEEPALIVE, P_C_CHUNK, P_C_LOGIN, P_C_PING, P_C_POSITION = 11, 32, 45, 46, 50, 62, 73
P_S_TELEPORT, P_S_CHUNK_BATCH_RECEIVED, P_S_KEEPALIVE, P_S_PONG = 0, 11, 28, 45


def varint(n):
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def read_varint(data, pos=0):
    result = 0
    shift = 0
    while True:
        b = data[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not b & 0x80:
            return result, pos
        shift += 7


def mc_string(s):
    raw = s.encode("utf-8")
    return varint(len(raw)) + raw


class Conn:
    def __init__(self, host, port):
        self.sock = socket.create_connection((host, port), timeout=20)
        self.buf = b""
        self.threshold = -1

    def send(self, packet_id, payload=b""):
        body = varint(packet_id) + payload
        if self.threshold >= 0:
            body = varint(0) + body  # unkomprimiert gesendet, erlaubt unter dem Schwellwert und auch darueber
        self.sock.sendall(varint(len(body)) + body)

    def _read_exact(self, n):
        while len(self.buf) < n:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise EOFError("Verbindung vom Server geschlossen")
            self.buf += chunk
        out, self.buf = self.buf[:n], self.buf[n:]
        return out

    def recv(self):
        length = 0
        shift = 0
        while True:
            b = self._read_exact(1)[0]
            length |= (b & 0x7F) << shift
            if not b & 0x80:
                break
            shift += 7
        data = self._read_exact(length)
        if self.threshold >= 0:
            data_len, pos = read_varint(data, 0)
            data = zlib.decompress(data[pos:]) if data_len else data[pos:]
        packet_id, pos = read_varint(data, 0)
        return packet_id, data[pos:]


def handshake(conn, protocol, host, port, intent):
    conn.send(0, varint(protocol) + mc_string(host) + struct.pack(">H", port) + varint(intent))


def server_protocol(host, port):
    c = Conn(host, port)
    handshake(c, 0, host, port, 1)
    c.send(0)
    pid, payload = c.recv()
    n, pos = read_varint(payload, 0)
    info = json.loads(payload[pos:pos + n].decode("utf-8"))
    c.sock.close()
    return info["version"]["protocol"], info["version"]["name"]


def run(host, port):
    protocol, name = server_protocol(host, port)
    print(f"Server meldet Version {name}, Protokoll {protocol}")
    c = Conn(host, port)
    handshake(c, protocol, host, port, 2)
    c.send(L_S_HELLO, mc_string("VanillaProbe") + uuid.uuid4().bytes)
    state = "login"
    registry_packets = 0
    custom_ids = [a for a in sys.argv[3:]]
    custom_found = {}
    tag_packets = 0
    chunks = 0
    play_ids = {}
    deadline = time.time() + 45
    result = None
    while time.time() < deadline and result is None:
        try:
            pid, payload = c.recv()
        except (EOFError, socket.timeout, ConnectionError) as e:
            result = f"ABGEBROCHEN in Zustand {state}: {e}"
            break
        if state == "login":
            if pid == L_C_COMPRESSION:
                c.threshold, _ = read_varint(payload, 0)
            elif pid == L_C_DISCONNECT:
                n, pos = read_varint(payload, 0)
                result = f"ABGEWIESEN im Login: {payload[pos:pos + n].decode('utf-8', 'replace')}"
            elif pid == L_C_HELLO:
                result = "Server verlangt Verschluesselung (online-mode), Test nicht moeglich"
            elif pid == L_C_FINISHED:
                c.send(L_S_ACK)
                state = "config"
            continue
        if state == "config":
            if pid == C_C_DISCONNECT:
                result = f"ABGEWIESEN in der Konfiguration (Disconnect-Paket, {len(payload)} Bytes): {payload[:400]!r}"
            elif pid == C_C_REGISTRY:
                registry_packets += 1
                n, pos = read_varint(payload, 0)
                reg_id = payload[pos:pos + n].decode('utf-8', 'replace')
                for needle in custom_ids:
                    if needle.encode() in payload:
                        custom_found.setdefault(needle, []).append(reg_id)
            elif pid == C_C_TAGS:
                tag_packets += 1
            elif pid == C_C_KNOWN_PACKS:
                c.send(C_S_KNOWN_PACKS, varint(0))
            elif pid == C_C_KEEPALIVE:
                c.send(C_S_KEEPALIVE, payload[:8])
            elif pid == C_C_PING:
                c.send(C_S_PONG, payload[:4])
            elif pid == C_C_FINISH:
                c.send(C_S_FINISH)
                state = "play"
            continue
        # play
        play_ids[pid] = play_ids.get(pid, 0) + 1
        if pid == P_C_DISCONNECT:
            result = f"ABGEWIESEN im Spiel (Disconnect-Paket): {payload[:400]!r}"
        elif pid == P_C_KEEPALIVE:
            c.send(P_S_KEEPALIVE, payload[:8])
        elif pid == P_C_PING:
            c.send(P_S_PONG, payload[:4])
        elif pid == P_C_CHUNK_BATCH_FINISHED:
            c.send(P_S_CHUNK_BATCH_RECEIVED, struct.pack(">f", 20.0))
        elif pid == P_C_POSITION:
            # Teleport-ID, dann Position (3 Doubles), Bewegung (3 Doubles), Blickrichtung (2 Floats).
            # Die Bestaetigung traegt in 26.3 Position und Blickrichtung mit.
            tid, pos = read_varint(payload, 0)
            x, y, z = struct.unpack(">ddd", payload[pos:pos + 24])
            y_rot, x_rot = struct.unpack(">ff", payload[pos + 48:pos + 56])
            c.send(P_S_TELEPORT, varint(tid) + struct.pack(">dddff", x, y, z, y_rot, x_rot))
        elif pid == P_C_CHUNK:
            chunks += 1
            if chunks >= 25 and P_C_LOGIN in play_ids:
                result = "OK"
    c.sock.close()
    if result is None:
        result = "ZEITUEBERSCHREITUNG"
    print(f"Registry-Pakete in der Konfiguration: {registry_packets}, Tag-Pakete: {tag_packets}")
    for needle in custom_ids:
        print(f"Eigener Eintrag {needle} in Registry-Daten: {custom_found.get(needle, 'NICHT GEFUNDEN')}")
    print(f"Spielphase: Login-Paket {'ja' if P_C_LOGIN in play_ids else 'nein'}, Chunk-Pakete: {chunks}")
    print(f"ERGEBNIS: {result}")
    return 0 if result == "OK" else 1


if __name__ == "__main__":
    host = sys.argv[1] if len(sys.argv) > 1 else "127.0.0.1"
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 25565
    sys.exit(run(host, port))

import socket, struct, sys, os
def pkt(rid, typ, body):
    data = struct.pack("<ii", rid, typ) + body.encode("utf-8") + b"\x00\x00"
    return struct.pack("<i", len(data)) + data
def recv(s):
    raw = b""
    while len(raw) < 4: raw += s.recv(4 - len(raw))
    n = struct.unpack("<i", raw)[0]; data = b""
    while len(data) < n: data += s.recv(n - len(data))
    return struct.unpack("<ii", data[:8])[0], data[8:-2].decode("utf-8", "replace")
def connect(port, pw, host="127.0.0.1"):
    s = socket.create_connection((host, port), timeout=600)
    s.sendall(pkt(1, 3, pw)); assert recv(s)[0] != -1
    st = {"id": 10}
    def rc(c):
        st["id"] += 1; s.sendall(pkt(st["id"], 2, c)); return recv(s)[1]
    return rc
if __name__ == "__main__":
    props = dict(l.strip().split("=", 1) for l in open(sys.argv[1], encoding="utf-8") if "=" in l and not l.startswith("#"))
    rc = connect(int(props["rcon.port"]), props["rcon.password"])
    for c in sys.argv[2:]: print(">", c, "\n", rc(c))

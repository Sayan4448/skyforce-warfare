import socket, struct, sys
def pkt(s, i, t, body):
    d = struct.pack('<ii', i, t) + body.encode() + b'\x00\x00'
    s.sendall(struct.pack('<i', len(d)) + d)
    n = struct.unpack('<i', s.recv(4))[0]; data = b''
    while len(data) < n: data += s.recv(n - len(data))
    return data[8:-2].decode(errors='replace')
s = socket.create_connection(('127.0.0.1', 25596), timeout=15)
pkt(s, 1, 3, sys.argv[1])
for c in sys.argv[2:]: print(f"> {c}\n{pkt(s, 2, 2, c)}")

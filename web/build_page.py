#!/usr/bin/env python3
"""Build index.html (in docs/ if that folder exists, else in web/): the patcher page with the current patches inside.

  python3 web/build_page.py <official RE-202.BIN v1.10> [already packed RE-202.BIN to compare with]

Run it after patches/build.py. The page holds only the XOR difference between the official file and the
patched one (edited bytes + 4 checksum bytes): no Boss firmware and no keystream.
"""
import hashlib, json, os, struct, sys, zlib
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.join(HERE, "..")
APP, LEN, CRC, LIMIT = 0x100040, 0x7D590, 0x10002C, 0x73760     # program data, its length, its checksum, run-time area
STOCK_SHA = "3d375f0253784e72160c0d590a7edbb0139bf62144a984d958688d83d7dbc3eb"
sha = lambda b: hashlib.sha256(b).hexdigest()
read = lambda *p: open(os.path.join(*p), "rb").read()

if len(sys.argv) not in (2, 3): sys.exit(__doc__)
stock = read(sys.argv[1])
old = read(ROOT, "RE-202_APP_plaintext_v110.bin"); new = read(ROOT, "patches", "build", "RE-202_APP_plaintext_v110_patched.bin")
assert sha(stock) == STOCK_SHA, "not the official v1.10 RE-202.BIN"
assert len(old) == len(new) == LEN

diff = bytes(a ^ b for a, b in zip(old, new))
assert not any(diff[LIMIT:]), "edit in the run-time area"
delta = bytearray(len(stock))                                    # official file XOR patched file
delta[APP:APP+LEN] = diff
# CRC-32 is linear, so the new checksum follows from the stored one and the difference alone
struct.pack_into("<I", delta, CRC, zlib.crc32(diff) ^ zlib.crc32(bytes(LEN)))
packed = bytes(a ^ b for a, b in zip(stock, delta))
if len(sys.argv) == 3: assert packed == read(sys.argv[2]), "differs from the already packed file"

runs, i = [], 0                                                  # [offset, hex]; gaps under 8 bytes are joined
where = [k for k, v in enumerate(delta) if v]
while i < len(where):
    j = i
    while j + 1 < len(where) and where[j+1] - where[j] < 8: j += 1
    runs.append([where[i], delta[where[i]:where[j]+1].hex()]); i = j + 1

mod = {"size": len(stock), "stock": STOCK_SHA, "patched": sha(packed), "runs": runs}
page = read(HERE, "template.html").decode()
assert page.count("<!--PEDAL-->") == 1; page = page.replace("<!--PEDAL-->", read(HERE, "pedal.svg").decode().strip())
assert page.count("/*MOD*/null") == 1
DOCS = os.path.join(ROOT, "docs")                                # GitHub Pages serves this folder
open(os.path.join(DOCS if os.path.isdir(DOCS) else HERE, "index.html"), "w").write(page.replace("/*MOD*/null", json.dumps(mod, separators=(",", ":"))))
print("index.html: %d bytes change in %d places; patched RE-202.BIN sha256 %s" % (len(where), len(runs), mod["patched"]))

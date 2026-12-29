#!/usr/bin/env python3
"""Assemble the RE-202 v1.10 patches and write a patched *plaintext* APP image.

  python3 build.py            -> build/RE-202_APP_plaintext_v110_patched.bin + build/edits.txt

Every edit states the stock bytes it expects; any mismatch aborts. The original file is only read.
Nothing at or above 0x60073760 may be edited: the dump holds run-time variables there, not code.
"""
import os, struct, subprocess, sys, tempfile, hashlib
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "RE-202_APP_plaintext_v110.bin")
OUT = os.path.join(HERE, "build")
BASE, LIMIT = 0x60000000, 0x60073760
SHA = "0ff7229a0c1736ac5bb5d75db612a2b8ae98306422083b7a2a6324e0df28df7c"

C_FLAGS = ["--target=thumbv7em-none-eabihf", "-mcpu=cortex-m4", "-mfpu=fpv4-sp-d16", "-mfloat-abi=hard", "-Os", "-ffreestanding",
           "-fno-math-errno", "-fno-unwind-tables", "-fno-asynchronous-unwind-tables", "-Wall", "-Wextra", "-Werror"]

def assemble(name, **defs):
    """Return (.text bytes, {symbol: offset}); refuses any leftover relocation or any data outside .text."""
    obj = os.path.join(tempfile.mkdtemp(), "o.o")
    lang = C_FLAGS if name.endswith(".c") else ["--target=thumbv7em-none-eabi", "-x", "assembler-with-cpp"]
    subprocess.check_call(["clang", *lang,
                           *["-D%s=%s" % (k, v if isinstance(v, str) else hex(v)) for k, v in defs.items()],
                           "-c", os.path.join(HERE, name), "-o", obj])
    e = open(obj, "rb").read()
    shoff, = struct.unpack_from("<I", e, 32); n, sidx = struct.unpack_from("<HH", e, 48)
    sh = [struct.unpack_from("<10I", e, shoff + 40*i) for i in range(n)]
    cstr = lambda tab, o: e[sh[tab][4]+o:e.index(b"\0", sh[tab][4]+o)].decode()
    names = [cstr(sidx, s[0]) for s in sh]
    ti = names.index(".text")
    for s in sh:
        assert not (s[1] in (4, 9) and s[7] == ti and s[5]), name + ": unresolved relocation"
        assert not (s[1] in (1, 8) and s[2] & 2 and s[5] and s is not sh[ti]), name + ": data outside .text"
    text = e[sh[ti][4]:sh[ti][4]+sh[ti][5]]
    sy = sh[names.index(".symtab")]; syms = {}
    for i in range(sy[5]//16):
        nm, val, _, _, _, sec = struct.unpack_from("<IIIBBH", e, sy[4]+16*i)
        if sec == ti and nm: syms[cstr(sy[6], nm)] = val & ~1
    return text, syms

def branch(src, dst, link=False):
    """32-bit Thumb B.W / BL."""
    v = dst - (src + 4); assert -(1 << 24) <= v < (1 << 24) and not v & 1
    s = (v >> 24) & 1; j1 = ((v >> 23) & 1) ^ 1 ^ s; j2 = ((v >> 22) & 1) ^ 1 ^ s
    return struct.pack("<HH", 0xF000 | s << 10 | (v >> 12) & 0x3FF,
                       (0xD000 if link else 0x9000) | j1 << 13 | j2 << 11 | (v >> 1) & 0x7FF)

def b16(src, dst):
    v = dst - (src + 4); assert -2048 <= v < 2048
    return struct.pack("<H", 0xE000 | (v >> 1) & 0x7FF)

def main():
    d = open(SRC, "rb").read()
    assert len(d) == 513424 and hashlib.sha256(d).hexdigest().startswith(SHA), "not the v1.10 plaintext"
    new, edits = bytearray(d), []
    def put(addr, data, expect, why):
        o = addr - BASE
        assert addr + len(data) <= LIMIT, "edit in run-time area"
        assert expect is None or d[o:o+len(expect)//2] == bytes.fromhex(expect), "stock mismatch at %#x" % addr
        assert all(addr + len(data) <= a or addr >= a + len(b) for a, b, _ in edits), "overlap at %#x" % addr
        new[o:o+len(data)] = data; edits.append((addr, bytes(data), why))

    P1 = 0x6000E98C; t1, s1 = assemble("p1_clock_subdiv.s")
    assert P1 + len(t1) <= 0x6000EA84
    assert t1[0xA:0x16] == d[P1+0xA-BASE:P1+0x16-BASE], "0x6000E996..A1 must stay stock"
    put(P1, t1, None, "patch 1: subdivision code")
    put(0x60014460, branch(0x60014460, P1 + s1["rr_hook"]), "00b595b0", "patch 1: Repeat Rate observer hook")

    # debug prints removed from the tempo smoother 0x6000E60C, to free 0x6000E8C8..0x6000E963
    put(0x6000E676, b16(0x6000E676, 0x6000E69A), "cde9", "free space: skip print 1")
    put(0x6000E812, b16(0x6000E812, 0x6000E81E), None, "free space: skip print 2")
    put(0x6000E840, bytes.fromhex("4e46") + b16(0x6000E842, 0x6000E876), "33464e46", "free space: skip prints 3+4")
    put(0x6000E882, b16(0x6000E882, 0x6000E8A0), "216a", "free space: skip print 5")

    # patch 6 needs addresses in patches 4 and 5 and the other way round: its size does not depend on them, so lay it out first
    P6 = 0x60068000; P5 = 0x60008980; P4 = 0x60008818
    LAYOUT = dict(PARAM_STEP=P5, DIRECT_TOGGLE=P4, REVERB_NEXT=P5 + 0x40)
    _, s6 = assemble("p6_motor_glide.c", **LAYOUT)
    t5, s5 = assemble("p5_reverb_cycle.s", TAPE_TICK=P6 + s6["tape_tick"])
    assert P5 + len(t5) <= 0x60008A54, "patch 5 blob too big: %d" % len(t5)
    STEP = P5 + s5["param_step"]
    t4, s4 = assemble("p4_direct_blink.s", PARAM_STEP=STEP, REVERB_TICK=P5 + s5["reverb_tick"])
    assert P4 + len(t4) <= 0x60008894, "patch 4 blob too big: %d" % len(t4)
    P2 = 0x6000E8C8; t2, s2 = assemble("p2_double_press.s", ON_SINGLE=P6 + s6["on_single"], ON_DOUBLE=P6 + s6["on_double"],
                                       BLINK_TICK=P4 + s4["blink_tick"])
    assert P2 + len(t2) <= 0x6000E964, "patch 2 blob too big: %d" % len(t2)
    put(P2, t2, None, "patch 2: INPUT, TAPE and MEMORY double press")
    put(0x6001BD62, branch(0x6001BD62, P2 + s2["panel_tick"]), "e7f775bd", "patch 2: periodic hook")
    for sw, at, stock in ((0, 0x6001BDD0, "002202216846fcf7"), (1, 0x6001BDFA, "002211466846fcf7"), (2, 0x6001BD86, "0022022102a8fcf7")):
        put(at, bytes([sw, 0x20]) + branch(at + 2, P2 + s2["button_release"], True) + b16(at + 6, 0x6001BE22),
            stock, "patch 2: %s release hook" % ("INPUT", "TAPE", "MEMORY")[sw])
    P3 = 0x6000E678; t3, s3 = assemble("p3_usb_midi.s")
    assert P3 + len(t3) <= 0x6000E69A, "patch 3 blob too big"
    put(P3, t3, None, "patch 3: USB MIDI start stub")
    put(0x6000B50C, branch(0x6000B50C, P3 + s3["usb_hook"]), "206b18b1", "patch 3: start USB in normal mode")

    put(0x600087E0, b16(0x600087E0, 0x600087F8), "036c826b", "free space: skip the RegistUserEvent print")
    put(P4, t4, b"Task:RegistUserEvent(".hex(), "patch 4: Direct blink")
    LED_SET = 0x60003EC8                               # (led, value); 11 = GUITAR, 10 = LINE
    put(0x6001BF9C, branch(0x6001BF9C, P4 + s4["blink_leds"], True) + bytes.fromhex("0b20") + branch(0x6001BFA2, LED_SET, True)
        + bytes.fromhex("2146") + b16(0x6001BFA8, 0x6001BFB4),
        "38b100210b20e7f7", "patch 4: GUITAR/LINE LED redraw hook")
    put(0x6001C11C, branch(0x6001C11C, P4 + s4["panel_enter"], True), "eef76efd", "patch 4: play-mode entry hook")

    for at, to, stock in ((0x600088CE, 0x600088E6, "036c826b"), (0x600088EC, 0x60008904, "3fa16846"), (0x6000890C, 0x60008924, "3da16846"),
                          (0x60008932, 0x6000894A, "3aa16846"), (0x60008958, 0x60008970, "36a16846")):
        put(at, b16(at, to), stock, "free space: skip a task set-up print")
    put(P5, t5, b"Task:Setup(".hex(), "patch 5: reverb type cycle")
    put(0x6001BFCA, branch(0x6001BFCA, P5 + s5["memory_leds"], True), "fcf73afa", "patch 5: memory LED redraw hook")
    put(0x6001C524, branch(0x6001C524, P5 + s5["memory_load"], True), "21460269", "patch 5: memory load hook")

    t6, s6b = assemble("p6_motor_glide.c", PARAM_STEP=STEP, DIRECT_TOGGLE=P4 + s4["direct_toggle"], REVERB_NEXT=P5 + s5["reverb_next"])
    assert s6b == s6, "patch 6 layout moved"
    assert len(t6) <= 0x1000 and not any(d[0x68000:0x69100]), "patch 6 space"
    put(P6, t6, None, "patch 6: motor glide, button actions")
    p6 = lambda at, sym, stock, link, why: put(at, branch(at, P6 + s6[sym], link), stock, "patch 6: " + why)
    p6(0x6001A836, "time_hook", "00f023fd", True, "new tap time")
    p6(0x60006D82, "select_hook", "13f0f9ff", True, "TAP switch, engine 0")
    p6(0x60006D9A, "select_hook", "13f0edbf", False, "TAP switch, engine 1")
    p6(0x6000745C, "tapset_hook", "13f0c8f8", True, "TAP SETTING, engine 0")
    p6(0x6000746E, "tapset_hook", "13f0bfb8", False, "TAP SETTING, engine 1")
    p6(0x6001A520, "scales_hook", "00f0f4fa", True, "head scales after a knob change")
    p6(0x6001A736, "scales_hook", "00f0e9b9", False, "head scales, time mode")
    p6(0x6001B258, "scales_hook", "fff758bc", False, "head scales, MODE SELECTOR")
    p6(0x6001A392, "knob_hook", "faf74ffc", True, "knob position for tone, wow and flutter")
    p6(0x6001A3BE, "depth_hook", "faf73efe", True, "depth of wow and flutter")
    p6(0x6001A93C, "snapped_hook", "faf77ab9", False, "motor set at once: filters")
    p6(0x6001A448, "speed_hook", "faf7f9fd", True, "motor speed from the knob")
    p6(0x6001B166, "factor_hook", "f9f76aff", True, "NATURAL TWIST speed factor")
    p6(0x60013040, "flush_hook", "f3f73afd", True, "end of a parameter message (1)")
    p6(0x60013222, "flush_hook", "f3f749fc", True, "end of a parameter message (2)")
    p6(0x60007384, "snap_hook", "09f06aff", True, "memory loaded")
    p6(0x6001B936, "menu_get", "fcf784fd", True, "settings menu opens")
    p6(0x6001B96C, "menu_set", "fcf777fe", True, "settings menu saves")
    p6(0x6001B8CA, "menu_max", "7068a042", True, "settings menu, highest TAP SETTING shown")
    put(0x6006483C, struct.pack("<I", 11), "05000000", "patch 6: TAP SETTING may be 0-11 (+ 6 = motor glide)")
    put(0x6001BF24, branch(0x6001BF24, P6 + s6["tape_leds"], True) + bytes.fromhex("0920") + branch(0x6001BF2A, LED_SET, True)
        + bytes.fromhex("2146") + b16(0x6001BF30, 0x6001BF3C),
        "38b100210920e7f7", "patch 6: TAPE LED redraw hook")

    assert len(new) == len(d)
    os.makedirs(OUT, exist_ok=True)
    open(os.path.join(OUT, "RE-202_APP_plaintext_v110_patched.bin"), "wb").write(new)
    with open(os.path.join(OUT, "edits.txt"), "w") as f:
        for a, b, why in sorted(edits): f.write("0x%x=%s   # %s\n" % (a - BASE, b.hex(), why))
    allowed = {a - BASE + i for a, b, _ in edits for i in range(len(b))}
    diff = [i for i in range(len(d)) if d[i] != new[i]]
    assert set(diff) <= allowed
    for a, b, why in sorted(edits): print("%#x  %3d bytes  %s" % (a, len(b), why))
    print("%d bytes differ; sha256 %s" % (len(diff), hashlib.sha256(new).hexdigest()))

main()

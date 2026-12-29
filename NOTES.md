# Boss RE-202 firmware v1.10: analysis notes

File: `RE-202_APP_plaintext_v110.bin`. Size 513,424 bytes (`0x7D590`). Decrypted application image. It is not in this repository.
Version 1.10 comes from the filename only. No version string was found inside the image.

## Loading in a disassembler
- Architecture: ARM Cortex-M, little-endian, Thumb-2 code, with an FPU (about 2,200 floating-point instructions).
- Base address: **`0x60000000`**. This is confirmed: every pointer to a string matches its offset in the file.
- Entry point: offset 0 (`0x60000000`). There is no header and no vector table at the start.
- Toolchain: Arm Compiler (armcc/armclang), C++, built on Windows.
  - Evidence: Arm scatter-load and `__decompress` routines, Arm C library messages (`SIGPVFN`, `SIGABRT`), and backslash source paths.

## Startup (offsets `0x000–0x35F`)
1. Sets AIRCR PRIGROUP to 3 and BASEPRI to `0x10`.
2. Copies initialized data into RAM.
3. Sets MSP to `0x01060800`.
4. Sets VTOR (`0xE000ED08`) to `0x01000000`.
5. Jumps on to main.

- Copy table (scatter-load): at `0x71B80`. Its location is computed from the offsets at `0x2FC`/`0x300`.
- Copy routine: `0x60000360`. Zero-fill routine: `0x6000037C`.

## File layout
| Offset | Contents |
|---|---|
| `0x00000–0x0035F` | Startup, scatter-load, decompress |
| `0x00360–~0x64000` | Program code |
| `~0x64000–0x7376B` | Read-only data: strings, C++ class names, USB descriptors, copy table |
| `0x7376C–0x7D58F` | **Not original contents, see the warning below.** Shipped file: fast-RAM code. This dump: run-time variables |

**Warning: `0x7376C` to the end (about 40 KB) must never be edited or reused from this file.**
- The copy table says this range holds code that is copied to fast RAM at startup. After that, the same addresses are zeroed and used for variables.
- The dump was read from a running pedal, so it holds those variables, not the code. The fast-RAM code (`0x01000400–0x01009D38`) is therefore missing here.
- Data just below `0x7376C` (from about `0x71F00`) can also hold run-time values.
- The page is safe: it only changes the edited bytes, so this range stays as shipped.

Load-to-RAM copies (from the copy table):
| From | To (fast RAM / RAM) | Length |
|---|---|---|
| `0x6007376C` | `0x01000000` | `0x400` (vector table) |
| `0x60073B6C` | `0x01000400` | `0x9874` (code) |
| `0x6007D3E0` | `0x01009C74` | `0xC4` |
| `0x6007D4A4` | `0x20040000` | `0x60` |
| `0x6007D504` | `0x20040060` | `0x8C` |
| (zero fill) | `0x6007376C–0x601F3F30` | `0x1807C4` (variables) |

## Memory map (inferred)
- `0x60000000`: RAM. The image is loaded here and runs from here; variables follow up to `0x601F3F30`.
- `0x01000000`: fast RAM. Holds the vector table, hot code, and the stack (top at `0x01060800`).
- `0x20000000` and `0x20040000`: RAM.
- Registers: `0x40001000–0x4000102C` (touched in startup) and `0x50240000`, `0x50244000`, `0x50280000`, `0x50340000`, `0x50380000`.
  - These don't match any standard MCU family. Strings name the platform "ESC4" (`BSSESC4PF`).

## Flash slots
The literal pool at `0x27CB0` pairs names with sizes:
- `BG804_APP` with `0x100000`: looks like a 1 MB app slot.
- `BG804_UPD` with `0x40000`: looks like a 256 KB updater slot.

`BG804` appears to be the internal project code for the RE-202.

## USB
Vendor ID `0x0582` (Roland), product ID `0x02A6`.

Device descriptor 1 (`0x71FF4`):
- USB 1.1 full speed, class-compliant MIDI.
- One IN and one OUT jack.
- Bulk endpoints `0x03` and `0x84`, 64 bytes each.

Device descriptor 2 (`0x720C8`):
- USB 2.0 composite device (class `EF/02/01`).
- USB Audio Class 2: stereo in and out, 16-bit format descriptor.
- Isochronous endpoints `0x0D` and `0x8E`.
- Also has a MIDIStreaming interface.
- The string "ESC4 EvalBoard USB Audio" suggests it came from an eval board. Selected by USB mode 1, which nothing in the app requests.

Third configuration (`0x72354`): vendor-specific class, product ID `0xFF03`.

How USB is started:
- `0x60014100(mode)` starts the port. Mode 0 = class-compliant MIDI, 1 = USB Audio + MIDI, other = vendor-specific.
- Its only callers are in the MidiIn task setup (`0x6000B500`): boot mode 2 passes 2, boot mode 3 passes 0. **Normal boot (mode 0) never starts USB.**
- Everything else is active in normal mode. Local MIDI output goes to DIN and USB, SysEx replies return to the port that asked, and USB input uses the same parser as DIN.
- With MIDI THRU on, USB input is echoed to USB, and DIN input to DIN.

USB strings: `BOSS`, `RE-202`, `Roland`, `MIDI IN/OUT`, `MIDI IN 2/OUT 2`, `Audio IN/OUT`, `Internal/External/Audio Clock`.

USB names (class-compliant mode):
- macOS shows device `RE-202` with source `MIDI OUT` and destination `MIDI IN`, so apps list `RE-202 MIDI OUT` and `RE-202 MIDI IN`.
- Table `0x60072070`: 8 bytes per entry (index, pointer to ASCII text). It ends at an empty text, so a name must never be empty. `0x600261DC` looks up the entry, `0x60026226` turns it into the USB reply (at most 125 characters).
- Port names: index 8 = `MIDI IN` at `0x60067B70` (room for 7 characters), index 10 = `MIDI OUT` at `0x60067B98` (room for 11). Only this table uses them.
- Device name: index 2 = `RE-202` at `0x60067B68` (room for 7), shared with USB mode 1. Maker: index 1 = `BOSS` at `0x60067B90` (room for 7).
- Longer names need the pointer (`0x600720A4` / `0x600720B4`) moved to text elsewhere, for example the unused end of patch 5's space (`0x60008A30–0x60008A53`).

## Software structure
The app framework is built from task classes; their C++ type names start around `0x65E93`.
- Tasks: `CTaskFrame`, `CTaskPanel`, `CTaskCtrl`, `CTaskSystem`, `CTaskPrm`, `CTaskDsp`, `CTaskMidiIn`, `CTaskMidiOut`, `CTaskMidiOutLegacy`, `CTaskFrameMsgRouter`.
- Input sources: `CSource`, `CSourcePedal`, `CSourceSlider`, `CSourceMidi`.
- Task short names (`0x67C14`): Panel, Ctrl, System, Prm, MidiIn, Dsp, LMidiOut, MidiOut.

## Useful debug strings (anchors)
| Offset | String |
|---|---|
| `0x25184` | `main() start.` |
| `0x67B10` | `milestone = %d` (referenced from `0x25B9C`) |
| `0x8818–0x8A34` | `Task:Setup/Suspend/Activate/StartEventLoop/RegistUserEvent` (`task_frame.cpp`) |
| `0xE908` | `ClkSeqState::ClkExt() : prev=%d, TEMPO=%d, COUNT=%d` (`assign\ctrl_midi_sync.cpp`) |
| `0xEA38` | `detect bpm = %d (%d ms)` |
| `0x67C50` | `%s::%s[%d]theTempo = %d, sLastTempo = %d, candidatetTempo = %d, numOfQueue = %d` |
| `0x1ED33` / `0x1ED50` / `0x1F29B` | `USBD MIDI: DISCONNECTED / CONNECTED / ERR: OVF` |
| `0x6154` | `VBUS Intr: ` `Attach` / `Detach` |
| `0x3287` | `Prte %d: @0x%08x: 0x%08x` |
| `0x65B0C` | `SetTempo` |

## Parameters
- IDs: MEMORY parameters `0x00+` (area 0), SYSTEM parameters `0x20 + offset` (area 2), volatile state area 3. Table at `0x600644F8`.
- Access: `0x60018688(acc, area, 0)` open, `0x60018636(acc, id, int*)` get, `0x6001865E(acc, id, value)` set, `0x600186CC(acc)` close.
- Change handlers: UI/MIDI tables at `0x600656BC` (area 0), `0x60065794` (area 2), `0x6006580C` (area 3), `0x60065848`.
- DSP handlers: 39 registrations made by the constructor around `0x60024BA8` through `0x600139E6(entry, fn, id)`. For example `0x20` (GUITAR/LINE) → `0x60007524`, `0x23` (Direct) → `0x60007168`, `0x1C` (Tap Time) → `0x60006F40`.

How a parameter change reaches the sound chip:
- `0x60006900(engine, _, id, value)` only queues it (`0x60012DDC`, `0x6001351C`). The handlers run later, in ID order, inside `0x60006AB8`, at the end of each message (calls at `0x60013040` and `0x60013222`; after a memory load at `0x60013144`).
- Only values that differ are sent. A clock that returns at the old tempo sends the TAP switch (`0x1B`) alone, without Tap Time (`0x1C`).
- There are two sound engines (objects via `0x601DA6A4`, selected one at `0x601DA6B4`). A memory load (`0x60013094`) switches engine, sends all parameters, then sets the motor at once (`0x600076DC`). TAP SETTING (`0x34`) goes to both engines, most others to the selected one.
- `0x1B` TAP switch, `0x1C` Tap Time, `0x1D` time mode the heads are set for, `0x26` TIME MODE, `0x34` TAP SETTING (0–5).

## Tape simulation in the sound chip
The sound chip's program is in the image: segment `{to 0xD80, length 0x217C, from 0x60028E80}` listed at `0x6002B08C`. Register numbers used by the ARM code are positions in it.
- The motor heads read a real tape loop of **95,000 units**. The tape moves v units per sample (48 kHz). The heads sit at distance register x 16384: 10000/20000/30000/40000, or 10000/16180/26179/42358 in mode 12, and twice that in LONG time mode. Delay in ms = distance / v / 48.
- Speed v: `0x6003D194` = 30000 / (48 x ms - 2), with ms from the knob table `0x6003F9D0` (549 to 164). So v = 1.14 to 3.81. Written by the knob code `0x6001A374`.
- v passes two filters in a row of 0.72 s each (`0x6003CB44`–`CB74`). That is the audible speed-up and slow-down; it takes about 3 s. `0x6001A888` skips them (4 ms wait).
- Register `0x6003CB84`: 0 = filtered speed (after a knob change), 1 = raw speed (after `0x6001A888`). Of the two filter outputs the larger one counts, so speeding up is quicker than slowing down.
- The chip keeps filter coefficients in 24 bits. The stock values then have a gain of about 0.974 (1.006 if the chip rounds), so the knob settles 1 to 3 % beside its table. Exact values with gain 1: `31/2^20` and `1 - 31/2^20`.
- Wow and flutter move the heads in tape units, so the slower the tape, the deeper they sound. Their rate (`0x6003D00C`–`D060`) and depth (`0x6003D07C`), and the tone, are set by the knob code for the knob's speed. The tap heads use the same wobble, but in time. A fixed part (`0x6003CD88`) is never changed.
- `0x6003D1CC` = NATURAL TWIST factor (1.5 while held), `0x6003D1B0` = smoothing (0.003 after TWIST, 1 after a knob change).
- Changing v while audio is on the tape bends the pitch, like a real machine. Moving a head makes it jump. Changing both plays old audio at a wrong pitch for one full delay.
- The tap heads are a separate, plain delay. Stock mutes them, changes their length and unmutes: that is the cut you hear when tapping.

## Panel LEDs
- Set one: `0x60003EC8(led, value)`. Set several: `0x60003EE6(led*, count, value)`. State table in internal RAM at `0x200405B8`, 0x18 bytes per LED. The driver itself is a 10 ms timer callback in fast RAM (`0x01008868`), which this dump does not contain.
- LED numbers: 0–3 mode, 4–7 and 12 MEMORY/MANUAL, 8/9 Tape, 10 LINE, 11 GUITAR, **13 TAP, 14 MEMORY switch, 15 ON/OFF switch**.
- Values: 0 = off, 1 = on, 2–10 = fixed blink patterns (table at `0x600735D4`), `0x0B` = tempo flash with its timing set through `0x60003F14`. Bits `0x20` and `0x80` are flags (`0x80` seems to restart the pattern).
- Play mode redraws LEDs 0–12 in `0x6001BE2C`. The footswitch LEDs are drawn by their own handlers: ON/OFF `0x6000EE20`, MEMORY `0x6000EFC0`, TAP `0x6000F0E0`.

## Reverb type
- `0x27` = SYSTEM type, `0x1E` = the memory's type (area 0), `0x35` = preference (0 SYSTEM, 1 MEMORY). Types: 0 SPRING, 1 HALL, 2 PLATE, 3 ROOM, 4 AMBIENCE.
- The DSP side keeps all three per reverb instance (`+0x48`, `+0x68`, `+0x88`) and `0x6000FC30` switches to the resulting type at once.
- Stock can also change it while playing (also in the Roland manual), but only when REVERB TYPE PREFERENCE is MEMORY: hold the MEMORY footswitch until its LED blinks (`0x6000EF4A` checks `0x35`, then opens screen 5), pick the type with the MEMORY button (`0x600116E0` steps `0x1E`), press the MEMORY footswitch to leave. That changes the current memory's own type only; it needs a memory write to survive a memory change. With preference SYSTEM (the default) nothing but the settings menu changes the type in stock. The patches do not touch this.
- Settings menu (hold TAP at power on): table `0x60060134`, 12 entries of 8 bytes in MODE SELECTOR order; the first byte is the parameter ID.

## Patches (`patches/`)
Status: built and emulated. On the real pedal, USB MIDI in normal boot is confirmed (2026-12-28: macOS sees it as a class-compliant device). The full build with all six patches (packed `RE-202.BIN` sha256 `08443e3c…`) works on the real pedal, all features included (confirmed by the owner, 2026-12-29). Not tested in long sessions yet. The current build (`2cabec73…`) differs from that one only in the shorter wait after a button press (patch 2, 250 instead of 400 ms) and has not run on the pedal yet.

`python3 patches/build.py` writes `patches/build/`: the patched plaintext (same length) and `edits.txt` (offset=hex). `patches/tests/run.sh` runs the emulator tests.

| Address | Bytes | Purpose |
|---|---|---|
| `0x6000E98C` | 236 | Patch 1 code. Replaces the end of the clock tick handler and its debug strings |
| `0x60014460` | 4 | Patch 1 hook in the Repeat Rate change handler |
| `0x6000E8C8` | 116 | Patch 2 code, in the space of removed debug prints |
| `0x6001BD62`, `0x6001BD86`, `0x6001BDD0`, `0x6001BDFA` | 4, 8, 8, 8 | Patch 2 hooks: 50 ms panel tick, MEMORY, INPUT and TAPE release |
| `0x6000E678` | 16 | Patch 3 code |
| `0x6000B50C` | 4 | Patch 3 hook in the MidiIn task setup |
| `0x60008818` | 108 | Patch 4 code, in the text of a removed debug print |
| `0x6001BF9C` | 14 | Patch 4 hook where play mode draws the GUITAR and LINE LEDs |
| `0x6001C11C` | 4 | Patch 4 hook when play mode starts: clears a leftover blink or first press |
| `0x60008980` | 180 | Patch 5 code, in the text of five removed debug prints |
| `0x6001BFCA` | 4 | Patch 5 hook where play mode draws the MANUAL/1–4 LEDs |
| `0x6001C524` | 4 | Patch 5 hook where a memory is about to be loaded: drops a waiting TAPE press |
| `0x60068000` | 3568 | Patch 6 code, in the unused part of a block of zeros (`0x60067CB0`, 12 KB, of which stock reads the first `0x2E0` bytes). At most `0x1000` |
| `0x60006D82`, `D9A` | 4 each | Patch 6 hooks: TAP switch, one per engine |
| `0x60007384` | 4 | Patch 6 hook: a memory was loaded |
| `0x6000745C`, `746E` | 4 each | Patch 6 hooks: TAP SETTING, one per engine |
| `0x60013040`, `0x60013222` | 4 each | Patch 6 hooks: end of a parameter message |
| `0x6001A392`, `0x6001A3BE`, `0x6001A448` | 4 each | Patch 6 hooks in the knob code: position for tone and wow/flutter, wow/flutter depth, motor speed |
| `0x6001A93C`, `0x6001B166` | 4 each | Patch 6 hooks: motor set at once (filters), NATURAL TWIST factor |
| `0x6001A520`, `0x6001A736`, `0x6001B258` | 4 each | Patch 6 hooks: head distances (knob, time mode, MODE SELECTOR) |
| `0x6001A836` | 4 | Patch 6 hook: new tap time |
| `0x6001B8CA`, `0x6001B936`, `0x6001B96C` | 4 each | Patch 6 hooks: settings menu (highest TAP SETTING, open, save) |
| `0x6001BF24` | 14 | Patch 6 hook where play mode draws the TAPE LEDs |
| `0x6006483C` | 4 | Parameter table: TAP SETTING may be 0–11 |
| `0x6000E676`, `E812`, `E840`, `E882` | 2, 2, 4, 2 | Skip five debug prints in the tempo smoother, to free the space |
| `0x600087E0` | 2 | Skip the `RegistUserEvent` debug print, to free its text |
| `0x600088CE`, `EC`, `0x6000890C`, `32`, `58` | 2 each | Skip five debug prints in the task set-up, to free their text |

1. **Subdivisions.** While MIDI clock is running, REPEAT RATE picks one of 13 equal zones: 1/64, 1/64., 1/32, 1/32., 1/16, 1/16., 1/8, 1/8., 1/4, 1/4., 1/2, 1/2., 1/1. Delays outside 50–1000 ms (2000 ms in LONG time mode) are halved or doubled until they fit. This needs the MIDI setting SYNC on AUTO (hold ON/OFF at power-on, MODE SELECTOR 12, MEMORY 1); the default is INTERNAL (parameter `0x2F` = 0). If the clock has been silent for about 3 seconds, the knob works as stock. The pedal has to measure one full beat (24 clocks) first, so the first synced delay is set one beat after the first clock; after that it is set again about every beat. It uses the stored REPEAT RATE of the current memory, which is the knob position in MANUAL. Known quirk, from the stock counting: MIDI Start/Stop do nothing here, so if the clock stops mid-beat and starts again later, the first measured beat includes the pause and the delay is wrong for about one beat (emulated: 656 ms instead of 250 ms at 120 BPM after 10 s).
2. **Double press on INPUT, TAPE and MEMORY.** A single press works as before (GUITAR/LINE, tape select, next memory), but 0.25 to 0.3 s after the button is released. A double press (second press begins within about 0.25 s of the release, released within 1 s) does something else: INPUT = Direct On/Off, TAPE = motor glide On/Off, MEMORY = next reverb type. A long press is unchanged. If a memory is loaded while a single TAPE press is waiting, the press is dropped; stock also ends up with the new memory's own tape setting. A knob, mode or tap change in the 0.3 s after a MEMORY press still goes to the old memory. The wait is `cmp r0, #250` (ms) in `p2_double_press.s`; it was 400 until 2026-12-29.
3. **USB MIDI.** Normal boot now starts the class-compliant USB MIDI port, using the same call as boot mode 3.
4. **Direct blink.** When the double press turns Direct on, the GUITAR and LINE LEDs blink together 4 times fast (100 ms on, 100 ms off); when it turns Direct off, 2 times slow (300 ms on, 300 ms off). A blink starts and ends with both LEDs dark, then the normal GUITAR/LINE display returns. The panel-lock display has priority. Changing Direct over MIDI does not blink, and in the 2 seconds after unlocking the panel, when all LEDs are lit, a blink can stay invisible.
5. **Reverb type cycle.** A MEMORY double press steps SPRING, HALL, PLATE, ROOM, AMBIENCE and back to SPRING. It changes the type in use: the SYSTEM one, or the current memory's when REVERB TYPE PREFERENCE is MEMORY (like a knob change, that needs a memory write to keep it). The matching LED (MANUAL, 1–4) flashes 4 times (100 ms on, 100 ms off) with the other memory LEDs dark, then the memory number shows again. Kept on purpose (2026-12-29), because the stock way does not work with one type for all memories.
6. **Motor glide (option).** With the option on, a tapped or clock-synced delay time is played by the motor heads, so a new tempo or subdivision speeds the tape up or slows it down like the REPEAT RATE knob (about 3 s), instead of muting and jumping.
   - **Switching:** TAPE double press. The TAPE LEDs blink 4 times fast = on, 2 times slow = off. Saved with the SYSTEM settings as TAP SETTING + 6. It survives a power cycle on the real pedal (seen 2026-12-29). **Before going back to stock firmware, turn the option off and wait 2 seconds** so it is saved. If you forget, stock treats the unknown value (6–11) as the default 0, head 1 quarter notes (code at `0x6001A73C`), until TAP SETTING is set again in its menu. With TAP SETTING at its default nothing changes.
   - **Range:** only the tape speed changes, the heads stay where they are. Speeds 0.2 to 5.72 are allowed (the knob uses 1.14 to 3.81): head 1 = 37 to 1041 ms in NORMAL and 73 to 2000 ms in LONG time mode. Other times mute and jump as in stock.
   - **One jump:** the first new time after switching on, after a time outside the range, or after NATURAL TWIST can still jump once. The silent tape first has to run at the right speed for one full delay.
   - **Tone, wow and flutter** follow the real tape speed, as they would with the knob at that speed (while the tap heads still play: the stock wobble depth). With the option off they follow the knob, as in stock.
   - **Slow times lose treble**, because the tape passes slower: noticeable for head 1 above about 400 ms in NORMAL. LONG time mode runs the tape twice as fast for the same time. If slow times sound bad, raise `V_MIN` in `p6_motor_glide.c` (0.5 = up to 417 ms in NORMAL); slower times then jump as in stock.
   - **Knob right after a jump:** turning REPEAT RATE within one delay after switching on, or after a jump, can play up to half a second at a wrong pitch.
   - Loading a memory starts at its time without a glide. With the option off, every write to the sound chip is the same as stock (emulated).

Patch 6 state: `0x60069000` (option, menu, then `0x18` bytes per engine), `0x60069060` = TAPE blink. **Do not use `0x6001FA5C` or `0x60023FAC` as free space:** they look unused but are constructors that run at start-up.

Run-time state sits in unused padding of the switch-state table (`0x601EB4D0`, 0x18 bytes per switch): `+4` (4 bytes) = time of a first press, `+0x14` (2 bytes) = blink. INPUT is entry 0 (`0x601EB4D4`, `0x601EB4E4`), TAPE entry 1 (`0x601EB4EC`, `0x601EB4FC` = reverb blink), MEMORY entry 2 (`0x601EB504`, first press only).

## Web page (`web/`)
`docs/index.html` is one self-contained page: a visitor picks the official `re202_sys_v110.zip` (or its `RE-202.BIN`) and gets a zip with the patched `RE-202.BIN` and `ROMINFO.TXT`. Everything happens in the browser; a content security policy blocks all connections.
- It holds only the XOR difference between the official and the patched file (4,164 program bytes and 4 checksum bytes at `0x10002C`). No Boss firmware, no keystream.
- It accepts only the official v1.10 file (SHA-256) and offers a download only if the result has the expected SHA-256.
- After changing a patch: run `patches/build.py`, then `python3 web/build_page.py <official RE-202.BIN>`. Edit `web/template.html`, never `index.html`. The pedal drawing is `web/pedal.svg`. A second argument (an already packed `RE-202.BIN`) makes it compare the result.
- Checked 2026-12-29 in Chromium and WebKit: the output is identical to a file packed separately from the same edits.

## To do
- [ ] **Wrong delay after a mid-beat clock restart** (postponed 2026-12-28). If MIDI clock stops mid-beat and starts again later, the pause is counted as part of the beat, so the delay is wrong for about one beat (656 ms instead of 250 ms at 120 BPM after 10 s).
  - Cause: the stock tick handler `0x6000E964` keeps its tick count (`0x601F1B38+8`) and window start (`+0x10`) across a pause. MIDI Start (`0x6000E60A`), Continue (`0x6000E564`) and Stop (`0x6000E608`) are empty functions.
  - Idea: when the gap since the previous clock is too long, set the count to 0 so a fresh beat starts. This needs the time of the last clock stored somewhere. Resetting on Start/Continue alone would miss gear that sends only clock.
  - Test: cold start, restart after a pause at the same and at a new tempo, tempo change without a pause, slow tempos (the gap limit must stay above the longest normal clock spacing).

## Open questions
- Patch 6: how tape speeds below 1.14 sound on the real pedal (probably darker).
- Whether USB in normal operation adds audible noise or affects audio timing.
- What USB Audio would need. The descriptors exist (mode 1), but no link between the USB audio stream and the DSP has been traced.
- What the ESC4 peripherals at `0x4000xxxx` and `0x5xxxxxxx` do.

# Boss RE-202 Space Echo firmware patcher

**[Open the firmware patcher](https://700evo.github.io/RE-202-firmware-patcher/)** · **[Support this project on Ko-fi](https://ko-fi.com/700evo)**

Use this web builder to generate a modified, unofficial version of the RE-202's v1.10 firmware. It runs entirely in
your browser: you pick your own copy of the official update, and it gives you a patched one to install over USB.

No Boss firmware is included in this repository, and no patched firmware file is published either.

Experimental: all features work on a real pedal, but it has not yet been tested in long sessions. Install at your own
risk. The pedal's original firmware update mode is untouched so you can easily and safely revert to stock firmware.

## Features

### Subdivisions on external MIDI clock
While the pedal is synced to external MIDI clock, the REPEAT RATE knob sets a specific subdivision: from 1/64 fully left
to a whole note fully right, each with a dotted version in between. In stock firmware, the tap tempo was fixed at 1/4 notes
of the incoming tempo.

Switch on clock sync first, because it is off by default: hold the ON/OFF footswitch while connecting power, turn MODE
SELECTOR to 12, press the MEMORY button until light 1 is on, then press ON/OFF.

### Tape speed effect for tap tempo
A new option to have the typical tape speed-up and slow-down effect when using tap tempo, and when changing subdivisions on
MIDI clock. Double-tap the TAPE button to switch it on or off. The TAPE LEDs blink 4 times fast for on, 2 times slow for off.

### Direct (dry) signal on/off
Double-tap the INPUT button. The GUITAR and LINE LEDs blink 4 times fast for on, 2 times slow for off.

### Switch reverb types
Double-tap the MEMORY button to cycle through all 5. The matching memory LED flashes 4 times: MANUAL is spring, 1 hall,
2 plate, 3 room, 4 ambience.

### USB MIDI
The USB port now works as a MIDI input and output whenever the pedal is on (absent in stock - the USB port is only used for
firmware updates). Fully class compliant, no driver needed.

One thing feels different: a single press of the INPUT, TAPE or MEMORY button acts 0.25 seconds later, because the pedal waits
for a possible second tap. The footswitches are not affected.

## Download & installation

1. Download the official v1.10 update (`re202_sys_v110.zip`) from
   [BOSS](https://www.boss.info/au/support/by_product/re-202/updates_drivers/b462da5b-e96d-4019-9131-bc4bdca55b68/).
2. Open the patcher: **https://700evo.github.io/RE-202-firmware-patcher/** (or download `docs/index.html` and open it from your
   computer, it works offline). Drop the zip on it and download the patched update.
3. Follow the install steps on the page. They also explain how to go back to the original firmware.

**Don't cut the power while MANUAL flashes rapidly.** If the update is interrupted, the pedal may no longer start and may need a
repair. For the RE-202 only: never install this on another product.

The page accepts only the official file, and offers a download only when the result has the expected checksum:

| `RE-202.BIN` | sha256 |
|---|---|
| official v1.10 | `3d375f0253784e72160c0d590a7edbb0139bf62144a984d958688d83d7dbc3eb` |
| patched | `2cabec73dec2324c6d7c0e8f63e2496efbb3e078e53b468b4c5da61afafdd4f7` |

## Building from source

You only need this to change the patches. Two files are not included, and you have to bring them yourself:

- the official `RE-202.BIN` v1.10, from the zip above
- `RE-202_APP_plaintext_v110.bin`: the decrypted program part of v1.10 (513,424 bytes, sha256
  `0ff7229a0c1736ac5bb5d75db612a2b8ae98306422083b7a2a6324e0df28df7c`), placed in the main folder

Tools: Python 3 and `clang` (made with Apple clang 21; another version can give different code, and so another checksum).

```
python3 patches/build.py
python3 web/build_page.py /path/to/official/RE-202.BIN
```

The first command builds the patches and stops if anything in the original is not as expected. The second makes
`docs/index.html`. To change the page itself, edit `web/template.html`.

### Tests
The tests run the patched code in the emulator of [Ghidra](https://ghidra-sre.org) (12.1.4, with JDK 21). Import the decrypted
file once:

```
mkdir ghidra
$GHIDRA/support/analyzeHeadless ghidra RE202 -import RE-202_APP_plaintext_v110.bin -loader BinaryLoader -loader-baseAddr 0x60000000 -processor ARM:LE:32:Cortex -noanalysis
```

Then run `bash patches/tests/run.sh`. `GHIDRA` is the folder that holds `support/analyzeHeadless`; set `JAVA_HOME` too if you
did not install both with Homebrew. The last line must say `fails 0`.

### Layout
- `docs/index.html` - the web page, served by GitHub Pages. It holds only the difference between the official and the patched file
- `web/` - the page's source and the script that makes it
- `patches/` - the patches (ARM assembly and C), `build.py`, and the emulator tests in `tests/`
- `NOTES.md` - how the firmware works, where each patch sits, and the to-do list

## Licence
`LICENSE` - GNU General Public License v3; the author's own code is GPL-3.0-or-later.

This is an unofficial project, not made or supported by BOSS or Roland, and their names belong to them.

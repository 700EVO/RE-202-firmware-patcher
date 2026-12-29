#!/bin/bash
# Emulates the patched code in Ghidra's emulator (run build.py first). The parts do not depend on each other. Eight Ghidras,
# each with its own temporary copy of the project (Ghidra locks a project), take them from one list, slowest first.
# Last line = total checks / fails; exit code 1 if anything failed or a part did not finish.
# run.sh 9 14 = only these parts. IMG=<absolute path> = test another image.
export P="$(cd "$(dirname "$0")/../.." && pwd)" T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
cd "$T"   # not in patches/tests: Ghidra would pick up the script there
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export GHIDRA="${GHIDRA:-$(ls -d /opt/homebrew/Cellar/ghidra/*/libexec 2>/dev/null | tail -1)}"   # folder that holds support/analyzeHeadless
export PARTS="${*:-14 15 18 10 17 19 20 9 8 12 11 13 5 7 3 4 1 2 6 16}"
N=$(echo $PARTS | wc -w | tr -d ' ')
work() { n=w$1
  mkdir -p "$T/$n/scripts" && cp -R "$P/ghidra" "$T/$n/ghidra" && rm -f "$T/$n/ghidra/"*.lock* && cp "$P/patches/tests/EmuTest.java" "$T/$n/scripts/"
  "$GHIDRA/support/analyzeHeadless" "$T/$n/ghidra" RE202 -process RE-202_APP_plaintext_v110.bin \
    -noanalysis -readOnly -scriptPath "$T/$n/scripts" -postScript EmuTest.java \
    "$P/RE-202_APP_plaintext_v110.bin" "${IMG:-$P/patches/build/RE-202_APP_plaintext_v110_patched.bin}" "$T" $PARTS > "$T/$n/log.txt" 2>&1; }
export -f work
seq $((N < 8 ? N : 8)) | xargs -P 8 -I{} bash -c 'work {}'
for n in $(echo $PARTS | tr ' ' '\n' | sort -n); do cat "$T/report$n.txt" 2>/dev/null || { echo "part $n: NO REPORT"; tail -30 "$T"/w*/log.txt; }; done | tee "$T/all.txt"
sort -k4 -rn "$T/times.txt" | head -5
awk -v w="$N" '/^part [0-9]+: checks/{c+=$4;f+=$6;n++} END{print "checks "c"  fails "f+0"  parts "n+0"/"w; exit !(n==w&&f==0)}' "$T/all.txt"

@ RE-202 v1.10 patch 3: start the class-compliant USB MIDI port in normal boot mode.
@ Blob at 0x6000E678 (max 34 bytes): dead code after print 1 of 0x6000E60C is skipped (see build.py).
@ Stock starts USB only in boot modes 2 and 3; this makes boot mode 0 do what mode 3 does.
        .syntax unified
        .thumb
        .text
        .equ ORG,          0x6000E678
        .equ USB_START,    0x60014100   @ (mode) 0 = class-compliant MIDI only
        .equ TASK_NORMAL,  0x6000B518   @ MidiIn task setup, normal boot mode
        .equ TASK_OTHER,   0x6000B510   @ MidiIn task setup, boot-mode compare chain
#define ABS(x) (base + ((x) - ORG))
base:
@ entered from 0x6000B50C (r4 = task); replaces "ldr r0,[r4,#0x30]; cbz r0,normal"
usb_hook:
        ldr     r0, [r4, #0x30]         @ boot mode
        cbnz    r0, 1f
        bl      ABS(USB_START)          @ r0 = 0
        b.w     ABS(TASK_NORMAL)
1:      b.w     ABS(TASK_OTHER)

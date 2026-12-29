@ RE-202 v1.10 patch 2, blob at 0x6000E8C8 (max 156 bytes, ends before 0x6000E964).
@ The space is the literal/string pool of the debug prints removed from 0x6000E60C (see build.py).
@ Double press of three panel buttons. A single press is carried out 0.25 to 0.3 s later.
@   INPUT  (switch 0): single = GUITAR/LINE    double = Direct On/Off (patch 4)
@   TAPE   (switch 1): single = tape 1/2       double = motor glide On/Off (patch 6)
@   MEMORY (switch 2): single = next memory    double = next reverb type (patch 5)
@ What each press does is in patch 6: on_single(switch), on_double(switch).
        .syntax unified
        .thumb
        .text
        .equ ORG,          0x6000E8C8
        .equ NOW_MS,       0x6001635A   @ () -> u64 milliseconds
        .equ SW0,          0x601EB4D0   @ switch state, 0x18 bytes each: u8 pressed +0, u64 time +8, u8 long +0x10
        .equ PENDING,      4            @ unused padding in the entry: time stamp of a first press, 0 = none
#define ABS(x) (base + ((x) - ORG))

base:
@ ---- short press released, panel not locked (called from 0x6001BD86, 0x6001BDD0, 0x6001BDFA). r0 = switch 0-2
button_release:
        push    {r4, r5, r6, lr}
        mov     r5, r0
        ldr     r4, =SW0
        add     r0, r0, r0, lsl #1
        add     r4, r4, r0, lsl #3      @ + 0x18 * switch
        bl      ABS(NOW_MS)
        orr     r0, r0, #1              @ never 0
        ldr     r2, [r4, #PENDING]
        cbz     r2, 1f
        subs    r2, r0, r2
        cmp     r2, #1000               @ the tick keeps PENDING only if this press began within about 0.25 s,
                                        @ so a slow second press still counts. Older: forgotten press, start over
        bhi     1f
        movs    r0, #0
        str     r0, [r4, #PENDING]
        mov     r0, r5
        pop.w   {r4, r5, r6, lr}
        b.w     ABS(ON_DOUBLE)
1:      str     r0, [r4, #PENDING]
        pop     {r4, r5, r6, pc}

@ ---- every 50 ms while in play mode (replaces the branch at 0x6001BD62)
panel_tick:
        push    {r4, r5, r6, lr}
        ldr     r4, =SW0
        movs    r5, #0
1:      ldr     r0, [r4, #PENDING]
        cbz     r0, 2f
        ldrb    r1, [r4]                @ button held right now? wait for its release
        cbnz    r1, 2f
        bl      ABS(NOW_MS)
        ldr     r2, [r4, #PENDING]
        subs    r0, r0, r2              @ may be -1 because of the |1
        cmp     r0, #250
        blt     2f
        movs    r1, #0
        str     r1, [r4, #PENDING]
        cmp     r0, #1000               @ stale (another panel mode was active): drop it
        bgt     2f
        mov     r0, r5
        bl      ABS(ON_SINGLE)
2:      adds    r4, #0x18
        adds    r5, #1
        cmp     r5, #3
        bne     1b
        pop.w   {r4, r5, r6, lr}
        b.w     ABS(BLINK_TICK)         @ patches 4, 5 and 6, then the stock handler 0x60003850

        .balign 4
        .ltorg

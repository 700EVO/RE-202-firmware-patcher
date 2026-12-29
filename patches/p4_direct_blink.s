@ RE-202 v1.10 patch 4, blob at 0x60008818 (max 124 bytes, ends before 0x60008894).
@ The space is the string pool of the "Task:RegistUserEvent" debug print, skipped at 0x600087E0.
@ When the INPUT double press toggles Direct, the GUITAR and LINE LEDs blink together:
@   Direct turned on:  4 fast flashes (100 ms on, 100 ms off)
@   Direct turned off: 2 slow flashes (300 ms on, 300 ms off)
@ One of the two LEDs is normally lit, so a blink starts and ends with both dark: every flash shows
@ on both LEDs. Then the normal GUITAR/LINE display returns.
        .syntax unified
        .thumb
        .text
        .equ ORG,          0x60008818
        .equ PANEL_ENTER,  0x6000ABFC   @ (panel*, 50), stock call at 0x6001C11C when play mode starts
        .equ PENDING,      0x601EB4D4   @ patch 2: time stamp of the first press, INPUT; TAPE's is 0x18 further
        .equ BLINK,        0x601EB4E4   @ 2 bytes of unused padding in switch 0's state entry:
                                        @ +0 ticks left (0 = idle), +1 ticks per phase
        .equ TBLINK,       0x60069060   @ patch 6: the same for the TAPE LEDs
        .equ P_DIRECT,     0x23         @ SYSTEM: Direct On/Off
        @ phase = (left - 1) / per_phase, odd = lit. Ticks are 50 ms.
        .equ BLINK_ON,     (2 << 8) | (9 * 2)   @ 9 phases of 100 ms: 4 flashes
        .equ BLINK_OFF,    (6 << 8) | (5 * 6)   @ 5 phases of 300 ms: 2 flashes
#define ABS(x) (base + ((x) - ORG))

base:
@ ---- INPUT double press (called from patch 2)
direct_toggle:
        push    {r4, lr}
        movs    r0, #2                  @ area SYSTEM
        movs    r1, #P_DIRECT
        movs    r2, #1
        bl      ABS(PARAM_STEP)         @ patch 5, returns the new value
        movw    r1, #BLINK_OFF
        cbz     r0, 1f
        movw    r1, #BLINK_ON
1:      ldr     r3, =BLINK
        strh    r1, [r3]                @ restarts a blink that is still running
        pop     {r4, pc}

@ ---- every 50 ms in play mode, tail-called by patch 2's panel_tick
blink_tick:
        ldr     r3, =BLINK
        ldrb    r2, [r3]
        cbz     r2, 1f
        subs    r2, #1
        strb    r2, [r3]
1:      b.w     ABS(REVERB_TICK)        @ patches 5 and 6, then the stock handler 0x60003850

@ ---- called from the play-mode LED redraw at 0x6001BF9C. in: r0 = GUITAR/LINE value
@      out: r1 = GUITAR LED, r4 = LINE LED (r4 is free there)
blink_leds:
        clz     r1, r0
        lsrs    r1, r1, #5              @ GUITAR is lit when the value is 0
        eor     r4, r1, #1              @ LINE is the opposite
        ldr     r3, =BLINK
        ldrb    r0, [r3]
        cbz     r0, 1f
        subs    r0, #1
        ldrb    r2, [r3, #1]
        udiv    r0, r0, r2
        and     r1, r0, #1              @ both LEDs follow the phase
        mov     r4, r1
1:      bx      lr

@ ---- play mode starts: forget a half-finished press or blink, then the stock call (r0, r1 kept)
panel_enter:
        ldr     r3, =PENDING
        movs    r2, #0
        str     r2, [r3]
        strh    r2, [r3, #(BLINK - PENDING)]
        str     r2, [r3, #0x18]         @ the same two for TAPE and the reverb blink
        strh    r2, [r3, #(0x18 + BLINK - PENDING)]
        str     r2, [r3, #0x30]         @ MEMORY's first press
        ldr     r3, =TBLINK
        strh    r2, [r3]
        b.w     ABS(PANEL_ENTER)
        .balign 4
        .ltorg

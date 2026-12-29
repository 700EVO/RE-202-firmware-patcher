@ RE-202 v1.10 patch 5, blob at 0x60008980 (max 212 bytes, ends before 0x60008A54).
@ The space is the string pool of five debug prints in the task set-up 0x600088C8, skipped by build.py.
@ MEMORY double press = next reverb type: SPRING, HALL, PLATE, ROOM, AMBIENCE, SPRING ...
@ It changes the type that is in use: SYSTEM 0x27, or the current memory's 0x1E when REVERB TYPE
@ PREFERENCE (0x35) is MEMORY. The matching LED (MANUAL, 1-4) then flashes 4 times, 100 ms on /
@ 100 ms off, with the other memory LEDs dark; it starts and ends dark, then the memory shows again.
        .syntax unified
        .thumb
        .text
        .equ ORG,          0x60008980
        .equ ACC_RW_CTOR,  0x60018688   @ (acc[0x50], area, 0)
        .equ ACC_GET,      0x60018636   @ (acc*, id, int*)
        .equ ACC_SET,      0x6001865E   @ (acc*, id, value)
        .equ ACC_DTOR,     0x600186CC   @ (acc*)
        .equ ACC_RO_CTOR,  0x6001846A   @ (acc[0x10], area, 0), no destructor
        .equ ACC_RO_GET,   0x60018442   @ (acc*, id, int*)
        .equ TAPE_PENDING, 0x601EB4EC   @ patch 2: time stamp of a first TAPE press. MEMORY's is 0x18 further
        .equ RBLINK,       0x601EB4FC   @ 2 bytes of unused padding in switch 1's state entry:
                                        @ +0 ticks of 50 ms left (0 = idle), +1 reverb type
        .equ TICKS,        9 * 2        @ 9 phases of 2 ticks, phase = (left - 1) / 2, odd = lit: 4 flashes
#define ABS(x) (base + ((x) - ORG))

base:
@ ---- parameter to its next value, max -> 0. r0 = area, r1 = id, r2 = max. Returns the new value
param_step:
        push    {r4, r5, lr}
        sub     sp, #0x5C
        mov     r4, r1
        mov     r5, r2
        mov     r1, r0
        movs    r2, #0
        mov     r0, sp
        bl      ABS(ACC_RW_CTOR)
        add     r2, sp, #0x50
        mov     r1, r4
        mov     r0, sp
        bl      ABS(ACC_GET)
        ldr     r2, [sp, #0x50]
        cmp     r2, r5
        ite     lt
        addlt   r5, r2, #1
        movge   r5, #0
        mov     r2, r5
        mov     r1, r4
        mov     r0, sp
        bl      ABS(ACC_SET)
        mov     r0, sp
        bl      ABS(ACC_DTOR)
        mov     r0, r5
        add     sp, #0x5C
        pop     {r4, r5, pc}

@ ---- MEMORY double press (called from patch 6)
reverb_next:
        push    {lr}
        sub     sp, #0x1C
        movs    r2, #0
        movs    r1, #2
        mov     r0, sp
        bl      ABS(ACC_RO_CTOR)
        add     r2, sp, #0x10
        movs    r1, #0x35               @ REVERB TYPE PREFERENCE: 0 = SYSTEM, 1 = MEMORY
        mov     r0, sp
        bl      ABS(ACC_RO_GET)
        ldr     r3, [sp, #0x10]
        movs    r0, #2
        movs    r1, #0x27               @ SYSTEM reverb type
        cbz     r3, 1f
        movs    r0, #0
        movs    r1, #0x1E               @ the current memory's reverb type
1:      movs    r2, #4
        bl      param_step
        lsls    r0, r0, #8
        adds    r0, #TICKS
        ldr     r3, =RBLINK
        strh    r0, [r3]                @ restarts a blink that is still running
        add     sp, #0x1C
        pop     {pc}

@ ---- every 50 ms in play mode, tail-called by patch 4's blink_tick
reverb_tick:
        ldr     r3, =RBLINK
        ldrb    r2, [r3]
        cbz     r2, 1f
        subs    r2, #1
        strb    r2, [r3]
1:      b.w     ABS(TAPE_TICK)          @ patch 6, then the stock handler 0x60003850

@ ---- replaces the call at 0x6001BFCA in the play-mode LED redraw, which reads the memory number
@      (0 = MANUAL, 1-4) into *r2 and lights the LED that matches it. During a blink it gets the
@      reverb type or, in dark phases, a number that matches none
memory_leds:
        push    {r4, lr}
        mov     r4, r2
        bl      ABS(ACC_RO_GET)
        ldr     r3, =RBLINK
        ldrb    r0, [r3]
        cbz     r0, 1f
        subs    r0, #1
        ldrb    r1, [r3, #1]
        lsls    r0, r0, #30             @ sign = bit 1 = odd phase
        it      pl
        movpl   r1, #0xFF
        str     r1, [r4]
1:      pop     {r4, pc}

@ ---- called from 0x6001C524, when a memory is about to be loaded (button, footswitch, MIDI). Stock would have
@      toggled the tape in the old memory at once and then lost that edit by loading, so a waiting TAPE press
@      is dropped; otherwise it would land in the new memory. The same goes for a waiting MEMORY press, which
@      would step on from the new memory. r0 = vtable, r4 = memory number, both kept
memory_load:
        ldr     r2, =TAPE_PENDING
        movs    r1, #0
        str     r1, [r2]
        str     r1, [r2, #0x18]
        mov     r1, r4                  @ the two instructions that were replaced
        ldr     r2, [r0, #0x10]
        bx      lr
        .balign 4
        .ltorg

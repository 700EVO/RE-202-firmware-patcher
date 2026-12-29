@ RE-202 v1.10 patch 1: MIDI-clock subdivisions selected by the Repeat Rate knob.
@ Blob is placed at 0x6000E98C and replaces the stock "fold period / write Tap Time / log"
@ tail of the clock tick handler (0x6000E964) plus its debug strings (ends 0x6000EA84).
@ Bytes 0x6000E996..0x6000E9A1 are reproduced unchanged (they are branch targets).
        .syntax unified
        .thumb
        .text
        .equ ORG,          0x6000E98C
        .equ ACC_RW_CTOR,  0x60018688   @ (acc*, area, 0) -> acc*
        .equ ACC_GET,      0x60018636   @ (acc*, id, int*)
        .equ ACC_SET,      0x6001865E   @ (acc*, id, value)
        .equ ACC_DTOR,     0x600186CC   @ (acc*)
        .equ NOW_MS,       0x6001635A   @ () -> u64 milliseconds
        .equ SYNC_OBJ,     0x601F1B38   @ MIDI clock sync state object
        .equ OBS_CONT,     0x60014464   @ stock Repeat Rate observer, after its prologue
        .equ P_REPEAT,     0x02         @ MEMORY: Repeat Rate (0..127)
        .equ P_TAPSW,      0x1B         @ MEMORY: TAP switch
        .equ P_TAPTIME,    0x1C         @ MEMORY: Tap Time (ms)
        .equ P_TIMEMODE,   0x26         @ SYSTEM: Time Mode (0 = Normal 1000 ms, 1 = Long 2000 ms)
#define ABS(x) (base + ((x) - ORG))

base:
@ ---- 0x6000E98C: after the smoother has updated obj+0x18 (r5 = obj, r6 = 0)
        ldr     r0, [r5, #0x18]         @ quarter-note period, ms
        bl      apply                   @ apply() ignores period <= 0
        b       L_reset                 @ -> 0x6000E99E (clear tick count, return)
        nop
@ ---- 0x6000E996: stock bytes, unchanged
        strd    r0, r1, [r5, #0x10]
L_ret:  add     sp, #0x150
        pop     {r4, r5, r6, pc}
L_reset:
        str     r6, [r5, #0x8]
        b       L_ret

@ ---- 0x6000E9A2: apply(period) -> sets Tap Time = fold(period * div(RepeatRate)), TAP = 1
apply:
        push    {r4, r5, r6, lr}
        sub     sp, #0x58               @ accessor at sp (0x50 B), value slot at sp+0x50
        subs    r4, r0, #0
        ble     a_out
        @ Time Mode -> max delay (r6)
        movs    r2, #0
        movs    r1, #2
        mov     r0, sp
        bl      ABS(ACC_RW_CTOR)
        movs    r0, #0
        str     r0, [sp, #0x50]
        add     r2, sp, #0x50
        movs    r1, #P_TIMEMODE
        mov     r0, sp
        bl      ABS(ACC_GET)
        ldr     r5, [sp, #0x50]
        mov     r0, sp
        bl      ABS(ACC_DTOR)
        movw    r6, #1000
        cbz     r5, 1f
        lsls    r6, r6, #1
1:      @ Repeat Rate -> division factor (x32)
        movs    r2, #0
        mov     r1, r2
        mov     r0, sp
        bl      ABS(ACC_RW_CTOR)
        movs    r0, #63
        str     r0, [sp, #0x50]
        add     r2, sp, #0x50
        movs    r1, #P_REPEAT
        mov     r0, sp
        bl      ABS(ACC_GET)
        ldr     r0, [sp, #0x50]
        cmp     r0, #127
        bls     2f
        movs    r0, #127
2:      movs    r1, #13
        muls    r0, r1, r0
        lsrs    r0, r0, #7              @ zone 0..12
        adr     r1, divtab
        ldrb    r0, [r1, r0]
        muls    r4, r0, r4
        lsrs    r4, r4, #5              @ ms = period * factor / 32
        bne     3f
        movs    r4, #1
3:      cmp     r4, r6                  @ fold down by octaves
        bls     4f
        lsrs    r4, r4, #1
        b       3b
4:      cmp     r4, #50                 @ fold up by octaves
        bhs     5f
        lsls    r4, r4, #1
        b       4b
5:      mov     r2, r4
        movs    r1, #P_TAPTIME
        mov     r0, sp
        bl      ABS(ACC_SET)
        movs    r2, #1
        movs    r1, #P_TAPSW
        mov     r0, sp
        bl      ABS(ACC_SET)
        mov     r0, sp
        bl      ABS(ACC_DTOR)
a_out:  add     sp, #0x58
        pop     {r4, r5, r6, pc}

@ ---- rr_hook: entered from the Repeat Rate observer (0x60014460) via b.w
rr_hook:
        push    {r4, lr}
        ldr     r4, =SYNC_OBJ
        ldr     r0, [r4, #0]            @ sync state: 0 = none, 1/2 = clock source
        cbz     r0, h_free
        ldr     r0, [r4, #0x18]         @ period must be valid
        cmp     r0, #0
        ble     h_free
        bl      ABS(NOW_MS)
        ldr     r1, [r4, #0x10]         @ time the current 24-tick window started
        subs    r0, r0, r1
        movw    r1, #3000
        cmp     r0, r1
        bhi     h_free                  @ clock went quiet -> stock behaviour
        ldr     r0, [r4, #0x18]
        bl      apply
        pop     {r4, pc}
h_free: pop     {r4, lr}
        push    {lr}                    @ stock prologue of 0x60014460
        sub     sp, #0x54
        b.w     ABS(OBS_CONT)

        .balign 4
divtab: @ factor x32: 1/64 1/64. 1/32 1/32. 1/16 1/16. 1/8 1/8. 1/4 1/4. 1/2 1/2. 1/1
        .byte   2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128
        .balign 4
        .ltorg
end_blob:

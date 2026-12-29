/* RE-202 v1.10 patch 6, blob at 0x60068000 (max 0x1000 bytes), state at 0x60069000.
 * The space is the unused part of a 12 KB block of zeros at 0x60067CB0: the firmware only reads its first
 * 0x2E0 bytes (a source of zeros for clearing sound-chip memory).
 *
 * MOTOR GLIDE (option, switched by a TAPE double press; saved with the SYSTEM settings as "TAP SETTING + 6").
 * Stock has two sets of play heads: motor heads (REPEAT RATE knob; the delay glides like tape) and tap heads
 * (tapped or clock-synced time; the delay is muted and jumps). With the option on, a tapped time is played by the
 * motor heads: it only sets the motor speed, with the firmware's own formula for the knob (0x6001A410):
 *     v = 30000 / (48 x ms - 2),  ms = delay of head 3 in NORMAL time mode
 * The sound chip simulates a tape loop of 95000 units that moves v units per sample (48 kHz) under heads at
 * 10000 / 20000 / 30000 / 40000 units (mode 12: 10000 / 16180 / 26179 / 42358; twice that in LONG time mode).
 * It lets v follow slowly (two filters of 0.72 s): that is the audible glide. So the heads must stay where they
 * are while they sound, and after a jump of the speed the tape needs one full delay before it plays right again.
 * The knob uses v = 1.14 to 3.81. Here 0.2 to 5.72 is allowed; for other times the tap heads play, as in stock.
 * The tap heads are always kept right by the stock code, also while they are silent.
 * Tone, wow and flutter: the stock knob code (KNOB_SET) sets them from the knob position. While a tapped time drives the
 * motor it gets the position that belongs to the real speed instead (knob_hook). The depth of wow and flutter is in tape
 * units, so below the knob's slowest speed it is made smaller with the speed (depth_hook): the pitch wobble that WOW & FLUTTER
 * sets stays the same. A fixed part made by the sound chip itself (register 0x6003CD88) is left alone. The tap heads use
 * the same depth, but in time: they get the stock value.
 * Filters: the sound chip cuts their coefficients to 24 bits. The stock values then have a gain of 0.974 (or 1.006 if it
 * rounds), so the knob settles 1 to 3 % beside its table: nobody notices, but a tapped time has to be exact. While the
 * motor is ours, coef() writes values that fit in 24 bits and have a gain of exactly 1.
 * All *_hook functions for the sound run in the sound task, like the stock code they are called from. */
typedef unsigned u32; typedef unsigned char u8;
typedef struct obj { int w[15]; } obj;                 /* tape engine: 0x3C bytes */
#define MODE   w[4]                                    /* 0..11, MODE SELECTOR; -1 = not set yet */
#define TMODE  w[6]                                    /* TIME MODE of the system: 0 = NORMAL, 1 = LONG */
#define TMCOPY w[7]                                    /* time mode the head distances are set for */
#define TAPSET w[9]
#define KNOB   w[10]
#define KNOB0  w[11]                                   /* knob without NATURAL TWIST (which sets KNOB to 127) */
#define FN(a, ret, ...) ((ret (*)(__VA_ARGS__))((a) | 1))
#define REG(v, o, r)       FN(0x60014C34, void, float, obj *, u32)(v, o, r)              /* set at once */
#define RAMP(v, o, s)      FN(0x6001503E, void, float, obj *, u32, int, int)(v, o, s, 3, 0)   /* short ramp */
#define KNOB_SET(o, p, k)  FN(0x6001A374, void, obj *, int, int)(o, p, k)
#define TAP_RECALC(o)      FN(0x6001A73C, void, obj *)(o)
#define TAP_MUTE(o)        FN(0x6001B280, void, obj *)(o)            /* fade the tap heads out and wait for it */
#define SNAP(o)            FN(0x6001A888, void, obj *)(o)            /* motor to its speed at once */
#define STOCK_SCALES(o, t) FN(0x6001AB0C, void, obj *, int)(o, t)
#define STOCK_TAPSET(o, p, v) FN(0x6001A5F0, void, obj *, int, int)(o, p, v)
#define STOCK_SELECT(o, v) FN(0x6001AD78, void, obj *, int, int)(o, 0, v)   /* fade to the motor heads (0) or tap heads (1) */
#define STOCK_SNAP(t, b)   FN(0x6001125C, void, void *, int)(t, b)
#define NOW_MS()           ((u32)FN(0x6001635A, unsigned long long, void)())
#define R_GLIDE   0x6003CB84u                          /* 0 whenever the knob moves the motor, 1 after SNAP */
#define COEF(n)   (0x6003CB44u + 16 * (n))             /* the two filters: x[n], y[n-1], x[n], y[n-1] */
#define S_DEPTH   0x6003D07Cu                          /* depth of wow and flutter */
#define S_SPEED   0x6003D194u                          /* motor speed v */
#define S_SMOOTH  0x6003D1B0u                          /* 1 = normal, 0.003 = left behind by NATURAL TWIST */
#define KNOB_MS   ((const int *)0x6003F9D0)            /* 549 ... 164 for knob 0 ... 127 */
#define RATIO     ((const int (*)[4])0x6003F9B0)       /* head distances: modes 1-11, mode 12 */
#define ENGINE(n) (**(obj ***)(0x601DA6A4 + 4 * (n)))
#define CURRENT   (*(const u32 *)0x601DA6B4)           /* selected engine, 0 / 1 */

enum { SEL_UNKNOWN, SEL_MOTOR, SEL_TAP };
typedef struct {
    u8 owned;                                          /* the motor belongs to the tapped time, not to the knob */
    u8 tap, sel, fresh, pending;                       /* TAP switch; heads that sound; memory just loaded; see flush_hook */
    u8 twist;                                          /* NATURAL TWIST is held */
    u8 k, pad;                                         /* knob position that tone, wow and flutter are set for */
    float t, m, v;                                     /* tapped time; 1 or 2 = heads as in NORMAL or LONG; speed */
    u32 stamp;                                         /* since when the tape runs at v (only used while the tap heads play) */
} state;
typedef struct { int option, menu, pad[2]; state e[2]; int free[8]; } globals;     /* 0x60 bytes; TBLINK follows */
#define G ((volatile globals *)0x60069000)
typedef volatile state st;
_Static_assert(sizeof(globals) == 0x60, "TBLINK is at 0x60069060");

#define V_MIN      0.2f
#define V_MAX      5.72f                               /* the knob at maximum with NATURAL TWIST */
#define V_KNOB_MIN 1.1385f                             /* knob at 0: 30000 / (48 * 549 - 2) */

static st *find(obj *o) {
    if (o == ENGINE(0)) return &G->e[0];
    if (o == ENGINE(1)) return &G->e[1];
    return 0;
}
/* distance of the farthest head that plays in this mode, head 1 = 1 */
static float farthest(obj *o) {
    int m = o->MODE, n = 0;
    if (m == 1 || m == 3) n = 1;
    else if (m == 2 || (m >= 4 && m <= 6)) n = 2;
    else if (m >= 7) n = 3;
    return RATIO[m >= 11][n] / 10000.0f;
}
/* speed that gives head 1 a delay of t ms, heads at m */
static float speed(float t, float m) { return 30000.0f / (144.0f * t / m - 2.0f); }
static int fits(float t, float m) { float v = speed(t, m); return v >= V_MIN && v <= V_MAX; }
static int twisting(obj *o) { return o->KNOB != o->KNOB0; }
static float heads_of(obj *o) { return o->TMCOPY > 0 ? 2.0f : 1.0f; }
static void scales(obj *o, st *s) {
    const int *r = RATIO[o->MODE >= 11];
    for (int n = 0; n < 4; n++) REG(s->m * r[n] / 16384.0f, o, 0x6003CAF4 + 16 * n);
}
/* NATURAL TWIST pulls the motor to the knob's maximum: the stock code then calls KNOB_SET with 127. With the knob at 127
 * already there is no difference between KNOB and KNOB0 */
static int held(obj *o, st *s) { return twisting(o) || (s->twist && o->KNOB == 127); }
static void coef(obj *o, int exact) {
    float x = exact ? 0x1.fp-16f : 0x1.e3246p-16f;     /* 31 / 2^20, stock 2.879751e-05 */
    float y = exact ? 0x1.fffc2p-1f : 0x1.fffc3ap-1f;  /* 1 - 31 / 2^20, stock 0.9999712 */
    for (int n = 0; n < 4; n += 2) { REG(x, o, COEF(n)); REG(y, o, COEF(n + 1)); }
}
static void own(obj *o, st *s) {
    if (s->owned) return;
    s->owned = 1;
    coef(o, 1);
}
/* knob position whose speed is nearest to v */
static int position(float v) {
    int ms = (int)((30000.0f / v + 2.0f) / 48.0f + 0.5f), best = 0, d = 1 << 30;
    for (int k = 0; k < 128; k++) {
        int e = KNOB_MS[k] - ms;
        if (e < 0) e = -e;
        if (e < d) { d = e; best = k; }
    }
    return best;
}
static float depth(obj *o, st *s) {
    int motor = s->sel == SEL_MOTOR;
    float f = 1.0f - 0.6f * (motor ? s->k : o->KNOB) / 127.0f;        /* stock formula, 0x6001A396 */
    return motor && s->v < V_KNOB_MIN ? f * (s->v / V_KNOB_MIN) : f;
}
/* motor to the tapped time: what the stock knob code sends to the motor */
static void drive(obj *o, st *s, float t) {
    int k, d;
    s->v = speed(t, s->m);
    k = position(s->v); d = k - s->k;
    if (held(o, s)) s->k = k;                          /* full speed until TWIST is released, then speed_hook gives s->v */
    else if (d > 2 || d < -2) {
        int tm = o->TMCOPY;
        s->k = k;
        KNOB_SET(o, 1, o->KNOB);                       /* -> knob_hook, depth_hook, speed_hook, scales_hook */
        o->TMCOPY = tm;
    } else {                                           /* a clock that wobbles: leave the tone filters alone */
        REG(0.0f, o, R_GLIDE);
        RAMP(depth(o, s), o, S_DEPTH);
        RAMP(s->v, o, S_SPEED);
    }
    if (!s->twist) RAMP(1.0f, o, S_SMOOTH);
}
/* the motor goes back to the knob */
static void release(obj *o, st *s) {
    if (!s->owned) return;
    s->owned = 0;
    coef(o, 0);
    KNOB_SET(o, 1, o->KNOB);
}
/* The tap heads play t. Bring the silent motor heads to the same time, so that a next time can start from there */
static void shadow(obj *o, st *s, float t, float old) {
    float d = t - old;
    if (d < 0) d = -d;
    if (s->owned && fits(t, s->m) && d < 0.03f * t) { drive(o, s, t); return; }   /* small change: the tape stays usable */
    release(o, s);
    s->m = heads_of(o);
    if (!fits(t, s->m)) return;
    own(o, s);
    drive(o, s, t);
    s->stamp = NOW_MS();
    if (s->twist) s->stamp += 6000; else SNAP(o);
}

/* ---- every new tap time, for the call at 0x6001A836 in the stock code. After it the stock code sets the tap heads to the
 *      new time and fades them in: harmless while the motor heads play. len = head 1 in samples - 2 */
__attribute__((used)) static void new_time(obj *o, int len) {
    st *s = find(o);
    float t = (len + 2) / 48.0f, old;
    int fresh;
    if (!s) { TAP_MUTE(o); return; }
    old = s->t; fresh = s->fresh;
    s->t = t; s->fresh = 0; s->pending = 0;
    if (!G->option || !s->tap) { TAP_MUTE(o); return; }               /* stock: mute, jump, unmute */
    if (fresh) {                                       /* a memory was loaded: start at the time, no glide */
        s->m = o->TMODE > 0 ? 2.0f : 1.0f;
        if (fits(t, s->m)) {
            int was = s->sel;
            s->sel = SEL_MOTOR;                        /* before drive: see depth */
            own(o, s);
            scales(o, s);
            drive(o, s, t);
            SNAP(o);
            if (was != SEL_MOTOR) { STOCK_SELECT(o, 0); TAP_MUTE(o); }
            return;
        }
        release(o, s);
        TAP_MUTE(o);
        if (s->sel != SEL_TAP) { STOCK_SELECT(o, 1); s->sel = SEL_TAP; }
        return;
    }
    if (!s->owned) s->m = heads_of(o);
    if (s->sel == SEL_MOTOR) {
        if (fits(t, s->m)) { own(o, s); drive(o, s, t); return; }  /* the glide */
        TAP_MUTE(o);                                   /* out of range: motor heads fade out, the tap heads in at the new time */
        STOCK_SELECT(o, 1); s->sel = SEL_TAP;
        release(o, s);
        return;
    }
    if (s->owned && !s->twist && !held(o, s) && fits(t, s->m) && (int)(NOW_MS() - s->stamp) > (int)(old * farthest(o)) + 50) {
        s->sel = SEL_MOTOR;                            /* both sets of heads play the same: change over, then glide */
        RAMP(depth(o, s), o, S_DEPTH);
        STOCK_SELECT(o, 0);
        TAP_MUTE(o);
        drive(o, s, t);
        return;
    }
    TAP_MUTE(o);                                       /* the tape is not ready: this time still jumps */
    shadow(o, s, t, old);
}
/* ---- TAP switch parameter 0x1B, for the stock selector 0x6001AD78 */
void select_hook(obj *o, int p, int v) {
    st *s = find(o);
    (void)p;
    if (!s) { STOCK_SELECT(o, v); return; }
    if (v) {
        int was = s->tap;
        s->tap = 1;
        if (G->option && s->fresh) return;             /* the memory's tap time follows: new_time */
        if (G->option && s->sel == SEL_MOTOR) {
            if (was) return;
            s->m = heads_of(o);                        /* from the knob: the motor is ours at the speed it has */
            own(o, s);
            s->pending = 1;                            /* the clock sends its new time after this: wait for flush_hook */
            return;
        }
        STOCK_SELECT(o, 1); s->sel = SEL_TAP;
        return;
    }
    s->tap = 0; s->pending = 0;
    if (s->owned) {                                    /* glide back to the knob */
        release(o, s);
        if (s->fresh) SNAP(o);
    }
    STOCK_SELECT(o, 0); s->sel = SEL_MOTOR;
}
/* ---- 0x60013040, 0x60013222: 0x60006AB8 calls the handlers of all parameters that changed, in rising order.
 *      After that: the TAP switch was turned on and no new time came with it */
void flush_hook(void) {
    FN(0x60006AB8, void, void)();
    for (int n = 0; n < 2; n++) if (G->e[n].pending) {
        G->e[n].pending = 0;
        TAP_RECALC(ENGINE(n));                         /* -> new_time */
    }
}
/* ---- TAP SETTING parameter 0x34: 0-5 as stock, + 6 = motor glide on. Called for both engines */
void tapset_hook(obj *o, int p, int v) {
    st *s = find(o);
    int on = v >= 6;
    if (on) v -= 6;
    G->option = on;
    if (!on && s && s->owned) {
        if (s->sel == SEL_MOTOR) { STOCK_SELECT(o, 1); s->sel = SEL_TAP; }
        release(o, s);
    }
    if (o->TAPSET != v) { STOCK_TAPSET(o, p, v); return; }            /* -> new_time */
    if (on && s && s->tap && !s->owned && !s->fresh && s->sel == SEL_TAP && s->t > 0) shadow(o, s, s->t, 0);
}
/* ---- head distances, for the three callers of 0x6001AB0C: ours stay where they are (mode 12 has other distances) */
void scales_hook(obj *o, int tm) {
    st *s = find(o);
    if (!s || !s->owned || o->MODE < 0) { STOCK_SCALES(o, tm); return; }
    o->TMCOPY = tm;
    scales(o, s);
}
/* ---- the stock knob code (KNOB_SET) has stored the position k: which one it goes on with. Called by knob_hook, 0x6001A392 */
__attribute__((used)) static int knob_pos(obj *o, int k) {
    st *s = find(o);
    if (!s) return k;
    if (!s->owned) { s->k = k; return k; }
    return held(o, s) ? 127 : s->k;
}
/* ---- depth of wow and flutter written by the knob code (0x6001A3BE) */
void depth_hook(float f, obj *o, u32 slot, int type, int wait) {
    st *s = find(o);
    if (s && s->owned && !held(o, s)) f = depth(o, s);
    FN(0x6001503E, void, float, obj *, u32, int, int)(f, o, slot, type, wait);
}
/* ---- motor speed written by the knob code (0x6001A448) */
void speed_hook(float v, obj *o, u32 slot, int type, int wait) {
    st *s = find(o);
    if (s) {
        if (!s->owned) s->v = v;
        else if (!held(o, s) || v < s->v) v = s->v;
    }
    FN(0x6001503E, void, float, obj *, u32, int, int)(v, o, slot, type, wait);
}
/* ---- NATURAL TWIST (0x6001B166): factor on the speed, 1.5 while it is held, else 1. The silent tape is not usable for a while */
void factor_hook(float f, obj *o, u32 slot, int type, int wait) {
    st *s = find(o);
    if (s) {
        s->twist = f != 1.0f; s->stamp = NOW_MS() + 6000;
        if (s->owned && o->KNOB == 127 && o->KNOB0 == 127) {          /* the stock call before this one could not see it */
            int tm = o->TMCOPY;
            KNOB_SET(o, 1, 127);
            o->TMCOPY = tm;
        }
    }
    FN(0x6001503E, void, float, obj *, u32, int, int)(f, o, slot, type, wait);
}
/* ---- end of SNAP (0x6001A93C), which has written the stock filters */
void snapped_hook(float v, obj *o, u32 r) {
    st *s = find(o);
    REG(v, o, r);
    if (s && s->owned) coef(o, 1);
}
/* ---- a memory was loaded into the selected engine (call at 0x60007384) */
void snap_hook(void *tables, int block) {
    G->e[CURRENT & 1].fresh = 1;
    STOCK_SNAP(tables, block);
}

/* ======== panel ======== */
#define ACC_RW(a, area)    FN(0x60018688, void, void *, int, int)(a, area, 0)
#define ACC_GET(a, id, p)  FN(0x60018636, int, void *, int, int *)(a, id, p)
#define ACC_SET(a, id, v)  FN(0x6001865E, int, void *, int, int)(a, id, v)
#define ACC_CLOSE(a)       FN(0x600186CC, void, void *)(a)
#define RO(a, area)        FN(0x6001846A, void, void *, int, int)(a, area, 0)
#define RO_GET(a, id, p)   FN(0x60018442, int, void *, int, int *)(a, id, p)
#define P_TAPSET 0x34
#define TAPE_PENDING ((volatile u32 *)0x601EB4EC)
#define TBLINK ((volatile u8 *)0x60069060)             /* +0 ticks of 50 ms left, +1 ticks per phase */

static void glide_toggle(void) {
    int acc[0x50 / 4], v;
    ACC_RW(acc, 2);
    ACC_GET(acc, P_TAPSET, &v);
    v = v >= 6 ? v - 6 : v + 6;
    ACC_SET(acc, P_TAPSET, v);
    ACC_CLOSE(acc);
    TBLINK[1] = v >= 6 ? 2 : 6;                        /* on: 4 fast flashes, off: 2 slow ones, like Direct */
    TBLINK[0] = v >= 6 ? 9 * 2 : 5 * 6;
}
/* what the stock MEMORY button does (0x6001BD86) */
static void memory_next(void) {
    int acc[0x10 / 4], extent, cur; u32 tape; void *mem;
    RO(acc, 2); RO_GET(acc, 0x28, &extent);
    RO(acc, 1); RO_GET(acc, 0x1F, &cur);
    mem = FN(0x6001C4B8, void *, void)();
    tape = *TAPE_PENDING;                              /* a memory load drops a waiting TAPE press (patch 5). One that waits */
    FN(0x6001C604, void, void *, int, int)(mem, cur < extent ? cur + 1 : 0, 0);
    *TAPE_PENDING = tape;                              /* here came after the MEMORY press: it is for the new memory */
}
/* from patch 2: sw 0 = INPUT, 1 = TAPE, 2 = MEMORY */
void on_single(int sw) {
    if (sw == 0) FN(PARAM_STEP, int, int, int, int)(2, 0x20, 1);
    else if (sw == 1) FN(PARAM_STEP, int, int, int, int)(0, 0, 1);
    else memory_next();
}
void on_double(int sw) {
    if (sw == 0) FN(DIRECT_TOGGLE, void, void)();
    else if (sw == 1) glide_toggle();
    else FN(REVERB_NEXT, void, void)();
}
/* power-on settings menu: it shows and changes TAP SETTING without the + 6, which returns when it saves */
int menu_get(void *acc, int id, int *p) {
    int r = RO_GET(acc, id, p);
    if (id == P_TAPSET) { G->menu = *p >= 6 ? 6 : 0; if (*p >= 6) *p -= 6; }
    return r;
}
int menu_set(void *acc, int id, int v) {
    if (id == P_TAPSET) v += G->menu;
    return ACC_SET(acc, id, v);
}
__asm__(
"   .syntax unified\n   .thumb\n"
"   .global time_hook, knob_hook, menu_max, tape_leds, tape_tick\n"
"   .thumb_func\n"
"time_hook:  mov r1, r8\n"                              /* r8 = head 1 length in the stock code */
"            b new_time\n"
    /* 0x6001A392: a REG call; r5 = obj, r4 = knob position, used for everything that follows */
"   .thumb_func\n"
"knob_hook:  push {r3, lr}\n"
"            movw r3, #0x4C35\n"
"            movt r3, #0x6001\n"
"            blx r3\n"
"            mov r0, r5\n"
"            mov r1, r4\n"
"            bl knob_pos\n"
"            mov r4, r0\n"
"            pop {r3, pc}\n"
    /* 0x6001B8CA: r0 = highest value of the setting r6 points at, flags of (r0 - r4); r1 is free */
"   .thumb_func\n"
"menu_max:   ldr r0, [r6, #4]\n"
"            movw r1, #0x4838\n"                        /* entry of 0x34 in the parameter table */
"            movt r1, #0x6006\n"
"            cmp r6, r1\n"
"            it eq\n"
"            moveq r0, #5\n"
"            cmp r0, r4\n"
"            bx lr\n"
    /* play-mode redraw 0x6001BF24. in: r0 = tape 1/2 value; out: r1 = LED 9, r4 = LED 8 (r4 is free there) */
"   .thumb_func\n"
"tape_leds:  clz r1, r0\n"
"            lsrs r1, r1, #5\n"
"            eor r4, r1, #1\n"
"            movw r3, #0x9060\n"
"            movt r3, #0x6006\n"
"            ldrb r0, [r3]\n"
"            cbz r0, 1f\n"
"            subs r0, #1\n"
"            ldrb r2, [r3, #1]\n"
"            udiv r0, r0, r2\n"
"            and r1, r0, #1\n"
"            mov r4, r1\n"
"1:          bx lr\n"
    /* every 50 ms in play mode, after patch 5; r0 is kept for the stock handler */
"   .thumb_func\n"
"tape_tick:  movw r3, #0x9060\n"
"            movt r3, #0x6006\n"
"            ldrb r2, [r3]\n"
"            cbz r2, 1f\n"
"            subs r2, #1\n"
"            strb r2, [r3]\n"
"1:          movw r3, #0x3851\n"                        /* 0x60003850 */
"            movt r3, #0x6000\n"
"            bx r3\n");

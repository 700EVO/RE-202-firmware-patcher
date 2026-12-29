import ghidra.app.script.GhidraScript;
import ghidra.app.emulator.EmulatorHelper;
import ghidra.program.model.address.*;
import java.io.*; import java.math.BigInteger; import java.nio.file.*; import java.util.*;
public class EmuTest extends GhidraScript {
  EmulatorHelper e; PrintWriter o; long now=1000; Map<Integer,Integer> prm=new TreeMap<>(); List<String> log=new ArrayList<>();
  byte[] stock,patched; long rw,ro; List<String> calls=null; int locked=0; int fails=0,checks=0,crit=0,area=-1,roArea=-1,opn=0,prints=0;boolean isP=true; long T0=0; Map<Integer,Integer> led=new TreeMap<>(); Map<Integer,List<int[]>> hist=new TreeMap<>();
  static final long BL=0x601EB4E4L, OBJ=0x601F1B38L, BUF=0x601F0000L-0x4000, SP=0x601E0000L, END=0x60001000L, PEND=0x601EB4D4L, TPEND=0x601EB4ECL, RBL=0x601EB4FCL, MPEND=0x601EB504L, TBL=0x60069060L;
  Address A(long x){return toAddr(x);}
  long r(String n)throws Exception{return e.readRegister(n).longValue()&0xffffffffL;}
  void w(String n,long v)throws Exception{e.writeRegister(n,BigInteger.valueOf(v&0xffffffffL));}
  int rd(long a)throws Exception{byte[] b=e.readMemory(A(a),4);return (b[0]&255)|(b[1]&255)<<8|(b[2]&255)<<16|(b[3]&255)<<24;}
  void wr(long a,int v)throws Exception{e.writeMemory(A(a),new byte[]{(byte)v,(byte)(v>>8),(byte)(v>>16),(byte)(v>>24)});}
  void load(byte[] img)throws Exception{isP=img==patched;e.writeMemory(A(0x60000000L),Arrays.copyOf(img,0x73700));}
  void ck(boolean ok,String m){checks++; if(!ok){fails++; o.println("FAIL "+m);} }
  long[] fl=null; List<Integer> itq=new ArrayList<>();
  boolean cond(int c)throws Exception{boolean n=r("NG")!=0,z=r("ZR")!=0,y=r("CY")!=0,v=r("OV")!=0;boolean k=switch(c>>1){case 0->z;case 1->y;case 2->n;case 3->v;case 4->y&&!z;case 5->n==v;case 6->!z&&n==v;default->true;};return c>=14||k==((c&1)==0);}
  // run from pc; returns the stop address
  long go(long pc,Set<Long> stops)throws Exception{
    w("lr",END|1); return go2(pc,stops);}
  long go2(long pc,Set<Long> stops)throws Exception{ itq.clear();
    e.writeRegister(e.getPCRegister(),BigInteger.valueOf(pc)); e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);
    for(int it=0;it<200000;it++){
      long p=e.getExecutionAddress().getOffset();
      if(p==END||stops.contains(p))return p;
      boolean stub=true; long acc=r("r0");
      if(p==0x60018688L){log.add("open"+r("r1"));area=(int)r("r1");opn++;ck(opn==1,"nested open");ck(r("r2")==0,"accessor slot "+r("r2"));rw=acc;for(int i=0;i<0x50;i+=4)wr(rw+i,0xACC0ACC0);}
      else if(p==0x60018636L){ck(opn==1,"get without open");ck(acc==rw&&(r("r2")<rw||r("r2")>=rw+0x50),"get pointer");wr(r("r2"),prm.getOrDefault((int)r("r1"),-999));}
      else if(p==0x6001865EL){ck(opn==1,"set without open");ck(acc==rw,"set pointer");{int id=(int)r("r1");if(id==0x20||id==0x23||id==0x27)ck(area==2,"wrong area "+area);if(id==0||id==0x1e)ck(area==0,"wrong area "+area);if(id==0x34)ck(area==2&&(int)r("r2")>=0&&(int)r("r2")<=rd(0x60064838L+4),"TAP SETTING "+(int)r("r2")+" area "+area);}prm.put((int)r("r1"),(int)r("r2"));log.add(String.format("set %x=%d",r("r1"),(int)r("r2")));}
      else if(p==0x600186CCL){opn--;ck(acc==rw,"close pointer");log.add("close");}
      else if(p==0x6001635AL){w("r0",now);w("r1",0);w("r2",0xBAD2);w("r3",0xBAD3);w("r12",0xBAD);}
      else if(p==0x6000059CL||p==0x60000584L){prints++;for(String s:new String[]{"r0","r1","r2","r3"}){long z=r(s);if(isP&&((z>=0x60008818L&&z<0x60008894L)||(z>=0x60008980L&&z<0x60008A54L)||(z>=0x6000E8C8L&&z<0x6000E964L)||(z>=0x60068000L&&z<0x6006AC00L)))ck(false,"print uses overwritten pool "+Long.toHexString(z));}for(String s:new String[]{"r0","r1","r2","r3","r12"})w(s,0xDEAD0000L);}
      else if(p==0x60003850L){log.add("periodic");}
      else if(p==0x60014100L){log.add("usb"+r("r0"));w("r0",0x77);w("r1",0x77);w("r2",0x77);w("r3",0x77);}
      else if(calls!=null&&(p==0x600088A6L||p==0x6001C802L||p==0x600188CCL||p==0x60008A78L||p==0x60018BE6L)){calls.add(Long.toHexString(p)+"("+(p==0x600188CCL?"":Long.toHexString(r("r0")))+")");for(String q:new String[]{"r1","r2","r3","r12"})w(q,0xBAD);w("r0",p==0x600188CCL?PANEL+0x200:0);}
      else if(p==0x6001BD26L){w("r0",locked);}
      else if(!stopMem&&p==0x6001C4B8L){for(String q:new String[]{"r1","r2","r3","r12"})w(q,0xBAD);w("r0",0x60F0);}
      else if(!stopMem&&p==0x6001C604L){ck(r("r0")==0x60F0&&r("r2")==0,"memory step arguments");log.add("mem"+r("r1"));wr(TPEND,0);prm.put(0x1f,(int)r("r1"));}
      else if(dsp!=null&&dsp.stub(p)){}
      else if(p==0x60018442L){ck(acc==ro&&(r("r2")<ro||r("r2")>=ro+0x10),"read-only get pointer");{int id=(int)r("r1");if(id==0x35||id==0x28||id==0x34)ck(roArea==2,"read "+id+" from area "+roArea);if(id==0x1f)ck(roArea==1,"memory number read from area "+roArea);}wr(r("r2"),prm.getOrDefault((int)r("r1"),0));for(String q:new String[]{"r1","r2","r3","r12"})w(q,0xBAD);} // read-only get
      else if(p==0x6001846AL){ck(r("r2")==0,"read-only accessor slot "+r("r2"));ro=acc;for(int i=0;i<0x10;i+=4)wr(ro+i,0xACC0ACC0);roArea=(int)r("r1");for(String q:new String[]{"r1","r2","r3","r12"})w(q,0xBAD);}
      else if(p==0x6000242CL){crit++;for(String q:new String[]{"r1","r2","r3","r12"})w(q,0xBAD);w("r0",0x55);}
      else if(p==0x60002436L){crit--;ck(r("r0")==0x55,"critical-section token");}
      else if(p==0x600062D0L){ck(crit==1,"LED drawn outside the critical section");int l=(int)r("r0"),v=(int)r("r1");led.put(l,v);
        List<int[]> h=hist.computeIfAbsent(l,z->new ArrayList<>());if(h.isEmpty()||h.get(h.size()-1)[1]!=v)h.add(new int[]{(int)(now-T0),v});
        for(String q:new String[]{"r0","r1","r2","r3","r12"})w(q,0xBAD);}
      else stub=false;
      if(stub){
        if(p==0x60018688L||p==0x60018636L||p==0x6001865EL||p==0x600186CCL){if(p!=0x60018688L)w("r0",0xBAD0);w("r1",0xBAD1);w("r2",0xBAD2);w("r3",0xBAD3);w("r12",0xBAD);}
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(r("lr")&~1L)); e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE); continue;}
      byte[] op=e.readMemory(A(p),4); int h1=(op[0]&255)|(op[1]&255)<<8,h2=(op[2]&255)|(op[3]&255)<<8;
      // IT blocks: the returns, calls and conversions below are carried out here, so their condition is checked here too
      int size=(h1>>11)>=0x1d?4:2; fl=null; if(!itq.isEmpty()){int c=itq.remove(0);if(!cond(c)){e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+size));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
        // a short instruction in an IT block leaves the flags alone, unless it is a comparison
        if(size==2&&(h1>>11)!=5&&(h1&0xff00)!=0x4500&&(h1&0xffc0)!=0x4280&&(h1&0xffc0)!=0x42c0&&(h1&0xffc0)!=0x4200)fl=new long[]{r("NG"),r("ZR"),r("CY"),r("OV")};}
      else if((h1&0xff00)==0xbf00&&(h1&15)!=0){int fc=h1>>4&15,m=h1&15,len=4-Integer.numberOfTrailingZeros(m);itq.add(fc);for(int i=1;i<len;i++)itq.add((fc&14)|(m>>(4-i)&1));
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+2));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if(h1>=0xe8d0&&h1<=0xe8df&&(h2&0xfff0)==0xf000){long b=(h1==0xe8df?p+4:r("r"+(h1&15)))+r("r"+(h2&15));int v=rd(b)&255; // TBB
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+4+2*v));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if((h1>>11)==0x1e&&(h2&0xD000)==0xD000){ // BL
        int sg=(h1>>10)&1,j1=(h2>>13)&1,j2=(h2>>11)&1; int v=(sg<<24)|((1^j1^sg)<<23)|((1^j2^sg)<<22)|((h1&0x3ff)<<12)|((h2&0x7ff)<<1); if(sg==1)v-=1<<25;
        w("lr",(p+4)|1); e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+4+v)); e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE); continue;}
      if((h1&0xff07)==0x4700&&h1!=0x4770){int rm=(h1>>3)&15;long t=r(rm==14?"lr":rm==13?"sp":"r"+rm);if((t&1)==0)throw new Exception("branch to ARM state from "+Long.toHexString(p)); // BX / BLX Rm
        if((h1&0x80)!=0)w("lr",(p+2)|1);e.writeRegister(e.getPCRegister(),BigInteger.valueOf(t&~1L));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if(h1==0x4770){long t=r("lr");if((t&1)==0)throw new Exception("bx to ARM state from "+Long.toHexString(p)); // BX LR
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(t&~1L));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if((h1&0xfff0)==0xf380&&(h2&0xf0e0)==0){int n=h2&31;long v=(int)r("r"+(h1&15));w("r"+(h2>>8&15),Math.max(0,Math.min((1L<<n)-1,v))); // USAT, no shift
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+4));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if((h1&0xffb0)==0xeeb0&&(h2&0x0f50)==0x0a40){ // the VFP conversions and square root that Ghidra does not emulate
        int k=h1&0xf,d=((h2>>12)&15)<<1|(h1>>6&1),mm=(h2&15)<<1|(h2>>5&1);boolean hi=(h2&0x80)!=0;int v=(int)r("s"+mm);Integer res=null;
        if(k==8)res=Float.floatToIntBits(hi?(float)v:(float)(v&0xffffffffL)); else if(k==0xd&&hi)res=(int)Float.intBitsToFloat(v); else if(k==1&&hi)res=Float.floatToIntBits((float)Math.sqrt(Float.intBitsToFloat(v)));
        if(res!=null){w("s"+d,res);e.writeRegister(e.getPCRegister(),BigInteger.valueOf(p+4));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}}
      int rl=-1; if((h1&0xff00)==0xbd00)rl=(h1&0xff)|0x8000; else if(h1==0xe8bd&&(h2&0x8000)!=0)rl=h2;
      if(rl>=0){long q=r("sp"),np=0;for(int k=0;k<16;k++)if((rl>>k&1)!=0){int v=rd(q);q+=4;if(k==15)np=v&0xffffffffL;else w(k==14?"lr":"r"+k,v);}
        w("sp",q);if((np&1)==0)throw new Exception("return to ARM state "+Long.toHexString(np)+" from "+Long.toHexString(p));
        e.writeRegister(e.getPCRegister(),BigInteger.valueOf(np&~1L));e.setContextRegister(currentProgram.getRegister("TMode"),BigInteger.ONE);continue;}
      if(!e.step(monitor)) throw new Exception("emu error at "+Long.toHexString(p)+": "+e.getLastError());
      if(fl!=null){w("NG",fl[0]);w("ZR",fl[1]);w("CY",fl[2]);w("OV",fl[3]);}
    }
    throw new Exception("runaway");
  }
  void regs()throws Exception{w("sp",SP);for(int i=4;i<12;i++)w("r"+i,0x44440000L+i);}
  boolean saved()throws Exception{boolean k=r("sp")==SP;for(int i=4;i<12;i++)k&=r("r"+i)==0x44440000L+i;return k;}
  static final long PANEL=0x601F2000L;
  void tick()throws Exception{int n=log.size();regs();go(0x6001BD62L,new HashSet<>());ck(saved()&&log.size()>n&&log.get(log.size()-1).equals("periodic"),"tick regs");nb("tick");}
  // a memory is loaded: run from the vtable load to the call of the first load step, stock and patched must agree
  void memLoad(int mem)throws Exception{long vt=PANEL+0x400,ob=PANEL+0x500;wr(ob,(int)vt);wr(vt+0x10,0x60001235);regs();w("r5",ob);w("r4",mem);w("r7",0x77);
    long z=go(0x6001C522L,Set.of(0x6001C52AL));ck(z==0x6001C52AL&&r("r0")==ob&&r("r1")==mem&&r("r2")==0x60001235L&&r("r4")==mem&&r("r5")==ob&&r("r6")==0x44440006L&&r("r7")==0x77&&r("sp")==SP,"memory load registers");nb("memory load");}
  boolean stopMem=false; Dsp dsp=null;
  static int swOf(int p){return p<0?1:p>=100000?2:0;}  // times in play(): INPUT = t, TAPE = -t, MEMORY = 100000 + t
  void press()throws Exception{press(0);}
  void press(int sw)throws Exception{regs();w("r0",0x1234);w("r1",sw);w("r2",0);go(0x6001BD66L,new HashSet<>());ck(r("r0")==1&&saved(),"release ret");nb("press");}
  void redraw()throws Exception{regs();w("r0",PANEL);go(0x6001BE2CL,new HashSet<>());ck(saved()&&crit==0,"redraw regs");} // the real play-mode LED redraw
  String show(int l){StringBuilder b=new StringBuilder();for(int[] x:hist.getOrDefault(l,List.of()))b.append(x[0]).append("ms=").append(x[1]).append(' ');return b.toString().trim();}
  void blinkInit(int input,int direct)throws Exception{fill();filled=true;opn=0;locked=0;wr(PEND,0);wr(TPEND,0);wr(TPEND-4,0);wr(MPEND,0);wr(MPEND-4,0);wr(TBL,0x5A5A0000);wr(PEND-4,0);wr(PANEL+0xc,0);wr(PANEL+0x10,0);prm.clear();prm.put(0x20,input);prm.put(0x23,direct);prm.put(1,5);prm.put(0x1f,2);prm.put(0x28,4);prm.put(0x34,0);led.clear();hist.clear();log.clear();now=T0=500000;redraw();}
  // run `ms`, INPUT short presses at the given times, a tick + redraw every 50 ms, plus an extra redraw every `extra` ms
  void play(int from,int ms,int extra,int... ps)throws Exception{for(int t=from;t<=ms;t+=10){now=T0+t;for(int p:ps)if(Math.abs(p)%100000==t)press(swOf(p));if(extra>0&&t%extra==0)redraw();if(t%50==0){tick();redraw();}}}
  int lit(int l){int n=0;List<int[]> h=hist.get(l);for(int[] x:h)if(x[1]==1)n++;return n;}
  void fill()throws Exception{for(long q=PEND-4;q<PEND-4+0x138;q+=4)if(q!=PEND-4&&q!=PEND&&q!=BL&&q!=TPEND-4&&q!=TPEND&&q!=RBL&&q!=MPEND-4&&q!=MPEND)wr(q,0x5A000000|(int)(q&0xffff));wr(BL,0x5A5A0000);wr(RBL,0x5A5A0000);}
  boolean filled=false;
  void nb(String w)throws Exception{ck(opn==0,"accessor left open after "+w);if(!filled)return;boolean k=(rd(TBL)>>>16)==0x5A5A&&(rd(BL)>>>16)==0x5A5A&&(rd(RBL)>>>16)==0x5A5A;for(long q=PEND-4;q<PEND-4+0x138;q+=4)if(q!=PEND-4&&q!=PEND&&q!=BL&&q!=TPEND-4&&q!=TPEND&&q!=RBL&&q!=MPEND-4&&q!=MPEND)k&=rd(q)==(0x5A000000|(int)(q&0xffff));ck(k,"switch table damaged by "+w);}
  static final int[] F={2,3,4,6,8,12,16,24,32,48,64,96,128};
  int want(int per,int kn,int lng){int t=per*F[kn*13/128]/32;if(t==0)t=1;int mx=lng!=0?2000:1000;while(t>mx)t/=2;while(t<50)t*=2;return t;}
  void objInit(int period)throws Exception{for(int i=0;i<0x80;i+=4)wr(OBJ+i,0);wr(OBJ+0x18,period);wr(OBJ+0x2c,(int)BUF);wr(OBJ+0x30,12);for(int i=0;i<12;i++)wr(BUF+4*i,period<0?0:period);
    long g=rd(0x6000E8C4L)&0xffffffffL; wr(g,1);wr(g+4,500);}
  // ======== sound side: the real handlers and engine code run, the writes to the sound chip go into this model ========
  static final long TAB=0x601DA6A4L, OA=0x601E8000L, OB=0x601E8100L, GS=0x60069000L; static final int[] RN={10000,20000,30000,40000}, RG={10000,16180,26179,42358};
  int[] ms=new int[128];
  // Tape as in the sound chip's own program (0x60028E80): speed register x TWIST factor -> two filters in a row, of which the
  // larger output counts; their coefficients are cut (or rounded: ROUND) to 24 bits; register 0x6003CB84 = 1 takes the raw speed.
  // Sample by sample at 48 kHz -> the tape moves that many units per sample, in a loop of 95000 units,
  // under heads at distance scale x 16384. A head plays what was recorded when the tape was that distance back, so its delay is an
  // age in time, and its pitch is speed now / speed then.
  static boolean ROUND=false; static double cut(double x){double q=x<1/256.0?1<<24:1<<20;return (ROUND?Math.rint(x*q):Math.floor(x*q))/q;}
  class Eng{ double[] scale=new double[4]; double x=1,v=0,factor=1,smooth=1,glide=1,sel=-1,mute=1,y1=0,y2=0,pos=0; double[] k={cut(2.879751e-05),cut(0.9999712),cut(2.879751e-05),cut(0.9999712)};double spd=0,tab=-1; long at=0; int[] len=new int[4]; int cuts=0,moves=0,fades=0; boolean waiting=false;
    double[] hp=new double[1<<17],hv=new double[1<<17]; int hn=0; String bad="";
    void run(){long n=Math.min(now-at,60000);at=now;double i=v*factor;boolean raw=glide==1;for(long m=0;m<n;m++){for(int j=0;j<48;j++){y1=k[0]*i+k[1]*y1;y2=k[2]*y1+k[3]*y2;spd=raw?v:Math.max(y1,y2);pos+=spd;}hp[hn&0x1ffff]=pos;hv[hn&0x1ffff]=spd;hn++;}}
    double dist(int n){return scale[n]*16384;}
    int back(int n){double z=pos-dist(n);int i=hn-1;while(i>0&&hn-i<100000&&hp[i&0x1ffff]>z)i--;return i;}
    double age(int n){run();if(hn<2)return -1;int i=back(n);if(i<=0)return -1;double f=(pos-dist(n)-hp[i&0x1ffff])/Math.max(1e-9,hp[(i+1)&0x1ffff]-hp[i&0x1ffff]);return hn-1-i-f+2/48.0;}
    double pitch(int n){run();int i=back(n);return i<=0?-1:spd/hv[i&0x1ffff];}
    void clear(){cuts=moves=fades=0;} }
  class Dsp{ Eng[] en={new Eng(),new Eng()}; List<String> w=new ArrayList<>(); String err=""; boolean loading=false;
    int eng()throws Exception{long q=r("r0");if(q==OA)return 0;if(q==OB)return 1;throw new Exception("sound write for unknown engine "+Long.toHexString(q));}
    double motor(Eng g,int n){return (g.dist(n)/(g.v*g.factor)+2)/48;}             // where motor head n goes, ms
    double tap(Eng g,int n){return (g.len[n]+2)/48.0;}
    double plays(Eng g,int n){return g.sel==0?g.age(n):tap(g,n);}
    void clob()throws Exception{for(String q:new String[]{"r0","r1","r2","r3","r12"})w(q,0xBAD);for(int i=0;i<16;i++)w("s"+i,0x7FC00000L);}
    boolean stub(long p)throws Exception{
      if(p==0x60014C34L){Eng g=en[eng()];g.run();long a=r("r1");double v=Float.intBitsToFloat((int)r("s0"));w.add(eng()+" reg "+Long.toHexString(a)+"="+(float)v);
        if(a>=0x6003CAF4L&&a<0x6003CB34L){int n=(int)(a-0x6003CAF4L)/16;if(g.sel==0&&Math.abs(v-g.scale[n])>1e-5)g.moves++;g.scale[n]=v;if(v*16384>84717)err+=" head outside the tape loop "+v*16384+";";}
        if(a>=0x6003CB44L&&a<=0x6003CB74L)g.k[(int)(a-0x6003CB44L)/16]=cut(v);
        if(a==0x6003CB84L)g.glide=v; if(a==0x6003CB34L&&v==0&&g.sel==0)g.moves++; // snap while the motor heads sound
        if(a==0x6003CB34L&&v==0&&!loading&&(g.smooth!=1||g.factor!=1))err+=" snap during TWIST;";
        clob();return true;}
      if(p==0x6001503EL){Eng g=en[eng()];g.run();long a=r("r1");double v=Float.intBitsToFloat((int)r("s0"));int wt=(int)r("r3");w.add(eng()+" ramp "+Long.toHexString(a)+"="+(float)v+" "+r("r2")+(wt==1?" wait":""));
        if(a==0x6003D07CL)g.x=v; if(a==0x6003D00CL)g.tab=v; if(a==0x6003D194L){g.v=v;if(!(v>=0.1999&&v<=5.7201))err+=" motor speed "+v+";";if(g.y2==0)g.y1=g.y2=v;} if(a==0x6003D1CCL)g.factor=v; if(a==0x6003D1B0L)g.smooth=v;
        if(a==0x6003CE84L){if(wt==1&&g.mute==v)err+=" waits for tap mute it already has;";if(v==0&&g.sel!=0)g.cuts++;g.mute=v;}
        if(a==0x6003D098L){if(wt==1)err+=" waits for the selector;";
          if(g.sel==1&&v==0&&!loading&&ready){for(int n=0;n<4;n++)if(head(n)){double m=g.age(n),t=tap(g,n),q=g.pitch(n);if(Math.abs(m/t-1)>0.035||Math.abs(q-1)>0.035)g.bad+=" head "+(n+1)+" plays "+(float)m+" ms at pitch "+(float)q+", tap head "+(float)t;}}
          if(g.sel>=0&&g.sel!=v)g.fades++;g.sel=v;}
        if(wt==1){g.waiting=true;now+=6;} clob();return true;}
      if(p==0x60014CE6L){Eng g=en[eng()];if(!g.waiting)err+=" waits without a ramp;";g.waiting=false;w.add("wait");clob();return true;}
      if(p==0x60014D34L){Eng g=en[eng()];int n=(int)(r("r1")-0x6003CCC4L)/0x1c,l=(int)r("r2");if(n<0||n>3)throw new Exception("tap head "+n);if(g.sel!=0&&g.mute!=0&&g.len[n]!=l)g.moves++;g.len[n]=l;w.add(eng()+" len"+n+"="+l);clob();return true;}
      if(p==0x60015078L){w.add("sleep"+r("r1"));now+=r("r1");for(Eng g:en)g.run();clob();return true;}
      if(p==0x6001AB40L||p==0x6001AB5CL||p==0x6001AB74L||p==0x6001AB8CL||p==0x6001AC76L){long b=r("r4");int v=rd(p==0x6001AB40L?b+0x130:b);wr(p==0x6001AB40L?b+0x170:b+0x40,Float.floatToIntBits(((v&0x0fffffff)>>6)/16384f));return false;} // number conversion register
      return false;}
    boolean ready=true; int mode=0; boolean head(int n){int[] hm={1,2,4,3,6,5,7,8,9,0xa,0xc,0xf};return (hm[mode]>>n&1)!=0;}
  }
  boolean owned()throws Exception{return (rd(0x60069010L+0x18*cur())&0xff)!=0;}
  float rf(long a)throws Exception{return Float.intBitsToFloat(rd(a));}
  // tone, wow and flutter belong to the real speed when the tapped time drives the motor, else to the knob
  void tables(String m,int kn)throws Exception{Eng g=E();int lo=kn,hi=kn;double d;
    if(owned()){double want=(30000/g.v+2)/48;int b=0;for(int k=0;k<128;k++)if(Math.abs(ms[k]-want)<Math.abs(ms[b]-want))b=k;lo=Math.max(0,b-3);hi=Math.min(127,b+3);while(lo>0&&ms[lo-1]==ms[lo])lo--;while(hi<127&&ms[hi+1]==ms[hi])hi++;}
    boolean mo=owned()&&g.sel==0;int dl=mo?lo:kn,dh=mo?hi:kn;double f=mo?Math.min(1,g.v/1.1385):1,a=9,b=-9;for(int k=lo;k<=hi;k++){a=Math.min(a,rf(0x6003F1B0L+16*k));b=Math.max(b,rf(0x6003F1B0L+16*k));}
    ck(g.tab>=a-1e-9&&g.tab<=b+1e-9,m+": wow/flutter rate "+g.tab+" wanted "+a+" to "+b+" at speed "+g.v+" owned "+owned());
    ck(g.x<=f*(1-0.6*dl/127)+1e-3&&g.x>=f*(1-0.6*dh/127)-1e-3,m+": wow/flutter depth "+g.x+" at speed "+g.v+" owned "+owned());}
  int cur()throws Exception{return rd(TAB+0x10);}
  Eng E()throws Exception{return dsp.en[cur()];}
  // the firmware's own constructors build the change queues, the value tables and the handler table; every parameter change
  // below goes through the real queue 0x60006900 and is carried out by the real 0x60006AB8, behind the patch's hooks
  void sound(boolean pat)throws Exception{load(pat?patched:stock);filled=false;now=1000000;dsp=new Dsp();for(Eng g:dsp.en)g.at=now;for(int k=0;k<128;k++)ms[k]=rd(0x6003F9D0L+4*k);
    wr(TAB,(int)0x601E8200L);wr(TAB+4,(int)0x601E8210L);wr(TAB+0x10,0);wr(0x601E8200L,(int)OA);wr(0x601E8210L,(int)OB);wr(0x60072E98L,0);
    for(long q:new long[]{OA,OB}){for(int i=0;i<15;i++)wr(q+4*i,0);for(int i:new int[]{0x10,0x14,0x18,0x20,0x24})wr(q+i,-1);wr(q+0x14,0);}
    wr(0x60072CF0L,0);regs();go(0x6002483CL,new HashSet<>());regs();go(0x60024BACL,new HashSet<>());regs();w("r0",0x601D9190L);go(0x60013400L,new HashSet<>());}
  // one message with the parameters that changed {id, value, ...}; at: 0, 1 = the two messages for changes, 2 = memory block
  void msg(int at,int... z)throws Exception{dsp.ready=true;for(int i=0;i<z.length;i+=2)if(z[i]==0x1b&&z[i+1]==0)dsp.ready=false;for(int i=0;i<z.length;i+=2){if(z[i]==1)dsp.mode=z[i+1];regs();w("r0",0);w("r1",0);w("r2",z[i]);w("r3",z[i+1]);go(0x60006900L,new HashSet<>());}
    regs();w("s16",0x41234567L);w("s17",0x42234567L);w("s18",0x43234567L);w("s19",0x44234567L);w("r8",1);long q=at==0?0x60013222L:at==1?0x60013040L:0x60013144L;go(q,Set.of(q+4));
    ck(saved8()&&r("sp")==SP&&r("s16")==0x41234567L&&r("s17")==0x42234567L&&r("s18")==0x43234567L&&r("s19")==0x44234567L,"registers after a message "+Arrays.toString(z));ck(dsp.err.isEmpty(),"message "+Arrays.toString(z)+dsp.err);dsp.err="";for(Eng g:dsp.en){ck(g.bad.isEmpty(),"change to the motor heads "+Arrays.toString(z)+g.bad);g.bad="";}}
  boolean saved8()throws Exception{for(int i=4;i<12;i++)if(i!=8&&r("r"+i)!=0x44440000L+i)return false;return r("r8")==1;}
  void loadMem(int mode,int kn,int tap,int t,int tm)throws Exception{dsp.loading=true;regs();w("r0",0);go(0x600073F8L,new HashSet<>());msg(2,1,mode,2,kn,0x1b,tap,0x1c,t,0x1d,tm);regs();w("r0",0);go(0x600076DCL,new HashSet<>());dsp.loading=false;}
  void boot(int mode,int kn,int tap,int t,int sys,int tm,int ts,int twist)throws Exception{loadMem(mode,kn,tap,t,tm);dsp.loading=true;msg(1,0x26,sys,0x33,twist,0x34,ts);dsp.loading=false;now+=3000;}
  double[] heads(int mode,int t,int ts){ // stock tap calculation, head times in ms
    int a=t;
    int[] s2={1,2,3,1,2,1,1,1,3,1,1,1},l2={1,2,3,2,3,3,3,4,4,4,4,4};int d=ts<2?1:ts<4?s2[mode]:l2[mode];a/=d;if(ts%2==1)a=a*3/4;a=Math.max(9,Math.min(2000,a));int[] q=mode==11?RG:RN;double[] z=new double[4];for(int i=0;i<4;i++)z[i]=(double)(a*q[i]/10000);return z;}
  boolean fit(Eng g,double t){double v=g.scale[0]*1.6384*30000/(144*t-2*g.scale[0]*1.6384);return v>=0.2&&v<=5.72;}
  // the sounding heads play the tapped time with the right pitch
  void plays(String m,int mode,int t,int ts)throws Exception{Eng g=E();double[] z=heads(mode,t,ts);for(int n=0;n<4;n++)if(dsp.head(n)){double d=dsp.plays(g,n);ck(Math.abs(d-z[n])<1.5+0.004*z[n]&&(g.sel!=0||Math.abs(g.pitch(n)-1)<0.01),m+": mode "+(mode+1)+" tapped "+t+" setting "+ts+" selector "+g.sel+" head "+(n+1)+" plays "+(float)d+" ms, wanted "+z[n]);}}
  int part10=0;
  // option off: every write to the sound chip is the same as stock, in the same order; also after the option was on
  void glideOff()throws Exception{Random q=new Random(11);int ops=0;
    for(int run=0;run<90;run++){int[] cur={q.nextInt(12),q.nextInt(128),q.nextInt(2),50+q.nextInt(1951),0,q.nextInt(6)};List<int[]> op=new ArrayList<>();int[] st=cur.clone();int tw=0;int[] ids={1,2,0x1b,0x1c,0x1d,0x34},lim={12,128,2,-1,2,6};
      for(int i=0;i<25;i++){int z=q.nextInt(12);if(z==0){int[] l=new int[7];l[0]=-1;for(int j=0;j<5;j++)l[j+1]=st[j]=lim[j]<0?50+q.nextInt(1951):q.nextInt(lim[j]);op.add(l);}else if(z==1){tw=1-tw;op.add(new int[]{0x3b,tw});}else if(z==2)op.add(new int[]{0x3a,q.nextInt(2)});
        else{List<Integer> l=new ArrayList<>();for(int j=0;j<6;j++)if(q.nextInt(4)==0){int v=lim[j]<0?50+q.nextInt(1951):q.nextInt(lim[j]);if(v!=st[j]){st[j]=v;l.add(ids[j]);l.add(v);}}if(!l.isEmpty())op.add(l.stream().mapToInt(x->x).toArray());}}
      List<?>[] res=new List<?>[2];for(int v=0;v<2;v++){sound(v==1);boot(cur[0],cur[1],cur[2],cur[3],run/6%2,0,cur[5],run%3);for(int[] x:op){if(x[0]<0)loadMem(x[1],x[2],x[3],x[4],x[5]);else msg(run%2,x);now+=100;}res[v]=dsp.w;ops+=op.size();}
      ck(res[0].equals(res[1]),"option off differs from stock, run "+run+"\n   "+res[0]+"\n   "+res[1]);}
    o.println("option off: "+ops/2+" changes, same writes as stock, in the same order");dsp=null;}
  // sec 0 = a, c and d; sec 1 = b and e
  void directed(int half,int sec)throws Exception{part10=half;int n=0;double[] range=new double[4];Random q=new Random(3+sec);
    // a) from rest, tapped time -> tapped time inside the range: only the speed changes: no fade, no cut, no head moves; arrives after some seconds
    for(int i=part10;i<400&&sec==0;i+=2){int mode=q.nextInt(12),ts=q.nextInt(6),sys=q.nextInt(2),k=q.nextInt(128),tm=q.nextInt(2),t1=50+q.nextInt(1951),t2=50+q.nextInt(1951);sound(true);boot(mode,k,1,t1,sys,tm,ts+6,2);now+=9000;plays("loaded",mode,t1,ts);Eng g=E();
      boolean f1=fit(g,heads(mode,t1,ts)[0]),f2=fit(g,heads(mode,t2,ts)[0]);ck((g.sel==0)==f1,"motor heads after a load, time "+t1);if(t1==t2)continue;g.clear();msg(0,0x1c,t2);
      if(f1&&f2){n++;ck(g.sel==0&&g.fades==0&&g.cuts==0&&g.moves==0&&g.glide==0&&g.smooth==1,"glide "+t1+" -> "+t2+" fades "+g.fades+" cuts "+g.cuts+" moves "+g.moves);}else ck((g.sel==0)==(f1&&f2),"heads for "+t1+" -> "+t2);
      now+=20000;plays("new time",mode,t2,ts);tables("new time",k);}
    // b) from the knob: the clock sends TAP and time together, the footswitch the time first, in one or two messages; or TAP alone at an unchanged time. Then the knob again
    for(int i=part10;i<400&&sec==1;i+=2){int mode=q.nextInt(12),sys=q.nextInt(2),k=q.nextInt(128),k2=q.nextInt(128),t0=50+q.nextInt(1951),t=100+q.nextInt(900),how=q.nextInt(4);sound(true);boot(mode,k,0,t0,sys,sys,6,2);now+=9000;Eng g=E();g.clear();
      if(how==0)msg(0,0x1b,1,0x1c,t);else if(how==1){msg(0,0x1c,t);now+=q.nextInt(8);msg(0,0x1b,1);}else if(how==2)msg(1,0x1b,1,0x1c,t);else{t=t0;msg(0,0x1b,1);}
      double h=heads(mode,t,0)[0];if(fit(g,h))ck(g.sel==0&&g.fades==0&&g.cuts==0&&g.moves==0,"from the knob "+how+": fades "+g.fades+" cuts "+g.cuts+" moves "+g.moves);
      if(q.nextBoolean())msg(0,3,50);now+=20000;plays("from the knob "+how,mode,t,0);boolean m=g.sel==0;g.clear();if(k2!=k)msg(0,2,k2,0x1b,0);else msg(0,0x1b,0);ck(g.sel==0&&g.cuts==0&&(!m||g.moves==0&&g.fades==0),"back to the knob");now+=20000;
      for(int z=0;z<4;z++)if(dsp.head(z)){double gain=cut(2.879751e-05)/(1-cut(0.9999712)),want=((sys+1)*(mode==11?RG:RN)[z]/(30000.0/(ms[k2]*48-2)*Math.max(gain,gain*gain))+2)/48,d=g.age(z);ck(Math.abs(d-want)<1.5+0.004*want,"knob time after a tap: "+d+" wanted "+want);}
      for(int z=0;z<4;z++)ck(Math.abs(dsp.tap(g,z)-heads(mode,t,0)[z])<0.001,"silent tap heads keep the tapped time");}
    // c) option switched on while a tapped time plays: the next time but one full delay later glides; earlier it jumps as in stock, but never plays wrong tape
    int early=0;for(int i=part10;i<200&&sec==0;i+=2){int mode=q.nextInt(12),t=100+q.nextInt(700),t2=100+q.nextInt(700),wait=q.nextInt(6000);sound(true);int kk=q.nextInt(128);boot(mode,kk,1,t,0,0,0,2);Eng g=E();g.clear();msg(0,0x34,6);tables("option on, steady time",kk);ck(g.sel==1&&g.cuts==0,"option on: nothing changes yet");now+=wait;g.clear();if(t2==t)continue;msg(0,0x1c,t2);double far=0;for(int z=0;z<4;z++)if(dsp.head(z))far=heads(mode,t,0)[z];
      if(wait>far+100)ck(g.sel==0&&g.fades==1&&g.moves==0,"glides after "+wait+" ms");else early++;now+=20000;plays("after switching on",mode,t2,0);g.clear();msg(0,0x34,0);ck(g.sel==1&&g.cuts==0&&g.moves==0,"option off: crossfade only");plays("after switching off",mode,t2,0);}
    // e) NATURAL TWIST pulls the tape to the knob's maximum x 1.5 from every knob position, then it returns to the tapped time
    for(int i=part10;i<60&&sec==1;i+=2){int mode=q.nextInt(12),k=i%6<2?127:i%6<4?126:q.nextInt(128),t=100+q.nextInt(700);sound(true);boot(mode,k,1,t,0,0,6,2);now+=9000;plays("before TWIST",mode,t,0);double v0=E().v;msg(0,0x3b,1);
      if(q.nextInt(3)==0){now+=500;t=100+q.nextInt(700);msg(0,0x1c,t);}now+=12000;E().run();ck(E().spd>5.6&&E().spd<5.8,"TWIST held at knob "+k+": tape speed "+E().spd);ck(Math.abs(E().tab-rf(0x6003F1B0L+16*127))<1e-9,"TWIST held: tables "+E().tab);
      msg(0,0x3b,0);now+=20000;plays("after TWIST, knob "+k,mode,t,0);tables("after TWIST",k);msg(0,0x1b,0);tables("back to knob "+k,k);}
    // d) settled clock tempo that keeps wobbling by 1 ms: still changes over to the motor heads
    if(part10==0&&sec==0){sound(true);boot(6,64,1,500,0,0,0,2);msg(0,0x34,6);for(int i=0;i<12;i++){now+=500;msg(0,0x1c,500+i%2+(i>10?100:0));}ck(E().sel==0,"wobbling clock ends on the motor heads");now+=20000;plays("wobble",6,601,0);
      // for the log
      for(int sys=0;sys<2;sys++){sound(true);boot(6,64,1,500,sys,sys,6,2);Eng g=E();int lo=0,hi=0;for(int t=9;t<=2000;t++)if(fit(g,t)){if(lo==0)lo=t;hi=t;}o.println("glide range in "+(sys==0?"NORMAL":"LONG")+" time mode: head 1 = "+lo+" to "+hi+" ms");now+=9000;msg(0,0x1c,250);StringBuilder z=new StringBuilder("   500 -> 250 ms, head 1 every 0.5 s (delay/pitch):");for(int i=0;i<9;i++){z.append(String.format(" %.0f/%.2f",g.age(0),g.pitch(0)));now+=500;}o.println(z);}}
    o.println("glides from tapped to tapped time: "+n+", new time before the tape was ready: "+early);dsp=null;part10=0;}
  // the same random operations on both images: where the option is off or the knob sets the time, the result is as in stock;
  // with the option on and a tapped time, the sounding heads end at that time, and the silent motor heads too
  void random(int seed,int runs)throws Exception{Random q=new Random(seed);int chk=0,mot=0,tapd=0;
    for(int run=0;run<runs;run++){int type=run%3;int[] p={q.nextInt(12),q.nextInt(128),q.nextInt(2),50+q.nextInt(1950),q.nextInt(2),0,q.nextInt(6)};
      int N=30;int[][] ops=new int[N][];for(int i=0;i<N;i++)ops[i]=new int[]{q.nextInt(18),q.nextInt(1<<30),q.nextInt(1<<30),q.nextInt(1<<30),q.nextInt(4)==0?-1:q.nextInt(5)==0?q.nextInt(30):q.nextInt(2500)};
      List<double[]> ref=new ArrayList<>();List<Integer> sm=new ArrayList<>();
      for(int v=0;v<2;v++){sound(v==1);boolean opt=(run&1)==0;int mode=p[0],kn=p[1],tap=p[2],t=p[3],sys=p[4],tm=p[4],ts=p[6],tw=0,at=0,ri=0;String h="run "+run+" "+Arrays.toString(p)+" option "+opt;
        boot(mode,kn,tap,t,sys,tm,ts+(v==1&&opt?6:0),type);
        for(int i=0;i<N;i++){int[] z=ops[i];Eng g=E();g.clear();int a=z[1],b=z[2],c=z[3];String d="";boolean quiet=false;
          switch(z[0]){
            case 0:case 1:case 2:case 3:{int n=(a&3)==0?50+b%1950:Math.max(50,Math.min(2000,(int)(t*Math.exp(((b%2000)/1000.0-1)*1.3))));if(n!=t){t=n;if(tap==0&&(c&3)==0){tap=1;msg(0,0x1b,1,0x1c,t);}else{msg(0,0x1c,t);if(tap==0){tap=1;now+=c%8;msg(0,0x1b,1);}}}d="tap "+t;break;}
            case 4:case 5:{int n=(a&1)==0?t:50+b%1950;List<Integer> l=new ArrayList<>();if(tap==0){l.add(0x1b);l.add(1);}if(n!=t){l.add(0x1c);l.add(n);}tap=1;t=n;if(!l.isEmpty())msg(0,l.stream().mapToInt(x->x).toArray());d="clock "+t;break;}
            case 6:case 7:{int n=b%128;if(n!=kn){kn=n;List<Integer> l=new ArrayList<>();if(tap==1){l.add(0x1b);l.add(0);}if(tm!=sys){l.add(0x1d);l.add(sys);quiet=true;}tap=0;tm=sys;if((a&1)==0){l.add(0,kn);l.add(0,2);}else msg(0,2,kn);if(!l.isEmpty())msg(0,l.stream().mapToInt(x->x).toArray());}d="knob "+kn;break;}
            case 8:{int n=a%12;if(n!=mode){mode=n;msg(0,1,mode);quiet=true;}d="mode "+mode;break;}
            case 9:{int n=a%6;if(n!=ts){ts=n;msg(0,0x34,ts+(v==1&&opt?6:0));}d="tap setting "+ts;break;}
            case 10:case 11:{opt=!opt;if(v==1)msg(0,0x34,ts+(opt?6:0));d="option "+opt;break;}
            case 12:case 13:{mode=a%12;kn=b%128;tap=c&1;t=50+(c>>1)%1950;tm=(a>>8)&1;loadMem(mode,kn,tap,t,tm);quiet=true;d="load "+mode+" knob "+kn+" tap "+tap+" t "+t+" long "+tm;break;}
            case 14:case 15:{tw=1-tw;msg(0,0x3b,tw);d="twist "+tw;break;}
            case 16:{msg(0,0x3a,a&1);d="warp "+(a&1);break;}
            case 17:{mode=a%12;kn=b%128;tap=c&1;t=50+(c>>1)%1950;tm=(a>>8)&1;msg(1+(b>>10&1),1,mode,2,kn,0x1b,tap,0x1c,t,0x1d,tm);quiet=true;d="same-engine load "+mode+" knob "+kn+" tap "+tap+" t "+t+" long "+tm;break;}
          }
          h+=" | "+d;g=E();if(v==0)sm.add(g.moves);else ck(quiet||g.moves<=sm.get(i),"heads move while they sound: "+g.moves+", stock "+sm.get(i)+" "+h);
          ck(g.mute==1,"tap heads left muted "+v+" "+h);
          if(z[4]<0){now+=20000;if(tw==0&&v==1)tables(h,rd((cur()==0?OA:OB)+0x28));double[] s=new double[6];s[0]=g.sel;s[1]=g.smooth;for(int n=0;n<4;n++)s[2+n]=dsp.plays(g,n);
            if(v==0)ref.add(s);else{double[] k=ref.get(ri++);chk++;double[] want=heads(mode,t,ts);
              if(tap==1&&opt){tapd++;if(g.sel==0)mot++;for(int n=0;n<4;n++)if(dsp.head(n)){if(tw==0||type!=2||g.sel!=0)ck(Math.abs(s[2+n]-want[n])<1.6+0.004*want[n],"tapped time: head "+(n+1)+" plays "+(float)s[2+n]+" wanted "+want[n]+" selector "+g.sel+" "+h);if(g.sel!=0&&tw==0&&owned()){double e=g.age(n);ck(Math.abs(e-want[n])<1.6+0.035*want[n],"silent motor head "+(n+1)+" at "+(float)e+" wanted "+want[n]+" "+h);}}}
              else{ck(s[0]==k[0],"selector "+s[0]+" stock "+k[0]+" "+h);for(int n=0;n<4;n++)if(dsp.head(n))ck(Math.abs(s[2+n]-k[2+n])<0.05+0.002*k[2+n],"head "+(n+1)+" plays "+(float)s[2+n]+" stock "+(float)k[2+n]+" "+h);}}}
          else now+=z[4];}}}
    o.println("random seed "+seed+": "+chk+" settled comparisons, "+tapd+" with a tapped time and the option on, "+mot+" of them on the motor heads");dsp=null;}
  // power-on settings menu: TAP SETTING is shown and changed as 0-5, the option survives; stock range for the others
  void menu()throws Exception{Set<Long> none=new HashSet<>();long OBM=0x601E8400L;
    for(int v=0;v<12;v++)for(int steps=0;steps<8;steps++){load(patched);filled=false;prm.clear();for(int id=0x20;id<0x36;id++)prm.put(id,1);prm.put(0x32,16);prm.put(0x34,v);opn=0;for(int i=0;i<0x60;i+=4)wr(OBM+i,0);wr(OBM+0xc,0x60060134);log.clear();
      regs();w("r5",OBM);w("sp",SP-0x20);w("r4",0);w("r0",0);go(0x6001B918L,Set.of(0x6001B940L));ck(rd(OBM+0x24+8)==v%6,"menu shows "+rd(OBM+0x24+8)+" for "+v);
      wr(OBM+0x18,2);for(int s=0;s<steps;s++){regs();w("r5",OBM);w("r6",0x60064838L);w("r4",rd(OBM+0x24+8));go(0x6001B8C8L,Set.of(0x6001B8E2L));}
      ck(rd(OBM+0x24+8)==(v+steps)%6,"menu steps");w("sp",SP);regs();w("r0",OBM);go(0x6001B948L,Set.of(0x6001B976L));ck(prm.get(0x34)==(v+steps)%6+(v>=6?6:0)&&prm.get(0x33)==1&&prm.get(0x32)==16&&prm.get(0x35)==1,"menu saves "+prm);}
    // other settings keep their own highest value
    for(int id:new int[]{0x28,0x33,0x35,0x21,0x32}){load(patched);int mn=rd(0x600644F8L+id*16),mx=rd(0x600644F8L+id*16+4);for(int i=0;i<0x60;i+=4)wr(OBM+i,0);for(int c=mn;c<=mx;c++){regs();w("r5",OBM);w("r6",0x600644F8L+id*16);w("r4",c);go(0x6001B8C8L,Set.of(0x6001B8E2L));ck(rd(OBM+0x24)==(c==mx?mn:c+1),"menu range id "+id);}}
    o.println("settings menu done");}
  void buttons(int base)throws Exception{ load(patched);
    // 5e'. all three buttons: numbers of single and double actions. {name, presses, INPUT single, double, TAPE single, double, MEMORY single, double}
    int M=100000; Object[][] tt={{"TAPE single",new int[]{-100},0,0,1,0,0,0},{"TAPE two singles",new int[]{-100,-1100},0,0,2,0,0,0},{"TAPE double",new int[]{-100,-340},0,0,0,1,0,0},{"TAPE two quick singles",new int[]{-100,-410},0,0,2,0,0,0},{"TAPE triple",new int[]{-100,-300,-500},0,0,1,1,0,0},{"TAPE quad",new int[]{-100,-300,-500,-700},0,0,0,2,0,0},
      {"MEMORY single",new int[]{M+100},0,0,0,0,1,0},{"MEMORY two singles",new int[]{M+100,M+1100},0,0,0,0,2,0},{"MEMORY double",new int[]{M+100,M+340},0,0,0,0,0,1},{"MEMORY two quick singles",new int[]{M+100,M+410},0,0,0,0,2,0},{"MEMORY triple",new int[]{M+100,M+300,M+500},0,0,0,0,1,1},{"MEMORY quad",new int[]{M+100,M+300,M+500,M+700},0,0,0,0,0,2},
      {"INPUT then TAPE",new int[]{100,-300},1,0,1,0,0,0},{"TAPE then MEMORY",new int[]{-100,M+300},0,0,1,0,1,0},{"MEMORY then TAPE then INPUT",new int[]{M+100,-200,300},1,0,1,0,1,0},{"all double",new int[]{100,-150,M+200,300,-350,M+400},0,1,0,1,0,1},
      {"MEMORY then TAPE double",new int[]{M+100,-300,-540},0,0,0,1,1,0},{"MEMORY then TAPE double (2)",new int[]{M+100,-450,-690},0,0,0,1,1,0},{"MEMORY then TAPE late",new int[]{M+100,-490},0,0,1,0,1,0},{"MEMORY double and TAPE between",new int[]{M+100,-200,M+300},0,0,1,0,0,1},
      {"TAPE five doubles",new int[]{-100,-300,-1100,-1300,-2100,-2300,-3100,-3300,-4100,-4300},0,0,0,5,0,0},{"MEMORY six doubles",new int[]{M+100,M+300,M+1100,M+1300,M+2100,M+2300,M+3100,M+3300,M+4100,M+4300,M+5100,M+5300},0,0,0,0,0,6}};
    for(Object[] x:tt)for(int off=0;off<50;off+=10){blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);prm.put(0,0);prm.put(0x34,base);int[] ps=((int[])x[1]).clone();for(int i=0;i<ps.length;i++)ps[i]+=ps[i]<0?-off:off;play(10,7000,0,ps);int[] n=new int[6];
      for(String q:log){if(q.startsWith("set 20="))n[0]++;if(q.startsWith("set 23="))n[1]++;if(q.startsWith("set 0="))n[2]++;if(q.startsWith("set 34="))n[3]++;if(q.startsWith("mem"))n[4]++;if(q.startsWith("set 27="))n[5]++;}
      boolean ok=true;for(int i=0;i<6;i++)ok&=n[i]==(Integer)x[2+i];
      ck(ok&&prm.get(0x27)==n[5]%5&&prm.get(0)==n[2]%2&&prm.get(0x34)==base+6*(n[3]%2)&&prm.get(0x1f)==(2+n[4])%5&&prm.get(0x20)==n[0]%2&&prm.get(0x23)==(1+n[1])%2,x[0]+" +"+off+": "+Arrays.toString(n)+" "+prm);
      int[] ml={12,7,6,5,4};boolean dl=true;for(int i=0;i<5;i++)dl&=led.get(ml[i])==(prm.get(0x1f)==i?1:0);
      ck(dl&&led.get(9)==1-prm.get(0)&&led.get(8)==prm.get(0)&&led.get(11)==1-prm.get(0x20)&&(rd(RBL)&255)==0&&(rd(BL)&255)==0&&(rd(TBL)&255)==0&&rd(PEND)==0&&rd(TPEND)==0&&rd(MPEND)==0,"display after "+x[0]+" "+led);
      if(off==0&&base==0)o.println(x[0]+": INPUT "+n[0]+"/"+n[1]+", TAPE "+n[2]+"/"+n[3]+", MEMORY "+n[4]+"/"+n[5]+" (single/double)");}
  }
  // stock image, patched image, report folder, parts. Several of these run at the same time: each takes the next part that
  // nobody has claimed yet, and runs it in a new object, so that no part sees anything of another one
  public void run()throws Exception{
    String[] a=getScriptArgs();
    for(int i=3;i<a.length;i++){try{Files.createDirectory(Paths.get(a[2],"claim"+a[i]));}catch(FileAlreadyExistsException x){continue;}
      long b=System.currentTimeMillis();EmuTest t=new EmuTest();t.currentProgram=currentProgram;t.monitor=monitor;t.runPart(a,Integer.parseInt(a[i]));
      Files.writeString(Paths.get(a[2],"times.txt"),"part "+a[i]+" took "+(System.currentTimeMillis()-b)/1000+" s\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
  }
  void runPart(String[] a,int part)throws Exception{
    stock=Files.readAllBytes(Paths.get(a[0]));patched=Files.readAllBytes(Paths.get(a[1]));o=new PrintWriter(new FileWriter(a[2]+"/report"+part+".txt"));
    e=new EmulatorHelper(currentProgram); Set<Long> none=new HashSet<>();
    try{
    if(part==0||part==1){ load(patched);
    // 1. smoother: stock vs patched, same period streams, compare return value + whole object + ring buffer
    Random rnd=new Random(7); int cmp=0;
    for(int t=0;t<60;t++){ int n=14; int[] seq=new int[n]; int base=60+rnd.nextInt(1900);
      for(int i=0;i<n;i++){ if(t%3==1&&i==n/2)base=60+rnd.nextInt(1900); seq[i]=base+(t%2==0?rnd.nextInt(3)-1:rnd.nextInt(25)-12);}
      String[] res=new String[2];
      for(int v=0;v<2;v++){ load(v==0?stock:patched); objInit(t%4==0?-1:base); StringBuilder sb=new StringBuilder();
        for(int p:seq){regs();w("r0",OBJ);w("r1",p);go(0x6000E60CL,none);ck(saved(),"smoother regs v"+v);sb.append(r("r0")).append(':');for(int i=0;i<0x80;i+=4)sb.append(rd(OBJ+i)).append(',');for(int i=0;i<12;i++)sb.append(rd(BUF+4*i)).append(',');sb.append('\n');}
        res[v]=sb.toString();}
      ck(res[0].equals(res[1]),"smoother differs, stream "+t);cmp+=n;}
    o.println("smoother stock==patched on "+cmp+" calls");
    load(patched);
    // 2. rr_hook while synced: all knob values
    for(int lng=0;lng<2;lng++)for(int per:new int[]{250,333,500,750,1000,1500})for(int kn=0;kn<128;kn+=(per==500?1:9)){
      objInit(per);wr(OBJ,1);now=5000;wr(OBJ+0x10,4500);prm.clear();prm.put(0x26,lng);prm.put(2,kn);log.clear();regs();
      long s=go(0x60014460L,Set.of(0x60014464L)); int exp=want(per,kn,lng);
      ck(s==END&&saved()&&prm.getOrDefault(0x1c,-1)==exp&&prm.getOrDefault(0x1b,-1)==1,"rr "+per+" knob "+kn+" long "+lng+" got "+prm+" want "+exp);}
    // 3. rr_hook not synced / stale clock -> stock path with stock stack layout
    for(int c=0;c<3;c++){objInit(c==2?0:500);wr(OBJ,c==0?0:1);now=20000;wr(OBJ+0x10,c==1?10000:19900);log.clear();regs();
      long s=go(0x60014460L,Set.of(0x60014464L));ck(s==0x60014464L&&log.isEmpty()&&r("sp")==SP-0x58&&rd(SP-4)==(int)(END|1),"rr free case "+c);}
    // 4. real tick handler: 120 BPM, 24 ppqn, 6 beats, knob at 1/8 zone
    objInit(500);wr(OBJ,1);prm.clear();prm.put(0x26,0);prm.put(2,64);log.clear();
    for(int i=0;i<150;i++){now=30000+(long)(i*500.0/24);regs();w("r0",OBJ);go(0x6000E964L,none);ck(saved(),"tick regs");}
    o.println("120 BPM, knob 64: "+log); ck(prm.getOrDefault(0x1c,-1)==want(500,64,0),"tick result "+prm);
    }
    if(part==0||part==2){ load(patched);
    // 5. INPUT button timelines, through the real release handler 0x6001BD66 and periodic slot 0x6001BD62
    Object[][] tl={{"single",new int[]{100},1,0},{"double 200ms",new int[]{100,300},0,1},{"double 240ms",new int[]{100,340},0,1},{"two quick singles 310ms",new int[]{100,410},2,0},{"two singles",new int[]{100,1100},2,0},
      {"triple",new int[]{100,300,500},1,1},{"quad",new int[]{100,300,500,700},0,2}};
    for(Object[] x:tl){wr(PEND,0);wr(PEND-4,0);wr(TPEND,0);wr(TPEND-4,0);wr(MPEND,0);wr(MPEND-4,0);wr(RBL,0);prm.clear();prm.put(0x20,0);prm.put(0x23,1);int[] ps=(int[])x[1];log.clear();int k=0;
      for(int t=0;t<2500;t+=10){now=100000+t;
        if(k<ps.length&&ps[k]==t){k++;regs();w("r0",0x1234);w("r1",0);w("r2",0);go(0x6001BD66L,none);ck(r("r0")==1&&saved(),"release ret");}
        if(t%50==0){regs();go(0x6001BD62L,none);ck(saved(),"tick regs");}}
      int in=0,di=0,pe=0;for(String s:log){if(s.startsWith("set 20"))in++;if(s.startsWith("set 23"))di++;if(s.equals("periodic"))pe++;}
      o.println(x[0]+": input toggles "+in+", direct toggles "+di+"  "+prm);ck(in==(Integer)x[2]&&di==(Integer)x[3]&&pe==50,(String)x[0]);}
    // held second press: nothing may fire while held; wasLong release ignored
    wr(PEND,0);log.clear();now=200000;regs();w("r1",0);w("r2",0);go(0x6001BD66L,none);wr(PEND-4,1);for(int t=50;t<2000;t+=50){now=200000+t;regs();go(0x6001BD62L,none);}
    wr(PEND-4,0);regs();w("r1",0);w("r2",1);go(0x6001BD66L,none);now+=50;regs();go(0x6001BD62L,none);
    ck(log.stream().noneMatch(s->s.startsWith("set"))&&rd(PEND)==0,"tap then hold "+log);
    }
    if(part==0||part==3){ load(patched);
    // 5b. Direct blink, through the real release handler, periodic slot and complete LED redraw
    for(int dir=0;dir<2;dir++)for(int in=0;in<2;in++)for(int extra:new int[]{0,10,30}){
      int N=in==0?11:10,D=21-N,fl=dir==0?4:2,len=dir==0?100:300; blinkInit(in,dir); play(10,3000,extra,100,300);
      List<int[]> n=hist.get(N),d=hist.get(D); // N = normally lit LED, D = normally dark one
      boolean ok=n.size()==2*fl+3&&d.size()==2*fl+1; // N: lit, (dark, lit) x flashes, dark, lit   D: dark, (lit, dark) x flashes
      for(int i=1;ok&&i<=2*fl;i++){ok&=d.get(i)[1]==i%2&&n.get(i+1)[1]==i%2&&d.get(i)[0]==n.get(i+1)[0];if(i>1)ok&=d.get(i)[0]-d.get(i-1)[0]==len;}
      ok=ok&&n.get(1)[1]==0&&n.get(2)[0]-n.get(1)[0]>=len-50&&n.get(2*fl+2)[0]-n.get(2*fl+1)[0]==len;
      for(int l=0;l<13;l++)if(l!=10&&l!=11)ok&=hist.get(l).size()==1;
      ck(ok&&led.get(N)==1&&led.get(D)==0&&(rd(BL)&255)==0&&prm.get(0x20)==in&&prm.get(0x23)==1-dir,"blink dir "+dir+" input "+in+" extra "+extra+" G "+show(11)+" | L "+show(10));
      if(extra==0)o.println("Direct "+(dir==0?"off->on":"on->off")+", input "+(in==0?"GUITAR":"LINE")+":\n   GUITAR "+show(11)+"\n   LINE   "+show(10));}
    }
    if(part==0||part==4){ load(patched);
    // idle: the complete redraw is the same as stock for all settings
    for(int in=0;in<3;in++)for(int tape=0;tape<2;tape++)for(int mem=0;mem<6;mem++)for(int md=0;md<12;md++)for(int hold=0;hold<3;hold++){Map<?,?>[] q=new Map<?,?>[2];
      for(int v=0;v<2;v++){if(v==0)e.writeMemory(A(0x6001BE2CL),Arrays.copyOfRange(stock,0x1BE2C,0x1C030));else e.writeMemory(A(0x6001BE2CL),Arrays.copyOfRange(patched,0x1BE2C,0x1C030));
        wr(BL,0);wr(PANEL+0xc,hold==1?100:0);wr(PANEL+0x10,hold==2?700:0);prm.clear();prm.put(0x20,in);prm.put(0,tape);prm.put(1,md);prm.put(0x1f,mem);led.clear();redraw();q[v]=new TreeMap<>(led);}
      ck(q[0].equals(q[1])&&q[0].size()==13,"idle redraw in "+in+" "+q[0]+" "+q[1]);}
    }
    if(part==0||part==5){ load(patched);
    // lock indication wins during a blink
    blinkInit(0,0);play(10,500,0,100,300);wr(PANEL+0x10,700);redraw();boolean lk=true;for(int l=0;l<13;l++)lk&=led.get(l)==0x24;ck(lk,"lock indication "+led);
    // play mode left mid-blink and entered again: no rest of the blink, no rest of a first press
    for(int cut=300;cut<1900;cut+=50){blinkInit(0,1);play(10,cut,0,100,300);regs();w("r0",PANEL);w("r1",50);w("r4",PANEL);w("r5",0);
      long z=go(0x6001C11CL,Set.of(0x6001C120L));ck(z==0x6001C120L&&(rd(BL)&0xffff)==0&&rd(PEND)==0&&rd(MPEND)==0&&(rd(TBL)&0xffff)==0&&rd(PANEL+4)==50&&rd(PANEL+8)==50&&r("sp")==SP&&r("r4")==PANEL&&r("r5")==0,"enter "+cut);
      redraw();ck(led.get(11)==1&&led.get(10)==0,"display after enter "+cut);}
    // a new double press during a blink restarts it with its own pattern; a single press only moves the display
    blinkInit(0,0);play(10,4000,0,100,300,500,700);o.println("on, then off 0.4 s later: GUITAR "+show(11));ck(prm.get(0x23)==0&&led.get(11)==1&&led.get(10)==0,"two double presses");
    ck(show(11).equals("0ms=1 300ms=0 350ms=1 450ms=0 550ms=1 650ms=0 950ms=1 1250ms=0 1550ms=1 1850ms=0 2150ms=1"),"restart pattern "+show(11));
    for(int off=0;off<50;off+=10)for(int d=0;d<2;d++){blinkInit(0,d);play(10,3000,10,100,310+off);List<int[]> h=hist.get(10);int fl=d==0?4:2,len=d==0?100:300;boolean k=h.size()==2*fl+1;for(int i=2;k&&i<=2*fl;i++)k&=h.get(i)[0]-h.get(i-1)[0]==len;ck(k,"off-grid "+off+" "+show(10));}
    for(int cut=110;cut<350;cut+=30){blinkInit(0,1);play(10,cut,0,100);ck(rd(PEND)!=0,"pending precondition "+cut);regs();w("r0",PANEL);w("r1",50);w("r4",PANEL);w("r5",0);go(0x6001C11CL,Set.of(0x6001C120L));ck(rd(PEND)==0,"enter leaves first press "+cut);nb("enter");play(cut+10,cut+900,0,cut+50);ck(prm.get(0x23)==1&&prm.get(0x20)==1,"press after enter "+cut+" "+prm);}
    blinkInit(0,0);play(10,1500,0,100);ck(hist.get(11).size()==2&&hist.get(10).size()==2&&led.get(10)==1&&prm.get(0x23)==0,"single press must not blink "+show(11));
    }
    if(part==0||part==7){ load(patched);
    // 5d. MEMORY: double press timelines for both preferences, all types and both tape settings
    int[] LEDS={12,7,6,5,4};
    for(int pref=0;pref<2;pref++)for(int ty=0;ty<5;ty++)for(int mem:new int[]{0,1,2,3,4,99}){
      blinkInit(0,1);prm.put(0x35,pref);prm.put(0x27,pref==0?ty:3);prm.put(0x1e,pref==0?2:ty);prm.put(0,1);prm.put(0x1f,mem);redraw();hist.clear();redraw();
      play(10,2000,mem==2?10:0,100100,100300); int nt=(ty+1)%5;
      ck(prm.get(pref==0?0x27:0x1e)==nt&&prm.get(pref==0?0x1e:0x27)==(pref==0?2:3)&&prm.get(0)==1&&prm.get(0x20)==0&&prm.get(0x23)==1&&prm.get(0x35)==pref&&prm.get(0x1f)==mem,"reverb next pref "+pref+" type "+ty+" "+prm);ck(prm.get(0x34)==0&&log.stream().noneMatch(q->q.startsWith("mem")),"MEMORY double press must not change memory");
      boolean ok=true;for(int k=0;k<5;k++){List<int[]> h=hist.get(LEDS[k]);boolean cur=mem==k;int n=(cur?1:0);
        if(k==nt){ok&=h.size()==9+2*n;for(int i=1;ok&&i<=8;i++){ok&=h.get(i+n)[1]==i%2;if(i>1)ok&=h.get(i+n)[0]-h.get(i+n-1)[0]==100;}}
        else ok&=h.size()==1+2*n;
        ok&=led.get(LEDS[k])==n;}
      for(int l:new int[]{0,1,2,3,8,9,10,11})ok&=hist.get(l).size()==1;
      ck(ok&&(rd(RBL)&255)==0,"reverb blink pref "+pref+" type "+ty+" mem "+mem+" LED "+LEDS[nt]+": "+show(LEDS[nt]));
      if(pref==0&&mem==0)o.println("MEMORY double tap, type "+ty+" -> "+nt+", memory MANUAL shown: LED "+LEDS[nt]+" "+show(LEDS[nt]));}
    }
    if(part==0||part==8)buttons(0); if(part==0||part==11)buttons(3); if(part==0||part==12)buttons(5);
    if(part==0||part==13){ load(patched);
    // TAPE double press: both tape LEDs flash 4x fast (glide on) or 2x slow (off), whichever tape is selected; other LEDs untouched
    for(int on=0;on<2;on++)for(int tp=0;tp<2;tp++)for(int extra:new int[]{0,10,30}){blinkInit(0,1);prm.put(0,tp);prm.put(0x34,on==1?2:8);redraw();hist.clear();redraw();int N=tp==0?9:8,D=17-N,fl=on==1?4:2,len=on==1?100:300;play(10,3000,extra,-100,-300);
      List<int[]> n=hist.get(N),d=hist.get(D);boolean ok=n.size()==2*fl+3&&d.size()==2*fl+1;
      for(int i=1;ok&&i<=2*fl;i++){ok&=d.get(i)[1]==i%2&&n.get(i+1)[1]==i%2&&d.get(i)[0]==n.get(i+1)[0];if(i>1)ok&=d.get(i)[0]-d.get(i-1)[0]==len;}
      for(int l=0;l<13;l++)if(l!=8&&l!=9)ok&=hist.get(l).size()==1;
      ck(ok&&led.get(N)==1&&led.get(D)==0&&prm.get(0)==tp&&prm.get(0x34)==(on==1?8:2),"tape blink on="+on+" tape "+tp+" 9: "+show(9)+" | 8: "+show(8));
      if(extra==0&&tp==0)o.println("glide "+(on==1?"on":"off")+": TAPE LEDs "+show(9)+" | "+show(8));}
    // MEMORY single press: same target as stock, for every extent and number
    for(int ex=1;ex<=4;ex++)for(int m:new int[]{0,1,2,3,4,5,99,126}){int[] q=new int[2];for(int v=0;v<2;v++){load(v==0?stock:patched);blinkInit(0,1);prm.put(0x28,ex);prm.put(0x1f,m);log.clear();
      if(v==0){filled=false;regs();w("r0",0x1234);w("r1",2);w("r2",0);go(0x6001BD66L,none);ck(r("r0")==1&&saved(),"stock memory press");}else play(10,1000,0,100100);
      q[v]=prm.get(0x1f);ck(log.stream().filter(z->z.startsWith("mem")).count()==1,"one memory step");}ck(q[0]==q[1],"memory step extent "+ex+" from "+m+": "+q[0]+" / "+q[1]);}
    load(patched);
    // all three blinks at the same time do not disturb each other
    blinkInit(0,0);prm.put(0x35,0);prm.put(0x27,0);redraw();play(10,3000,0,100,-150,100200,300,-350,100400);ck(lit(10)==4&&lit(8)==4&&lit(7)==4&&led.get(11)==1&&led.get(9)==1&&led.get(6)==1,"three blinks "+show(10)+" / "+show(8)+" / "+show(7));
    // second double tap during the blink: moves on to the next LED with 4 full flashes
    blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);redraw();play(10,3000,0,100100,100300,100500,100700);ck(lit(6)==6&&led.get(6)==1&&led.get(7)==0&&prm.get(0x27)==2,"restart reverb blink "+show(6)); // lit before + 4 flashes + lit after: LED 6 is also the memory shown
    // delay of a single press: not before 250 ms, done by 300 ms, whenever it falls between two ticks
    for(int sw=0;sw<3;sw++)for(int at=100;at<150;at+=10){int id=sw==0?0x20:sw==1?0:0x1f;blinkInit(0,1);prm.put(0,0);prm.put(0x1f,0);int t0=sw==0?at:sw==1?-at:100000+at;play(10,at+240,0,t0);ck(prm.get(id)==0,"acts too early "+sw+" "+at);play(at+250,at+300,0);ck(prm.get(id)==1,"acts too late "+sw+" "+at);}
    // slow second tap: pressed in time, released late = still a double press; held on for longer = the first tap is dropped
    for(int sw=0;sw<3;sw++)for(int rel:new int[]{610,700,900,1090,1110,1500}){blinkInit(0,1);prm.put(0,0);prm.put(0x1f,0);prm.put(0x35,0);prm.put(0x27,0);long h=PEND-4+0x18*sw;int a1=sw==0?100:sw==1?-100:100100,a2=sw==0?rel:sw==1?-rel:100000+rel;
      play(10,330,0,a1);wr(h,1);play(340,rel-10,0);wr(h,0);play(rel,rel+1500,0,a2);int one=prm.get(sw==0?0x20:sw==1?0:0x1f),two=sw==0?1-prm.get(0x23):sw==1?prm.get(0x34)/6:prm.get(0x27);
      ck(rel<=1100?(one==0&&two==1):(one==1&&two==0),"slow second tap "+sw+" "+rel+": single "+one+" double "+two);}
    // memory change while presses wait: TAPE and MEMORY are dropped, INPUT (a system setting) is not
    for(int at=110;at<=330;at+=20)for(int m:new int[]{0,1,4,0x7e,0xfe}){blinkInit(0,1);prm.put(0,0);prm.put(0x35,0);prm.put(0x27,0);play(10,at,0,-100,100100,100);ck(rd(TPEND)!=0&&rd(PEND)!=0&&rd(MPEND)!=0,"presses waiting "+at);memLoad(m);ck(rd(TPEND)==0&&rd(MPEND)==0&&rd(PEND)!=0,"memory load clears TAPE and MEMORY only");play(at+10,2000,0);ck(prm.get(0)==0&&prm.get(0x27)==0&&prm.get(0x34)==0&&prm.get(0x20)==1&&log.stream().noneMatch(q->q.startsWith("mem")),"presses then memory at "+at+" "+prm);}
    // tap, memory change, tap: one tape switch in the new memory (as stock), no double press
    blinkInit(0,1);prm.put(0,0);play(10,200,0,-100);memLoad(2);play(210,2000,0,-300);ck(prm.get(0)==1&&prm.get(0x34)==0,"tap, memory, tap "+prm);
    // memory change after a double press: the new type and its blink stay
    blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);redraw();play(10,400,0,100100,100300);memLoad(1);play(410,2000,0);ck(prm.get(0x27)==1&&(rd(RBL)&255)==0,"double press, then memory");
    // stock does the same register work there
    load(stock);filled=false;memLoad(3);load(patched);
    // locked panel: nothing happens on any button
    blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);prm.put(0,0);locked=1;play(10,1500,0,100,300,-600,-800,100900,101100);ck(log.stream().noneMatch(q->q.startsWith("set")||q.startsWith("mem"))&&rd(PEND)==0&&rd(TPEND)==0&&rd(MPEND)==0,"locked "+log.size());locked=0;
    // tap then hold (panel lock on TAPE, memory write on MEMORY): the long release is ignored and the first tap is dropped
    for(int sw=1;sw<3;sw++){blinkInit(0,1);prm.put(0,0);press(sw);long h=PEND-4+0x18*sw;wr(h,1);for(int t=50;t<2000;t+=50){now=T0+t;tick();}wr(h,0);regs();w("r0",0x1234);w("r1",sw);w("r2",1);go(0x6001BD66L,none);now+=50;tick();ck(log.stream().noneMatch(q->q.startsWith("set")||q.startsWith("mem"))&&rd(h+4)==0,"tap then hold "+sw);}
    // lock indication wins; play mode entered again mid-blink: nothing left over
    blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);play(10,500,0,-100,100100,-300,100300);wr(PANEL+0x10,700);redraw();boolean l2=true;for(int l=0;l<13;l++)l2&=led.get(l)==0x24;ck(l2,"lock indication during blinks");
    for(int cut=110;cut<1300;cut+=30){blinkInit(0,1);prm.put(0x35,0);prm.put(0x27,0);prm.put(0,0);play(10,cut,0,-100,100100,-300,100300);regs();w("r0",PANEL);w("r1",50);w("r4",PANEL);w("r5",0);go(0x6001C11CL,Set.of(0x6001C120L));
      ck((rd(RBL)&0xffff)==0&&(rd(TBL)&0xffff)==0&&rd(TPEND)==0&&rd(MPEND)==0&&r("r4")==PANEL&&r("sp")==SP,"enter after presses "+cut);nb("enter");redraw();ck(led.get(6)==1&&led.get(7)==0&&led.get(12)==0&&led.get(9)==1&&led.get(8)==0,"display after enter "+cut);}
    // 5e. task set-up, whose five debug prints were cut: same calls in the same order and same object as stock
    for(int f34=0;f34<2;f34++){Object[] q=new Object[2];for(int v=0;v<2;v++){load(v==0?stock:patched);calls=new ArrayList<>();for(int i=0;i<0x100;i+=4)wr(PANEL+i,0x100+i);wr(PANEL,(int)PANEL+0x300);wr(PANEL+0x30c,0x60001235);wr(PANEL+0x254,0x7777);wr(PANEL+0x34,f34);
        regs();w("r0",PANEL);long z=go(0x600088C8L,Set.of(0x6000897CL));ck(z==0x6000897CL&&r("sp")==SP&&r("r4")==0x44440004L&&r("lr")==(END|1),"set-up exit");StringBuilder b=new StringBuilder(calls+" r0="+r("r0")+" r1="+r("r1"));for(int i=0;i<0x100;i+=4)b.append(' ').append(rd(PANEL+i));q[v]=b.toString();}
      calls=null;ck(q[0].equals(q[1])&&((String)q[0]).contains("60008a78"),"task set-up "+q[0]+" / "+q[1]);if(f34==1)o.println("task set-up calls: "+((String)q[0]).substring(0,130));}
    }
    if(part==0||part==9)glideOff();
    if(part==0||part==10)directed(0,0); if(part==0||part==17)directed(1,0); if(part==0||part==19)directed(0,1); if(part==0||part==20)directed(1,1);
    if(part==0||part==14)random(100,60); if(part==0||part==15)random(200,60); if(part==0||part==18)random(300,60); if(part==0||part==16)menu();
    if(part==0||part==6){ load(patched);
    // 5c. RegistUserEvent, whose debug print was cut: same result and same object as stock
    for(int id=-5;id<26;id++)for(int had=0;had<2;had++){int[][] q=new int[2][0x41];for(int v=0;v<2;v++){load(v==0?stock:patched);for(int i=0;i<0x100;i+=4)wr(OBJ+i,0);wr(OBJ+0x2c,had==0?0:-1);regs();w("r0",OBJ);w("r1",id);w("r2",0x60001235L);go(0x600087D0L,none);ck(saved(),"regist regs");
      for(int i=0;i<0x40;i++)q[v][i]=rd(OBJ+4*i);q[v][0x40]=(int)r("r0");}ck(Arrays.equals(q[0],q[1]),"RegistUserEvent id "+id);}
    // 6. USB hook per boot mode
    for(int m=0;m<4;m++){log.clear();regs();w("r4",OBJ);wr(OBJ+0x30,m);long s=go(0x6000B50CL,Set.of(0x6000B518L,0x6000B520L,0x6000B534L));
      o.println("boot mode "+m+" -> "+Long.toHexString(s)+" "+log);ck(s==(m==2?0x6000B534L:m==3?0x6000B520L:0x6000B518L)&&log.equals(m==0?List.of("usb0"):List.of())&&r("r4")==OBJ,"usb mode "+m);}
    }
    }catch(Exception x){fails++;o.println("EXC "+x);x.printStackTrace(o);}
    o.println("prints seen "+prints);
    o.println("part "+part+": checks "+checks+"  fails "+fails);o.close();e.dispose();
  }
}

package com.gtl.enhancedcore.common.mlf;
/** Clock in authored frames (20 fps = one frame per tick); no recipe timing or payment is changed. */
public record Mlf1Clock(byte state,byte mode,long tick,float source,float cutFrame){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public static Mlf1Clock idle(long now){return new Mlf1Clock(IDLE,(byte)-1,now,0,0);}
 public boolean drive(){return state==RUN;}
 public float frame(long now,float partial){
   if(state==IDLE)return 0;
   double d=Math.max(0,(double)(now-tick)+partial),f=source+d;
   if(state==DRAIN)return (float)Math.min(320,f);
   if(source>=208){if(f<320)return(float)f;f-=320;}
   return(float)(f<208?f:112+(f-112)%96);
 }
 public boolean allowMaterial(int feedFrame){return mode>=1 && (state==RUN || state==DRAIN && cutFrame>=feedFrame);}
 private static double theta(float f,int g){
   double u=Math.min(304,Math.max(0,f-8)),n=g==0?-6:g==1?6:-3;
   double e=u<16?u*u/32:u>288?288-(304-u)*(304-u)/32:u-8;
   return Math.PI*2*n*e/288;
 }
 /** Same per-frame quaternions as source rig.py; constant-axis SLERP interpolates their angles. */
 public float angle(int group,long now,float partial){float f=frame(now,partial);int a=(int)f,b=Math.min(320,a+1);return(float)(theta(a,group)+(theta(b,group)-theta(a,group))*(f-a));}
 public Mlf1Clock set(boolean on,byte m,long now){
   if(!on){if(state==IDLE)return this;float f=frame(now,0);
     if(state==DRAIN)return f>=320?idle(now):this;
     return new Mlf1Clock(DRAIN,mode,now,f,f);}
   if(m<1||m>24)m=-1;
   if(state==RUN && m==mode)return this;
   // Repeated payments never restart the steady loop. Sources share the delivered material palette.
   return new Mlf1Clock(RUN,m,now,state==IDLE?0:frame(now,0),0);
 }
}

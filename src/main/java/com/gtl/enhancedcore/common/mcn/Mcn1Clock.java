package com.gtl.enhancedcore.common.mcn;
/** Each physical pocket has its own last admission; no batch-boundary resets, no new lots when draining. */
public record Mcn1Clock(boolean drive,boolean plasma,long tick,float start,int mask,boolean tail,boolean hard) {
 public static Mcn1Clock idle(long t){return new Mcn1Clock(false,false,t,0,0,false,false);}
 static float birth(int g){return 35+((8-g)%8)*64;}
 static float last(float f,int g){float a=birth(g);return a+512*(float)Math.floor((f-a)/512.);}
 public double elapsed(long t,float p){return Math.max(0,(double)t-tick+p);}
 public double absolute(long t,float p){return start+elapsed(t,p);}
 public boolean rest(long t,float p){return !drive&&(!tail||elapsed(t,p)>=endAge());}
 private float home(){float lastExit=start;for(int g=0;g<8;g++)if((mask&(1<<g))!=0)lastExit=Math.max(lastExit,last(start,g)+390);return 20+512*(float)Math.ceil((lastExit-20)/512.);}
 private float endAge(){return hard?20:home()+20-start;}
 public float settle(long t,float p){return hard?(float)Math.min(1,elapsed(t,p)/20.):0;}
 public float frame(long t,float p){if(rest(t,p))return 0;if(hard)return start;
   double f=absolute(t,p);if(!drive&&tail&&f>=home())return(float)Math.min(1576,1556+f-home());return(float)(f<1044?f:532+(f-532)%512);}
 public boolean lot(int g,long t,float p){if(!plasma||hard||rest(t,p))return false;double abs=absolute(t,p);
   float a=birth(g);double b=a+512*Math.floor((abs-a)/512.);return b>=0&&abs-b<390&&(b>=start&&drive||(mask&(1<<g))!=0&&b==last(start,g));}
 public Mcn1Clock set(boolean run,boolean kind,boolean cancel,long t){
   if(drive==run&&(!run||kind==plasma)&&(!cancel||drive||!tail||hard))return this;
   if(!run&&!drive&&!tail)return this;
   float f=frame(t,0);int m=0;for(int i=0;i<8;i++)if(lot(i,t,0))m|=1<<i;
   if(run){boolean keep=plasma&&kind&&!hard&&!rest(t,0);return new Mcn1Clock(true,kind,t,f==0?20:f,keep?m:0,false,false);}
   return new Mcn1Clock(false,plasma&&!cancel,t,f,cancel?0:m,true,cancel);
 }
}
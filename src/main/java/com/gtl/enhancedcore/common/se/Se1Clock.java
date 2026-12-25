package com.gtl.enhancedcore.common.se;
/** Play the authored path at 24 fps. A stopped mid-flight carrier proceeds to its safe low dock. */
public record Se1Clock(int state,boolean cast,long tick,float source,float offset){
 public static final int IDLE=0,RUN=1,DRAIN=2;
 public static Se1Clock idle(long n){return new Se1Clock(IDLE,false,n,0,0);}
 public float frame(long n,float pt){if(state==IDLE)return 0;double t=Math.max(0,(double)n-tick+pt)*1.2+source;
 if(state==DRAIN)return (float)Math.min(t,5952);return (float)(t<5880?t:120+(t-120)%5760);}
 public Se1Clock set(boolean on,boolean ignored,long n){float f=frame(n,0);
 if(on){if(state==RUN)return this;if(state==IDLE)return new Se1Clock(RUN,false,n,48,0);
 return new Se1Clock(RUN,false,n,f<=5880?f:120-(f-5880),0);}
 if(state==RUN)return new Se1Clock(DRAIN,false,n,f<120?5880+(120-f):f,0);
 if(state==DRAIN&&f>=5952)return idle(n);return this;}
}

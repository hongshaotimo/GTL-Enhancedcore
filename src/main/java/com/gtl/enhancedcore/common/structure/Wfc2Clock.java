package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import java.util.WeakHashMap;

/** One clock per controller, shared by local renderer and contacts. It uses only
 * the existing paid-work pulse and recipe state; no recipe or energy changes. */
public final class Wfc2Clock {
    public record Pose(int mode,float frame) {}
    private static final WeakHashMap<MultiblockControllerMachine,State> CLOCKS=new WeakHashMap<>();
    private static final long NONE=Long.MIN_VALUE;
    private static final class State {long tick=NONE,pulse=NONE,hold=NONE;double phase;boolean drive;}
    private Wfc2Clock(){}
    public static synchronized void remove(MultiblockControllerMachine m){CLOCKS.remove(m);}
    public static synchronized Pose sample(MultiblockControllerMachine m,long now,float partial,boolean effects){
        if(!(m instanceof WorkableMultiblockMachine w)||!m.isFormed()){CLOCKS.remove(m);return new Pose(0,0);}
        var s=CLOCKS.computeIfAbsent(m,key->new State());
        if(s.tick!=now){
            if(s.tick>now){s.tick=NONE;s.phase=0;s.pulse=NONE;s.hold=NONE;s.drive=false;}
            long dt=s.tick==NONE?0:Math.min(240,now-s.tick);
            var p=FactoryPresentation.of(w);long pulse=p==null?NONE:p.lastWorkTick();
            var l=w.getRecipeLogic();boolean enabled=l!=null&&l.isWorkingEnabled();boolean actual=enabled&&l.isWorking()&&!l.isWaiting();
            boolean fresh=pulse!=s.pulse&&pulse!=NONE&&pulse>=now-12&&pulse<=now+6;
            if(s.tick==NONE&&actual&&l.getTotalContinuousRunningTime()>0)s.phase=l.getTotalContinuousRunningTime()%160d;
            s.pulse=pulse;if(enabled&&(actual||fresh))s.hold=now+12;
            s.drive=enabled&&(actual||now<=s.hold);
            if(s.drive)s.phase=(s.phase+dt)%160d;
            else if(s.phase<=80)s.phase=Math.max(0,s.phase-4*dt);
            else {s.phase+=4*dt;if(s.phase>=160)s.phase=0;}
            s.tick=now;
        }
        double f=s.phase,d=Math.max(0,Math.min(1,partial));
        if(s.drive)f=(f+d)%160;
        else if(f<=80)f=Math.max(0,f-4*d);
        else if((f+=4*d)>=160)f=0;
        return new Pose(effects&&s.drive?1:0,Math.min((float)(f*1.2),Math.nextDown(192f)));
    }
}

package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.Wfc2Clock;
public final class Wfc2PoseBridge {
    public static final ThreadLocal<MultiblockControllerMachine> OWNER=new ThreadLocal<>();
    private Wfc2PoseBridge(){}
    public static Object pose(long tick,float partial,boolean effects){
        var m=OWNER.get();if(m==null)return null;
        var p=Wfc2Clock.sample(m,tick,partial,effects);return new OrbitalStationMotion.Pose(p.mode(),p.frame(),1);
    }
}

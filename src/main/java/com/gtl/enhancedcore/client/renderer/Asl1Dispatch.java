package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.common.asl.Asl1Network;
import com.gtl.enhancedcore.common.asl.Asl1Site;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
/** Inside the original material/scene passes: never a detached billboard or second block builder. */
public final class Asl1Dispatch {
    public static void receive(Asl1Network.Image image){Asl1Site.receive(Minecraft.getInstance().level,image);}
    public static boolean any(){return ShellClient.any() || Asl1Site.any(Minecraft.getInstance().level);}
    public static void world(RenderLevelStageEvent event,Matrix4f view,float light) {
        var l=Minecraft.getInstance().level;if(l==null||!Asl1Site.any(l))return;
        var eyes=event.getCamera().getPosition();long now=l.getGameTime();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        try(var pass=new GiantMachinePass()){
            for(var entry:Asl1Site.images(l)){
                if(!MachineView.visible(event,entry.bounds()))continue;
                // A revocation may be one client network tick away; locally invalidated owners must never draw ghosts.
                if(l.hasChunkAt(entry.controller())){
                    var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,entry.controller());
                    if(!(m instanceof MultiblockControllerMachine c) || !Asl1Site.ID.equals(c.getDefinition().getId()) || !c.isFormed())continue;
                }
                var model=new Matrix4f();GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                var clock=entry.clock();
                Asl1Renderer.draw(pass,model,event.getProjectionMatrix(),light,clock,now,partial,entry.fx(),entry.inputs());
            }
        }
    }
    public static void preview(com.gtl.enhancedcore.common.structure.DraconicModel.Placement p,int inputs){
        var c=p.center();Matrix4f mv=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)c.x,(float)c.y,(float)c.z).mul(p.basis());
        try(var pass=new GiantMachinePass()){Asl1Renderer.draw(pass,mv,RenderSystem.getProjectionMatrix(),1f,com.gtl.enhancedcore.common.asl.Asl1Clock.idle(0),0L,0f,false,inputs);}
    }
}

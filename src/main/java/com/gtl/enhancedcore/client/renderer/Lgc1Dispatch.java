package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.common.lgc.Lgc1Network;
import com.gtl.enhancedcore.common.lgc.Lgc1Site;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
/** Inside the original material/scene passes: never a detached billboard or second block builder. */
public final class Lgc1Dispatch {
    public static void receive(Lgc1Network.Image image){Lgc1Site.receive(Minecraft.getInstance().level,image);}
    public static boolean any(){return ShellClient.any() || Lgc1Site.any(Minecraft.getInstance().level);}
    public static void world(RenderLevelStageEvent event,Matrix4f view,float light) {
        var l=Minecraft.getInstance().level;if(l==null||!Lgc1Site.any(l))return;
        var eyes=event.getCamera().getPosition();long now=l.getGameTime();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        var visible=new java.util.ArrayList<Lgc1Site.Remote>();
        try(var pass=new GiantMachinePass()){
            for(var entry:Lgc1Site.images(l)){
                if(!MachineView.visible(event,entry.bounds()))continue;
                if(l.hasChunkAt(entry.controller())){
                    var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,entry.controller());
                    if(!(m instanceof MultiblockControllerMachine c)||!Lgc1Site.ID.equals(c.getDefinition().getId())||!c.isFormed())continue;
                }
                var model=new Matrix4f();
                GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                boolean lod=entry.bounds().getCenter().distanceToSqr(eyes)>74*74;
                Lgc1Renderer.draw(pass,model,event.getProjectionMatrix(),light,entry.clock(),now,partial,entry.fx(),lod,1);
                if(!lod && entry.fx()&&entry.clock().effect(now,partial)>0)visible.add(entry);
            }
            // All real solids across the array write depth first. Disjoint optical chambers
            // follow far-to-near, with exact intra-chamber triangle sorting.
            visible.sort(java.util.Comparator.comparingDouble((Lgc1Site.Remote e)->e.bounds().getCenter().distanceToSqr(eyes)).reversed());
            for(var entry:visible){
                var model=new Matrix4f();GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                Lgc1Renderer.draw(pass,model,event.getProjectionMatrix(),light,entry.clock(),now,partial,true,false,2);
            }
        }
    }
    public static void preview(com.gtl.enhancedcore.common.structure.DraconicModel.Placement p){
        var c=p.center();Matrix4f mv=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)c.x,(float)c.y,(float)c.z).mul(p.basis());
        try(var pass=new GiantMachinePass()){Lgc1Renderer.draw(pass,mv,RenderSystem.getProjectionMatrix(),1f,com.gtl.enhancedcore.common.lgc.Lgc1Clock.idle(0),0L,0f,false,false,0);}
    }
}

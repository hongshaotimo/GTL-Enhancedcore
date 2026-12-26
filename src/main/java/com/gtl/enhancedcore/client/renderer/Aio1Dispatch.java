package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.common.aio.Aio1Network;
import com.gtl.enhancedcore.common.aio.Aio1Site;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Inside the original material/scene passes: never a detached billboard or second block builder. */
public final class Aio1Dispatch {
    public static void receive(Aio1Network.Image image){Aio1Site.receive(Minecraft.getInstance().level,image);}
    public static boolean any(){return ShellClient.any() || Aio1Site.any(Minecraft.getInstance().level);}
    public static void world(RenderLevelStageEvent event,Matrix4f view,float light) {
        var l=Minecraft.getInstance().level;if(l==null||!Aio1Site.any(l))return;
        var eyes=event.getCamera().getPosition();long now=l.getGameTime();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        try(var pass=new GiantMachinePass()){
            for(var entry:Aio1Site.images(l)){
                if(!MachineView.visible(event,entry.bounds()))continue;
                // A revocation may be one client network tick away; locally invalidated owners must never draw ghosts.
                if(l.hasChunkAt(entry.controller())){
                    var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,entry.controller());
                    if(!(m instanceof MultiblockControllerMachine c) || !Aio1Site.ID.equals(c.getDefinition().getId()) || !c.isFormed())continue;
                }
                var model=new Matrix4f();GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                var clock=entry.clock();
                Aio1Renderer.draw(pass,model,event.getProjectionMatrix(),light,clock.physical(now,partial),entry.fx(),clock.sampleFeed(now,partial,entry.feedStart()),clock.frame(now,partial),clock.drive()?-1:Math.max(0,now-clock.tick()+partial),entry.wet(),entry.jasper());
            }
        }
    }
    public static void configure(SceneWidget scene,MultiblockControllerMachine m,int layer){
        if(scene==null || scene.getRenderer()==null)return;
        var renderer=scene.getRenderer();var guard=(Aio1ScenePass)renderer;guard.aio1$install(null);var access=(FormedMachinePreview.SceneAccess)renderer;
        access.enhanced$setTierFrame(null);
        if(layer!=-1 || !m.isFormed() || !(m.getLevel() instanceof TrackedDummyWorld) || !(renderer.world instanceof TrackedDummyWorld) || !Aio1Site.matches(m)){
            access.enhanced$setFormedModel(null,-1);return;
        }
        var p=Aio1Site.placement(m);var box=Aio1Site.bounds(p);var center=p.center();var basis=p.basis();
        int clearance=Math.max(0,(int)Math.ceil(m.getPos().getY()-box.minY));
        access.enhanced$setFormedModel(guard.aio1$install(()->{
            Matrix4f view=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)center.x,(float)center.y,(float)center.z).mul(basis);
            try(var pass=new GiantMachinePass()){
                Aio1Renderer.draw(pass,view,RenderSystem.getProjectionMatrix(),1f,10f,false);
            }
        }),clearance);
        access.enhanced$drawModelBeforeTranslucency();
        // The native block body is the full envelope; leave its original camera and zoom alone.
    }
}
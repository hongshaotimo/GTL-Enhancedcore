package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.common.mabs.Mabs02Network;
import com.gtl.enhancedcore.common.mabs.Mabs02Site;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
/** Inside the original material/scene passes: never a detached billboard or second block builder. */
public final class Mabs02Dispatch {
    public static void receive(Mabs02Network.Image image){Mabs02Site.receive(Minecraft.getInstance().level,image);}
    public static boolean any(){return ShellClient.any() || Mabs02Site.any(Minecraft.getInstance().level);}
    public static void world(RenderLevelStageEvent event,Matrix4f view,float light) {
        var l=Minecraft.getInstance().level;if(l==null||!Mabs02Site.any(l))return;
        var eyes=event.getCamera().getPosition();long now=l.getGameTime();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        try(var pass=new GiantMachinePass()){
            for(var entry:Mabs02Site.images(l)){
                if(!MachineView.visible(event,entry.bounds()))continue;
                // A revocation may be one client network tick away; locally invalidated owners must never draw ghosts.
                if(l.hasChunkAt(entry.controller())){
                    var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,entry.controller());
                    if(!(m instanceof MultiblockControllerMachine c) || !Mabs02Site.ID.equals(c.getDefinition().getId()) || !c.isFormed())continue;
                }
                var model=new Matrix4f();GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                var clock=entry.clock();
                Mabs02Renderer.draw(pass,model,event.getProjectionMatrix(),light,clock,now,partial,entry.fx());
            }
        }
    }
    public static void configure(SceneWidget scene,MultiblockControllerMachine m,int layer){
        if(scene==null || scene.getRenderer()==null)return;
        var renderer=scene.getRenderer();var guard=(Mabs02ScenePass)renderer;guard.mabs02$install(null);var access=(FormedMachinePreview.SceneAccess)renderer;
        access.enhanced$setTierFrame(null);
        if(layer!=-1 || !m.isFormed() || !(m.getLevel() instanceof TrackedDummyWorld) || !(renderer.world instanceof TrackedDummyWorld) || !Mabs02Site.matches(m)){
            access.enhanced$setFormedModel(null,-1);return;
        }
        var p=Mabs02Site.placement(m);var box=Mabs02Site.bounds(p);var center=p.center();var basis=p.basis();
        int clearance=Math.max(0,(int)Math.ceil(m.getPos().getY()-box.minY));
        access.enhanced$setFormedModel(guard.mabs02$install(()->{
            Matrix4f view=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)center.x,(float)center.y,(float)center.z).mul(basis);
            try(var pass=new GiantMachinePass()){
                Mabs02Renderer.draw(pass,view,RenderSystem.getProjectionMatrix(),1f,com.gtl.enhancedcore.common.mabs.Mabs02Clock.idle(0),0L,0f,false);
            }
        }),clearance);
        access.enhanced$drawModelBeforeTranslucency();
        // The native block body is the full envelope; leave its original camera and zoom alone.
    }
}
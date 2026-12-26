package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.common.elp.Elp1Network;
import com.gtl.enhancedcore.common.elp.Elp1Site;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Inside the original material/scene passes: never a detached billboard or second block builder. */
public final class Elp1Dispatch {
    public static void receive(Elp1Network.Image image){Elp1Site.receive(Minecraft.getInstance().level,image);}
    public static boolean any(){return ShellClient.any() || Elp1Site.any(Minecraft.getInstance().level);}
    public static void world(RenderLevelStageEvent event,Matrix4f view,float light) {
        var l=Minecraft.getInstance().level;if(l==null||!Elp1Site.any(l))return;
        var eyes=event.getCamera().getPosition();long now=l.getGameTime();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        try(var pass=new GiantMachinePass()){
            for(var entry:Elp1Site.images(l)){
                if(!MachineView.visible(event,entry.bounds()))continue;
                // A revocation may be one client network tick away; locally invalidated owners must never draw ghosts.
                if(l.hasChunkAt(entry.controller())){
                    var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,entry.controller());
                    if(!(m instanceof MultiblockControllerMachine c) || !Elp1Site.ID.equals(c.getDefinition().getId()) || !c.isFormed())continue;
                }
                var model=new Matrix4f();GiantMachinePass.worldFrame(model,view,eyes,entry.placement().origin(),entry.placement().basis());
                var clock=entry.clock();
                Elp1Renderer.draw(pass,model,event.getProjectionMatrix(),light,clock.frame(now,partial),entry.fx()&&clock.drive(),clock.x(now,partial),clock.z(now,partial),entry.wafer());
            }
        }
    }
    public static void configure(SceneWidget scene,MultiblockControllerMachine m,int layer){
        if(scene==null || scene.getRenderer()==null)return;
        var renderer=scene.getRenderer();var guard=(Elp1ScenePass)renderer;guard.elp1$install(null);var access=(FormedMachinePreview.SceneAccess)renderer;
        access.enhanced$setTierFrame(null);
        if(layer!=-1 || !m.isFormed() || !(m.getLevel() instanceof TrackedDummyWorld) || !(renderer.world instanceof TrackedDummyWorld) || !Elp1Site.matches(m)){
            access.enhanced$setFormedModel(null,-1);return;
        }
        var p=Elp1Site.placement(m);var box=Elp1Site.bounds(p);var center=p.center();var basis=p.basis();
        int clearance=Math.max(0,(int)Math.ceil(m.getPos().getY()-box.minY));
        access.enhanced$setFormedModel(guard.elp1$install(()->{
            Matrix4f view=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)center.x,(float)center.y,(float)center.z).mul(basis);
            try(var pass=new GiantMachinePass()){
                Elp1Renderer.draw(pass,view,RenderSystem.getProjectionMatrix(),1f,0f,false,-20f,0f,true);
            }
        }),clearance);
        access.enhanced$drawModelBeforeTranslucency();
        // The native block body is the full envelope; leave its original camera and zoom alone.
    }
}
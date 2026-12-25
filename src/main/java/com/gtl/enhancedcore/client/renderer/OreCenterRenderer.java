package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.machine.ore.OreWorks;
import com.gtl.enhancedcore.common.machine.ore.OreMotion;
import com.gtl.enhancedcore.common.structure.OreCenterShell;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.*;
import java.util.*;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class OreCenterRenderer {
    private static ShaderInstance shader;
    private record Group(float x,float y,float z,int process,ShmMesh mesh) {}
    private static final List<MachineResidency.Asset<Group[]>> SETS=IntStream.rangeClosed(1,5)
            .mapToObj(i-> new MachineResidency.Asset<Group[]>(load->read(load,i),a->{},2,
                    MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/ore_shop.png"),4),
                    MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/ore_metal.png"),9))).toList();
    private static Group[] read(MachineUpload<?> load,int tier) throws IOException {
        try(var file=load.open(GTLEnhancedcore.id("models/formed/"+OreWorks.NAME+"_"+tier+".bin.gz"));
            var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(file)))){
            if(in.readInt()!=0x4f524532)throw new IOException("Bad ore drive model");
            int n=in.readUnsignedShort();
            if(n<1||n>16)throw new IOException("Invalid ore drive count");
            Group[] parts=new Group[n];
            for(int j=0;j<n;j++){
                float x=in.readFloat(),y=in.readFloat(),z=in.readFloat();
                int v=in.readUnsignedByte();
                if(!(Math.abs(x)<=64&&Math.abs(y)<=69&&Math.abs(z)<=133&&v<=5))
                    throw new IOException("Invalid drive pivot");
                parts[j]=new Group(x,y,z,v,ShmMesh.read(in,load));
            }
            if(in.read()!=-1)throw new IOException("Trailing ore drive data");
            return parts;
        }
    }
    @SubscribeEvent public static void shaders(RegisterShadersEvent e) {
        shader=null;
        try{
            e.registerShader(new ShaderInstance(e.getResourceProvider(),OreWorks.ID,DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
                    s->{shader=s;for(var a:SETS)a.enable();});
        }catch(IOException|RuntimeException ex){
            GTLEnhancedcore.LOGGER.warn("Ore center shader unavailable, keeping native structure",ex);
        }
    }
    public record Layout(Vec3 center,Matrix4f basis,AABB bounds){}
    public static Layout layout(MultiblockControllerMachine m,int tier){
        if(tier<1||tier>5||!(m instanceof OreCenterMachine))return null;
        var p=DraconicModel.Placement.ofPatternOrigin(m);
        return new Layout(p.center(),p.basis(),OreCenterShell.bounds(p,tier));
    }
    static void world(RenderLevelStageEvent e,Matrix4f view,WorkableMultiblockMachine[] machines){
        var mc=Minecraft.getInstance();var l=mc.level;
        if(l==null||shader==null||machines.length==0)return;
        if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)==0&&GL11.glGetInteger(GL11.GL_DEPTH_BITS)==0)return;
        float pt=mc.isPaused()?0:Math.clamp(e.getPartialTick(),0,1);
        float day=l.getTimeOfDay(pt)*(float)(2*Math.PI);
        float sun=l.dimensionType().hasSkyLight()?Math.clamp(l.getSkyDarken(pt),0,1):0;
        var light=new Vector3f(-(float)Math.sin(day),(float)Math.cos(day),-.32f).normalize();
        float weather=1-.44f*l.getRainLevel(pt)-.19f*l.getThunderLevel(pt);
        for(var m:machines){
            if(!(m instanceof OreCenterMachine n)||n.getLevel()!=l||n.getHolder().self().isRemoved()||
                    IGTLRenderDisabled.isRenderDisabled(n)||!n.isFormed())continue;
            var layout=layout(m,n.visualTier());
            if(layout==null||!MachineView.visible(e,layout.bounds()))continue;
            var d=n.motion(l.getGameTime(),pt);
            Matrix4f frame=new Matrix4f();
            GiantMachinePass.worldFrame(frame,view,e.getCamera().getPosition(),n.getPos(),layout.basis());
            var lightPos=n.getPos().relative(n.getFrontFacing());
            float sky=sun*l.getBrightness(LightLayer.SKY,lightPos)/15f;
            float lamp=l.getBrightness(LightLayer.BLOCK,lightPos)/15f;
            render(n.visualTier(),frame,view,e.getProjectionMatrix(),light,sky,lamp,weather,d,GalaxyEffectSettings.quality());
        }
    }
    public static void preview(int tier,Matrix4f frame,Matrix4f projection){
        if(shader!=null)render(tier,frame,RenderSystem.getModelViewMatrix(),projection,
                new Vector3f(.38f,.79f,-.52f).normalize(),1,0,1,OreMotion.REST,1);
    }
    private static void render(int tier,Matrix4f frame,Matrix4f view,Matrix4f proj,Vector3f sun,
                               float sky,float lamp,float weather,OreMotion drive,int quality){
        // GiantMachinePass owns unit 0. Save our secondary map independently, including on JEI.
        int active=com.mojang.blaze3d.platform.GlStateManager._getActiveTexture();
        RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
        int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(active);
        try(var pass=new GiantMachinePass()){
            shader.safeGetUniform("EastVS").set(view.transformDirection(new Vector3f(1,0,0)).normalize());
            shader.safeGetUniform("UpVS").set(view.transformDirection(new Vector3f(0,1,0)).normalize());
            shader.safeGetUniform("SunVS").set(view.transformDirection(new Vector3f(sun)).normalize());
            shader.safeGetUniform("AmbientRGB").set(.105f+Math.max(.72f*sky,.78f*lamp),
                    .112f+Math.max(.76f*sky,.64f*lamp),.135f+Math.max(.81f*sky,.46f*lamp));
            shader.safeGetUniform("DirectRGB").set(sky*weather,.94f*sky*weather,.85f*sky*weather);
            shader.safeGetUniform("Load").set(quality==0?0f:drive.load());
            shader.safeGetUniform("Quality").set((float)quality);
            shader.safeGetUniform("Seconds").set(drive.seconds());
            var mat=new Matrix4f();
            // Solid depth is complete before drawing optical material. Apertures occlude beams in both passes.
            for(int layer=0;layer<=(quality>0?1:0);layer++){
                for(int i=0;i<tier;i++){
                    var asset=SETS.get(i);
                    Group[] parts=asset.model();
                    if(parts==null)continue;
                    pass.begin(shader,proj,1);
                    shader.setSampler("Sampler0",asset.texture(0));
                    shader.setSampler("Sampler1",asset.texture(1));
                    shader.safeGetUniform("Station").set(i+1f);
                    for(var group:parts){
                        int actor=group.process();
                        if((actor>=4)!=(layer==1))continue;
                        mat.set(frame).translate(group.x,group.y,group.z);
                        if(actor==1)mat.rotateZ(drive.angle(actor));
                        else if(actor==2||actor==3)mat.rotateY(drive.angle(actor));
                        shader.safeGetUniform("Actor").set((float)actor);
                        shader.safeGetUniform("ModelViewMat").set(mat);
                        shader.apply();
                        if(layer==1) {
                            RenderSystem.depthMask(false);
                            RenderSystem.enableBlend();
                            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,
                                    GL11.GL_ZERO,GL11.GL_ONE);
                        }
                        group.mesh.draw();
                    }
                }
            }
        } finally {
            RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
            RenderSystem.bindTexture(previous);
            RenderSystem.activeTexture(active);
        }
    }
    private OreCenterRenderer(){}
}

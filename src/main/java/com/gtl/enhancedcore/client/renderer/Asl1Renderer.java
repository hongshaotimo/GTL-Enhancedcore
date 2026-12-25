package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.asl.Asl1Clock;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Lazy, separate SHM residency per real input count. A length is never substituted
 * for another length; missed/missing resources retain the block-only view. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Asl1Renderer {
    @SuppressWarnings("unchecked")
    private static final MachineResidency.Asset<Asl1Mesh>[] ASSETS=(MachineResidency.Asset<Asl1Mesh>[])new MachineResidency.Asset<?>[13];
    private static ShaderInstance program;
    private Asl1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[27];String dir="textures/formed/assembly_line/";
        for(int i=0;i<Asl1Mesh.METALS.length;i++){
            String name=Asl1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+"_orm.png"),9);
        }
        specs[26]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    private static MachineResidency.Asset<Asl1Mesh> asset(int inputs){
        if(inputs<4||inputs>16)return null;int i=inputs-4;
        if(ASSETS[i]==null){
            var a=new MachineResidency.Asset<Asl1Mesh>(in->new Asl1Mesh(in,inputs),m->{},27,maps());
            ASSETS[i]=a;if(program!=null)a.enable();
        }
        return ASSETS[i];
    }
    public static MachineResidency.Asset<?> previewAsset(int inputs){return asset(inputs);}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("assembly_line_asl1"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("ASL-1 shader missing {}; retaining block structure",u);return;}
                program=p;for(var a:ASSETS)if(a!=null)a.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("ASL-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,Asl1Clock st,long tick,float partFrame,boolean fx,int inputs){
        var p=program;if(p==null)return false;var a=asset(inputs);if(a==null)return false;var m=a.model();if(m==null)return false;
        m.sample(mv,st,tick,partFrame,fx);
        pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(proj);p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",a.texture(26));
        int prev=-1,prevMat=-1;
        for(var part:m.solids){
            int g=part.group();if(!m.visible[g]||Asl1Mesh.spark(g))continue;
            if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[g]);}
            int mat=part.mat();
            if(prevMat!=mat){
                prevMat=mat;
                if(mat<Asl1Mesh.METALS.length){
                    p.setSampler("BaseMap",a.texture(mat*2));p.setSampler("OrmMap",a.texture(mat*2+1));p.safeGetUniform("Mode").set(0);
                }else p.safeGetUniform("Mode").set(1);
                var c=m.colors[mat];p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);
            }
            p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        // Scanner lines are optional visual effects: respect opaque scene depth
        // without contributing geometry/depth of their own.
        RenderSystem.depthMask(false);
        try{
            p.safeGetUniform("Mode").set(1);
            for(var part:m.solids){
                int g=part.group();if(!m.visible[g]||!Asl1Mesh.spark(g))continue;
                p.safeGetUniform("ModelViewMat").set(m.pose[g]);var c=m.colors[part.mat()];
                p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);p.apply();part.mesh().riftRange(part.first(),part.count());
            }
        }finally{RenderSystem.depthMask(true);}
        return true;
    }
}

package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.blaze3d.platform.GlStateManager;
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
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Syf1Renderer {
    private static final MachineResidency.Asset<Syf1Mesh> ASSET=new MachineResidency.Asset<>(Syf1Mesh::new,
        m->{},24,maps());
    private static ShaderInstance program;
    private Syf1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[24];var dir="textures/formed/stellar_forge/";
        for(int i=0;i<10;i++){String metal=Syf1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[20]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);for(int i=0;i<3;i++)specs[21+i]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+new String[]{"sun","melt","core"}[i]+".png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("stellar_forge_syf1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","Weights2","Weights3","Weights4","IgniterZ","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("SYF-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("SYF-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,com.gtl.enhancedcore.common.syf.Syf1Site.Clock clock,long tick,float pt,boolean effects){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(modelView,clock,tick,pt);
        pass.begin(p,projection,light);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(projection);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",ASSET.texture(20));
        int lastGroup=-1;
        for(var part:m.solids){
            if(part.group()!=lastGroup){lastGroup=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[lastGroup]);}
            int mat=part.mat();
            if(mat<10){
                p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));p.safeGetUniform("Mode").set(0);
            }else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}
            p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        p.safeGetUniform("ModelViewMat").set(modelView);
        if(effects){
            for(int g=0;g<5;g++){float[] w=m.weights[g];p.safeGetUniform("Weights"+g).set(w[0],w[1],w[2],w[3]);}
            p.safeGetUniform("IgniterZ").set(m.weights[4][4]);
            for(var part:m.fields){if(m.weights[part.group()][0]<=.000001f)continue;int mat=part.mat();
                boolean tex=mat>=14&&mat<=16;p.safeGetUniform("Mode").set(tex?4:2);if(tex)p.setSampler("BaseMap",ASSET.texture(21+mat-14));
                emission(p,m.colors[mat]);p.apply();part.mesh().syphonRange(0,part.mesh().indexCount());
            }
            if(m.weights[1][0]>0||m.weights[3][0]>0||m.weights[4][0]>0){p.safeGetUniform("Mode").set(3);p.apply();
              RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
              try{m.drawFilm(modelView);}finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}}
        }
        return true;
    }
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

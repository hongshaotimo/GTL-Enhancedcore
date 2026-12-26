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
public final class Ct1Renderer {
    private static final MachineResidency.Asset<Ct1Mesh> ASSET=new MachineResidency.Asset<>(Ct1Mesh::new,
        m->{},23,maps());
    private static ShaderInstance program;
    private Ct1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[23];var dir="textures/formed/cooling_tower/";
        for(int i=0;i<9;i++){String metal=Ct1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[18]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);for(int i=0;i<4;i++)specs[19+i]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+new String[]{"vapor.png","drizzle.png","foam.png","basin.png"}[i]),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("cooling_tower_ct1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("CT-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("CT-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,com.gtl.enhancedcore.common.ct.Ct1Clock clock,long now,float partial,boolean effects){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,clock,now,partial);
        pass.begin(p,projection,light);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(projection);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",ASSET.sampler(18));
        int lastGroup=-1;
        for(var part:m.solids){
            if(part.group()!=lastGroup){lastGroup=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[lastGroup]);}
            int mat=part.mat();
            if(mat<9){
                p.setSampler("BaseMap",ASSET.sampler(mat*2));p.setSampler("OrmMap",ASSET.sampler(mat*2+1));p.safeGetUniform("Mode").set(0);
            }else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}
            p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        p.safeGetUniform("ModelViewMat").set(modelView);
        if(effects){
            RenderSystem.depthMask(false);RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            for(int i:m.order){var part=m.fields.get(i);int g=part.group(),mat=part.mat();float[] w=m.weight[g];
                float opacity=g==0?1:g<3?w[0]:w[1];if(opacity<=.0001f)continue;
                p.safeGetUniform("Mode").set(g>=3?3:2);p.setSampler("BaseMap",ASSET.sampler(19+mat-10));
                float[] c=m.colors[mat];p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]*opacity);
                p.safeGetUniform("Weights0").set(w[0],w[1],w[2],w[3]);p.apply();part.mesh().syphonRange(0,part.mesh().indexCount());}
            RenderSystem.depthMask(true);RenderSystem.disableBlend();
        }
        return true;
    }
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

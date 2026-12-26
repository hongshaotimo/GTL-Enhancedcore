package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.lgc.Lgc1Clock;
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

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Lgc1Renderer {
    private static final MachineResidency.Asset<Lgc1Mesh> ASSET=new MachineResidency.Asset<>(Lgc1Mesh::new,m->{},29,maps());
    private static ShaderInstance program;
    private Lgc1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[29];String dir="textures/formed/large_gas_collector/";
        for(int i=0;i<Lgc1Mesh.METALS.length;i++){
            String name=Lgc1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+"_orm.png"),9);
        }
        specs[28]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("large_gas_collector_lgc1"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","OpticalSurface","Effect"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("LGC-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("LGC-1 shader unavailable; retaining block structure",e);}
    }
    /** Metal/lamps, then opaque circulation markers, then globally sorted glass + films.
     * With fx disabled only actual glass remains in optical pass, rotors remain physical. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,Lgc1Clock st,long tick,float partFrame,boolean fx,boolean lod,int layer){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx&&layer!=1,lod);
        pass.begin(p,proj,light);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(proj);p.safeGetUniform("Effect").set(m.effect);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",ASSET.sampler(28));
        int prev=-1;
        if(layer!=2)for(var part:lod?m.far:m.near){
            int g=part.group();if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[g]);}
            int mat=part.mat();
            if(mat<Lgc1Mesh.METALS.length){maps(p,mat);p.safeGetUniform("Mode").set(0);}else{
                p.safeGetUniform("Mode").set(1);
            }
            emission(p,m.colors[mat]);p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        if(layer==1)return true;
        m.uploadSorted(st.mode());
        if(m.count>0){
            float[][] tints={{.34f,.79f,.92f},{1f,.34f,.113f},{.62f,.35f,.99f}};
            float[] tint=tints[(st.mode()-1)%3];
            p.safeGetUniform("GasTint").set(tint[0],tint[1],tint[2]);p.safeGetUniform("FluidTint").set(tint[0],tint[1],tint[2]);
            p.safeGetUniform("ModelViewMat").set(m.pose[0]);p.safeGetUniform("Mode").set(3);
            RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            try{p.apply();m.optical.riftRange(0,m.count);}finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
        }
        return true;
    }
    private static void maps(ShaderInstance p,int mat){p.setSampler("BaseMap",ASSET.sampler(mat*2));p.setSampler("OrmMap",ASSET.sampler(mat*2+1));}
    private static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

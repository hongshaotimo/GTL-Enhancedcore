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
public final class Pcb1Renderer {
    private static final MachineResidency.Asset<Pcb1Mesh> ASSET=new MachineResidency.Asset<>(Pcb1Mesh::new,
        m->{},25,maps());
    private static ShaderInstance program;
    private Pcb1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[25];var dir="textures/formed/pcb_factory/";
        for(int i=0;i<12;i++){String metal=Pcb1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[24]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("pcb_factory_pcb1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","OpticalSurface","BoardRows6"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("PCB-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("PCB-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,com.gtl.enhancedcore.common.pcb.Pcb1Site.Clock clock,long t,float sub,boolean effects){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,clock,t,sub);
        pass.begin(p,projection,light);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(projection);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",ASSET.texture(24));
        int lastGroup=-1;
        for(var part:m.solids){
            if(part.group()!=lastGroup){lastGroup=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[lastGroup]);}
            int mat=part.mat();
            if(mat<12){
                p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));p.safeGetUniform("Mode").set(0);
            }else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}
            p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        // The board and the moving copper mask are real, textured opaque workpieces even without effects.
        // Draw them (and write their depth) before the six local, depth-tested process indications.
        for(int passNo=0;passNo<2;passNo++){for(var part:m.fields){int g=part.group(),mat=part.mat();
          if((g<2)!=(passNo==0))continue;
          if(g>=2&&(!effects||m.weights[26+g]<=0))continue;
          p.safeGetUniform("ModelViewMat").set(m.pose[m.parents[g]]);
          if(g==0){p.safeGetUniform("Mode").set(5);
           for(int k=0;k<7;k++){int j=4*k;p.safeGetUniform("BoardRows"+k).set(m.row[j],m.row[j+1],m.row[j+2],m.row[j+3]);}}
          else if(g==1){p.safeGetUniform("Mode").set(4);p.safeGetUniform("Weights0").set(m.weights[26],m.weights[27],0f,0f);}
          else{p.safeGetUniform("Mode").set(2);p.safeGetUniform("Weights0").set(m.weights[26+g],0f,0f,0f);emission(p,m.colors[mat]);}
          if(g<2){p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));}
          p.apply();part.mesh().syphonRange(0,part.mesh().indexCount());
        }}
        return true;
    }
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}
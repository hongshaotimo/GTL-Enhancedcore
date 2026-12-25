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
public final class Are1Renderer {
    private static final MachineResidency.Asset<Are1Mesh> ASSET=new MachineResidency.Asset<>(Are1Mesh::new,
        m->{},21,maps());
    private static ShaderInstance program;
    private Are1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[21];var dir="textures/formed/advanced_rare_earth_centrifugal/";
        for(int i=0;i<10;i++){String metal=Are1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[20]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("advanced_rare_earth_centrifugal_are1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","Weights2","Weights3","Weights4","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("ARE-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("ARE-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass, Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects){
        return draw(pass,modelView,projection,light,frame,effects,0);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects,float rotorOffsetDegrees){
        return draw(pass,modelView,projection,light,frame,effects,rotorOffsetDegrees,-1f,1f,false);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects,float rotorOffsetDegrees,float fromFrame,float blendToCurrent,boolean coldStream){
        var p=program;if(p==null)return false;
        var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,frame,rotorOffsetDegrees,fromFrame,blendToCurrent);m.optics(frame,rotorOffsetDegrees,fromFrame,blendToCurrent,coldStream);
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
        if(effects && coldStream){
            p.safeGetUniform("Mode").set(2);int last=-1;boolean visible=false;
            for(int i=0;i<m.fields.size();i++){var part=m.fields.get(i);int g=part.group();
                if(g!=last){last=g;visible=m.visible(g);if(visible){p.safeGetUniform("ModelViewMat").set(m.pose[m.parents[g]]);uniformWeights(p,m.weights[g]);}}
                if(visible){emission(p,m.colors[part.mat()]);p.apply();m.drawField(i);}
            }
        }
        return true;
    }
    static final String[] WEIGHTS={"Weights0","Weights1","Weights2","Weights3","Weights4"};
    private static void uniformWeights(ShaderInstance p,float[] w){for(int i=0;i<4;i++)p.safeGetUniform(WEIGHTS[i]).set(w[4*i],w[4*i+1],w[4*i+2],w[4*i+3]);p.safeGetUniform(WEIGHTS[4]).set(w[16],w[17]);}
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

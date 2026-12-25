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
public final class Hlc1Renderer {
    private static final MachineResidency.Asset<Hlc1Mesh> ASSET=new MachineResidency.Asset<>(Hlc1Mesh::new,
        m->{},21,maps());
    private static ShaderInstance program;
    private Hlc1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[21];var dir="textures/formed/hydrothermal_leaching_complex/";
        for(int i=0;i<10;i++){String metal=Hlc1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[20]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("hydrothermal_leaching_complex_hlc1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("HLC-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("HLC-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass, Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects){
        return draw(pass,modelView,projection,light,frame,effects,frame,0,-1,1,-1,1);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float left,boolean effects,float right,float bias,float fromL,float blendL,float fromR,float blendR){
        var p=program;if(p==null)return false;
        var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,left,right,bias,fromL,blendL,fromR,blendR);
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
        m.sort(modelView,effects);
        RenderSystem.depthMask(false);RenderSystem.enableBlend();
        try{drawFilms(m,p);}finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}return true;
    }
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
    private static void drawFilms(Hlc1Mesh m,ShaderInstance p){
        try(var stack=MemoryStack.stackPush()){int max=256;var counts=stack.mallocInt(max);var offsets=stack.mallocPointer(max);int oldBlend=-1;
            for(int c=0;c<m.used;){int key=(int)m.sorted[c],part=key>>>24;var op=m.optics.get(part);
               boolean glow=op.mat<16;int mode=glow?2:3;if(oldBlend!=mode){GlStateManager._blendFuncSeparate(GL11.GL_ONE,glow?GL11.GL_ONE:GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);oldBlend=mode;}
               p.safeGetUniform("Mode").set(mode);emission(p,m.colors[op.mat]);p.apply();GlStateManager._glBindVertexArray(op.mesh.vao());
               int n=0;while(c<m.used&&n<max){key=(int)m.sorted[c];if(key>>>24!=part)break;counts.put(n,3);offsets.put(n,(long)(op.first+(key&0xffffff))*4L);n++;c++;}
               counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();}
        }
    }
}

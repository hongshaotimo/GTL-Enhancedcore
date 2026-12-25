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
public final class Mfh1Renderer {
    private static final MachineResidency.Asset<Mfh1Mesh> ASSET=new MachineResidency.Asset<>(Mfh1Mesh::new,
        m->{},21,maps());
    private static ShaderInstance program;
    private Mfh1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[21];var dir="textures/formed/mega_fluid_heater/";
        for(int i=0;i<10;i++){String metal=Mfh1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[20]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("mega_fluid_heater_mfh1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","Film0","Film1","Film2","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("MFH-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("MFH-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass, Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects){
        return draw(pass,modelView,projection,light,frame,effects,0);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects,float rotorOffsetDegrees){
        return draw(pass,modelView,projection,light,frame,effects,rotorOffsetDegrees,-1f,1f);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects,float rotorOffsetDegrees,float fromFrame,float blendToCurrent){
        var p=program;if(p==null)return false;
        var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,frame,rotorOffsetDegrees);m.softenOptics(fromFrame,blendToCurrent);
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
            // These authoring primitives are solid emissive surfaces, not additive screen sprites.
            // Their real, morphed depth occludes the back of the tubing while front shells remain visible.
            p.safeGetUniform("Mode").set(2);int last=-1;boolean hidden=false;
            for(var part:m.fields){
                if(part.group()!=last){last=part.group();float[] w=m.weights[last];hidden=true;
                    for(float v:w)if(v!=0){hidden=false;break;}
                    p.safeGetUniform("Weights0").set(w[0],w[1],w[2],w[3]);p.safeGetUniform("Weights1").set(w[4],w[5],w[6]);
                }
                if(!hidden){emission(p,m.colors[part.mat()]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
            }
        }
        m.sortFilm(modelView);
        for(int i=0;i<3;i++){var c=m.colors[i+63];p.safeGetUniform(i==0?"Film0":(i==1?"Film1":"Film2")).set(c[0],c[1],c[2],m.film[i][0]);}
        p.safeGetUniform("Mode").set(3);p.apply();
        RenderSystem.depthMask(false);RenderSystem.enableBlend();
        GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
        try{drawFilms(m);}
        finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
        return true;
    }
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
    private static void drawFilms(Mfh1Mesh m){
        GlStateManager._glBindVertexArray(m.bodies[0].vao());
        // No generated primitives or per-frame GPU uploads. Submit the authored SHM index ranges
        // back-to-front in small native batches so overlapping pipes sort regardless of machine facing.
        try(var stack=MemoryStack.stackPush()){
            final int size=256;
            var counts=stack.mallocInt(size);var offsets=stack.mallocPointer(size);
            int n=0,first=-1,count=0;
            for(int i=0;i<=m.order.length;i++){
                int at=i==m.order.length?-1:m.filmIndices[(int)m.order[i]];
                if(first>=0&&at==first+count){count+=3;continue;}
                if(first>=0){counts.put(n,count);offsets.put(n,4L*first);n++;}
                if(n==size||i==m.order.length){
                    counts.limit(n);offsets.limit(n);
                    if(n!=0)GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);
                    counts.clear();offsets.clear();n=0;
                }
                first=at;count=3;
            }
        }
    }
}

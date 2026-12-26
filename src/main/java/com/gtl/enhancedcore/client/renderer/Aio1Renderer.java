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
public final class Aio1Renderer {
    private static final MachineResidency.Asset<Aio1Mesh> ASSET=new MachineResidency.Asset<>(Aio1Mesh::new,
        m->{},31,maps());
    private static ShaderInstance program;
    private Aio1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[31];var dir="textures/formed/advanced_integrated_ore_processor/";
        for(int i=0;i<15;i++){String metal=Aio1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[30]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("advanced_integrated_ore_processor_aio1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","Weights2","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("AIO-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("AIO-1 shader unavailable; retaining block structure",e);}
    }
    public static boolean draw(GiantMachinePass pass, Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects){
        return draw(pass,modelView,projection,light,frame,effects,10,10,-1f,false,false);
    }
    public static boolean draw(GiantMachinePass pass,Matrix4f modelView,Matrix4f projection,float light,float frame,boolean effects,float feed,float stage,float sinceStop,boolean wet,boolean jasper){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;
        m.sample(modelView,frame,feed,stage,sinceStop,wet);
        pass.begin(p,projection,light);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(projection);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        p.setSampler("GrainMap",ASSET.texture(30));
        int lastGroup=-1;
        for(var part:m.solids){
            if(part.group()!=lastGroup){lastGroup=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[lastGroup]);}
            int mat=part.mat();
            if(mat<15){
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
                if(part.mat()==21)continue; if(part.group()!=last){last=part.group();float[] w=m.weights[last];hidden=true;
                    hidden=!m.visible(last);
                    uniformWeights(p,w);
                }
                if(!hidden){int mat=part.mat();if(!jasper&&mat==11)mat=12;if(!jasper&&mat==17)mat=14;if(mat<15){p.safeGetUniform("Mode").set(4);p.setSampler("BaseMap",ASSET.texture(2*mat));p.setSampler("OrmMap",ASSET.texture(2*mat+1));}else{p.safeGetUniform("Mode").set(2);emission(p,m.colors[mat]);}p.apply();part.mesh().syphonRange(0,part.mesh().indexCount());}
            }
        }
        m.visibleFilm=0;if(effects && wet){
            m.sortFilm(modelView);p.safeGetUniform("Mode").set(3);
            RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
            try{drawFilms(m,p);}finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
        }
        return true;
    }
    private static void uniformWeights(ShaderInstance p,float[] w){p.safeGetUniform("Weights0").set(w[0],w[1],w[2],w[3]);p.safeGetUniform("Weights1").set(w[4],w[5],w[6],w[7]);p.safeGetUniform("Weights2").set(w[8],w[9],w[10]);}
    private static void emission(ShaderInstance s,float[] c){s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
    private static void drawFilms(Aio1Mesh m,ShaderInstance p){
        // Batch consecutive sorted triangles for each authored optical submesh; one uniform update per run.
        try(var stack=MemoryStack.stackPush()){final int max=256;var counts=stack.mallocInt(max);var offsets=stack.mallocPointer(max);
            for(int cursor=0;cursor<m.visibleFilm;){int i=(int)m.sorted[cursor],part=m.filmPart[i];var field=m.fields.get(part);var w=m.weights[field.group()];
                uniformWeights(p,w);emission(p,m.colors[field.mat()]);p.apply();if(!m.fieldLayout[part]){field.mesh().syphonRange(0,0);m.fieldLayout[part]=true;}GlStateManager._glBindVertexArray(field.mesh().vao());
                int n=0;while(cursor<m.visibleFilm && n<max){i=(int)m.sorted[cursor];if(m.filmPart[i]!=part)break;counts.put(n,3);offsets.put(n,4L*m.filmStart[i]);n++;cursor++;}
                counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();}
        }
    }
}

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
public final class Avd1Renderer {
    private static final MachineResidency.Asset<Avd1Mesh> ASSET=new MachineResidency.Asset<>(Avd1Mesh::new,
        m->{},31,maps());
    private static ShaderInstance program;
    private Avd1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[31];var dir="textures/formed/advanced_vacuum_drying_furnace/";
        for(int i=0;i<15;i++){String metal=Avd1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[30]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("advanced_vacuum_drying_furnace_avd1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("AVD-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("AVD-1 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.avd.Avd1Clock st,long tick,float partFrame,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);p.setSampler("GrainMap",ASSET.sampler(30));
      for(int v=0;v<1;v++){int prev=-1;for(var part:m.solids){int g=part.group();
        if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[v][g]);}int mat=part.mat();if(mat==23)continue;if(mat<15){maps(p,mat);p.safeGetUniform("Mode").set(0);}
        else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}}
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat>=15)continue;field(p,m,0,part);maps(p,mat);p.safeGetUniform("Mode").set(4);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      RenderSystem.depthMask(false);RenderSystem.enableBlend();
      GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
      try{
        for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat<15||mat>=23)continue;field(p,m,0,part);p.safeGetUniform("Mode").set(5);emission(p,m.colors[mat]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
        m.sortFilm();p.safeGetUniform("Mode").set(3);GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
        try(var stack=MemoryStack.stackPush()){var counts=stack.mallocInt(256);var offsets=stack.mallocPointer(256);int nf=m.sheets.size();
          for(int cur=0;cur<m.nsorted;){int code=(int)m.sorted[cur],view=code/nf;var sh=m.sheets.get(code%nf);int ix=sh.part();if(ix<0){var win=m.solids.get(~ix);p.safeGetUniform("Mode").set(6);p.safeGetUniform("ModelViewMat").set(m.pose[view][win.group()]);emission(p,m.colors[win.mat()]);applyFilm(p,cur==0,false);win.mesh().riftRange(sh.first(),3);cur++;continue;}p.safeGetUniform("Mode").set(3);var part=m.fields.get(ix);
           field(p,m,view,part);emission(p,m.colors[part.mat()]);applyFilm(p,cur==0,true);if(!m.layout[ix]){part.mesh().aepRange(0,0);m.layout[ix]=true;}
           GlStateManager._glBindVertexArray(part.mesh().vao());int n=0;
           while(cur<m.nsorted&&n<256){code=(int)m.sorted[cur];sh=m.sheets.get(code%nf);if(code/nf!=view||sh.part()!=ix)break;
             counts.put(n,3);offsets.put(n,4L*sh.first());n++;cur++;}
           counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();}
        }
      }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
      return true;
    }

    // Only inside one sorted film pass. The shader, blend state, textures, projection,
    // lighting and optical output stay bound until the last sheet.
    private static void applyFilm(ShaderInstance program, boolean first, boolean moving) {
        // Every sequence starts with the complete bind. Shader subclasses may have
        // additional per-draw state, so leave their normal apply() path intact.
        if (first || program.getClass() != ShaderInstance.class) {
            program.apply();
            return;
        }
        // These uniforms are required by the shader registration callback.
        program.getUniform("Mode").upload();
        program.getUniform("ModelViewMat").upload();
        program.getUniform("Emission").upload();
        if (moving) {
            program.getUniform("Weights0").upload();
            program.getUniform("Weights1").upload();
        }
    }

    static void maps(ShaderInstance p,int mat){p.setSampler("BaseMap",ASSET.sampler(mat*2));p.setSampler("OrmMap",ASSET.sampler(mat*2+1));}
    static void field(ShaderInstance p,Avd1Mesh m,int view,Avd1Mesh.Field part){int g=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[view][m.parent(g)]);var w=m.weights[view][g];int[] c=part.ch();int n=c.length;
     p.safeGetUniform("Weights0").set(n>0?w[c[0]]:0,n>1?w[c[1]]:0,n>2?w[c[2]]:0,n>3?w[c[3]]:0);p.safeGetUniform("Weights1").set(n>4?w[c[4]]:0,n>5?w[c[5]]:0,0f);}
    static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

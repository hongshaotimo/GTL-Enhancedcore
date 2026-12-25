package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.mlf.Mlf1Clock;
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
public final class Mlf1Renderer {
    private static final MachineResidency.Asset<Mlf1Mesh> ASSET=new MachineResidency.Asset<>(Mlf1Mesh::new,m->{},41,maps());
    private static ShaderInstance program;
    private Mlf1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[41];var dir="textures/formed/mineral_liberation_flotation_complex/";
        for(int i=0;i<Mlf1Mesh.METALS.length;i++){
            String name=Mlf1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+name+"_orm.png"),9);
        }
        specs[40]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);
        return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("mineral_liberation_flotation_complex_mlf1"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("MLF-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("MLF-1 shader unavailable; retaining block structure",e);}
    }
    /** All authored material surfaces (including bubbles) depth-test and write depth.
     * They are bounded meshes, not translucent or additive light, and do not own collision. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,Mlf1Clock st,long tick,float partFrame,boolean fx){
        var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
        pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
        RenderSystem.depthMask(true);RenderSystem.disableBlend();
        p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));
        p.safeGetUniform("ProjMat").set(proj);
        p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
        int prev=-1;
        for(var part:m.solids){
            int g=part.group();if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[g]);}
            int mat=part.mat();
            if(mat<Mlf1Mesh.METALS.length){maps(p,mat);p.safeGetUniform("Mode").set(0);}else p.safeGetUniform("Mode").set(1);
            emission(p,m.colors[mat]);p.apply();part.mesh().riftRange(part.first(),part.count());
        }
        p.safeGetUniform("ModelViewMat").set(m.pose[0]);p.safeGetUniform("Mode").set(4);
        for(var part:m.fields){
            if(!m.visible[part.group])continue;
            maps(p,part.mat);emission(p,m.colors[part.mat]);var w=part.weights;
            p.safeGetUniform("Weights0").set(w[0],w[1],w[2],w[3]);
            p.safeGetUniform("Weights1").set(w[4],w[5],0f);
            p.apply();part.mesh.aepRange(0,part.mesh.indexCount());
        }
        return true;
    }
    private static void maps(ShaderInstance p,int mat){
        p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));
        p.setSampler("GrainMap",ASSET.texture(40));
    }
    private static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

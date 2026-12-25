package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.EicV1Renderer;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Map;
import java.util.WeakHashMap;
import org.joml.Matrix4f;

/** EIC-2 only: the native cached preview bypasses LDLib's old translucent layer hook.
 * Keep one draw per actual scene pass, before fusion glass, and no overlay on layer views.
 * All callers are on the render thread. Weak keys release abandoned preview scenes. */
public final class Eic2PreviewRoute {
    private Eic2PreviewRoute() {}
    private static final Map<WorldSceneRenderer, Draw> SCENES = new WeakHashMap<>();
    private static final ThreadLocal<Draw> CACHE = new ThreadLocal<>();

    private static final class Draw implements Runnable {
        final EicV1Renderer.Layout layout;
        boolean done;
        Draw(EicV1Renderer.Layout layout){this.layout=layout;}
        @Override public void run(){
            if(done)return;
            done=true;
            var c=layout.center();
            Matrix4f mv=new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float)c.x,(float)c.y,(float)c.z).mul(layout.basis());
            EicV1Renderer.preview(mv,layout.basis(),RenderSystem.getProjectionMatrix());
        }
    }

    public static void configure(SceneWidget widget, MultiblockControllerMachine machine,int layer){
        if(widget==null || widget.getRenderer()==null)return;
        var renderer=widget.getRenderer();
        SCENES.remove(renderer);
        if(machine==null||layer!=-1||!machine.isFormed()||
            !EicV1Structure.target(machine.getDefinition().getId())||
            !(renderer.world instanceof TrackedDummyWorld)||!(machine.getLevel() instanceof TrackedDummyWorld))return;
        var layout=EicV1Renderer.layout(machine);
        if(layout==null)return;
        var draw=new Draw(layout);
        int clearance=Math.max(0,(int)Math.ceil(machine.getPos().getY()-layout.bounds().minY));
        var access=(FormedMachinePreview.SceneAccess)renderer;
        access.enhanced$setFormedModel(draw,clearance);
        access.enhanced$drawModelBeforeTranslucency();
        SCENES.put(renderer,draw);
    }

    public static void detach(SceneWidget widget){if(widget!=null&&widget.getRenderer()!=null)SCENES.remove(widget.getRenderer());}
    public static void begin(WorldSceneRenderer renderer){var d=SCENES.get(renderer);if(d!=null)d.done=false;}
    public static void finish(WorldSceneRenderer renderer){var d=SCENES.get(renderer);if(d!=null)d.run();}

    public static void cached(WorldSceneRenderer renderer,Runnable draw){
        Draw old=CACHE.get();Draw next=SCENES.get(renderer);
        if(next==null&&old==null){draw.run();return;}
        if(next==null){CACHE.remove();try{draw.run();}finally{CACHE.set(old);}return;}
        CACHE.set(next);
        try{draw.run();}finally{if(old==null)CACHE.remove();else CACHE.set(old);}
    }
    public static void beforeGlass(){Draw d=CACHE.get();if(d!=null)d.run();}
}

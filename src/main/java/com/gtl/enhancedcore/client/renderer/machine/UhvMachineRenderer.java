package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

/** Adds the approved fixtures to the existing controller pass. No replacement voxel, collision or server tick. */
public final class UhvMachineRenderer {
    private UhvMachineRenderer() {}

    public static boolean targets(ResourceLocation id) {
        return UhvLayout.get(id) != null;
    }

    public static boolean handles(MultiblockControllerMachine machine) {
        return UhvLayout.active(machine) != null;
    }

    private static WorkableMultiblockMachine owner(BlockEntity entity) {
        return entity instanceof IMachineBlockEntity holder && !entity.isRemoved()
                && holder.getMetaMachine() instanceof WorkableMultiblockMachine machine
                && targets(machine.getDefinition().getId()) ? machine : null;
    }

    public static boolean tracks(BlockEntity entity) {
        var machine = owner(entity);
        return machine != null && entity.getLevel() != null && !(entity.getLevel() instanceof TrackedDummyWorld)
                && handles(machine);
    }

    public static AABB bounds(BlockEntity entity, AABB inherited) {
        var machine = owner(entity);
        if (machine == null || !machine.isFormed() || inherited == null) return inherited;
        var layout = UhvLayout.active(machine);
        if (layout == null) return inherited;
        if (!layout.matches(machine)) return inherited;
        return inherited.minmax(Axes.of(machine).world(layout.envelope, entity.getBlockPos()));
    }

    static boolean inView(AABB box, Vec3 eye) {
        return MachineViewRange.intersects(Minecraft.getInstance().options.getEffectiveRenderDistance(),
                eye.x, eye.z, box.minX, box.minZ, box.maxX, box.maxZ);
    }

    public static boolean inRange(BlockEntity entity, Vec3 eye) {
        var machine = owner(entity);
        if (machine == null || !machine.isFormed()) return false;
        var layout = UhvLayout.active(machine);
        if (layout == null) return false;
        return layout.matches(machine)
                && inView(Axes.of(machine).world(layout.envelope, entity.getBlockPos()), eye);
    }

    private static boolean working(WorkableMultiblockMachine machine, int quality) {
        var logic = machine.getRecipeLogic();
        return quality > 0 && logic != null && logic.isWorkingEnabled() && logic.isWorking()
                && !logic.isWaiting() && !IGTLRenderDisabled.isRenderDisabled(machine);
    }

    // Only choose a work layer for the controller's real recipe. Unknown or idle types show the hardware alone.
    private static int mode(UhvLayout layout, WorkableMultiblockMachine machine) {
        var recipe = machine.getRecipeLogic().getLastRecipe();
        var type = recipe == null ? machine.getRecipeType() : recipe.recipeType;
        return switch (layout) {
            case EXTRACTOR -> type == GTRecipeTypes.EXTRACTOR_RECIPES ? 1
                    : type == GTRecipeTypes.FLUID_SOLIDFICATION_RECIPES ? 2 : -1;
            case SEPARATOR -> type == GTRecipeTypes.CENTRIFUGE_RECIPES ? 1 : type == GTRecipeTypes.CUTTER_RECIPES ? 2
                    : type == GTRecipeTypes.LATHE_RECIPES ? 3 : type == GTRecipeTypes.MACERATOR_RECIPES ? 4 : -1;
            default -> 0;
        };
    }

    public static void world(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource source,
                             int light, int overlay) {
        var machine = owner(entity);
        if (machine == null || !machine.isFormed() || entity.getLevel() == null
                || entity.getLevel() instanceof TrackedDummyWorld || entity.getLevel() != Minecraft.getInstance().level
                || MachineShaders.shadow()) return;
        var layout = UhvLayout.active(machine);
        if (layout == null) return;
        if (!layout.matches(machine)) return;
        var model = layout.model();
        if (model.parts().length == 0) return;
        var axes = Axes.of(machine);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var pos = entity.getBlockPos();
        if (!inView(axes.world(layout.envelope, pos), camera)) return;
        int quality = GalaxyEffectSettings.quality();
        boolean running = layout == UhvLayout.DECAY
                ? quality > 0 && !IGTLRenderDisabled.isRenderDisabled(machine)
                        && FactoryPresentation.fourthBatchWorking(machine, entity.getLevel().getGameTime(), 10)
                : working(machine, quality);
        int mode = running ? mode(layout, machine) : -1;
        double seconds = (entity.getLevel().getGameTime() + (pos.asLong() & 31L) + partial) / 20.0;
        UhvModelDraw.draw(model, axes, pose, source, entity, light, overlay,
                axes.local(camera.subtract(Vec3.atCenterOf(pos))), mode, null, quality, seconds);
    }

    private static final class Preview {
        static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(262144));
    }

    public static Runnable attachment(MultiblockControllerMachine machine) {
        return () -> preview(machine);
    }

    private static void preview(MultiblockControllerMachine machine) {
        if (!machine.isFormed() || !(machine.getLevel() instanceof TrackedDummyWorld)) return;
        var layout = UhvLayout.active(machine);
        if (layout == null || !layout.matches(machine)) return;
        var model = layout.model();
        if (model.parts().length == 0) return;
        var origin = machine.getPos();
        var pose = new PoseStack();
        pose.translate(origin.getX(), origin.getY(), origin.getZ());
        UhvModelDraw.draw(model, Axes.of(machine), pose, Preview.BUFFER, null,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                null, -1, null, 2, 0);
        Preview.BUFFER.endBatch();
    }

    record Axes(BlockPos x,BlockPos y,BlockPos z,boolean reverse) {
        static Axes of(MultiblockControllerMachine machine) {
            var p=(BlockPatternAccessor)machine.getPattern();
            var f=machine.getFrontFacing(); var u=machine.getUpwardsFacing(); boolean flip=machine.isFlipped();
            var x=p.enhanced$chamberOffset(1,0,0,f,u,flip); var y=p.enhanced$chamberOffset(0,1,0,f,u,flip);
            var z=p.enhanced$chamberOffset(0,0,1,f,u,flip);
            int d=x.getX()*(y.getY()*z.getZ()-y.getZ()*z.getY())
                    + x.getY()*(y.getZ()*z.getX()-y.getX()*z.getZ())
                    + x.getZ()*(y.getX()*z.getY()-y.getY()*z.getX());
            return new Axes(x,y,z,d<0);
        }

        float x(float a,float b,float c){return a*x.getX()+b*y.getX()+c*z.getX();}
        float y(float a,float b,float c){return a*x.getY()+b*y.getY()+c*z.getY();}
        float z(float a,float b,float c){return a*x.getZ()+b*y.getZ()+c*z.getZ();}

        Vec3 local(Vec3 v) {
            return new Vec3(v.x*x.getX()+v.y*x.getY()+v.z*x.getZ(),
                    v.x*y.getX()+v.y*y.getY()+v.z*y.getZ(),v.x*z.getX()+v.y*z.getY()+v.z*z.getZ());
        }

        AABB world(AABB a, BlockPos origin) {
            float d=(float)a.minX,e=(float)a.minY,f=(float)a.minZ,g=(float)a.maxX,h=(float)a.maxY,i=(float)a.maxZ;
            Vec3 c=Vec3.atCenterOf(origin);
            return new AABB(c.x+x(d,e,f),c.y+y(d,e,f),c.z+z(d,e,f),
                    c.x+x(g,h,i),c.y+y(g,h,i),c.z+z(g,h,i));
        }
    }
}

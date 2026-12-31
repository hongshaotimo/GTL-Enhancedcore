package com.gtl.enhancedcore.mixin.ftbchunks.client;

import com.gtl.enhancedcore.client.ftbchunks.ChunkMapLayout;
import com.gtl.enhancedcore.client.ftbchunks.RectangleSelectionState;
import dev.ftb.mods.ftblibrary.math.XZ;
import dev.ftb.mods.ftblibrary.ui.Panel;
import dev.ftb.mods.ftblibrary.ui.Theme;
import dev.ftb.mods.ftblibrary.ui.Widget;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "dev.ftb.mods.ftbchunks.client.gui.ChunkScreen$ChunkButton", remap = false)
public abstract class ChunkButtonMixin extends Widget {
    @Shadow private XZ chunkPos;

    public ChunkButtonMixin(Panel panel) {
        super(panel);
    }

    @Inject(method = "drawBackground", at = @At("RETURN"), require = 1)
    private void enhancedcore$machineTier(GuiGraphics g, Theme theme, int x, int y, int w, int h, CallbackInfo ci) {
        int grade = com.gtl.enhancedcore.common.chunk.MachineChunkMap.grade(chunkPos.x(), chunkPos.z());
        if (grade == 0) return;
        int size = Math.max(2, Math.min(w, h) / 3);
        g.fill(x, y, x + size + 1, y + size + 1, 0xff141719);
        g.fill(x, y, x + size, y + size, grade == 31 ? 0xffef635b : grade == 32 ? 0xffffcb54 : 0xff62b9f6);
    }

    @Inject(method = "addMouseOverText", at = @At("RETURN"), require = 1)
    private void enhancedcore$machineHint(dev.ftb.mods.ftblibrary.util.TooltipList tooltip, CallbackInfo ci) {
        int grade = com.gtl.enhancedcore.common.chunk.MachineChunkMap.grade(chunkPos.x(), chunkPos.z());
        if (grade != 0) tooltip.add(net.minecraft.network.chat.Component.translatable("gtl_enhancedcore.machine_land." + grade));
    }

    /** Upstream setSize(16, 16): follow the 31x31 layout tile size. */
    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 16), require = 2)
    private int gtlEnhancedcore$tileSize(int original) {
        return ChunkMapLayout.tileSize();
    }

    /** Force-load icon is drawn 16x16 inside the team colour lambda. */
    @ModifyConstant(method = "lambda$drawBackground$0", constant = @Constant(intValue = 16), require = 2)
    private static int gtlEnhancedcore$forceLoadIconSize(int original) {
        return ChunkMapLayout.tileSize();
    }

    @Inject(method = "drawBackground", at = @At("HEAD"))
    private void gtlEnhancedcore$rectSelect(GuiGraphics graphics, Theme theme, int x, int y, int width,
                                             int height, CallbackInfo ci) {
        if (!RectangleSelectionState.isDragging() || !isMouseOver()) return;

        XZ first = RectangleSelectionState.getFirstChunk();
        if (first == null) {
            first = chunkPos;
            RectangleSelectionState.setFirstChunk(first);
        }
        Set<XZ> selected = ((ChunkScreenAccessor) getParent()).getSelectedChunks();
        int minX = Math.min(first.x(), chunkPos.x());
        int maxX = Math.max(first.x(), chunkPos.x());
        int minZ = Math.min(first.z(), chunkPos.z());
        int maxZ = Math.max(first.z(), chunkPos.z());
        // FTB also mutates this set. Check its actual contents, not just the last drag endpoint.
        if (selected.size() == (maxX - minX + 1) * (maxZ - minZ + 1)) {
            boolean matches = true;
            for (XZ chunk : selected) {
                if (chunk.x() < minX || chunk.x() > maxX || chunk.z() < minZ || chunk.z() > maxZ) {
                    matches = false;
                    break;
                }
            }
            if (matches) return;
        }
        selected.clear();
        for (int chunkX = minX; chunkX <= maxX; chunkX++) {
            for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                selected.add(XZ.of(chunkX, chunkZ));
            }
        }
    }
}

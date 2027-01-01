package com.gtl.enhancedcore.mixin.gtlcore.client;

import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.client.preview.PreviewMaterialAccess;
import com.gtl.enhancedcore.client.preview.PreviewMaterialRows;
import com.gtl.enhancedcore.client.preview.PreviewPatternMemory;
import com.gtl.enhancedcore.common.structure.ChamberPositions;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Clear retained data even when a stale JEI layout still retains a material slot. */
@Mixin(targets = "org.gtlcore.gtlcore.api.gui.PatternPreviewWidget$MBPattern", remap = false)
public abstract class PreviewPatternMemoryMixin implements PreviewPatternMemory, PreviewMaterialAccess {
    @Shadow @Final List<List<ItemStack>> parts;
    @Shadow @Final @org.spongepowered.asm.mixin.Mutable Map<BlockPos, AEItemKey> materials;
    @Shadow @Final Map<BlockPos, TraceabilityPredicate> predicateMap;
    @Shadow @Final Map<BlockPos, BlockInfo> blockMap;
    @Shadow @Final List<?> modules;
    @Shadow @Final @org.spongepowered.asm.mixin.Mutable org.gtlcore.gtlcore.client.preview.PreviewHeight bounds;
    @Shadow @Final IMultiController controllerBase;
    @Unique private List<BlockPos> enhanced$chambers;
    @Unique private Map<TraceabilityPredicate, Set<AEItemKey>> enhanced$candidateCache;
    @Unique private Set<BlockPos> enhanced$replaceable;

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "<init>", at = @org.spongepowered.asm.mixin.injection.At(
            value = "INVOKE", target = "Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget;gatherBlockDrops(Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;Ljava/util/Map;Ljava/util/Map;)Ljava/util/Map;"), require = 1, allow = 1)
    private Map<?, ?> enhanced$finishRows(TrackedDummyWorld world, Map<?, ?> blocks, Map<?, ?> nativeMaterials,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Map<?, ?>> original) {
        var rows = com.gtl.enhancedcore.client.preview.PreviewPreparation.preparedRows(blocks);
        if (rows == null) return original.call(world, blocks, nativeMaterials);
        materials = rows.materials();
        return rows.parts();
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "<init>", at = @org.spongepowered.asm.mixin.injection.At(
            value = "INVOKE", target = "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"), require = 1, allow = 1)
    private void enhanced$finishBounds(Map<?, ?> blocks, java.util.function.BiConsumer<?, ?> consumer,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        var rows = com.gtl.enhancedcore.client.preview.PreviewPreparation.preparedRows(blocks);
        if (rows == null) original.call(blocks, consumer);
        else bounds = rows.bounds();
    }

    @Override public Map<BlockPos, AEItemKey> enhanced$materials() {
        // Native gatherBlockDrops already populated this exact, host-only table before modules were added.
        return materials;
    }

    @Override public Set<AEItemKey> enhanced$candidates(TraceabilityPredicate predicate) {
        if (predicate == null) return Set.of();
        if (enhanced$candidateCache == null) enhanced$candidateCache = new IdentityHashMap<>();
        return enhanced$candidateCache.computeIfAbsent(predicate, PreviewMaterialRows::candidates);
    }

    @Override public Set<BlockPos> enhanced$replaceablePositions() {
        if (enhanced$replaceable == null) {
            enhanced$replaceable = new it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet<>(
                    org.gtlcore.gtlcore.client.preview.PreviewBlockPosHash.INSTANCE);
            predicateMap.forEach((pos, predicate) -> {
                if (enhanced$candidates(predicate).size() > 1) enhanced$replaceable.add(pos);
            });
        }
        return enhanced$replaceable;
    }

    @Override public Map<BlockPos, TraceabilityPredicate> enhanced$predicates() { return predicateMap; }
    @Override public BlockPos enhanced$controllerPosition() { return controllerBase.self().getPos(); }
    @Override public MultiblockControllerMachine enhanced$previewController() { return controllerBase.self(); }

    @Override public List<BlockPos> enhanced$chamberPositions() {
        if (enhanced$chambers == null) {
            var classifier = new ChamberPositions();
            enhanced$chambers = predicateMap.entrySet().stream().filter(e -> classifier.isChamber(e.getValue()))
                    .map(e -> e.getKey().immutable()).toList();
        }
        return enhanced$chambers;
    }

    @Override
    public void enhanced$releasePreviewMemory() {
        // These objects are exclusively created by the client preview widget.
        // Do not touch a controller attached to a real level.
        if (!(controllerBase.self().getLevel() instanceof TrackedDummyWorld)) return;
        parts.clear();
        materials.clear();
        enhanced$chambers = null;
        if (enhanced$candidateCache != null) enhanced$candidateCache.clear();
        if (enhanced$replaceable != null) enhanced$replaceable.clear();
        enhanced$candidateCache = null;
        enhanced$replaceable = null;
        predicateMap.clear();
        blockMap.clear();
        if (modules instanceof ArrayList<?> list) { list.clear(); list.trimToSize(); }
        if (modules instanceof it.unimi.dsi.fastutil.objects.ObjectArrayList<?> list) { list.clear(); list.trim(); }
        // A stale JEI material handler can retain this MBPattern. Clearing its
        // entries alone leaves the large fastutil backing arrays allocated.
        if (parts instanceof ArrayList<?> list) list.trimToSize();
        if (predicateMap instanceof it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap<?, ?> map) map.trim();
        if (blockMap instanceof it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap<?, ?> map) map.trim();
        if (materials instanceof it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap<?, ?> map) map.trim();
        if (predicateMap instanceof Object2ObjectOpenHashMap<?, ?> map) map.trim();
        if (blockMap instanceof Object2ObjectOpenHashMap<?, ?> map) map.trim();
        PreviewPatternMemory.releaseState(controllerBase.getMultiblockState());
    }
}

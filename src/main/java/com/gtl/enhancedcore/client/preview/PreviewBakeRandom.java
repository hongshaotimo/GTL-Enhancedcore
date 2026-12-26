package com.gtl.enhancedcore.client.preview;

import com.google.common.collect.MapMaker;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;

/** Only for JEI model tesselation: fix1 bakes old and newly-selected pages concurrently.
 * Their LDLib renderers share the same dummy Level.random. Never use, lock or modify that source. */
public final class PreviewBakeRandom {
    private PreviewBakeRandom() {}
    private static final Set<TrackedDummyWorld> MANAGED =
            Collections.newSetFromMap(new MapMaker().weakKeys().<TrackedDummyWorld,Boolean>makeMap());
    private static final ThreadLocal<Scratch> LOCAL = ThreadLocal.withInitial(Scratch::new);
    private static final class Scratch {
        final RandomSource random = RandomSource.create(0L);
        WeakReference<TrackedDummyWorld> last = new WeakReference<>(null);
    }
    static void track(Object world) {
        if (world instanceof TrackedDummyWorld preview) MANAGED.add(preview);
    }
    public static RandomSource forBlock(BlockAndTintGetter scene, BlockState block, BlockPos pos, RandomSource supplied) {
        if (!(scene instanceof TrackedDummyWorld preview)) return supplied;
        var scratch=LOCAL.get();
        if(scratch.last.get()!=preview) {
            if(!MANAGED.contains(preview)) return supplied; // unrelated LDLib scene; preserve exactly
            scratch.last=new WeakReference<>(preview);
        }
        // The engine seeds model variants from state/pos. Preserve deterministic pixels on return to a page.
        scratch.random.setSeed(block.getSeed(pos));
        return scratch.random;
    }
}

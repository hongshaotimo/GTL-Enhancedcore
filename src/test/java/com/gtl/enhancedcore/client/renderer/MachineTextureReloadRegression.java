package com.gtl.enhancedcore.client.renderer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;

import static com.gtl.enhancedcore.client.renderer.MachineTexture.*;

/** No game, JNI or GL call: reload fingerprints and ownership of a live and an incomplete generation. */
public final class MachineTextureReloadRegression {
    private MachineTextureReloadRegression() {}

    public static int run() {
        try {
            String hash = digest(new ByteArrayInputStream(new byte[]{97, 98, 99}));
            check(hash.equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
            check(!hash.equals(digest(new ByteArrayInputStream(new byte[]{97, 98, 99, 0}))));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        var key = new Sampling(Spec.atlas(null), "old", false, false);
        check(key.equals(new Sampling(Spec.atlas(null), "old", false, false)));
        check(!key.equals(new Sampling(Spec.atlas(null), "new", false, false)));
        check(!key.equals(new Sampling(Spec.atlas(null), "old", true, false)));
        check(!key.equals(new Sampling(Spec.atlas(null), "old", false, true)));
        check(!key.equals(new Sampling(Spec.mip(null, 1), "old", false, false)));
        check(!key.equals(new Sampling(Spec.rgb(null, 16, 16, false, false), "old", false, false)));
        int checks = 8;
        for (int share = 0; share < 8; share++) {
            for (int ready = 0; ready <= 3; ready++) checks += transition(share, ready, false);
            checks += transition(share, 3, true);
        }
        return checks;
    }

    private static int transition(int shared, int ready, boolean commit) {
        var old = new Bindings(3);
        var next = new Bindings(3);
        var deleted = Collections.newSetFromMap(new IdentityHashMap<Stored, Boolean>());
        int count = 3;
        long overlap = 0;
        for (int i = 0; i < 3; i++) {
            old.install(i, new Stored(i + 1, null, null, 8L << i));
            if (i >= ready) continue;
            if ((shared & (1 << i)) != 0) {
                next.install(i, old.slots[i]);
                overlap += old.slots[i].bytes();
            } else {
                next.install(i, new Stored(i + 4, null, null, 16L << i));
                count++;
            }
        }
        check(old.sharedBytes(next) == overlap);
        var kept = commit ? next : old;
        var retired = commit ? old : next;
        retired.release(kept, map -> check(deleted.add(map)));
        check(deleted.size() == count - 3);
        for (int i = 0; i < 3; i++) {
            check(retired.ids[i] == 0 && retired.slots[i] == null);
            check(kept.ids[i] > 0 && !deleted.contains(kept.slots[i]));
        }
        kept.release(null, map -> check(deleted.add(map)));
        kept.release(null, map -> { throw new AssertionError("Double texture release"); });
        check(deleted.size() == count);
        return count + 9;
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Texture reload ownership or fingerprint");
    }
}

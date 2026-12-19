package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.renderer.MachineResidency;
import net.minecraft.resources.ResourceLocation;

/** Drive the same nonblocking request as a visible page. An uploaded mesh alone is not a draw. */
final class ModelReadiness {
    private final String atlas;
    private long started;
    private boolean drawn;

    ModelReadiness(String name) {
        atlas = "gtl_enhancedcore:textures/" + name + ".png";
    }

    void prefetch(ResourceLocation definition) {
        FormedMachinePreview.prepare(definition);
    }

    boolean uploaded() { return check(false); }
    boolean submitted() { return drawn || check(true); }

    private boolean check(boolean draw) {
        if (started == 0) started = System.nanoTime();
        var state = MachineResidency.progress().stream().filter(s -> s.atlas().equals(atlas)).findFirst().orElse(null);
        if (state != null && state.failed()) throw new AssertionError("Model preparation failed: " + state);
        if (state != null && state.live() && !state.updating() && state.maps() == state.total()
                && state.completeNanos() > 0 && (!draw || state.fullDrawNanos() >= state.completeNanos())) {
            drawn = draw;
            started = 0;
            System.out.println("FORMED " + (draw ? "submitted " : "uploaded ") + state);
            return true;
        }
        if (System.nanoTime() - started > 45_000_000_000L)
            throw new AssertionError("Timeout waiting for " + atlas + (draw ? " draw: " : " upload: ") + state);
        return false;
    }
}

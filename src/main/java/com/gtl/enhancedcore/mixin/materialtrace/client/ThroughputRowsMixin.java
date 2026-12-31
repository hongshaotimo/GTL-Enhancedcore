package com.gtl.enhancedcore.mixin.materialtrace.client;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import org.gtlcore.gtlcore.client.ae2.wireless.ThroughputMonitorTerminalScreen;
import org.gtlcore.gtlcore.integration.ae2.throughput.ThroughputMonitorTerminalMenu;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Associate hits with the exact rendered rows, including frozen snapshots and expanded source rows. */
@Mixin(value = ThroughputMonitorTerminalScreen.class, remap = false)
abstract class ThroughputRowsMixin implements MaterialClient.Monitor {
    @Unique private AEKey[] material$rows = new AEKey[16];
    @Unique private boolean[] material$source = new boolean[16];
    @Unique private int material$shown;
    @Unique private void material$remember(int y, AEKey key, boolean source) {
        int row = (y - 46) / 22;
        if (y < 46 || row >= 1024) return;
        if (row >= material$rows.length) {
            int size = Math.min(1024, Math.max(row + 1, 2 * material$rows.length));
            material$rows = Arrays.copyOf(material$rows, size);
            material$source = Arrays.copyOf(material$source, size);
        }
        material$rows[row] = key;
        material$source[row] = source;
        material$shown = Math.max(material$shown, row + 1);
    }
    @Override public AEKey material$row(int y) {
        int row = (y - 46) / 22;
        return y < 46 || row >= material$shown ? null : material$rows[row];
    }
    @Override public boolean material$icon(int y) {
        return material$row(y) != null && !material$source[(y - 46) / 22];
    }
    @Override @Invoker(value = "isSnapshotLocked", remap = false)
    public abstract boolean material$frozen();
    @Inject(method = "drawFG", at = @At("HEAD"), require = 1)
    private void material$clear(CallbackInfo ci) {
        Arrays.fill(material$rows, 0, material$shown, null);
        material$shown = 0;
    }
    @ModifyExpressionValue(method = "drawGroupRow", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/client/ae2/wireless/ThroughputMonitorTerminalScreen$GroupView;entry()Lorg/gtlcore/gtlcore/integration/ae2/throughput/ThroughputMonitorTerminalMenu$Entry;"), require = 1)
    private ThroughputMonitorTerminalMenu.Entry material$group(ThroughputMonitorTerminalMenu.Entry shown,
                                                               @Local(argsOnly = true, ordinal = 0) int y) {
        material$remember(y, shown.key(), false);
        return shown;
    }
    @ModifyExpressionValue(method = "drawSourceRow", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/client/ae2/wireless/ThroughputMonitorTerminalScreen$GroupView;entry()Lorg/gtlcore/gtlcore/integration/ae2/throughput/ThroughputMonitorTerminalMenu$Entry;"), require = 1)
    private ThroughputMonitorTerminalMenu.Entry material$sourceKey(ThroughputMonitorTerminalMenu.Entry shown,
                                                                   @Local(argsOnly = true, ordinal = 0) int y) {
        material$remember(y, shown.key(), true);
        return shown;
    }
}

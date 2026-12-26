package com.gtl.enhancedcore.common.integration;
import com.bawnorton.mixinsquared.api.MixinCanceller;
import java.util.List;
/** Register using the supported MixinSquared Forge service, not reflection into the Mixin transformer. */
public final class SubspacePreviewCanceller implements MixinCanceller {
    @Override public boolean shouldCancel(List<String> targets,String name) {
        return (SubspacePreviewGate.WIDGET.equals(name)||SubspacePreviewGate.ACCESSOR.equals(name)) && SubspacePreviewGate.ACTIVE;
    }
}
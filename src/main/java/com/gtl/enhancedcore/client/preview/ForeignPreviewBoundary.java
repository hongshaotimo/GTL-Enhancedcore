package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.config.ForeignStructureBoundary;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
/** Clear only Enhancedcore's optional overlay. Native scene, native preview cells,
 * renderer, model, material list and construction tooling are left untouched. */
public final class ForeignPreviewBoundary {
    private ForeignPreviewBoundary(){}
    public static boolean clearIfDisabled(SceneWidget scene,MultiblockControllerMachine machine){
        if(machine==null||ForeignStructureBoundary.allowMachine(machine))return false;
        var renderer=scene.getRenderer();
        if(renderer instanceof FormedMachinePreview.SceneAccess access){
            access.enhanced$setTierFrame(null);
            access.enhanced$setFormedModel(null,-1);
        }
        return true;
    }
}

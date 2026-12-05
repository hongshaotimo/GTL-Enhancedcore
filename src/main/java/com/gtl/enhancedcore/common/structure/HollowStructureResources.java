package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.config.MachineOverrideConfig;

/** Chooses a pre-generated variant without changing the original resource. */
public final class HollowStructureResources {
    private static final String ROOT = "/data/gtl_enhancedcore/structures/";

    private HollowStructureResources() {}

    public static String resolve(String source) {
        return resolve(source, MachineOverrideConfig.current().replaceOriginalStructures());
    }

    public static String resolve(String source, boolean replaceOriginalStructures) {
        if (!replaceOriginalStructures || !source.startsWith(ROOT) || !source.endsWith(".pattern.gz")) return source;
        String variant = ROOT + "hollow/" + source.substring(ROOT.length());
        return HollowStructureResources.class.getResource(variant) == null ? source : variant;
    }
}

package com.gtl.enhancedcore.client.sky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import java.util.regex.Pattern;

/** Only guards the Oculus bridge. The native sky path does not depend on the adapter. */
final class SkyCompatibility {
    private static final String MODE = System.getProperty("gtl.sky.shaderMode", "auto").trim();
    private static final Pattern AMD = Pattern.compile(
            "\\b(?:AMD|AMDGPU|ATI|Radeon\\w*|FirePro|Advanced Micro Devices)\\b", Pattern.CASE_INSENSITIVE);
    private static String checked;
    private static boolean allowed;

    private SkyCompatibility() {}

    // ProgramBuilder.begin and the sky render hook both run on the render thread. Minecraft
    // snapshots renderer, GL version and vendor at initRenderer. Avoid native queries before
    // a context exists and never cache a failed early probe. Only an explicit force opts in.
    static boolean allowPack() {
        if (!SkyOptions.active().enabled() || !RenderSystem.isOnRenderThread()) return false;
        String description = RenderSystem.getApiDescription();
        if (description == null) return false;
        if (description != checked) {
            if (description.isBlank() || description.equalsIgnoreCase("Unknown")
                    || description.equalsIgnoreCase("NO CONTEXT") || description.startsWith("null GL version ")
                    || description.endsWith(", null")) return false;
            boolean amd = AMD.matcher(description).find();
            allowed = MODE.equalsIgnoreCase("force") || (!MODE.equalsIgnoreCase("safe") && !amd);
            checked = description;
            if (!allowed) LogUtils.getLogger().info(
                    "Civilization sky: keeping the shader pack sky ({}). Non-shader sky remains available.",
                    amd ? "AMD compatibility" : "safe mode");
        }
        return allowed;
    }
}

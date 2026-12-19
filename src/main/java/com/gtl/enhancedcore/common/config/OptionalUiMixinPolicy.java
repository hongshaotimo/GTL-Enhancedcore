package com.gtl.enhancedcore.common.config;

import java.util.function.Predicate;

/** Resource checks only: Mixin targets must remain unloaded while configurations are prepared. */
public final class OptionalUiMixinPolicy {
    private static final String PREFIX = "com.gtl.enhancedcore.mixin.";
    private static final String JADE_API = "snownee.jade.api.BlockAccessor";
    private static final String JEI_GUI = "mezz.jei.gui.recipes.RecipeLayoutWithButtons";
    private static final String QUEST_PANEL = "dev.ftb.mods.ftbquests.client.gui.quests.ViewQuestPanel";

    private OptionalUiMixinPolicy() {}

    public static boolean shouldApply(String target, String mixin, Predicate<String> present) {
        // GTCEu ships its own providers even when the Jade API is missing.
        if (mixin.startsWith(PREFIX + "jade.")) return present.test(JADE_API) && present.test(target);
        // An API-only JEI jar does not imply that GUI internals or a particular widget exist.
        if (mixin.startsWith(PREFIX + "jei.")) return present.test(JEI_GUI) && present.test(target);
        if (mixin.startsWith(PREFIX + "ftblibrary.client."))
            return present.test(JEI_GUI) && present.test(QUEST_PANEL) && present.test(target);
        return true;
    }
}

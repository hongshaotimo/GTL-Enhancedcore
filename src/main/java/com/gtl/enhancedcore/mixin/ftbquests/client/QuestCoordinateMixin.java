package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.gtl.enhancedcore.client.quest.QuestCoordinate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.DoubleConfig;
import dev.ftb.mods.ftbquests.quest.ChapterImage;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestLink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

@Mixin(value = {Quest.class, QuestLink.class, ChapterImage.class}, remap = false)
public abstract class QuestCoordinateMixin {
    @WrapOperation(method = "fillConfigGroup", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftblibrary/config/ConfigGroup;addDouble(Ljava/lang/String;DLjava/util/function/Consumer;DDD)Ldev/ftb/mods/ftblibrary/config/DoubleConfig;"),
            require = 2, remap = false)
    private DoubleConfig enhancedcore$coordinate(ConfigGroup group, String key, double value,
                                                Consumer<Double> setter, double fallback, double min, double max,
                                                Operation<DoubleConfig> original) {
        if (key.equals("x") || key.equals("y")) {
            return group.add(key, new QuestCoordinate(min, max), value, setter, fallback);
        }
        return original.call(group, key, value, setter, fallback, min, max);
    }
}

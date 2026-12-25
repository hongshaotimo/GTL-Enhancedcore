package com.gtl.enhancedcore.mixin.ftbquests;

import com.gtl.enhancedcore.integration.ftbquests.QuestRelay;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ftb.mods.ftbquests.net.SubmitTaskMessage;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SubmitTaskMessage.class, remap = false)
public abstract class RelaySubmitMixin {
    @WrapOperation(method = "lambda$handle$0", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/task/Task;submitTask(Ldev/ftb/mods/ftbquests/quest/TeamData;Lnet/minecraft/server/level/ServerPlayer;)V"),
            require = 1, remap = false)
    private static void enhanced$pay(Task task, TeamData team, ServerPlayer player, Operation<Void> original) {
        if (!QuestRelay.submit(team, player, task)) original.call(task, team, player);
    }
}

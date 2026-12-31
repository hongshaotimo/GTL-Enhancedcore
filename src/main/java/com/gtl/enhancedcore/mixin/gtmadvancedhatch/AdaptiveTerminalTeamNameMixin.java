package com.gtl.enhancedcore.mixin.gtmadvancedhatch;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.UUID;

/** Paired hatch networks store a team ID, not necessarily the UUID of an online player. */
@Pseudo
@Mixin(targets = "com.xingmot.gtmadvancedhatch.util.AHUtil", remap = false)
public abstract class AdaptiveTerminalTeamNameMixin {
    @Inject(method = "getTeamName", at = @At("HEAD"), cancellable = true, remap = false)
    private static void enhancedcore$resolveBoundTeam(Level level, UUID id, CallbackInfoReturnable<Component> cir) {
        if (level == null || id == null || !ModList.get().isLoaded("ftbteams")) return;
        var api = FTBTeamsAPI.api();
        Optional<Team> team;
        if (level.isClientSide()) {
            if (!api.isClientManagerLoaded()) return;
            team = api.getClientManager().getTeamByID(id);
        } else {
            if (!api.isManagerLoaded()) return;
            team = api.getManager().getTeamByID(id);
        }
        // Personal UUIDs keep the original player-name behavior. Do not infer members or rewrite network keys.
        team.filter(value -> !value.isPlayerTeam()).map(Team::getName).ifPresent(cir::setReturnValue);
    }
}

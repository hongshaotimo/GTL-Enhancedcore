package com.gtl.enhancedcore.mixin.mc;

import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;

/** Empty marker: the plugin corrects only LibX's intermediate stack bound, before injections. */
@Mixin(ServerPlayerGameMode.class)
public abstract class LibXInteractionStackMixin {}

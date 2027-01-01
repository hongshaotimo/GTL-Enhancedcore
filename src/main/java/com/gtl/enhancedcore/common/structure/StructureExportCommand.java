// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
    modid = "gtl_enhancedcore"
)
public final class StructureExportCommand {
    private StructureExportCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher()
            .register(
                (LiteralArgumentBuilder)Commands.literal("gtlenhancedcore")
                    .then(
                        ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("export_structures")
                                        .requires(source -> source.hasPermission(2)))
                                    .executes(context -> export(context, false, null)))
                                .then(Commands.literal("missing").executes(context -> export(context, true, null))))
                            .then(
                                Commands.argument("machine", ResourceLocationArgument.id())
                                    .executes(context -> export(context, false, ResourceLocationArgument.getId(context, "machine")))
                            )
                    )
            );
    }

    private static int export(CommandContext<CommandSourceStack> context, boolean missingOnly, ResourceLocation target) {
        try {
            StructureSchematicExporter.Result result = target != null
                ? StructureSchematicExporter.exportOne(target)
                : (missingOnly ? StructureSchematicExporter.exportMissingToDesktop() : StructureSchematicExporter.exportToDesktop());
            ((CommandSourceStack)context.getSource())
                .sendSuccess(
                    () -> Component.literal("Exported " + result.exported() + " structures; skipped " + result.skipped() + ". Output: " + result.directory()),
                    false
                );
            return result.exported();
        } catch (RuntimeException | IOException var4) {
            GTLEnhancedcore.LOGGER.error("Failed to export registered multiblock schematics", var4);
            ((CommandSourceStack)context.getSource()).sendFailure(Component.literal("Structure export failed: " + var4.getMessage()));
            return 0;
        }
    }
}

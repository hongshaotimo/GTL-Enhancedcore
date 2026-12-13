package com.gtl.enhancedcore.common.integration;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtlcore.StorageManagerDiskAccessor;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.GTLCore;
import org.gtlcore.gtlcore.integration.ae2.storage.InfinityCellDataStorage;
import org.gtlcore.gtlcore.utils.StorageManager;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class StorageManagerIntegration {
    // Accessed only by the server tick and stopped callbacks.
    private static MinecraftServer owner;
    private static StorageManager bound;

    private StorageManagerIntegration() {}

    public static InfinityCellDataStorage findDisk(StorageManager manager, UUID id, boolean fast) {
        var disk = ((StorageManagerDiskAccessor) manager).enhancedcore$getDisks().get(id);
        return disk != null ? disk : fast ? InfinityCellDataStorage.FAST_EMPTY : InfinityCellDataStorage.EMPTY;
    }

    public static StorageManager forServerTick(MinecraftServer server) {
        if (owner != server) {
            bound = StorageManager.getInstance(server);
            owner = server;
        }
        return bound;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void serverStopped(ServerStoppedEvent event) {
        if (owner != event.getServer()) return;
        // Replace only the static alias, after the world has saved. Never clear its disk map.
        if (GTLCore.STORAGE_INSTANCE == bound) GTLCore.STORAGE_INSTANCE = new StorageManager();
        bound = null;
        owner = null;
    }
}

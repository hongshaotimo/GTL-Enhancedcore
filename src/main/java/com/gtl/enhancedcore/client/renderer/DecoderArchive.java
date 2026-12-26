package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.resource.DelegatingPackResources;
import net.minecraftforge.resource.PathPackResources;

/**
 * Forge's union path can copy a whole entry several times to emulate a seekable
 * channel. The model worker only needs a stream. Its ZIP handle belongs to the
 * decoder thread, never a resource pack, render frame or in-flight upload.
 */
final class DecoderArchive {
    private static final ThreadLocal<DecoderArchive> CURRENT = new ThreadLocal<>();
    private final Path source;
    private final ZipFile file;
    private WeakReference<PackResources> lastGroup;
    private boolean soleProvider;

    private DecoderArchive(Path source) throws IOException {
        this.source = source;
        this.file = new ZipFile(source.toFile());
    }

    private static DecoderArchive open() {
        try {
            var mods = ModList.get();
            if (mods == null) return null;
            var mod = mods.getModFileById(GTLEnhancedcore.MOD_ID);
            if (mod == null) return null;
            Path path = mod.getFile().getFilePath();
            if (path.getFileSystem() == FileSystems.getDefault() && Files.isRegularFile(path)) {
                return new DecoderArchive(path);
            }
        } catch (IOException | RuntimeException unavailable) {
            GTLEnhancedcore.LOGGER.debug("Using the regular mod resource stream", unavailable);
        }
        return null;
    }

    static void runWorker(Runnable worker) {
        DecoderArchive archive = open();
        if (archive == null) {
            worker.run();
            return;
        }
        CURRENT.set(archive);
        try {
            worker.run();
        } finally {
            CURRENT.remove();
            try {
                archive.file.close();
            } catch (IOException failure) {
                GTLEnhancedcore.LOGGER.warn("Failed to close model archive", failure);
            }
        }
    }

    /** Only the private content-addressed fallback, after checking the public PNG. */
    static InputStream material(String name) throws IOException {
        var archive = CURRENT.get();
        return archive == null ? null : archive.entry(name);
    }

    /** Public models and textures always go through pack selection first. A
     * resource pack can replace either the public PNG or the fallback WebP. */
    static InputStream openSelected(ResourceLocation id, Resource selected) throws IOException {
        var archive = CURRENT.get();
        if (archive != null && GTLEnhancedcore.MOD_ID.equals(id.getNamespace())
                && (id.getPath().startsWith("models/formed/") || id.getPath().startsWith("textures/"))
                && archive.owns(selected.source())) {
            var direct = archive.entry("assets/" + id.getNamespace() + "/" + id.getPath());
            if (direct != null) return direct;
        }
        return selected.open();
    }

    private boolean owns(PackResources selected) {
        if (selected instanceof PathPackResources pack) return source.equals(pack.getSource());
        if (!(selected instanceof DelegatingPackResources group) || group.getClass() != DelegatingPackResources.class)
            return false;
        if (lastGroup != null && lastGroup.get() == group) return soleProvider;
        // Forge groups mod packs under a shared ID. Never infer ownership from
        // that ID: another mod can provide files in our namespace as well.
        lastGroup = new WeakReference<>(group);
        soleProvider = false;
        boolean ours = false;
        try {
            for (var child : group.getChildren()) {
                if (!child.getNamespaces(PackType.CLIENT_RESOURCES).contains(GTLEnhancedcore.MOD_ID)) continue;
                if (!(child instanceof PathPackResources pack) || !source.equals(pack.getSource())) return false;
                ours = true;
            }
        } catch (RuntimeException unavailable) {
            return false;
        }
        soleProvider = ours;
        return ours;
    }

    private InputStream entry(String name) throws IOException {
        var entry = file.getEntry(name);
        return entry == null ? null : file.getInputStream(entry);
    }
}

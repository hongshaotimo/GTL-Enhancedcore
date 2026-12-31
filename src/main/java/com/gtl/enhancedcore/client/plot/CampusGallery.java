package com.gtl.enhancedcore.client.plot;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** One screen, one texture. Photos live entirely outside the terrain recipe and its fingerprint. */
final class CampusGallery implements AutoCloseable {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    record Photo(String key, boolean built, int x, int z, ResourceLocation file) {}

    private String campus = "";
    private List<Photo> photos = List.of();
    private int index;
    private Photo pending, shown, failed;
    private DynamicTexture texture;
    private ResourceLocation location;

    void select(String id) {
        if (campus.equals(id)) return;
        close();
        campus = id;
        photos = id.isEmpty() ? List.of() : readAlbum(id);
        index = 0;
    }

    private static List<Photo> readAlbum(String id) {
        String path = "campus/" + id + "/";
        var resource = Minecraft.getInstance().getResourceManager()
                .getResource(new ResourceLocation("gtl_enhancedcore", path + "album.json"));
        if (resource.isEmpty()) return List.of();
        try (var reader = resource.get().openAsReader()) {
            var result = new ArrayList<Photo>();
            for (var item : JsonParser.parseReader(reader).getAsJsonArray()) {
                var row = item.getAsJsonObject();
                String key = row.get("key").getAsString();
                if (!key.matches("[a-z0-9_]+")) throw new IOException("Invalid campus photo name");
                result.add(new Photo(key, row.get("built").getAsBoolean(), row.get("x").getAsInt(),
                        row.get("z").getAsInt(), new ResourceLocation("gtl_enhancedcore", path + key + ".jpg")));
            }
            return List.copyOf(result);
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Cannot read photo album for campus {}", id, error);
            return List.of();
        }
    }

    int size() { return photos.size(); }
    Photo current() { return photos.get(index); }
    String counter() { return (index + 1) + " / " + size(); }
    void step(int delta) {
        if (size() > 1) {
            index = Math.floorMod(index + delta, size());
            failed = null;
        }
    }

    // Coalesce wheel/key repeats. A decode already in flight owns its image until the client takes it or closes it.
    private void request(Photo photo) {
        Minecraft mc = Minecraft.getInstance();
        var resources = mc.getResourceManager();
        pending = photo;
        CompletableFuture.supplyAsync(() -> {
            try (var stream = resources.open(photo.file())) {
                return NativeImage.read(stream);
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        }, Util.backgroundExecutor()).whenComplete((image, error) -> mc.execute(() -> {
            if (pending != photo) {
                if (image != null) image.close();
                return;
            }
            pending = null;
            if (photo != current()) {
                if (image != null) image.close();
                return;
            }
            if (error != null || image == null || image.getWidth() != 1920 || image.getHeight() != 1080) {
                if (image != null) image.close();
                failed = photo;
                LOGGER.warn("Cannot display 1920x1080 campus photo {}", photo.file(), error);
                return;
            }
            if (texture == null) {
                texture = new DynamicTexture(image);
                location = mc.getTextureManager().register("campus_gallery", texture);
            } else {
                texture.setPixels(image);
                texture.upload();
            }
            texture.setFilter(true, false);
            shown = photo;
        }));
    }

    boolean failed() { return failed != null && failed == current(); }

    boolean draw(GuiGraphics graphics, int x, int y, int width, int height) {
        var manager = Minecraft.getInstance().getTextureManager();
        if (location != null && manager.getTexture(location) != texture) releaseTexture();
        if (shown != current()) {
            if (pending == null && !failed()) request(current());
            return false;
        }
        graphics.blit(location, x, y, width, height, 0f, 0f, 1920, 1080, 1920, 1080);
        return true;
    }

    private void releaseTexture() {
        var manager = Minecraft.getInstance().getTextureManager();
        if (location != null && manager.getTexture(location) == texture) manager.release(location);
        else if (texture != null) texture.close();
        location = null;
        texture = null;
        shown = null;
    }

    @Override public void close() {
        pending = failed = null;
        // Retain the lightweight page selection when the user opens the planning map and comes back.
        releaseTexture();
    }
}

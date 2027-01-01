// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map.Entry;
import java.util.zip.GZIPInputStream;

final class Te1Mesh {
    static final String NAME = "titan_crip_earthbore";
    static final String PATH = "models/formed/titan_crip_earthbore";
    static final String[] MATERIALS = new String[]{
        "Ink",
        "Ocean",
        "Slate",
        "Chalk",
        "Machined",
        "Nickel",
        "Titanium",
        "Gold",
        "Gasket",
        "Armour",
        "Worn",
        "Carbide",
        "Tread",
        "Core",
        "Copper",
        "Obsidian",
        "Amber",
        "Heat",
        "Headlight",
        "Flint",
        "Dust",
        "Ash",
        "Pitch"
    };
    static final List<String> groups = List.of("Housing", "Feed", "Breaker", "Auger");
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Te1Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid TE-1 mesh or tracks");
        }
    }

    Te1Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                ((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/titan_crip_earthbore.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("TE-1"));

        for (int var30 = 0; var30 < MATERIALS.length; var30++) {
            require(j.getAsJsonArray("materialIndex").get(var30).getAsString().equals(MATERIALS[var30]));
            if (var30 >= 16) {
                JsonArray a = j.getAsJsonObject("emissive").getAsJsonArray(MATERIALS[var30]);

                for (int k = 0; k < 3; k++) {
                    this.color[var30][k] = a.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[var30][3] = a.get(1).getAsFloat();
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/titan_crip_earthbore.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 4 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 3);
            int total = 0;

            for (int g = 0; g < 4; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(groups.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Te1Mesh.Range(mesh, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 211254);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc == 4);
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 361);
                float[][] w = new float[361][nc];

                for (int f = 0; f < 361; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 36);

            for (int g = 1; g < 4; g++) {
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 361
                );
                in.skipNBytes(4332L);
                require(in.readUnsignedShort() == 361);
                in.skipNBytes(5776L);
                require(in.readUnsignedShort() == 1);
                require(in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F);
            }

            require(in.read() == -1);
        }

        byte[] raw;
        try (GZIPInputStream var34 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/titan_crip_earthbore.field.gz")))) {
            raw = var34.readNBytes(24000001);
            require(raw.length <= 24000000);
        }

        ByteBuffer var35 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var39 = 0;
        int var41 = 0;
        JsonArray arrays = j.getAsJsonObject("field").getAsJsonArray("arrays");
        require(arrays.size() == 144);

        for (JsonElement entry : arrays) {
            JsonObject e = entry.getAsJsonObject();
            var41 = Math.addExact(var41, e.get("vertices").getAsInt());
            var39 = Math.addExact(var39, e.get("triangles").getAsInt());
        }

        require(var41 > 0 && var41 < 130000 && var39 == 40320);
        ShmMesh mesh = ShmMesh.rift(var41, var39 * 3, upload);
        ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);

        for (JsonElement entry : arrays) {
            JsonObject a = entry.getAsJsonObject();
            int nv = a.get("vertices").getAsInt();
            require(nv > 0 && nv < var41);
            int pos = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            int uv = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() == 4);
            int[] offsets = new int[4];

            for (int k = 0; k < 4; k++) {
                offsets[k] = start(morphs.get(k).getAsJsonArray(), nv * 12, raw.length);
            }

            for (int k = 0; k < nv; k++) {
                b.put(raw, pos + 12 * k, 12).put(raw, uv + 8 * k, 8);

                for (int at : offsets) {
                    b.put(raw, at + k * 12, 12);
                }

                b.putFloat(0.0F).putFloat(0.0F).putFloat(0.0F);
            }
        }

        int base = 0;
        int first = 0;

        for (JsonElement entry : arrays) {
            JsonObject a = entry.getAsJsonObject();
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int group = this.tracks.indexOf(a.get("group").getAsString());
            int nv = a.get("vertices").getAsInt();
            int n = a.get("triangles").getAsInt();
            require(mat >= 16 && group >= 0 && n > 0 && n < var39);
            int ni = n * 3;
            int at = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int k = 0; k < ni; k++) {
                int index = var35.getInt(at + k * 4);
                require(index >= 0 && index < nv);
                b.putInt(base + index);
            }

            this.ranges.add(new Te1Mesh.Range(mesh, 4 + group, mat, first, ni));
            base += nv;
            first += ni;
        }

        require(base == var41 && first == var39 * 3);
        b.flip();
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

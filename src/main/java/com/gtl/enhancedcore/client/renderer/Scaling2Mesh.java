// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import com.gtl.enhancedcore.common.structure.Scaling2Site;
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

final class Scaling2Mesh {
    static final String NAME = "space_scaling_instrument";
    static final String PATH = "models/formed/space_scaling_instrument";
    static final String[] MATERIALS = new String[]{
        "Ink",
        "Cobalt",
        "Ceramic",
        "Frost",
        "Machined",
        "Nickel",
        "Titanium",
        "Gold",
        "Gasket",
        "Scale",
        "Trace",
        "Arc",
        "Focus",
        "Blue",
        "Ice",
        "Deep",
        "Ocean",
        "Flux",
        "Amber",
        "Pearl",
        "Honey"
    };
    static final List<String> groups = List.of("Housing", "Zenith.Sleeve", "Zenith.Jaw", "Nadir.Sleeve", "Nadir.Jaw");
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Scaling2Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid SS-2 mesh or tracks");
        }
    }

    Scaling2Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                ((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/space_scaling_instrument.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("SS-2"));

        for (int var26 = 0; var26 < MATERIALS.length; var26++) {
            require(j.getAsJsonArray("materialIndex").get(var26).getAsString().equals(MATERIALS[var26]));
            if (var26 >= 9) {
                JsonArray a = j.getAsJsonObject("emissive").getAsJsonArray(MATERIALS[var26]);

                for (int k = 0; k < 3; k++) {
                    this.color[var26][k] = a.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[var26][3] = a.get(1).getAsFloat();
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/space_scaling_instrument.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 5 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 4);
            int total = 0;

            for (int g = 0; g < 5; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(groups.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Scaling2Mesh.Range(mesh, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 460812);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc >= 1 && nc <= 3);
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 337);
                float[][] w = new float[337][4];

                for (int f = 0; f < 337; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 10);

            for (int g = 1; g <= 4; g++) {
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 337
                );

                for (int f = 0; f < 337; f++) {
                    float x = in.readFloat();
                    float y = in.readFloat();
                    float z = in.readFloat();
                    require(x == 0.0F && z == 0.0F && Float.isFinite(y) && Math.abs(y) <= 4.01F);
                    require(Math.abs(y - Scaling2Site.offset(g, new float[]{1.0F, f})) < 1.0E-4);
                }

                require(
                    in.readUnsignedShort() == 1
                        && in.readFloat() == 0.0F
                        && in.readFloat() == 0.0F
                        && in.readFloat() == 0.0F
                        && in.readFloat() == 1.0F
                        && in.readUnsignedShort() == 1
                        && in.readFloat() == 1.0F
                        && in.readFloat() == 1.0F
                        && in.readFloat() == 1.0F
                );
            }

            require(in.read() == -1);
        }

        byte[] raw;
        try (GZIPInputStream var30 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/space_scaling_instrument.field.gz")))) {
            raw = var30.readNBytes(16000001);
            require(raw.length <= 16000000);
        }

        ByteBuffer var31 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var35 = 0;

        for (JsonElement entry : j.getAsJsonObject("field").getAsJsonArray("arrays")) {
            JsonObject a = entry.getAsJsonObject();
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = a.get("triangles").getAsInt() * 3;
            require(mat >= 9 && nv > 0 && nv <= 250000 && ni > 0 && ni <= 700000);
            ShmMesh mesh = ShmMesh.rift(nv, ni, upload);
            ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
            int[] offset = new int[7];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() <= 3);

            for (int i = 0; i < morphs.size(); i++) {
                offset[i + 2] = start(morphs.get(i).getAsJsonArray(), nv * 12, raw.length);
            }

            for (int k = 0; k < nv; k++) {
                for (int i = 0; i < 7; i++) {
                    int len = i == 1 ? 8 : 12;
                    if (i >= morphs.size() + 2) {
                        b.putFloat(0.0F).putFloat(0.0F).putFloat(0.0F);
                    } else {
                        b.put(raw, offset[i] + k * len, len);
                    }
                }
            }

            int at = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int k = 0; k < ni; k++) {
                int index = var31.getInt(at + 4 * k);
                require(index >= 0 && index < nv);
                b.putInt(index);
            }

            b.flip();
            int track = this.tracks.indexOf(a.get("group").getAsString());
            require(track >= 0);
            this.ranges.add(new Scaling2Mesh.Range(mesh, 5 + track, mat, 0, ni));
            var35 += ni;
        }

        require(var35 == 25680);
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

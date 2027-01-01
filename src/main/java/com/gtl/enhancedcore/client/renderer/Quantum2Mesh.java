// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import com.gtl.enhancedcore.common.structure.Quantum2Site;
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

final class Quantum2Mesh {
    static final String NAME = "qft";
    static final String PATH = "models/formed/qft";
    static final String[] MATERIALS = new String[]{
        "Ink",
        "Ocean",
        "Ceramic",
        "Pearl",
        "Machined",
        "Nickel",
        "Titanium",
        "Gold",
        "Gasket",
        "Warning",
        "Stamp0",
        "Stamp1",
        "Stamp2",
        "Stamp3",
        "Stamp4",
        "Stamp5",
        "Stamp6",
        "Stamp7",
        "Aqua",
        "Ice",
        "Trace",
        "Spark",
        "Amber",
        "Azure",
        "Polar",
        "Oceanic",
        "Facet",
        "Indigo",
        "Filament",
        "Well"
    };
    static final List<String> groups = List.of(
        "Housing", "Octant0.Stage", "Octant1.Stage", "Octant2.Stage", "Octant3.Stage", "Octant4.Stage", "Octant5.Stage", "Octant6.Stage", "Octant7.Stage"
    );
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Quantum2Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid QF-2 mesh or tracks");
        }
    }

    Quantum2Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/qft.timeline.json")), StandardCharsets.UTF_8)) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("QF-2"));

        for (int var26 = 0; var26 < MATERIALS.length; var26++) {
            require(j.getAsJsonArray("materialIndex").get(var26).getAsString().equals(MATERIALS[var26]));
            if (var26 >= 18) {
                JsonArray a = j.getAsJsonObject("emissive").getAsJsonArray(MATERIALS[var26]);

                for (int k = 0; k < 3; k++) {
                    this.color[var26][k] = a.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[var26][3] = a.get(1).getAsFloat();
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/qft.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 9 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 8);
            int total = 0;

            for (int g = 0; g < 9; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(groups.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Quantum2Mesh.Range(mesh, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 749040);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc >= 1 && nc <= 5);
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 337);
                float[][] w = new float[337][5];

                for (int f = 0; f < 337; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 17);

            for (int g = 1; g <= 8; g++) {
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 337
                );

                for (int f = 0; f < 337; f++) {
                    for (int axis = 0; axis < 3; axis++) {
                        float authored = in.readFloat();
                        require(Float.isFinite(authored) && Math.abs(authored) <= 5.55F);
                        require(Math.abs(authored - Quantum2Site.offset(g, axis, new float[]{1.0F, f, 16.0F})) < 1.0E-4);
                    }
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
        try (GZIPInputStream var30 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/qft.field.gz")))) {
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
            require(mat >= 18 && nv > 0 && nv <= 250000 && ni > 0 && ni <= 700000);
            ShmMesh mesh = ShmMesh.rift(nv, ni, upload);
            ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
            int[] offset = new int[7];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() <= 5);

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
            this.ranges.add(new Quantum2Mesh.Range(mesh, 9 + track, mat, 0, ni));
            var35 += ni;
        }

        require(var35 == 163656);
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

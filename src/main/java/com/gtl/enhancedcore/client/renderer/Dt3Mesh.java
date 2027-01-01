// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Dt3Frame;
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

final class Dt3Mesh {
    static final String NAME = "dimensionally_transcendent_plasma_forge";
    static final String PATH = "models/formed/dimensionally_transcendent_plasma_forge";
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
        "Bronze",
        "Copper",
        "Obsidian",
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
        "Well",
        "Void",
        "Fire",
        "Ember",
        "Solar",
        "Iris",
        "Orchid",
        "Dusk",
        "Frost",
        "Arc",
        "Hot",
        "Lava",
        "Slag",
        "Iron",
        "Flame",
        "Heat",
        "Pulse"
    };
    static final List<String> groups = List.of("Housing", "A.L.Press", "A.U.Press", "B.L.Press", "B.U.Press", "C.U.Press");
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Dt3Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid DT-3 mesh or tracks");
        }
    }

    Dt3Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                ((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/dimensionally_transcendent_plasma_forge.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("DT-3"));

        for (int var37 = 0; var37 < MATERIALS.length; var37++) {
            require(j.getAsJsonArray("materialIndex").get(var37).getAsString().equals(MATERIALS[var37]));
            if (var37 >= 16) {
                JsonArray a = j.getAsJsonObject("emissive").getAsJsonArray(MATERIALS[var37]);

                for (int k = 0; k < 3; k++) {
                    this.color[var37][k] = a.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[var37][3] = a.get(1).getAsFloat();
            }
        }

        try (DataInputStream in = new DataInputStream(
                PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/dimensionally_transcendent_plasma_forge.bin.gz")))
            )) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 6 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 5);
            int total = 0;

            for (int g = 0; g < 6; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(groups.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Dt3Mesh.Range(mesh, g, mat, first, count, 0));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 249156);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc >= 1 && (nc <= 5 || nc == 15 && en.getKey().equals("C.Sparks")));
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 337);
                float[][] w = new float[337][nc];

                for (int f = 0; f < 337; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 9);

            for (int g = 1; g <= 5; g++) {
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
                        require(Float.isFinite(authored) && Math.abs(authored) <= 13.501F);
                        require(Math.abs(authored - Dt3Frame.travel(g, axis, new Dt3Frame.Pose(f, 1.0F))) < 1.0E-4);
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
        try (GZIPInputStream var41 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/dimensionally_transcendent_plasma_forge.field.gz")))) {
            raw = var41.readNBytes(24000001);
            require(raw.length <= 24000000);
        }

        ByteBuffer var42 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var46 = 0;

        for (JsonElement entry : j.getAsJsonObject("field").getAsJsonArray("arrays")) {
            JsonObject a = entry.getAsJsonObject();
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = a.get("triangles").getAsInt() * 3;
            require(mat >= 16 && nv > 0 && nv <= 250000 && ni > 0 && ni <= 700000);
            ShmMesh mesh = ShmMesh.rift(nv, ni, upload);
            ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
            int pos = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            int uv = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);
            JsonArray morphs = a.getAsJsonArray("morphs");
            int n = morphs.size();
            int track = this.tracks.indexOf(a.get("group").getAsString());
            require(track >= 0 && n == this.keys.get(track)[0].length);
            boolean sparks = this.tracks.get(track).equals("C.Sparks");
            int[] offsets = new int[n];
            int[] bank = new int[nv];

            for (int i = 0; i < n; i++) {
                offsets[i] = start(morphs.get(i).getAsJsonArray(), nv * 12, raw.length);
            }

            for (int k = 0; k < nv; k++) {
                b.put(raw, pos + 12 * k, 12).put(raw, uv + 8 * k, 8);
                if (sparks) {
                    int which = -1;

                    for (int q = 0; q < n; q++) {
                        for (int xyz = 0; xyz < 3; xyz++) {
                            float v = var42.getFloat(offsets[q] + k * 12 + xyz * 4);
                            require(Float.isFinite(v));
                            if (v != 0.0F) {
                                require(which < 0 || which == q / 3);
                                which = q / 3;
                            }
                        }
                    }

                    require(which >= 0);
                    bank[k] = which;
                }

                for (int at = 0; at < 5; at++) {
                    if (at >= (sparks ? 3 : n)) {
                        b.putFloat(0.0F).putFloat(0.0F).putFloat(0.0F);
                    } else {
                        b.put(raw, offsets[bank[k] * 3 + at] + k * 12, 12);
                    }
                }
            }

            int idx = start(a.getAsJsonArray("indices"), ni * 4, raw.length);
            int first = 0;

            for (int batch = 0; batch < (sparks ? 5 : 1); batch++) {
                int count = 0;

                for (int atx = 0; atx < ni; atx += 3) {
                    int x = var42.getInt(idx + 4 * atx);
                    int y = var42.getInt(idx + 4 * atx + 4);
                    int z = var42.getInt(idx + 4 * atx + 8);
                    require(x >= 0 && x < nv && y >= 0 && y < nv && z >= 0 && z < nv && bank[x] == bank[y] && bank[y] == bank[z]);
                    if (bank[x] == batch) {
                        b.putInt(x).putInt(y).putInt(z);
                        count += 3;
                    }
                }

                if (count > 0) {
                    this.ranges.add(new Dt3Mesh.Range(mesh, 6 + track, mat, first, count, 3 * batch));
                }

                first += count;
            }

            require(first == ni);
            b.flip();
            var46 += ni;
        }

        require(var46 == 377292);
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count, int channelBase) {
    }
}

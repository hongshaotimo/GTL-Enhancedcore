// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Mass1Pose;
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

final class Mass1Mesh {
    static final String NAME = "a_mass_fabricator";
    static final String PATH = "models/formed/a_mass_fabricator";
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
        "Bronze",
        "Copper",
        "Obsidian",
        "Brass",
        "Slate",
        "Armour",
        "Chalk",
        "Porcelain",
        "Ruby",
        "Merlot",
        "Trim",
        "Scale",
        "Marker",
        "Pilot",
        "Window",
        "Basin",
        "Tide",
        "Line",
        "Shell",
        "Crystal",
        "Veil",
        "Snow"
    };
    static final List<String> groups = List.of("Housing", "MeterL0", "MeterR0", "MeterL1", "MeterR1", "MeterL2", "MeterR2");
    static final int METALS = 21;
    static final int WINDOW = 24;
    static final int PHOTOSPHERE = 25;
    static final int FIELD_START = 25;
    static final int SOLID_GROUPS = 7;
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Mass1Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];
    final float[][] plasma = new float[MATERIALS.length][4];
    final float glassAlpha;

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid AM-1 mesh or tracks");
        }
    }

    Mass1Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                ((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/a_mass_fabricator.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("AM-1"));
        this.glassAlpha = j.get("windowAlpha").getAsFloat();
        require(Math.abs(this.glassAlpha - 0.088F) < 1.0E-4F);
        JsonObject gold = j.getAsJsonObject("fluids").getAsJsonObject("gtceu:quasifissioning_plasma").getAsJsonObject("emissive");
        JsonObject uu = j.getAsJsonObject("fluids").getAsJsonObject("gtceu:uu_matter").getAsJsonObject("emissive");

        for (int i = 0; i < MATERIALS.length; i++) {
            require(j.getAsJsonArray("materialIndex").get(i).getAsString().equals(MATERIALS[i]));
            if (i >= 21) {
                JsonObject common = j.getAsJsonObject("emissive");
                JsonArray am = (i >= 25 ? uu : common).getAsJsonArray(MATERIALS[i]);
                JsonArray bm = (i >= 25 ? gold : common).getAsJsonArray(MATERIALS[i]);

                for (int k = 0; k < 3; k++) {
                    this.color[i][k] = am.get(0).getAsJsonArray().get(k).getAsFloat();
                    this.plasma[i][k] = bm.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[i][3] = am.get(1).getAsFloat();
                this.plasma[i][3] = bm.get(1).getAsFloat();
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/a_mass_fabricator.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 7 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 6);
            int total = 0;

            for (int g = 0; g < 7; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(groups.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Mass1Mesh.Range(mesh, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 220872);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc >= 1 && nc <= 5);
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 361);
                float[][] w = new float[361][5];

                for (int f = 0; f < 361; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 21);

            for (int g = 1; g <= 6; g++) {
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 361
                );

                for (int f = 0; f < 361; f++) {
                    for (int axis = 0; axis < 3; axis++) {
                        float authored = in.readFloat();
                        require(Float.isFinite(authored) && Math.abs(authored) <= 67.001F);
                        require(Math.abs(authored - (axis == 1 ? Mass1Pose.sample(g, f) : 0.0F)) < 1.0E-4);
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
        try (GZIPInputStream var32 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/a_mass_fabricator.field.gz")))) {
            raw = var32.readNBytes(16000001);
            require(raw.length <= 16000000);
        }

        ByteBuffer var33 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var37 = 0;

        for (JsonElement entry : j.getAsJsonObject("field").getAsJsonArray("arrays")) {
            JsonObject a = entry.getAsJsonObject();
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = a.get("triangles").getAsInt() * 3;
            require(mat >= 25 && nv > 0 && nv <= 250000 && ni > 0 && ni <= 700000);
            ShmMesh mesh = ShmMesh.rift(nv, ni, upload);
            ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
            int[] offset = new int[7];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() <= 5);

            for (int ix = 0; ix < morphs.size(); ix++) {
                offset[ix + 2] = start(morphs.get(ix).getAsJsonArray(), nv * 12, raw.length);
            }

            for (int k = 0; k < nv; k++) {
                for (int ix = 0; ix < 7; ix++) {
                    int len = ix == 1 ? 8 : 12;
                    if (ix >= morphs.size() + 2) {
                        b.putFloat(0.0F).putFloat(0.0F).putFloat(0.0F);
                    } else {
                        b.put(raw, offset[ix] + k * len, len);
                    }
                }
            }

            int at = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int k = 0; k < ni; k++) {
                int index = var33.getInt(at + 4 * k);
                require(index >= 0 && index < nv);
                b.putInt(index);
            }

            b.flip();
            int track = this.tracks.indexOf(a.get("group").getAsString());
            require(track >= 0);
            this.ranges.add(new Mass1Mesh.Range(mesh, 7 + track, mat, 0, ni));
            var37 += ni;
        }

        require(var37 == 79740);
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

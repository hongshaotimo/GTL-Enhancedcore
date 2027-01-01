// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import com.gtl.enhancedcore.common.structure.Syphon1Pose;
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

final class Syphon1Mesh {
    static final String NAME = "quantum_syphon_matrix";
    static final String PATH = "models/formed/quantum_syphon_matrix";
    static final String[] MATERIALS = new String[]{
        "Ink",
        "Ocean",
        "Tread",
        "Pearl",
        "Machined",
        "Nickel",
        "Titanium",
        "Gold",
        "Gasket",
        "Armour",
        "Brass",
        "Cobalt",
        "Amber",
        "White",
        "Cyan",
        "Spray",
        "Shine",
        "Azure",
        "Deep",
        "Ion",
        "Condense",
        "Veil",
        "Cloud",
        "Tail"
    };
    static final List<String> GROUPS = List.of("Housing", "Pump01", "Pump02", "Pump03", "Pump04", "Pump05", "Pump06", "Pump07", "Pump08", "Pump09");
    static final int METALS = 12;
    static final int SOLID_GROUPS = 10;
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> keys = new ArrayList<>();
    final List<Syphon1Mesh.Range> ranges = new ArrayList<>();
    final float[][] color = new float[MATERIALS.length][4];
    final float[][][] tint = new float[5][MATERIALS.length][3];
    final float[] alpha = new float[MATERIALS.length];
    final float[] roughness = new float[MATERIALS.length];
    final ArrayList<float[][]> centers = new ArrayList<>();
    int optical;
    int[] order;
    float[] eyeDepth;
    float[][] weights;

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid QS-1 mesh or tracks");
        }
    }

    Syphon1Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                ((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/quantum_syphon_matrix.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("QS-1"));

        for (int var31 = 0; var31 < MATERIALS.length; var31++) {
            require(j.getAsJsonArray("materialIndex").get(var31).getAsString().equals(MATERIALS[var31]));
            if (var31 >= 12) {
                String material = MATERIALS[var31];
                boolean film = j.getAsJsonObject("film").has(material);
                JsonArray v = j.getAsJsonObject(film ? "film" : "emissive").getAsJsonArray(material);

                for (int k = 0; k < 3; k++) {
                    this.color[var31][k] = v.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.color[var31][3] = v.get(film ? 3 : 1).getAsFloat();
                this.alpha[var31] = film ? v.get(1).getAsFloat() : 0.0F;
                this.roughness[var31] = film ? v.get(2).getAsFloat() : 0.0F;
                if (var31 >= 15) {
                    int p = 0;

                    for (String name : List.of("overworld", "nether", "end", "barnarda")) {
                        JsonArray rgb = j.getAsJsonObject("airPalette").getAsJsonObject(name).getAsJsonArray(material);
                        p++;

                        for (int k = 0; k < 3; k++) {
                            this.tint[p][var31][k] = rgb.get(k).getAsFloat();
                        }
                    }
                }
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/quantum_syphon_matrix.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 10 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 9);
            int total = 0;

            for (int g = 0; g < 10; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement entry : j.getAsJsonObject("shmRanges").getAsJsonArray(GROUPS.get(g))) {
                    JsonArray a = entry.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < MATERIALS.length && first == cursor && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cursor);
                    this.ranges.add(new Syphon1Mesh.Range(mesh, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == mesh.indexCount());
                total += cursor;
            }

            require(total == 334728);

            for (Entry<String, JsonElement> en : j.getAsJsonObject("field").getAsJsonObject("tracks").entrySet()) {
                this.tracks.add(en.getKey());
                JsonObject v = en.getValue().getAsJsonObject();
                int nc = v.getAsJsonArray("channels").size();
                require(nc == (en.getKey().startsWith("Flux") ? 11 : 3));
                JsonArray arr = v.getAsJsonArray("keys");
                require(arr.size() == 361);
                float[][] w = new float[361][11];

                for (int f = 0; f < 361; f++) {
                    for (int k = 0; k < nc; k++) {
                        w[f][k] = arr.get(f).getAsJsonArray().get(k).getAsFloat();
                    }
                }

                this.keys.add(w);
            }

            require(this.tracks.size() == 18);

            for (int g = 1; g <= 9; g++) {
                JsonObject spec = j.getAsJsonObject("tracks").getAsJsonObject(GROUPS.get(g));
                require(spec.get("parent").getAsInt() == -1);
                require(in.readShort() == -1 && in.readShort() == g && in.readUnsignedByte() == 0 && in.readUnsignedByte() == g - 1);
                require(
                    in.readUnsignedShort() == 1
                        && in.readFloat() == Syphon1Pose.x(g)
                        && in.readFloat() == Syphon1Pose.y(g)
                        && in.readFloat() == Syphon1Pose.z(g)
                );
                require(in.readUnsignedShort() == 361);

                for (int f = 0; f <= 360; f++) {
                    require(Syphon1Pose.quaternion(g, f, in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
                }

                require(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F);
            }

            require(in.read() == -1);
        }

        byte[] raw;
        try (GZIPInputStream var35 = new GZIPInputStream(((net.minecraft.server.packs.resources.ResourceProvider)upload).open(GTLEnhancedcore.id("models/formed/quantum_syphon_matrix.field.gz")))) {
            raw = var35.readNBytes(16000001);
            require(raw.length <= 16000000);
        }

        ByteBuffer var36 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var40 = 0;

        for (JsonElement entry : j.getAsJsonObject("field").getAsJsonArray("arrays")) {
            JsonObject a = entry.getAsJsonObject();
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = a.get("triangles").getAsInt() * 3;
            require(mat >= 12 && nv > 0 && nv <= 250000 && ni > 0 && ni <= 700000);
            String group = a.get("group").getAsString();
            JsonArray morphs = a.getAsJsonArray("morphs");
            int channels = morphs.size();
            require(channels == (group.startsWith("Flux") ? 11 : 3));
            ShmMesh mesh = ShmMesh.syphon(nv, ni, upload, channels);
            ByteBuffer b = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
            int[] offset = new int[2 + channels];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);

            for (int i = 0; i < channels; i++) {
                offset[i + 2] = start(morphs.get(i).getAsJsonArray(), nv * 12, raw.length);
            }

            float[][] center = new float[1 + channels][3];
            this.centers.add(center);

            for (int k = 0; k < nv; k++) {
                for (int i = 0; i < offset.length; i++) {
                    int len = i == 1 ? 8 : 12;
                    int src = offset[i] + k * len;
                    b.put(raw, src, len);
                    if (i != 1) {
                        for (int a0 = 0; a0 < 3; a0++) {
                            center[i == 0 ? 0 : i - 1][a0] += var36.getFloat(src + a0 * 4) / nv;
                        }
                    }
                }

                if (channels == 3) {
                    b.putLong(0L).putLong(0L).putLong(0L);
                }
            }

            int at = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int k = 0; k < ni; k++) {
                int index = var36.getInt(at + 4 * k);
                require(index >= 0 && index < nv);
                b.putInt(index);
            }

            b.flip();
            int track = this.tracks.indexOf(a.get("group").getAsString());
            require(track >= 0);
            this.ranges.add(new Syphon1Mesh.Range(mesh, 10 + track, mat, 0, ni));
            var40 += ni;
        }

        require(var40 == 445122);
        this.optical = this.ranges.size() - this.centers.size();
        this.order = new int[this.centers.size()];
        this.eyeDepth = new float[this.order.length];
        this.weights = new float[this.tracks.size()][11];
    }

    private static int start(JsonArray a, int size, int length) throws IOException {
        int off = a.get(0).getAsInt();
        require(a.get(1).getAsInt() == size && off >= 0 && off <= length - size);
        return off;
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

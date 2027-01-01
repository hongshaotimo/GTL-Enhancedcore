// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Aep1Pose;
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
import java.util.zip.GZIPInputStream;

final class Aep1Mesh {
    static final String NAME = "atomic_energy_excitation_plant";
    static final String PATH = "models/formed/atomic_energy_excitation_plant";
    static final String[] MATERIALS = new String[]{
        "Copper",
        "Ink",
        "Armour",
        "Slate",
        "Machined",
        "Nickel",
        "Ceramic",
        "Gasket",
        "Signal",
        "Ocean",
        "Tread",
        "Titanium",
        "Anode",
        "Trim",
        "Marker",
        "Amber",
        "Corona",
        "Fuel",
        "Plasma",
        "Arc",
        "Quartz",
        "Mist"
    };
    static final List<String> SOLID = List.of("Housing", "Jacket0", "Jacket1", "Jacket2");
    static final List<String> TRACKS = List.of("Filaments", "Transfer", "Mantle", "Discharge", "Traces");
    static final int METALS = 13;
    static final int CHANNELS = 7;
    static final int QUARTZ = 20;
    static final int MIST = 21;
    private static final int MAX_RAW = 12000000;
    private static final int FRAMES = 433;
    final List<Aep1Mesh.Range> solids = new ArrayList<>();
    final List<Aep1Mesh.Range> field = new ArrayList<>();
    final List<Aep1Mesh.Film> mist = new ArrayList<>();
    final List<Aep1Mesh.Film> quartz = new ArrayList<>();
    final float[][][] keys = new float[TRACKS.size()][433][7];
    final float[][] weights = new float[TRACKS.size()][7];
    final float[][] colors = new float[MATERIALS.length][4];
    final float[] filmAlpha = new float[22];
    final float[] filmRough = new float[22];
    int[] quartzOrder;
    int[] mistOrder;
    float[] quartzDepth;
    float[] mistDepth;

    private static void require(boolean b, String where) throws IOException {
        if (!b) {
            throw new IOException("Invalid AEP-1 " + where);
        }
    }

    Aep1Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject meta;
        try (InputStreamReader rd = new InputStreamReader(
                upload.open(GTLEnhancedcore.id("models/formed/atomic_energy_excitation_plant.timeline.json")), StandardCharsets.UTF_8
            )) {
            meta = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require("AEP-1".equals(meta.get("version").getAsString()) && meta.get("fps").getAsInt() == 24, "timeline");

        for (int i = 0; i < MATERIALS.length; i++) {
            String material = MATERIALS[i];
            require(meta.getAsJsonArray("materialIndex").get(i).getAsString().equals(material), "material index");
            if (i >= 13) {
                JsonArray c = meta.getAsJsonObject(i >= 20 ? "film" : "emissive").getAsJsonArray(material);

                for (int k = 0; k < 3; k++) {
                    this.colors[i][k] = c.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.colors[i][3] = c.get(i >= 20 ? 3 : 1).getAsFloat();
                if (i >= 20) {
                    this.filmAlpha[i] = c.get(1).getAsFloat();
                    this.filmRough[i] = c.get(2).getAsFloat();
                }
            }
        }

        JsonObject sh = meta.getAsJsonObject("shmRanges");

        try (DataInputStream in = new DataInputStream(
                PackedShm.open(upload.open(GTLEnhancedcore.id("models/formed/atomic_energy_excitation_plant.bin.gz")))
            )) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 4 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 3, "SHM header");
            int total = 0;

            for (int g = 0; g < 4; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cur = 0;

                for (JsonElement e : sh.getAsJsonArray(SOLID.get(g))) {
                    JsonArray a = e.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(
                        mat >= 0 && (mat <= 15 || mat == 20) && first == cur && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cur, "SHM range"
                    );
                    if (mat != 20) {
                        this.solids.add(new Aep1Mesh.Range(mesh, g, mat, first, count));
                    } else {
                        require(g == 0 && count == 1728, "window pane topology");
                        ByteBuffer bytes = mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                        int ix = bytes.limit() - mesh.indexCount() * 4;

                        for (int pane = 0; pane < 48; pane++) {
                            int from = first + pane * 36;
                            float[][] center = new float[1][3];

                            for (int j = 0; j < 36; j++) {
                                int v = bytes.getInt(ix + 4 * (from + j)) * 28;

                                for (int k = 0; k < 3; k++) {
                                    center[0][k] = center[0][k] + bytes.getFloat(v + k * 4) / 36.0F;
                                }
                            }

                            this.quartz.add(new Aep1Mesh.Film(mesh, from, 36, center));
                        }
                    }

                    cur += count;
                }

                require(cur == mesh.indexCount(), "SHM range length");
                total += cur;
            }

            require(total == 559296, "SHM triangle count");

            for (int g = 1; g <= 3; g++) {
                JsonObject spec = meta.getAsJsonObject("tracks").getAsJsonObject(SOLID.get(g));
                JsonArray ys = spec.getAsJsonArray("offsetX");
                require(ys.size() == 433 && spec.get("parent").getAsInt() == -1, "SHM authored offsets");
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 433,
                    "SHM move header"
                );

                for (int t = 0; t < 433; t++) {
                    float actual = in.readFloat();
                    require(
                        in.readFloat() == 0.0F
                            && in.readFloat() == 0.0F
                            && Math.abs(actual - Aep1Pose.authoredOffsetX(g, t)) < 1.0E-5F
                            && Math.abs(actual - ys.get(t).getAsFloat()) < 1.0E-5F,
                        "SHM move key"
                    );
                }

                require(in.readUnsignedShort() == 433, "SHM rotation count");

                for (int t = 0; t < 433; t++) {
                    require(in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 1.0F, "SHM fixed rotation");
                }

                require(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F, "SHM fixed scale");
            }

            require(in.read() == -1, "SHM trailing bytes");
        }

        JsonObject fieldMeta = meta.getAsJsonObject("field");
        JsonObject authored = fieldMeta.getAsJsonObject("tracks");
        require(authored.size() == TRACKS.size(), "field tracks");

        for (int g = 0; g < TRACKS.size(); g++) {
            JsonObject track = authored.getAsJsonObject(TRACKS.get(g));
            JsonArray frames = track.getAsJsonArray("keys");
            JsonArray channels = track.getAsJsonArray("channels");
            int count = 7;
            require(channels.size() == count && frames.size() == 433, "field track dimensions");

            for (int j = 0; j < count; j++) {
                String label = List.of("Load", "C1", "S1", "C2", "S2", "C3", "S3").get(j);
                require(label.equals(channels.get(j).getAsString()), "field channel mapping");
            }

            for (int f = 0; f < 433; f++) {
                for (int j = 0; j < count; j++) {
                    float v = frames.get(f).getAsJsonArray().get(j).getAsFloat();
                    require(Float.isFinite(v) && v >= -1.0E-6F && v <= 1.00001F, "field curve");
                    this.keys[g][f][j] = v;
                }
            }
        }

        byte[] raw;
        try (GZIPInputStream in = new GZIPInputStream(upload.open(GTLEnhancedcore.id("models/formed/atomic_energy_excitation_plant.field.gz")))) {
            raw = in.readNBytes(12000001);
            require(raw.length <= 12000000, "field size");
        }

        ByteBuffer var51 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var54 = 0;

        for (JsonElement e : fieldMeta.getAsJsonArray("arrays")) {
            JsonObject a = e.getAsJsonObject();
            int g = TRACKS.indexOf(a.get("group").getAsString());
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = Math.multiplyExact(a.get("triangles").getAsInt(), 3);
            require(g >= 0 && mat >= 13 && nv > 0 && nv <= 100000 && ni > 0 && ni <= 300000, "field stream");
            int channels = 7;
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() == channels, "field streams' delta count");
            int[] offset = new int[channels + 2];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);

            for (int ix = 0; ix < channels; ix++) {
                offset[ix + 2] = start(morphs.get(ix).getAsJsonArray(), nv * 12, raw.length);
            }

            ShmMesh mesh = ShmMesh.aep(nv, ni, upload);
            ByteBuffer buffer = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);

            for (int k = 0; k < nv; k++) {
                if ((k & 4095) == 0) {
                    upload.check();
                }

                for (int ix = 0; ix < offset.length; ix++) {
                    int len = ix == 1 ? 8 : 12;
                    buffer.put(raw, offset[ix] + k * len, len);
                }
            }

            int indices = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int ix = 0; ix < ni; ix++) {
                int index = var51.getInt(indices + ix * 4);
                require(index >= 0 && index < nv, "field index");
                buffer.putInt(index);
            }

            buffer.flip();
            var54 += ni;
            if (mat != 21) {
                require(mat != 20, "field material");
                this.field.add(new Aep1Mesh.Range(mesh, g, mat, 0, ni));
            } else {
                require(nv == 2980 && ni == 17760, "mist cross sections");

                for (int seg = 0; seg < 8; seg++) {
                    int first = 148 * seg / 8;
                    int last = 148 * (seg + 1) / 8;
                    int lo = first * 20;
                    int hi = (last + 1) * 20;
                    float[][] center = new float[8][3];

                    for (int k = lo; k < hi; k++) {
                        for (int ix = 0; ix < center.length; ix++) {
                            int at = offset[ix == 0 ? 0 : ix + 1] + 12 * k;

                            for (int axis = 0; axis < 3; axis++) {
                                center[ix][axis] = center[ix][axis] + var51.getFloat(at + 4 * axis) / (hi - lo);
                            }
                        }
                    }

                    this.mist.add(new Aep1Mesh.Film(mesh, first * 120, (last - first) * 120, center));
                }
            }
        }

        require(var54 == 160872 && this.field.size() == 9 && this.quartz.size() == 48 && this.mist.size() == 8, "fully covered field and window");
        this.quartzOrder = new int[this.quartz.size()];
        this.quartzDepth = new float[this.quartz.size()];
        this.mistOrder = new int[this.mist.size()];
        this.mistDepth = new float[this.mist.size()];
    }

    private static int start(JsonArray v, int expected, int max) throws IOException {
        int at = v.get(0).getAsInt();
        require(v.get(1).getAsInt() == expected && at >= 0 && at <= max - expected, "field offset");
        return at;
    }

    record Film(ShmMesh mesh, int first, int count, float[][] center) {
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}

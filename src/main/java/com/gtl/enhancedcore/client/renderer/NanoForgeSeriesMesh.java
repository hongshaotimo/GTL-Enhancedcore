// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Nfs1Motion;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map.Entry;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;

final class NanoForgeSeriesMesh {
    static final String NAME = "nano_forge_series";
    static final String ATLAS = "textures/formed/nano_forge_series.png";
    static final String[] METALS = new String[]{"Steel", "Nickel", "Pearl", "Slate", "Oxide", "Invar", "Graphite", "Seal", "Brass", "Copper", "Enamel", "Gun"};
    static final int[] KEYS = new int[]{0, 12, 35, 57, 72, 84, 100, 116, 130, 145, 161, 178, 190, 208, 224, 232};
    private static final String[] META = new String[]{
        "9050455649a321c9fb8584a892effce96a65e8f0c3040c25933ff17fa68e3a09",
        "fdb0696d0a9fd67d3dcf19531ae5d9ab8d7930ee4e1ef28ee00f862e5057fcd5",
        "aa753557ddf195479f05ce990d4376c66e58f4cd856dd4b27d0fa36dd1894309",
        "63453bf131babc7caf86a852bb51ba7b00c7acb233962c382ea3d5e994c7943f"
    };
    final int[][] lamps;
    private static final String[][] HASH = new String[][]{
        {
                "b4f2cd58af1bcf1ab217e14732f8609601e8a980144673d42a3a9d99bb5074f8",
                "a2336ad1588afb5b3296ca6a57ac6ff24a3623435dc107adb29837bcbdb06ab8",
                "9172631d8b2f142523a864507b219656abc0d29beacde176ef2163cf4279dccd"
        },
        {
                "e61e58b97818c80bb03bb696e1a99a53144be2ecfe021835e688769735070974",
                "36c60e1f9f7a6957aade030aecf00b5ffb69e9c52515b3b3bc59307258f29874",
                "bf09f41aa550fa1045ccf85c71d5cd2a5f1eb900104bdc1c59b907c2189a6c8d"
        },
        {
                "e4491c8a2c81d1e4999ef38990c9409499edf39045a5f4a62fa9909fb30a53ca",
                "ecc20da4c649fde6992c60c9b63b1ce93d678899e277fffcc0f3f9271624e4cb",
                "a98e15b1a8133a27a50b56a61cb178c552f1bb16a6b2f782c58101cb2ab74f30"
        },
        {
                "cc7825af6fb2a4f120a3cbfa4dd769abf64869e8c4be8439954fe1ef2c850fe2",
                "bacf9d3281b08d01f96cd62119d7dd66e314e22847d32030725574689f2f2ad9",
                "d665f3c52047022d9386cd904fd5fc85659ffa096ebb1fdd894649fffe65087b"
        }
    };
    private static final int[][] SIZE = new int[][]{
        {259288, 580415, 214420, 689344}, {418595, 758351, 299538, 1198624}, {927081, 1899484, 727349, 2577312}, {1009891, 3812905, 904396, 3007200}
    };
    final ArrayList<NanoForgeSeriesMesh.Solid> solids = new ArrayList<>();
    final ArrayList<NanoForgeSeriesMesh.Field> fields = new ArrayList<>();
    final float[][] colors = new float[24][4];
    final int[] groupIndex;
    final Matrix4f[] pose;

    private static void check(boolean var0, String var1) throws IOException {
        if (!var0) {
            throw new IOException("NFS-1 " + var1);
        }
    }

    private static byte[] bytes(MachineUpload<?> var0, String var1, int var2, int var3) throws IOException {
        int var4 = SIZE[var3 - 1][var2];

        try {
            byte[] var7;
            try (InputStream var5 = var0.open(GTLEnhancedcore.id("models/formed/" + var1 + new String[]{".timeline.json", ".bin.gz", ".field.gz"}[var2]))) {
                byte[] var6 = var5.readNBytes(var4 + 1);
                check(
                    var6.length == var4 && HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(var6)).equals(HASH[var3 - 1][var2]),
                    "asset signature " + var1
                );
                var7 = var6;
            }

            return var7;
        } catch (NoSuchAlgorithmException var10) {
            throw new IOException(var10);
        }
    }

    private static int addr(JsonArray var0, int var1, ByteBuffer var2) throws IOException {
        int var3 = var0.get(0).getAsInt();
        check(var3 >= 0 && var3 % 4 == 0 && var1 == var0.get(1).getAsInt() && var3 <= var2.limit() - var1, "field range");
        return var3;
    }

    NanoForgeSeriesMesh(MachineUpload<?> var1, int var2) throws IOException {
        String var3 = "nano_forge_series_" + var2;
        JsonObject var4 = JsonParser.parseString(new String(bytes(var1, var3, 0, var2), StandardCharsets.UTF_8)).getAsJsonObject();
        check(var4.get("tier").getAsInt() == var2 && var4.get("version").getAsString().equals("NFS-1") && var4.get("paidTicks").getAsInt() == 116, "revision");
        JsonArray var5 = var4.getAsJsonArray("materialIndex");
        HashMap var6 = new HashMap();

        for (int var7 = 0; var7 < var5.size(); var7++) {
            var6.put(var5.get(var7).getAsString(), var7);
        }

        for (Entry var8 : var4.getAsJsonObject("emissive").entrySet()) {
            JsonArray var9 = ((JsonElement)var8.getValue()).getAsJsonArray();
            JsonArray var10 = var9.get(0).getAsJsonArray();
            int var11 = (Integer)var6.get(var8.getKey());

            for (int var12 = 0; var12 < 3; var12++) {
                this.colors[var11][var12] = var10.get(var12).getAsFloat();
            }

            this.colors[var11][3] = var9.get(1).getAsFloat();
        }

        JsonObject var38 = var4.getAsJsonObject("shmRanges");
        String[] var39 = var38.keySet().toArray(String[]::new);

        try (InputStream var40 = var1.open(GTLEnhancedcore.id("formed_metadata/" + var3 + ".json"))) {
            byte[] var43 = var40.readNBytes(262145);
            check(
                var43.length < 262145 && HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(var43)).equals(META[var2 - 1]), "zone signature"
            );
            JsonObject var47 = JsonParser.parseString(new String(var43, StandardCharsets.UTF_8)).getAsJsonObject();
            check(var47.get("stage").getAsInt() == var2 && var47.get("revision").getAsString().equals("NFS-1"), "zone tier");
            JsonArray var51 = var47.getAsJsonArray("zones");
            check(var39.length == var51.size(), "partitions");
            this.lamps = new int[var39.length][3];

            for (int var13 = 0; var13 < var39.length; var13++) {
                JsonObject var14 = var51.get(var13).getAsJsonObject();
                check(var39[var13].equals(var14.get("name").getAsString()), "zone identity");

                for (int var15 = 0; var15 < 3; var15++) {
                    this.lamps[var13][var15] = var14.getAsJsonArray("lighting").get(var15).getAsInt();
                }
            }
        } catch (NoSuchAlgorithmException var36) {
            throw new IOException(var36);
        }

        this.groupIndex = new int[var39.length];
        this.pose = new Matrix4f[var39.length];

        try (DataInputStream var41 = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes(var1, var3, 1, var2)))))) {
            check(
                var41.readInt() == 1397247281
                    && var41.readUnsignedShort() == var39.length
                    && var41.readUnsignedShort() == 1
                    && var41.readUnsignedShort() == var39.length - 1,
                "SHM header"
            );

            for (int var44 = 0; var44 < var39.length; var44++) {
                this.pose[var44] = new Matrix4f();
                this.groupIndex[var44] = Nfs1Motion.index(var39[var44]);
                check(this.groupIndex[var44] >= 0, "group");
                ShmMesh var48 = ShmMesh.read(var41, var1);
                int var52 = 0;

                for (JsonElement var57 : var38.getAsJsonArray(var39[var44])) {
                    JsonArray var59 = var57.getAsJsonArray();
                    int var16 = var59.get(1).getAsInt();
                    int var17 = var59.get(2).getAsInt();
                    check(var16 == var52 && var17 > 0 && var17 % 3 == 0 && var16 <= var48.indexCount() - var17, "mesh partition");
                    var52 += var17;
                    this.solids.add(new NanoForgeSeriesMesh.Solid(var48, var44, (Integer)var6.get(var59.get(0).getAsString()), var16, var17));
                }

                check(var52 == var48.indexCount(), "unassigned face");
            }

            for (int var45 = 1; var45 < var39.length; var45++) {
                check(
                    var41.readShort() == -1 && var41.readShort() == var45 && var41.readUnsignedByte() == 0 && var41.readUnsignedByte() == var45 - 1,
                    "track binding"
                );

                for (int var49 = 0; var49 < 3; var49++) {
                    int var53 = var41.readUnsignedShort();
                    check(var53 == (var49 == 2 ? 1 : 233), "track count");
                    var41.skipNBytes((long)var53 * (var49 == 1 ? 4 : 3) * 4L);
                }
            }

            check(var41.read() == -1, "SHM trailing");
        }

        JsonObject var42 = var4.getAsJsonObject("field");

        try (GZIPInputStream var46 = new GZIPInputStream(new ByteArrayInputStream(bytes(var1, var3, 2, var2)))) {
            byte[] var50 = var46.readNBytes(SIZE[var2 - 1][3] + 1);
            check(var50.length == SIZE[var2 - 1][3], "field length");
            ByteBuffer var54 = ByteBuffer.wrap(var50).order(ByteOrder.LITTLE_ENDIAN);

            for (JsonElement var58 : var42.getAsJsonArray("arrays")) {
                JsonObject var60 = var58.getAsJsonObject();
                int var61 = (Integer)var6.get(var60.get("material").getAsString());
                int var62 = var60.get("vertices").getAsInt();
                int var18 = var60.get("triangles").getAsInt();
                check(var62 > 0 && var62 <= 65536 && var18 > 0 && var18 <= 65536, "field mesh");
                int var19 = addr(var60.getAsJsonArray("position3"), var62 * 12, var54);
                int var20 = addr(var60.getAsJsonArray("uv2"), var62 * 8, var54);
                int var21 = addr(var60.getAsJsonArray("indices"), var18 * 12, var54);
                JsonArray var22 = var60.getAsJsonArray("morphs");
                check(var22.size() == 16, "morph keys");

                for (int var23 = 0; var23 < 3; var23++) {
                    int[] var24 = new int[6];

                    for (int var25 = 0; var25 < 6; var25++) {
                        var24[var25] = addr(var22.get(var23 * 5 + var25).getAsJsonArray(), var62 * 12, var54);
                    }

                    ShmMesh var63 = ShmMesh.aep(var62, var18 * 3, var1);
                    ByteBuffer var26 = var63.riftBytes();

                    for (int var27 = 0; var27 < var62; var27++) {
                        for (int var28 = 0; var28 < 3; var28++) {
                            var26.putFloat(var54.getFloat(var19 + 12 * var27 + 4 * var28));
                        }

                        for (int var65 = 0; var65 < 2; var65++) {
                            var26.putFloat(var54.getFloat(var20 + 8 * var27 + 4 * var65));
                        }

                        for (int var66 = 0; var66 < 6; var66++) {
                            for (int var29 = 0; var29 < 3; var29++) {
                                var26.putFloat(var54.getFloat(var24[var66] + 12 * var27 + 4 * var29));
                            }
                        }

                        var26.putFloat(0.0F).putFloat(1.0F).putFloat(0.0F);
                    }

                    for (int var64 = 0; var64 < var18 * 3; var64++) {
                        int var67 = var54.getInt(var21 + 4 * var64);
                        check(var67 >= 0 && var67 < var62, "index");
                        var26.putInt(var67);
                    }

                    var26.flip();
                    this.fields.add(new NanoForgeSeriesMesh.Field(var63, 0, var61, var23));
                }
            }
        }
    }

    record Field(ShmMesh mesh, int group, int mat, int segment) {
    }

    record Solid(ShmMesh mesh, int group, int mat, int first, int count) {
    }
}

package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.structure.NanoForgeSeriesPattern;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import net.minecraft.core.BlockPos;

/** Worker-owned immutable NFS-H1 assemblies. Corrupt or mixed revision files leave native blocks intact. */
final class NanoForgeSeriesMesh {
    static final String NAME = "nano_forge_series";
    static final String ATLAS = "textures/formed/" + NAME + ".png";
    private static final String[] METADATA_HASH = { "0756bfba2e63f6d2c942821f2d5bc5d15dc9d734e49ef36193377c2d867494b8", "b64ea1d887408112997c09e64cad1369c02ce400c01a7d878cf285b669f7c978", "754fc3e9364419f8f2cd524facd9c3b327b473cf2ea116c27e1be14c79c62da4", "3dfd91fcfb27bb29f1d1c2ab92f52e1656d4f6760cabfa0ea87ac36901fdcc67" };
    private static final int[] DECODED_BYTES = { 2292938, 5202826, 9967402, 22726330 };
    private static final String[] DECODED_HASH = {
            "12c9f0bb10814e3575467124a89c4b35a2650ed647f41e83ee96d53bdd711dc5",
            "2d9a74efea8f9fae7dc73cf3ac600009f92cfc258b45ae382c0385d124e71681",
            "d13f30377eeab12686f7e72b0b7794c2755b8cf3ed71fd296e90deff23cf1449",
            "468b92d044a48c68ccef3e9cc2a986c6af4be8c5ce85fe05dcc663740f8fbd13"
    };
    record Zone(ShmMesh mesh, BlockPos[] air, BlockPos[] lamps) {}
    final Zone[] zones;

    NanoForgeSeriesMesh(MachineUpload<?> upload,int tier) throws IOException {
        if (tier < 1 || tier > 4) throw new IOException("Invalid NFS tier");
        String stem=NAME+"_"+tier;
        var meta=JsonParser.parseString(new String(signed(upload,"formed_metadata/"+stem+".json",
                METADATA_HASH[tier-1],2_000_000),StandardCharsets.UTF_8)).getAsJsonObject();
        var hub=meta.getAsJsonArray("native_anchor");
        if (!"NFS-H1".equals(meta.get("revision").getAsString())
                || !NanoForgeSeriesMachine.ID.toString().equals(meta.get("machine").getAsString())
                || tier != meta.get("stage").getAsInt() || hub.size()!=3
                || hub.get(0).getAsInt()!=NanoForgeSeriesPattern.X || hub.get(1).getAsInt()!=NanoForgeSeriesPattern.Y
                || hub.get(2).getAsInt()!=NanoForgeSeriesPattern.Z) throw new IOException("Invalid NFS-H1 metadata");
        var records=meta.getAsJsonArray("zones");
        if (records.size()<1 || records.size()>12) throw new IOException("Unreasonable NFS zone count");
        byte[] mesh;
        try (var raw=upload.open(GTLEnhancedcore.id("models/formed/"+stem+".bin.gz"))) {
            mesh=DirectSeriesMeshIntegrity.read(raw,12_000_000,DECODED_BYTES[tier-1],DECODED_HASH[tier-1]);
        }
        zones=new Zone[records.size()];
        try (var in=PackedShm.open(new ByteArrayInputStream(mesh))) {
            if (in.readInt()!=0x53484d31 || in.readUnsignedShort()!=zones.length
                    || in.readUnsignedShort()!=1 || in.readUnsignedShort()!=0) throw new IOException("Invalid NFS SHM1");
            for (int i=0;i<zones.length;i++) {
                var z=records.get(i).getAsJsonObject();
                var m=ShmMesh.read(in,upload);
                if (m.indexCount()!=z.get("indices").getAsInt()) throw new IOException("Unexpected NFS zone size");
                var air=coords(z.getAsJsonArray("clearance"),2300);
                var lamps=coords(z.getAsJsonArray("lighting"),9);
                if (!java.util.List.of(air).containsAll(java.util.List.of(lamps)))
                    throw new IOException("NFS light sample outside proven clear zone");
                zones[i]=new Zone(m,air,lamps);
            }
            if (in.read()!=-1) throw new IOException("Trailing NFS model bytes");
        }
    }

    private static BlockPos[] coords(JsonArray a,int max) throws IOException {
        if (a.size() < 1 || a.size() > max) throw new IOException("Invalid NFS clearance count");
        var out=new BlockPos[a.size()];var seen=new HashSet<BlockPos>();
        for (int j=0;j<out.length;j++) {
            var q=a.get(j).getAsJsonArray();
            if (q.size()!=3) throw new IOException("Invalid NFS clearance address");
            int x=q.get(0).getAsInt(), y=q.get(1).getAsInt(), z=q.get(2).getAsInt();
            var p=new BlockPos(x,y,z);
            if (x < -49 || x > 50 || y < -80 || y > 76 || z < -27 || z > 73 || !seen.add(p))
                throw new IOException("NFS signed clearance coordinate outside the reviewed shell");
            out[j]=p;
        }
        return out;
    }

    private static byte[] signed(MachineUpload<?> upload,String path,String hash,int limit) throws IOException {
        try (var in=upload.open(GTLEnhancedcore.id(path))) {
            var bytes=in.readNBytes(limit+1);
            if (bytes.length<=limit && hash.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))
                return bytes;
        } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        throw new IOException("NFS verified asset unavailable: "+path);
    }
}

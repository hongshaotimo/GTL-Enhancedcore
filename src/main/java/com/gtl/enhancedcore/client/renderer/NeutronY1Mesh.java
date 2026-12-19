package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.NeutronY1VisualState;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import com.google.gson.JsonParser;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/**
 * SHM1 mesh adapter only. The owning renderer must bind the provided shader, texture,
 * world lights, controller-centred placement, model-view/projection matrices and depth state.
 * The existing MachineUpload owns allocation, cancellation, reload and release.
 */
final class NeutronY1Mesh {
    static final String NAME = "neutron_activator_y1";
    static final String PATH = "models/formed/" + NAME + ".bin.gz";
    static final String TEXTURE = "textures/formed/" + NAME + ".png";
    private final ShmMesh[] parts = new ShmMesh[6];
    private final Matrix4f matrix = new Matrix4f();

    NeutronY1Mesh(MachineUpload<?> assets) throws IOException {
        try (var reader = new InputStreamReader(assets.open(GTLEnhancedcore.id(
                "models/formed/" + NAME + ".timeline.json")), StandardCharsets.UTF_8)) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject();
            var base = meta.getAsJsonObject("base");
            if (!"NVA-Y1.1".equals(meta.get("schema").getAsString()) || base.get("H").getAsInt() != 4
                    || base.get("samples").getAsInt() != 101 || meta.get("unique_triangles").getAsInt() != 17_360)
                throw new IOException("Invalid NVA-Y1.1 timeline");
        }
        try (var in = PackedShm.open(assets.open(GTLEnhancedcore.id(PATH)))) {
            if (in.readInt()!=0x53484d31 || in.readUnsignedShort()!=6 || in.readUnsignedShort()!=1
                    || in.readUnsignedShort()!=5) throw new IOException("Invalid NVA-Y1 SHM1");
            int total=0;
            for (int i=0; i<parts.length; ++i) {
                parts[i]=ShmMesh.read(in, assets);
                total+=parts[i].indexCount()/3;
            }
            if (total!=17360) throw new IOException("Unexpected NVA-Y1 triangles");
            for (int i=1; i<parts.length; ++i) {
                int mode = i==5 ? 1 : 0;
                if (in.readShort()!=-1 || in.readShort()!=i || in.readUnsignedByte()!=mode
                        || in.readUnsignedByte()!=mode) throw new IOException("Invalid NVA-Y1 joint " + i);
                // H4 reference samples are in the stream for interchange. Analytic evaluation below
                // is height-aware and avoids resampling / allocating during render.
                track(in,3); track(in,4); track(in,3);
            }
            if (in.read()!=-1) throw new IOException("Trailing NVA-Y1 data");
        }
    }

    private static void track(DataInputStream in, int components) throws IOException {
        int count = in.readUnsignedShort();
        if (count!=1 && count!=101) throw new IOException("Unexpected NVA-Y1 track length");
        for (int i=0; i<count*components; ++i)
            if (!Float.isFinite(in.readFloat())) throw new IOException("Invalid NVA-Y1 key");
    }

    /** matrixUniform = glGetUniformLocation(shader.getId(), "Parts[0]"), queried after reload. */
    void draw(ShaderInstance shader, int matrixUniform, NeutronY1VisualState state,
              float partialTick, float emissionGain, boolean effects) {
        int h=state.height();
        if (h<4 || h>200 || matrixUniform<0) return;
        float phase=effects ? state.phase(partialTick) : 0f;
        float work=effects ? state.work() : 0f;
        float gain=effects && Float.isFinite(emissionGain) ? Math.max(0f,emissionGain) : 0f;
        shader.safeGetUniform("Nva").set(state.energy(),state.charge(),work,phase);
        shader.safeGetUniform("ColumnHeight").set((float)h);
        shader.safeGetUniform("EmissionGain").set(gain);
        shader.apply();
        double v=.5-.5*Math.cos(Math.PI*2*phase);
        double guide=(h-.8)/3.2, field=(h-1.036)/2.964;
        try (var stack=MemoryStack.stackPush()) {
            var values=stack.mallocFloat(16);
            for (int i=0; i<parts.length; ++i) {
                if (i==5 && (work<=.0001f || gain<=0f)) continue;
                double dy=switch(i) {
                    case 1 -> h-4.;
                    case 2 -> 1.9*(1.-guide);
                    case 3 -> -.52+v*(h-2.96);
                    case 4 -> -.52+(1.-v)*(h-2.96);
                    case 5 -> 2.018*(1.-field);
                    default -> 0.;
                };
                double sy=i==2 ? guide : (i==5 ? field : 1.);
                matrix.translation(0f,(float)dy,0f).scale(1f,(float)sy,1f);
                GL20.glUniformMatrix4fv(matrixUniform,false,matrix.get(values));
                parts[i].draw(1);
            }
        }
    }
}


package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.mojang.blaze3d.platform.GlStateManager;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** CT-1 SHM1 clips. Indexed geometry and tracks are shared by every placement. */
final class CausalityModel {
    private static final String ROOT = "/assets/gtl_enhancedcore/models/formed/causality_terminal";
    static final CausalityModel INSTANCE = new CausalityModel();
    private final int period;
    private final float framesPerTick, cutoff;
    private final Clip base;
    private final Result failure, success;
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f clipSpace = new Matrix4f(), identity = new Matrix4f();
    private final Vector3f translation = new Vector3f(), scale = new Vector3f(), min = new Vector3f(), max = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), next = new Quaternionf();
    private final float[] glMatrix = new float[16];

    private record Clip(Mesh[] meshes, int fixed, Node[] nodes) {}
    private record Node(int parent, int mesh, int mode, int tag, float[] t, float[] r, float[] s, Matrix4f world) {}
    private record Result(Clip clip, int ticks, float[] scales, Vector3f pivot) {}

    private record Mesh(int vao, int indices, Vector3f min, Vector3f max) {
        void draw() {
            GlStateManager._glBindVertexArray(vao);
            GL11.glDrawElements(GL11.GL_TRIANGLES,indices,GL11.GL_UNSIGNED_INT,0L);
        }
    }

    private CausalityModel() {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(ROOT+".timeline.json"), StandardCharsets.UTF_8)) {
            var timeline = JsonParser.parseReader(reader).getAsJsonObject();
            var settings = timeline.getAsJsonObject("base");
            period = settings.get("samples").getAsInt()-1;
            framesPerTick = settings.get("fps").getAsFloat()/timeline.get("ticks_per_second").getAsInt();
            cutoff = timeline.get("scale_cutoff").getAsFloat();
            base = load("",period+1);
            var results = timeline.getAsJsonObject("result");
            failure = loadResult(results,"failure");
            success = loadResult(results,"success");
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private Result loadResult(JsonObject results,String name) throws IOException {
        var section = results.getAsJsonObject(name);
        var values = section.getAsJsonArray("base_scales");
        float[] scales = new float[values.size()];
        for (int i=0;i<scales.length;i++) scales[i]=values.get(i).getAsFloat();
        var p = section.getAsJsonArray("pivot");
        return new Result(load("_"+name,scales.length),section.get("ticks").getAsInt(),scales,
                new Vector3f(p.get(0).getAsFloat(),p.get(1).getAsFloat(),p.get(2).getAsFloat()));
    }

    private Clip load(String suffix,int samples) throws IOException {
        try (var resource = getClass().getResourceAsStream(ROOT+suffix+".bin.gz");
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resource)))) {
            if (in.readInt()!=0x53484d31) throw new IOException("Invalid CT-1 model: "+suffix);
            var meshes = new Mesh[in.readUnsignedShort()];
            int fixed = in.readUnsignedShort();
            var nodes = new Node[in.readUnsignedShort()];
            for (int i=0;i<meshes.length;i++) {
                int vertices=in.readInt(), indices=in.readInt();
                var lo=new Vector3f(in.readFloat(),in.readFloat(),in.readFloat());
                var hi=new Vector3f(in.readFloat(),in.readFloat(),in.readFloat());
                int vao=GlStateManager._glGenVertexArrays();
                GlStateManager._glBindVertexArray(vao);
                upload(in,GL15.GL_ARRAY_BUFFER,vertices*28);
                upload(in,GL15.GL_ELEMENT_ARRAY_BUFFER,indices*4);
                GL20.glVertexAttribPointer(0,3,GL11.GL_FLOAT,false,28,0L);
                GL20.glVertexAttribPointer(1,2,GL11.GL_FLOAT,false,28,12L);
                GL20.glVertexAttribPointer(2,4,GL11.GL_UNSIGNED_BYTE,true,28,20L);
                GL20.glVertexAttribPointer(3,3,GL11.GL_BYTE,true,28,24L);
                for (int attrib=0;attrib<4;attrib++) GL20.glEnableVertexAttribArray(attrib);
                meshes[i]=new Mesh(vao,indices,lo,hi);
            }
            for (int i=0;i<nodes.length;i++) {
                nodes[i]=new Node(in.readShort(),in.readShort(),in.readUnsignedByte(),in.readUnsignedByte(),
                        track(in,3,samples),track(in,4,samples),track(in,3,samples),new Matrix4f());
            }
            return new Clip(meshes,fixed,nodes);
        }
    }

    private static void upload(DataInputStream in,int target,int size) throws IOException {
        var bytes = MemoryUtil.memAlloc(size);
        try {
            bytes.put(in.readNBytes(size)).flip();
            if (bytes.remaining()!=size) throw new IOException("Truncated CT-1 mesh");
            GlStateManager._glBindBuffer(target,GL15.glGenBuffers());
            GL15.glBufferData(target,bytes,GL15.GL_STATIC_DRAW);
        } finally { MemoryUtil.memFree(bytes); }
    }

    private static float[] track(DataInputStream in,int width,int samples) throws IOException {
        int keys=in.readUnsignedShort();
        if (keys!=1 && keys!=samples) throw new IOException("Invalid CT-1 track length "+keys);
        var values=new float[keys*width];
        for (int i=0;i<values.length;i++) values[i]=in.readFloat();
        return values;
    }

    void draw(Matrix4f view,Matrix4f projection,int uniform,long time,float partial,long start,byte kind,long verdictTick) {
        frustum.set(clipSpace.set(projection).mul(view));
        matrix(uniform,identity);
        for (int i=0;i<base.fixed;i++) {
            var mesh=base.meshes[i];
            if (frustum.testAab(mesh.min,mesh.max)) mesh.draw();
        }
        Result result = kind==CausalityTerminalMachine.REJECTED ? failure : kind==CausalityTerminalMachine.ESTABLISHED ? success : null;
        long age=time-verdictTick;
        if (result!=null && (age<0 || age>=result.ticks)) result=null;
        // Use integer tick wrapping before conversion to float, including on long-lived worlds.
        long at=start>=0 ? Math.max(0,time-start) : time;
        float baseFrame=((Math.floorMod(at,Math.round(period/framesPerTick))+partial)*framesPerTick)%period;
        float resultFrame=result==null ? 0 : oneShotFrame(age,partial,framesPerTick,result.scales.length-1);
        drawNodes(base,baseFrame,uniform,result==null && start>=0 ? 1 : 0,result,resultFrame);
        if (result!=null) drawNodes(result.clip,resultFrame,uniform,kind==CausalityTerminalMachine.REJECTED ? 3 : 4,null,0);
    }

    // The last key is the interpolation target, not a valid first key. The float
    // sum can round up to it even when partial is strictly less than 1.
    static float oneShotFrame(long age,float partial,float fpsPerTick,int lastKey) {
        return Math.max(0,Math.min(Math.nextDown((float)lastKey),(age+partial)*fpsPerTick));
    }

    private void drawNodes(Clip part,float frame,int uniform,int visibleMode,Result result,float resultFrame) {
        int key=(int)frame;
        float t=frame-key;
        for (var node:part.nodes) {
            var world=node.world.set(node.parent<0 ? identity : part.nodes[node.parent].world);
            if (result!=null && node.tag!=0) {
                int f=(int)resultFrame;
                float s=mix(result.scales[f],result.scales[f+1],resultFrame-f);
                world.translate(result.pivot).scale(s).translate(-result.pivot.x,-result.pivot.y,-result.pivot.z);
            } else {
                vec(node.t,key,t,translation);
                vec(node.s,key,t,scale);
                int q=node.r.length==4 ? 0 : key*4;
                rotation.set(node.r[q],node.r[q+1],node.r[q+2],node.r[q+3]);
                if (node.r.length>4) rotation.slerp(next.set(node.r[q+4],node.r[q+5],node.r[q+6],node.r[q+7]),t);
                world.translate(translation).rotate(rotation).scale(scale);
            }
            if (node.mesh<0 || (node.mode!=0 && node.mode!=visibleMode)) continue;
            // Tiny/zero scale keys are intentional visibility gates, not invertible normal transforms.
            world.getScale(scale);
            if (Math.min(scale.x,Math.min(scale.y,scale.z))<cutoff) continue;
            var mesh=part.meshes[node.mesh];
            world.transformAab(mesh.min,mesh.max,min,max);
            if (!frustum.testAab(min,max)) continue;
            matrix(uniform,world);
            mesh.draw();
        }
    }

    private void matrix(int uniform,Matrix4f matrix) {
        GL20.glUniformMatrix4fv(uniform,false,matrix.get(glMatrix));
    }

    private static float mix(float a,float b,float t) { return a+(b-a)*t; }

    private static void vec(float[] values,int key,float t,Vector3f out) {
        if (values.length==3) out.set(values[0],values[1],values[2]);
        else {
            int i=key*3;
            out.set(mix(values[i],values[i+3],t),mix(values[i+1],values[i+4],t),mix(values[i+2],values[i+5],t));
        }
    }
}

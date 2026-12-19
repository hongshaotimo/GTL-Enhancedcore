package com.gtl.enhancedcore.client.renderer;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.INTELConservativeRasterization;
import org.lwjgl.opengl.NVConservativeRaster;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL43C.*;

/**
 * A second, smaller index stream for a motionless *projection*, not a cached picture.
 * Only fixed rigid parts with Position -> ProjMat * ModelViewMat * vec4(Position,1)
 * are eligible. No assumptions about scene depth, lighting, textures, time or other parts.
 * Keep the real vertex attributes and the original triangle order, including coincident faces.
 * All access, allocation and release are confined to the render thread.
 */
final class MeshCoverage implements AutoCloseable {
    private static final int LIMIT = 24 << 20, MAX_INDICES = 512 * 1024;
    private static final int BLOCK = 128;
    private static final Frame WORLD = new Frame();
    private static final java.util.ArrayList<MeshCoverage> LIVE = new java.util.ArrayList<>();
    private static int program, allocated;
    private static boolean failed;

    private final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private final Matrix4f cachedView = new Matrix4f(), cachedProjection = new Matrix4f();
    private long frame;
    private int width, height, cacheWidth, cacheHeight, hits, buffer, size, compactVao;
    private int vertices, elements, indices, groups;
    private boolean valid;

    /** One slot per mesh. Different placements never use each other's indices. */
    static final class Frame implements AutoCloseable {
        private long serial;
        private int width, height, original, left, commands, reserved;
        private boolean checked, fills;
        private boolean enabled, eligible;

        private final MeshRanges.Planes planes = new MeshRanges.Planes();
        private boolean planesReady;
        private Matrix4f drawView, drawProjection;

        private Frame() {}


        private boolean target() {
            // These fields are not changed by the rigid pass (AA HDR shares the same viewport).
            // The draw FBO can change between rigid models: always verify the active target's samples.
            if (glGetInteger(GL_SAMPLES) != 0) return false;
            if (checked) return fills;
            checked = true;
            return fills = fillViewport();
        }

        private boolean fillViewport() {
            var caps = GL.getCapabilities();
            if (glIsEnabled(GL_POLYGON_SMOOTH) || glIsEnabled(GL_PRIMITIVE_RESTART)
                    || caps.OpenGL43 && glIsEnabled(GL_PRIMITIVE_RESTART_FIXED_INDEX)
                    || glIsEnabled(GL_RASTERIZER_DISCARD) || glIsEnabled(GL_DEPTH_CLAMP)) return false;
            if (caps.GL_NV_conservative_raster && glIsEnabled(NVConservativeRaster.GL_CONSERVATIVE_RASTERIZATION_NV)) return false;
            if (caps.GL_INTEL_conservative_rasterization && glIsEnabled(INTELConservativeRasterization.GL_CONSERVATIVE_RASTERIZATION_INTEL)) return false;
            try (var stack = MemoryStack.stackPush()) {
                var mode = stack.mallocInt(2);
                // Core writes one mode (front and back share it); compatibility may write two.
                mode.put(1, GL_FILL);
                glGetIntegerv(GL_POLYGON_MODE, mode);
                if (mode.get(0) != GL_FILL || mode.get(1) != GL_FILL) return false;
                // Fractional viewports don't put pixel centers on the expected lattice.
                var vp = stack.mallocFloat(4);
                glGetFloatv(GL_VIEWPORT, vp);
                width = (int) vp.get(2);
                height = (int) vp.get(3);
                return vp.get(0) == 0 && vp.get(1) == 0 && vp.get(2) == width && vp.get(3) == height
                        && width > 0 && height > 0 && width <= 8192 && height <= 8192;
            }
        }

        private final MeshCoverage[] pending = new MeshCoverage[8];
        private int count;

        private void enqueue(MeshCoverage slot, int vertices, int elements, int indices) {
            if (count == pending.length || left < indices) return;
            int groups = (indices / 3 + BLOCK - 1) / BLOCK;
            int bytes = (8 + groups * 5 + indices) * 4;
            if (slot.buffer == 0) {
                if (allocated + reserved + bytes > LIMIT) return;
                reserved += bytes;
            }
            slot.vertices = vertices;
            slot.elements = elements;
            slot.indices = indices;
            slot.groups = groups;
            slot.size = bytes;
            left -= indices;
            pending[count++] = slot;
        }

        /** Compile after all normal drawing. The original stream is still used on this frame.
         * Submit every mask before any scatter, and consume the rebuilt command only on a later frame. */
        private boolean build() {
            for (int i = 0; i < 3; i++) if (glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i) != 0) return true;
            if (program == 0) return true;
            int prior = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
            int drawing = glGetInteger(GL_CURRENT_PROGRAM);
            int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            int array = glGetInteger(GL_ARRAY_BUFFER_BINDING);
            try (var stack = MemoryStack.stackPush()) {
                for (int i = 0; i < count; i++) if (!pending[i].allocate()) return false;
                glUseProgram(program);
                var mat = stack.mallocFloat(16);
                for (int stage = 0; stage < 2; stage++) {
                    glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);
                    glUniform1ui(4, stage);
                    for (int i = 0; i < count; i++) {
                        var slot = pending[i];
                        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, slot.vertices);
                        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, slot.elements);
                        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, slot.buffer);
                        if (stage == 0) {
                            glUniformMatrix4fv(0, false, slot.view.get(mat));
                            glUniformMatrix4fv(1, false, slot.projection.get(mat));
                            glUniform2f(2, .5f * slot.width, .5f * slot.height);
                            glUniform1ui(3, slot.indices / 3);
                        }
                        glDispatchCompute(slot.groups, 1, 1);
                    }
                }
                glMemoryBarrier(GL_ELEMENT_ARRAY_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);
                for (int i = 0; i < count; i++) {
                    var slot = pending[i];
                    slot.cachedView.set(slot.view);
                    slot.cachedProjection.set(slot.projection);
                    slot.cacheWidth = slot.width;
                    slot.cacheHeight = slot.height;
                    slot.valid = true;
                }
                return true;
            } finally {
                glUseProgram(drawing);
                glBindVertexArray(vao);
                glBindBuffer(GL_ARRAY_BUFFER, array);
                for (int i = 0; i < 3; i++) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, 0);
                glBindBuffer(GL_SHADER_STORAGE_BUFFER, prior);
            }
        }

        @Override public void close() {
            try {
                if (enabled && commands > 0) glBindBuffer(GL_DRAW_INDIRECT_BUFFER, original);
                if (count > 0) {
                    try {
                        if (!build()) disable(null);
                    } catch (RuntimeException | LinkageError ex) {
                        disable(ex);
                    }
                }
            } finally {
                for (int i = 0; i < count; i++) pending[i] = null;
                count = 0;
                enabled = eligible = false;
                drawView = drawProjection = null;
            }
        }
    }

    /** Reject replaced/deforming vertex programs, primitive-ID effects and extra programmable stages.
     * A failure to inspect a program only disables the optional submission path. */
    static boolean compatible(int id, String vertex) {
        if (glGetInteger(GL_SUBPIXEL_BITS) < 4 || glGetProgrami(id, GL_ATTACHED_SHADERS) != 2) return false;
        boolean position = false, color = false;
        try (var stack = MemoryStack.stackPush()) {
            var shaders = stack.mallocInt(2);
            glGetAttachedShaders(id, null, shaders);
            for (int i = 0; i < 2; i++) {
                int shader = shaders.get(i);
                int length = glGetShaderi(shader, GL_SHADER_SOURCE_LENGTH);
                if (length <= 1 || length > 256 * 1024) return false;
                String text = glGetShaderSource(shader);
                switch (glGetShaderi(shader, GL_SHADER_TYPE)) {
                    case GL_VERTEX_SHADER -> position = normalize(text).equals(normalize(vertex));
                    case GL_FRAGMENT_SHADER -> color = !text.contains("gl_PrimitiveID");
                    default -> { return false; }
                }
            }
        }
        return position && color;
    }

    private static String normalize(String source) {
        return source.replaceAll("(?m)^\\s*#line[ \\t]+[0-9 \\t]+$", "").replaceAll("\\s+", "");
    }

    static Frame open(boolean pack) {
        WORLD.serial++;
        WORLD.commands = WORLD.reserved = 0;
        WORLD.checked = WORLD.fills = false;
        WORLD.left = MAX_INDICES;
        WORLD.enabled = !pack;
        return WORLD;
    }

    /** Called at the start of a rigid draw after the real target has been bound. */
    static void prepare(Matrix4f view, Matrix4f projection, boolean compatible) {
        WORLD.eligible = compatible && WORLD.enabled && projection.m33() == 0 && view.m33() == 1
                && view.m03() == 0 && view.m13() == 0 && view.m23() == 0
                && view.isFinite() && projection.isFinite() && WORLD.target();
        WORLD.planesReady = false;
        WORLD.drawView = view;
        WORLD.drawProjection = projection;
    }

    static boolean rangesAllowed() { return WORLD.eligible; }
    static MeshRanges.Planes planes() {
        if (!WORLD.planesReady) {
            WORLD.planes.set(WORLD.drawView, WORLD.drawProjection);
            WORLD.planesReady = true;
        }
        return WORLD.planes;
    }

    static boolean accepts(int count) {
        return program != 0 && WORLD.eligible && count >= 12_288 && count <= MAX_INDICES;
    }

    /** Return false to use the original VAO and index stream. */
    boolean draw(int vertices, int elements, int count, Matrix4f modelView, Matrix4f proj) {
        if (frame == WORLD.serial) return false;
        boolean same = frame == WORLD.serial - 1 && width == WORLD.width && height == WORLD.height
                && view.equals(modelView) && projection.equals(proj);
        frame = WORLD.serial;
        // Keep one exactly keyed projection per mesh when looking away or moving. Caching only
        // screen-empty triangles is independent of the rest of the scene and animation clocks.
        if (valid && cacheWidth == WORLD.width && cacheHeight == WORLD.height
                && cachedView.equals(modelView) && cachedProjection.equals(proj)) {
            if (WORLD.commands++ == 0) WORLD.original = glGetInteger(GL_DRAW_INDIRECT_BUFFER_BINDING);
            glBindBuffer(GL_DRAW_INDIRECT_BUFFER, buffer);
            glBindVertexArray(compactVao);
            glDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT, 0L);
            hits = 0;
            return true;
        }
        if (!same) {
            hits = 0;
            view.set(modelView);
            projection.set(proj);
            width = WORLD.width;
            height = WORLD.height;
        } else if (++hits >= 4) WORLD.enqueue(this, vertices, elements, count);
        return false;
    }

    private boolean allocate() {
        if (buffer != 0) return true;
        if (allocated + size > LIMIT) return false;
        int id = glGenBuffers(), vao = 0;
        if (id == 0) return false;
        boolean ready = false;
        try {
            glBindBuffer(GL_SHADER_STORAGE_BUFFER, id);
            glBufferData(GL_SHADER_STORAGE_BUFFER, size, GL_STATIC_COPY);
            if (glGetBufferParameteri(GL_SHADER_STORAGE_BUFFER, GL_BUFFER_SIZE) != size) return false;
            vao = glGenVertexArrays();
            if (vao == 0) return false;
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vertices);
            ShmMesh.defineLayout();
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, id);
            compactVao = vao;
            buffer = id;
            allocated += size;
            LIVE.add(this);
            ready = true;
            return true;
        } finally {
            if (!ready) {
                if (vao != 0) glDeleteVertexArrays(vao);
                glDeleteBuffers(id);
            }
        }
    }

    @Override public void close() {
        if (buffer == 0) return;
        glDeleteBuffers(buffer);
        buffer = 0;
        valid = false;
        allocated -= size;
        glDeleteVertexArrays(compactVao);
        compactVao = 0;
        LIVE.remove(this);
    }

    /** Called by the first compatible rigid shader's resource-registration callback. */
    static void initialize() {
        if (program == 0 && !failed && GL.getCapabilities().OpenGL43) {
            try { compile(); }
            catch (RuntimeException | LinkageError ex) { disable(ex); }
        }
    }

    private static void disable(Throwable ex) {
        failed = true;
        closeProgram();
        while (!LIVE.isEmpty()) LIVE.getLast().close();
        System.getLogger(MeshCoverage.class.getName()).log(System.Logger.Level.WARNING,
                "Projected index stream unavailable; retaining original mesh submission", ex);
    }

    static void closeProgram() {
        if (program != 0) glDeleteProgram(program);
        program = 0;
    }

    private static boolean compile() {
        int shader = glCreateShader(GL_COMPUTE_SHADER);
        int linked = 0;
        try {
            glShaderSource(shader, SOURCE);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetShaderInfoLog(shader));
            linked = glCreateProgram();
            glAttachShader(linked, shader);
            glLinkProgram(linked);
            if (glGetProgrami(linked, GL_LINK_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetProgramInfoLog(linked));
            program = linked;
            return true;
        } catch (IllegalStateException ex) {
            if (linked != 0) glDeleteProgram(linked);
            disable(ex);
            return false;
        } finally {
            glDeleteShader(shader);
        }
    }

    // The guarded integer centers box contains all possible covered single-sample centers.
    // Remove a triangle only if separated from that entire box. No winding or depth guesses.
    // Two passes (group masks, ordered scatter) avoid unordered append and GPU -> CPU readback.
    private static final String SOURCE = """
            #version 430 core
            layout(local_size_x=128) in;
            layout(std430,binding=0) readonly buffer Positions { float v[]; };
            layout(std430,binding=1) readonly buffer Indices { uint src[]; };
            layout(std430,binding=2) buffer Output { uint dst[]; };
            layout(location=0) uniform mat4 View;
            layout(location=1) uniform mat4 Projection;
            layout(location=2) uniform vec2 halfSize;
            layout(location=3) uniform uint triangles;
            layout(location=4) uniform uint stage;
            shared uint bits[4], partial[128];

            vec4 pos(uint i) {
                uint j = src[i]*7u;
                return vec4(v[j],v[j+1u],v[j+2u],1.);
            }
            vec4 mag(mat4 m,vec4 x) {
                return abs(m[0])*x.x + abs(m[1])*x.y + abs(m[2])*x.z + abs(m[3])*x.w;
            }
            bool apart(vec2 a,vec2 b,vec2 c,vec2 center,vec2 extent) {
                vec2 n = vec2(a.y-b.y,b.x-a.x);
                float farSide = dot(c-a,n), relative = dot(center-a,n);
                float radius = dot(extent,abs(n));
                return relative+radius < min(farSide,0.) || relative-radius > max(farSide,0.);
            }
            bool retain(uint tri) {
                vec4 x=pos(tri*3u), y=pos(tri*3u+1u), z=pos(tri*3u+2u);
                mat4 m=Projection*View;
                vec4 p=m*x, q=m*y, r=m*z;
                // Allow for both orders of the two matrix products, FMA contraction,
                // projection division and screen conversion. Fall back near any clip plane.
                vec4 err=8.e-6 * mag(Projection,mag(View,max(max(abs(x),abs(y)),abs(z))));
                vec3 margin=err.xyz+err.w;
                // Whole-triangle rejection behind one homogeneous plane is valid before projection.
                // If vertices straddle a plane, keep them and let the rasterizer clip them normally.
                vec3 u=min(min(p.xyz-p.w,q.xyz-q.w),r.xyz-r.w);
                vec3 l=min(min(-p.xyz-p.w,-q.xyz-q.w),-r.xyz-r.w);
                if (any(greaterThan(u,margin)) || any(greaterThan(l,margin))) return false;
                float w=min(p.w,min(q.w,r.w))-err.w;
                if (!(w>1.) || any(greaterThanEqual(
                        max(max(abs(p.xyz)-p.w,abs(q.xyz)-q.w),abs(r.xyz)-r.w),-margin))) return true;
                vec2 pad = vec2(.09) + halfSize*(err.xy+err.w)/w;
                if (!(max(pad.x,pad.y)<.4)) return true;
                vec2 a=p.xy/p.w * halfSize + (halfSize-.5);
                vec2 b=q.xy/q.w * halfSize + (halfSize-.5);
                vec2 c=r.xy/r.w * halfSize + (halfSize-.5);
                vec2 lo=ceil(min(a,min(b,c))-pad), hi=floor(max(a,max(b,c))+pad);
                if (any(greaterThan(lo,hi))) return false;
                vec2 center=(hi+lo)*.5, extent=(hi-lo)*.5+pad;
                if (apart(a,b,c,center,extent) || apart(b,c,a,center,extent) || apart(c,a,b,center,extent)) return false;
                // Tiny windows can be checked against each actual pixel center, not the
                // continuous area between them. Larger triangles keep the conservative box test.
                ivec2 bounds=ivec2(hi-lo);
                if (bounds.x+bounds.y>3) return true;
                for (int i=0;i<=bounds.x;i++) for (int j=0;j<=bounds.y;j++) {
                    vec2 pixel=lo+vec2(i,j);
                    if (!(apart(a,b,c,pixel,pad) || apart(b,c,a,pixel,pad) || apart(c,a,b,pixel,pad))) return true;
                }
                return false;
            }
            void main() {
                uint group=gl_WorkGroupID.x, lane=gl_LocalInvocationID.x;
                uint tri=gl_GlobalInvocationID.x, word=lane>>5u, mask=1u<<(lane&31u);
                uint at=8u+5u*group;
                if (stage==0u) {
                    if (lane<4u) bits[lane]=0u;
                    barrier();
                    if (tri<triangles && retain(tri)) atomicOr(bits[word],mask);
                    barrier();
                    if (lane<4u) dst[at+lane]=bits[lane];
                    if (lane==0u) dst[at+4u]=uint(bitCount(bits[0])+bitCount(bits[1])+bitCount(bits[2])+bitCount(bits[3]));
                } else {
                    uint offset=0u;
                    for (uint i=lane;i<group;i+=128u) offset+=dst[12u+5u*i];
                    partial[lane]=offset;
                    if (lane<4u) bits[lane]=dst[at+lane];
                    barrier();
                    for (uint s=64u;s>0u;s>>=1u) {
                        if (lane<s) partial[lane]+=partial[lane+s];
                        barrier();
                    }
                    uint start=8u+5u*gl_NumWorkGroups.x;
                    if (lane==0u && group+1u==gl_NumWorkGroups.x) {
                        dst[0]=(partial[0]+dst[at+4u])*3u;
                        dst[1]=1u; dst[2]=start; dst[3]=0u; dst[4]=0u;
                    }
                    if ((bits[word]&mask)==0u) return;
                    uint index=partial[0]+uint(bitCount(bits[word]&(mask-1u)));
                    for (uint k=0u;k<word;k++) index+=uint(bitCount(bits[k]));
                    for (uint k=0u;k<3u;k++) dst[start+3u*index+k]=src[3u*tri+k];
                }
            }
            """;
}

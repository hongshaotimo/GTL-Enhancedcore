package com.gtl.enhancedcore.client.sky;

import com.gtl.enhancedcore.common.config.SkyConfig.Layer;

import java.nio.ByteBuffer;
import java.util.HashMap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL32C.*;

/**
 * The stellar buffer is private. Never clear, bind as an attachment, or copy the world's depth.
 * Geometry and energy are combined here in linear space. Weather is applied once, after orbit.
 */
final class Firmament implements AutoCloseable {
    final SkyResponse response = new SkyResponse();
    private final SkyResponse orbitOnly = new SkyResponse();
    private final Vector3f radiant = new Vector3f();
    private float guardSeconds, guardFade, parallaxX, parallaxY;
    private OrbitalDocks.Batch defense, rocks;
    private final int quality;
    private final Sheet sky = new Sheet(false), clouds = new Sheet(false), hardware = new Sheet(true);
    private final Matrix4f shadow = new Matrix4f();
    private int lightTarget, lightDepth, samples;
    private final Matrix4f inverse = new Matrix4f();
    private int vao, vbo, ibo, field, mass;
    private Material stars, air, condensation, steel, bolide;
    private java.util.List<OrbitalDocks.Batch> batches;
    private final float[] matrix = new float[16];
    private final class Material implements AutoCloseable {
        final int id;
        final HashMap<String, Integer> uniforms = new HashMap<>();
        Material(VaultAssets assets, String vs, String fs) {
            int v = 0, f = 0;
            id = glCreateProgram();
            try {
                v = compile(assets, GL_VERTEX_SHADER, vs + ".vsh");
                f = compile(assets, GL_FRAGMENT_SHADER, fs + ".fsh");
                glAttachShader(id, v);
                glAttachShader(id, f);
                glBindAttribLocation(id, 0, "Point");
                glBindAttribLocation(id, 1, "Normal");
                glBindAttribLocation(id, 2, "Param");
                glBindAttribLocation(id, 3, "Mark");
                glBindAttribLocation(id, 4, "Panel");
                glBindFragDataLocation(id, 0, "ink");
                glLinkProgram(id);
                if (glGetProgrami(id, GL_LINK_STATUS) == 0)
                    throw new IllegalStateException(fs + ": " + glGetProgramInfoLog(id));
                glUseProgram(id);
                integer("Field", 0);
                integer("Density", 1);
                integer("Orbit", 2);
                integer("Vapour", 3);
                integer("Occlusion", 3);
                if (vs.equals("shipyard") || fs.equals("sidereal") || vs.equals("bolide")) {
                    if (fs.equals("sidereal") || vs.equals("bolide")) {
                        vector("LeftContact", assets.docks().leftContact());
                        vector("RightContact", assets.docks().rightContact());
                    }
                    glUniform4f(location("Sites"), OrbitalDefense.LEFT, OrbitalDefense.horizon(OrbitalDefense.LEFT),
                            OrbitalDefense.RIGHT, OrbitalDefense.horizon(OrbitalDefense.RIGHT));
                    glUniform4f(location("Encounter"), OrbitalDefense.FIRST, OrbitalDefense.SECOND,
                            OrbitalDefense.WELL_X, OrbitalDefense.WELL_Y);
                }
            } catch (RuntimeException e) {
                glDeleteProgram(id);
                throw e;
            } finally {
                if (v != 0) glDeleteShader(v);
                if (f != 0) glDeleteShader(f);
            }
        }
        private int location(String key) {
            var location = uniforms.get(key);
            if (location == null) uniforms.put(key, location = glGetUniformLocation(id, key));
            return location;
        }
        void integer(String key, int value) { glUniform1i(location(key), value); }
        void vector(String key, Vector3f v) { glUniform3f(location(key), v.x, v.y, v.z); }
        void transform(String key, Matrix4f m) { glUniformMatrix4fv(location(key), false, m.get(matrix)); }
        void setup(VaultFrame f) {
            glUseProgram(id);
            transform("Sky", f.clip());
            transform("InverseSky", inverse);
            integer("Layers", f.layers());
            vector("Sun", f.sun());
            vector("Fog", f.fog());
            var source = this == steel && !f.shows(Layer.RESONANCE) ? orbitOnly : response;
            var light = source.flux;
            var axis = source.axis;
            glUniform4f(location("IncidentLight"), light.x,light.y,light.z,source.shade);
            glUniform4f(location("SourceAxis"), axis.x,axis.y,axis.z,
                    this != steel || f.shows(Layer.ORBITAL_LIGHT) ? source.power : 0);
            if (this != steel)
                glUniform4f(location("SkyFront"), source.radius,source.sharpness,source.wave,source.totality);
            if (this == stars || this == steel || this == bolide) {
                glUniform4f(location("Guard"), parallaxX,parallaxY,guardFade,guardSeconds);
                if (this == bolide) vector("Radiant", f.show().direction());
                else if (guardFade > 0) vector("Radiant",radiant);
            }
            // Keep sub-tick precision on servers that have been running for months.
            double blocks = Math.floor(f.seconds() / 1024.);
            glUniform1f(location("ClockBlocks"), (float) blocks);
            glUniform4f(location("Conditions"), (float) (f.seconds() - blocks * 1024.), f.rain(), f.storm(), f.flash());
            var observer = f.observer();
            glUniform4f(location("Drift"), observer.cloudEast(), observer.cloudSouth(), f.moon(), f.daylight());
            var show = f.show();
            if (this != condensation) {
                integer("Feature", show.kind().ordinal());
                glUniform4f(location("Event"), show.phase(), show.variant(), show.strength(), show.passage());
                integer("Lineage", f.lineage().ordinal());
                glUniform1f(location("PortFade"), f.portFade());
            }
            if (this == stars || this == steel) vector("Planet", observer.planet());
            if (this == stars) {
                if (show.kind() == SkyCalendar.Kind.DEPARTURE || show.kind() == SkyCalendar.Kind.SURVEY
                        || show.kind() == SkyCalendar.Kind.BEACON) {
                    float dx = (float) observer.localX(), dz = (float) observer.localZ();
                    Vector3f dock = OrbitalDocks.HARBOUR;
                    glUniform4f(location("PortEye"), dock.x - dx / 3, dock.y - observer.rise() / 3,
                            dock.z - (dz + (float) VaultFrame.Observer.CENTRE_Z) / 3,
                            Math.max(Math.abs(dx), Math.abs(dz)));
                }
                if (show.kind() != SkyCalendar.Kind.NONE && guardFade == 0) vector("Radiant", show.direction());
                if (show.relic() > 0) {
                    var relic = show.remnant();
                    glUniform4f(location("Relic"), relic.x, relic.y, relic.z, show.relic());
                } else glUniform4f(location("Relic"), 0, 1, 0, 0);
            }
            glUniform2f(location("HeightRange"), (float) observer.y(), observer.viewRange());
            glUniform4f(location("Era"), f.stage(), f.detail(), f.packed() ? 1 : 0, f.ceremony());
        }
        public void close() { glDeleteProgram(id); }
    }

    private int compile(VaultAssets assets, int type, String file) {
        String code = assets.shaders().get(file);
        int handle = glCreateShader(type);
        glShaderSource(handle, code);
        glCompileShader(handle);
        if (glGetShaderi(handle, GL_COMPILE_STATUS) == 0) {
            String why = glGetShaderInfoLog(handle);
            glDeleteShader(handle);
            throw new IllegalStateException(file + ": " + why);
        }
        return handle;
    }

    private static void sampling(int kind, int wrap, boolean mip) {
        glTexParameteri(kind, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(kind, GL_TEXTURE_WRAP_T, wrap);
        if (kind == GL_TEXTURE_3D) glTexParameteri(kind, GL_TEXTURE_WRAP_R, wrap);
        glTexParameteri(kind, GL_TEXTURE_MIN_FILTER, mip ? GL_LINEAR_MIPMAP_LINEAR : GL_LINEAR);
        glTexParameteri(kind, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    }

    private static final class Sheet implements AutoCloseable {
        final boolean solid;
        int fbo, color, depth, width, height, multi, planes;
        Sheet(boolean solid) { this.solid = solid; }
        void bind(int w, int h) { bind(w, h, 1); }
        void bind(int w, int h, int samples) {
            if (width != w || height != h) {
                close();
                fbo = glGenFramebuffers();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
                color = glGenTextures();
                glActiveTexture(GL_TEXTURE2);
                glBindTexture(GL_TEXTURE_2D, color);
                sampling(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE, false);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, w, h, 0, GL_RGBA, GL_FLOAT, 0L);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0);
                if (solid) {
                    if (samples > 1) {
                        // Validate the resolve destination too, before switching to the MSAA target.
                        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                            throw new IllegalStateException("Incomplete sky resolve target");
                        multi = glGenFramebuffers();
                        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, multi);
                        planes = glGenRenderbuffers();
                        glBindRenderbuffer(GL_RENDERBUFFER, planes);
                        glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_RGBA16F, w, h);
                        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, planes);
                    }
                    depth = glGenRenderbuffers();
                    glBindRenderbuffer(GL_RENDERBUFFER, depth);
                    if (samples > 1)
                        glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_DEPTH_COMPONENT24, w, h);
                    else
                        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, w, h);
                    glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
                }
                int result = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
                if (result != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Incomplete sky target " + result);
                glBindTexture(GL_TEXTURE_2D, 0);
                width = w;
                height = h;
            } else
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, multi == 0 ? fbo : multi);
            glViewport(0, 0, w, h);
        }
        void resolve() {
            if (multi == 0) return;
            glBindFramebuffer(GL_READ_FRAMEBUFFER, multi);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        }
        public void close() {
            if (multi != 0) glDeleteFramebuffers(multi);
            if (planes != 0) glDeleteRenderbuffers(planes);
            multi = planes = 0;
            if (fbo != 0) glDeleteFramebuffers(fbo);
            if (depth != 0) glDeleteRenderbuffers(depth);
            if (color != 0) glDeleteTextures(color);
            fbo = color = depth = height = width = 0;
        }
    }
    Firmament(int quality) { this.quality = quality; }
    private static int volume(byte[] values, boolean three) {
        int target = three ? GL_TEXTURE_3D : GL_TEXTURE_2D;
        ByteBuffer pixels = MemoryUtil.memAlloc(values.length);
        try {
            pixels.put(values).flip();
            int tex = glGenTextures();
            glBindTexture(target, tex);
            sampling(target, GL_REPEAT, true);
            if (three)
                glTexImage3D(target, 0, GL_RG8, 128, 128, 128, 0, GL_RG, GL_UNSIGNED_BYTE, pixels);
            else
                glTexImage2D(target, 0, GL_RGBA8, 512, 512, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            glGenerateMipmap(target);
            return tex;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private void upload(VaultAssets assets) {
        samples = quality == 0 ? 1 : Math.min(4, glGetInteger(GL_MAX_SAMPLES));
        var scene = assets.docks();
        vao = glGenVertexArrays();
        glBindVertexArray(vao);
        vbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, scene.data(), GL_STATIC_DRAW);
        ibo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
        int[] order = new int[scene.data().length / (4 * OrbitalDocks.STRIDE) * 6];
        for (int i = 0, j = 0; i < order.length; i += 6, j += 4) {
            order[i] = j;
            order[i + 1] = j + 1;
            order[i + 2] = j + 2;
            order[i + 3] = j + 2;
            order[i + 4] = j + 3;
            order[i + 5] = j;
        }
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, order, GL_STATIC_DRAW);
        int[] sizes = {3, 3, 2, 4, 2};
        for (int i = 0, offset = 0; i < sizes.length; offset += sizes[i++]) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, OrbitalDocks.STRIDE * 4, offset * 4L);
        }
        batches = scene.batches();
        for (var batch : batches) if (batch.motion() == OrbitalDocks.IMPACTORS) rocks = batch;
        glActiveTexture(GL_TEXTURE0);
        field = volume(assets.weather(), false);
        glActiveTexture(GL_TEXTURE1);
        mass = volume(assets.density(), true);
        stars = new Material(assets, "sidereal", "sidereal");
        steel = new Material(assets, "shipyard", "shipyard");
        bolide = new Material(assets, "bolide", "bolide");
        air = new Material(assets, "canvas", "air");
        condensation = new Material(assets, "canvas", "clouds");
    }

    int texture() { return sky.color; }
    int detail() { return quality; }
    void render(VaultFrame f, VaultAssets assets, int w, int h) {
        try (VaultState state = new VaultState()) {
            if (vao == 0) {
                state.prepareUpload();
                upload(assets);
            }
            response.update(f);
            if (!f.shows(Layer.RESONANCE) && f.stage() > 0) orbitOnly.updateOrbit(f);
            prepareDefense(f);
            inverse.set(f.clip()).invert();
            glBindVertexArray(vao);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, field);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_3D, mass);
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, 0);
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_2D, 0);
            if (f.stage() > 0 || f.show().kind() == SkyCalendar.Kind.SHATTER)
                renderOrbit(f, w, h);
            else if (hardware.fbo != 0)
                releaseOrbit();
            float factor = Math.min(quality == 0 ? .82f : 1f,
                    (quality == 0 ? 1440f : quality == 1 ? 3840f : 4096f) / Math.max(w, h));
            sky.bind(Math.max(1, Math.round(factor * w)), Math.max(1, Math.round(factor * h)));
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, hardware.color);
            stars.setup(f);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            if (f.packed()) {
                if (clouds.fbo != 0) clouds.close();
                return;
            }
            if (f.clouds()) {
                float scale = Math.min(quality == 0 ? .4f
                                : quality == 1      ? .58f
                                                    : .77f,
                        (quality == 0 ? 660
                                        : quality == 1 ? 1280f
                                                       : 2000f)
                                / Math.max(w, h));
                clouds.bind(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
                condensation.setup(f);
                glDrawArrays(GL_TRIANGLES, 0, 3);
            } else if (clouds.fbo != 0)
                clouds.close();
            state.target();
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, sky.color);
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_2D, clouds.color);
            air.setup(f);
            glUniform1f(air.location("CloudAmount"), f.clouds() ? 1 : 0);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
    }

    private void prepareDefense(VaultFrame f) {
        defense = null;
        guardFade = guardSeconds = parallaxX = parallaxY = 0;
        if (!f.defending()) return;
        guardSeconds = (f.show().phase() - .56f) * SkyCalendar.Kind.SHATTER.duration / 20f;
        float edge = Math.min((guardSeconds + 17) / 6f, (23 - guardSeconds) / 6f);
        if (edge <= 0 || f.sun().y >= .024f) return;
        float q = Math.min(1, Math.min(edge, (.024f-f.sun().y)/.15f));
        guardFade = q*q*(3-2*q)*f.portFade();
        if (guardFade <= 0) return;
        radiant.set(f.show().direction());
        // Slight finite parallax for the escort only. Continuous across station cell boundaries.
        var eye = f.observer();
        double x = .058 * Math.sin(eye.x()/1640.), z = .058 * Math.sin(eye.z()/1640.);
        double h = Math.hypot(radiant.x,radiant.z);
        parallaxX = (float)((x*radiant.z-z*radiant.x)/h);
        parallaxY = (float)((x*radiant.x+z*radiant.z)*radiant.y/h - eye.rise()*h/28000.);
        for (var b:batches) if (b.motion()==OrbitalDocks.DEFENSE+f.lineage().ordinal()) {
            defense = b;
            break;
        }
    }

    private static final float[] DEPTH_CLEAR = {1, 0, 0, 0};
    private static final float[] CLEAR = {0, 0, 0, 0};

    private void renderOrbit(VaultFrame f, int w, int h) {
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        steel.setup(f);
        steel.vector("Dock", OrbitalDocks.HARBOUR);
        steel.vector("Axis", OrbitalDocks.PIVOT);
        boolean shadows = quality > 0 && f.stage() >= VaultFrame.OUTPOST;
        if (shadows) shade(f);
        float scale = Math.min(quality == 0 ? 1f : 1.18f,
                (quality == 0 ? 1440f : quality == 1 ? 2560f : f.packed() ? 3328f : 3840f) / Math.max(w, h));
        hardware.bind(Math.max(1, Math.round(scale * w)), Math.max(1, Math.round(scale * h)), samples);
        glClearBufferfv(GL_DEPTH, 0, DEPTH_CLEAR);
        glClearBufferfv(GL_COLOR, 0, CLEAR);
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, shadows ? lightDepth : 0);
        steel.integer("Lighting", shadows ? 1 : 0);
        steel.integer("Glow", 0);
        regions(f, false);
        // A solar collector follows the world sun. It must never be duplicated in
        // the neighbouring port district or cast a local shadow onto the station.
        if (f.show().kind() == SkyCalendar.Kind.CORONATION && f.show().strength() > .001f && f.sun().y > .022f) {
            int target = OrbitalDocks.ACTIVITY + SkyCalendar.Kind.CORONATION.ordinal();
            for (var b : batches) if (b.motion() == target && f.stage() >= b.stage()) {
                steel.integer("Motion", target);
                glUniform4f(steel.location("Observer"),0,0,0,1);
                glDrawElements(GL_TRIANGLES, b.size(), GL_UNSIGNED_INT, b.first()*4L);
                break;
            }
        }
        if (defense != null) {
            steel.integer("Motion", defense.motion());
            glUniform4f(steel.location("Observer"),0,0,0,1);
            glDrawElements(GL_TRIANGLES, defense.size(), GL_UNSIGNED_INT, defense.first()*4L);
        }
        // Real opaque fracture surfaces go through the same multisampled depth as the
        // ring. One extra draw for this event, never once per district or shadow map.
        if (f.show().kind() == SkyCalendar.Kind.SHATTER && f.show().strength() > .0001f && f.sun().y < .025f) {
            bolide.setup(f);
            glDrawElements(GL_TRIANGLES, rocks.size(), GL_UNSIGNED_INT, rocks.first()*4L);
            glUseProgram(steel.id);
        }
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE);
        glDepthMask(false);
        steel.integer("Glow", 1);
        regions(f, true);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        hardware.resolve();
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    // One local depth map can serve every orbital district. The sun (or moon) rotates relative
    // to the structure, not the screen. No pack shadow texture or world framebuffer is involved.
    private void shade(VaultFrame f) {
        int size = quality == 1 ? 2048 : 3072;
        if (lightTarget == 0) {
            lightTarget = glGenFramebuffers();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, lightTarget);
            lightDepth = glGenTextures();
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_2D, lightDepth);
            sampling(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE, false);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, size, size, 0, GL_DEPTH_COMPONENT, GL_FLOAT, 0L);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, lightDepth, 0);
            glDrawBuffer(GL_NONE);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, lightTarget);
            glReadBuffer(GL_NONE);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete sky shadow target");
            glBindTexture(GL_TEXTURE_2D, 0);
        } else {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, lightTarget);
        }
        glViewport(0, 0, size, size);
        glClearBufferfv(GL_DEPTH, 0, DEPTH_CLEAR);
        // Keep the sun's depth map until the highest span has entered the umbra.
        // The lunar contribution eases into this same map in twilight.glsl.
        float handover = f.shows(Layer.ORBITAL_TWILIGHT) ? -.37f : -.08f;
        Vector3f light = new Vector3f(f.sun()).mul(f.sun().y < handover ? -2500f : 2500f);
        shadow.setOrtho(-1760, 1760, -1760, 1760, 200, 4800)
                .lookAt(light.x, light.y + 580, light.z + 940, 0, 580, 940, Math.abs(light.z) > 2450 ? 1 : 0, 0, 1);
        steel.transform("LightView", shadow);
        steel.integer("Lighting", -1);
        steel.integer("Glow", 0);
        draw(f, false, true);
    }

    private void regions(VaultFrame f, boolean glow) {
        var observer = f.observer();
        double x = observer.localX(), z = observer.localZ();
        // No recentering on the player. Fade districts into the distance, drawing a neighbour
        // only where the two haze zones overlap. World-space locations coincide across a wrap.
        double span = VaultFrame.Observer.CELL;
        float rise = observer.rise();
        for (int row = -1; row <= 1; row++) {
            double dz = z + row * span;
            if (Math.abs(dz) >= 9860.) continue;
            for (int col = -1; col <= 1; col++) {
                double dx = x + col * span;
                double edge = Math.max(Math.abs(dx), Math.abs(dz));
                if (edge >= 9860.) continue;
                float t = Math.clamp((float) ((edge - 6524.) / 3336.), 0f, 1f);
                glUniform4f(steel.location("Observer"), (float) (dx / 3.), rise / 3f,
                        (float) ((dz + VaultFrame.Observer.CENTRE_Z) / 3.), 1 - t * t * (3 - 2 * t));
                draw(f, glow, false);
            }
        }
    }

    private void draw(VaultFrame f, boolean glow, boolean casting) {
        int district = f.lineage().ordinal();
        for (OrbitalDocks.Batch b : batches) {
            if (b.glow() != glow || f.stage() < b.stage()) continue;
            // The common port (including both of its moving shells) and a branch
            // occupy one berth. Use the same mask for depth, shadows and both colour passes.
            int m = b.motion();
            if (m == OrbitalDocks.IMPACTORS || m == OrbitalDocks.ACTIVITY + SkyCalendar.Kind.CORONATION.ordinal()) continue;
            if (m > OrbitalDocks.DEFENSE && m < OrbitalDocks.ACTIVITY) continue;
            if (m < OrbitalDocks.ACTIVITY) {
                boolean rail = (m == OrbitalDocks.FIXED && b.stage() >= VaultFrame.RING)
                        || m == OrbitalDocks.GANTRY || m == OrbitalDocks.TRANSIT;
                if (rail && !f.shows(Layer.RING)) continue;
                if (!rail && (m <= OrbitalDocks.COUNTER || m > OrbitalDocks.DISTRICT || m == OrbitalDocks.TENDER)
                        && !f.shows(Layer.PORT)) continue;
                if (m == OrbitalDocks.SATELLITE && !f.shows(Layer.SATELLITES)) continue;
            }
            if (m > OrbitalDocks.DISTRICT && m < OrbitalDocks.ACTIVITY) {
                if (m != OrbitalDocks.DISTRICT + district) continue;
            } else if (district != 0) {
                if (m <= OrbitalDocks.COUNTER && b.stage() < VaultFrame.RING) continue;
                if (m == OrbitalDocks.TENDER || m == OrbitalDocks.SCOUT || m == OrbitalDocks.CONVOY) continue;
            }
            if (b.motion() >= OrbitalDocks.ACTIVITY &&
                    (b.motion() - OrbitalDocks.ACTIVITY != f.show().kind().ordinal()
                            || f.show().strength() < .001f || (casting && f.show().kind() == SkyCalendar.Kind.VISITOR)))
                continue;
            if (b.motion() >= OrbitalDocks.TRANSIT && b.motion() <= OrbitalDocks.TENDER) {
                if (casting || (!f.shows(Layer.TRAFFIC) && b.motion() != OrbitalDocks.SATELLITE)) continue;
            }
            if (b.motion() == OrbitalDocks.GANTRY
                    && (f.stage() > VaultFrame.CLOSURE || (f.stage() == VaultFrame.CLOSURE && f.ceremony() >= 1)))
                continue;
            steel.integer("Motion", b.motion());
            glDrawElements(GL_TRIANGLES, b.size(), GL_UNSIGNED_INT, b.first() * 4L);
        }
    }

    private void releaseOrbit() {
        hardware.close();
        if (lightTarget != 0) glDeleteFramebuffers(lightTarget);
        if (lightDepth != 0) glDeleteTextures(lightDepth);
        lightTarget = lightDepth = 0;
    }

    @Override
    public void close() {
        releaseOrbit();
        sky.close();
        clouds.close();
        if (vao != 0) glDeleteVertexArrays(vao);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (ibo != 0) glDeleteBuffers(ibo);
        if (field != 0) glDeleteTextures(field);
        if (mass != 0) glDeleteTextures(mass);
        if (air != null) air.close();
        if (steel != null) steel.close();
        if (bolide != null) bolide.close();
        if (stars != null) stars.close();
        if (condensation != null) condensation.close();
    }
}

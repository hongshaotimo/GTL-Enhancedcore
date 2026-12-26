package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.cri.Cri1Clock;
import com.gtl.enhancedcore.common.dfe.Dfe1Clock;
import com.gtl.enhancedcore.common.sal.Sal4Site;
import com.gtl.enhancedcore.common.structure.NeutronAna2Clock;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Spec;
import com.gtl.enhancedcore.common.structure.Spc21Clock;
import com.gtl.enhancedcore.common.structure.Stellar2Clock;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

/**
 * A camera-only consumer of the formed model cache. Like a preview, it renews a
 * request on the render thread and never owns the generation, shaders or maps.
 * All simulation state below is local to a single shot.
 */
public final class AfterlightModels {
    @FunctionalInterface
    private interface Paint {
        boolean submit(GiantMachinePass pass, Matrix4f view, Matrix4f projection,
                       float light, long tick, float sub, int detail) throws Throwable;
    }

    private final MachineResidency.Asset<?> asset;
    private final Paint paint;
    private final Matrix4f basis = new Matrix4f();
    private final Vector3f key = new Vector3f(-.36f, .81f, .48f).normalize();

    public static boolean altarVisible() {
        return ThroneRenderer.RESIDENT.recentlyVisible();
    }

    public static void rememberAltar(boolean imminent) {
        ThroneRenderer.RESIDENT.rememberForReturn(imminent);
    }

    public AfterlightModels(int shot) {
        try {
            switch (shot) {
                case 8 -> {
                    asset = AstrographRenderer.RESIDENT;
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        var model = AstrographRenderer.RESIDENT.model();
                        model.submitted = false;
                        AstrographRenderer.draw(view, basis, proj, light, t, sub, 1, .6f, 1, q);
                        return model.submitted;
                    };
                }
                case 9 -> {
                    asset = AggregationRenderer.RESIDENT;
                    var shader = field(AggregationRenderer.class, "shader", ShaderInstance.class);
                    var parts = field(AggregationRenderer.class, "transforms", int.class);
                    var normals = field(AggregationRenderer.class, "normals", int.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        ShaderInstance program = (ShaderInstance) shader.invokeExact();
                        if (program == null) return false;
                        pass.bind(program, asset.texture(0), proj, light);
                        program.safeGetUniform("ModelViewMat").set(view);
                        program.apply();
                        var model = AggregationRenderer.RESIDENT.model();
                        model.begin(view, proj, (int) parts.invokeExact(), (int) normals.invokeExact());
                        model.submit(Vec3.ZERO, Vec3.ZERO, t % 480 + sub, q);
                        model.flush();
                        return true;
                    };
                }
                case 10 -> {
                    asset = Cri1Renderer.previewAsset();
                    var clock = Cri1Clock.idle(0).set(true, (byte) 0, 0);
                    paint = (pass, view, proj, light, t, sub, q) ->
                            Cri1Renderer.draw(pass, view, proj, light, clock, t, sub, true);
                }
                case 11 -> {
                    asset = ImpulseRenderer.RESIDENT;
                    var shader = field(ImpulseRenderer.class, "shader", ShaderInstance.class);
                    var draw = method(ImpulseRenderer.class, "draw", void.class, Matrix4f.class, Matrix4f.class,
                            Matrix4f.class, long.class, long.class, float.class, boolean.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!bind(pass, shader, proj, light)) return false;
                        draw.invokeExact(view, basis, proj, t, t, sub, true);
                        return true;
                    };
                }
                case 12 -> {
                    asset = Stellar2Renderer.previewAsset();
                    var shader = field(Stellar2Renderer.class, "s", ShaderInstance.class);
                    var draw = effect(Stellar2Renderer.class, void.class, Stellar2Mesh.class, Stellar2Clock.Frame.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!begin(pass, shader, proj, light)) return false;
                        var phase = Stellar2Clock.frame(true, 0, 0, t, sub);
                        draw.invokeExact((Stellar2Mesh) asset.model(), view, phase, key, light, .04f, true);
                        return true;
                    };
                }
                case 13 -> {
                    asset = Sal4Renderer.previewAsset();
                    var idle = Sal4Site.State.idle();
                    var clock = new Sal4Site.State(idle.host().set(true, 0), idle.left(), idle.right());
                    paint = (pass, view, proj, light, t, sub, q) ->
                            Sal4Renderer.draw(pass, view, proj, light, clock, t + (double) sub, true);
                }
                case 14 -> {
                    asset = Dfe1Renderer.previewAsset();
                    var clock = Dfe1Clock.idle(0).set(true, (byte) 0, 0);
                    paint = (pass, view, proj, light, t, sub, q) ->
                            Dfe1Renderer.draw(pass, view, proj, light, clock, t, sub, true);
                }
                case 15 -> {
                    asset = Spc21Renderer.previewAsset();
                    var shader = field(Spc21Renderer.class, "s", ShaderInstance.class);
                    var draw = effect(Spc21Renderer.class, int.class, Spc21Mesh.class, Spc21Clock.Frame.class);
                    var clock = new Spc21Clock();
                    clock.paid(0);
                    clock.update(0, true);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!begin(pass, shader, proj, light)) return false;
                        clock.paid(t);
                        clock.update(t, true);
                        var phase = Spc21Clock.at(clock.motion(false), t, sub);
                        return (int) draw.invokeExact((Spc21Mesh) asset.model(), view, phase, key, light, .04f, true) > 0;
                    };
                }
                case 16 -> {
                    asset = NeutronAna2Renderer.previewAsset();
                    var shader = field(NeutronAna2Renderer.class, "s", ShaderInstance.class);
                    var frame = method(NeutronAna2Clock.class, "frame", NeutronAna2Clock.Frame.class,
                            boolean.class, long.class, int.class, long.class, float.class);
                    var draw = effect(NeutronAna2Renderer.class, void.class, NeutronAna2Mesh.class, NeutronAna2Clock.Frame.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!begin(pass, shader, proj, light)) return false;
                        var phase = (NeutronAna2Clock.Frame) frame.invokeExact(true, 0L, 0, t, sub);
                        draw.invokeExact((NeutronAna2Mesh) asset.model(), view, phase, key, light, .04f, true);
                        return true;
                    };
                }
                case 17, 18, 20 -> {
                    Spec spec = shot == 17 ? Spec.FUSION : shot == 18 ? Spec.STRIPPER : Spec.DRAGON;
                    asset = OrbitalRenderer.previewAsset(spec);
                    paint = orbital(spec);
                }
                case 19 -> {
                    asset = MeridianRenderer.RESIDENT;
                    var draw = method(MeridianRenderer.class, "draw", void.class, GiantMachinePass.class, Matrix4f.class,
                            Matrix4f.class, Matrix4f.class, float.class, long.class, float.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        draw.invokeExact(pass, view, basis, proj, light, t, sub);
                        return true;
                    };
                }
                case 21 -> {
                    asset = CausalityRenderer.RESIDENT;
                    var shader = field(CausalityRenderer.class, "shader", ShaderInstance.class);
                    var parts = field(CausalityRenderer.class, "parts", int.class);
                    var frame = method(CausalityRenderer.class, "bindFrame", void.class, Matrix4f.class, Matrix4f.class);
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!bind(pass, shader, proj, light)) return false;
                        frame.invokeExact(view, basis);
                        CausalityRenderer.RESIDENT.model().draw(view, proj, (int) parts.invokeExact(),
                                t, sub, 0, (byte) (t >= 70 ? 2 : 0), 70);
                        return true;
                    };
                }
                case 22 -> {
                    asset = HarmonyRenderer.RESIDENT;
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        var model = HarmonyRenderer.RESIDENT.model();
                        model.submitted = false;
                        HarmonyRenderer.draw(view, basis, proj, light, t, sub, 1, q);
                        return model.submitted;
                    };
                }
                case 23 -> {
                    asset = StellarVortexRenderer.RESIDENT;
                    var shader = field(StellarVortexRenderer.class, "shader", ShaderInstance.class);
                    var draw = method(StellarVortexRenderer.class, "draw", void.class, Matrix4f.class, Matrix4f.class,
                            float.class, int.class, int.class, Matrix4f.class);
                    var station = new Matrix4f().scale(-1, 1, -1);
                    var frame = new Matrix4f();
                    paint = (pass, view, proj, light, t, sub, q) -> {
                        if (!bind(pass, shader, proj, light)) return false;
                        draw.invokeExact(frame.set(view).mul(station), proj, t % 480 + sub, q, 64, station);
                        return true;
                    };
                }
                default -> throw new IllegalArgumentException("Unknown Afterlight shot " + shot);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Afterlight model binding failed for shot " + shot, e);
        }
    }

    private Paint orbital(Spec spec) throws ReflectiveOperationException {
        Object entry;
        try {
            Map<?, ?> machines = (Map<?, ?>) field(OrbitalRenderer.class, "MACHINES", Map.class).invokeExact();
            entry = machines.get(spec);
        } catch (Throwable cause) {
            throw failure(cause);
        }
        var type = entry.getClass();
        var lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
        var draw = lookup.findVirtual(type, "draw", MethodType.methodType(void.class, GiantMachinePass.class,
                Matrix4f.class, Matrix3f.class, Matrix4f.class, float.class, int.class, float.class,
                int.class, float.class)).bindTo(entry);
        var normal = new Matrix3f();
        return (pass, view, proj, light, t, sub, q) -> {
            float sample = (t % 160 + sub) * 1.2f;
            int passes = ((OrbitalModel) asset.model()).prepare(view, proj, 1, sample);
            if (passes == 0) return false;
            draw.invokeExact(pass, view, normal, proj, light, 1, sample, passes, 1f);
            return true;
        };
    }

    // Bind only our own renderer internals. Look up signatures once per shot; always
    // fetch the live shader and uniform locations so resource reloads cannot leave stale IDs.
    private static MethodHandle field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findStaticGetter(owner, name, type);
    }

    private static MethodHandle method(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findStatic(owner, name,
                MethodType.methodType(result, args));
    }

    private static MethodHandle effect(Class<?> owner, Class<?> result, Class<?> mesh, Class<?> frame)
            throws ReflectiveOperationException {
        return method(owner, "draw", result, mesh, Matrix4f.class, frame, Vector3f.class, float.class,
                float.class, boolean.class);
    }

    private boolean bind(GiantMachinePass scope, MethodHandle current, Matrix4f proj, float light) throws Throwable {
        var shader = (ShaderInstance) current.invokeExact();
        if (shader == null) return false;
        scope.bind(shader, asset.texture(0), proj, light);
        return true;
    }

    private static boolean begin(GiantMachinePass scope, MethodHandle current, Matrix4f proj, float light) throws Throwable {
        var shader = (ShaderInstance) current.invokeExact();
        if (shader == null) return false;
        scope.begin(shader, proj, light);
        return true;
    }

    private static RuntimeException failure(Throwable cause) {
        if (cause instanceof Error e) throw e;
        if (cause instanceof RuntimeException e) return e;
        return new IllegalStateException(cause);
    }

    public boolean prepare() {
        asset.preparePreview();
        return asset.complete() && !asset.failed();
    }

    public boolean draw(Matrix4f view, Matrix4f projection, float light, double time, int detail) {
        if (!prepare() || asset.model() == null) return false;
        long tick = (long) time;
        try (var pass = new GiantMachinePass()) {
            return paint.submit(pass, view, projection, light, tick, (float) (time - tick), detail);
        } catch (Throwable cause) {
            throw failure(cause);
        }
    }
}

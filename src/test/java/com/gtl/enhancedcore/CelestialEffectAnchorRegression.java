package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.config.ForeignMachineMixinPolicy;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig.Settings;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Actual dependency meshes, whole-cube clearance and compiled injector contracts; no game bootstrap. */
final class CelestialEffectAnchorRegression {
    private static int assertions;
    private static final String ADD = "com/gtladd/gtladditions/", CORE = "org/gtlcore/gtlcore/";
    private static final String MAIN = "com/gtl/enhancedcore/";
    private static final Path STRUCTURES = Path.of("src/main/resources/data/gtl_enhancedcore/structures/gtl");

    static int run() throws Exception {
        assertions = 0;
        var sizing = mainClass("common/structure/CelestialEffectSizing");
        double eyeScale = number(sizing, "EYE_SCALE"), astroScale = number(sizing, "ASTROGRAPH_SCALE");
        double heartRadius = number(sizing, "HEART_RADIUS");
        double heartFade = number(sizing, "HEART_FADE_RADIUS"), heartCull = number(sizing, "HEART_CULL_RADIUS");
        check(eyeScale == 2.75 && astroScale == 2.75, "Legacy effect scales only");
        check(heartRadius == 32 && heartFade == 1.25 && heartCull == 44, "Approved Heart shader/culling");
        int nearView = com.gtl.enhancedcore.common.structure.MachineViewRange.controllerDistance(8, 384, 256);
        int farView = com.gtl.enhancedcore.common.structure.MachineViewRange.controllerDistance(32, 384, 256);
        check(farView > nearView && farView > 512, "Renderer admission follows the active view and overhang");
        var spec = JsonParser.parseString(Files.readString(STRUCTURES.resolve("upgrades_20261102.json"))).getAsJsonObject();
        cavity(spec, "eye_of_harmony", new int[]{112,112,112}, new int[]{0,111,-112}, 35.5);
        // AA-1 moved its working center up 90 and inward 95. Validate the actual
        // 321 x 213 x 191 pattern, not a stale transform from the prototype.
        var astroSpec = spec.getAsJsonObject("arcanic_astrograph");
        check("AA-1".equals(astroSpec.get("sourceRevision").getAsString())
                        && astroSpec.get("diamondOreMarkers").getAsInt() == 288
                        && "[321,213,191]".equals(astroSpec.getAsJsonArray("size").toString()),
                "AA-1 dimensions and 288 hatch positions");
        check(cavity(spec, "arcanic_astrograph", new int[]{160,100,95}, new int[]{0,90,-95}, 56) == 56.5,
                "AA-1 nearest occupied cube to working center");
        var astroShell = mainClass("common/structure/AstrographShell");
        check(number(astroShell, "HEIGHT") == 90 && number(astroShell, "DEPTH") == -95,
                "AA-1 rotated placement agrees with the pattern");
        check(!spec.has("heart_of_the_universe"), "Heart retains its ADD geometry");
        try (var core = new ZipFile(UpstreamPreviewContractRegression.implementationJar("gtlcore-").toFile()); var add = new ZipFile(UpstreamPreviewContractRegression.implementationJar("gtladditions-").toFile())) {
            var eye = read(core, CORE + "client/renderer/machine/EyeOfHarmonyRenderer");
            check(calls(method(eye, "render"), "com/mojang/blaze3d/vertex/PoseStack", "m_85837_") == 1, "Eye has one parent translation");
            for (String child : Set.of("renderStar", "renderOrbitObjects", "renderOuterSpaceShell"))
                check(calls(method(eye, "render"), eye.name, child) == 1, "Eye preserves " + child);
            check(method(eye, "renderOrbitObjects").desc.equals("(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;DDD)V"),
                    "Eye redundant child anchor uses exact float/Pose/Buffer/DDD descriptor");
            var astro = read(add, ADD + "client/render/machine/ArcanicAstrographRender");
            check(calls(method(astro, "render"), astro.name, "center") == 1
                    && calls(method(astro, "shouldRender"), astro.name, "center") == 1
                    && method(astro, "center").desc.equals("(Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/Vec3;"), "Astrograph center invocation");
            var trait = read(add, ADD + "common/machine/trait/AstralArrayCompressionTrait");
            check(method(trait, "getCompressionCenter").desc.equals("()Lnet/minecraft/world/phys/Vec3;"), "Independent collection center descriptor");
            check(trait.methods.stream().filter(m -> m.name.equals("getMachine") && m.desc.equals("()L" + ADD
                    + "common/machine/multiblock/controller/ArcanicAstrograph;")).count() == 1, "Collection covariant Shadow getter");
            var renderer = read(add, ADD + "client/render/machine/HeartOfTheUniverseRenderer");
            var heart = method(renderer, "starOffset");
            check(heart.desc.equals("(Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/Vec3;")
                    && calls(method(renderer, "render"), renderer.name, "starOffset") == 1
                    && calls(method(renderer, "shouldRender"), renderer.name, "starOffset") == 1,
                    "Heart rendering and culling use the same offset");
            check(calls(heart, ADD + "utils/CommonUtils", "getRotatedRenderPosition") == 1
                    && constants(heart).containsAll(Set.of(36D,-39D)), "Heart original center remains unscaled");
            var uniforms = method(read(add, ADD + "client/render/machine/heart/HeartBlackHoleRenderer$HeartVolumeUniforms"), "applyVolumePass");
            check(uniforms.desc.equals("(F)V") && constants(uniforms).containsAll(Set.of(29F,1.25F))
                    && calls(uniforms, "com/mojang/blaze3d/shaders/Uniform", "m_5985_") == 4, "Heart real scalar uniform path");
            hooks(core, add);
            heartMaterials(add);
        }
        String anchors = Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/structure/CelestialEffectAnchors.java"));
        check(anchors.contains("fromControllerOrigin(machine, HarmonyShell.HEIGHT, HarmonyShell.DEPTH)") && anchors.contains("fromControllerOrigin(machine, -55, -91)") && anchors.contains("fromControllerOrigin(machine, AstrographShell.HEIGHT, AstrographShell.DEPTH)")
                        && anchors.contains("fromControllerOrigin(machine, 0, -16)"),
                "EH-2 and AA-1 blueprint anchor vectors and legacy fallbacks retained");
        var shell = mainClass("common/structure/HarmonyShell");
        check(number(shell, "HEIGHT") == 111 && number(shell, "DEPTH") == -112 && number(shell, "HALF_SIZE") == 112.5, "EH-2 rotated placement and bounds");
        check(anchors.contains("enhanced$chamberOffset(") && anchors.contains("machine.isFlipped()"), "Actual GTCEu front/up/flip transform retained");
        return assertions;
    }
    private static void heartMaterials(ZipFile add) throws Exception {
        var shaders = read(add, ADD + "client/render/machine/heart/HeartBlackHoleShaders");
        var materials = new ArrayList<String>();
        String material = null;
        for (var instruction : method(shaders, "register").instructions) {
            if (instruction instanceof FieldInsnNode field && field.owner.equals(shaders.name)
                    && field.desc.equals("Lnet/minecraft/resources/ResourceLocation;")) material = field.name;
            if (instruction instanceof LdcInsnNode literal && literal.cst instanceof String id
                    && id.startsWith("gtladditions_heart_layer_")) material = id;
            if (instruction instanceof MethodInsnNode call && call.owner.equals(ADD + "client/RenderUtils")
                    && call.name.equals("registerShader")) {
                String factory = "HAND_MASK_SHADER_ID".equals(material) ? "Lkotlin/jvm/functions/Function0;"
                        : "Lcom/mojang/blaze3d/vertex/VertexFormat;";
                check(call.desc.equals("(Lnet/minecraftforge/client/event/RegisterShadersEvent;"
                        + "Lnet/minecraft/resources/ResourceLocation;" + factory + "Lkotlin/jvm/functions/Function1;)V"),
                        "Native Heart shader registration overload for " + material);
                materials.add(material);
                material = null;
            }
        }
        check(materials.equals(List.of("VOLUME_SHADER_ID", "DOWNSAMPLE_SHADER_ID", "BLUR_SHADER_ID",
                "COMPOSITE_SHADER_ID", "HAND_MASK_SHADER_ID", "gtladditions_heart_layer_copy",
                "gtladditions_heart_layer_depth", "gtladditions_heart_layer_resolve")), "Native Heart shader order");
    }

    private static double cavity(JsonObject manifest, String name, int[] center, int[] delta, double effectRadius) throws Exception {
        var metadata = manifest.getAsJsonObject(name);
        var dimensions = metadata.getAsJsonArray("size"); var controller = metadata.getAsJsonArray("controllerPosition");
        for (int i = 0; i < 3; i++) check(controller.get(i).getAsInt() + delta[i] == center[i], name + " center axis " + i);
        double nearest2 = Double.POSITIVE_INFINITY; int controllers = 0, solids = 0;
        try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(
                STRUCTURES.resolve(name + ".pattern.gz"))), StandardCharsets.US_ASCII))) {
            String[] header = reader.readLine().split(" ");
            int w = Integer.parseInt(header[0]), h = Integer.parseInt(header[1]), d = Integer.parseInt(header[2]);
            check(w == dimensions.get(0).getAsInt() && h == dimensions.get(1).getAsInt() && d == dimensions.get(2).getAsInt(), name + " dimensions");
            for (int z = 0; z < d; z++) for (int y = 0; y < h; y++) {
                String row = reader.readLine(); check(row != null && row.length() == w, name + " complete untrimmed row " + z + "/" + y);
                for (int x = 0; x < w; x++) {
                    char symbol = row.charAt(x);
                    if (symbol == '@') { controllers++; check(x == controller.get(0).getAsInt() && y == controller.get(1).getAsInt()
                            && z == controller.get(2).getAsInt(), name + " controller position"); }
                    if (symbol == ' ') continue;
                    solids++;
                    // Complete unit cube clearance, with the half-block center offset canceled on both sides.
                    double dx = Math.max(Math.abs(x-center[0])-.5,0), dy = Math.max(Math.abs(y-center[1])-.5,0), dz = Math.max(Math.abs(z-center[2])-.5,0);
                    double distance2 = dx*dx + dy*dy + dz*dz; nearest2 = Math.min(nearest2,distance2);
                    check(distance2 > effectRadius*effectRadius, name + " fixed cube outside optical sphere at " + x + "," + y + "," + z);
                }
            }
            check(reader.readLine() == null && controllers == 1 && solids > 0, name + " full pattern and unique controller");
        }
        check(effectRadius*effectRadius < nearest2, name + " opaque/compact visual envelope fits");
        return Math.sqrt(nearest2);
    }

    private static void hooks(ZipFile core, ZipFile add) throws Exception {
        var config = JsonParser.parseString(Files.readString(Path.of("src/main/resources/gtl_enhancedcore.mixins.json"))).getAsJsonObject();
        Set<String> common = new HashSet<>(),client = new HashSet<>();
        config.getAsJsonArray("mixins").forEach(v -> common.add(v.getAsString())); config.getAsJsonArray("client").forEach(v -> client.add(v.getAsString()));
        for (String retired : List.of("gtladditions.client.ArcanicAstrographEffectAnchorMixin",
                "gtladditions.client.ArcanicAstrographStarAnchorMixin", "gtladditions.ArcanicAstrographCollectionAnchorMixin",
                "gtladditions.client.HeartOfTheUniverseEffectSizeMixin", "gtladditions.client.HeartOfTheUniverseEffectBoundsMixin",
                "gtladditions.client.HeartOfTheUniverseShaderMixin"))
            check(!common.contains(retired) && !client.contains(retired), retired + " leaves ADD rendering and collection native");
        for (String name : List.of("gtlcore.client.EyeOfHarmonyEffectAnchorMixin", "gtlcore.client.CelestialEffectViewDistanceMixin")) {
            check(client.contains(name) && !common.contains(name),name + " exact client/common side");
            for (boolean structures : new boolean[]{false,true}) for (boolean enhancements : new boolean[]{false,true})
                check(ForeignMachineMixinPolicy.shouldApply(new Settings(structures,enhancements),MAIN.replace('/','.') + "mixin." + name) == structures,name + " structure switch ownership");
            var mixin = mainClass("mixin/" + name.replace('.','/'));
            var declaration = annotations(mixin.visibleAnnotations,mixin.invisibleAnnotations).stream().filter(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")).findFirst().orElseThrow();
            var targets = (List<?>) value(declaration,"targets"); check(targets != null && !targets.isEmpty(),name + " compiled target");
            for (Object targetName : targets) {
                String target = targetName.toString().replace('.','/'); var upstream = read(target.startsWith(CORE) ? core : add,target); int injected = 0;
                for (var handler : mixin.methods) for (var annotation : annotations(handler.visibleAnnotations,handler.invisibleAnnotations)) {
                    if (!(value(annotation,"method") instanceof List<?> selectors)) continue;
                    injected++; check(!annotation.desc.endsWith("ModifyArgs;"),name + " avoids synthetic Args module classes");
                    var selected = new ArrayList<MethodNode>();
                    for (Object selector : selectors) {
                        String text = selector.toString(); var matching = upstream.methods.stream().filter(m -> text.equals(m.name) || text.equals(m.name+m.desc)).toList();
                        check(matching.size() == 1,name + " exact native method " + target + ":" + text); selected.addAll(matching);
                    }
                    for (var at : nested(value(annotation,"at"))) {
                        if (!(value(at,"target") instanceof String signature) || !signature.startsWith("L")) continue;
                        int split = signature.indexOf(';'); String owner = signature.substring(1,split),member = signature.substring(split+1); int count = 0;
                        for (var method : selected) for (var insn : method.instructions)
                            if (insn instanceof MethodInsnNode call && call.owner.equals(owner) && (call.name+call.desc).equals(member)) count++;
                        check(count > 0,name + " exact invocation " + signature);
                    }
                    for (var constant : nested(value(annotation,"constant"))) for (String kind : List.of("floatValue","doubleValue","intValue")) {
                        Object expected = value(constant,kind);
                        if (expected != null) check(selected.stream().anyMatch(m -> constants(m).contains(expected)),name + " exact native constant " + expected);
                    }
                }
                check(injected > 0,name + " compiled injectors cover " + target);
            }
        }
    }
    private static ClassNode mainClass(String name) throws Exception {
        try (var input=CelestialEffectAnchorRegression.class.getClassLoader().getResourceAsStream(MAIN+name+".class")) {
            if (input==null) throw new AssertionError("Missing compiled production class "+name);
            var node=new ClassNode(); new ClassReader(input).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES); return node;
        }
    }
    private static ClassNode read(ZipFile jar,String name) throws Exception {
        try (var input=jar.getInputStream(jar.getEntry(name+".class"))) { var node=new ClassNode(); new ClassReader(input).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES); return node; }
    }
    private static double number(ClassNode node,String name) { return ((Number)node.fields.stream().filter(f -> f.name.equals(name)).findFirst().orElseThrow().value).doubleValue(); }
    private static MethodNode method(ClassNode node,String name) { return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow(); }
    private static int calls(MethodNode method,String owner,String name) { int count=0; for(var i:method.instructions) if(i instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)) count++; return count; }
    private static Set<Object> constants(MethodNode method) { var values=new HashSet<>(); for(var i:method.instructions) if(i instanceof LdcInsnNode ldc) values.add(ldc.cst); return values; }
    @SafeVarargs private static List<AnnotationNode> annotations(List<AnnotationNode>... sources) { var result=new ArrayList<AnnotationNode>(); for(var s:sources) if(s!=null) result.addAll(s); return result; }
    private static Object value(AnnotationNode annotation,String key) { if(annotation.values!=null) for(int i=0;i<annotation.values.size();i+=2) if(annotation.values.get(i).equals(key)) return annotation.values.get(i+1); return null; }
    private static List<AnnotationNode> nested(Object value) { if(value instanceof AnnotationNode n) return List.of(n); if(value instanceof List<?> list) return list.stream().filter(AnnotationNode.class::isInstance).map(AnnotationNode.class::cast).toList(); return List.of(); }
    private static void check(boolean valid,String message) { if(!valid) throw new AssertionError(message); assertions++; }
}

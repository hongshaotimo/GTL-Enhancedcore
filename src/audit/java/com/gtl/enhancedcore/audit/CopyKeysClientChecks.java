package com.gtl.enhancedcore.audit;

import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.CopyKeysConfig;
import com.gtl.enhancedcore.client.copy.CopyKeysClient;
import com.gtl.enhancedcore.client.copy.RecipeClipboard;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Client-thread checks against the live JEI catalogue; never writes configuration files. */
public final class CopyKeysClientChecks {
    private CopyKeysClientChecks() {}

    public static Map<String, Object> run() throws Exception {
        var mc = Minecraft.getInstance();
        require(mc.isSameThread() && mc.player != null && PreviewJeiAudit.runtime != null,
                "Connected client thread and initialized JEI required");
        Field itemFlag = field(CopyKeysConfig.class, "copyItemId");
        Field fluidFlag = field(CopyKeysConfig.class, "copyFluidId");
        Field liveFlag = field(CopyKeysConfig.class, "liveGenerateRecipe");
        Field hoveredItem = field(CopyKeysClient.class, "hoveredItem");
        Field hoveredFluid = field(CopyKeysClient.class, "hoveredFluid");
        Object oldItem = itemFlag.get(null), oldFluid = fluidFlag.get(null), oldLive = liveFlag.get(null);
        Object oldHoveredItem = hoveredItem.get(null), oldHoveredFluid = hoveredFluid.get(null);
        String clipboard = mc.keyboardHandler.getClipboard();
        try {
            creativeAcceleration();
            var copyId = CopyKeysClient.class.getDeclaredMethod("handleCopyId");
            copyId.setAccessible(true);
            hoveredItem.set(null, ItemStack.EMPTY);
            hoveredFluid.set(null, new FluidStack(Fluids.WATER, 1000));
            itemFlag.set(null, false); fluidFlag.set(null, true);
            mc.keyboardHandler.setClipboard("copy-keys-audit");
            copyId.invoke(null);
            require(mc.keyboardHandler.getClipboard().equals("\"minecraft:water\""),
                    "Enabled fluid copy must work while item copy is disabled");
            itemFlag.set(null, true); fluidFlag.set(null, false);
            mc.keyboardHandler.setClipboard("copy-keys-audit");
            copyId.invoke(null);
            require(mc.keyboardHandler.getClipboard().equals("copy-keys-audit"),
                    "Disabled fluid copy must not fall through the item switch");

            GTRecipe displayed = null;
            for (var category : PreviewJeiAudit.runtime.getRecipeManager().createRecipeCategoryLookup().get().toList()) {
                if (!GTRecipeWrapper.class.isAssignableFrom(category.getRecipeType().getRecipeClass())) continue;
                displayed = firstRecipe(category);
                if (displayed != null) break;
            }
            require(displayed != null, "No real GT recipe found in the JEI catalogue");
            liveFlag.set(null, true);
            var json = JsonParser.parseString(RecipeClipboard.toJson(null, displayed.getId(), displayed)).getAsJsonObject();
            require(json.get("_id").getAsString().equals(displayed.getId().toString())
                            && json.get("duration").getAsInt() == displayed.duration
                            && json.get("gt_recipe_type").getAsString().equals(displayed.recipeType.registryName.toString())
                            && json.has("inputs"),
                    "Serverless export lost the actual displayed JEI recipe");
            require(RecipeClipboard.toJson(null, displayed.getId(), null) == null,
                    "Missing live recipe must retain the failure result");
            liveFlag.set(null, false);
            require(RecipeClipboard.toJson(null, displayed.getId(), displayed) == null,
                    "Live-generation switch must still disable serverless generation");
            return Map.of("creativeAccelerationFormula", true, "itemOffFluidOn", true, "itemOnFluidOff", true,
                    "serverlessJeiRecipe", displayed.getId().toString(), "missingAndDisabledRemainFailures", true);
        } finally {
            itemFlag.set(null, oldItem); fluidFlag.set(null, oldFluid); liveFlag.set(null, oldLive);
            hoveredItem.set(null, oldHoveredItem); hoveredFluid.set(null, oldHoveredFluid);
            mc.keyboardHandler.setClipboard(clipboard);
        }
    }

    private static <T> GTRecipe firstRecipe(IRecipeCategory<T> category) {
        return PreviewJeiAudit.runtime.getRecipeManager().createRecipeLookup(category.getRecipeType()).get()
                .filter(GTRecipeWrapper.class::isInstance).map(GTRecipeWrapper.class::cast)
                .map(wrapper -> wrapper.recipe).filter(recipe -> !recipe.inputs.isEmpty()).findFirst().orElse(null);
    }

    // The non-wireless creative handler now lives in the core Mixin. Read its class resource
    // without loading a Mixin as a normal class or touching the player's machine.
    private static void creativeAcceleration() throws Exception {
        var node = new ClassNode();
        try (var in = GTLEnhancedcore.class.getResourceAsStream("mixin/gtlcore/C2TimeAccelerationMixin.class")) {
            require(in != null, "Missing creative time-twister Mixin");
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var handler = node.methods.stream().filter(m -> m.name.equals("enhancedcore$twist")).findFirst()
                .orElseThrow(() -> new AssertionError("Missing time-twister handler"));
        var code = Arrays.stream(handler.instructions.toArray())
                .filter(i -> i.getOpcode() >= 0).toList();
        // The same ServerPlayer method has Mojang and SRG names in development and release.
        require(code.size() >= 6 && code.get(0) instanceof VarInsnNode flag
                        && flag.getOpcode() == Opcodes.ILOAD && flag.var == 2
                        && code.get(1) instanceof JumpInsnNode wireless && wireless.getOpcode() == Opcodes.IFNE
                        && code.get(3) instanceof MethodInsnNode test
                        && test.owner.equals("net/minecraft/server/level/ServerPlayer")
                        && (test.name.equals("isCreative") || test.name.equals("m_7500_")) && test.desc.equals("()Z")
                        && code.get(4) instanceof JumpInsnNode creative && creative.getOpcode() == Opcodes.IFNE
                        && creative.label == wireless.label && code.get(5).getOpcode() == Opcodes.RETURN,
                "Ordinary time-twister override must require creative mode");
        int guard = -1, setter = -1;
        for (int i = 0; i < code.size(); i++) {
            if (logicCall(code.get(i), "isWorking", "()Z")) guard = i;
            if (logicCall(code.get(i), "setProgress", "(I)V")) {
                require(setter < 0, "Ambiguous creative progress assignment");
                setter = i;
            }
        }
        require(guard > 0 && setter > guard + 2 && code.get(guard + 1).getOpcode() == Opcodes.IFEQ,
                "Missing guarded creative progress assignment");
        var expression = code.subList(guard + 2, setter);
        require(code.get(guard - 1) instanceof VarInsnNode logic && logic.getOpcode() == Opcodes.ALOAD
                        && expression.stream().filter(op -> op.getOpcode() == Opcodes.ALOAD)
                                .allMatch(op -> ((VarInsnNode) op).var == logic.var),
                "Creative progress must use the working machine");
        require(progress(expression, 400, 350) == 380, "Creative acceleration must leave 20 ticks");
        require(progress(expression, 400, 390) == 390, "Creative acceleration must not rewind progress");
        require(progress(expression, 10, 0) == 0, "Short recipes must not acquire negative progress");
    }

    private static boolean logicCall(AbstractInsnNode op, String name, String desc) {
        return op instanceof MethodInsnNode m && m.getOpcode() == Opcodes.INVOKEVIRTUAL
                && m.owner.equals("com/gregtechceu/gtceu/api/machine/trait/RecipeLogic")
                && m.name.equals(name) && m.desc.equals(desc);
    }

    // Evaluate only the integer expression feeding RecipeLogic.setProgress. Unknown operations fail closed.
    private static int progress(List<AbstractInsnNode> expression, int duration, int progress) {
        var values = new ArrayDeque<Integer>();
        for (var op : expression) {
            if (op.getOpcode() == Opcodes.ALOAD) continue;
            if (logicCall(op, "getProgress", "()I")) values.push(progress);
            else if (logicCall(op, "getDuration", "()I")) values.push(duration);
            else if (op instanceof IntInsnNode n && n.getOpcode() == Opcodes.BIPUSH) values.push(n.operand);
            else if (op.getOpcode() == Opcodes.ISUB) {
                int right = values.pop();
                values.push(values.pop() - right);
            } else if (op instanceof MethodInsnNode m && m.getOpcode() == Opcodes.INVOKESTATIC
                    && m.owner.equals("java/lang/Math") && m.name.equals("max") && m.desc.equals("(II)I")) {
                values.push(Math.max(values.pop(), values.pop()));
            } else throw new AssertionError("Unexpected creative progress opcode " + op.getOpcode()
                    + (op instanceof MethodInsnNode m ? " " + m.owner + "." + m.name : ""));
        }
        require(values.size() == 1, "Expected one creative progress result");
        return values.pop();
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        var field = owner.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}

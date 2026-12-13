package com.gtl.enhancedcore.common.integration;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Add a separate index constructor without changing the normal GT/LDLib recipe GUI constructor. */
public final class GtRecipeIndexFactoryBinding {
    private static final String MIXIN = "com.gtl.enhancedcore.mixin.jei.IndexedGtRecipeFactoryMixin";
    private static final String WRAPPER = "com/gregtechceu/gtceu/integration/jei/recipe/GTRecipeWrapper";
    private static final String CATEGORY = "com/gregtechceu/gtceu/integration/jei/recipe/GTRecipeTypeCategory";
    private static final String RECIPE = "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;";
    private static final String WIDGET = "Lcom/lowdragmc/lowdraglib/gui/widget/Widget;";
    private static final String ROOT = "com/gtl/enhancedcore/client/gui/GtRecipeUiOwnership$IndexRoot";
    private static final String CTOR = "(" + RECIPE + ")V";
    private static final String FACTORY = "enhancedcore$indexEntry";
    private static final String FACTORY_DESC = "(" + RECIPE + ")L" + WRAPPER + ";";

    private GtRecipeIndexFactoryBinding() {}

    public static void bind(ClassNode target, String mixin) {
        if (!MIXIN.equals(mixin)) return;
        if (WRAPPER.equals(target.name)) {
            addFactory(target);
        } else if (CATEGORY.equals(target.name)) {
            bindRegistration(target);
        }
    }

    private static void addFactory(ClassNode target) {
        String initDesc = "(" + RECIPE + WIDGET + ")V";
        var init = new MethodNode(Opcodes.ACC_PRIVATE, "<init>", initDesc, null, null);
        var code = init.instructions;
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new VarInsnNode(Opcodes.ALOAD, 2));
        code.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, target.superName, "<init>", "(" + WIDGET + ")V", false));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new VarInsnNode(Opcodes.ALOAD, 1));
        code.add(new FieldInsnNode(Opcodes.PUTFIELD, WRAPPER, "recipe", RECIPE));
        code.add(new InsnNode(Opcodes.RETURN));
        init.maxLocals = 3;
        init.maxStack = 2;
        target.methods.add(init);

        var factory = new MethodNode(Opcodes.ACC_STATIC, FACTORY, FACTORY_DESC, null, null);
        code = factory.instructions;
        code.add(new TypeInsnNode(Opcodes.NEW, WRAPPER));
        code.add(new InsnNode(Opcodes.DUP));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new TypeInsnNode(Opcodes.NEW, ROOT));
        code.add(new InsnNode(Opcodes.DUP));
        code.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, ROOT, "<init>", "()V", false));
        code.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, WRAPPER, "<init>", initDesc, false));
        code.add(new InsnNode(Opcodes.ARETURN));
        factory.maxLocals = 1;
        factory.maxStack = 5;
        target.methods.add(factory);
    }

    private static void bindRegistration(ClassNode target) {
        var factory = new Handle(Opcodes.H_INVOKESTATIC, WRAPPER, FACTORY, FACTORY_DESC, false);
        int nativeSites = 0;
        int coreFactories = 0;
        int coreSites = 0;
        for (var method : target.methods) {
            if (method.name.equals("registerRecipes") && method.desc.equals("(Lmezz/jei/api/registration/IRecipeRegistration;)V")) {
                for (var instruction : method.instructions) {
                    if (!(instruction instanceof InvokeDynamicInsnNode lambda)) continue;
                    for (int i = 0; i < lambda.bsmArgs.length; i++) {
                        if (lambda.bsmArgs[i] instanceof Handle handle && handle.getTag() == Opcodes.H_NEWINVOKESPECIAL
                                && WRAPPER.equals(handle.getOwner()) && "<init>".equals(handle.getName())
                                && CTOR.equals(handle.getDesc())) {
                            lambda.bsmArgs[i] = factory;
                            nativeSites++;
                        }
                    }
                }
            } else if (method.name.endsWith("gtlcore$createTimedWrapper") && method.desc.equals(FACTORY_DESC)) {
                coreFactories++;
                for (var instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESPECIAL
                            || !WRAPPER.equals(call.owner) || !"<init>".equals(call.name) || !CTOR.equals(call.desc)) continue;
                    var arg = previousOpcode(call);
                    var dup = previousOpcode(arg);
                    var allocation = previousOpcode(dup);
                    if (arg.getOpcode() != Opcodes.ALOAD || dup.getOpcode() != Opcodes.DUP
                            || !(allocation instanceof TypeInsnNode type) || type.getOpcode() != Opcodes.NEW
                            || !WRAPPER.equals(type.desc)) {
                        throw new IllegalStateException("Unexpected GTLCore JEI recipe construction");
                    }
                    method.instructions.remove(allocation);
                    method.instructions.remove(dup);
                    method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, WRAPPER, FACTORY, FACTORY_DESC, false));
                    coreSites++;
                }
            }
        }
        if (nativeSites != 2 || coreSites != coreFactories) {
            throw new IllegalStateException("Unexpected JEI recipe factories: " + nativeSites + "/" + coreSites);
        }
    }

    private static AbstractInsnNode previousOpcode(AbstractInsnNode instruction) {
        var previous = instruction.getPrevious();
        while (previous.getOpcode() < 0) previous = previous.getPrevious();
        return previous;
    }
}

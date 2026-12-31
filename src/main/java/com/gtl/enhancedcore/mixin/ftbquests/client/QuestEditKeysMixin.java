package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.gtl.enhancedcore.client.quest.QuestAlignment;
import com.gtl.enhancedcore.client.quest.QuestCoordinate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Pair;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestPanel;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Movable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = QuestScreen.class, remap = false)
public abstract class QuestEditKeysMixin implements QuestAlignment.Editor {
    @Shadow @Final public QuestPanel questPanel;
    @Shadow @Final private List<Movable> selectedObjects;
    @Shadow private Chapter selectedChapter;
    @Shadow private boolean movingObjects;

    @Override
    public void enhancedcore$align(QuestAlignment cursor) {
        cursor.align(selectedChapter, selectedObjects, movingObjects);
    }

    // FTB normally rounds the cursor a second time on paste.
    @Inject(method = "getSnappedXY", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$pasteAtCursor(CallbackInfoReturnable<Pair<Double, Double>> cir) {
        cir.setReturnValue(((QuestAlignment.Cursor) questPanel).enhancedcore$position());
    }

    @ModifyConstant(method = "keyPressed", constant = @Constant(doubleValue = .1), require = 1)
    private double enhancedcore$fineStep(double original) {
        return .01;
    }

    @ModifyConstant(method = "keyPressed", constant = @Constant(doubleValue = .5), require = 1)
    private double enhancedcore$step(double original) {
        return .1;
    }

    @WrapOperation(method = "moveSelectedQuests", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/Movable;move(Ldev/ftb/mods/ftbquests/quest/Chapter;DD)V"),
            require = 1, remap = false)
    private void enhancedcore$stepExactly(Movable object, Chapter chapter, double x, double y, Operation<Void> original,
                                          @Local(argsOnly = true, ordinal = 0) double dx,
                                          @Local(argsOnly = true, ordinal = 1) double dy) {
        original.call(object, chapter, QuestCoordinate.offset(object.getX(), dx), QuestCoordinate.offset(object.getY(), dy));
    }
}

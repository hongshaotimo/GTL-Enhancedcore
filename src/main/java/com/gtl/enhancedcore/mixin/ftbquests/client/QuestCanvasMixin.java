package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.gtl.enhancedcore.client.quest.QuestAlignment;
import com.gtl.enhancedcore.client.quest.QuestCoordinate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Pair;
import dev.ftb.mods.ftblibrary.ui.Theme;
import dev.ftb.mods.ftblibrary.ui.Widget;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestButton;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestPanel;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Movable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = QuestPanel.class, remap = false)
public abstract class QuestCanvasMixin implements QuestAlignment.Cursor {
    @Shadow @Final private QuestScreen questScreen;
    @Shadow private double questMinX;
    @Shadow private double questMinY;
    @Shadow protected double questX;
    @Shadow protected double questY;

    // In 2001.4.22 the first four doubles are the canvas span and scroll origin, then the raw
    // cursor. This call is inside canEdit(), after grid rounding and before drawing the ghost.
    @Inject(method = "draw", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/client/gui/quests/QuestPanel;drawStatusBar(Lnet/minecraft/client/gui/GuiGraphics;Ldev/ftb/mods/ftblibrary/ui/Theme;Lcom/mojang/blaze3d/vertex/PoseStack;)V"), require = 1)
    private void enhancedcore$positionCursor(GuiGraphics gui, Theme theme, int x, int y, int w, int h,
                                              CallbackInfo ci, @Local(ordinal = 4) double rawX,
                                              @Local(ordinal = 5) double rawY) {
        if (Screen.hasAltDown() && !Screen.hasShiftDown()) return;
        double size = questScreen.getQuestButtonSize();
        double stride = size + questScreen.getQuestButtonSpacing();
        var cursor = new QuestAlignment(rawX, rawY, stride);
        if (!Screen.hasShiftDown()) ((QuestAlignment.Editor) questScreen).enhancedcore$align(cursor);
        questX = cursor.x();
        questY = cursor.y();
        cursor.guides(gui, questScreen.getMouseX(), questScreen.getMouseY(), stride, size);
    }

    @Override
    public Pair<Double, Double> enhancedcore$position() {
        return Pair.of(questX, questY);
    }

    @WrapOperation(method = "mousePressed", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/Movable;move(Ldev/ftb/mods/ftbquests/quest/Chapter;DD)V"),
            require = 1, remap = false)
    private void enhancedcore$placeSelection(Movable object, Chapter chapter, double x, double y,
                                             Operation<Void> original, @Local(ordinal = 0) double minX,
                                             @Local(ordinal = 1) double minY) {
        original.call(object, chapter, QuestCoordinate.translate(object.getX(), minX, questX),
                QuestCoordinate.translate(object.getY(), minY, questY));
    }

    @ModifyConstant(method = "drawStatusBar", constant = @Constant(stringValue = "Cursor: [%+.2f, %+.2f]"), require = 1)
    private String enhancedcore$showCursorPrecision(String original) {
        return "X %+.4f   Y %+.4f";
    }

    // FTB draws each connection from (left + width / 2, top + height / 2). Snap that center
    // once, before rounding the two radii, so different node sizes can't tilt a straight line.
    @WrapOperation(method = "alignWidgets", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftblibrary/ui/Widget;setPosAndSize(IIII)Ldev/ftb/mods/ftblibrary/ui/Widget;"),
            require = 1, remap = false)
    private Widget enhancedcore$centerNode(Widget widget, int left, int top, int width, int height,
                                           Operation<Widget> original, @Local(ordinal = 0) double size,
                                           @Local(ordinal = 1) double spacing) {
        if (!(widget instanceof QuestButton button)) return original.call(widget, left, top, width, height);
        var p = button.getPosition();
        int cx = (int) Math.round((p.x() - questMinX) * (size + spacing));
        int cy = (int) Math.round((p.y() - questMinY) * (size + spacing));
        int rx = Math.max(1, (int) Math.round(size * p.w() / 2));
        int ry = Math.max(1, (int) Math.round(size * p.h() / 2));
        return original.call(widget, cx - rx, cy - ry, 2 * rx, 2 * ry);
    }
}

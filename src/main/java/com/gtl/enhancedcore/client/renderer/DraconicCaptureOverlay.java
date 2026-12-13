package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** Private event-horizon effect. It overlays the finished image; it never samples or distorts the scene. */
final class DraconicCaptureOverlay {
    private static final int SIDES = 72;
    private static final float[] COS = new float[SIDES + 1], SIN = new float[SIDES + 1];

    static {
        for (int i = 0; i <= SIDES; i++) {
            float angle = i * Mth.TWO_PI / SIDES;
            COS[i] = Mth.cos(angle);
            SIN[i] = Mth.sin(angle);
        }
    }

    private DraconicCaptureOverlay() {}

    static void draw(GuiGraphics gui, float age, float motion) {
        var layer = RenderType.guiOverlay();
        float x = gui.guiWidth() * .5F, y = gui.guiHeight() * .5F;
        if (age >= 110) {
            gui.fill(layer, 0, 0, gui.guiWidth(), gui.guiHeight(), 0xFF000000);
            gui.flush();
            return;
        }
        var vertices = gui.bufferSource().getBuffer(layer);
        var pose = gui.pose().last().pose();
        float focus = ease(3, 92, age);
        float aperture = Mth.lerp(focus, .92F, .46F);
        int edge = alpha(0x110408, .55F * focus), dark = alpha(0x030105, .85F * focus);
        ring(vertices, pose, x, y, x, y, aperture, 1, 0, edge);
        ring(vertices, pose, x, y, x, y, 1, 1.28F, edge, dark);
        ring(vertices, pose, x, y, x, y, 1.28F, 1.44F, dark, dark);

        float streaks = ease(18, 85, age) * (1 - ease(91, 103, age)) * (.35F + .65F * motion);
        if (streaks > .001F) filaments(vertices, pose, x, y, age, streaks);

        if (age > 82) {
            float closing = ease(82, 105, age);
            float radius = Mth.lerp(closing, .88F, .015F);
            float feather = Mth.lerp(closing, .09F, .012F);
            int black = alpha(0, ease(82, 100, age));
            float far = (float) Math.hypot(x, y) / y + .03F;
            ring(vertices, pose, x, y, y, y, radius, radius + feather, 0, black);
            ring(vertices, pose, x, y, y, y, radius + feather, far, black, black);
            float ember = ease(86, 99, age) * (1 - ease(100, 107, age));
            int rim = alpha(0xFF6C46, .75F * ember);
            ring(vertices, pose, x, y, y, y, Math.max(0, radius - .024F), radius, 0, rim);
            ring(vertices, pose, x, y, y, y, radius, radius + .042F, rim, 0);
            float seal = ease(104, 110, age);
            if (seal > 0) ring(vertices, pose, x, y, y, y, 0, radius + feather, alpha(0, seal), alpha(0, seal));
        }
        gui.flush();
    }

    private static void filaments(VertexConsumer out, Matrix4f pose, float x, float y, float age, float opacity) {
        float t = Mth.clamp(age / 100, 0, 1);
        for (int i = 0; i < 28; i++) {
            float seed = i * .618034F;
            float travel = seed - (.30F*t + 1.36F*t*t) * (.82F + (i % 7) * .05F);
            float f = travel - Mth.floor(travel);
            float head = .34F + f * .95F;
            float length = (.08F + .22F*t) * (.72F + (i % 5) * .13F);
            float angle = i * 2.399963F + .38F * t + .42F * f;
            float life = ease(0, .14F, f) * (1 - ease(.83F, 1, f));
            int color = i % 5 == 0 ? 0xFF9858 : 0xE03632;
            for (int j = 0; j < 5; j++) {
                float a = j / 5F, b = (j + 1) / 5F;
                int start = alpha(color, opacity*life*pulse(a)), end = alpha(color, opacity*life*pulse(b));
                filamentPoint(out, pose, x, y, head, length, angle, a, 1, start);
                filamentPoint(out, pose, x, y, head, length, angle, b, 1, end);
                filamentPoint(out, pose, x, y, head, length, angle, b, -1, end);
                filamentPoint(out, pose, x, y, head, length, angle, a, -1, start);
            }
        }
    }

    private static float pulse(float along) {
        return ease(0, .22F, along) * (1 - ease(.28F, 1, along)) * .73F;
    }

    private static void filamentPoint(VertexConsumer out, Matrix4f pose, float x, float y, float head, float length,
                                      float angle, float along, int side, int color) {
        float radius = head + length * along;
        float theta = angle + (radius - head) * .63F + side * (.0018F + pulse(along) * .003F);
        point(out, pose, x + Mth.cos(theta)*x*radius, y + Mth.sin(theta)*y*radius, color);
    }

    private static void ring(VertexConsumer out, Matrix4f pose, float x, float y, float rx, float ry,
                             float r0, float r1, int inside, int outside) {
        for (int i = 0; i < SIDES; i++) {
            int j = i + 1;
            point(out, pose, x + rx*r0*COS[i], y + ry*r0*SIN[i], inside);
            point(out, pose, x + rx*r0*COS[j], y + ry*r0*SIN[j], inside);
            point(out, pose, x + rx*r1*COS[j], y + ry*r1*SIN[j], outside);
            point(out, pose, x + rx*r1*COS[i], y + ry*r1*SIN[i], outside);
        }
    }

    private static void point(VertexConsumer out, Matrix4f pose, float x, float y, int color) {
        out.vertex(pose, x, y, 0).color(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24).endVertex();
    }

    private static int alpha(int rgb, float amount) { return Math.round(255 * Mth.clamp(amount, 0, 1)) << 24 | rgb; }

    static float ease(float a, float b, float value) {
        float t = Mth.clamp((value - a) / (b - a), 0, 1);
        return t*t*(3 - 2*t);
    }
}

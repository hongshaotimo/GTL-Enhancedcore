package com.gtl.enhancedcore.common.machine.ore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Only the embedded ADD upgrade widget gets this view of the shared GUI buffer.
 * Keep its own slots, costs, conditions, ingredient lookup and server actions intact.
 */
final class OreTierGraphics extends GuiGraphics {
    OreTierGraphics(GuiGraphics source) {
        super(Minecraft.getInstance(), source.bufferSource());
        pose().last().pose().set(source.pose().last().pose());
        pose().last().normal().set(source.pose().last().normal());
    }

    private static int surface(int color) {
        return switch (color) {
            // Panel, bevel, recess and progress trough
            case 0xff2b2e31, 0xff222528, 0xff2c3035, 0xff202326 -> 0xffcbccd4;
            case 0xff44494e, 0xff3d4247, 0xff353a3f -> 0xfff2f2f2;
            case 0xff151719, 0xff121416, 0xff2b3035, 0xff1d2126 -> 0xff878fa5;
            case 0xff15171a, 0xff121417, 0xff111417, 0xff101214 -> 0xffadb0c4;
            case 0xff262b31, 0xff0d0f11, 0xff131517 -> 0xff696d88;
            case 0x38000000 -> 0x228387a0;
            // Cost cells
            case 0xff202428 -> 0xffbac0d0;
            case 0xff343940 -> 0xff949bb3;
            case 0xff4b535d -> 0xff546d91;
            case 0xff152721 -> 0xffb8d7ce;
            case 0xff39a37a, 0xff2a7a5b, 0xff4ce07f, 0xff34d5b8 -> 0xff417964;
            // Native tier indicator, selection and buttons
            case 0xff143832, 0xff103530 -> 0xffbadcff;
            case 0xff174b44 -> 0xff99d2fe;
            case 0xff2a8d7b, 0xff09211e -> 0xff546d91;
            case 0xff38d9bd -> 0xffe6f7ff;
            case 0xff1f2226 -> 0xffb4b6c4;
            case 0xff2e3236 -> 0xff9a9fb4;
            case 0xff3e4348 -> 0xff99d2fe;
            case 0xff575e65 -> 0xffcfd2e4;
            case 0xff1a1d20 -> 0xff707593;
            default -> color;
        };
    }

    private static int ink(int color) {
        return switch (color) {
            case 0xff4ce07f, 0xffa1f5be -> 0xff1c6348;
            case 0xff38d9bd, 0xff34d5b8, 0xff9cf6e4 -> 0xff245089;
            case 0xfff6b83b, 0xffffe299 -> 0xff804510;
            case 0xffff8080, 0xffffb0b0 -> 0xff8b232d;
            case 0xff707880, 0xff858e96 -> 0xff62657a;
            case 0xffa8b0b8 -> 0xff494960;
            default -> 0xff30303e;
        };
    }

    @Override
    public void fill(int x1, int y1, int x2, int y2, int color) {
        super.fill(x1, y1, x2, y2, surface(color));
    }

    @Override
    public void fillGradient(int x1, int y1, int x2, int y2, int top, int bottom) {
        // ADD draws the shell, tier buttons and inset wells with gradients.
        // Its wells also generate intermediate shades at runtime.
        int red = (top >> 16) & 255, green = (top >> 8) & 255;
        if (top == 0xff2b2e31 && bottom == 0xff222528) {
            super.fill(x1, y1, x2, y2, 0xffcbccd4);
        } else if (green > red + 14) {
            super.fillGradient(x1, y1, x2, y2, 0xffd5edff, 0xffa5d0f0);
        } else if (top == 0xff2e3236 || top == 0xff3e4348) {
            super.fillGradient(x1, y1, x2, y2, 0xffb4b9cb, 0xff9a9fb4);
        } else {
            super.fillGradient(x1, y1, x2, y2, 0xffa8adc2, 0xffbec2d2);
        }
    }

    @Override
    public int drawString(Font font, String name, int x, int y, int color, boolean shadow) {
        return super.drawString(font, name, x, y, ink(color), false);
    }

    @Override
    public int drawString(Font font, Component name, int x, int y, int color, boolean shadow) {
        return super.drawString(font, name, x, y, ink(color), false);
    }
}

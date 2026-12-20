package com.sfgame.client;

import com.sfgame.game.TeamSide;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class SFGameUi {
    static final int SURFACE = 0xD0151D29;
    static final int SURFACE_ALT = 0xD81B2433;
    static final int HOVER = 0xE826364D;
    static final int SELECTED = 0xD81E2F47;
    static final int BORDER = 0xFF2C394C;
    static final int BORDER_BRIGHT = 0xFF435873;
    static final int ACCENT = 0xFFF4C453;
    static final int ACCENT_DIM = 0x55F4C453;
    static final int TEXT = 0xFFEEF3FA;
    static final int MUTED = 0xFF93A2B8;
    static final int HOT = 0xFF5CE0A0;
    static final int DANGER = 0xFFFF7D7D;
    static final int INFO = 0xFF6FC8FF;
    static final int SHADOW = 0x50000000;

    private SFGameUi() {
    }

    static void card(GuiGraphics graphics, int x, int y, int right, int bottom, int accent) {
        graphics.fill(x + 1, y + 2, right + 1, bottom + 2, SHADOW);
        graphics.fill(x, y, right, bottom, SURFACE);
        graphics.fill(x, y, right, y + 1, 0x28FFFFFF);
        graphics.fill(x, y, x + 3, bottom, accent);
        outline(graphics, x, y, right, bottom, BORDER);
    }

    static void outline(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
    }

    static void sectionHeading(GuiGraphics graphics, Font font, Component title, int x, int y,
                               int color, boolean line) {
        graphics.fill(x, y - 1, x + 3, y + 9, color);
        String text = plain(title);
        graphics.drawString(font, text, x + 8, y, TEXT, true);
        if (line) {
            int start = x + 10 + font.width(text);
            if (start < x + 180) graphics.fill(start, y + 4, x + 180, y + 5, 0x442C394C);
        }
    }

    static String plain(Component component) {
        String value = component.getString();
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\u00A7' && i + 1 < value.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    static int teamColor(TeamSide side) {
        if (side == null) return MUTED;
        return switch (side) {
            case RED -> 0xFFFF6B6B;
            case BLUE -> 0xFF6FA8FF;
            case YELLOW -> 0xFFFFD166;
            case GREEN -> 0xFF66D98B;
            case NONE -> MUTED;
        };
    }

    static int colorFor(String colorKey) {
        if (colorKey == null) return TEXT;
        return switch (colorKey) {
            case "sfgame.ui.accent" -> ACCENT;
            case "sfgame.ui.hot" -> HOT;
            case "sfgame.ui.danger" -> DANGER;
            case "sfgame.ui.muted", "sfgame.ui.cold" -> MUTED;
            default -> TEXT;
        };
    }
}

package com.example.catmarket.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** 跟股市模组平板同一套皮肤：暗色玻璃渐变 + 金色描边 + 圆角。 */
public final class CatSkin {
    public static final int PANEL_W = 340;
    public static final int PANEL_H = 260;

    public static final int GOLD = 0xFFE7BC68;
    public static final int GOLD_TEXT = 0xFFF6DEA9;
    public static final int TEXT = 0xFFEDEFF3;
    public static final int SUB = 0xFF9FA7B3;
    public static final int MUTE = 0xFF6C7480;
    public static final int UP = 0xFF56D98D;
    public static final int DOWN = 0xFFFF6E6E;

    public static final int PANEL_TOP = 0xF2151A23;
    public static final int PANEL_BOT = 0xF206090E;
    public static final int PANEL_EDGE = 0x1FFFFFFF;
    public static final int HAIRLINE = 0x14FFFFFF;
    public static final int CARD_FILL = 0x0AFFFFFF;
    public static final int CARD_EDGE = 0x16FFFFFF;
    public static final int HOVER = 0x14FFFFFF;
    public static final int DIM = 0x6E000000;
    public static final int SURFACE = 0x0DFFFFFF;
    public static final int SURFACE_EDGE = 0x14FFFFFF;
    public static final int ZEBRA = 0x06FFFFFF;

    public static final int R_PANEL = 12;
    public static final int R_CARD = 10;
    public static final int R_BTN = 8;
    public static final int R_PILL = 7;

    private CatSkin() {
    }

    /** 画整块平板：投影、面板、顶栏凹槽、返回胶囊、两条发丝线、底部发丝线。 */
    public static void shell(GuiGraphics g, int x, int y, Font font, String title) {
        roundFill(g, x - 6, y + 6, x + PANEL_W + 6, y + PANEL_H + 12, 0x16000000, R_PANEL + 4);
        roundFill(g, x - 2, y + 3, x + PANEL_W + 2, y + PANEL_H + 5, 0x22000000, R_PANEL + 2);
        roundFill(g, x, y, x + PANEL_W, y + PANEL_H, PANEL_EDGE, R_PANEL);
        gradRound(g, x + 1, y + 1, x + PANEL_W - 1, y + PANEL_H - 1, PANEL_TOP, PANEL_BOT, R_PANEL - 1);
        g.fill(x + R_PANEL, y + 1, x + PANEL_W - R_PANEL, y + 2, 0x18FFFFFF);

        roundFill(g, x + 14, y + 11, x + 17, y + 23, GOLD, 2);
        g.drawString(font, title, x + 22, y + 13, TEXT, false);

        g.fill(x + 12, y + 30, x + PANEL_W - 12, y + 31, HAIRLINE);
        roundFill(g, x + 12, y + 34, x + PANEL_W - 12, y + 54, 0x0CFFFFFF, R_PANEL - 2);
        roundBorder(g, x + 12, y + 34, x + PANEL_W - 12, y + 54, 0x10FFFFFF, R_PANEL - 2);
        g.fill(x + 12, y + 58, x + PANEL_W - 12, y + 59, HAIRLINE);
        g.fill(x + 12, y + 244, x + PANEL_W - 12, y + 245, HAIRLINE);
    }

    public static void roundFill(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int r) {
        if (color == 0) return;
        int h = y1 - y0;
        if (h <= 0 || x1 <= x0) return;
        int rr = Math.max(0, Math.min(r, h / 2));
        if (rr == 0) {
            g.fill(x0, y0, x1, y1, color);
            return;
        }
        if (h > rr * 2) g.fill(x0, y0 + rr, x1, y1 - rr, color);
        for (int dy = 0; dy < rr; dy++) {
            int inset = rr - dy - 1;
            g.fill(x0 + inset, y0 + dy, x1 - inset, y0 + dy + 1, color);
        }
        for (int dy = 0; dy < rr; dy++) {
            int yy = y1 - rr + dy;
            g.fill(x0 + dy, yy, x1 - dy, yy + 1, color);
        }
    }

    public static void roundBorder(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int r) {
        if (color == 0) return;
        int h = y1 - y0;
        int w = x1 - x0;
        if (h <= 0 || w <= 0) return;
        int rr = Math.max(0, Math.min(r, Math.min(h, w) / 2));
        g.fill(x0 + rr, y0, x1 - rr, y0 + 1, color);
        g.fill(x0 + rr, y1 - 1, x1 - rr, y1, color);
        g.fill(x0, y0 + rr, x0 + 1, y1 - rr, color);
        g.fill(x1 - 1, y0 + rr, x1, y1 - rr, color);
        for (int dy = 0; dy < rr; dy++) {
            int inset = rr - dy - 1;
            g.fill(x0 + inset, y0 + dy, x0 + inset + 1, y0 + dy + 1, color);
            g.fill(x1 - inset - 1, y0 + dy, x1 - inset, y0 + dy + 1, color);
        }
        for (int dy = 0; dy < rr; dy++) {
            int yy = y1 - rr + dy;
            g.fill(x0 + dy, yy, x0 + dy + 1, yy + 1, color);
            g.fill(x1 - dy - 1, yy, x1 - dy, yy + 1, color);
        }
    }

    public static void gradRound(GuiGraphics g, int x0, int y0, int x1, int y1, int top, int bottom, int r) {
        int h = y1 - y0;
        if (h <= 0) return;
        int rr = Math.max(0, Math.min(r, h / 2));
        if (rr == 0) {
            g.fillGradient(x0, y0, x1, y1, top, bottom);
            return;
        }
        for (int dy = 0; dy < rr; dy++) {
            int inset = rr - dy - 1;
            g.fill(x0 + inset, y0 + dy, x1 - inset, y0 + dy + 1, lerp(top, bottom, frac(dy, h)));
        }
        if (h > rr * 2) {
            g.fillGradient(x0, y0 + rr, x1, y1 - rr, lerp(top, bottom, frac(rr, h)),
                    lerp(top, bottom, frac(h - rr - 1, h)));
        }
        for (int dy = 0; dy < rr; dy++) {
            int yy = y1 - rr + dy;
            g.fill(x0 + dy, yy, x1 - dy, yy + 1, lerp(top, bottom, frac(h - rr + dy, h)));
        }
    }

    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        roundFill(g, x, y, x + w, y + h, CARD_FILL, R_CARD);
        roundBorder(g, x, y, x + w, y + h, CARD_EDGE, R_CARD);
        g.fill(x + R_CARD, y + 1, x + w - R_CARD, y + 2, 0x0CFFFFFF);
    }

    public static void centered(GuiGraphics g, Font font, String text, int cx, int y, int color) {
        g.drawString(font, text, cx - font.width(text) / 2, y, color, false);
    }

    public static void right(GuiGraphics g, Font font, String text, int rightX, int y, int color) {
        g.drawString(font, text, rightX - font.width(text), y, color, false);
    }

    public static String clip(Font font, String text, int maxW) {
        if (text == null) return "";
        if (font.width(text) <= maxW) return text;
        // 二分找最长能放下的前缀：原来逐字缩短在长聊天里是 O(n²)，每帧都要扫一遍
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (font.width(text.substring(0, mid) + "…") <= maxW) lo = mid;
            else hi = mid - 1;
        }
        return lo <= 0 ? "…" : text.substring(0, lo) + "…";
    }

    private static float frac(int dy, int h) {
        return h <= 1 ? 0f : (float) dy / (h - 1);
    }

    private static int lerp(int c1, int c2, float t) {
        int a = (int) (((c1 >>> 24) & 0xFF) * (1 - t) + ((c2 >>> 24) & 0xFF) * t);
        int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int gg = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }
}

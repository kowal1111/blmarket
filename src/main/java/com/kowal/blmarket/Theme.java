package com.kowal.blmarket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Visual design tokens from bl-modern.ru + tactile gradient/bevel/glow button engine
 * and New Year / Winter atmosphere (3-layer snowfall, glowing garland, snow caps & icicles).
 */
public final class Theme {
    // ---- Core Surfaces (theme.css :root) ----
    public static final int BG_TOP        = 0xF2050A12;
    public static final int BG_MID        = 0xF6080E18; // --bg: #080e18
    public static final int BG_BOT        = 0xF80B1422;
    public static final int TOPBAR_BG     = 0xF50A101A; // rgba(10, 16, 26, 0.96)
    public static final int CARD_BG       = 0xFF0E1724; // --s1 over #080e18
    public static final int CARD_BG_BOT   = 0xFF0B131E;
    public static final int CARD_HOVER    = 0xFF152235;
    public static final int CARD_HOV_BOT  = 0xFF101A29;
    public static final int CARD_AUCTION  = 0xFF121C2B;
    public static final int WELL_BG       = 0xFF080F19; // #0b1320 inset inputs / icon wells
    public static final int WELL_HOVER    = 0xFF0E1828;
    public static final int PILL_BG       = 0xFF131E2E; // --s2
    public static final int PILL_HOVER    = 0xFF1B2B42; // --s3
    public static final int MODAL_VEIL    = 0xCC03080F; // rgba(3, 8, 15, 0.80)
    public static final int MODAL_BG      = 0xFF101A29; // .social-dialog #101a29
    public static final int DROPDOWN_BG   = 0xFF0E1827;

    // ---- Borders ----
    public static final int BORDER        = 0xFF1D2A3C;
    public static final int BORDER_HOVER  = 0xFF314763;
    public static final int BORDER_GOLD   = 0xFFF5CC00;
    public static final int BORDER_AUCT   = 0x8CF5CC00;

    // ---- Typography ----
    public static final int TEXT_WHITE    = 0xFFFFFFFF;
    public static final int TEXT_PRIMARY  = 0xFFDCE8F4;
    public static final int TEXT_MUTED    = 0xFF6E8DA6;
    public static final int TEXT_FAINT    = 0xFF4A647D;
    public static final int ON_GOLD       = 0xFF0A1119;

    // ---- Brand & Semantic Accents ----
    public static final int GOLD          = 0xFFF5CC00;
    public static final int GOLD_HOVER    = 0xFFFFDF4D;
    public static final int GOLD_DARK     = 0xFFC9A700;
    public static final int GOLD_TINT_TOP = 0x26F5CC00;
    public static final int GOLD_TINT_BOT = 0x0DF5CC00;

    public static final int GREEN         = 0xFF18D98A;
    public static final int GREEN_BG      = 0x2218D98A;
    public static final int GREEN_BORDER  = 0x6618D98A;

    public static final int ORANGE        = 0xFFFF9F43;
    public static final int ORANGE_BG     = 0x22FF9F43;
    public static final int ORANGE_BORDER = 0x66FF9F43;

    public static final int RED           = 0xFFE04060;
    public static final int RED_BG        = 0x22E04060;
    public static final int RED_BORDER    = 0x66E04060;

    public static final int BLUE          = 0xFF5FB0FF;
    public static final int BLUE_BG       = 0x1A5FB0FF;
    public static final int BLUE_BORDER   = 0x485FB0FF;

    // ---- Holiday / Winter State ----
    public static boolean winterMode = true;

    private static final int FLAKE_COUNT = 110;
    private static final float[] FX = new float[FLAKE_COUNT];
    private static final float[] FY = new float[FLAKE_COUNT];
    private static final float[] FVX = new float[FLAKE_COUNT];
    private static final float[] FSPEED = new float[FLAKE_COUNT];
    private static final float[] FPHASE = new float[FLAKE_COUNT];
    private static final int[] FLAYER = new int[FLAKE_COUNT];
    private static boolean snowInit;

    private static long lastNano = System.nanoTime();
    private static float frameDt = 0.016f;
    private static float animTime;
    private static float lastMx = -1000, lastMy = -1000;

    // Smooth hover animation state per button rect/id
    private static final Map<Integer, Float> HOVER_ANIM = new HashMap<>();

    private static final int[] BULB_COLORS = {
            0xFFFFD84D, 0xFFFF9636, 0xFF5CE1FF, 0xFF24E090, 0xFFF2496B
    };

    private Theme() {}

    public static float time() {
        return animTime;
    }

    public static void toggleWinter() {
        winterMode = !winterMode;
        Settings.save();
        playClick();
        if (winterMode) {
            Random rng = new Random();
            for (int i = 0; i < FLAKE_COUNT; i += 3) {
                FY[i] = -rng.nextFloat() * 0.25f;
                FVX[i] = (rng.nextFloat() - 0.5f) * 0.08f;
            }
        }
    }

    public static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** Smoothly eases a button's hover factor [0..1] at high refresh rates. */
    public static float hoverFactor(int key, boolean hovered) {
        if (HOVER_ANIM.size() > 512) HOVER_ANIM.clear();
        float cur = HOVER_ANIM.getOrDefault(key, hovered ? 1f : 0f);
        float target = hovered ? 1f : 0f;
        float speed = hovered ? 16f : 11f;
        float next = cur + (target - cur) * Math.min(1f, frameDt * speed);
        if (Math.abs(target - next) < 0.005f) next = target;
        if (next == 0f) HOVER_ANIM.remove(key);
        else HOVER_ANIM.put(key, next);
        return next;
    }

    private static int rectKey(int x, int y, int w, int h, int salt) {
        return ((x * 73856093) ^ (y * 19349663) ^ (w * 83492791) ^ (h * 297121507) ^ salt);
    }

    public static int lerpColor(int c1, int c2, float t) {
        if (t <= 0f) return c1;
        if (t >= 1f) return c2;
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void ensureSnow() {
        if (snowInit) return;
        snowInit = true;
        Settings.load();
        Random rng = new Random(20261225L);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            FX[i] = rng.nextFloat();
            FY[i] = rng.nextFloat();
            int layer = i < 48 ? 0 : (i < 92 ? 1 : 2);
            FLAYER[i] = layer;
            FSPEED[i] = switch (layer) {
                case 0 -> 0.022f + rng.nextFloat() * 0.020f;
                case 1 -> 0.045f + rng.nextFloat() * 0.035f;
                default -> 0.075f + rng.nextFloat() * 0.045f;
            };
            FPHASE[i] = rng.nextFloat() * 6.28318f;
        }
    }

    /** Updates smooth frame delta time and renders the midnight bl-modern.ru canvas + winter atmosphere. */
    public static void renderBackdrop(GuiGraphics g, int w, int h, int mx, int my) {
        ensureSnow();
        long now = System.nanoTime();
        float dt = (now - lastNano) / 1_000_000_000.0f;
        lastNano = now;
        if (dt < 0f || dt > 0.1f) dt = 0.016f;
        frameDt = dt;
        animTime += dt;

        int midY = h * 2 / 3;
        g.fillGradient(0, 0, w, midY, BG_TOP, BG_MID);
        g.fillGradient(0, midY, w, h, BG_MID, BG_BOT);

        if (winterMode) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(animTime * 0.9f);
            int auroraAlpha = (int) (14 + 8 * pulse);
            g.fillGradient(0, 0, w, Math.min(h, 95), (auroraAlpha << 24) | 0x3A88D8, 0x00080E18);
            g.fillGradient(w / 5, 0, w * 4 / 5, Math.min(h, 58), (10 << 24) | 0xF5CC00, 0x00080E18);
        } else {
            g.fillGradient(w / 4, 0, w * 3 / 4, Math.min(h, 55), 0x10F5CC00, 0x00080E18);
        }

        drawMountains(g, w, h);

        if (winterMode) {
            updateAndRenderSnow(g, w, h, mx, my, dt);
        }
    }

    public static void renderModalForegroundSnow(GuiGraphics g, int w, int h) {
        if (!winterMode) return;
        ensureSnow();
        for (int i = 0; i < FLAKE_COUNT; i++) {
            if (FLAYER[i] != 2 || (i & 1) == 0) continue;
            int px = (int) (FX[i] * w);
            int py = (int) (FY[i] * h);
            float tw = 0.65f + 0.35f * (float) Math.sin(animTime * 3.1f + FPHASE[i]);
            drawCrystalFlake(g, px, py, tw * 0.75f);
        }
    }

    private static void drawMountains(GuiGraphics g, int w, int h) {
        int base = h - 21;
        if (base < 60) base = h;
        int[] peaksFar = {14, 38, 20, 56, 34, 48, 22, 62, 32, 46, 18};
        drawRidge(g, w, base, peaksFar, 0x3A0E1C30, winterMode ? 0x20B8DCFF : 0x08FFFFFF);
        int[] peaksNear = {10, 24, 9, 36, 16, 28, 11, 33, 15, 24, 12};
        drawRidge(g, w, base, peaksNear, 0x58060D18, winterMode ? 0x2CD6ECFF : 0x00000000);

        if (winterMode && w >= 320) {
            drawSpruce(g, 16, base, 22, true);
            drawSpruce(g, 32, base, 15, false);
            drawSpruce(g, w - 20, base, 24, true);
            drawSpruce(g, w - 36, base, 16, false);
        }
    }

    private static void drawSpruce(GuiGraphics g, int cx, int baseY, int treeH, boolean star) {
        int tiers = 3;
        for (int t = 0; t < tiers; t++) {
            int tierTop = baseY - treeH + t * (treeH / 4);
            int tierBot = tierTop + treeH / 2;
            for (int y = tierTop; y < Math.min(baseY, tierBot); y += 2) {
                int halfW = 1 + (y - tierTop) * (4 + t * 2) / Math.max(1, tierBot - tierTop);
                g.fill(cx - halfW, y, cx + halfW + 1, Math.min(baseY, y + 2), 0x78071322);
                if (y + 2 >= tierBot - 1) {
                    g.fill(cx - halfW, y, cx - halfW + 2, y + 1, 0x38DCEEFF);
                    g.fill(cx + halfW - 1, y, cx + halfW + 1, y + 1, 0x38DCEEFF);
                }
            }
        }
        if (star) {
            float tw = 0.55f + 0.45f * (float) Math.sin(animTime * 3.2f + cx);
            int sa = (int) (130 + 110 * tw);
            int ga = (int) (35 + 45 * tw);
            int topY = baseY - treeH - 2;
            g.fill(cx - 2, topY - 1, cx + 3, topY + 3, (ga << 24) | 0xFFD54F);
            g.fill(cx, topY, cx + 1, topY + 2, (sa << 24) | 0xFFE875);
        }
    }

    private static void drawRidge(GuiGraphics g, int w, int base, int[] heights, int fill, int crestColor) {
        int segs = heights.length - 1;
        int step = Math.max(4, w / 96);
        for (int x = 0; x < w; x += step) {
            float pos = (float) x / Math.max(1, w) * segs;
            int idx = Math.min(segs - 1, (int) pos);
            float frac = pos - idx;
            int mh = (int) (heights[idx] * (1f - frac) + heights[idx + 1] * frac);
            int x2 = Math.min(w, x + step);
            int top = base - mh;
            g.fill(x, top, x2, base, fill);
            if (crestColor != 0) {
                g.fill(x, top, x2, top + 1, crestColor);
            }
        }
    }

    private static void updateAndRenderSnow(GuiGraphics g, int w, int h, int mx, int my, float dt) {
        float mouseDx = (lastMx > -500 && mx > -500) ? (mx - lastMx) : 0f;
        lastMx = mx;
        lastMy = my;

        for (int i = 0; i < FLAKE_COUNT; i++) {
            int layer = FLAYER[i];
            FY[i] += FSPEED[i] * dt;
            float sway = (float) Math.sin(animTime * (1.1f + layer * 0.45f) + FPHASE[i]) * (0.012f + layer * 0.008f);
            FX[i] += (sway + FVX[i]) * dt;
            FVX[i] *= (float) Math.pow(0.18f, dt);

            if (mx >= 0 && my >= 0 && w > 0 && h > 0) {
                float px = FX[i] * w;
                float py = FY[i] * h;
                float dx = px - mx;
                float dy = py - my;
                float dist2 = dx * dx + dy * dy;
                float radius = 48f + layer * 16f;
                if (dist2 < radius * radius && dist2 > 1f) {
                    float push = (1f - (float) Math.sqrt(dist2) / radius);
                    FVX[i] += (dx / radius * 0.09f + mouseDx * 0.003f) * push;
                }
            }

            if (FY[i] > 1.03f) {
                FY[i] = -0.02f;
                FX[i] = (FX[i] + 0.37f) % 1.0f;
            }
            if (FX[i] < -0.03f) FX[i] += 1.06f;
            else if (FX[i] > 1.03f) FX[i] -= 1.06f;

            int px = (int) (FX[i] * w);
            int py = (int) (FY[i] * h);
            float twinkle = 0.65f + 0.35f * (float) Math.sin(animTime * 2.8f + FPHASE[i]);

            if (layer == 0) {
                int a = (int) (55 * twinkle);
                g.fill(px, py, px + 1, py + 1, (a << 24) | 0xC8E0FF);
            } else if (layer == 1) {
                int a = (int) (125 * twinkle);
                int c = (a << 24) | 0xE6F3FF;
                if ((i & 1) == 0) {
                    g.fill(px, py, px + 2, py + 2, c);
                } else {
                    g.fill(px, py, px + 1, py + 1, c);
                    int arm = ((a / 2) << 24) | 0xB8DCFF;
                    g.fill(px - 1, py, px, py + 1, arm);
                    g.fill(px + 1, py, px + 2, py + 1, arm);
                    g.fill(px, py - 1, px + 1, py, arm);
                    g.fill(px, py + 1, px + 1, py + 2, arm);
                }
            } else {
                drawCrystalFlake(g, px, py, twinkle);
            }
        }
    }

    private static void drawCrystalFlake(GuiGraphics g, int px, int py, float twinkle) {
        int coreA = Math.min(255, (int) (220 * twinkle));
        int midA  = Math.min(255, (int) (125 * twinkle));
        int diagA = Math.min(255, (int) (75 * twinkle));
        int glowA = Math.min(255, (int) (38 * twinkle));
        g.fill(px - 2, py - 2, px + 3, py + 3, (glowA << 24) | 0x8CC8FF);
        int arm = (midA << 24) | 0xDCF0FF;
        g.fill(px - 2, py, px + 3, py + 1, arm);
        g.fill(px, py - 2, px + 1, py + 3, arm);
        int diag = (diagA << 24) | 0xBCE0FF;
        g.fill(px - 1, py - 1, px, py, diag);
        g.fill(px + 1, py - 1, px + 2, py, diag);
        g.fill(px - 1, py + 1, px, py + 2, diag);
        g.fill(px + 1, py + 1, px + 2, py + 2, diag);
        g.fill(px, py, px + 1, py + 1, (coreA << 24) | 0xFFFFFF);
    }

    public static void renderGarland(GuiGraphics g, int x1, int x2, int y) {
        if (!winterMode || x2 - x1 < 40) return;
        int span = 28;
        int bulbIdx = 0;
        for (int sx = x1 + 6; sx < x2 - 10; sx += span) {
            int ex = Math.min(x2 - 6, sx + span);
            int len = ex - sx;
            if (len < 10) break;
            for (int dx = 0; dx < len; dx += 2) {
                float t = (float) dx / len;
                int sag = (int) (Math.sin(t * Math.PI) * 2.4f);
                g.fill(sx + dx, y + sag, sx + Math.min(len, dx + 2), y + sag + 1, 0x881A2738);
            }
            int bx = sx + len / 2;
            int by = y + 3;
            int rgb = BULB_COLORS[bulbIdx % BULB_COLORS.length] & 0x00FFFFFF;
            float wave = 0.52f + 0.48f * (float) Math.sin(animTime * 2.4f + bulbIdx * 1.35f);
            int outerA = (int) (24 + 26 * wave);
            int midA   = (int) (60 + 65 * wave);
            int coreA  = (int) (185 + 70 * wave);

            g.fill(bx, by - 1, bx + 2, by, 0xFF263547);
            g.fill(bx - 3, by - 2, bx + 5, by + 5, (outerA << 24) | rgb);
            g.fill(bx - 1, by - 1, bx + 3, by + 3, (midA << 24) | rgb);
            g.fill(bx, by, bx + 2, by + 2, (coreA << 24) | rgb);
            if (wave > 0.72f) {
                g.fill(bx, by, bx + 1, by + 1, 0xCCFFFFFF);
            }
            bulbIdx++;
        }
    }

    public static void drawSnowCap(GuiGraphics g, int x, int y, int w, int seed, boolean icicles) {
        if (!winterMode || w < 14) return;
        int start = x + 2;
        int end = x + w - 2;
        for (int px = start; px < end; px += 2) {
            int rel = px - start;
            int rem = end - px;
            float edge = Math.min(1f, Math.min(rel, rem) / 5.0f);
            double wave = Math.sin(rel * 0.23 + seed * 1.7) * 0.9 + Math.cos(rel * 0.11 - seed * 0.8) * 0.7;
            int thickness = Math.max(1, Math.round((2.1f + (float) wave * 0.85f) * edge));
            int wStep = Math.min(2, end - px);
            int topY = y - (thickness > 2 ? 2 : 1);
            int botY = topY + thickness;
            g.fill(px, topY, px + wStep, botY, 0xFFF2F8FF);
            g.fill(px, botY, px + wStep, botY + 1, 0xCC9EC0E2);
        }
        if (icicles && w >= 40) {
            drawIcicle(g, x + 5 + (Math.abs(seed) % 5), y + 1, 4);
            drawIcicle(g, x + 8 + (Math.abs(seed) % 5), y + 1, 2);
            drawIcicle(g, x + w - 7 - (Math.abs(seed * 3) % 5), y + 1, 5);
            drawIcicle(g, x + w - 10 - (Math.abs(seed * 3) % 5), y + 1, 3);
        }
    }

    private static void drawIcicle(GuiGraphics g, int x, int y, int len) {
        g.fill(x, y, x + 2, y + Math.max(1, len / 2), 0xCCE2F2FF);
        g.fill(x, y + Math.max(1, len / 2), x + 1, y + len, 0x99A8D2F8);
    }

    // ---- Chamfered Rounded Boxes, Soft Glows & Multi-Layer Tactile Buttons ----

    public static void drawShadow(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x - 1, y + 1, x + w + 1, y + h + 2, 0x3A000000);
        g.fill(x - 2, y + 2, x + w + 2, y + h + 4, 0x24000000);
        g.fill(x - 3, y + 3, x + w + 3, y + h + 6, 0x12000000);
    }

    /** Soft colored ambient aura around hovered/active buttons. */
    public static void drawOuterGlow(GuiGraphics g, int x, int y, int w, int h, int rgb, int alpha) {
        if (alpha <= 2) return;
        int outer = ((alpha / 2) << 24) | (rgb & 0x00FFFFFF);
        int inner = (alpha << 24) | (rgb & 0x00FFFFFF);
        g.fill(x - 2, y - 1, x + w + 2, y + h + 2, outer);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, inner);
    }

    public static void drawRoundedBox(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        if (w <= 2 || h <= 2) {
            g.fill(x, y, x + w, y + h, fill);
            return;
        }
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        if (border == 0) {
            g.fill(x + 1, y, x + w - 1, y + 1, fill);
            g.fill(x + 1, y + h - 1, x + w - 1, y + h, fill);
            g.fill(x, y + 1, x + 1, y + h - 1, fill);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, fill);
        } else {
            drawRoundedBorder(g, x, y, w, h, border);
        }
    }

    public static void drawGradientRoundedBox(GuiGraphics g, int x, int y, int w, int h, int fillTop, int fillBot, int border) {
        if (w <= 2 || h <= 2) return;
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, fillTop, fillBot);
        if (border != 0) {
            drawRoundedBorder(g, x, y, w, h, border);
        }
    }

    /** Dual-tone beveled border (brighter top rim, grounded bottom rim, smooth AA inner corners). */
    public static void drawBeveledRoundedBorder(GuiGraphics g, int x, int y, int w, int h, int topBorder, int botBorder) {
        int midBorder = lerpColor(topBorder, botBorder, 0.5f);
        g.fill(x + 1, y, x + w - 1, y + 1, topBorder);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, botBorder);
        g.fillGradient(x, y + 1, x + 1, y + h - 1, topBorder, botBorder);
        g.fillGradient(x + w - 1, y + 1, x + w, y + h - 1, topBorder, botBorder);

        int aaTop = (((topBorder >>> 24) * 115 / 255) << 24) | (topBorder & 0x00FFFFFF);
        int aaBot = (((botBorder >>> 24) * 115 / 255) << 24) | (botBorder & 0x00FFFFFF);
        g.fill(x + 1, y + 1, x + 2, y + 2, aaTop);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, aaTop);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, aaBot);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, aaBot);
    }

    public static void drawRoundedBorder(GuiGraphics g, int x, int y, int w, int h, int border) {
        drawBeveledRoundedBorder(g, x, y, w, h, border, border);
    }

    /**
     * Tactile 3D Gold CTA Button (.btn):
     * - Soft drop shadow + smooth hover golden aura bloom
     * - Sun-gold to deep amber vertical metallic gradient
     * - Specular top inner highlight & warm bottom bevel
     * - Crisp high-contrast dark label
     */
    public static void drawGoldButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      String label, boolean hovered, boolean enabled, boolean snowCap, int seed) {
        drawActionButton(g, font, x, y, w, h, label, hovered, enabled, false, snowCap, seed);
    }

    /**
     * Primary Action Button supporting both Fixed-Price Gold ("Купить") and Auction Amber-Gold ("Ставка") styles.
     */
    public static void drawActionButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, boolean hovered, boolean enabled, boolean auctionVariant,
                                        boolean snowCap, int seed) {
        float t = enabled ? hoverFactor(rectKey(x, y, w, h, seed ^ 0x5A17), hovered) : 0f;

        if (!enabled) {
            drawGradientRoundedBox(g, x, y, w, h, 0xFF4F4518, 0xFF3D3512, 0xFF63561F);
            String fit = font.plainSubstrByWidth(label, Math.max(8, w - 8));
            g.drawString(font, fit, x + (w - font.width(fit)) / 2, y + (h - 8) / 2, 0xFF1F1C0E, false);
            return;
        }

        // Subtle elevation shadow beneath button + warm golden hover aura
        g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x48000000);
        if (t > 0.02f) {
            drawOuterGlow(g, x, y, w, h, auctionVariant ? 0xFFB020 : 0xF5CC00, (int) (46 * t));
        }

        int topFill = auctionVariant
                ? lerpColor(0xFFFFD84D, 0xFFFFEA80, t)
                : lerpColor(0xFFFFDF3B, 0xFFFFEE7A, t);
        int botFill = auctionVariant
                ? lerpColor(0xFFEA9C08, 0xFFF7B416, t)
                : lerpColor(0xFFDDA900, 0xFFF2C600, t);

        int topBorder = lerpColor(0xFFFFEA75, 0xFFFFF6B3, t);
        int botBorder = auctionVariant
                ? lerpColor(0xFFB87400, 0xFFD88E08, t)
                : lerpColor(0xFFB58900, 0xFFD6A800, t);

        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, topFill, botFill);
        drawBeveledRoundedBorder(g, x, y, w, h, topBorder, botBorder);

        // Specular top inner gloss line & subtle bottom inner bevel
        g.fill(x + 2, y + 1, x + w - 2, y + 2, lerpColor(0x45FFFFFF, 0x70FFFFFF, t));
        g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, 0x307A5200);

        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 8));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        // Subtle 1px light emboss under dark glyph for ultra-crisp readability on metallic gold
        g.drawString(font, fit, tx, ty + 1, 0x38FFF4B8, false);
        g.drawString(font, fit, tx, ty, ON_GOLD, false);

        if (snowCap) {
            drawSnowCap(g, x, y, w, seed, false);
        }
    }

    /**
     * Soft Pastel Periwinkle / Slate-Lavender Button ("Инфо" / Lot Analytics & Chat):
     * Calm pastel glass look that complements dark navy cards and gold "Купить" without harsh saturation.
     */
    public static void drawBlueButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      String label, boolean hovered, boolean enabled, int seed) {
        float t = enabled ? hoverFactor(rectKey(x, y, w, h, seed ^ 0x3F89), hovered) : 0f;

        if (!enabled) {
            drawGradientRoundedBox(g, x, y, w, h, 0xFF161E2C, 0xFF101722, 0xFF222E42);
            String fit = font.plainSubstrByWidth(label, Math.max(8, w - 6));
            g.drawString(font, fit, x + (w - font.width(fit)) / 2, y + (h - 8) / 2, TEXT_FAINT, false);
            return;
        }

        g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x38000000);
        if (t > 0.02f) {
            drawOuterGlow(g, x, y, w, h, 0x9BB5E8, (int) (28 * t));
        }

        int topFill = lerpColor(0xFF28354C, 0xFF354766, t);
        int botFill = lerpColor(0xFF1C2638, 0xFF26344D, t);
        int topBorder = lerpColor(0xFF6078A3, 0xFF8CA8D8, t);
        int botBorder = lerpColor(0xFF3A4B69, 0xFF566E96, t);

        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, topFill, botFill);
        drawBeveledRoundedBorder(g, x, y, w, h, topBorder, botBorder);

        // Soft pastel top reflection
        g.fill(x + 2, y + 1, x + w - 2, y + 2, lerpColor(0x22DCE8FF, 0x3CFFFFFF, t));

        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 6));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, tx, ty, lerpColor(0xFFD6E4FA, TEXT_WHITE, t), false);
    }

    /**
     * Soft Muted Rose / Danger Button ("Снять" / "Точно?" for cancelling own lot).
     */
    public static void drawDangerButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, boolean hovered, boolean armed, boolean enabled, int seed) {
        float t = enabled ? hoverFactor(rectKey(x, y, w, h, seed ^ 0x6D21), hovered) : 0f;

        if (!enabled) {
            drawGradientRoundedBox(g, x, y, w, h, 0xFF22161C, 0xFF181014, 0xFF342029);
            String fit = font.plainSubstrByWidth(label, Math.max(8, w - 6));
            g.drawString(font, fit, x + (w - font.width(fit)) / 2, y + (h - 8) / 2, TEXT_FAINT, false);
            return;
        }

        g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x38000000);
        if (armed || t > 0.02f) {
            drawOuterGlow(g, x, y, w, h, 0xE04060, armed ? (int) (34 + 16 * t) : (int) (26 * t));
        }

        int topFill = armed
                ? lerpColor(0xFFB8324E, 0xFFD94162, t)
                : lerpColor(0xFF3A1D28, 0xFF4F2434, t);
        int botFill = armed
                ? lerpColor(0xFF8C2239, 0xFFA82B47, t)
                : lerpColor(0xFF29141C, 0xFF381924, t);
        int topBorder = armed
                ? lerpColor(0xFFFF7A96, 0xFFFFA3B7, t)
                : lerpColor(0xFF8C4156, 0xFFC25874, t);
        int botBorder = armed
                ? lerpColor(0xFF701A2C, 0xFF8F2239, t)
                : lerpColor(0xFF592836, 0xFF7D374B, t);

        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, topFill, botFill);
        drawBeveledRoundedBorder(g, x, y, w, h, topBorder, botBorder);
        g.fill(x + 2, y + 1, x + w - 2, y + 2, lerpColor(0x1EFFC2D0, 0x38FFFFFF, t));

        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 6));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        int fg = armed ? TEXT_WHITE : lerpColor(0xFFF2B6C4, TEXT_WHITE, t);
        g.drawString(font, fit, tx, ty, fg, false);
    }

    /**
     * Glassmorphic Secondary / Ghost Pill Button (.btn.ghost):
     * - Smooth hover illumination & elevation shadow
     * - Subtle top-to-bottom dark navy glass gradient
     * - Top inner glass sheen + dual-tone beveled border
     */
    public static void drawGhostButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                       String label, boolean hovered, boolean activeGold, boolean enabled,
                                       boolean snowCap, int seed) {
        float t = enabled ? hoverFactor(rectKey(x, y, w, h, seed ^ 0x2B91), hovered) : 0f;

        if (enabled) {
            g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x36000000);
            if (activeGold || t > 0.02f) {
                int glowRgb = activeGold ? 0xF5CC00 : 0x5FB0FF;
                int glowA = activeGold ? (int) (26 + 20 * t) : (int) (22 * t);
                drawOuterGlow(g, x, y, w, h, glowRgb, glowA);
            }
        }

        int topFill = !enabled ? 0xFF0B121C
                : (activeGold ? lerpColor(0xFF1F2822, 0xFF293428, t) : lerpColor(0xFF172538, 0xFF21354F, t));
        int botFill = !enabled ? 0xFF090F18
                : (activeGold ? lerpColor(0xFF131B1C, 0xFF192425, t) : lerpColor(0xFF0E1724, 0xFF152236, t));

        int topBorder = !enabled ? 0xFF152030
                : (activeGold ? BORDER_GOLD : lerpColor(0xFF283A52, 0xFF47668F, t));
        int botBorder = !enabled ? 0xFF111A27
                : (activeGold ? GOLD_DARK : lerpColor(0xFF192536, 0xFF2C415C, t));

        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, topFill, botFill);
        drawBeveledRoundedBorder(g, x, y, w, h, topBorder, botBorder);

        if (enabled) {
            // Subtle inner glass reflection on top edge
            g.fill(x + 2, y + 1, x + w - 2, y + 2, lerpColor(0x14DCEEFF, 0x2AFFFFFF, t));
        }

        int fg = !enabled ? TEXT_FAINT
                : (activeGold ? TEXT_WHITE : lerpColor(TEXT_PRIMARY, TEXT_WHITE, t));
        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 8));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, tx, ty, fg, false);

        if (snowCap && enabled) {
            drawSnowCap(g, x, y, w, seed, false);
        }
    }

    /**
     * Sleek Dropdown / Select Control (.mk-toolbar select):
     * - Recessed dark navy gradient well
     * - Separated right chevron compartment with vertical hairline divider
     * - Gold highlight ring when open or filtering
     */
    public static void drawSelectButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, boolean hovered, boolean open, boolean highlighted) {
        float t = hoverFactor(rectKey(x, y, w, h, 0x7C33), hovered || open);

        g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x30000000);
        if (open || (highlighted && t > 0.02f)) {
            drawOuterGlow(g, x, y, w, h, 0xF5CC00, open ? 34 : (int) (24 * t));
        }

        int topFill = lerpColor(0xFF0B1320, 0xFF132034, t);
        int botFill = lerpColor(0xFF0E1828, 0xFF17273F, t);
        int topBd = open ? BORDER_GOLD : (highlighted ? lerpColor(0x99F5CC00, BORDER_GOLD, t) : lerpColor(0xFF223247, 0xFF3E5A7D, t));
        int botBd = open ? GOLD_DARK : (highlighted ? lerpColor(0x66C9A700, GOLD_DARK, t) : lerpColor(0xFF172333, 0xFF2B3F59, t));

        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, topFill, botFill);
        drawBeveledRoundedBorder(g, x, y, w, h, topBd, botBd);
        g.fill(x + 2, y + 1, x + w - 2, y + 2, lerpColor(0x0CDCEEFF, 0x1EFFFFFF, t));

        // Subtle right chevron zone divider
        int zoneW = 14;
        if (w > 38) {
            int divX = x + w - zoneW;
            g.fill(divX, y + 3, divX + 1, y + h - 3, lerpColor(0x16FFFFFF, 0x2AFFFFFF, t));
        }

        String caret = open ? "▴" : "▾";
        int maxTextW = Math.max(10, w - zoneW - 8);
        String fit = font.plainSubstrByWidth(label, maxTextW);
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, x + 6, ty, (highlighted || open) ? TEXT_WHITE : lerpColor(TEXT_PRIMARY, TEXT_WHITE, t), false);
        g.drawCenteredString(font, caret, x + w - zoneW / 2, ty, (open || highlighted) ? GOLD : lerpColor(TEXT_MUTED, TEXT_WHITE, t));
    }

    /** Compact rounded pill badge (returns rendered width). */
    public static int drawBadge(GuiGraphics g, Font font, int x, int y, String text, int bg, int border, int fg) {
        int pw = font.width(text) + 8;
        drawRoundedBox(g, x, y, pw, 11, bg, border);
        g.drawString(font, text, x + 4, y + 2, fg, false);
        return pw;
    }

    public static void renderScaledItem(GuiGraphics g, ItemStack stack, int boxX, int boxY, int boxSize, float scale) {
        g.pose().pushPose();
        float cx = boxX + (boxSize - 16f * scale) / 2f;
        float cy = boxY + (boxSize - 16f * scale) / 2f;
        g.pose().translate(cx, cy, 0f);
        g.pose().scale(scale, scale, 1f);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    public static void drawScaledCenteredString(GuiGraphics g, Font font, String text, int cx, int y, float scale, int color) {
        g.pose().pushPose();
        float tw = font.width(text) * scale;
        g.pose().translate(cx - tw / 2f, y, 0f);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
